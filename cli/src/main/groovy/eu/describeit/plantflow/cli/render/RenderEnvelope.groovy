package eu.describeit.plantflow.cli.render

import groovy.transform.CompileStatic

/**
 * The single definition of the per-artifact JSON envelope (ticket #98, spec #97),
 * shared by the Render Server's per-artifact endpoints and the
 * {@code render --json} command so the artifact envelopes have
 * one mapping: a {@link RenderOutcome} maps to {@code {"svg": ...}} on success,
 * or {@code {"error": {"line": ..., "message": ...}}} on failure (1-based line
 * or null).
 */
@CompileStatic
class RenderEnvelope {

    static final String KEY_SVG = 'svg'
    static final String KEY_ERROR = 'error'
    static final String KEY_LINE = 'line'
    static final String KEY_MESSAGE = 'message'

    /** The {@code render --json} document key of the blind PlantUML diagram artifact (spec #111, ticket #116), matching the {@code /api/diagram/render} endpoint. */
    static final String KEY_DIAGRAM = 'diagram'

    /** The {@code render --json} document key of the compiled Petri net artifact (spec #97), matching the {@code /api/petrinet/render} endpoint. */
    static final String KEY_PETRINET = 'petrinet'

    /** The {@code render --json} document key of PlantUML's line-by-line explanation array of the raw source (spec #104, ticket #105), matching the {@code /api/diagram/explain} endpoint. */
    static final String KEY_EXPLANATION = 'explanation'

    private RenderEnvelope() {
    }

    /**
     * Maps one render outcome to its JSON envelope: {@code {"svg": ...}} when the
     * outcome is a success, {@code {"error": {"line": ..., "message": ...}}}
     * when it is an error.
     */
    // branch-first instead of a ternary: @CompileStatic cannot infer Map<String, Object> for a
    // ternary of two map literals, and building both envelopes eagerly would construct the wrong one
    @SuppressWarnings('IfStatementCouldBeTernary')
    static Map<String, Object> of(RenderOutcome outcome) {
        if (outcome.error) {
            return [(KEY_ERROR): [(KEY_LINE): outcome.line, (KEY_MESSAGE): outcome.message]]
        }
        return [(KEY_SVG): outcome.svg]
    }
}
