package eu.describeit.plantflow.cli.server

import eu.describeit.plantflow.cli.render.RenderEnvelope
import spock.lang.Subject

import java.net.http.HttpResponse

/**
 * Lifecycle spec of the Render Server (ticket #83, per-artifact endpoints of
 * spec #111 ticket #113, ADR-0013): the host/port constructor wiring the default
 * steps, the {@code address} URL with the bound (ephemeral) port, and stop
 * idempotency — after {@code stop()} the listener is closed and accepts no
 * connections.
 */
@Subject(RenderServer)
class RenderServerLifecycleSpec extends RenderServerSpecSupport {

    def 'the host/port constructor wires the default steps and serves all three per-artifact endpoints'() {
        given: 'a server from the two-arg host/port constructor'
        startServer()

        expect: 'the render endpoints answer their bare artifact payloads'
        Map diagram = assertSvgSuccessResponse(postJson(RenderServer.DIAGRAM_RENDER_PATH, [source: SEQUENTIAL_PUML]))
        diagram[RenderEnvelope.KEY_SVG] != null
        Map petriNet = assertSvgSuccessResponse(postJson(RenderServer.PETRINET_RENDER_PATH, [source: SEQUENTIAL_PUML]))
        petriNet[RenderEnvelope.KEY_SVG] != null
        assertExplanationResponse(postJson(RenderServer.DIAGRAM_EXPLAIN_PATH, [source: SEQUENTIAL_PUML])) != null

        and: 'the old bundled endpoint answers 404'
        post('/api/render', '{}').statusCode() == 404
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
