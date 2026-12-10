package eu.describeit.plantflow.cli

import eu.describeit.plantflow.ActivityDiagramParser
import eu.describeit.plantflow.cli.render.PetriNetRenderer
import eu.describeit.plantflow.cli.render.PlantUmlExplainer
import eu.describeit.plantflow.cli.render.PlantUmlRenderer
import eu.describeit.plantflow.cli.render.RenderEnvelope
import eu.describeit.plantflow.cli.render.RenderOutcome
import eu.describeit.plantflow.engine.PetriNetStructure
import groovy.transform.CompileStatic

/**
 * The {@code render <file.puml>} subcommand (ticket #91 for the plantuml kind,
 * ticket #93 for the petrinet kind; spec #90, ADR-0013/ADR-0014).
 *
 * <p>{@code --kind plantuml} (the default) renders the file's raw PlantUML source
 * through the existing {@link PlantUmlRenderer} — which enforces the {@code SANDBOX}
 * security profile on every render — and prints the SVG document to stdout, exit 0.
 * Rendering is blind: no Activity Diagram Parser validation, exactly like the Render
 * Server (ADR-0013: render only).
 *
 * <p>{@code --kind petrinet} parses and compiles the file through the Activity Diagram
 * Parser facade into a {@link PetriNetStructure} (unreadable file or invalid diagram
 * exit 1, reported exactly like {@code validate}/{@code inspect}), then renders the
 * compiled net through the {@link PetriNetRenderer} — generator + PlantUML renderer
 * composed into the existing render outcome — and prints the SVG to stdout, exit 0.
 * A render-outcome error exits 1 with the 1-based line and message on stderr.
 *
 * <p>{@code --json} prints one pretty-printed triple-property document on stdout mirroring
 * the Render Server's per-artifact endpoints (ticket #100, spec #97; triple property
 * ticket #107, spec #104, ADR-0013; re-keyed ticket #116, spec #111): {@code {"diagram": E, "petrinet": E, "explanation": [...]}}
 * where each {@code E} is {@code {"svg": "<svg …>"}} or
 * {@code {"error": {"line": <1-based or null>, "message": ...}}} and {@code explanation} is
 * PlantUML's line-by-line explanation array of the file's source (see
 * {@link PlantUmlExplainer}). Both kinds are always rendered from the file's source — the
 * blind PlantUML render and the parse + compile + Petri Net Renderer render — each with its
 * own error capture (no fail-fast), then the explain step runs on the raw source; {@code --kind}
 * is still validated (an unknown value exits 2) but does not select the rendered kinds in
 * {@code --json} mode. The exit code is 0 iff both artifacts succeed, otherwise 1 — the
 * explanation never affects it; a parse failure is a petrinet envelope error with
 * {@code line: null} and the parser's message; an unreadable file keeps the shared
 * {@link CliOutput} reports, exactly like {@code validate}/{@code inspect}. In text mode
 * a single {@code --kind} is honored with today's exit codes: the SVG goes to stdout
 * as-is and the render errors to stderr — no explanation output.
 */
@CompileStatic
class RenderCommand {

    static final String KIND_PLANTUML = 'plantuml'
    static final String KIND_PETRINET = 'petrinet'
    static final List<String> KINDS = [KIND_PLANTUML, KIND_PETRINET]

    private static final String MSG_RENDER_ERROR = 'Render error'
    private static final String MSG_ON_LINE = 'Render error on line '
    private static final String MSG_FAILED = 'Rendering failed: '
    private static final String UTF_8 = 'UTF-8'

    private final PlantUmlRenderer renderer
    private final PetriNetRenderer petriNetRenderer
    private final PlantUmlExplainer explainer

    RenderCommand() {
        this(new PlantUmlRenderer(), new PetriNetRenderer(), new PlantUmlExplainer())
    }

    /** Package-private seam: the specs inject stubbed renderers. */
    RenderCommand(PlantUmlRenderer renderer, PetriNetRenderer petriNetRenderer) {
        this(renderer, petriNetRenderer, new PlantUmlExplainer())
    }

    /** Package-private seam: the specs also inject the explainer (ticket #107, spec #104). */
    RenderCommand(PlantUmlRenderer renderer, PetriNetRenderer petriNetRenderer, PlantUmlExplainer explainer) {
        this.renderer = renderer
        this.petriNetRenderer = petriNetRenderer
        this.explainer = explainer
    }

    /**
     * Renders {@code file} and prints the SVG to {@code out} (exit 0), or reports the
     * failure on {@code err} (exit 1; an unknown kind exits 2). In {@code --json} mode
     * both kinds are rendered and one dual envelope is printed (ticket #100); in text
     * mode a single {@code kind} is honored with today's behavior.
     */
    int run(File file, String kind, boolean json, PrintStream out, PrintStream err) {
        CliOutput cli = new CliOutput(json, out, err)
        // --kind is validated in both modes (an unknown value exits 2), but in --json
        // mode it does not select the rendered kinds: both are always rendered
        if (!KINDS.contains(kind)) {
            return cli.reportUsage("${CliDefinition.MSG_UNKNOWN_KIND}: '${kind}' (expected '${KIND_PLANTUML}' or '${KIND_PETRINET}')")
        }
        if (!file.isFile() || !file.canRead()) {
            return cli.reportUnreadableFile(file)
        }
        if (json) {
            return runDualJson(file, cli)
        }
        if (kind == KIND_PETRINET) {
            return runPetrinet(file, cli, out)
        }
        return runPlantuml(file, cli, out)
    }

    /**
     * Reports a render failure and returns the failure exit code; no SVG is printed.
     * In {@code --json} mode the failure is the per-artifact endpoint's 422 payload
     * {@code {"error": {"line": ..., "message": ...}}} on stdout (ticket #94),
     * otherwise the text line on stderr.
     */
    private static int reportRenderError(CliOutput cli, Integer line, String message) {
        String text = line == null ? "${MSG_RENDER_ERROR}: ${message}" : "${MSG_ON_LINE}${line}: ${message}"
        cli.emit(RenderEnvelope.of(RenderOutcome.error(line, message))) {
            cli.err.println(text)
        }
        return PlantFlowCli.EXIT_FAILURE
    }

/**
     * The error outcome of an unexpectedly thrown render step: {@code line: null} and
     * {@code "Rendering failed: ..."}. Plain concatenation keeps the message a JSON
     * string (a GString would marshal as an object).
     */
    private static RenderOutcome toErrorOutcome(Exception e) {
        return RenderOutcome.error(null, MSG_FAILED + (e.message ?: e.class.simpleName))
    }

    /**
     * The {@code --json} mode (ticket #100, spec #97; triple property ticket #107, spec #104):
     * renders BOTH kinds from the file's source — the blind PlantUML render and the parse +
     * compile + Petri Net Renderer render — each independently with its own error capture
     * (no fail-fast), then explains the raw source, and prints one pretty-printed
     * triple-property document {@code {"diagram": E, "petrinet": E, "explanation": [...]}}
     * on stdout, mirroring the per-artifact endpoints. Exit 0 iff both outcomes are SVGs, otherwise
     * 1 — the explanation never affects the exit code. A parse failure is a petrinet envelope
     * error with {@code line: null} and the parser's message; a file that cannot be read at
     * all keeps the existing shared error report (a file error is not a render error).
     *
     * The catches stay broad on purpose, for the same reason as {@link #runPlantuml}:
     * PlantUML's internals can throw arbitrary unchecked exceptions while rendering, and
     * the {@code --json} contract reports them as the throwing artifact's error envelope
     * instead of crashing with a stack trace.
     */
    @SuppressWarnings(['CatchException', 'IllegalCatch'])
    private int runDualJson(File file, CliOutput cli) {
        String source
        try {
            source = file.getText(UTF_8)
        } catch (IOException e) {
            // a file error, not a render error: the existing shared report (spec #97, story 22)
            return cli.reportInvalid(ValidateCommand.ioErrorMessage(e))
        }
        RenderOutcome plantumlOutcome = renderPlantumlOutcome(source)
        RenderOutcome petrinetOutcome = renderPetrinetOutcome(source)
        List<Map<String, Object>> explanation = explainSource(source)
        Map<String, Object> payload = [
                (RenderEnvelope.KEY_DIAGRAM): RenderEnvelope.of(plantumlOutcome),
                (RenderEnvelope.KEY_PETRINET): RenderEnvelope.of(petrinetOutcome),
                (RenderEnvelope.KEY_EXPLANATION): explanation,
        ]
        // json-only path: the text fallback never runs (text mode uses the single-kind paths)
        cli.emit(payload) {}
        // a literal 0 instead of PlantFlowCli.EXIT_SUCCESS on purpose, for the same
        // Pitest reason as emitOutcome: a literal makes the return-value mutation non-viable
        return plantumlOutcome.error || petrinetOutcome.error ? PlantFlowCli.EXIT_FAILURE : 0
    }

    /**
     * PlantUML's line-by-line explanation of the raw file {@code source}, computed by the
     * {@link PlantUmlExplainer} seam (ticket #105) under the enforced {@code SANDBOX} profile,
     * sequentially after the two render outcomes. The catch stays broad on purpose for the
     * same reason as the render steps: the triple-property contract (spec #104) requires the
     * {@code explanation} property to always be an array and to never influence the exit
     * code, so even a misbehaving explain seam maps to {@code []} here. {@code Error}s are
     * deliberately not caught.
     */
    @SuppressWarnings(['CatchException', 'IllegalCatch'])
    private List<Map<String, Object>> explainSource(String source) {
        try {
            return explainer.explain(source)
        } catch (Exception e) {
            return []
        }
    }

    /** The blind PlantUML render outcome of {@code source}, or the 500-style error outcome when rendering throws. */
    @SuppressWarnings(['CatchException', 'IllegalCatch'])
    private RenderOutcome renderPlantumlOutcome(String source) {
        try {
            return renderer.render(source)
        } catch (Exception e) {
            return toErrorOutcome(e)
        }
    }

    /**
     * The parse + compile + Petri Net Renderer outcome of {@code source}. A parse/compile
     * failure ({@link IllegalArgumentException} from the Activity Diagram Parser) maps to
     * an error outcome with {@code line: null} and the parser's message; any other
     * unexpected throw maps to the {@code "Rendering failed: ..."} error outcome.
     */
    @SuppressWarnings(['CatchException', 'IllegalCatch'])
    private RenderOutcome renderPetrinetOutcome(String source) {
        PetriNetStructure net
        try {
            net = new ActivityDiagramParser().parse(source)
        } catch (IllegalArgumentException e) {
            return RenderOutcome.error(null, e.message)
        } catch (Exception e) {
            return toErrorOutcome(e)
        }
        try {
            return petriNetRenderer.render(net)
        } catch (Exception e) {
            return toErrorOutcome(e)
        }
    }

    /**
     * The petrinet kind: parse + compile the file into a Petri net (invalid diagram or
     * I/O error exit 1, reported exactly like {@code validate}/{@code inspect}), then
     * render the net through the {@link PetriNetRenderer}.
     *
     * The catch around {@code petriNetRenderer.render} stays broad on purpose: PlantUML's
     * internals can throw arbitrary unchecked exceptions while rendering, and the CLI
     * reports them as a render error instead of crashing with a stack trace — the same
     * deliberate catch as the plantuml path below (the Render Server's 500 path, ADR-0013).
     */
    @SuppressWarnings(['CatchException', 'IllegalCatch'])
    private int runPetrinet(File file, CliOutput cli, PrintStream out) {
        PetriNetStructure net
        try {
            net = new ActivityDiagramParser().parse(file)
        } catch (IllegalArgumentException e) {
            return cli.reportInvalid(e.message)
        } catch (IOException e) {
            return cli.reportInvalid(ValidateCommand.ioErrorMessage(e))
        }
        RenderOutcome outcome
        try {
            outcome = petriNetRenderer.render(net)
        } catch (Exception e) {
            return reportRenderError(cli, null, MSG_FAILED + (e.message ?: e.class.simpleName))
        }
        return emitOutcome(outcome, cli, out)
    }

    /**
     * The plantuml kind (the default): render the file's raw source, blind (ADR-0013).
     *
     * The catch around {@code renderer.render} stays broad on purpose: PlantUML's
     * internals can throw arbitrary unchecked exceptions while rendering, and the
     * CLI reports them as a render error instead of crashing with a stack trace —
     * the same deliberate catch as the Render Server's 500 path (ADR-0013); the
     * CodeNarc CatchException/IllegalCatch suppressions cover exactly this catch.
     */
    @SuppressWarnings(['CatchException', 'IllegalCatch'])
    private int runPlantuml(File file, CliOutput cli, PrintStream out) {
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
        return emitOutcome(outcome, cli, out)
    }

    /**
     * The shared tail of both kinds: emits one render outcome — the SVG to
     * {@code out} (exit 0), or the render error on {@code err} (exit 1).
     * In {@code --json} mode the outcome is the {@code diagram} artifact envelope on
     * stdout instead: {@code {"svg": ...}} or {@code {"error": {"line": ..., "message": ...}}}
     * (ticket #94).
     *
     * A literal 0 instead of PlantFlowCli.EXIT_SUCCESS on purpose: under
     * @CompileStatic the constant compiles to a getstatic, so Pitest's
     * PrimitiveReturnsMutator would replace it with 0 — an equivalent
     * mutant no test can kill. A literal 0 makes that mutation non-viable.
     */
    private int emitOutcome(RenderOutcome outcome, CliOutput cli, PrintStream out) {
        if (outcome.error) {
            return reportRenderError(cli, outcome.line, outcome.message)
        }
        cli.emit(RenderEnvelope.of(outcome)) {
            out.println(outcome.svg)
        }
        return 0
    }
}
