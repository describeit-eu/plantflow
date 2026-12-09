package eu.describeit.plantflow.cli.server

import com.sun.net.httpserver.Headers
import com.sun.net.httpserver.HttpExchange
import spock.lang.Subject
import spock.lang.Unroll

import java.net.http.HttpResponse

/**
 * HTTP contract spec of the Render Server's self-served API contract (spec #111,
 * ticket #114): {@code GET /api/openapi.yaml} serves the committed document
 * byte-identical with {@code application/yaml}; {@code GET /api/schemas/{name}.schema.json}
 * serves each committed schema byte-identical with {@code application/schema+json}
 * (unknown name -> 404); {@code GET /api/docs/} serves the Swagger UI index referencing
 * the same-origin {@code /api/openapi.yaml} and its static assets load with 200.
 * Non-GET on the spec/schema routes answers 405; all flat errors are
 * {@code {"error": {"message": ...}}}.
 */
@Subject([RenderServer, ApiSpecHandler, ApiSchemaHandler, SwaggerUiHandler])
class RenderServerContractSpec extends RenderServerSpecSupport {

    private static final String OPENAPI_RESOURCE = '/api/openapi.yaml'
    private static final List<String> SCHEMA_NAMES = ['RenderRequest', 'SvgEnvelope', 'ErrorEnvelope', 'ArtifactError', 'ExplanationEntry', 'ErrorResponse']

    def setup() {
        startServer()
    }

    // --- GET /api/openapi.yaml ---------------------------------------------------------------

    def 'GET /api/openapi.yaml returns 200 application/yaml with bytes identical to the committed docs/api/openapi.yaml'() {
        when:
        HttpResponse<String> response = send(RenderServer.OPENAPI_SPEC_PATH, 'GET', '')

        then:
        response.statusCode() == 200
        response.headers().firstValue('Content-Type').orElse('') == 'application/yaml'
        response.body() == new String(committedBytes(OPENAPI_RESOURCE), 'UTF-8')
    }

    def 'POST /api/openapi.yaml returns 405 with a flat error body'() {
        when:
        HttpResponse<String> response = send(RenderServer.OPENAPI_SPEC_PATH, 'POST', '{}')

        then:
        Map body = assertErrorResponse(response, 405)
        body.error.message.contains('Only GET is supported')
    }

    // --- GET /api/schemas/{name}.schema.json --------------------------------------------------

    @Unroll
    def 'GET /api/schemas/#name returns 200 application/schema+json with bytes identical to the committed file'() {
        when:
        HttpResponse<String> response = send("${RenderServer.SCHEMAS_PATH}${name}.schema.json", 'GET', '')

        then:
        response.statusCode() == 200
        response.headers().firstValue('Content-Type').orElse('') == 'application/schema+json'
        response.body() == new String(committedBytes("${RenderServer.SCHEMAS_PATH}${name}.schema.json"), 'UTF-8')

        where:
        name << SCHEMA_NAMES
    }

    def 'GET /api/schemas/Unknown.schema.json returns 404 with a flat error body'() {
        expect:
        assertErrorResponse(send("${RenderServer.SCHEMAS_PATH}Unknown.schema.json", 'GET', ''), 404).error.message.contains('Unknown schema')
    }

    def 'GET /api/schemas/ with a malformed name returns 404'() {
        expect:
        send("${RenderServer.SCHEMAS_PATH}..%2Fopenapi.yaml", 'GET', '').statusCode() == 404
    }

    def 'POST /api/schemas/RenderRequest.schema.json returns 405 with a flat error body'() {
        expect:
        assertErrorResponse(send("${RenderServer.SCHEMAS_PATH}RenderRequest.schema.json", 'POST', '{}'), 405).error.message.contains('Only GET is supported')
    }

    // --- GET /api/docs/ (Swagger UI) -----------------------------------------------------------

    def 'GET /api/docs/ returns 200 text/html whose Swagger UI config references the same-origin /api/openapi.yaml'() {
        when:
        HttpResponse<String> response = send(RenderServer.SWAGGER_UI_PATH, 'GET', '')

        then:
        response.statusCode() == 200
        response.headers().firstValue('Content-Type').orElse('').startsWith('text/html')
        response.body().contains("url: '/api/openapi.yaml'")
        response.body().contains('/api/docs/swagger-ui-bundle.js')
    }

    @Unroll
    def 'GET /api/docs/#asset loads the Swagger UI static asset with 200 and a matching content type'() {
        when:
        HttpResponse<String> response = send("${RenderServer.SWAGGER_UI_PATH}${asset}", 'GET', '')

        then:
        response.statusCode() == 200
        response.body().length() > 0
        response.headers().firstValue('Content-Type').orElse('') == contentType

        where:
        asset                             | contentType
        'swagger-ui.css'                  | 'text/css; charset=utf-8'
        'swagger-ui-bundle.js'            | 'application/javascript; charset=utf-8'
        'swagger-ui-standalone-preset.js' | 'application/javascript; charset=utf-8'
        'favicon-32x32.png'               | 'image/png'
    }

    def 'GET /api/docs/ with an unknown asset returns 404 with a flat error body'() {
        expect:
        assertErrorResponse(send("${RenderServer.SWAGGER_UI_PATH}no-such-asset.js", 'GET', ''), 404).error.message.contains('Unknown asset')
    }

    def 'POST /api/docs/ returns 405 with a flat error body'() {
        expect:
        assertErrorResponse(send(RenderServer.SWAGGER_UI_PATH, 'POST', '{}'), 405).error.message.contains('Only GET is supported')
    }

    // --- handle(): the exchange is always closed -------------------------------------------------

    @Unroll
    def '#handlerClass simple name closes the exchange after answering'() {
        given:
        HttpExchange exchange = mockExchange('GET', path)

        when:
        handler.handle(exchange)

        then:
        1 * exchange.sendResponseHeaders(_, _)
        1 * exchange.close()

        where:
        handler                                    | path                                                   | handlerClass
        new ApiSpecHandler()                       | RenderServer.OPENAPI_SPEC_PATH                         | ApiSpecHandler
        new ApiSchemaHandler()                     | "${RenderServer.SCHEMAS_PATH}RenderRequest.schema.json" | ApiSchemaHandler
        new SwaggerUiHandler()                     | RenderServer.SWAGGER_UI_PATH                           | SwaggerUiHandler
    }

    // --- helpers -------------------------------------------------------------------------------

    /** A mock exchange for {@code method} on {@code path}. */
    private HttpExchange mockExchange(String method, String path) {
        HttpExchange exchange = Mock(HttpExchange)
        exchange.requestMethod >> method
        exchange.requestURI >> URI.create("http://127.0.0.1${path}")
        exchange.requestBody >> new ByteArrayInputStream(new byte[0])
        exchange.responseHeaders >> new Headers()
        exchange.responseBody >> new ByteArrayOutputStream()
        return exchange
    }

    /** The committed contract file's bytes from the classpath (what the server serves must equal these). */
    private static byte[] committedBytes(String resource) {
        InputStream stream = RenderServerContractSpec.getResourceAsStream(resource)
        assert stream != null: "committed contract resource ${resource} missing from the classpath (build wiring)"
        try {
            return stream.bytes
        } finally {
            stream.close()
        }
    }
}
