package eu.describeit.plantflow.restapi

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpHandler
import groovy.transform.CompileStatic

/**
 * The {@code GET /api/schemas/{name}.schema.json} handler of the Render Server
 * (spec #111, ticket #114): serves the committed JSON Schema 2020-12 documents
 * ({@code docs/api/schemas/*.schema.json}, copied onto the classpath by the restapi
 * build) byte-identical with {@code application/schema+json}. An unknown or
 * malformed name answers 404 with the flat error body; non-GET answers 405.
 */
@CompileStatic
class ApiSchemaHandler implements HttpHandler {

    private static final String GET = 'GET'
    private static final String CONTENT_SCHEMA = 'application/schema+json'
    private static final String PREFIX = RenderServer.SCHEMAS_PATH
    private static final int STATUS_OK = 200
    private static final int STATUS_NOT_FOUND = 404
    private static final int STATUS_METHOD_NOT_ALLOWED = 405
    private static final String NAME_PATTERN = '[A-Za-z]+\\.schema\\.json'

    @Override
    void handle(HttpExchange exchange) throws IOException {
        try {
            if (exchange.requestMethod != GET) {
                ServerResponses.flatError(exchange, STATUS_METHOD_NOT_ALLOWED, "Only GET is supported on ${PREFIX}{name}.schema.json")
                return
            }
            String name = exchange.requestURI.path.substring(PREFIX.length())
            if (!(name ==~ NAME_PATTERN)) {
                ServerResponses.flatError(exchange, STATUS_NOT_FOUND, "Unknown schema: ${name}")
                return
            }
            InputStream stream = ApiSchemaHandler.getResourceAsStream("${PREFIX}${name}")
            if (stream == null) {
                ServerResponses.flatError(exchange, STATUS_NOT_FOUND, "Unknown schema: ${name}")
                return
            }
            byte[] bytes
            try {
                bytes = stream.bytes
            } finally {
                stream.close()
            }
            ServerResponses.respond(exchange, STATUS_OK, CONTENT_SCHEMA, bytes)
        } finally {
            exchange.close()
        }
    }
}
