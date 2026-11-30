package eu.describeit.plantflow.cli

import eu.describeit.plantflow.Marshaller
import spock.lang.Subject

import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse

/**
 * HTTP contract spec of the Render Server (ticket #83, ADR-0013). Starts the
 * server in-process on an ephemeral port and asserts the {@code POST
 * /api/render} contract: 200 with the SVG for valid PlantUML, 422 with the
 * 1-based error line and PlantUML's message for a syntax error (never the
 * error image), 400 for malformed JSON or a missing source, 405 for non-POST.
 */
@Subject(RenderServer)
class RenderServerSpec extends CliSpecSupport {

    private static final String RENDER_PATH = '/api/render'
    private static final String SYNTAX_ERROR_PUML = '@startuml\nstart\n:foo;\n:bar\nend\n@enduml'

    private RenderServer server
    private HttpClient client
    private String baseUrl

    def setup() {
        server = new RenderServer('127.0.0.1', 0, new PlantUmlRenderer())
        server.start()
        baseUrl = "http://127.0.0.1:${server.port}"
        client = HttpClient.newHttpClient()
    }

    def cleanup() {
        server?.stop()
    }

    // --- 200: valid PlantUML ------------------------------------------------------

    def 'POST /api/render with a valid Activity Diagram returns 200 and the SVG as JSON'() {
        when:
        HttpResponse<String> response = postRaw(Marshaller.toJson([source: SEQUENTIAL_PUML]))

        then:
        response.statusCode() == 200
        response.headers().firstValue('Content-Type').orElse('').startsWith('application/json')
        def body = Marshaller.fromJson(response.body(), Map)
        body.svg.startsWith('<svg')
        body.svg.contains('Hello world')
        !body.containsKey('error')
    }

    def 'POST /api/render renders diagrams the PlantFlow parser would reject (render only)'() {
        when:
        HttpResponse<String> response = postRaw(Marshaller.toJson([source: INVALID_PUML]))

        then:
        response.statusCode() == 200
        Marshaller.fromJson(response.body(), Map).svg.startsWith('<svg')
    }

    // --- 422: PlantUML syntax error, never the error image -------------------------

    def 'POST /api/render with a PlantUML syntax error returns 422 with the 1-based line and message'() {
        when:
        HttpResponse<String> response = postRaw(Marshaller.toJson([source: SYNTAX_ERROR_PUML]))

        then:
        response.statusCode() == 422
        def body = Marshaller.fromJson(response.body(), Map)
        body.error.line == 3
        body.error.message.contains('Syntax Error')
        !body.containsKey('svg')
        !response.body().contains('<svg')
    }

    // --- 400: malformed JSON or missing source --------------------------------------

    def 'POST /api/render with malformed JSON returns 400 with a string error message'() {
        when:
        HttpResponse<String> response = postRaw('{not json')

        then:
        response.statusCode() == 400
        def body = Marshaller.fromJson(response.body(), Map)
        body.error.message instanceof String
        body.error.message.startsWith('Malformed JSON body: ')
    }

    def 'POST /api/render with a missing source returns 400'() {
        when:
        HttpResponse<String> response = postRaw('{}')

        then:
        response.statusCode() == 400
        Marshaller.fromJson(response.body(), Map).error.message != null
    }

    def 'POST /api/render with a non-string source returns 400'() {
        when:
        HttpResponse<String> response = postRaw('{"source": 42}')

        then:
        response.statusCode() == 400
    }

    def 'POST /api/render with a JSON array body returns 400'() {
        when:
        HttpResponse<String> response = postRaw('[1, 2]')

        then:
        response.statusCode() == 400
    }

    // --- 405: non-POST methods ------------------------------------------------------

    def 'GET /api/render returns 405 with a string error message'() {
        when:
        HttpResponse<String> response = send('GET', '')

        then:
        response.statusCode() == 405
        def body = Marshaller.fromJson(response.body(), Map)
        body.error.message instanceof String
        body.error.message.contains('Only POST is supported')
    }

    def 'PUT and DELETE /api/render return 405'() {
        expect:
        send(method, '').statusCode() == 405

        where:
        method << ['PUT', 'DELETE']
    }

    // --- helpers --------------------------------------------------------------------

    private HttpResponse<String> postRaw(String body) {
        return send('POST', body)
    }

    private HttpResponse<String> send(String method, String body) {
        HttpRequest request = HttpRequest.newBuilder(URI.create("${baseUrl}${RENDER_PATH}"))
                .method(method, HttpRequest.BodyPublishers.ofString(body))
                .header('Content-Type', 'application/json')
                .build()
        return client.send(request, HttpResponse.BodyHandlers.ofString())
    }
}
