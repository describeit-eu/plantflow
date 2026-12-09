package eu.describeit.plantflow.cli.server

import com.fasterxml.jackson.core.JsonProcessingException
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpHandler
import eu.describeit.plantflow.ActivityDiagramParser
import eu.describeit.plantflow.Marshaller
import eu.describeit.plantflow.cli.render.PetriNetRenderer
import eu.describeit.plantflow.cli.render.PlantUmlExplainer
import eu.describeit.plantflow.cli.render.PlantUmlRenderer
import eu.describeit.plantflow.cli.render.RenderEnvelope
import eu.describeit.plantflow.cli.render.RenderOutcome
import eu.describeit.plantflow.engine.PetriNetStructure
import groovy.transform.CompileStatic

/**
 * The {@code POST /api/render} handler of the Render Server (ticket #83,
 * hardening ticket #84, dual-envelope ticket #99, spec #97, triple-property
 * ticket #106, spec #104, ADR-0013): JSON {@code {"source": "<PlantUML>"}} in,
 * then the triple-property response out — the keys {@code plantuml} and
 * {@code petrinet} each carry one artifact envelope {@code {"svg": ...}} or
 * {@code {"error": {"line": ..., "message": ...}}} with that artifact's real
 * outcome, and the key {@code explanation} carries PlantUML's line-by-line
 * explanation array of the raw source (see {@link PlantUmlExplainer}):
 * <ul>
 *   <li>{@code 200} iff both envelopes are SVGs — the blind PlantUML render
 *       of the raw source and the parse + compile + Petri Net Renderer render
 *       of the compiled net,</li>
 *   <li>{@code 422} when either envelope is an error (a succeeded artifact
 *       still delivers its SVG under a 422); a parse/compile failure is a
 *       petrinet envelope error with {@code line: null} and the parser's
 *       message,</li>
 *   <li>{@code 500} with the same top-level properties when a render step throws
 *       unexpectedly (the throwing step carries
 *       {@code {"error": {"line": null, "message": "Rendering failed: ..."}}} —
 *       the error image is never returned),</li>
 *   <li>{@code 413} when the request body exceeds {@link #MAX_BODY_BYTES}
 *       (1 MiB, 1_048_576 bytes) — rejected without being rendered,</li>
 *   <li>{@code 400} for malformed JSON or a missing/non-string source,</li>
 *   <li>{@code 405} for any method other than POST.</li>
 * </ul>
 * 200/422/500 always carry the {@code explanation} array (last key), computed
 * from the raw posted source by its own independent PlantUML parse — it never
 * influences the status code and is {@code []} when the explain step throws.
 * 400/405/413 keep the flat {@code {"error": {"message": ...}}} bodies — no
 * envelopes, no {@code explanation}. Both renders run through the shared
 * {@link PlantUmlRenderer} and the explain step through the shared
 * {@link PlantUmlExplainer}, so the enforced {@code SANDBOX} profile applies
 * to all three; the steps always run, independently (no fail-fast),
 * sequentially in that order (render, compile+render, explain).
 */
@CompileStatic
class RenderHandler implements HttpHandler {

    /** The request-body size limit: bodies over 1 MiB (1,048,576 bytes) are rejected with 413 (ticket #84). */
    static final int MAX_BODY_BYTES = 1_048_576

    private static final String POST = 'POST'
    private static final String UTF_8 = 'UTF-8'
    private static final String CONTENT_TYPE = 'application/json; charset=utf-8'
    private static final String HEADER_CONTENT_TYPE = 'Content-Type'
    private static final String KEY_SOURCE = 'source'
    private static final int STATUS_OK = 200
    private static final int STATUS_BAD_REQUEST = 400
    private static final int STATUS_METHOD_NOT_ALLOWED = 405
    private static final int STATUS_TOO_LARGE = 413
    private static final int STATUS_SYNTAX_ERROR = 422
    private static final int STATUS_INTERNAL_ERROR = 500
    private static final String MSG_METHOD_NOT_ALLOWED = "Only POST is supported on ${RenderServer.RENDER_PATH}"
    private static final String MSG_BAD_JSON = 'Malformed JSON body: '
    private static final String MSG_MISSING_SOURCE = 'Missing or non-string "source" in the JSON body'
    private static final String MSG_BODY_TOO_LARGE = "Request body exceeds the ${MAX_BODY_BYTES} byte limit"
    private static final String MSG_RENDER_FAILED = 'Rendering failed: '

    private final PlantUmlRenderer renderer
    private final PetriNetRenderer petriNetRenderer
    private final ActivityDiagramParser parser
    private final PlantUmlExplainer explainer

    RenderHandler(PlantUmlRenderer renderer) {
        this(renderer, new PetriNetRenderer(), new ActivityDiagramParser(), new PlantUmlExplainer())
    }

    /** Package-private seam: the specs inject stubbed renderer, Petri Net Renderer and parser. */
    RenderHandler(PlantUmlRenderer renderer, PetriNetRenderer petriNetRenderer, ActivityDiagramParser parser) {
        this(renderer, petriNetRenderer, parser, new PlantUmlExplainer())
    }

    /** Package-private seam: the specs also inject the explainer (ticket #106, spec #104). */
    RenderHandler(PlantUmlRenderer renderer, PetriNetRenderer petriNetRenderer, ActivityDiagramParser parser, PlantUmlExplainer explainer) {
        this.renderer = renderer
        this.petriNetRenderer = petriNetRenderer
        this.parser = parser
        this.explainer = explainer
    }

    /** One HTTP response: the status code and the JSON payload. */
    private static class Response {
        final int status
        final Map<String, Object> payload

        Response(int status, Map<String, Object> payload) {
            this.status = status
            this.payload = payload
        }
    }

    /** One rendered artifact: its envelope and whether its step threw unexpectedly (→ 500). */
    private static class Artifact {
        final Map<String, Object> envelope
        final boolean threw

        Artifact(Map<String, Object> envelope, boolean threw) {
            this.envelope = envelope
            this.threw = threw
        }
    }

    @Override
    void handle(HttpExchange exchange) throws IOException {
        try {
            if (exchange.requestMethod != POST) {
                respond(exchange, new Response(STATUS_METHOD_NOT_ALLOWED, errorPayload(MSG_METHOD_NOT_ALLOWED)))
                return
            }
            // read at most one byte over the limit, so an oversized body is
            // rejected without ever being fully buffered or rendered (ticket #84)
            byte[] bodyBytes = exchange.requestBody.readNBytes(MAX_BODY_BYTES + 1)
            if (bodyBytes.length > MAX_BODY_BYTES) {
                respond(exchange, new Response(STATUS_TOO_LARGE, errorPayload(MSG_BODY_TOO_LARGE)))
                return
            }
            respond(exchange, renderResponse(new String(bodyBytes, UTF_8)))
        } finally {
            exchange.close()
        }
    }

    private static Map<String, Object> errorPayload(String message) {
        return [(RenderEnvelope.KEY_ERROR): [(RenderEnvelope.KEY_MESSAGE): message]]
    }

/**
     * The 500 artifact of an unexpectedly thrown render step: an error envelope with
     * {@code line: null} and {@code "Rendering failed: ..."}. Plain concatenation keeps
     * the message a JSON string (a GString would marshal as an object).
     */
    private static Artifact failureArtifact(Exception e) {
        return new Artifact(RenderEnvelope.of(RenderOutcome.error(null, MSG_RENDER_FAILED + (e.message ?: e.class.simpleName))), true)
    }

    private static void respond(HttpExchange exchange, Response response) throws IOException {
        byte[] body = Marshaller.toJson(response.payload).getBytes(UTF_8)
        exchange.responseHeaders.set(HEADER_CONTENT_TYPE, CONTENT_TYPE)
        exchange.sendResponseHeaders(response.status, body.length)
        exchange.responseBody.withCloseable { OutputStream out -> out.write(body) }
    }

    /** The response for one request body, per the {@code /api/render} contract. */
    private Response renderResponse(String body) {
        Object parsed
        try {
            parsed = Marshaller.fromJson(body, Object)
        } catch (JsonProcessingException e) {
            // JsonProcessingException#getMessage never returns null (Jackson falls back to "N/A");
            // plain concatenation keeps the message a JSON string (a GString would marshal as an object)
            return new Response(STATUS_BAD_REQUEST, errorPayload(MSG_BAD_JSON + e.message))
        }
        if (!(parsed instanceof Map) || !(((Map<?, ?>) parsed).get(KEY_SOURCE) instanceof String)) {
            return new Response(STATUS_BAD_REQUEST, errorPayload(MSG_MISSING_SOURCE))
        }
        String source = (String) ((Map<?, ?>) parsed).get(KEY_SOURCE)
        return dualResponse(source)
    }

    /**
     * Renders both artifacts from {@code source} — first the blind PlantUML render,
     * then parse + compile + Petri Net Renderer render — then explains the raw source
     * (spec #104), and maps the two outcomes plus the explanation array to the
     * 200 / 422 / 500 triple-property response. All three steps always run,
     * independently of each other (no fail-fast), sequentially in that order; the
     * explanation never influences the status code.
     */
    private Response dualResponse(String source) {
        Artifact plantuml = renderPlantumlArtifact(source)
        Artifact petrinet = renderPetrinetArtifact(source)
        List<Map<String, Object>> explanation = explainSource(source)
        Map<String, Object> payload = [
                (RenderEnvelope.KEY_PLANTUML): plantuml.envelope,
                (RenderEnvelope.KEY_PETRINET): petrinet.envelope,
                (RenderEnvelope.KEY_EXPLANATION): explanation,
        ]
        if (plantuml.threw || petrinet.threw) {
            return new Response(STATUS_INTERNAL_ERROR, payload)
        }
        if (plantuml.envelope.containsKey(RenderEnvelope.KEY_ERROR) || petrinet.envelope.containsKey(RenderEnvelope.KEY_ERROR)) {
            return new Response(STATUS_SYNTAX_ERROR, payload)
        }
        return new Response(STATUS_OK, payload)
    }

    /**
     * The blind PlantUML render of the raw source (ADR-0013). The catch stays broad
     * on purpose: PlantUML's {@code outputImage} declares {@link IOException} and its
     * internals can throw arbitrary unchecked exceptions while rendering, and the
     * {@code /api/render} contract requires a JSON 500 dual envelope rather than
     * letting the exception escape to the HTTP server (which would drop the
     * connection without any response). {@code Error}s are deliberately not caught.
     * The CodeNarc CatchException/IllegalCatch suppressions cover exactly this
     * deliberate catch; the ruleset itself is unchanged.
     */
    @SuppressWarnings(['CatchException', 'IllegalCatch'])
    private Artifact renderPlantumlArtifact(String source) {
        try {
            return new Artifact(RenderEnvelope.of(renderer.render(source)), false)
        } catch (Exception e) {
            return failureArtifact(e)
        }
    }

    /**
     * The parse + compile + Petri Net Renderer render. A parse/compile failure
     * ({@link IllegalArgumentException} from the Activity Diagram Parser) maps to a
     * petrinet envelope error with {@code line: null} and the parser's message —
     * not a 500. The catches around the parser and the renderer stay broad on
     * purpose for the same reason as {@link #renderPlantumlArtifact}: any other
     * unexpected throw is a 500 dual envelope, never a dropped connection.
     */
    @SuppressWarnings(['CatchException', 'IllegalCatch'])
    private Artifact renderPetrinetArtifact(String source) {
        PetriNetStructure net
        try {
            net = parser.parse(source)
        } catch (IllegalArgumentException e) {
            return new Artifact(RenderEnvelope.of(RenderOutcome.error(null, e.message)), false)
        } catch (Exception e) {
            return failureArtifact(e)
        }
        try {
            return new Artifact(RenderEnvelope.of(petriNetRenderer.render(net)), false)
        } catch (Exception e) {
            return failureArtifact(e)
        }
    }

    /**
     * PlantUML's line-by-line explanation of the raw {@code source}, computed by the
     * {@link PlantUmlExplainer} seam (ticket #105) from the source itself — not from
     * the compiled Petri net — under the same enforced {@code SANDBOX} profile. The
     * catch stays broad on purpose for the same reason as the artifact steps: the
     * triple-property contract (spec #104) requires the {@code explanation} property
     * to always be an array and to never influence the status code, so even a
     * misbehaving explain seam maps to {@code []} here and the 200/422/500 decision
     * stays with the two artifact envelopes. {@code Error}s are deliberately not
     * caught.
     */
    @SuppressWarnings(['CatchException', 'IllegalCatch'])
    private List<Map<String, Object>> explainSource(String source) {
        try {
            return explainer.explain(source)
        } catch (Exception e) {
            return []
        }
    }
}
