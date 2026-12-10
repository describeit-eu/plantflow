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
 * built-in HTTP server, exposing the three per-artifact POST endpoints of
 * spec #111 (ticket #113) — {@link #DIAGRAM_RENDER_PATH},
 * {@link #PETRINET_RENDER_PATH} and {@link #DIAGRAM_EXPLAIN_PATH}, each
 * guarded by a {@link RenderHandler} dispatching to its {@link RenderStep}.
 * The old bundled {@code /api/render} endpoint is hard-removed: as an
 * unregistered path it answers 404. It also serves its own contract (ticket #114):
 * {@link #OPENAPI_SPEC_PATH}, {@link #SCHEMAS_PATH} and the Swagger UI at
 * {@link #SWAGGER_UI_PATH}. Binds {@code host:port} (port 0 means an
 * ephemeral port, used by the specs); the {@code serve} subcommand defaults
 * {@code host} to the loopback address {@link ServeCommand#DEFAULT_HOST}, so
 * without {@code --host} the server listens on loopback only.
 */
@CompileStatic
class RenderServer {

    /** The blind PlantUML render endpoint (Diagram Preview artifact). */
    static final String DIAGRAM_RENDER_PATH = '/api/diagram/render'

    /** The compiled Petri net render endpoint (Petri Net Preview artifact). */
    static final String PETRINET_RENDER_PATH = '/api/petrinet/render'

    /** The line-by-line explanation endpoint (Explanation artifact). */
    static final String DIAGRAM_EXPLAIN_PATH = '/api/diagram/explain'

    /** The served OpenAPI 3.0.4 document (spec #111, ticket #114). */
    static final String OPENAPI_SPEC_PATH = '/api/openapi.yaml'

    /** The served JSON Schema documents (spec #111, ticket #114). */
    static final String SCHEMAS_PATH = '/api/schemas/'

    /** The Swagger UI route (spec #111, ticket #114). */
    static final String SWAGGER_UI_PATH = '/api/docs/'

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
        this(host, port,
                new RenderHandler(DIAGRAM_RENDER_PATH, new DiagramRenderStep(renderer)),
                new RenderHandler(PETRINET_RENDER_PATH, new PetriNetRenderStep(petriNetRenderer, parser)),
                new RenderHandler(DIAGRAM_EXPLAIN_PATH, new DiagramExplainStep(new PlantUmlExplainer())))
    }

    /**
     * Package-private seam: the specs inject the three fully composed handlers —
     * including the explainer (ticket #106, spec #104) — keeping every constructor
     * at or under the CodeNarc ParameterCount limit of 5.
     */
    RenderServer(String host, int port, RenderHandler diagramRenderHandler, RenderHandler petriNetRenderHandler, RenderHandler explainHandler) {
        this.host = host
        this.server = HttpServer.create(new InetSocketAddress(host, port), 0)
        server.createContext(DIAGRAM_RENDER_PATH, diagramRenderHandler)
        server.createContext(PETRINET_RENDER_PATH, petriNetRenderHandler)
        server.createContext(DIAGRAM_EXPLAIN_PATH, explainHandler)
        registerContractRoutes(server)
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

    /** Registers the self-served contract routes (ticket #114): the OpenAPI document, the schemas and the Swagger UI. */
    private static void registerContractRoutes(HttpServer server) {
        server.createContext(OPENAPI_SPEC_PATH, new ApiSpecHandler())
        server.createContext(SCHEMAS_PATH, new ApiSchemaHandler())
        server.createContext(SWAGGER_UI_PATH, new SwaggerUiHandler())
    }
}
