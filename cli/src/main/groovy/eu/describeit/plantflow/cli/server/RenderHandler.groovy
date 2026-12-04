package eu.describeit.plantflow.cli.server

import com.fasterxml.jackson.core.JsonProcessingException
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpHandler
import eu.describeit.plantflow.Marshaller
import eu.describeit.plantflow.cli.render.PlantUmlRenderer
import eu.describeit.plantflow.cli.render.RenderOutcome
import groovy.transform.CompileStatic

/**
 * The {@code POST /api/render} handler of the Render Server (ticket #83,
 * hardening ticket #84): JSON {@code {"source": "<PlantUML>"}} in, then
 * <ul>
 *   <li>{@code 200 {"svg": ...}} for PlantUML PlantUML can render,</li>
 *   <li>{@code 422 {"error": {"line": ..., "message": ...}}} for a PlantUML
 *       syntax error (1-based line or null) — the error image is never
 *       returned,</li>
 *   <li>{@code 413} when the request body exceeds {@link #MAX_BODY_BYTES}
 *       (1 MiB, 1_048_576 bytes) — rejected without being rendered,</li>
 *   <li>{@code 400} for malformed JSON or a missing/non-string source,</li>
 *   <li>{@code 405} for any method other than POST.</li>
 * </ul>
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
    private static final String KEY_SVG = 'svg'
    private static final String KEY_ERROR = 'error'
    private static final String KEY_LINE = 'line'
    private static final String KEY_MESSAGE = 'message'
    private static final int STATUS_OK = 200
    private static final int STATUS_BAD_REQUEST = 400
    private static final int STATUS_METHOD_NOT_ALLOWED = 405
    private static final int STATUS_TOO_LARGE = 413
    private static final int STATUS_SYNTAX_ERROR = 422
    private static final int STATUS_INTERNAL_ERROR = 500
    private static final String MSG_METHOD_NOT_ALLOWED = "Only POST is supported on ${RenderServer.RENDER_PATH}"
    private static final String MSG_BAD_JSON = 'Malformed JSON body: '
    private static final String MSG_MISSING_SOURCE = 'Missing or non-string "source" in the JSON body'
    private static final String MSG_BODY_TOO_LARGE = "Request body exceeds the ${MAX_BODY_BYTES} byte limit"
    private static final String MSG_RENDER_FAILED = 'Rendering failed: '

    private final PlantUmlRenderer renderer

    RenderHandler(PlantUmlRenderer renderer) {
        this.renderer = renderer
    }

    /** One HTTP response: the status code and the JSON payload. */
    private static class Response {
        final int status
        final Map<String, Object> payload

        Response(int status, Map<String, Object> payload) {
            this.status = status
            this.payload = payload
        }
    }

    @Override
    void handle(HttpExchange exchange) throws IOException {
        try {
            if (exchange.requestMethod != POST) {
                respond(exchange, new Response(STATUS_METHOD_NOT_ALLOWED, errorPayload(MSG_METHOD_NOT_ALLOWED)))
                return
            }
            // read at most one byte over the limit, so an oversized body is
            // rejected without ever being fully buffered or rendered (ticket #84)
            byte[] bodyBytes = exchange.requestBody.readNBytes(MAX_BODY_BYTES + 1)
            if (bodyBytes.length > MAX_BODY_BYTES) {
                respond(exchange, new Response(STATUS_TOO_LARGE, errorPayload(MSG_BODY_TOO_LARGE)))
                return
            }
            respond(exchange, renderResponse(new String(bodyBytes, UTF_8)))
        } finally {
            exchange.close()
        }
    }

    private static Map<String, Object> errorPayload(String message) {
        return [(KEY_ERROR): [(KEY_MESSAGE): message]]
    }

    private static void respond(HttpExchange exchange, Response response) throws IOException {
        byte[] body = Marshaller.toJson(response.payload).getBytes(UTF_8)
        exchange.responseHeaders.set(HEADER_CONTENT_TYPE, CONTENT_TYPE)
        exchange.sendResponseHeaders(response.status, body.length)
        exchange.responseBody.withCloseable { OutputStream out -> out.write(body) }
    }

    /** The response for one request body, per the {@code /api/render} contract. */
    private Response renderResponse(String body) {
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
        String source = (String) ((Map<?, ?>) parsed).get(KEY_SOURCE)
        return renderOutcome(source)
    }

    /**
     * Maps the {@link RenderOutcome} to the 200 or 422 response; 500 when rendering throws.
     *
     * The catch stays broad on purpose: PlantUML's {@code outputImage} declares
     * {@link IOException} and its internals can throw arbitrary unchecked
     * exceptions while rendering, and the {@code /api/render} contract requires
     * a JSON 500 error body rather than letting the exception escape to the
     * HTTP server (which would drop the connection without any response).
     * {@code Error}s are deliberately not caught. The CodeNarc
     * CatchException/IllegalCatch suppressions cover exactly this deliberate
     * catch; the ruleset itself is unchanged.
     */
    @SuppressWarnings(['CatchException', 'IllegalCatch'])
    private Response renderOutcome(String source) {
        RenderOutcome outcome
        try {
            outcome = renderer.render(source)
        } catch (Exception e) {
            // plain concatenation keeps the message a JSON string (a GString would marshal as an object)
            return new Response(STATUS_INTERNAL_ERROR, [(KEY_ERROR): [(KEY_LINE): null, (KEY_MESSAGE): MSG_RENDER_FAILED + (e.message ?: e.class.simpleName)]])
        }
        if (outcome.error) {
            return new Response(STATUS_SYNTAX_ERROR, [(KEY_ERROR): [(KEY_LINE): outcome.line, (KEY_MESSAGE): outcome.message]])
        }
        return new Response(STATUS_OK, [(KEY_SVG): outcome.svg])
    }
}
