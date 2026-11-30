package eu.describeit.plantflow.cli

import eu.describeit.plantflow.Marshaller
import spock.lang.Subject

import java.net.ConnectException
import java.net.Socket
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse

/**
 * Lifecycle spec of the Render Server (ticket #83, ADR-0013): the host/port
 * constructor wiring the default {@link PlantUmlRenderer}, the {@code address}
 * URL with the bound (ephemeral) port, and stop idempotency — after
 * {@code stop()} the listener is closed and accepts no connections.
 */
@Subject(RenderServer)
class RenderServerLifecycleSpec extends CliSpecSupport {

    def 'the host/port constructor wires a default PlantUmlRenderer and serves POST /api/render'() {
        given:
        RenderServer server = new RenderServer('127.0.0.1', 0)
        server.start()

        when:
        HttpResponse<String> response = post(server, Marshaller.toJson([source: SEQUENTIAL_PUML]))

        then:
        response.statusCode() == 200
        Marshaller.fromJson(response.body(), Map).svg.startsWith('<svg')

        cleanup:
        server?.stop()
    }

    def 'getAddress returns the http URL with the bound port (ephemeral when 0 was requested)'() {
        given:
        RenderServer server = new RenderServer('127.0.0.1', 0)
        server.start()

        expect:
        server.port > 0
        server.address == "http://127.0.0.1:${server.port}"

        cleanup:
        server?.stop()
    }

    def 'stop is idempotent and closes the listener'() {
        given:
        RenderServer server = new RenderServer('127.0.0.1', 0)
        server.start()
        int port = server.port

        when: 'the server is stopped twice'
        server.stop()
        server.stop()

        then: 'no exception is thrown and new connections are refused'
        noExceptionThrown()
        when:
        Socket socket = new Socket('127.0.0.1', port)
        socket.close()
        then:
        thrown(ConnectException)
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
