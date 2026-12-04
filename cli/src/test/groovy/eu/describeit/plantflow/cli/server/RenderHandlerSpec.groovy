package eu.describeit.plantflow.cli.server

import com.sun.net.httpserver.Headers
import com.sun.net.httpserver.HttpExchange
import eu.describeit.plantflow.Marshaller
import eu.describeit.plantflow.cli.render.PlantUmlRenderer
import eu.describeit.plantflow.cli.render.RenderOutcome
import spock.lang.Subject

import java.net.http.HttpResponse

/**
 * Spec for the {@code POST /api/render} handler's failure mapping (ticket #83,
 * ADR-0013): when the {@link PlantUmlRenderer} throws, the handler answers a
 * JSON {@code 500} error body (never a dropped connection), naming the
 * exception's message — or its class when the exception carries no message.
 * The renderer is injected through the {@link RenderServer} seam and the
 * server runs in-process on an ephemeral port.
 */
@Subject(RenderHandler)
class RenderHandlerSpec extends RenderServerSpecSupport {

    def 'a renderer exception returns 500 with the exception message as a JSON error body'() {
        given: 'a renderer that always fails'
        PlantUmlRenderer renderer = Stub(PlantUmlRenderer)
        renderer.render(_) >> { throw new RuntimeException('boom') }
        startServer(renderer)

        when:
        HttpResponse<String> response = postJson([source: SEQUENTIAL_PUML])

        then:
        Map body = assertErrorResponse(response, 500)
        body.error.message == 'Rendering failed: boom'
        body.error.line == null
    }

    def 'a renderer exception without a message returns 500 naming the exception class'() {
        given: 'a renderer that fails with a message-less exception'
        PlantUmlRenderer renderer = Stub(PlantUmlRenderer)
        renderer.render(_) >> { throw new RuntimeException((String) null) }
        startServer(renderer)

        when:
        HttpResponse<String> response = postJson([source: SEQUENTIAL_PUML])

        then:
        assertErrorResponse(response, 500).error.message == 'Rendering failed: RuntimeException'
    }

    // --- handle(): the exchange is always closed -------------------------------------------

    def 'handle closes the exchange after answering a 405'() {
        given:
        RenderHandler handler = new RenderHandler(Stub(PlantUmlRenderer))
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
        RenderHandler handler = new RenderHandler(renderer)
        HttpExchange exchange = mockExchange('POST', Marshaller.toJson([source: SEQUENTIAL_PUML]))

        when:
        handler.handle(exchange)

        then: 'the 200 was sent with the SVG body and the exchange was closed in the finally block'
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
