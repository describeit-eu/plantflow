package eu.describeit.plantflow.cli

import eu.describeit.plantflow.cli.render.PlantUmlRenderer
import eu.describeit.plantflow.cli.render.RenderOutcome
import groovy.transform.CompileStatic

/**
 * The {@code render <file.puml>} subcommand (ticket #91, spec #90, tracer bullet
 * for the plantuml kind): renders the file's raw PlantUML source through the
 * existing {@link PlantUmlRenderer} — which enforces the {@code SANDBOX}
 * security profile on every render — and prints the SVG document to stdout,
 * exit 0. Rendering is blind: no Activity Diagram Parser validation, exactly
 * like the Render Server (ADR-0013: render only).
 *
 * <p>A PlantUML syntax error exits 1 with the 1-based line and PlantUML's
 * message on stderr and no SVG on stdout; an unreadable file exits 1 with the
 * same standard report as {@code validate}/{@code inspect}. {@code --json} is
 * accepted as the global option, but the render-specific JSON envelope is
 * delivered by a later ticket: until then the SVG and the render errors are
 * printed as-is in both modes (only the shared unreadable-file report is
 * JSON-aware).
 */
@CompileStatic
class RenderCommand {

    private static final String MSG_RENDER_ERROR = 'Render error'
    private static final String MSG_ON_LINE = 'Render error on line '
    private static final String MSG_FAILED = 'Rendering failed: '
    private static final String UTF_8 = 'UTF-8'

    private final PlantUmlRenderer renderer

    RenderCommand() {
        this(new PlantUmlRenderer())
    }

    /** Package-private seam: the specs inject a stubbed renderer. */
    RenderCommand(PlantUmlRenderer renderer) {
        this.renderer = renderer
    }

    /**
     * Renders {@code file} and prints the SVG to {@code out} (exit 0), or reports
     * the failure on {@code err} (exit 1).
     *
     * The catch around {@code renderer.render} stays broad on purpose: PlantUML's
     * internals can throw arbitrary unchecked exceptions while rendering, and the
     * CLI reports them as a render error instead of crashing with a stack trace —
     * the same deliberate catch as the Render Server's 500 path (ADR-0013); the
     * CodeNarc CatchException/IllegalCatch suppressions cover exactly this catch.
     */
    @SuppressWarnings(['CatchException', 'IllegalCatch'])
    int run(File file, boolean json, PrintStream out, PrintStream err) {
        CliOutput cli = new CliOutput(json, out, err)
        if (!file.isFile() || !file.canRead()) {
            return cli.reportUnreadableFile(file)
        }
        String source
        try {
            source = file.getText(UTF_8)
        } catch (IOException e) {
            return reportRenderError(cli, null, ValidateCommand.ioErrorMessage(e))
        }
        RenderOutcome outcome
        try {
            outcome = renderer.render(source)
        } catch (Exception e) {
            return reportRenderError(cli, null, MSG_FAILED + (e.message ?: e.class.simpleName))
        }
        if (outcome.error) {
            return reportRenderError(cli, outcome.line, outcome.message)
        }
        out.println(outcome.svg)
        // A literal 0 instead of PlantFlowCli.EXIT_SUCCESS on purpose: under
        // @CompileStatic the constant compiles to a getstatic, so Pitest's
        // PrimitiveReturnsMutator would replace it with 0 — an equivalent
        // mutant no test can kill (16/17 = 94%, below the 95% gate). A literal
        // 0 makes that mutation non-viable, leaving the class at 17/17 = 100%.
        return 0
    }

    /** Reports a render failure on stderr and returns the failure exit code; no SVG is printed. */
    private static int reportRenderError(CliOutput cli, Integer line, String message) {
        String text = line == null ? "${MSG_RENDER_ERROR}: ${message}" : "${MSG_ON_LINE}${line}: ${message}"
        cli.err.println(text)
        return PlantFlowCli.EXIT_FAILURE
    }
}
