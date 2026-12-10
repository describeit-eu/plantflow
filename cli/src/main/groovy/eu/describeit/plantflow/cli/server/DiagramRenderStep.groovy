package eu.describeit.plantflow.cli.server

import eu.describeit.plantflow.cli.render.PlantUmlRenderer
import eu.describeit.plantflow.cli.render.RenderEnvelope
import eu.describeit.plantflow.cli.render.RenderOutcome
import groovy.transform.CompileStatic

/**
 * The {@code POST /api/diagram/render} step (spec #111, ticket #113): the blind
 * PlantUML render of the raw posted source through the {@link PlantUmlRenderer}
 * seam (SANDBOX enforced inside it). Maps the outcome to the bare artifact
 * envelope: {@code 200 {"svg": ...}} on success, {@code 422} with
 * {@code {"error": {"line": ..., "message": ...}}} on a PlantUML render error,
 * {@code 500} with the same shape and {@code "Rendering failed: ..."} (never the
 * error image) on an unexpected throw.
 */
@CompileStatic
class DiagramRenderStep implements RenderStep {

    private static final int STATUS_OK = 200
    private static final int STATUS_SYNTAX_ERROR = 422

    private final PlantUmlRenderer renderer

    DiagramRenderStep(PlantUmlRenderer renderer) {
        this.renderer = renderer
    }

    /**
     * The catch stays broad on purpose: PlantUML's {@code outputImage} declares
     * {@link IOException} and its internals can throw arbitrary unchecked exceptions
     * while rendering, and the endpoint contract requires a JSON 500 envelope rather
     * than letting the exception escape to the transport guard. {@code Error}s are
     * deliberately not caught. The CodeNarc CatchException/IllegalCatch suppressions
     * cover exactly this deliberate catch; the ruleset itself is unchanged.
     */
    @Override
    @SuppressWarnings(['CatchException', 'IllegalCatch'])
    RenderHandler.Response execute(String source) {
        try {
            RenderOutcome outcome = renderer.render(source)
            int status = outcome.error ? STATUS_SYNTAX_ERROR : STATUS_OK
            return new RenderHandler.Response(status, RenderEnvelope.of(outcome))
        } catch (Exception e) {
            return RenderHandler.stepFailure(e)
        }
    }
}
