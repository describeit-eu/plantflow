package eu.describeit.plantflow.cli.server

import spock.lang.Subject

import java.net.http.HttpResponse

/**
 * HTTP contract spec of the Render Server (ticket #83, ADR-0013). Starts the
 * server in-process on an ephemeral port and asserts the {@code POST
 * /api/render} contract: 200 with the SVG for valid PlantUML, 422 with the
 * 1-based error line and PlantUML's message for a syntax error (never the
 * error image), 400 for malformed JSON or a missing source, 405 for non-POST.
 */
@Subject(RenderServer)
class RenderServerSpec extends RenderServerSpecSupport {

    def setup() {
        startServer()
    }

    // --- 200: valid PlantUML ------------------------------------------------------

    def 'POST /api/render with a valid Activity Diagram returns 200 and the SVG as JSON'() {
        when:
        HttpResponse<String> response = postJson([source: SEQUENTIAL_PUML])

        then:
        assertSvgResponse(response).contains('Hello world')
    }

    def 'POST /api/render renders diagrams the PlantFlow parser would reject (render only)'() {
        when:
        HttpResponse<String> response = postJson([source: INVALID_PUML])

        then:
        assertSvgResponse(response)
    }

    // --- 422: PlantUML syntax error, never the error image -------------------------

    def 'POST /api/render with a PlantUML syntax error returns 422 with the 1-based line and message'() {
        when:
        HttpResponse<String> response = postJson([source: SYNTAX_ERROR_PUML])

        then:
        Map body = assertErrorResponse(response, 422)
        body.error.line == 3
        body.error.message.contains('Syntax Error')
        !response.body().contains('<svg')
    }

    // --- 400: malformed JSON or missing source --------------------------------------

    def 'POST /api/render with malformed JSON returns 400 with a string error message'() {
        when:
        HttpResponse<String> response = post('{not json')

        then:
        Map body = assertErrorResponse(response, 400)
        body.error.message instanceof String
        body.error.message.startsWith('Malformed JSON body: ')
    }

    def 'POST /api/render with a missing source returns 400'() {
        when:
        HttpResponse<String> response = post('{}')

        then:
        assertErrorResponse(response, 400).error.message != null
    }

    def 'POST /api/render with a non-string source returns 400'() {
        when:
        HttpResponse<String> response = post('{"source": 42}')

        then:
        assertErrorResponse(response, 400)
    }

    def 'POST /api/render with a JSON array body returns 400'() {
        when:
        HttpResponse<String> response = post('[1, 2]')

        then:
        assertErrorResponse(response, 400)
    }

    // --- 405: non-POST methods ------------------------------------------------------

    def 'GET /api/render returns 405 with a string error message'() {
        when:
        HttpResponse<String> response = send('GET', '')

        then:
        Map body = assertErrorResponse(response, 405)
        body.error.message instanceof String
        body.error.message.contains('Only POST is supported')
    }

    def 'PUT and DELETE /api/render return 405'() {
        expect:
        send(method, '').statusCode() == 405

        where:
        method << ['PUT', 'DELETE']
    }
}
