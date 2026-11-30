package eu.describeit.plantflow.cli

import eu.describeit.plantflow.Marshaller
import groovy.cli.picocli.OptionAccessor

import java.net.ConnectException
import java.net.Socket
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

/**
 * Shared base for the Render Server specs (ticket #83, ADR-0013): starts an
 * in-process {@link RenderServer} on an ephemeral loopback port (stopped again
 * in {@code cleanup}), drives it over HTTP with bounded timeouts, and offers
 * the response assertions of the {@code POST /api/render} contract plus the
 * {@code serve} seams (the listening-address line, {@code serve} arg parsing).
 * The {@code serve}-command specs use the same base for the HTTP seam.
 */
abstract class RenderServerSpecSupport extends CliSpecSupport {

    /** The stdout prefix of the {@code serve} listening-address line. */
    protected static final String LISTENING_PREFIX = 'Render Server listening on '

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(10)
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(30)

    /** The server under test, started via {@link #startServer} and stopped in {@code cleanup}. */
    protected RenderServer server

    def cleanup() {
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

    // --- HTTP requests to /api/render -------------------------------------------------------

    /** Sends {@code method} with {@code body} to the running {@link #server}. */
    protected HttpResponse<String> send(String method, String body) {
        return sendTo(server.address, method, body)
    }

    /** POSTs {@code body} to the running {@link #server}. */
    protected HttpResponse<String> post(String body) {
        return send('POST', body)
    }

    /** POSTs the JSON of {@code payload} to the running {@link #server}. */
    protected HttpResponse<String> postJson(Map<String, ?> payload) {
        return post(Marshaller.toJson(payload))
    }

    /** Sends {@code method} with {@code body} to {@code baseUrl}{@link RenderServer#RENDER_PATH}; the timeouts make a broken server fail instead of hanging the test. */
    protected static HttpResponse<String> sendTo(String baseUrl, String method, String body) {
        HttpRequest request = HttpRequest.newBuilder(URI.create("${baseUrl}${RenderServer.RENDER_PATH}"))
                .timeout(REQUEST_TIMEOUT)
                .method(method, HttpRequest.BodyPublishers.ofString(body))
                .header('Content-Type', 'application/json')
                .build()
        HttpClient client = HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).build()
        return client.send(request, HttpResponse.BodyHandlers.ofString())
    }

    // --- response assertions -----------------------------------------------------------------

    /** Asserts a 200 JSON response carrying an SVG document and no error; returns the SVG. */
    protected static String assertSvgResponse(HttpResponse<String> response) {
        assert response.statusCode() == 200
        assert response.headers().firstValue('Content-Type').orElse('').startsWith('application/json')
        Map body = jsonBody(response)
        assert !body.containsKey('error')
        String svg = body.svg as String
        assert svg != null && svg.startsWith('<svg')
        return svg
    }

    /** Asserts an error response with the given status, a JSON {@code error} body and no {@code svg}; returns the body. */
    protected static Map assertErrorResponse(HttpResponse<String> response, int expectedStatus) {
        assert response.statusCode() == expectedStatus
        assert response.headers().firstValue('Content-Type').orElse('').startsWith('application/json')
        Map body = jsonBody(response)
        assert body.containsKey('error')
        assert !body.containsKey('svg')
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
    protected static String readListeningAddress(Process process) {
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
