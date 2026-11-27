package eu.describeit.plantflow.cli

import eu.describeit.plantflow.DiagramValidator
import spock.lang.Subject
import spock.lang.Unroll

/**
 * Behavioural spec for the {@code inspect} subcommand. Drives the primary
 * test seam {@code PlantFlowCli.execute(args, out, err)} with .puml files in a
 * temp directory and asserts on exit code, stdout and stderr (text and --json).
 * Unit-level paths unreachable through {@code execute} (IOException branch,
 * {@code roleOf} fallback) live in {@link InspectCommandSpec}.
 */
@Subject(PlantFlowCli)
class PlantFlowCliInspectSpec extends CliSpecSupport {

    private static final String SEQUENTIAL_PUML = '@startuml\nstart\n:Hello world;\n:groovy goodness;\nend\n@enduml'
    private static final String CONDITIONAL_PUML = '@startuml\nstart\nif (approved?) then (yes)\n  :approve;\nelse (no)\n  :reject;\nendif\nend\n@enduml'
    private static final String FORK_JOIN_PUML = '@startuml\nstart\nfork\n  :branch a;\nfork again\n  :branch b;\nend fork\n:after join;\nend\n@enduml'
    private static final String REPEAT_PUML = '@startuml\nstart\nrepeat\n  :iterate;\nrepeat while (more?) is (yes) not (no)\n:done;\nend\n@enduml'
    private static final String INFINITE_PUML = '@startuml\nstart\nrepeat\n  :spin;\nrepeat while (true) is (true)\n-[hidden]->\ndetach\nend\n@enduml'
    private static final String REPEAT_FALSE_PUML = '@startuml\nstart\nrepeat\n  :iterate;\nrepeat while (false) is (yes) not (no)\n:done;\nend\n@enduml'
    private static final String SWITCH_PUML = '@startuml\nstart\nswitch (mode?)\ncase (fast)\n  :quick;\ncase (slow)\n  :thorough;\nendswitch\nend\n@enduml'
    private static final String INVALID_PUML = '@startuml\nstart\n:do something;\n@enduml'

    // --- text mode: sequential diagram ---------------------------------------------

    def 'inspect exits 0 and prints places, transitions, arcs and required labels in text mode'() {
        when:
        int exitCode = runInspect('sequential.puml', SEQUENTIAL_PUML)

        then:
        exitCode == 0
        stderr().isEmpty()
        stdout().contains('Places:')
        stdout().contains('[0] start (Start)')
        stdout().contains('(Intermediate)')
        stdout().contains('(End)')
        stdout().contains('Transitions:')
        stdout().contains('(Action, action: Hello world)')
        stdout().contains('(Action, action: groovy goodness)')
        stdout().contains('Arcs:')
        stdout().contains('P[0] start -> T[0] Hello world')
        stdout().contains('Required labels:')
        stdout().contains('Guards: (none)')
        stdout().contains('Actions: Hello world, groovy goodness')
        and: 'the incidence matrix is left out of the text output'
        !stdout().contains('ncidence')
    }

    def 'inspect text mode prints the exact full document for a conditional diagram'() {
        when:
        int exitCode = runInspect('conditional.puml', CONDITIONAL_PUML)

        then: 'every line of stdout matches exactly: places, transitions, arcs and required labels'
        exitCode == 0
        stderr().isEmpty()
        stdout().readLines() == [
            'Places:',
            '  [0] start (Start)',
            '  [1] end (End)',
            '  [2] P_if_1_decision (Decision)',
            '  [3] P_if_1_then (Branch)',
            '  [4] P_if_1_else (Branch)',
            '  [5] P_if_1_endif (Merge)',
            'Transitions:',
            '  [0] T_if_1_to_decision (Structural)',
            '  [1] T_if_1_yes (Branch, guard: approved?)',
            '  [2] T_if_1_no (Branch, guard: !(approved?))',
            '  [3] approve (Action, action: approve)',
            '  [4] reject (Action, action: reject)',
            '  [5] T_if_1_to_end (Structural)',
            'Arcs:',
            '  P[0] start -> T[0] T_if_1_to_decision (weight 1)',
            '  T[5] T_if_1_to_end -> P[1] end (weight 1)',
            '  T[0] T_if_1_to_decision -> P[2] P_if_1_decision (weight 1)',
            '  P[2] P_if_1_decision -> T[1] T_if_1_yes (weight 1)',
            '  P[2] P_if_1_decision -> T[2] T_if_1_no (weight 1)',
            '  T[1] T_if_1_yes -> P[3] P_if_1_then (weight 1)',
            '  P[3] P_if_1_then -> T[3] approve (weight 1)',
            '  T[2] T_if_1_no -> P[4] P_if_1_else (weight 1)',
            '  P[4] P_if_1_else -> T[4] reject (weight 1)',
            '  T[3] approve -> P[5] P_if_1_endif (weight 1)',
            '  T[4] reject -> P[5] P_if_1_endif (weight 1)',
            '  P[5] P_if_1_endif -> T[5] T_if_1_to_end (weight 1)',
            'Required labels:',
            '  Guards: !(approved?), approved?',
            '  Actions: approve, reject',
        ]
    }

    // --- --json mode: documented shape ----------------------------------------------

    def 'inspect --json emits the documented JSON shape including the incidence matrix'() {
        when:
        int exitCode = runInspect('sequential.puml', SEQUENTIAL_PUML, '--json')

        then:
        exitCode == 0
        stderr().isEmpty()
        def doc = parsedStdout()
        doc.keySet() == ['places', 'transitions', 'arcs', 'requiredGuards', 'requiredActions', 'incidenceMatrix'] as Set
        doc.places*.label == ['start', 'P_1', 'end']
        doc.places*.role == ['Start', 'Intermediate', 'End']
        doc.transitions*.kind == ['Action', 'Action']
        doc.transitions*.actionKey == ['Hello world', 'groovy goodness']
        doc.arcs.size() == 4
        doc.arcs.every { it.from && it.to && it.fromLabel && it.toLabel && it.weight == 1 }
        doc.arcs[0] == [from: 'P0', fromLabel: 'start', to: 'T0', toLabel: 'Hello world', weight: 1]
        doc.requiredGuards == []
        doc.requiredActions == ['Hello world', 'groovy goodness']
        doc.incidenceMatrix.inputMatrix == [[1, 0], [0, 1], [0, 0]]
        doc.incidenceMatrix.outputMatrix == [[0, 0], [1, 0], [0, 1]]
    }

    // --- required labels per diagram kind --------------------------------------------

    @Unroll
    def 'inspect reports the branch guard labels of a conditional diagram (json: #json)'() {
        when:
        int exitCode = runInspect('conditional.puml', CONDITIONAL_PUML, *(json ? ['--json'] : []))

        then:
        exitCode == 0
        assertRequiredLabels(json, ['!(approved?)', 'approved?'], ['approve', 'reject'])
        if (json) {
            def doc = parsedStdout()
            doc.places*.role.containsAll(['Decision', 'Branch', 'Merge'])
            doc.transitions.findAll { it.kind == 'Branch' }*.guardKey.toSet() == ['approved?', '!(approved?)'] as Set
            doc.transitions.findAll { it.kind == 'Structural' }.size() == 2
        } else {
            stdout().contains('(Branch, guard: approved?)')
            stdout().contains('(Branch, guard: !(approved?))')
            stdout().contains('(Structural)')
            stdout().contains('(Decision)')
            stdout().contains('(Branch)')
            stdout().contains('(Merge)')
        }

        where:
        json << [false, true]
    }

    def 'inspect lists fork branch and join places of a fork/join diagram'() {
        when:
        int exitCode = runInspect('forkjoin.puml', FORK_JOIN_PUML, '--json')

        then:
        exitCode == 0
        def doc = parsedStdout()
        doc.places*.role.containsAll(['Parallel Branch', 'Fork Branch End', 'Join'])
        assertJsonLabels(doc, [], ['after join', 'branch a', 'branch b'])
    }

    def 'inspect reports the loop condition and its negation of a repeat loop'() {
        when:
        int exitCode = runInspect('repeat.puml', REPEAT_PUML, '--json')

        then:
        exitCode == 0
        def doc = parsedStdout()
        assertJsonLabels(doc, ['!(more?)', 'more?'], ['done', 'iterate'])
        doc.places*.role.contains('Repeat Loop')
    }

    def 'inspect does not report the constant-false guard of a repeat-while-false loop'() {
        when: 'text mode'
        int exitText = runInspect('repeat-false.puml', REPEAT_FALSE_PUML)

        then: 'the loop-back branch transition still shows its constant-false guard'
        exitText == 0
        stdout().contains('(Branch, guard: false)')
        and: 'but only the negated guard is reported as required, not the constant "false"'
        stdout().readLines().any { it.trim() == 'Guards: !(false)' }

        when: 'json mode'
        resetBuffers()
        int exitJson = runInspect('repeat-false.puml', REPEAT_FALSE_PUML, '--json')

        then:
        exitJson == 0
        assertJsonLabels(parsedStdout(), ['!(false)'], ['done', 'iterate'])
    }

    def 'inspect does not report the constant-true guard of an infinite loop'() {
        when: 'text mode'
        int exitText = runInspect('infinite.puml', INFINITE_PUML)

        then:
        exitText == 0
        stdout().contains('Guards: (none)')
        stdout().contains('Actions: spin')
        stdout().contains('(Branch, guard: true)')

        when: 'json mode'
        resetBuffers()
        int exitJson = runInspect('infinite.puml', INFINITE_PUML, '--json')

        then:
        exitJson == 0
        def doc = parsedStdout()
        assertJsonLabels(doc, [], ['spin'])
        doc.transitions.find { it.label == 'T_repeat_1_loop_back' }.guardKey == 'true'
    }

    def 'inspect reports the case conditions and the endswitch merge of a switch diagram'() {
        when:
        int exitCode = runInspect('switch.puml', SWITCH_PUML, '--json')

        then:
        exitCode == 0
        def doc = parsedStdout()
        assertJsonLabels(doc, ['fast', 'slow'], ['quick', 'thorough'])
        doc.places*.role.containsAll(['Decision', 'Endswitch Merge'])
        doc.transitions.findAll { it.kind == 'Branch' }*.guardKey == ['fast', 'slow']
    }

    // --- invalid diagram and file problems --------------------------------------------

    @Unroll
    def 'inspect on an invalid diagram exits 1 like validate (json: #json)'() {
        when:
        int exitCode = runInspect('invalid.puml', INVALID_PUML, *(json ? ['--json'] : []))

        then:
        assertErrorOutput(json, exitCode, { doc ->
            doc.error.contains(DiagramValidator.ERR_MUST_CONTAIN_END)
        }, "Validation error: ${DiagramValidator.ERR_MUST_CONTAIN_END}\n")

        where:
        json << [false, true]
    }

    @Unroll
    def 'inspect on a missing file exits 1 with a clear message (json: #json)'() {
        given:
        String missing = tempDir.resolve('no-such-file.puml').toString()

        when:
        int exitCode = runCli('inspect', missing, *(json ? ['--json'] : []))

        then:
        assertErrorOutput(json, exitCode, { doc ->
            doc.error.contains('Cannot read file')
            doc.error.contains(missing)
        }, "Cannot read file: '${missing}'\n")

        where:
        json << [false, true]
    }

    def 'inspect exits 1 for a file that exists but cannot be read'() {
        given:
        File unreadable = stubFile(tempDir.resolve('secret.puml').toString(), true, false)

        when:
        int exitCode = new InspectCommand().run(unreadable, false, outStream(), errStream())

        then:
        exitCode == 1
        stderr().contains('Cannot read file')
        stderr().contains('secret.puml')
    }

    // --- usage errors (exit 2) ---------------------------------------------------------

    @Unroll
    def "inspect with the run-only option '--#option' exits 2"() {
        when:
        int exitCode = runInspect('sequential.puml', SEQUENTIAL_PUML, *args)

        then:
        assertUsageError(exitCode, "Option '--${option}' is not applicable to subcommand 'inspect'")

        where:
        option      | args
        'token'     | ['--token', '{}']
        'context'   | ['--context', '{}']
        'trace'     | ['--trace']
        'max-steps' | ['--max-steps', '5']
        'classpath' | ['--classpath', '.']
    }

    def 'inspect without a .puml argument exits 2 and prints usage'() {
        when:
        int exitCode = runCli('inspect')

        then:
        assertUsageError(exitCode, 'Missing <file.puml>')
    }

    def '--help lists the inspect subcommand'() {
        when:
        int exitCode = runCli('--help')

        then:
        exitCode == 0
        stdout().contains('inspect')
    }

    // --- helpers ---------------------------------------------------------------------

    /** Writes {@code content} to a .puml file in the temp dir and runs {@code inspect} on it. */
    private int runInspect(String fileName, String content, String... extraArgs) {
        File puml = writePuml(fileName, content)
        return runCli('inspect', puml.path, *extraArgs)
    }

    /** Asserts the required guard/action labels in --json mode (doc) or text mode. */
    private void assertRequiredLabels(boolean json, List<String> guards, List<String> actions) {
        if (json) {
            assertJsonLabels(parsedStdout(), guards, actions)
        } else {
            assert stdout().contains("Guards: ${guards.isEmpty() ? '(none)' : guards.join(', ')}")
            assert stdout().contains("Actions: ${actions.isEmpty() ? '(none)' : actions.join(', ')}")
        }
    }

    /** Asserts the requiredGuards/requiredActions entries of an inspect --json document. */
    private static void assertJsonLabels(Map doc, List<String> guards, List<String> actions) {
        assert doc.requiredGuards == guards
        assert doc.requiredActions == actions
    }

    /** Asserts exit 1 plus the error payload in --json mode or the exact stderr line in text mode. */
    private void assertErrorOutput(boolean json, int exitCode, Closure<?> jsonAssertions, String expectedTextLine) {
        assert exitCode == PlantFlowCli.EXIT_FAILURE
        if (json) {
            jsonAssertions.call(parsedStdout())
        } else {
            assert stderr() == expectedTextLine
        }
    }
}
