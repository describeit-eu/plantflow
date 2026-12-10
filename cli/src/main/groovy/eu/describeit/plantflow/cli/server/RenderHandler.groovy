package eu.describeit.plantflow.cli.server

import com.fasterxml.jackson.core.JsonProcessingException
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpHandler
import eu.describeit.plantflow.Marshaller
import eu.describeit.plantflow.cli.render.RenderEnvelope
import eu.describeit.plantflow.cli.render.RenderOutcome
import groovy.transform.CompileStatic

/**
 * The shared transport guard of the Render Server's three per-artifact POST
 * endpoints (spec #111, ticket #113) — {@code POST /api/diagram/render},
 * {@code POST /api/petrinet/render} and {@code POST /api/diagram/explain},
 * registered by {@link RenderServer}. All three share one request contract:
 * JSON {@code {"source": "<PlantUML>"}} in, delegated to the endpoint's
 * {@link RenderStep} out:
 * <ul>
 *   <li>{@code 405} for any method other than POST, with the flat
 *       {@code {"error": {"message": ...}}} body naming this handler's path,</li>
 *   <li>{@code 413} when the request body exceeds {@link #MAX_BODY_BYTES}
 *       (1 MiB, 1_048_576 bytes) — rejected without being rendered,</li>
 *   <li>{@code 400} for malformed JSON or a missing/non-string source,</li>
 *   <li>{@code 500} with the flat error body when the step itself throws
 *       unexpectedly outside its own mapping (the steps map their artifact
 *       failures themselves; this catch is the last resort, never a dropped
 *       connection).</li>
 * </ul>
 * The 200/422 payloads are the step's own (an artifact envelope or the bare
 * explanation array). 400/405/413/500-transport bodies are always the flat
 * {@code {"error": {"message": ...}}}. The old bundled {@code /api/render}
 * endpoint is gone: as an unregistered path it answers 404.
 */
@CompileStatic
class RenderHandler implements HttpHandler {

    /** The request-body size limit: bodies over 1 MiB (1,048,576 bytes) are rejected with 413 (ticket #84). */
    static final int MAX_BODY_BYTES = 1_048_576

    private static final String POST = 'POST'
    private static final String UTF_8 = 'UTF-8'
    private static final String CONTENT_TYPE = 'application/json; charset=utf-8'
    private static final String HEADER_CONTENT_TYPE = 'Content-Type'
    private static final String KEY_SOURCE = 'source'
    private static final int STATUS_BAD_REQUEST = 400
    private static final int STATUS_METHOD_NOT_ALLOWED = 405
    private static final int STATUS_TOO_LARGE = 413
    private static final int STATUS_INTERNAL_ERROR = 500
    private static final String MSG_BAD_JSON = 'Malformed JSON body: '
    private static final String MSG_MISSING_SOURCE = 'Missing or non-string "source" in the JSON body'
    private static final String MSG_BODY_TOO_LARGE = "Request body exceeds the ${MAX_BODY_BYTES} byte limit"
    private static final String MSG_STEP_FAILED = 'Rendering failed: '

    private final String path
    private final RenderStep step

    RenderHandler(String path, RenderStep step) {
        this.path = path
        this.step = step
    }

    /** One HTTP response: the status code and the JSON payload (a Map or a List). */
    static class Response {
        final int status
        final Object payload

        Response(int status, Object payload) {
            this.status = status
            this.payload = payload
        }
    }

    static Map<String, Object> errorPayload(String message) {
        return [(RenderEnvelope.KEY_ERROR): [(RenderEnvelope.KEY_MESSAGE): message]]
    }

    /**
     * The shared 500 artifact-envelope response of the render steps: an error
     * envelope with {@code line: null} and {@code "Rendering failed: ..."}
     * (never the error image).
     */
    static Response stepFailure(Exception e) {
        // plain concatenation keeps the message a JSON string (a GString would marshal as an object)
        return new Response(STATUS_INTERNAL_ERROR,
                RenderEnvelope.of(RenderOutcome.error(null, MSG_STEP_FAILED + (e.message ?: e.class.simpleName))))
    }

    @Override
    void handle(HttpExchange exchange) throws IOException {
        try {
            if (exchange.requestMethod != POST) {
                respond(exchange, new Response(STATUS_METHOD_NOT_ALLOWED, errorPayload("Only POST is supported on ${path}")))
                return
            }
            // read at most one byte over the limit, so an oversized body is
            // rejected without ever being fully buffered or rendered (ticket #84)
            byte[] bodyBytes = exchange.requestBody.readNBytes(MAX_BODY_BYTES + 1)
            if (bodyBytes.length > MAX_BODY_BYTES) {
                respond(exchange, new Response(STATUS_TOO_LARGE, errorPayload(MSG_BODY_TOO_LARGE)))
                return
            }
            respond(exchange, responseFor(new String(bodyBytes, UTF_8)))
        } finally {
            exchange.close()
        }
    }

    private static void respond(HttpExchange exchange, Response response) throws IOException {
        byte[] body = Marshaller.toJson(response.payload).getBytes(UTF_8)
        exchange.responseHeaders.set(HEADER_CONTENT_TYPE, CONTENT_TYPE)
        exchange.sendResponseHeaders(response.status, body.length)
        exchange.responseBody.withCloseable { OutputStream out -> out.write(body) }
    }

    /** The response for one request body: 400 on malformed JSON / missing source, else the step's response. */
    private Response responseFor(String body) {
        Object parsed
        try {
            parsed = Marshaller.fromJson(body, Object)
        } catch (JsonProcessingException e) {
            // JsonProcessingException#getMessage never returns null (Jackson falls back to "N/A");
            // plain concatenation keeps the message a JSON string (a GString would marshal as an object)
            return new Response(STATUS_BAD_REQUEST, errorPayload(MSG_BAD_JSON + e.message))
        }
        if (!(parsed instanceof Map) || !(((Map<?, ?>) parsed).get(KEY_SOURCE) instanceof String)) {
            return new Response(STATUS_BAD_REQUEST, errorPayload(MSG_MISSING_SOURCE))
        }
        return executeStep((String) ((Map<?, ?>) parsed).get(KEY_SOURCE))
    }

    /**
     * Runs the endpoint's step. The catch stays broad on purpose: the steps map
     * their own artifact failures to 422/500, and any other unexpected throw must
     * still answer a JSON 500 flat error rather than letting the exception escape
     * to the HTTP server (which would drop the connection without any response).
     * {@code Error}s are deliberately not caught. The CodeNarc
     * CatchException/IllegalCatch suppressions cover exactly this deliberate catch.
     */
    @SuppressWarnings(['CatchException', 'IllegalCatch'])
    private Response executeStep(String source) {
        try {
            return step.execute(source)
        } catch (Exception e) {
            // plain concatenation keeps the message a JSON string (a GString would marshal as an object)
            return new Response(STATUS_INTERNAL_ERROR, errorPayload(MSG_STEP_FAILED + (e.message ?: e.class.simpleName)))
        }
    }
}
