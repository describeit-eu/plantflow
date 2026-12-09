package eu.describeit.plantflow.cli.server

import eu.describeit.plantflow.ActivityDiagramParser
import eu.describeit.plantflow.cli.render.PetriNetRenderer
import eu.describeit.plantflow.cli.render.PlantUmlExplainer
import eu.describeit.plantflow.cli.render.PlantUmlRenderer
import eu.describeit.plantflow.cli.render.RenderEnvelope
import eu.describeit.plantflow.cli.render.RenderOutcome
import spock.lang.Subject

import java.net.http.HttpResponse

/**
 * HTTP contract spec of the Render Server (ticket #83, hardening ticket #84,
 * dual-envelope ticket #99, spec #97, ADR-0013). Starts the server in-process
 * on an ephemeral port and asserts the dual-envelope {@code POST /api/render}
 * contract: 200 with both SVGs when both artifacts render; 422 with each
 * envelope carrying its real outcome when either fails (a succeeded artifact
 * still delivers its SVG; a parse failure is a petrinet error with
 * {@code line: null}); 500 with dual envelopes when a render step throws;
 * 400 for malformed JSON or a missing source, 405 for non-POST, 413 over the
 * body cap — those three flat, without dual envelopes.
 */
@Subject(RenderServer)
class RenderServerSpec extends RenderServerSpecSupport {

    def setup() {
        startServer()
    }

    // --- 200: both artifacts render -------------------------------------------------

    def 'POST /api/render with a valid Activity Diagram returns 200 with the plantuml and petrinet SVGs'() {
        when:
        HttpResponse<String> response = postJson([source: SEQUENTIAL_PUML])

        then:
        Map body = assertDualSuccessResponse(response)
        assertEnvelopeSvg(body, RenderEnvelope.KEY_PLANTUML).contains('Hello world')
        assertEnvelopeSvg(body, RenderEnvelope.KEY_PETRINET).contains('start')
    }

    def 'POST /api/render with a valid Activity Diagram returns 200 with a non-empty explanation array of input/explain elements'() {
        when: 'the real explainer runs on the raw posted source (ticket #106, spec #104)'
        HttpResponse<String> response = postJson([source: SEQUENTIAL_PUML])

        then:
        Map body = assertDualSuccessResponse(response)
        List explanation = assertExplanationArray(body)
        !explanation.isEmpty()
        explanation.every { Map entry ->
            entry.containsKey(PlantUmlExplainer.KEY_INPUT) && entry.containsKey(PlantUmlExplainer.KEY_EXPLAIN)
        }
        explanation.any { it.containsKey(PlantUmlExplainer.KEY_LINE_NUMBER) }
    }

    def 'POST /api/render with a source not starting with @start... returns 422 with a PlantUML error entry (empty input, no lineNumber) in the explanation'() {
        when:
        HttpResponse<String> response = postJson([source: 'hello world'])

        then: 'the plantuml envelope is the no-@startuml error and the explanation carries the PlantUML error entry as data'
        Map body = assertDualEnvelopeResponse(response, 422)
        assertEnvelopeError(body, RenderEnvelope.KEY_PLANTUML).line == null
        List explanation = assertExplanationArray(body)
        Map errorEntry = explanation.find { Map entry -> (entry[PlantUmlExplainer.KEY_INPUT] as List)?.isEmpty() } as Map
        errorEntry != null
        (errorEntry[PlantUmlExplainer.KEY_EXPLAIN] as String).contains('@start')
        !errorEntry.containsKey(PlantUmlExplainer.KEY_LINE_NUMBER)
    }

    // --- 422: per-artifact real outcomes -------------------------------------------------

    def 'POST /api/render with a diagram the parser rejects returns 422: the plantuml SVG plus a petrinet error with line null'() {
        when: 'INVALID_PUML renders as PlantUML but is not a valid Activity Diagram (no end)'
        HttpResponse<String> response = postJson([source: INVALID_PUML])

        then:
        Map body = assertDualEnvelopeResponse(response, 422)
        assertEnvelopeSvg(body, RenderEnvelope.KEY_PLANTUML)
        Map petrinetError = assertEnvelopeError(body, RenderEnvelope.KEY_PETRINET)
        petrinetError.line == null
        petrinetError.message instanceof String
    }

    def 'POST /api/render with a PlantUML syntax error returns 422: the plantuml envelope is the error, the petrinet envelope keeps its real outcome'() {
        when: 'the source has a PlantUML syntax error but still compiles to a Petri net'
        HttpResponse<String> response = postJson([source: SYNTAX_ERROR_PUML])

        then:
        Map body = assertDualEnvelopeResponse(response, 422)
        Map plantumlError = assertEnvelopeError(body, RenderEnvelope.KEY_PLANTUML)
        plantumlError.line == 3
        plantumlError.message.contains('Syntax Error')
        assertEnvelopeSvg(body, RenderEnvelope.KEY_PETRINET)
    }

    def 'a renderer that throws returns 500 with dual envelopes: the throwing plantuml step carries the error'() {
        given: 'a renderer that always throws, injected through the seam, server restarted with it'
        server.stop()
        PlantUmlRenderer throwing = Stub(PlantUmlRenderer)
        throwing.render(_) >> { throw new RuntimeException('boom') }
        startServer(throwing, stubbedPetriNetRenderer(),
                stubbedParser())

        when:
        HttpResponse<String> response = postJson([source: SEQUENTIAL_PUML])

        then:
        Map body = assertDualEnvelopeResponse(response, 500)
        Map plantumlError = assertEnvelopeError(body, RenderEnvelope.KEY_PLANTUML)
        plantumlError.line == null
        plantumlError.message == 'Rendering failed: boom'
        assertEnvelopeSvg(body, RenderEnvelope.KEY_PETRINET) == '<svg>net</svg>'
    }

    def 'a Petri Net Renderer that throws returns 500 with dual envelopes: the throwing petrinet step carries the error'() {
        given: 'a petriNetRenderer that always throws, injected through the seam, server restarted with it'
        server.stop()
        PetriNetRenderer throwing = Stub(PetriNetRenderer)
        throwing.render(_) >> { throw new RuntimeException('net boom') }
        startServer(Stub(PlantUmlRenderer) { render(_) >> RenderOutcome.success('<svg>raw</svg>') }, throwing,
                stubbedParser())

        when:
        HttpResponse<String> response = postJson([source: SEQUENTIAL_PUML])

        then:
        Map body = assertDualEnvelopeResponse(response, 500)
        assertEnvelopeSvg(body, RenderEnvelope.KEY_PLANTUML) == '<svg>raw</svg>'
        Map petrinetError = assertEnvelopeError(body, RenderEnvelope.KEY_PETRINET)
        petrinetError.line == null
        petrinetError.message == 'Rendering failed: net boom'
    }

    // --- 400: malformed JSON or missing source (flat, no dual envelopes) -----------------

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

    // --- 405: non-POST methods (flat) ------------------------------------------------------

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
