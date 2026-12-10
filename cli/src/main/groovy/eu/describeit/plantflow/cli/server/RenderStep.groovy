package eu.describeit.plantflow.cli.server

import groovy.transform.CompileStatic

/**
 * One per-artifact step behind a Render Server POST endpoint (spec #111,
 * ticket #113): the endpoint-specific work that runs after the shared
 * transport guards of {@link RenderHandler} (method, body cap, JSON parse,
 * {@code source} extraction) have accepted the request. Each implementation
 * dispatches to the existing renderer / Petri Net Renderer / parser /
 * explainer seams and maps its own outcome to the full HTTP response —
 * including the endpoint's 422/500 artifact semantics — so the transport
 * guard stays identical on all three endpoints.
 */
@CompileStatic
interface RenderStep {

    /** Executes the step for the posted {@code source} and returns the full HTTP response. */
    RenderHandler.Response execute(String source)
}
