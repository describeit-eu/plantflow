package eu.describeit.plantflow.restapi

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpHandler
import groovy.transform.CompileStatic

/**
 * The {@code GET /api/openapi.yaml} handler of the Render Server (spec #111,
 * ticket #114): serves the committed OpenAPI 3.0.4 document
 * ({@code docs/api/openapi.yaml}, copied onto the classpath as {@code /api/openapi.yaml}
 * by the restapi build) byte-identical with {@code application/yaml}. Non-GET methods
 * answer 405 with the flat error body. A missing classpath resource is a 500 flat
 * error (build wiring broken), never a dropped connection.
 */
@CompileStatic
class ApiSpecHandler implements HttpHandler {

    private static final String GET = 'GET'
    private static final String CONTENT_YAML = 'application/yaml'
    private static final String RESOURCE = '/api/openapi.yaml'
    private static final int STATUS_OK = 200
    private static final int STATUS_METHOD_NOT_ALLOWED = 405
    private static final int STATUS_INTERNAL_ERROR = 500

    @Override
    void handle(HttpExchange exchange) throws IOException {
        try {
            if (exchange.requestMethod != GET) {
                ServerResponses.flatError(exchange, STATUS_METHOD_NOT_ALLOWED, "Only GET is supported on ${RenderServer.OPENAPI_SPEC_PATH}")
                return
            }
            InputStream stream = ApiSpecHandler.getResourceAsStream(RESOURCE)
            if (stream == null) {
                ServerResponses.flatError(exchange, STATUS_INTERNAL_ERROR, "OpenAPI document ${RESOURCE} not found on the classpath")
                return
            }
            byte[] bytes
            try {
                bytes = stream.bytes
            } finally {
                stream.close()
            }
            ServerResponses.respond(exchange, STATUS_OK, CONTENT_YAML, bytes)
        } finally {
            exchange.close()
        }
    }
}
