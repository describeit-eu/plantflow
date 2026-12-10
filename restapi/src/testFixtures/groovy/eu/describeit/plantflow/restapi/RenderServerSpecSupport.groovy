package eu.describeit.plantflow.restapi

import eu.describeit.plantflow.ActivityDiagramParser
import eu.describeit.plantflow.Marshaller
import eu.describeit.plantflow.render.PetriNetRenderer
import eu.describeit.plantflow.render.PlantUmlExplainer
import eu.describeit.plantflow.render.PlantUmlRenderer
import eu.describeit.plantflow.render.RenderEnvelope
import eu.describeit.plantflow.render.RenderOutcome
import eu.describeit.plantflow.render.RenderSpecSupport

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
 * three per-artifact POST contracts. The {@code serve}-command seams (arg
 * parsing, forked {@code serve} JVMs, the listening-address line) live in the
 * cli subproject's {@code ServeSpecSupport}, which extends this base.
 */
abstract class RenderServerSpecSupport extends RenderSpecSupport {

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
     * envelope {@code {\"svg\": \"<svg …>\"}} — no {@code error} key; returns the body.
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
     * {@code {\"error\": {\"line\": ..., \"message\": ...}}} — no {@code svg} key; returns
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

    // --- lifecycle assertions -----------------------------------------------------------------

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
