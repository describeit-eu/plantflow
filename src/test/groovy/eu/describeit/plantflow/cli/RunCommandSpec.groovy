package eu.describeit.plantflow.cli

import eu.describeit.plantflow.HandlerRegistry
import eu.describeit.plantflow.PlantFlow
import eu.describeit.plantflow.engine.Marking
import eu.describeit.plantflow.engine.PetriNetStructure
import eu.describeit.plantflow.engine.Place
import eu.describeit.plantflow.provider.RunTestHandlerProvider
import spock.lang.Subject
import spock.lang.Unroll

/**
 * Unit spec for the private reporting seams of {@link RunCommand} that no
 * behavioural run can reach: a {@link RunCommand.HandlerFailure} always
 * carries the Transition that was being fired, so the null-Transition
 * fallback of {@code reportHandlerFailure} is only exercisable directly.
 */
@Subject(RunCommand)
class RunCommandSpec extends CliSpecSupport {

    @Unroll
    def 'reportHandlerFailure without a Transition prints the generic message (json: #json)'() {
        given:
        CliOutput cli = new CliOutput(json, outStream(), errStream())

        when:
        int exitCode = invokeStatic(RunCommand, 'reportHandlerFailure', null, new RuntimeException('kaput'), cli) as int

        then:
        exitCode == PlantFlowCli.EXIT_FAILURE
        if (json) {
            assert parsedStdout().error == 'Handler failed: kaput'
            assert parsedStdout().transition == null
        } else {
            assert stderr().contains('Handler failed: kaput')
            assert !stderr().contains('on transition')
        }

        where:
        json << [false, true]
    }

    def 'reportHandlerFailure falls back to the exception class name when the cause has no message'() {
        given:
        CliOutput cli = new CliOutput(false, outStream(), errStream())

        when:
        int exitCode = invokeStatic(RunCommand, 'reportHandlerFailure', null, new RuntimeException(), cli) as int

        then:
        exitCode == PlantFlowCli.EXIT_FAILURE
        stderr().contains('Handler failed: RuntimeException')
    }

    def 'printTextResult prints the (none) and (empty) placeholders for an empty result'() {
        when: 'printTextResult is invoked directly with no End Place Tokens and no context variables'
        invokeStatic(RunCommand, 'printTextResult', [], [:], outStream())

        then: 'every line of the text result is printed, including both placeholders'
        stdout() == 'End Place Token(s):\n  (none)\nExecution Context:\n  (empty)\n'
    }

    def 'printTextResult skips the variable loop when the context map exposes no entry set'() {
        given: 'a Map whose entrySet() is null, so the for-loop null-guard takes the skip path'
        Map<String, Object> noEntries = new LinkedHashMap<String, Object>() {
            @Override
            Set<Map.Entry<String, Object>> entrySet() {
                return null
            }
        }

        when:
        invokeStatic(RunCommand, 'printTextResult', [], noEntries, outStream())

        then: 'the (empty) placeholder is printed and the loop body never runs'
        stdout() == 'End Place Token(s):\n  (none)\nExecution Context:\n  (empty)\n'
    }

    def 'runLoop returns the actual number of firings when the net runs to completion'() {
        given: 'a seeded flow over the sequential diagram with the standard test provider registered'
        HandlerRegistry registry = new HandlerRegistry()
        new RunTestHandlerProvider().register(registry)
        PlantFlow flow = new PlantFlow(SEQUENTIAL_PUML, registry)
        flow.seedToken()

        when: 'runLoop runs until no Transition is enabled anymore'
        Object steps = invokeStatic(RunCommand, 'runLoop', flow, flow.petriNet.structure,
            RunCommand.DEFAULT_MAX_STEPS as long, null)

        then: 'the real step count is returned, not a hard-coded 0'
        steps == 2L
    }

    def 'selectTransition returns null when the net exposes no transitions list'() {
        given: 'a structure whose transitions list is null, so the for-loop is skipped entirely'
        PetriNetStructure net = Stub(PetriNetStructure) {
            getTransitions() >> null
        }

        when: 'flow is never touched: the loop body would be the only user'
        Object result = invokeStatic(RunCommand, 'selectTransition', null, net)

        then:
        result == null
    }

    def 'printMarkingText skips the Place loop when the net exposes no places list'() {
        given: 'a structure whose places list is null and an empty Marking'
        PetriNetStructure net = Stub(PetriNetStructure) {
            getPlaces() >> null
        }
        Marking marking = new Marking(0)

        when:
        invokeStatic(RunCommand, 'printMarkingText', marking, net, errStream())

        then: 'only the heading is printed, no place lines'
        stderr() == 'Current Marking:\n'
    }

    def 'printMarkingText skips the Token loop when the Marking exposes no token list for a Place'() {
        given: 'one Place whose token list is null, so the inner for-loop null-guard takes the skip path'
        Place place = new Place(0, 'P_start')
        PetriNetStructure net = Stub(PetriNetStructure) {
            getPlaces() >> [place]
        }
        Marking marking = Stub(Marking) {
            getTokenCount(place) >> 1
            getTokens(place) >> null
        }

        when:
        invokeStatic(RunCommand, 'printMarkingText', marking, net, errStream())

        then: 'the place line is printed with its count, but no token id lines'
        stderr() == 'Current Marking:\n  [0] P_start: 1 token(s)\n'
    }
}
