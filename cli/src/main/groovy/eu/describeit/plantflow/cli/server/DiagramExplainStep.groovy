package eu.describeit.plantflow.cli.server

import eu.describeit.plantflow.cli.render.PlantUmlExplainer
import groovy.transform.CompileStatic

/**
 * The {@code POST /api/diagram/explain} step (spec #111, ticket #113): PlantUML's
 * line-by-line explanation of the raw posted source through the
 * {@link PlantUmlExplainer} seam (SANDBOX enforced inside it). The response is the
 * bare explanation array and always {@code 200} on a valid request — {@code []}
 * when the explain step itself throws, since explanation failures are data and
 * never an HTTP error; the endpoint's {@code 500} (flat error) is reserved for
 * unexpected throws outside the explain call and is produced by the transport
 * guard in {@link RenderHandler}.
 */
@CompileStatic
class DiagramExplainStep implements RenderStep {

    private static final int STATUS_OK = 200

    private final PlantUmlExplainer explainer

    DiagramExplainStep(PlantUmlExplainer explainer) {
        this.explainer = explainer
    }

    /**
     * The catch stays broad on purpose for the same reason as the render steps: the
     * contract requires the response to always be a 200 array on a valid request, so
     * even a misbehaving explain seam maps to {@code []} here. {@code Error}s are
     * deliberately not caught. The CodeNarc CatchException/IllegalCatch suppressions
     * cover exactly this deliberate catch; the ruleset itself is unchanged.
     */
    @Override
    @SuppressWarnings(['CatchException', 'IllegalCatch'])
    RenderHandler.Response execute(String source) {
        try {
            return new RenderHandler.Response(STATUS_OK, explainer.explain(source))
        } catch (Exception e) {
            return new RenderHandler.Response(STATUS_OK, Collections.emptyList())
        }
    }
}
