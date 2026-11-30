package eu.describeit.plantflow.cli

import eu.describeit.plantflow.Marshaller
import groovy.cli.picocli.OptionAccessor
import spock.lang.Subject
import spock.lang.Unroll

import java.net.ConnectException
import java.net.Socket
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger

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

    def 'run serves render requests while blocked, and returns 0 only after the thread is interrupted'() {
        given: 'run executes on a worker thread so the test can talk to the server while it blocks'
        OptionAccessor options = parseArgs('serve', '--port', '0')
        AtomicInteger exitCode = new AtomicInteger(-1)
        Thread worker = Thread.start {
            exitCode.set(ServeCommand.run(options, outStream(), errStream()))
        }

        when: 'the listening address is printed'
        String address = waitForListeningAddress(15_000)

        then: 'the server was really started: POST /api/render answers 200 with an SVG'
        address ==~ /http:\/\/127\.0\.0\.1:\d+/
        HttpResponse<String> response = postRender(address, Marshaller.toJson([source: SEQUENTIAL_PUML]))
        response.statusCode() == 200
        Marshaller.fromJson(response.body(), Map).svg.startsWith('<svg')

        and: 'run is still blocked in blockUntilInterrupted'
        worker.alive

        when: 'the worker thread is interrupted'
        worker.interrupt()
        worker.join(10_000)

        then: 'run returned the success exit code and printed no error'
        !worker.alive
        exitCode.get() == PlantFlowCli.EXIT_SUCCESS
        stderr().isEmpty()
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

    def 'blockUntilInterrupted registers its shutdown hook with the Runtime (removeShutdownHook finds it)'() {
        given: 'the test thread is already interrupted, so blockUntilInterrupted returns at once'
        RenderServer server = new RenderServer('127.0.0.1', 0)
        server.start()
        Thread.currentThread().interrupt()

        when:
        Thread hook = invokeStatic(ServeCommand, 'blockUntilInterrupted', server) as Thread

        then: 'the hook was really registered: removeShutdownHook reports true and unregisters it'
        hook != null
        Runtime.getRuntime().removeShutdownHook(hook)

        cleanup:
        Thread.interrupted()
        server.stop()
    }

    def 'awaitStopped re-sets the interrupt status when the awaiting thread is interrupted'() {
        given:
        RenderServer server = Mock(RenderServer)
        CountDownLatch stopped = new CountDownLatch(1)
        Thread.currentThread().interrupt()

        when:
        ServeCommand.awaitStopped(stopped, server)

        then: 'await() cleared the interrupt status and interrupt() restored it (interrupted() reads and clears)'
        Thread.currentThread().interrupted()
        1 * server.stop()

        cleanup:
        Thread.interrupted()
    }

    // --- helpers ---------------------------------------------------------------------------

    /** Polls stdout until the "Render Server listening on ..." line appears and returns the address. */
    private String waitForListeningAddress(long timeoutMillis) {
        String prefix = 'Render Server listening on '
        long deadline = System.currentTimeMillis() + timeoutMillis
        while (System.currentTimeMillis() < deadline) {
            String out
            synchronized (outBuffer) {
                out = outBuffer.toString('UTF-8')
            }
            String line = out.readLines().find { String l -> l.startsWith(prefix) }
            if (line != null) {
                return line.substring(prefix.length()).trim()
            }
            Thread.sleep(50)
        }
        throw new AssertionError("no listening address printed within ${timeoutMillis} ms; stdout so far: ${stdout()}")
    }

    private static HttpResponse<String> postRender(String address, String body) {
        HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build()
        HttpRequest request = HttpRequest.newBuilder(URI.create("${address}/api/render"))
                .timeout(Duration.ofSeconds(5))
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .header('Content-Type', 'application/json')
                .build()
        return client.send(request, HttpResponse.BodyHandlers.ofString())
    }
}
