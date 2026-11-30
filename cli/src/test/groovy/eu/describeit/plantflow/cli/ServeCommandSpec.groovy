package eu.describeit.plantflow.cli

import groovy.cli.picocli.OptionAccessor
import spock.lang.Subject
import spock.lang.Unroll

import java.net.ConnectException
import java.net.Socket
import java.util.concurrent.CountDownLatch

/**
 * Unit spec for the {@code serve} subcommand (ticket #83, ADR-0013): the
 * {@code --port} parsing table, the {@code run} lifecycle (start, print the
 * listening address, usage error, bind failure) and the
 * block-until-interrupted / shutdown-hook seam. The interrupt paths are driven
 * by interrupting the test thread, so no real Ctrl+C is needed.
 */
@Subject(ServeCommand)
class ServeCommandSpec extends CliSpecSupport {

    // --- parsePort ---------------------------------------------------------------------

    @Unroll
    def 'parsePort accepts "#raw" as #expected'() {
        expect:
        invokeStatic(ServeCommand, 'parsePort', raw) == expected

        where:
        raw      | expected
        null     | ServeCommand.DEFAULT_PORT
        '0'      | 0
        '65535'  | 65535
        ' 8080 ' | 8080
        '42'     | 42
    }

    @Unroll
    def 'parsePort rejects "#raw" with a usage error naming --port'() {
        when:
        invokeStatic(ServeCommand, 'parsePort', raw)

        then:
        RunOptionsParser.UsageError e = thrown()
        e.message.contains("--${CliDefinition.OPT_PORT}")

        where:
        raw << ['abc', '-1', '', '  ', '65536', '99999', '99999999999999999999']
    }

    // --- run: lifecycle ------------------------------------------------------------------

    def 'run starts the Render Server, prints the listening address and returns 0 once interrupted'() {
        given: 'the test thread is already interrupted, so blockUntilInterrupted returns immediately'
        OptionAccessor options = parseArgs('serve', '--port', '0')
        Thread.currentThread().interrupt()

        when:
        int exitCode = ServeCommand.run(options, outStream(), errStream())

        then:
        exitCode == PlantFlowCli.EXIT_SUCCESS
        stdout().trim() ==~ /Render Server listening on http:\/\/127\.0\.0\.1:\d+/
        stderr().isEmpty()

        cleanup:
        Thread.interrupted()
    }

    def 'run honours --host in the printed listening address'() {
        given:
        OptionAccessor options = parseArgs('serve', '--host', 'localhost', '--port', '0')
        Thread.currentThread().interrupt()

        when:
        int exitCode = ServeCommand.run(options, outStream(), errStream())

        then:
        exitCode == PlantFlowCli.EXIT_SUCCESS
        stdout().trim().startsWith('Render Server listening on http://localhost:')

        cleanup:
        Thread.interrupted()
    }

    def 'run exits 2 with a usage error for an invalid --port and starts nothing'() {
        given:
        OptionAccessor options = parseArgs('serve', '--port', 'abc')

        when:
        int exitCode = ServeCommand.run(options, outStream(), errStream())

        then:
        exitCode == PlantFlowCli.EXIT_USAGE
        stderr().contains("--${CliDefinition.OPT_PORT}")
        stdout().isEmpty()
    }

    def 'run exits 1 with the bind reason when the address is already taken'() {
        given: 'a first server occupying an ephemeral port'
        RenderServer blocker = new RenderServer('127.0.0.1', 0)
        blocker.start()
        OptionAccessor options = parseArgs('serve', '--port', blocker.port.toString())

        when:
        int exitCode = ServeCommand.run(options, outStream(), errStream())

        then:
        exitCode == PlantFlowCli.EXIT_FAILURE
        stderr().contains("Cannot start the Render Server on http://127.0.0.1:${blocker.port}")
        stdout().isEmpty()

        cleanup:
        blocker.stop()
    }

    // --- blockUntilInterrupted / shutdown hook --------------------------------------------

    def 'blockUntilInterrupted returns when the thread is interrupted and stops the server'() {
        given:
        RenderServer server = new RenderServer('127.0.0.1', 0)
        server.start()
        int port = server.port
        Thread.currentThread().interrupt()

        when:
        invokeStatic(ServeCommand, 'blockUntilInterrupted', server)

        then: 'it returns normally and the listener is closed'
        noExceptionThrown()
        when:
        Socket socket = new Socket('127.0.0.1', port)
        socket.close()
        then:
        thrown(ConnectException)

        cleanup:
        Thread.interrupted()
        server.stop()
    }

    def 'awaitStopped returns when the latch counts down (the JVM-shutdown path) without stopping the server'() {
        given:
        RenderServer server = Mock(RenderServer)
        CountDownLatch stopped = new CountDownLatch(1)
        Thread worker = Thread.start {
            ServeCommand.awaitStopped(stopped, server)
        }

        when: 'the latch counts down while the worker awaits, as the shutdown hook would'
        stopped.countDown()
        worker.join(10_000)

        then: 'the worker finished and the server was not stopped'
        !worker.alive
        0 * server.stop()
    }

    def 'the shutdown hook stops the server and releases the latch'() {
        given:
        RenderServer server = Mock(RenderServer)
        CountDownLatch stopped = new CountDownLatch(1)

        when: 'the hook body runs (as the JVM would run it at shutdown)'
        ServeCommand.shutdownHook(server, stopped).run()

        then:
        stopped.count == 0
        1 * server.stop()
    }
}
