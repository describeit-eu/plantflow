package eu.describeit.plantflow.cli.render

import groovy.transform.CompileStatic

/**
 * The outcome of rendering one PlantUML source in the Render Server: either
 * the SVG document ({@link #svg}) or a PlantUML syntax error ({@link #line}
 * and {@link #message}). Exactly one of the two holds — an error never
 * carries an SVG, so PlantUML's error image is never returned (ticket #83).
 */
@CompileStatic
class RenderOutcome {

    /** The rendered SVG document; null when the outcome is an error. */
    final String svg

    /** The 1-based source line of the syntax error, or null when PlantUML reports none. */
    final Integer line

    /** PlantUML's error text; null when the outcome is a success. */
    final String message

    private RenderOutcome(String svg, Integer line, String message) {
        this.svg = svg
        this.line = line
        this.message = message
    }

    static RenderOutcome success(String svg) {
        return new RenderOutcome(svg, null, null)
    }

    static RenderOutcome error(Integer line, String message) {
        return new RenderOutcome(null, line, message)
    }

    boolean isError() {
        return svg == null
    }
}
