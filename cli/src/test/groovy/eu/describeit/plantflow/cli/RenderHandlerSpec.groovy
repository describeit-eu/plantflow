package eu.describeit.plantflow.cli

import eu.describeit.plantflow.Marshaller
import spock.lang.Subject

import java.net.http.HttpClient
import java.net.http.HttpRequest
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
class RenderHandlerSpec extends CliSpecSupport {

    private RenderServer server

    def cleanup() {
        server?.stop()
    }

    def 'a renderer exception returns 500 with the exception message as a JSON error body'() {
        given: 'a renderer that always fails'
        PlantUmlRenderer renderer = Stub(PlantUmlRenderer)
        renderer.render(_) >> { throw new RuntimeException('boom') }
        server = new RenderServer('127.0.0.1', 0, renderer)
        server.start()

        when:
        HttpResponse<String> response = post(server, Marshaller.toJson([source: SEQUENTIAL_PUML]))

        then:
        response.statusCode() == 500
        response.headers().firstValue('Content-Type').orElse('').startsWith('application/json')
        def body = Marshaller.fromJson(response.body(), Map)
        body.error.message == 'Rendering failed: boom'
        body.error.line == null
        !body.containsKey('svg')
    }

    def 'a renderer exception without a message returns 500 naming the exception class'() {
        given: 'a renderer that fails with a message-less exception'
        PlantUmlRenderer renderer = Stub(PlantUmlRenderer)
        renderer.render(_) >> { throw new RuntimeException((String) null) }
        server = new RenderServer('127.0.0.1', 0, renderer)
        server.start()

        when:
        HttpResponse<String> response = post(server, Marshaller.toJson([source: SEQUENTIAL_PUML]))

        then:
        response.statusCode() == 500
        Marshaller.fromJson(response.body(), Map).error.message == 'Rendering failed: RuntimeException'
    }

    // --- helpers -----------------------------------------------------------------------

    private static HttpResponse<String> post(RenderServer server, String body) {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:${server.port}${RenderServer.RENDER_PATH}"))
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .header('Content-Type', 'application/json')
                .build()
        return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString())
    }
}
