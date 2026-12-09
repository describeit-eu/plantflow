package eu.describeit.plantflow.cli.server

import com.sun.net.httpserver.HttpServer
import eu.describeit.plantflow.ActivityDiagramParser
import eu.describeit.plantflow.cli.ServeCommand
import eu.describeit.plantflow.cli.render.PetriNetRenderer
import eu.describeit.plantflow.cli.render.PlantUmlExplainer
import eu.describeit.plantflow.cli.render.PlantUmlRenderer
import groovy.transform.CompileStatic

/**
 * The Render Server of the {@code plantflow serve} subcommand (ticket #83,
 * hardening ticket #84, ADR-0013): a long-running server built on the JDK's
 * built-in HTTP server, exposing {@code POST /api/render}. Binds
 * {@code host:port} (port 0 means an ephemeral port, used by the specs); the
 * {@code serve} subcommand defaults {@code host} to the loopback address
 * {@link ServeCommand#DEFAULT_HOST}, so without {@code --host} the server
 * listens on loopback only. Every {@code POST /api/render} renders both
 * artifacts of the dual-envelope contract (ticket #99, spec #97): the blind
 * PlantUML render and the compiled Petri net render.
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
        this(host, port, renderer, new PetriNetRenderer(), new ActivityDiagramParser())
    }

    /** Package-private seam: the specs inject stubbed renderer, Petri Net Renderer and parser (ticket #99). */
    RenderServer(String host, int port, PlantUmlRenderer renderer, PetriNetRenderer petriNetRenderer, ActivityDiagramParser parser) {
        this(host, port, renderer, petriNetRenderer, parser, new PlantUmlExplainer())
    }

    /** Package-private seam: the specs also inject the explainer (ticket #106, spec #104). */
    RenderServer(String host, int port, PlantUmlRenderer renderer, PetriNetRenderer petriNetRenderer, ActivityDiagramParser parser, PlantUmlExplainer explainer) {
        this.host = host
        this.server = HttpServer.create(new InetSocketAddress(host, port), 0)
        server.createContext(RENDER_PATH, new RenderHandler(renderer, petriNetRenderer, parser, explainer))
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
