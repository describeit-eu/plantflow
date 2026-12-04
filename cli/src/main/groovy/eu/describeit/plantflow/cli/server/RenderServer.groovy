package eu.describeit.plantflow.cli.server

import com.sun.net.httpserver.HttpServer
import eu.describeit.plantflow.cli.ServeCommand
import eu.describeit.plantflow.cli.render.PlantUmlRenderer
import groovy.transform.CompileStatic

/**
 * The Render Server of the {@code plantflow serve} subcommand (ticket #83,
 * hardening ticket #84, ADR-0013): a long-running server built on the JDK's
 * built-in HTTP server, exposing {@code POST /api/render}. Binds
 * {@code host:port} (port 0 means an ephemeral port, used by the specs); the
 * {@code serve} subcommand defaults {@code host} to the loopback address
 * {@link ServeCommand#DEFAULT_HOST}, so without {@code --host} the server
 * listens on loopback only. Render only — no Activity Diagram Parser
 * validation.
 */
@CompileStatic
class RenderServer {

    static final String RENDER_PATH = '/api/render'

    private final HttpServer server
    private final String host

    RenderServer(String host, int port) {
        this(host, port, new PlantUmlRenderer())
    }

    RenderServer(String host, int port, PlantUmlRenderer renderer) {
        this.host = host
        this.server = HttpServer.create(new InetSocketAddress(host, port), 0)
        server.createContext(RENDER_PATH, new RenderHandler(renderer))
    }

    void start() {
        server.start()
    }

    void stop() {
        server.stop(0)
    }

    /** The port the server is bound to (differs from the requested one when 0 = ephemeral). */
    int getPort() {
        return server.address.port
    }

    /**
     * The socket address the server is actually bound to — the seam proving
     * the bind address (ticket #84: loopback unless {@code --host} says
     * otherwise).
     */
    InetSocketAddress getBoundAddress() {
        return server.address
    }

    /** The {@code http://host:port} address the server listens on. */
    String getAddress() {
        return "http://${host}:${port}"
    }
}
