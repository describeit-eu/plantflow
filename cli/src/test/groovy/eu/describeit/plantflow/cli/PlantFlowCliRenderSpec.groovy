package eu.describeit.plantflow.cli

import eu.describeit.plantflow.cli.render.RenderSpecSupport
import net.sourceforge.plantuml.security.SecurityProfile
import net.sourceforge.plantuml.security.SecurityUtils
import spock.lang.Subject
import spock.lang.Unroll

/**
 * Behavioural spec for the {@code render <file.puml>} subcommand (ticket #91,
 * spec #90, tracer bullet for the plantuml kind; ticket #94 for the {@code --json}
 * envelope mirroring {@code /api/render}): drives the primary test seam
 * {@code PlantFlowCli.execute(args, out, err)} with .puml files in a temp
 * directory and asserts on exit code, stdout (the SVG document) and stderr
 * (render errors, usage). Rendering is blind — no Activity Diagram Parser
 * validation, exactly like the Render Server (ADR-0013: render only) — and
 * every render runs under the enforced {@code SANDBOX} security profile.
 */
@Subject([PlantFlowCli, CliDefinition, RenderCommand])
class PlantFlowCliRenderSpec extends RenderSpecSupport {

    // --- success: the SVG document on stdout, exit 0 --------------------------------

    def 'render exits 0 and prints an SVG document containing the diagram labels to stdout'() {
        when:
        int exitCode = runPuml('render', 'valid.puml', SEQUENTIAL_PUML)

        then:
        assertSvgSuccess(exitCode, 'Hello world', 'groovy goodness')
    }

    def 'render is blind: a source the PlantFlow parser would reject still renders (ADR-0013 render only)'() {
        when:
        int exitCode = runPuml('render', 'not-an-activity-diagram.puml', INVALID_PUML)

        then:
        assertSvgSuccess(exitCode)
    }

    def 'the default kind is plantuml: --kind plantuml renders byte-identically to no --kind, still blind'() {
        when:
        int defaultExit = runPuml('render', 'not-an-activity-diagram.puml', INVALID_PUML)
        String defaultOut = stdout()
        resetBuffers()
        int explicitExit = runPuml('render', 'not-an-activity-diagram.puml', INVALID_PUML, '--kind', 'plantuml')

        then:
        assertSvgSuccess(defaultExit)
        assertSvgSuccess(explicitExit)
        stdout() == defaultOut
    }

    def 'an unknown --kind value exits 2 and prints usage'() {
        expect:
        assertUnknownKindUsageError('dot')
    }

    def 'an unknown --kind value without a .puml argument exits 2 with the unknown-kind error, not the missing-file error'() {
        when: 'only render and --kind are given, no <file.puml> positional'
        int exitCode = runCli('render', '--kind', 'dot')

        then: 'the --kind validation precedes the missing <file.puml> check'
        assertUsageError(exitCode, "Unknown --kind value: 'dot'")
    }

    def 'render --kind without a value exits 2 and prints usage'() {
        given:
        File puml = writePuml('valid.puml', SEQUENTIAL_PUML)

        when:
        int exitCode = runCli('render', puml.path, '--kind')

        then:
        assertUsageError(exitCode)
    }

    @Unroll
    def 'render prints the SVG on stdout in text mode and the {"svg": ...} envelope in --json mode (json: #json)'() {
        when:
        int exitCode = runPuml('render', 'valid.puml', SEQUENTIAL_PUML, *jsonArgs(json))

        then:
        assertDual(json,
            { assertJsonSvgSuccess(exitCode, 'Hello world', 'groovy goodness') },
            { assertSvgSuccess(exitCode, 'Hello world', 'groovy goodness') })

        where:
        json << [false, true]
    }

    def 'render --help exits 0 and prints usage'() {
        when:
        int exitCode = runCli('render', '--help')

        then:
        exitCode == 0
        stdout().contains('Usage: plantflow')
    }

    // --- PlantUML syntax errors: exit 1, line + message (stderr in text mode, the
    // --- {"error": ...} envelope on stdout in --json mode), no SVG on stdout ----------

    @Unroll
    def 'a PlantUML syntax error exits 1 with the 1-based line and message in the error payload (json: #json)'() {
        when:
        int exitCode = runPuml('render', 'broken.puml', SYNTAX_ERROR_PUML, *jsonArgs(json))

        then:
        assertDual(json,
            { assertJsonRenderFailure(exitCode, 3, 'Syntax Error') },
            { assertRenderFailure(exitCode, 'line 3', 'Syntax Error') })

        where:
        json << [false, true]
    }

    @Unroll
    def 'a source without @startuml exits 1 with a null line in the error payload (json: #json)'() {
        when:
        int exitCode = runPuml('render', 'plain.puml', 'hello world', *jsonArgs(json))

        then:
        assertDual(json,
            { assertJsonRenderFailure(exitCode, null, 'No @startuml') },
            { assertRenderFailure(exitCode, 'No @startuml')
              assert !stderr().contains('line') })

        where:
        json << [false, true]
    }

    // --- unreadable / missing file: the same report as validate/inspect --------------

    @Unroll
    def 'a missing file exits 1 with the same unreadable-file report as validate (json: #json)'() {
        expect:
        assertRenderMissingFileReport(json)

        where:
        json << [false, true]
    }

    def 'the unreadable-file stderr report is exactly the one validate prints'() {
        given:
        String missing = tempDir.resolve('no-such-file.puml').toString()

        when:
        int renderExit = runCli('render', missing)
        String renderErr = stderr()
        resetBuffers()
        int validateExit = runCli('validate', missing)

        then:
        renderExit == validateExit
        renderExit == 1
        renderErr == stderr()
    }

    def 'render exits 1 when the argument is a directory, not a .puml file'() {
        when:
        int exitCode = runCli('render', tempDir.toString())

        then:
        assertUnreadableFileReport(false, exitCode, tempDir.toString())
    }

    // --- usage errors (exit 2) ---------------------------------------------------------

    def 'render without a .puml argument exits 2 and prints usage'() {
        when:
        int exitCode = runCli('render')

        then:
        assertUsageError(exitCode, 'Missing <file.puml>')
    }

    def 'render with an extra positional argument exits 2 and prints usage'() {
        when:
        int exitCode = runPuml('render', 'valid.puml', SEQUENTIAL_PUML, 'extra.puml')

        then:
        assertUsageError(exitCode, "Unexpected argument: 'extra.puml'")
    }

    @Unroll
    def 'an option that does not apply to render exits 2 and prints usage (#optionArgs)'() {
        expect:
        assertOptionNotApplicable('render', *optionArgs)

        where:
        optionArgs << [['--token', '{}'], ['--host', '0.0.0.0'], ['--max-steps', '5'], ['--trace']]
    }

    @Unroll
    def 'the render-only --kind option does not apply to #subcommand and exits 2 with usage'() {
        expect:
        assertOptionNotApplicable(subcommand, '--kind', 'petrinet')

        where:
        subcommand << ['validate', 'inspect', 'run', 'serve']
    }

    // --- registration and usage footer --------------------------------------------------

    def 'render is registered with the global options plus the render-only --kind and takes a <file.puml> argument'() {
        given:
        CliDefinition definition = new CliDefinition()

        expect:
        definition.isSubcommand('render')
        definition.subcommands().containsAll(['validate', 'inspect', 'run', 'render', 'serve'])
        definition.applicableOptions('render') == (CliDefinition.GLOBAL_OPTIONS + CliDefinition.RENDER_ONLY_OPTIONS) as Set
        CliDefinition.takesFileArg('render')
    }

    def '--help lists render <file.puml> in the usage footer next to the other subcommands and documents --kind'() {
        expect:
        assertUsageFooterLists('render <file.puml>', 'validate <file.puml>', 'inspect <file.puml>', 'run <file.puml>', 'serve')
        runCli('--help') == 0
        stdout().contains('--kind')
    }

    // --- ticket #91 / #84: the SANDBOX security profile is enforced on every render -----

    def 'render succeeds under an active permissive profile because the renderer enforces SANDBOX itself'() {
        given: 'a permissive profile installed, as a PLANTUML_SECURITY_PROFILE env var would set'
        installPermissiveProfile()

        when:
        int exitCode = runPuml('render', 'valid.puml', SEQUENTIAL_PUML)

        then:
        assertSandboxedRenderSuccess(exitCode)
    }

    @Unroll
    def 'render refuses #directive even with a permissive profile active and never renders it unsandboxed'() {
        given: 'a permissive profile installed, as an operator env var would set'
        installPermissiveProfile()
        File puml = writePuml('include.puml', sandboxEscapeSource(useLocalFile))

        when:
        int exitCode = runCli('render', puml.path)

        then: 'exit 1, an error on stderr, no SVG and no leaked content on stdout, SANDBOX active again'
        assertRenderFailure(exitCode)
        !stdout().contains(SECRET_TEXT)
        !stderr().isEmpty()
        SecurityUtils.getSecurityProfile() == SecurityProfile.SANDBOX

        where:
        directive       | useLocalFile
        'a !include'    | true
        'a !includeurl' | false
    }
}
