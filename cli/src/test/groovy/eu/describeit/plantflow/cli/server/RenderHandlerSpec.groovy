package eu.describeit.plantflow.cli.server

import com.sun.net.httpserver.Headers
import com.sun.net.httpserver.HttpExchange
import eu.describeit.plantflow.ActivityDiagramParser
import eu.describeit.plantflow.Marshaller
import eu.describeit.plantflow.cli.render.PetriNetRenderer
import eu.describeit.plantflow.cli.render.PlantUmlExplainer
import eu.describeit.plantflow.cli.render.PlantUmlRenderer
import eu.describeit.plantflow.cli.render.RenderEnvelope
import eu.describeit.plantflow.cli.render.RenderOutcome
import spock.lang.Subject

import java.net.http.HttpResponse

/**
 * Spec for the {@code POST /api/render} handler's failure mapping (ticket #83,
 * dual-envelope ticket #99, spec #97, ADR-0013): when a render step throws, the
 * handler answers a JSON {@code 500} dual envelope (never a dropped connection),
 * the throwing step carrying
 * {@code {"error": {"line": null, "message": "Rendering failed: ..."}}} while
 * the other artifact keeps its real outcome. The renderer, Petri Net Renderer
 * and parser are injected through the {@link RenderHandler} seam and the server
 * runs in-process on an ephemeral port; the stubbed cases drive the full
 * 200/422/500 matrix without real PlantUML.
 */
@Subject(RenderHandler)
class RenderHandlerSpec extends RenderServerSpecSupport {

    def 'a renderer exception returns 500 with dual envelopes: the plantuml step carries the error, the petrinet SVG survives'() {
        given: 'a renderer that always fails; the petrinet steps stubbed to succeed'
        PlantUmlRenderer renderer = Stub(PlantUmlRenderer)
        renderer.render(_) >> { throw new RuntimeException('boom') }
        startServer(renderer, stubbedPetriNetRenderer(),
                stubbedParser())

        when:
        HttpResponse<String> response = postJson([source: SEQUENTIAL_PUML])

        then:
        Map body = assertDualEnvelopeResponse(response, 500)
        Map plantumlError = assertEnvelopeError(body, RenderEnvelope.KEY_PLANTUML)
        plantumlError.message == 'Rendering failed: boom'
        plantumlError.line == null
        assertEnvelopeSvg(body, RenderEnvelope.KEY_PETRINET) == '<svg>net</svg>'
    }

    def 'a renderer exception without a message returns 500 naming the exception class'() {
        given: 'a renderer that fails with a message-less exception'
        PlantUmlRenderer renderer = Stub(PlantUmlRenderer)
        renderer.render(_) >> { throw new RuntimeException((String) null) }
        startServer(renderer, stubbedPetriNetRenderer(),
                stubbedParser())

        when:
        HttpResponse<String> response = postJson([source: SEQUENTIAL_PUML])

        then:
        Map body = assertDualEnvelopeResponse(response, 500)
        assertEnvelopeError(body, RenderEnvelope.KEY_PLANTUML).message == 'Rendering failed: RuntimeException'
    }

    def 'a parser failure returns 422 with the plantuml SVG and a petrinet error with line null and the parser message'() {
        given: 'a parser that rejects the source like an invalid Activity Diagram'
        ActivityDiagramParser parser = Stub(ActivityDiagramParser)
        parser.parse(_) >> { throw new IllegalArgumentException('must contain an end') }
        startServer(Stub(PlantUmlRenderer) { render(_) >> RenderOutcome.success('<svg>raw</svg>') },
                Stub(PetriNetRenderer), parser)

        when:
        HttpResponse<String> response = postJson([source: INVALID_PUML])

        then:
        Map body = assertDualEnvelopeResponse(response, 422)
        assertEnvelopeSvg(body, RenderEnvelope.KEY_PLANTUML) == '<svg>raw</svg>'
        Map petrinetError = assertEnvelopeError(body, RenderEnvelope.KEY_PETRINET)
        petrinetError.line == null
        petrinetError.message == 'must contain an end'
    }

    def 'a parser that throws an unexpected non-IllegalArgumentException returns 500 with dual envelopes: the petrinet step carries the error'() {
        given: 'a parser throwing a RuntimeException (not the IllegalArgumentException of a parse failure)'
        ActivityDiagramParser parser = Stub(ActivityDiagramParser)
        parser.parse(_) >> { throw new RuntimeException('parser boom') }
        startServer(Stub(PlantUmlRenderer) { render(_) >> RenderOutcome.success('<svg>raw</svg>') },
                Stub(PetriNetRenderer), parser, stubbedExplainer())

        when:
        HttpResponse<String> response = postJson([source: SEQUENTIAL_PUML])

        then:
        Map body = assertDualEnvelopeResponse(response, 500)
        assertEnvelopeSvg(body, RenderEnvelope.KEY_PLANTUML) == '<svg>raw</svg>'
        Map petrinetError = assertEnvelopeError(body, RenderEnvelope.KEY_PETRINET)
        petrinetError.line == null
        petrinetError.message == 'Rendering failed: parser boom'
        assertExplanationArray(body).size() == 1
    }

    def 'a petriNetRenderer exception returns 500 with dual envelopes: the petrinet step carries the error'() {
        given: 'a Petri Net Renderer that always throws'
        PetriNetRenderer petriNet = Stub(PetriNetRenderer)
        petriNet.render(_) >> { throw new IllegalStateException('net boom') }
        startServer(Stub(PlantUmlRenderer) { render(_) >> RenderOutcome.success('<svg>raw</svg>') }, petriNet,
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

    def 'a plantuml render-outcome error returns 422 with both envelopes carrying their real outcome'() {
        given: 'a renderer reporting a PlantUML syntax error; the petrinet steps stubbed to succeed'
        startServer(Stub(PlantUmlRenderer) { render(_) >> RenderOutcome.error(3, 'Syntax Error?') },
                stubbedPetriNetRenderer(),
                stubbedParser())

        when:
        HttpResponse<String> response = postJson([source: SYNTAX_ERROR_PUML])

        then:
        Map body = assertDualEnvelopeResponse(response, 422)
        Map plantumlError = assertEnvelopeError(body, RenderEnvelope.KEY_PLANTUML)
        plantumlError.line == 3
        plantumlError.message == 'Syntax Error?'
        assertEnvelopeSvg(body, RenderEnvelope.KEY_PETRINET) == '<svg>net</svg>'
    }

    def 'a plantuml render error plus a parser failure returns 422 with both envelopes as errors'() {
        given:
        startServer(Stub(PlantUmlRenderer) { render(_) >> RenderOutcome.error(3, 'Syntax Error?') },
                Stub(PetriNetRenderer),
                Stub(ActivityDiagramParser) { parse(_) >> { throw new IllegalArgumentException('must contain an end') } })

        when:
        HttpResponse<String> response = postJson([source: SYNTAX_ERROR_PUML])

        then:
        Map body = assertDualEnvelopeResponse(response, 422)
        Map plantumlError = assertEnvelopeError(body, RenderEnvelope.KEY_PLANTUML)
        plantumlError.line == 3
        plantumlError.message == 'Syntax Error?'
        Map petrinetError = assertEnvelopeError(body, RenderEnvelope.KEY_PETRINET)
        petrinetError.line == null
        petrinetError.message == 'must contain an end'
    }

    def 'both artifacts succeeding returns 200 with both SVG envelopes'() {
        given:
        startServer(Stub(PlantUmlRenderer) { render(_) >> RenderOutcome.success('<svg>raw</svg>') },
                stubbedPetriNetRenderer(),
                stubbedParser())

        when:
        HttpResponse<String> response = postJson([source: SEQUENTIAL_PUML])

        then:
        Map body = assertDualSuccessResponse(response)
        assertEnvelopeSvg(body, RenderEnvelope.KEY_PLANTUML) == '<svg>raw</svg>'
        assertEnvelopeSvg(body, RenderEnvelope.KEY_PETRINET) == '<svg>net</svg>'
    }

    // --- ticket #106 / spec #104: the explanation third property on every dual-envelope response ---

    def 'a 200 response carries the explanation array as the last top-level key, computed from the raw posted source'() {
        given: 'stubbed steps that succeed and a mock explainer'
        PlantUmlExplainer explainer = Mock(PlantUmlExplainer)
        startServer(Stub(PlantUmlRenderer) { render(_) >> RenderOutcome.success('<svg>raw</svg>') },
                stubbedPetriNetRenderer(), stubbedParser(), explainer)

        when:
        HttpResponse<String> response = postJson([source: SEQUENTIAL_PUML])

        then: 'the explainer was called exactly once, with the raw posted source'
        1 * explainer.explain(SEQUENTIAL_PUML) >> [[(PlantUmlExplainer.KEY_INPUT): ['@startuml'], (PlantUmlExplainer.KEY_EXPLAIN): 'starts the diagram', (PlantUmlExplainer.KEY_LINE_NUMBER): 1]]

        and: 'the explanation is the third key, after plantuml and petrinet'
        Map body = assertDualSuccessResponse(response)
        body.keySet().toList() == [RenderEnvelope.KEY_PLANTUML, RenderEnvelope.KEY_PETRINET, RenderEnvelope.KEY_EXPLANATION]
        assertExplanationArray(body) == [[(PlantUmlExplainer.KEY_INPUT): ['@startuml'], (PlantUmlExplainer.KEY_EXPLAIN): 'starts the diagram', (PlantUmlExplainer.KEY_LINE_NUMBER): 1]]
    }

    def 'a 422 response still carries the explanation array — a parser failure does not blank it (the parses are independent)'() {
        given: 'a parser that rejects the source, plus a stubbed explainer'
        ActivityDiagramParser parser = Stub(ActivityDiagramParser)
        parser.parse(_) >> { throw new IllegalArgumentException('must contain an end') }
        startServer(Stub(PlantUmlRenderer) { render(_) >> RenderOutcome.success('<svg>raw</svg>') },
                Stub(PetriNetRenderer), parser, stubbedExplainer())

        when:
        HttpResponse<String> response = postJson([source: INVALID_PUML])

        then:
        Map body = assertDualEnvelopeResponse(response, 422)
        assertEnvelopeError(body, RenderEnvelope.KEY_PETRINET).message == 'must contain an end'
        assertExplanationArray(body).size() == 1
    }

    def 'a 500 response still carries the explanation array — the status comes from the envelopes only'() {
        given: 'a renderer that throws, plus a stubbed explainer'
        PlantUmlRenderer renderer = Stub(PlantUmlRenderer)
        renderer.render(_) >> { throw new RuntimeException('boom') }
        startServer(renderer, stubbedPetriNetRenderer(), stubbedParser(), stubbedExplainer())

        when:
        HttpResponse<String> response = postJson([source: SEQUENTIAL_PUML])

        then:
        Map body = assertDualEnvelopeResponse(response, 500)
        assertEnvelopeError(body, RenderEnvelope.KEY_PLANTUML).message == 'Rendering failed: boom'
        assertExplanationArray(body).size() == 1
    }

    def 'an explain step that throws maps to explanation [] with the status still decided by the two envelopes'() {
        given: 'both artifact steps succeed, but the injected explainer throws'
        PlantUmlExplainer explainer = Stub(PlantUmlExplainer)
        explainer.explain(_) >> { throw new RuntimeException('explain boom') }
        startServer(Stub(PlantUmlRenderer) { render(_) >> RenderOutcome.success('<svg>raw</svg>') },
                stubbedPetriNetRenderer(), stubbedParser(), explainer)

        when:
        HttpResponse<String> response = postJson([source: SEQUENTIAL_PUML])

        then: 'still a 200 — the explanation never influences the status — with explanation == []'
        Map body = assertDualSuccessResponse(response)
        assertEnvelopeSvg(body, RenderEnvelope.KEY_PLANTUML) == '<svg>raw</svg>'
        assertExplanationArray(body) == []
    }

    def 'PlantUML error entries stay in the explanation array with no lineNumber key (presence of the key means has a location)'() {
        given: 'an explainer returning one error entry without a location'
        PlantUmlExplainer explainer = Stub(PlantUmlExplainer) {
            explain(_) >> [[(PlantUmlExplainer.KEY_INPUT): [], (PlantUmlExplainer.KEY_EXPLAIN): 'The input must start with a @start... directive']]
        }
        startServer(Stub(PlantUmlRenderer) { render(_) >> RenderOutcome.success('<svg>raw</svg>') },
                stubbedPetriNetRenderer(), stubbedParser(), explainer)

        when:
        HttpResponse<String> response = postJson([source: SEQUENTIAL_PUML])

        then:
        Map body = assertDualSuccessResponse(response)
        List explanation = assertExplanationArray(body)
        explanation.size() == 1
        Map entry = explanation[0] as Map
        entry[PlantUmlExplainer.KEY_INPUT] == []
        entry[PlantUmlExplainer.KEY_EXPLAIN] == 'The input must start with a @start... directive'
        !entry.containsKey(PlantUmlExplainer.KEY_LINE_NUMBER)
    }

    def 'a 405 response stays flat without an explanation key'() {
        given:
        startServer(Stub(PlantUmlRenderer), stubbedPetriNetRenderer(), stubbedParser(), Stub(PlantUmlExplainer))

        when:
        HttpResponse<String> response = send('GET', '')

        then:
        Map body = assertErrorResponse(response, 405)
        !body.containsKey(RenderEnvelope.KEY_EXPLANATION)
    }

    // --- handle(): the exchange is always closed -------------------------------------------

    def 'handle closes the exchange after answering a 405'() {
        given:
        RenderHandler handler = new RenderHandler(Stub(PlantUmlRenderer), Stub(PetriNetRenderer), Stub(ActivityDiagramParser))
        HttpExchange exchange = mockExchange('GET')

        when:
        handler.handle(exchange)

        then: 'the 405 was sent and the exchange was closed in the finally block'
        1 * exchange.sendResponseHeaders(405, _)
        1 * exchange.close()
    }

    def 'handle closes the exchange after answering a 200 render'() {
        given:
        PlantUmlRenderer renderer = Stub(PlantUmlRenderer) {
            render(_) >> RenderOutcome.success('<svg/>')
        }
        RenderHandler handler = new RenderHandler(renderer, Stub(PetriNetRenderer) {
            render(_) >> RenderOutcome.success('<svg>net</svg>')
        }, stubbedParser())
        HttpExchange exchange = mockExchange('POST', Marshaller.toJson([source: SEQUENTIAL_PUML]))

        when:
        handler.handle(exchange)

        then: 'the 200 was sent with the dual envelope body and the exchange was closed in the finally block'
        1 * exchange.sendResponseHeaders(200, _)
        1 * exchange.close()
    }

    // --- helpers -----------------------------------------------------------------------

    /** A mock exchange for {@code method}, with {@code body} as the UTF-8 request body when given. */
    private HttpExchange mockExchange(String method, String body = null) {
        HttpExchange exchange = Mock(HttpExchange)
        exchange.requestMethod >> method
        if (body != null) {
            exchange.requestBody >> new ByteArrayInputStream(body.getBytes('UTF-8'))
        }
        exchange.responseHeaders >> new Headers()
        exchange.responseBody >> new ByteArrayOutputStream()
        return exchange
    }
}
