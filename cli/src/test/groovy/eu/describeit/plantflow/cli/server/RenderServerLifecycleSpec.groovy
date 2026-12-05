package eu.describeit.plantflow.cli.server

import eu.describeit.plantflow.cli.render.RenderEnvelope
import spock.lang.Subject

import java.net.http.HttpResponse

/**
 * Lifecycle spec of the Render Server (ticket #83, dual-envelope ticket #99,
 * ADR-0013): the host/port constructor wiring the default renderers, the {@code address}
 * URL with the bound (ephemeral) port, and stop idempotency — after
 * {@code stop()} the listener is closed and accepts no connections.
 */
@Subject(RenderServer)
class RenderServerLifecycleSpec extends RenderServerSpecSupport {

    def 'the host/port constructor wires the default renderers and serves the dual envelope of POST /api/render'() {
        given: 'a server from the two-arg host/port constructor'
        startServer()

        when:
        HttpResponse<String> response = postJson([source: SEQUENTIAL_PUML])

        then:
        Map body = assertDualSuccessResponse(response)
        assertEnvelopeSvg(body, RenderEnvelope.KEY_PLANTUML)
        assertEnvelopeSvg(body, RenderEnvelope.KEY_PETRINET)
    }

    def 'getAddress returns the http URL with the bound port (ephemeral when 0 was requested)'() {
        given:
        startServer()

        expect:
        server.port > 0
        server.address == "http://127.0.0.1:${server.port}"
    }

    def 'stop is idempotent and closes the listener'() {
        given:
        startServer()
        int port = server.port

        when: 'the server is stopped twice'
        server.stop()
        server.stop()

        then: 'no exception is thrown and new connections are refused'
        noExceptionThrown()
        assertConnectionsRefused('127.0.0.1', port)
    }
}
