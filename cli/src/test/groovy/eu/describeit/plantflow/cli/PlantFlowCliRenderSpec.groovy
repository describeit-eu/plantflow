package eu.describeit.plantflow.cli

import eu.describeit.plantflow.cli.render.RenderSpecSupport
import net.sourceforge.plantuml.security.SecurityProfile
import net.sourceforge.plantuml.security.SecurityUtils
import spock.lang.Subject
import spock.lang.Unroll

/**
 * Behavioural spec for the {@code render <file.puml>} subcommand (ticket #91,
 * spec #90, tracer bullet for the plantuml kind): drives the primary test seam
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
        given:
        File puml = writePuml('valid.puml', SEQUENTIAL_PUML)

        when:
        int exitCode = runCli('render', puml.path)

        then:
        exitCode == 0
        stderr().isEmpty()
        stdout().trim().startsWith('<svg')
        stdout().contains('Hello world')
        stdout().contains('groovy goodness')
    }

    def 'render is blind: a source the PlantFlow parser would reject still renders (ADR-0013 render only)'() {
        when:
        int exitCode = runPuml('render', 'not-an-activity-diagram.puml', INVALID_PUML)

        then:
        exitCode == 0
        stderr().isEmpty()
        stdout().trim().startsWith('<svg')
    }

    @Unroll
    def 'render accepts the global --json option without a usage error and prints the SVG (json: #json)'() {
        given:
        File puml = writePuml('valid.puml', SEQUENTIAL_PUML)

        when:
        int exitCode = runCli('render', puml.path, *jsonArgs(json))

        then: 'the render-specific JSON envelope is a later ticket; the SVG goes to stdout as-is'
        exitCode == 0
        stdout().trim().startsWith('<svg')
        stdout().contains('Hello world')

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

    // --- PlantUML syntax errors: exit 1, line + message on stderr, no SVG on stdout ---

    def 'a PlantUML syntax error exits 1 with the 1-based line and message on stderr and no SVG on stdout'() {
        when:
        int exitCode = runPuml('render', 'broken.puml', SYNTAX_ERROR_PUML)

        then:
        exitCode == 1
        stderr().contains('line 3')
        stderr().contains('Syntax Error')
        stdout().isEmpty()
    }

    def 'a source without @startuml exits 1 with the message and no line, and no SVG on stdout'() {
        when:
        int exitCode = runPuml('render', 'plain.puml', 'hello world')

        then:
        exitCode == 1
        stderr().contains('No @startuml')
        !stderr().contains('line')
        stdout().isEmpty()
    }

    // --- unreadable / missing file: the same report as validate/inspect --------------

    @Unroll
    def 'a missing file exits 1 with the same unreadable-file report as validate (json: #json)'() {
        given:
        String missing = tempDir.resolve('no-such-file.puml').toString()

        when:
        int exitCode = runCli('render', missing, *jsonArgs(json))

        then:
        exitCode == 1
        if (json) {
            parsedStdout().error.contains('Cannot read file')
            parsedStdout().error.contains(missing)
        } else {
            stderr().contains('Cannot read file')
            stderr().contains(missing)
            stdout().isEmpty()
        }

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
        exitCode == 1
        stderr().contains('Cannot read file')
        stdout().isEmpty()
    }

    // --- usage errors (exit 2) ---------------------------------------------------------

    def 'render without a .puml argument exits 2 and prints usage'() {
        when:
        int exitCode = runCli('render')

        then:
        assertUsageError(exitCode, 'Missing <file.puml>')
    }

    def 'render with an extra positional argument exits 2 and prints usage'() {
        given:
        File puml = writePuml('valid.puml', SEQUENTIAL_PUML)

        when:
        int exitCode = runCli('render', puml.path, 'extra.puml')

        then:
        assertUsageError(exitCode, "Unexpected argument: 'extra.puml'")
    }

    @Unroll
    def 'an option that does not apply to render exits 2 and prints usage (#optionArgs)'() {
        given:
        File puml = writePuml('valid.puml', SEQUENTIAL_PUML)

        when:
        int exitCode = runCli('render', puml.path, *optionArgs)

        then:
        assertUsageError(exitCode, "Option '${optionArgs[0]}' is not applicable to subcommand 'render'")

        where:
        optionArgs << [['--token', '{}'], ['--host', '0.0.0.0'], ['--max-steps', '5'], ['--trace']]
    }

    // --- registration and usage footer --------------------------------------------------

    def 'render is registered with the global options only and takes a <file.puml> argument'() {
        given:
        CliDefinition definition = new CliDefinition()

        expect:
        definition.isSubcommand('render')
        definition.subcommands().containsAll(['validate', 'inspect', 'run', 'render', 'serve'])
        definition.applicableOptions('render') == (CliDefinition.GLOBAL_OPTIONS as Set)
        CliDefinition.takesFileArg('render')
    }

    def '--help lists render <file.puml> in the usage footer next to the other subcommands'() {
        when:
        int exitCode = runCli('--help')

        then:
        exitCode == 0
        stdout().readLines().any { String line -> line.trim() == 'render <file.puml>' }
        stdout().readLines().any { String line -> line.trim() == 'validate <file.puml>' }
        stdout().readLines().any { String line -> line.trim() == 'inspect <file.puml>' }
        stdout().readLines().any { String line -> line.trim() == 'run <file.puml>' }
        stdout().readLines().any { String line -> line.trim() == 'serve' }
    }

    // --- ticket #91 / #84: the SANDBOX security profile is enforced on every render -----

    def 'render succeeds under an active permissive profile because the renderer enforces SANDBOX itself'() {
        given: 'a permissive profile installed, as a PLANTUML_SECURITY_PROFILE env var would set'
        installPermissiveProfile()
        File puml = writePuml('valid.puml', SEQUENTIAL_PUML)

        when:
        int exitCode = runCli('render', puml.path)

        then:
        exitCode == 0
        stdout().trim().startsWith('<svg')
        SecurityUtils.getSecurityProfile() == SecurityProfile.SANDBOX
    }

    @Unroll
    def 'render refuses #directive even with a permissive profile active and never renders it unsandboxed'() {
        given: 'a permissive profile installed, as an operator env var would set'
        installPermissiveProfile()
        String source = useLocalFile ? includeLocalFileSource(writePuml('secret.txt', SECRET_TEXT)) : INCLUDEURL_SOURCE
        File puml = writePuml('include.puml', source)

        when:
        int exitCode = runCli('render', puml.path)

        then: 'exit 1, an error on stderr, no SVG and no leaked content on stdout, SANDBOX active again'
        exitCode == 1
        !stdout().contains('<svg')
        !stdout().contains(SECRET_TEXT)
        !stderr().isEmpty()
        SecurityUtils.getSecurityProfile() == SecurityProfile.SANDBOX

        where:
        directive       | useLocalFile
        'a !include'    | true
        'a !includeurl' | false
    }
}
