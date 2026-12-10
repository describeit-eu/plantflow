package eu.describeit.plantflow.cli.render

import groovy.transform.CompileStatic
import net.sourceforge.plantuml.explain.DiagramExplainer
import net.sourceforge.plantuml.explain.Explanation
import net.sourceforge.plantuml.utils.LineLocation

/**
 * The PlantUML explanation seam of the triple-property contract (ticket #105,
 * spec #104): explains a PlantUML source line by line with PlantUML's own
 * {@link DiagramExplainer} and maps each {@link Explanation} to a plain map in
 * the shape PlantUML's own MCP tool uses — {@code {"input": [...], "explain":
 * "...", "lineNumber": <1-based>}}, with {@code lineNumber} = the location's
 * position + 1 and omitted when the entry has no location. PlantUML error
 * entries are {@code {"input": [], "explain": "<message>"}}; a null list maps
 * to {@code []}. The Render Server's {@code /api/diagram/explain} endpoint and the
 * {@code render --json} command both obtain the {@code explanation} array from
 * this one seam.
 *
 * Every explain runs under PlantUML's {@code SANDBOX} security profile via the
 * existing {@link PlantUmlRenderer#enforceSandboxProfile()}, so a source cannot
 * read local files or fetch remote resources through the preprocessor while
 * being explained. Any throw of the explain step (incl. {@link IOException})
 * maps to {@code []} — explanation failures are data, never an HTTP error;
 * {@code Error}s are deliberately not caught. The result is a
 * {@code List<Map>} so the existing Jackson marshaller serializes it directly.
 */
@CompileStatic
class PlantUmlExplainer {

    /** The explanation-element key carrying the source line(s) the entry explains. */
    static final String KEY_INPUT = 'input'

    /** The explanation-element key carrying the human-readable explanation text. */
    static final String KEY_EXPLAIN = 'explain'

    /** The explanation-element key carrying the 1-based source line; absent when the entry has no location. */
    static final String KEY_LINE_NUMBER = 'lineNumber'

    private final DiagramExplainer delegate

    PlantUmlExplainer() {
        this(new DiagramExplainer())
    }

    /** Package-private seam: the specs inject a stubbed PlantUML {@link DiagramExplainer}. */
    PlantUmlExplainer(DiagramExplainer delegate) {
        this.delegate = delegate
    }

    /**
     * Explains {@code source} line by line under the enforced {@code SANDBOX}
     * profile and returns the JSON-ready explanation array: one plain map per
     * {@link Explanation} ({@link #KEY_INPUT} / {@link #KEY_EXPLAIN} /
     * {@link #KEY_LINE_NUMBER}, the last only when the entry has a location).
     * Returns {@code []} when PlantUML returns null or the explain step throws.
     *
     * The catch stays broad on purpose: {@code DiagramExplainer.explain} declares
     * {@link IOException} and PlantUML's internals can throw arbitrary unchecked
     * exceptions while preprocessing, and the triple-property contract requires
     * the {@code explanation} property to always be an array — never let the
     * explain step influence the status code. The CodeNarc
     * CatchException/IllegalCatch suppressions cover exactly this deliberate
     * catch; the ruleset itself is unchanged.
     */
    @SuppressWarnings(['CatchException', 'IllegalCatch'])
    List<Map<String, Object>> explain(String source) {
        PlantUmlRenderer.enforceSandboxProfile()
        try {
            List<Explanation> explanations = delegate.explain(source)
            if (explanations == null) {
                return []
            }
            List<Map<String, Object>> result = new ArrayList<>(explanations.size())
            // index loop instead of for-in: Groovy's for-in emits null checks on the
            // iterable and its iterator that are dead here (explain() never returns
            // a list containing nulls per its contract)
            for (int i = 0; i < explanations.size(); i++) {
                result.add(toElement(explanations[i]))
            }
            return result
        } catch (Exception e) {
            return []
        }
    }

    /** Maps one PlantUML {@link Explanation} to its PicoMcp-shaped plain map, omitting {@code lineNumber} when it has no location. */
    private static Map<String, Object> toElement(Explanation explanation) {
        Map<String, Object> element = [
                (KEY_INPUT): explanation.input,
                (KEY_EXPLAIN): explanation.explain,
        ]
        LineLocation location = explanation.location
        if (location != null) {
            element[KEY_LINE_NUMBER] = location.position + 1
        }
        return element
    }
}
