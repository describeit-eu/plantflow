package eu.describeit.plantflow.cli.server

import com.sun.net.httpserver.Headers
import com.sun.net.httpserver.HttpExchange
import eu.describeit.plantflow.ActivityDiagramParser
import eu.describeit.plantflow.Marshaller
import eu.describeit.plantflow.cli.render.PetriNetRenderer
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
        startServer(renderer, Stub(PetriNetRenderer) { render(_) >> RenderOutcome.success('<svg>net</svg>') },
                Stub(ActivityDiagramParser) { parse(_) >> sequentialNet() })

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
        startServer(renderer, Stub(PetriNetRenderer) { render(_) >> RenderOutcome.success('<svg>net</svg>') },
                Stub(ActivityDiagramParser) { parse(_) >> sequentialNet() })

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

    def 'a petriNetRenderer exception returns 500 with dual envelopes: the petrinet step carries the error'() {
        given: 'a Petri Net Renderer that always throws'
        PetriNetRenderer petriNet = Stub(PetriNetRenderer)
        petriNet.render(_) >> { throw new IllegalStateException('net boom') }
        startServer(Stub(PlantUmlRenderer) { render(_) >> RenderOutcome.success('<svg>raw</svg>') }, petriNet,
                Stub(ActivityDiagramParser) { parse(_) >> sequentialNet() })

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
                Stub(PetriNetRenderer) { render(_) >> RenderOutcome.success('<svg>net</svg>') },
                Stub(ActivityDiagramParser) { parse(_) >> sequentialNet() })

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
                Stub(PetriNetRenderer) { render(_) >> RenderOutcome.success('<svg>net</svg>') },
                Stub(ActivityDiagramParser) { parse(_) >> sequentialNet() })

        when:
        HttpResponse<String> response = postJson([source: SEQUENTIAL_PUML])

        then:
        Map body = assertDualSuccessResponse(response)
        assertEnvelopeSvg(body, RenderEnvelope.KEY_PLANTUML) == '<svg>raw</svg>'
        assertEnvelopeSvg(body, RenderEnvelope.KEY_PETRINET) == '<svg>net</svg>'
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
        }, Stub(ActivityDiagramParser) { parse(_) >> sequentialNet() })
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
