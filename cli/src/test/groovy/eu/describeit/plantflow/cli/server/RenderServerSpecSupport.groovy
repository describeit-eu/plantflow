package eu.describeit.plantflow.cli.server

import eu.describeit.plantflow.ActivityDiagramParser
import eu.describeit.plantflow.Marshaller
import eu.describeit.plantflow.cli.CliDefinition
import eu.describeit.plantflow.cli.ServeCommand
import eu.describeit.plantflow.cli.render.PetriNetRenderer
import eu.describeit.plantflow.cli.render.PlantUmlExplainer
import eu.describeit.plantflow.cli.render.PlantUmlRenderer
import eu.describeit.plantflow.cli.render.RenderEnvelope
import eu.describeit.plantflow.cli.render.RenderOutcome
import eu.describeit.plantflow.cli.render.RenderSpecSupport
import groovy.cli.picocli.OptionAccessor

import java.net.ConnectException
import java.net.Socket
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

/**
 * Shared base for the Render Server specs (ticket #83, ADR-0013; per-artifact
 * endpoints of spec #111, ticket #113): starts an in-process {@link RenderServer}
 * on an ephemeral loopback port (stopped again in {@code cleanup}), drives it
 * over HTTP with bounded timeouts, and offers the response assertions of the
 * three per-artifact POST contracts plus the {@code serve} seams (the
 * listening-address line, {@code serve} arg parsing, forked {@code serve}
 * JVMs, running {@code serve} on an interrupted thread).
 * The {@code serve}-command specs use the same base for the HTTP seam.
 */
abstract class RenderServerSpecSupport extends RenderSpecSupport {

    /** The stdout prefix of the {@code serve} listening-address line. */
    protected static final String LISTENING_PREFIX = 'Render Server listening on '

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(10)
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(30)

    /** The server under test, started via {@link #startServer} and stopped in {@code cleanup}. */
    protected RenderServer server

    /** Forked {@code serve} processes started via {@link #forkServe}, killed again in {@code cleanup}. */
    private final List<Process> forkedProcesses = []

    def cleanup() {
        forkedProcesses.each { Process process -> killProcess(process) }
        forkedProcesses.clear()
        server?.stop()
    }

    // --- server lifecycle -----------------------------------------------------------------

    /** Starts a {@link RenderServer} on an ephemeral loopback port via the two-arg host/port constructor (default {@link PlantUmlRenderer}). */
    protected RenderServer startServer() {
        server = new RenderServer('127.0.0.1', 0)
        server.start()
        return server
    }

    /** Starts a {@link RenderServer} on an ephemeral loopback port with the given renderer (three-arg constructor). */
    protected RenderServer startServer(PlantUmlRenderer renderer) {
        server = new RenderServer('127.0.0.1', 0, renderer)
        server.start()
        return server
    }

    /** Starts a {@link RenderServer} on an ephemeral loopback port with the injected renderer, Petri Net Renderer and parser (ticket #99 seam). */
    protected RenderServer startServer(PlantUmlRenderer renderer, PetriNetRenderer petriNetRenderer, ActivityDiagramParser parser) {
        server = new RenderServer('127.0.0.1', 0, renderer, petriNetRenderer, parser)
        server.start()
        return server
    }

    /** Starts a {@link RenderServer} on an ephemeral loopback port with the injected renderer, Petri Net Renderer, parser and explainer, composed into the three endpoint handlers (spec #111, ticket #113). */
    protected RenderServer startServer(PlantUmlRenderer renderer, PetriNetRenderer petriNetRenderer, ActivityDiagramParser parser, PlantUmlExplainer explainer) {
        server = new RenderServer('127.0.0.1', 0,
                new RenderHandler(RenderServer.DIAGRAM_RENDER_PATH, new DiagramRenderStep(renderer)),
                new RenderHandler(RenderServer.PETRINET_RENDER_PATH, new PetriNetRenderStep(petriNetRenderer, parser)),
                new RenderHandler(RenderServer.DIAGRAM_EXPLAIN_PATH, new DiagramExplainStep(explainer)))
        server.start()
        return server
    }

    /** Stubbed petrinet steps that succeed: the parser compiles any source to the sequential net, the Petri Net Renderer renders '<svg>net</svg>'. */
    protected PetriNetRenderer stubbedPetriNetRenderer() {
        return Stub(PetriNetRenderer) { render(_) >> RenderOutcome.success('<svg>net</svg>') }
    }

    /** A stubbed parser that compiles any source to the sequential net. */
    protected ActivityDiagramParser stubbedParser() {
        return Stub(ActivityDiagramParser) { parse(_) >> sequentialNet() }
    }

    /** A stubbed explainer (ticket #106 seam): one located entry, in the PicoMcp shape of ticket #105. */
    protected PlantUmlExplainer stubbedExplainer() {
        return Stub(PlantUmlExplainer) {
            explain(_) >> [[(PlantUmlExplainer.KEY_INPUT): ['@startuml'], (PlantUmlExplainer.KEY_EXPLAIN): 'starts the diagram', (PlantUmlExplainer.KEY_LINE_NUMBER): 1]]
        }
    }

    // --- HTTP requests to the per-artifact endpoints -----------------------------------------

    /** Sends {@code method} with {@code body} to {@code path} on the running {@link #server}. */
    protected HttpResponse<String> send(String path, String method, String body) {
        return sendTo(server.address, path, method, body)
    }

    /** POSTs {@code body} to {@code path} on the running {@link #server}. */
    protected HttpResponse<String> post(String path, String body) {
        return send(path, 'POST', body)
    }

    /** POSTs the JSON of {@code payload} to {@code path} on the running {@link #server}. */
    protected HttpResponse<String> postJson(String path, Map<String, ?> payload) {
        return post(path, Marshaller.toJson(payload))
    }

    /** Sends {@code method} with {@code body} to {@code baseUrl}{@code path}; the timeouts make a broken server fail instead of hanging the test. */
    protected static HttpResponse<String> sendTo(String baseUrl, String path, String method, String body) {
        HttpRequest request = HttpRequest.newBuilder(URI.create("${baseUrl}${path}"))
                .timeout(REQUEST_TIMEOUT)
                .method(method, HttpRequest.BodyPublishers.ofString(body))
                .header('Content-Type', 'application/json')
                .build()
        HttpClient client = HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).build()
        return client.send(request, HttpResponse.BodyHandlers.ofString())
    }

    // --- response assertions -----------------------------------------------------------------

    /**
     * Asserts a 200 render-endpoint response (spec #111, ticket #113): a bare SVG
     * envelope {@code {"svg": "<svg …>"}} — no {@code error} key; returns the body.
     */
    protected static Map assertSvgSuccessResponse(HttpResponse<String> response) {
        assert response.statusCode() == 200
        assert response.headers().firstValue('Content-Type').orElse('').startsWith('application/json')
        Map body = jsonBody(response)
        assert body.containsKey(RenderEnvelope.KEY_SVG)
        assert !body.containsKey(RenderEnvelope.KEY_ERROR)
        String svg = body[RenderEnvelope.KEY_SVG] as String
        assert svg != null && svg.startsWith('<svg')
        return body
    }

    /**
     * Asserts a 422/500 render-endpoint response: the bare error envelope
     * {@code {"error": {"line": ..., "message": ...}}} — no {@code svg} key; returns
     * the {@code error} map.
     */
    protected static Map assertArtifactErrorResponse(HttpResponse<String> response, int expectedStatus) {
        assert response.statusCode() == expectedStatus
        assert response.headers().firstValue('Content-Type').orElse('').startsWith('application/json')
        Map body = jsonBody(response)
        assert body.containsKey(RenderEnvelope.KEY_ERROR)
        assert !body.containsKey(RenderEnvelope.KEY_SVG)
        Map error = body[RenderEnvelope.KEY_ERROR] as Map
        assert error != null && error.containsKey(RenderEnvelope.KEY_LINE) && error.containsKey(RenderEnvelope.KEY_MESSAGE)
        return error
    }

    /** Asserts a 200 explain-endpoint response: the body is a bare JSON array; returns it. */
    protected static List assertExplanationResponse(HttpResponse<String> response) {
        assert response.statusCode() == 200
        assert response.headers().firstValue('Content-Type').orElse('').startsWith('application/json')
        List body = Marshaller.fromJson(response.body(), List)
        assert body != null
        return body
    }

    /** Asserts an error response with the given status and a flat JSON {@code error.message} body (400/405/413/404 transport errors — no {@code svg} key); returns the body. */
    protected static Map assertErrorResponse(HttpResponse<String> response, int expectedStatus) {
        assert response.statusCode() == expectedStatus
        assert response.headers().firstValue('Content-Type').orElse('').startsWith('application/json')
        Map body = jsonBody(response)
        assert body.containsKey('error')
        assert !body.containsKey(RenderEnvelope.KEY_SVG)
        Map error = body['error'] as Map
        assert error != null && error.containsKey(RenderEnvelope.KEY_MESSAGE)
        return body
    }

    /** Parses a response body as a JSON object. */
    protected static Map jsonBody(HttpResponse<String> response) {
        return Marshaller.fromJson(response.body(), Map)
    }

    // --- serve seams --------------------------------------------------------------------------

    /** Parses {@code serve} plus {@code extraArgs} with the real {@link CliDefinition} (see {@link #parseArgs}). */
    protected OptionAccessor parseServeArgs(String... extraArgs) {
        return parseArgs((['serve'] + extraArgs.toList()) as String[])
    }

    /**
     * Runs {@code body} with the current thread's interrupt flag set (cleared again
     * afterwards), so blocking seams return immediately; returns the body's result.
     */
    protected static Object withInterruptFlag(Closure<?> body) {
        Thread.currentThread().interrupt()
        try {
            return body.call()
        } finally {
            Thread.interrupted()
        }
    }

    /**
     * Runs {@code serve} (plus {@code extraArgs}) on the current, already interrupted
     * thread, so {@link ServeCommand#run} returns right after starting the server;
     * returns the exit code and clears the interrupt flag again.
     */
    protected int runServeOnInterruptedThread(String... extraArgs) {
        OptionAccessor options = parseServeArgs(extraArgs)
        return withInterruptFlag { ServeCommand.run(options, outStream(), errStream()) } as int
    }

    /**
     * A forked {@code serve} JVM together with the listening address it printed.
     * The process is killed again in {@code cleanup}.
     */
    protected static final class ForkedServe {
        final Process process
        final String address

        ForkedServe(Process process, String address) {
            this.process = process
            this.address = address
        }
    }

    /**
     * Forks {@code serve --port 0} (plus {@code extraArgs}) in a new JVM, waits for
     * its listening-address line and returns the process and the address; the
     * process is killed again in {@code cleanup}.
     */
    protected ForkedServe forkServe(String... extraArgs) {
        return forkServeWithEnv(Collections.emptyMap(), extraArgs)
    }

    /**
     * Like {@link #forkServe}, with extra environment variables for the forked JVM
     * (e.g. an operator-set {@code PLANTUML_SECURITY_PROFILE}).
     */
    protected ForkedServe forkServeWithEnv(Map<String, String> env, String... extraArgs) {
        Process process = forkCli(env, (['serve', '--port', '0'] + extraArgs.toList()) as String[])
        forkedProcesses << process
        try {
            return new ForkedServe(process, readListeningAddress(process))
        } catch (Throwable failure) {
            forkedProcesses.remove(process)
            killProcess(process)
            throw failure
        }
    }

    /** The listening address carried by {@code line}, or null when the line is not the listening-address line. */
    protected static String listeningAddressFrom(String line) {
        return line != null && line.startsWith(LISTENING_PREFIX) ? line.substring(LISTENING_PREFIX.length()).trim() : null
    }

    /** Polls stdout until the {@code serve} listening-address line appears and returns the address. */
    protected String waitForListeningAddress(long timeoutMillis) {
        long deadline = System.currentTimeMillis() + timeoutMillis
        while (System.currentTimeMillis() < deadline) {
            String out
            synchronized (outBuffer) {
                out = outBuffer.toString('UTF-8')
            }
            String address = out.readLines().findResult { String line -> listeningAddressFrom(line) }
            if (address != null) {
                return address
            }
            Thread.sleep(50)
        }
        throw new AssertionError("no listening address printed within ${timeoutMillis} ms; stdout so far: ${stdout()}")
    }

    /** Reads the stdout lines of a forked {@code serve} process until the listening-address line appears. */
    private static String readListeningAddress(Process process) {
        BufferedReader reader = new BufferedReader(new InputStreamReader(process.inputStream, 'UTF-8'))
        String line = reader.readLine()
        while (line != null && listeningAddressFrom(line) == null) {
            line = reader.readLine()
        }
        String address = listeningAddressFrom(line)
        assert address != null: 'the forked serve process printed no listening address (exit or hang)'
        return address
    }

    /** Asserts that {@code host:port} no longer accepts connections (the listener is closed). */
    protected static void assertConnectionsRefused(String host, int port) {
        try {
            new Socket(host, port).close()
            assert false: "expected ${host}:${port} to refuse connections, but a socket connected"
        } catch (ConnectException expected) {
            // connection refused: the listener is closed
        }
    }
}
