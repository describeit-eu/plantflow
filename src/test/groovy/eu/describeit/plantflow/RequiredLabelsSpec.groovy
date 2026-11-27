package eu.describeit.plantflow

import eu.describeit.plantflow.engine.DefaultPetriNet
import eu.describeit.plantflow.engine.DefaultPetriNetEngine
import eu.describeit.plantflow.engine.IncidenceMatrix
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
        required.guards == ['!(more?)', 'more?']
        required.actions == ['done', 'iterate']
    }

    def 'collect excludes both constant guards, true and false, from branch transitions'() {
        given: 'a repeat while (false) loop: the loop-back branch guard is the constant false'
        def net = new ActivityDiagramParser().parse(repeatPuml('false', ['iterate'], ['done']))

        when:
        RequiredLabels required = RequiredLabels.collect(net)

        then: 'only the negated loop condition is required; the constant false is not'
        required.guards == ['!(false)']
        required.guards.every { it != DefaultPetriNetEngine.CONSTANT_GUARD_TRUE && it != DefaultPetriNetEngine.CONSTANT_GUARD_FALSE }
        required.actions == ['done', 'iterate']
    }

    def 'collect takes guard labels only from branch-kind transitions, not from action transitions'() {
        given: 'a net with one branch transition and one transition carrying both keys (kind Action)'
        def p0 = new Place(0, 'start')
        def p1 = new Place(1, 'end')
        def branch = new Transition(0, 'T_branch', null, 'some guard?')
        def actionWithGuard = new Transition(1, 'T_action', 'do it', 'phantom guard')
        def matrix = new IncidenceMatrix([[1, 1], [0, 0]] as int[][], [[0, 0], [1, 1]] as int[][])
        def net = new DefaultPetriNet([p0, p1], [branch, actionWithGuard], matrix, p0, p1)

        when:
        RequiredLabels required = RequiredLabels.collect(net)

        then: 'the action transition is not a Branch Transition, so its guard key is not collected'
        required.guards == ['some guard?']
        required.actions == ['do it']
    }

    def 'collect gathers the case branch conditions of a switch diagram as guard labels'() {
        given: 'a switch with two cases (Case Branch conditions) and post-switch actions'
        def net = new ActivityDiagramParser().parse(switchPuml(['fast', 'slow'], ['quick', 'thorough'], ['done']))

        when:
        RequiredLabels required = RequiredLabels.collect(net)

        then:
        required.guards == ['fast', 'slow']
        required.actions == ['done', 'quick', 'thorough']
    }

    def 'collect returns empty label lists for a diagram without branch or action transitions'() {
        given: 'a net with a single structural transition (no guard, no action)'
        def p0 = new Place(0, 'start')
        def p1 = new Place(1, 'end')
        def structural = new Transition(0, 'T_move', null, null)
        def matrix = new IncidenceMatrix([[1], [0]] as int[][], [[0], [1]] as int[][])
        def net = new DefaultPetriNet([p0, p1], [structural], matrix, p0, p1)

        when:
        RequiredLabels required = RequiredLabels.collect(net)

        then:
        required.guards == []
        required.actions == []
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
}
