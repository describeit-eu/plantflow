package eu.describeit.plantflow.cli

import eu.describeit.plantflow.Marshaller
import eu.describeit.plantflow.cli.server.RenderServer
import eu.describeit.plantflow.cli.server.RenderServerSpecSupport
import groovy.cli.picocli.OptionAccessor
import spock.lang.Subject
import spock.lang.Timeout

import java.net.http.HttpResponse
import java.util.concurrent.TimeUnit

/**
 * Behavioural spec for the {@code serve} subcommand (ticket #83, ADR-0013):
 * the picocli wiring (help listing, per-subcommand option applicability, usage
 * errors) plus a forked-JVM end-to-end run proving that {@code serve} prints
 * its listening address and keeps serving until interrupted.
 */
@Subject([PlantFlowCli, CliDefinition, ServeCommand])
class PlantFlowCliServeSpec extends RenderServerSpecSupport {

    // --- discovery: --help lists serve and its options ------------------------------

    def '--help exits 0 and lists serve with --host and --port'() {
        when:
        int exitCode = runCli('--help')

        then:
        exitCode == 0
        stdout().contains('serve')
        stdout().contains('--host')
        stdout().contains('--port')
        stdout().contains('validate')
        stdout().contains('inspect')
        stdout().contains('run')
    }

    def 'serve --help exits 0 and prints usage'() {
        when:
        int exitCode = runCli('serve', '--help')

        then:
        exitCode == 0
        stdout().contains('Usage: plantflow')
    }

    // --- CliDefinition registry (per-subcommand option applicability) ---------------

    def 'serve is registered with the global options plus --host and --port'() {
        given:
        CliDefinition definition = new CliDefinition()

        expect:
        definition.isSubcommand('serve')
        definition.subcommands().containsAll(['validate', 'inspect', 'run', 'serve'])
        definition.applicableOptions('serve') == (CliDefinition.GLOBAL_OPTIONS + CliDefinition.SERVE_ONLY_OPTIONS) as Set
        definition.applicableOptions('serve').containsAll(['host', 'port'])
        !definition.applicableOptions('validate').contains('host')
        !definition.applicableOptions('run').contains('port')
    }

    def 'takesFileArg is false only for serve; the usage footer shows no <file.puml> for serve'() {
        expect:
        !CliDefinition.takesFileArg(CliDefinition.CMD_SERVE)
        CliDefinition.takesFileArg(CliDefinition.CMD_VALIDATE)
        CliDefinition.takesFileArg(CliDefinition.CMD_INSPECT)
        CliDefinition.takesFileArg(CliDefinition.CMD_RUN)

        when:
        int exitCode = runCli('--help')

        then:
        exitCode == 0
        stdout().readLines().any { String line -> line.trim() == 'serve' }
        stdout().readLines().any { String line -> line.trim() == "${CliDefinition.CMD_RUN} <file.puml>" }
    }

    // --- usage errors (exit 2) --------------------------------------------------------

    def 'serve with a file argument exits 2 as an unexpected argument'() {
        when:
        int exitCode = runCli('serve', 'flow.puml')

        then:
        assertUsageError(exitCode, "Unexpected argument: 'flow.puml'")
    }

    def 'a run-only option with serve exits 2 as not applicable'() {
        when:
        int exitCode = runCli('serve', '--token', '{}')

        then:
        assertUsageError(exitCode, "Option '--token' is not applicable to subcommand 'serve'")
    }

    def 'a serve-only option with validate exits 2 as not applicable'() {
        given:
        File puml = writePuml('valid.puml', SEQUENTIAL_PUML)

        when:
        int exitCode = runCli('validate', puml.path, '--host', '0.0.0.0')

        then:
        assertUsageError(exitCode, "Option '--host' is not applicable to subcommand 'validate'")
    }

    def 'a serve-only option with run exits 2 as not applicable'() {
        given:
        File puml = writePuml('valid.puml', SEQUENTIAL_PUML)

        when:
        int exitCode = runCli('run', puml.path, '--port', '9999')

        then:
        assertUsageError(exitCode, "Option '--port' is not applicable to subcommand 'run'")
    }

    def 'serve with a non-numeric --port exits 2 with a usage error and does not start'() {
        when:
        int exitCode = runCli('serve', '--port', 'abc')

        then:
        assert exitCode == PlantFlowCli.EXIT_USAGE
        stderr().contains('--port')
    }

    def 'serve with an out-of-range --port exits 2 with a usage error and does not start'() {
        when:
        int exitCode = runCli('serve', '--port', '99999')

        then:
        assert exitCode == PlantFlowCli.EXIT_USAGE
        stderr().contains('--port')
    }

    // --- dispatch: defensive default for an unregistered subcommand -----------------------

    def 'dispatch falls back to EXIT_USAGE for an unregistered subcommand'() {
        given:
        File puml = writePuml('valid.puml', SEQUENTIAL_PUML)
        OptionAccessor options = parseServeArgs()

        when:
        int exitCode = invokeStatic(PlantFlowCli, 'dispatch', 'bogus', puml.path, options, outStream(), errStream()) as int

        then:
        exitCode == PlantFlowCli.EXIT_USAGE
    }

    // --- end-to-end in a forked JVM: serve starts, prints the address, serves until killed

    @Timeout(value = 120, unit = TimeUnit.SECONDS)
    def 'serve in a forked JVM prints its listening address, serves the per-artifact endpoints and runs until killed'() {
        given: 'a forked plantflow serve on an ephemeral port'
        ForkedServe serve = forkServe()

        when: 'the server answers render requests'
        HttpResponse<String> rendered = sendTo(serve.address, RenderServer.DIAGRAM_RENDER_PATH, 'POST', Marshaller.toJson([source: SEQUENTIAL_PUML]))

        then: 'the address was printed and the per-artifact contract answers'
        serve.address ==~ /http:\/\/127\.0\.0\.1:\d+/
        assertSvgSuccessResponse(rendered)
        assertErrorResponse(sendTo(serve.address, RenderServer.DIAGRAM_RENDER_PATH, 'POST', '{not json'), 400)
        assertErrorResponse(sendTo(serve.address, RenderServer.DIAGRAM_RENDER_PATH, 'GET', ''), 405)
        sendTo(serve.address, '/api/render', 'POST', Marshaller.toJson([source: SEQUENTIAL_PUML])).statusCode() == 404

        and: 'the process is still running (serves until interrupted)'
        serve.process.isAlive()
    }

    @Timeout(value = 120, unit = TimeUnit.SECONDS)
    def 'serve --host is honoured: the forked JVM prints the requested host in the listening address'() {
        given: 'a forked plantflow serve bound to another loopback address on an ephemeral port'
        ForkedServe serve = forkServe('--host', '127.0.0.2')

        expect:
        serve.address ==~ /http:\/\/127\.0\.0\.2:\d+/
        serve.process.isAlive()
    }
}
