package eu.describeit.plantflow.cli.render

import net.sourceforge.plantuml.explain.DiagramExplainer
import net.sourceforge.plantuml.security.SecurityProfile
import net.sourceforge.plantuml.security.SecurityUtils
import spock.lang.Subject
import spock.lang.Unroll

/**
 * Spec for the PlantUML explanation seam of the triple-property contract
 * (ticket #105, spec #104): a PlantUML source in, the JSON-ready explanation
 * array out — one {@code {"input": [...], "explain": "...", "lineNumber": n}}
 * map per PlantUML {@code Explanation} (1-based {@code lineNumber}, omitted
 * when the entry has no location), {@code []} when the explain step throws.
 * Every explain enforces PlantUML's {@code SANDBOX} security profile itself.
 */
@Subject(PlantUmlExplainer)
class PlantUmlExplainerSpec extends RenderSpecSupport {

    private final PlantUmlExplainer explainer = new PlantUmlExplainer()

    def 'a valid source explains to a non-empty array of input/explain elements with 1-based lineNumbers'() {
        when:
        List<Map<String, Object>> result = explainer.explain(SEQUENTIAL_PUML)

        then: 'every element carries the source line(s) and the explanation text'
        !result.isEmpty()
        result.every { element ->
            (element[PlantUmlExplainer.KEY_INPUT] as List<?>).every { line -> line instanceof String } &&
                    element[PlantUmlExplainer.KEY_EXPLAIN] instanceof String
        }

        and: 'located entries carry a 1-based lineNumber — this source explains lines 2..5 (position + 1)'
        List<Object> lineNumbers = result.findAll { it.containsKey(PlantUmlExplainer.KEY_LINE_NUMBER) }*.get(PlantUmlExplainer.KEY_LINE_NUMBER)
        !lineNumbers.isEmpty()
        lineNumbers.every { it instanceof Integer && (it as Integer) >= 1 }
        lineNumbers.min() == 2
    }

    def 'the entry explaining the "start" directive points at its 1-based source line'() {
        when:
        List<Map<String, Object>> result = explainer.explain(SEQUENTIAL_PUML)

        then: 'the "start" directive is source line 2, so its lineNumber is 2 (position + 1)'
        Map<String, Object> startEntry = result.find { element ->
            (element[PlantUmlExplainer.KEY_INPUT] as List<String>).contains('start')
        }
        startEntry != null
        startEntry[PlantUmlExplainer.KEY_LINE_NUMBER] == 2
    }

    def 'a source not starting with @start... is an error entry: empty input, message, no lineNumber key'() {
        when:
        List<Map<String, Object>> result = explainer.explain('hello world')

        then:
        !result.isEmpty()
        Map<String, Object> errorEntry = result.find { element -> (element[PlantUmlExplainer.KEY_INPUT] as List<?>)?.isEmpty() }
        errorEntry != null
        (errorEntry[PlantUmlExplainer.KEY_EXPLAIN] as String).contains('@start')
        !errorEntry.containsKey(PlantUmlExplainer.KEY_LINE_NUMBER)
    }

    def 'a null explanation list maps to an empty array'() {
        given: 'a stubbed DiagramExplainer returning null'
        DiagramExplainer delegate = Stub(DiagramExplainer) {
            explain(_) >> null
        }

        expect:
        new PlantUmlExplainer(delegate).explain(SEQUENTIAL_PUML) == []
    }

    def 'a throwing explain step (incl. IOException) maps to an empty array — Errors are not caught'() {
        given: 'a stubbed DiagramExplainer whose explain throws'
        DiagramExplainer delegate = Stub(DiagramExplainer) {
            explain(_) >> { throw new IOException('boom') }
        }

        expect:
        new PlantUmlExplainer(delegate).explain(SEQUENTIAL_PUML) == []
    }

    def 'an Error thrown by the explain step is not caught'() {
        given: 'a stubbed DiagramExplainer whose explain throws an Error'
        DiagramExplainer delegate = Stub(DiagramExplainer) {
            explain(_) >> { throw new AssertionError('boom') }
        }

        when:
        new PlantUmlExplainer(delegate).explain(SEQUENTIAL_PUML)

        then:
        thrown(AssertionError)
    }

    // --- ticket #105 / spec #104: the SANDBOX security profile is enforced by the explainer itself

    @Unroll
    def 'explain enforces SANDBOX even with a permissive profile active: #directive is refused and never leaks content'() {
        given: 'a permissive profile active before the explain, as an operator env var would set'
        installPermissiveProfile()
        String source = sandboxEscapeSource(useLocalFile)

        when:
        List<Map<String, Object>> result = explainer.explain(source)

        then: 'SANDBOX is active again afterwards and no secret content leaked into any entry'
        SecurityUtils.getSecurityProfile() == SecurityProfile.SANDBOX
        result.every { element ->
            !(element[PlantUmlExplainer.KEY_EXPLAIN] as String).contains(SECRET_TEXT) &&
                    !(element[PlantUmlExplainer.KEY_INPUT] as List<String>).any { it.contains(SECRET_TEXT) }
        }

        where:
        directive       | useLocalFile
        'a !include'    | true
        'a !includeurl' | false
    }
}
