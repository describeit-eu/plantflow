package eu.describeit.plantflow.cli.server

import com.sun.net.httpserver.HttpExchange
import eu.describeit.plantflow.Marshaller
import groovy.transform.CompileStatic

/**
 * The tiny shared response writing of the Render Server's GET handlers (spec #111,
 * ticket #114): a status + content type + raw bytes response, and the flat
 * {@code {"error": {"message": ...}}} JSON body used by their 404/405 answers —
 * the same shape as the POST endpoints' transport errors.
 */
@CompileStatic
final class ServerResponses {

    static final String CONTENT_JSON = 'application/json; charset=utf-8'
    private static final String UTF_8 = 'UTF-8'
    private static final String HEADER_CONTENT_TYPE = 'Content-Type'

    private ServerResponses() {
    }

    /** Sends {@code body} with {@code status} and {@code contentType} and closes nothing (the caller closes the exchange). */
    static void respond(HttpExchange exchange, int status, String contentType, byte[] body) throws IOException {
        exchange.responseHeaders.set(HEADER_CONTENT_TYPE, contentType)
        exchange.sendResponseHeaders(status, body.length)
        exchange.responseBody.withCloseable { OutputStream out -> out.write(body) }
    }

    /** Sends the flat JSON {@code {"error": {"message": ...}}} body with {@code status}. */
    static void flatError(HttpExchange exchange, int status, String message) throws IOException {
        respond(exchange, status, CONTENT_JSON, Marshaller.toJson(RenderHandler.errorPayload(message)).getBytes(UTF_8))
    }
}
