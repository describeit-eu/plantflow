package eu.describeit.plantflow

import eu.describeit.plantflow.engine.DefaultPetriNet
import eu.describeit.plantflow.engine.DefaultPetriNetEngine
import eu.describeit.plantflow.engine.IncidenceMatrix
import eu.describeit.plantflow.engine.PetriNetStructure
import eu.describeit.plantflow.engine.Place
import eu.describeit.plantflow.engine.Token
import eu.describeit.plantflow.engine.Transition
import spock.lang.Specification

import static eu.describeit.plantflow.PlantFlowTestKit.repeatPuml
import static eu.describeit.plantflow.PlantFlowTestKit.switchPuml

/**
 * Pins the required-label collection of {@link RequiredLabels}: guard labels
 * come only from Branch Transitions (Loop Conditions and Case Branch
 * conditions included), action labels from Action Transitions, and the
 * constant guards {@code 'true'}/{@code 'false'} are excluded because
 * {@link DefaultPetriNetEngine} short-circuits both without a
 * {@link HandlerRegistry} lookup.
 */
class RequiredLabelsSpec extends Specification {

    def 'collect gathers guards from branch transitions and actions from action transitions'() {
        given: 'a repeat loop (Loop Condition) with body and post-loop actions'
        def net = new ActivityDiagramParser().parse(repeatPuml('more?', ['iterate'], ['done']))

        when:
        RequiredLabels required = RequiredLabels.collect(net)

        then:
        assertRequiredLabels(required, ['!(more?)', 'more?'], ['done', 'iterate'])
    }

    def 'collect excludes both constant guards, true and false, from branch transitions'() {
        given: 'a repeat while (false) loop: the loop-back branch guard is the constant false'
        def net = new ActivityDiagramParser().parse(repeatPuml('false', ['iterate'], ['done']))

        when:
        RequiredLabels required = RequiredLabels.collect(net)

        then: 'only the negated loop condition is required; the constant false is not'
        assertRequiredLabels(required, ['!(false)'], ['done', 'iterate'])
        required.guards.every { it != DefaultPetriNetEngine.CONSTANT_GUARD_TRUE && it != DefaultPetriNetEngine.CONSTANT_GUARD_FALSE }
    }

    def 'collect takes guard labels only from branch-kind transitions, not from action transitions'() {
        given: 'a net with one branch transition and one transition carrying both keys (kind Action)'
        def net = twoPlaceNet([
            new Transition(0, 'T_branch', null, 'some guard?'),
            new Transition(1, 'T_action', 'do it', 'phantom guard'),
        ])

        when:
        RequiredLabels required = RequiredLabels.collect(net)

        then: 'the action transition is not a Branch Transition, so its guard key is not collected'
        assertRequiredLabels(required, ['some guard?'], ['do it'])
    }

    def 'collect gathers the case branch conditions of a switch diagram as guard labels'() {
        given: 'a switch with two cases (Case Branch conditions) and post-switch actions'
        def net = new ActivityDiagramParser().parse(switchPuml(['fast', 'slow'], ['quick', 'thorough'], ['done']))

        when:
        RequiredLabels required = RequiredLabels.collect(net)

        then:
        assertRequiredLabels(required, ['fast', 'slow'], ['done', 'quick', 'thorough'])
    }

    def 'collect returns empty label lists for a diagram without branch or action transitions'() {
        given: 'a net with a single structural transition (no guard, no action)'
        def net = twoPlaceNet([new Transition(0, 'T_move', null, null)])

        when:
        RequiredLabels required = RequiredLabels.collect(net)

        then:
        assertRequiredLabels(required, [], [])
    }

    def 'collect rejects a null net'() {
        when:
        RequiredLabels.collect(null)

        then:
        thrown(IllegalArgumentException)
    }

    def "the engine short-circuits the constant-false guard without a registry lookup"() {
        given: 'a repeat while (false) flow whose registry deliberately has no "false" guard'
        def registry = new HandlerRegistry()
        registry.registerAction('iterate') { ExecutionContext ctx, Token tok -> tok }
        registry.registerAction('done') { ExecutionContext ctx, Token tok -> tok }
        registry.registerGuard('!(false)') { ExecutionContext ctx, Token tok -> true }
        def engine = PlantFlow.from(repeatPuml('false', ['iterate'], ['done']), registry)

        when: 'the flow runs to completion; a registry lookup for "false" would throw UnregisteredHandlerException'
        engine.runUntilEnd(Token.of())

        then: 'the loop body ran once and the loop was exited via the negated guard'
        engine.isCompleted()
        engine.getEndToken() != null
    }

    // --- helpers ---------------------------------------------------------------------

    /** Asserts the collected guard and action labels of a {@link RequiredLabels} result. */
    private static void assertRequiredLabels(RequiredLabels required, List<String> guards, List<String> actions) {
        assert required.guards == guards
        assert required.actions == actions
    }

    /** A start -> transitions -> end net with one input and one output arc per transition. */
    private static PetriNetStructure twoPlaceNet(List<Transition> transitions) {
        Place start = new Place(0, 'start')
        Place end = new Place(1, 'end')
        int count = transitions.size()
        def inputMatrix = [[1] * count, [0] * count] as int[][]
        def outputMatrix = [[0] * count, [1] * count] as int[][]
        return new DefaultPetriNet([start, end], transitions, new IncidenceMatrix(inputMatrix, outputMatrix), start, end)
    }
}
