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
 * Spec for the per-endpoint failure mapping of the Render Server (spec #111,
 * ticket #113, ADR-0013): each POST endpoint's {@link RenderStep} maps its own
 * outcome to the bare artifact envelope — 200 SVG, 422 error envelope, 500
 * {@code "Rendering failed: ..."} envelope (never a dropped connection) — and
 * the explain endpoint always answers 200 with an array ({@code []} when the
 * explain step throws). The renderer, Petri Net Renderer, parser and explainer
 * are injected through the seams and the server runs in-process on an ephemeral
 * port; the stubbed cases drive the full 200/422/500 matrix without real PlantUML.
 */
@Subject([RenderHandler, DiagramRenderStep, PetriNetRenderStep, DiagramExplainStep])
class RenderHandlerSpec extends RenderServerSpecSupport {

    // --- POST /api/diagram/render -----------------------------------------------------------

    def 'diagram/render: a renderer exception returns 500 with the line-null "Rendering failed" error envelope'() {
        given: 'a renderer that always fails'
        PlantUmlRenderer renderer = Stub(PlantUmlRenderer)
        renderer.render(_) >> { throw new RuntimeException('boom') }
        startServer(renderer, stubbedPetriNetRenderer(), stubbedParser(), stubbedExplainer())

        when:
        HttpResponse<String> response = postJson(RenderServer.DIAGRAM_RENDER_PATH, [source: SEQUENTIAL_PUML])

        then:
        Map error = assertArtifactErrorResponse(response, 500)
        error[RenderEnvelope.KEY_LINE] == null
        error[RenderEnvelope.KEY_MESSAGE] == 'Rendering failed: boom'
    }

    def 'diagram/render: a renderer exception without a message returns 500 naming the exception class'() {
        given: 'a renderer that fails with a message-less exception'
        PlantUmlRenderer renderer = Stub(PlantUmlRenderer)
        renderer.render(_) >> { throw new RuntimeException((String) null) }
        startServer(renderer, stubbedPetriNetRenderer(), stubbedParser(), stubbedExplainer())

        when:
        HttpResponse<String> response = postJson(RenderServer.DIAGRAM_RENDER_PATH, [source: SEQUENTIAL_PUML])

        then:
        assertArtifactErrorResponse(response, 500)[RenderEnvelope.KEY_MESSAGE] == 'Rendering failed: RuntimeException'
    }

    def 'diagram/render: a PlantUML render-outcome error returns 422 with the error envelope'() {
        given: 'a renderer reporting a PlantUML syntax error'
        startServer(Stub(PlantUmlRenderer) { render(_) >> RenderOutcome.error(3, 'Syntax Error?') },
                stubbedPetriNetRenderer(), stubbedParser(), stubbedExplainer())

        when:
        HttpResponse<String> response = postJson(RenderServer.DIAGRAM_RENDER_PATH, [source: SYNTAX_ERROR_PUML])

        then:
        Map error = assertArtifactErrorResponse(response, 422)
        error[RenderEnvelope.KEY_LINE] == 3
        error[RenderEnvelope.KEY_MESSAGE] == 'Syntax Error?'
    }

    def 'diagram/render: a successful render returns 200 with the bare SVG envelope'() {
        given:
        startServer(Stub(PlantUmlRenderer) { render(_) >> RenderOutcome.success('<svg>raw</svg>') },
                stubbedPetriNetRenderer(), stubbedParser(), stubbedExplainer())

        when:
        HttpResponse<String> response = postJson(RenderServer.DIAGRAM_RENDER_PATH, [source: SEQUENTIAL_PUML])

        then:
        Map body = assertSvgSuccessResponse(response)
        body[RenderEnvelope.KEY_SVG] == '<svg>raw</svg>'
    }

    // --- POST /api/petrinet/render -----------------------------------------------------------

    def 'petrinet/render: a parser failure returns 422 with line null and the parser message'() {
        given: 'a parser that rejects the source like an invalid Activity Diagram'
        ActivityDiagramParser parser = Stub(ActivityDiagramParser)
        parser.parse(_) >> { throw new IllegalArgumentException('must contain an end') }
        startServer(Stub(PlantUmlRenderer) { render(_) >> RenderOutcome.success('<svg>raw</svg>') },
                Stub(PetriNetRenderer), parser, stubbedExplainer())

        when:
        HttpResponse<String> response = postJson(RenderServer.PETRINET_RENDER_PATH, [source: INVALID_PUML])

        then:
        Map error = assertArtifactErrorResponse(response, 422)
        error[RenderEnvelope.KEY_LINE] == null
        error[RenderEnvelope.KEY_MESSAGE] == 'must contain an end'
    }

    def 'petrinet/render: a parser that throws an unexpected non-IllegalArgumentException returns 500 with the "Rendering failed" envelope'() {
        given: 'a parser throwing a RuntimeException (not the IllegalArgumentException of a parse failure)'
        ActivityDiagramParser parser = Stub(ActivityDiagramParser)
        parser.parse(_) >> { throw new RuntimeException('parser boom') }
        startServer(Stub(PlantUmlRenderer) { render(_) >> RenderOutcome.success('<svg>raw</svg>') },
                Stub(PetriNetRenderer), parser, stubbedExplainer())

        when:
        HttpResponse<String> response = postJson(RenderServer.PETRINET_RENDER_PATH, [source: SEQUENTIAL_PUML])

        then:
        Map error = assertArtifactErrorResponse(response, 500)
        error[RenderEnvelope.KEY_LINE] == null
        error[RenderEnvelope.KEY_MESSAGE] == 'Rendering failed: parser boom'
    }

    def 'petrinet/render: a Petri Net Renderer exception returns 500 with the "Rendering failed" envelope'() {
        given: 'a Petri Net Renderer that always throws'
        PetriNetRenderer petriNet = Stub(PetriNetRenderer)
        petriNet.render(_) >> { throw new IllegalStateException('net boom') }
        startServer(Stub(PlantUmlRenderer) { render(_) >> RenderOutcome.success('<svg>raw</svg>') }, petriNet,
                stubbedParser(), stubbedExplainer())

        when:
        HttpResponse<String> response = postJson(RenderServer.PETRINET_RENDER_PATH, [source: SEQUENTIAL_PUML])

        then:
        Map error = assertArtifactErrorResponse(response, 500)
        error[RenderEnvelope.KEY_LINE] == null
        error[RenderEnvelope.KEY_MESSAGE] == 'Rendering failed: net boom'
    }

    def 'petrinet/render: a render-outcome error from the Petri Net Renderer returns 422 with the error envelope'() {
        given:
        startServer(Stub(PlantUmlRenderer) { render(_) >> RenderOutcome.success('<svg>raw</svg>') },
                Stub(PetriNetRenderer) { render(_) >> RenderOutcome.error(7, 'net syntax error') },
                stubbedParser(), stubbedExplainer())

        when:
        HttpResponse<String> response = postJson(RenderServer.PETRINET_RENDER_PATH, [source: SEQUENTIAL_PUML])

        then:
        Map error = assertArtifactErrorResponse(response, 422)
        error[RenderEnvelope.KEY_LINE] == 7
        error[RenderEnvelope.KEY_MESSAGE] == 'net syntax error'
    }

    def 'petrinet/render: a successful parse + render returns 200 with the bare SVG envelope'() {
        given:
        startServer(Stub(PlantUmlRenderer) { render(_) >> RenderOutcome.success('<svg>raw</svg>') },
                stubbedPetriNetRenderer(), stubbedParser(), stubbedExplainer())

        when:
        HttpResponse<String> response = postJson(RenderServer.PETRINET_RENDER_PATH, [source: SEQUENTIAL_PUML])

        then:
        Map body = assertSvgSuccessResponse(response)
        body[RenderEnvelope.KEY_SVG] == '<svg>net</svg>'
    }

    // --- POST /api/diagram/explain -----------------------------------------------------------

    def 'diagram/explain: returns 200 with the bare explanation array computed from the raw posted source'() {
        given: 'a mock explainer recording the call'
        PlantUmlExplainer explainer = Mock(PlantUmlExplainer)
        startServer(Stub(PlantUmlRenderer) { render(_) >> RenderOutcome.success('<svg>raw</svg>') },
                stubbedPetriNetRenderer(), stubbedParser(), explainer)

        when:
        HttpResponse<String> response = postJson(RenderServer.DIAGRAM_EXPLAIN_PATH, [source: SEQUENTIAL_PUML])

        then: 'the explainer was called exactly once, with the raw posted source'
        1 * explainer.explain(SEQUENTIAL_PUML) >> [[(PlantUmlExplainer.KEY_INPUT): ['@startuml'], (PlantUmlExplainer.KEY_EXPLAIN): 'starts the diagram', (PlantUmlExplainer.KEY_LINE_NUMBER): 1]]

        and:
        assertExplanationResponse(response) == [[(PlantUmlExplainer.KEY_INPUT): ['@startuml'], (PlantUmlExplainer.KEY_EXPLAIN): 'starts the diagram', (PlantUmlExplainer.KEY_LINE_NUMBER): 1]]
    }

    def 'diagram/explain: an explain step that throws maps to 200 with []'() {
        given: 'an injected explainer that throws'
        PlantUmlExplainer explainer = Stub(PlantUmlExplainer)
        explainer.explain(_) >> { throw new RuntimeException('explain boom') }
        startServer(Stub(PlantUmlRenderer) { render(_) >> RenderOutcome.success('<svg>raw</svg>') },
                stubbedPetriNetRenderer(), stubbedParser(), explainer)

        when:
        HttpResponse<String> response = postJson(RenderServer.DIAGRAM_EXPLAIN_PATH, [source: SEQUENTIAL_PUML])

        then:
        assertExplanationResponse(response) == []
    }

    def 'diagram/explain: PlantUML error entries stay in the array with no lineNumber key (presence of the key means has a location)'() {
        given: 'an explainer returning one error entry without a location'
        PlantUmlExplainer explainer = Stub(PlantUmlExplainer) {
            explain(_) >> [[(PlantUmlExplainer.KEY_INPUT): [], (PlantUmlExplainer.KEY_EXPLAIN): 'The input must start with a @start... directive']]
        }
        startServer(Stub(PlantUmlRenderer) { render(_) >> RenderOutcome.success('<svg>raw</svg>') },
                stubbedPetriNetRenderer(), stubbedParser(), explainer)

        when:
        HttpResponse<String> response = postJson(RenderServer.DIAGRAM_EXPLAIN_PATH, [source: SEQUENTIAL_PUML])

        then:
        List explanation = assertExplanationResponse(response)
        explanation.size() == 1
        Map entry = explanation[0] as Map
        entry[PlantUmlExplainer.KEY_INPUT] == []
        entry[PlantUmlExplainer.KEY_EXPLAIN] == 'The input must start with a @start... directive'
        !entry.containsKey(PlantUmlExplainer.KEY_LINE_NUMBER)
    }

    // --- shared transport guards stay flat ----------------------------------------------------

    def 'a 405 response stays flat with no svg or error-envelope keys on every endpoint'() {
        given:
        startServer(Stub(PlantUmlRenderer), stubbedPetriNetRenderer(), stubbedParser(), Stub(PlantUmlExplainer))

        expect:
        Map body = assertErrorResponse(send(path, 'GET', ''), 405)
        !body.containsKey(RenderEnvelope.KEY_SVG)

        where:
        path << [RenderServer.DIAGRAM_RENDER_PATH, RenderServer.PETRINET_RENDER_PATH, RenderServer.DIAGRAM_EXPLAIN_PATH]
    }

    // --- handle(): the exchange is always closed ---------------------------------------------

    def 'handle closes the exchange after answering a 405'() {
        given:
        RenderHandler handler = new RenderHandler(RenderServer.DIAGRAM_RENDER_PATH, Stub(RenderStep))
        HttpExchange exchange = mockExchange('GET')

        when:
        handler.handle(exchange)

        then: 'the 405 was sent and the exchange was closed in the finally block'
        1 * exchange.sendResponseHeaders(405, _)
        1 * exchange.close()
    }

    def 'handle closes the exchange after answering a 200 render'() {
        given:
        RenderHandler handler = new RenderHandler(RenderServer.DIAGRAM_RENDER_PATH,
                new DiagramRenderStep(Stub(PlantUmlRenderer) { render(_) >> RenderOutcome.success('<svg/>') }))
        HttpExchange exchange = mockExchange('POST', Marshaller.toJson([source: SEQUENTIAL_PUML]))

        when:
        handler.handle(exchange)

        then: 'the 200 was sent with the SVG envelope body and the exchange was closed in the finally block'
        1 * exchange.sendResponseHeaders(200, _)
        1 * exchange.close()
    }

    // --- helpers ------------------------------------------------------------------------------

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
