package eu.describeit.plantflow.cli.server

import eu.describeit.plantflow.Marshaller
import eu.describeit.plantflow.cli.render.PlantUmlExplainer
import eu.describeit.plantflow.cli.render.RenderEnvelope
import spock.lang.Subject

import java.net.http.HttpResponse

/**
 * HTTP contract spec of the Render Server's three per-artifact POST endpoints
 * (spec #111, ticket #113, ADR-0013). Starts the server in-process on an
 * ephemeral port and asserts per endpoint: 200 with the bare artifact payload
 * on success; 422 with the error envelope on an artifact error (a PlantUML
 * render error on diagram/render, a parse failure with {@code line: null} on
 * petrinet/render; explain always 200, {@code []} allowed); 400 for malformed
 * JSON or a missing/non-string source; 405 for non-POST; and 404 for the
 * hard-removed {@code /api/render} path.
 */
@Subject(RenderServer)
class RenderServerSpec extends RenderServerSpecSupport {

    def setup() {
        startServer()
    }

    // --- POST /api/diagram/render -----------------------------------------------------------

    def 'POST /api/diagram/render with a valid Activity Diagram returns 200 with the blind PlantUML SVG envelope'() {
        when:
        HttpResponse<String> response = postJson(RenderServer.DIAGRAM_RENDER_PATH, [source: SEQUENTIAL_PUML])

        then:
        Map body = assertSvgSuccessResponse(response)
        (body[RenderEnvelope.KEY_SVG] as String).contains('Hello world')
    }

    def 'POST /api/diagram/render with a source not starting with @start... returns 422 with a line-null error envelope'() {
        when:
        HttpResponse<String> response = postJson(RenderServer.DIAGRAM_RENDER_PATH, [source: 'hello world'])

        then:
        Map error = assertArtifactErrorResponse(response, 422)
        error[RenderEnvelope.KEY_LINE] == null
        (error[RenderEnvelope.KEY_MESSAGE] as String).contains('@start')
    }

    def 'POST /api/diagram/render with a PlantUML syntax error returns 422 with the 1-based line and message'() {
        when:
        HttpResponse<String> response = postJson(RenderServer.DIAGRAM_RENDER_PATH, [source: SYNTAX_ERROR_PUML])

        then:
        Map error = assertArtifactErrorResponse(response, 422)
        error[RenderEnvelope.KEY_LINE] == 3
        (error[RenderEnvelope.KEY_MESSAGE] as String).contains('Syntax Error')
    }

    // --- POST /api/petrinet/render -----------------------------------------------------------

    def 'POST /api/petrinet/render with a valid Activity Diagram returns 200 with the compiled Petri net SVG envelope'() {
        when:
        HttpResponse<String> response = postJson(RenderServer.PETRINET_RENDER_PATH, [source: SEQUENTIAL_PUML])

        then:
        Map body = assertSvgSuccessResponse(response)
        (body[RenderEnvelope.KEY_SVG] as String).contains('start')
    }

    def 'POST /api/petrinet/render with a diagram the parser rejects returns 422 with a line-null error envelope carrying the parser message'() {
        when: 'INVALID_PUML renders as PlantUML but is not a valid Activity Diagram (no end)'
        HttpResponse<String> response = postJson(RenderServer.PETRINET_RENDER_PATH, [source: INVALID_PUML])

        then:
        Map error = assertArtifactErrorResponse(response, 422)
        error[RenderEnvelope.KEY_LINE] == null
        error[RenderEnvelope.KEY_MESSAGE] instanceof String
    }

    // --- POST /api/diagram/explain -----------------------------------------------------------

    def 'POST /api/diagram/explain with a valid Activity Diagram returns 200 with the bare explanation array of input/explain elements'() {
        when:
        HttpResponse<String> response = postJson(RenderServer.DIAGRAM_EXPLAIN_PATH, [source: SEQUENTIAL_PUML])

        then:
        List explanation = assertExplanationResponse(response)
        !explanation.isEmpty()
        explanation.every { Map entry ->
            entry.containsKey(PlantUmlExplainer.KEY_INPUT) && entry.containsKey(PlantUmlExplainer.KEY_EXPLAIN)
        }
        explanation.any { it.containsKey(PlantUmlExplainer.KEY_LINE_NUMBER) }
    }

    def 'POST /api/diagram/explain with a source not starting with @start... still returns 200 with the PlantUML error entry as data'() {
        when:
        HttpResponse<String> response = postJson(RenderServer.DIAGRAM_EXPLAIN_PATH, [source: 'hello world'])

        then:
        List explanation = assertExplanationResponse(response)
        Map errorEntry = explanation.find { Map entry -> (entry[PlantUmlExplainer.KEY_INPUT] as List)?.isEmpty() } as Map
        errorEntry != null
        (errorEntry[PlantUmlExplainer.KEY_EXPLAIN] as String).contains('@start')
        !errorEntry.containsKey(PlantUmlExplainer.KEY_LINE_NUMBER)
    }

    // --- shared transport semantics on all three POST endpoints ------------------------------

    def 'malformed JSON returns 400 with a string error message on every endpoint'() {
        expect:
        Map body = assertErrorResponse(post(path, '{not json'), 400)
        body.error.message instanceof String
        body.error.message.startsWith('Malformed JSON body: ')

        where:
        path << [RenderServer.DIAGRAM_RENDER_PATH, RenderServer.PETRINET_RENDER_PATH, RenderServer.DIAGRAM_EXPLAIN_PATH]
    }

    def 'a missing source returns 400 on every endpoint'() {
        expect:
        assertErrorResponse(post(path, '{}'), 400).error.message != null

        where:
        path << [RenderServer.DIAGRAM_RENDER_PATH, RenderServer.PETRINET_RENDER_PATH, RenderServer.DIAGRAM_EXPLAIN_PATH]
    }

    def 'a non-string source returns 400 on every endpoint'() {
        expect:
        assertErrorResponse(post(path, '{"source": 42}'), 400)

        where:
        path << [RenderServer.DIAGRAM_RENDER_PATH, RenderServer.PETRINET_RENDER_PATH, RenderServer.DIAGRAM_EXPLAIN_PATH]
    }

    def 'a JSON array body returns 400 on every endpoint'() {
        expect:
        assertErrorResponse(post(path, '[1, 2]'), 400)

        where:
        path << [RenderServer.DIAGRAM_RENDER_PATH, RenderServer.PETRINET_RENDER_PATH, RenderServer.DIAGRAM_EXPLAIN_PATH]
    }

    def 'GET returns 405 with a string error message on every endpoint'() {
        expect:
        Map body = assertErrorResponse(send(path, 'GET', ''), 405)
        body.error.message instanceof String
        body.error.message.contains('Only POST is supported')
        body.error.message.contains(path)

        where:
        path << [RenderServer.DIAGRAM_RENDER_PATH, RenderServer.PETRINET_RENDER_PATH, RenderServer.DIAGRAM_EXPLAIN_PATH]
    }

    def 'PUT and DELETE return 405 on every endpoint'() {
        expect:
        ['PUT', 'DELETE'].every { String method -> send(path, method, '').statusCode() == 405 }

        where:
        path << [RenderServer.DIAGRAM_RENDER_PATH, RenderServer.PETRINET_RENDER_PATH, RenderServer.DIAGRAM_EXPLAIN_PATH]
    }

    // --- the old bundled endpoint is hard-removed ---------------------------------------------

    def 'POST /api/render answers 404 (hard-removed, not aliased)'() {
        expect:
        post('/api/render', Marshaller.toJson([source: SEQUENTIAL_PUML])).statusCode() == 404
    }
}
