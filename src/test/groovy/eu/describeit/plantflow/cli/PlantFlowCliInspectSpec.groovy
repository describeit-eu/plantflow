package eu.describeit.plantflow.cli

import eu.describeit.plantflow.DiagramValidator
import eu.describeit.plantflow.Marshaller
import spock.lang.Specification
import spock.lang.Subject
import spock.lang.TempDir
import spock.lang.Unroll

import java.nio.file.Path

/**
 * Behavioural spec for the {@code inspect} subcommand. Drives the primary
 * test seam {@code PlantFlowCli.execute(args, out, err)} with .puml files in a
 * temp directory and asserts on exit code, stdout and stderr (text and --json).
 */
@Subject(PlantFlowCli)
class PlantFlowCliInspectSpec extends Specification {

    private static final String SEQUENTIAL_PUML = '@startuml\nstart\n:Hello world;\n:groovy goodness;\nend\n@enduml'
    private static final String CONDITIONAL_PUML = '@startuml\nstart\nif (approved?) then (yes)\n  :approve;\nelse (no)\n  :reject;\nendif\nend\n@enduml'
    private static final String FORK_JOIN_PUML = '@startuml\nstart\nfork\n  :branch a;\nfork again\n  :branch b;\nend fork\n:after join;\nend\n@enduml'
    private static final String REPEAT_PUML = '@startuml\nstart\nrepeat\n  :iterate;\nrepeat while (more?) is (yes) not (no)\n:done;\nend\n@enduml'
    private static final String INFINITE_PUML = '@startuml\nstart\nrepeat\n  :spin;\nrepeat while (true) is (true)\n-[hidden]->\ndetach\nend\n@enduml'
    private static final String REPEAT_FALSE_PUML = '@startuml\nstart\nrepeat\n  :iterate;\nrepeat while (false) is (yes) not (no)\n:done;\nend\n@enduml'
    private static final String SWITCH_PUML = '@startuml\nstart\nswitch (mode?)\ncase (fast)\n  :quick;\ncase (slow)\n  :thorough;\nendswitch\nend\n@enduml'
    private static final String INVALID_PUML = '@startuml\nstart\n:do something;\n@enduml'

    @TempDir
    Path tempDir

    private ByteArrayOutputStream outBuffer
    private ByteArrayOutputStream errBuffer

    def setup() {
        outBuffer = new ByteArrayOutputStream()
        errBuffer = new ByteArrayOutputStream()
    }

    // --- text mode: sequential diagram ---------------------------------------------

    def 'inspect exits 0 and prints places, transitions, arcs and required labels in text mode'() {
        given:
        File puml = writePuml('sequential.puml', SEQUENTIAL_PUML)

        when:
        int exitCode = runCli('inspect', puml.path)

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

    // --- --json mode: documented shape ----------------------------------------------

    def 'inspect --json emits the documented JSON shape including the incidence matrix'() {
        given:
        File puml = writePuml('sequential.puml', SEQUENTIAL_PUML)

        when:
        int exitCode = runCli('inspect', puml.path, '--json')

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
        given:
        File puml = writePuml('conditional.puml', CONDITIONAL_PUML)

        when:
        int exitCode = runCli('inspect', puml.path, *(json ? ['--json'] : []))

        then:
        exitCode == 0
        if (json) {
            def doc = parsedStdout()
            doc.requiredGuards == ['!(approved?)', 'approved?']
            doc.requiredActions == ['approve', 'reject']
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
            stdout().contains('Guards: !(approved?), approved?')
            stdout().contains('Actions: approve, reject')
        }

        where:
        json << [false, true]
    }

    def 'inspect lists fork branch and join places of a fork/join diagram'() {
        given:
        File puml = writePuml('forkjoin.puml', FORK_JOIN_PUML)

        when:
        int exitCode = runCli('inspect', puml.path, '--json')

        then:
        exitCode == 0
        def doc = parsedStdout()
        doc.places*.role.containsAll(['Parallel Branch', 'Fork Branch End', 'Join'])
        doc.requiredGuards == []
        doc.requiredActions == ['after join', 'branch a', 'branch b']
    }

    def 'inspect reports the loop condition and its negation of a repeat loop'() {
        given:
        File puml = writePuml('repeat.puml', REPEAT_PUML)

        when:
        int exitCode = runCli('inspect', puml.path, '--json')

        then:
        exitCode == 0
        def doc = parsedStdout()
        doc.requiredGuards == ['!(more?)', 'more?']
        doc.requiredActions == ['done', 'iterate']
        doc.places*.role.contains('Repeat Loop')
    }

    def 'inspect does not report the constant-false guard of a repeat-while-false loop'() {
        given:
        File puml = writePuml('repeat-false.puml', REPEAT_FALSE_PUML)

        when: 'text mode'
        int exitText = runCli('inspect', puml.path)

        then: 'the loop-back branch transition still shows its constant-false guard'
        exitText == 0
        stdout().contains('(Branch, guard: false)')
        and: 'but only the negated guard is reported as required, not the constant "false"'
        stdout().readLines().any { it.trim() == 'Guards: !(false)' }

        when: 'json mode'
        outBuffer.reset()
        errBuffer.reset()
        int exitJson = runCli('inspect', puml.path, '--json')

        then:
        exitJson == 0
        def doc = parsedStdout()
        doc.requiredGuards == ['!(false)']
        doc.requiredActions == ['done', 'iterate']
    }

    def 'inspect does not report the constant-true guard of an infinite loop'() {
        given:
        File puml = writePuml('infinite.puml', INFINITE_PUML)

        when: 'text mode'
        int exitText = runCli('inspect', puml.path)

        then:
        exitText == 0
        stdout().contains('Guards: (none)')
        stdout().contains('Actions: spin')
        stdout().contains('(Branch, guard: true)')

        when: 'json mode'
        outBuffer.reset()
        errBuffer.reset()
        int exitJson = runCli('inspect', puml.path, '--json')

        then:
        exitJson == 0
        def doc = parsedStdout()
        doc.requiredGuards == []
        doc.requiredActions == ['spin']
        doc.transitions.find { it.label == 'T_repeat_1_loop_back' }.guardKey == 'true'
    }

    def 'inspect reports the case conditions and the endswitch merge of a switch diagram'() {
        given:
        File puml = writePuml('switch.puml', SWITCH_PUML)

        when:
        int exitCode = runCli('inspect', puml.path, '--json')

        then:
        exitCode == 0
        def doc = parsedStdout()
        doc.requiredGuards == ['fast', 'slow']
        doc.requiredActions == ['quick', 'thorough']
        doc.places*.role.containsAll(['Decision', 'Endswitch Merge'])
        doc.transitions.findAll { it.kind == 'Branch' }*.guardKey == ['fast', 'slow']
    }

    // --- invalid diagram and file problems --------------------------------------------

    @Unroll
    def 'inspect on an invalid diagram exits 1 like validate (json: #json)'() {
        given:
        File puml = writePuml('invalid.puml', INVALID_PUML)

        when:
        int exitCode = runCli('inspect', puml.path, *(json ? ['--json'] : []))

        then:
        exitCode == 1
        if (json) {
            parsedStdout().error.contains(DiagramValidator.ERR_MUST_CONTAIN_END)
        } else {
            stderr().contains('Validation error')
            stderr().contains(DiagramValidator.ERR_MUST_CONTAIN_END)
        }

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
        exitCode == 1
        if (json) {
            parsedStdout().error.contains('Cannot read file')
            parsedStdout().error.contains(missing)
        } else {
            stderr().contains('Cannot read file')
            stderr().contains(missing)
        }

        where:
        json << [false, true]
    }

    // --- usage errors (exit 2) ---------------------------------------------------------

    @Unroll
    def "inspect with the run-only option '--#option' exits 2"() {
        given:
        File puml = writePuml('sequential.puml', SEQUENTIAL_PUML)

        when:
        int exitCode = runCli('inspect', puml.path, *args)

        then:
        exitCode == 2
        stderr().contains("Option '--${option}' is not applicable to subcommand 'inspect'")
        stderr().contains('Usage:')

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
        exitCode == 2
        stderr().contains('Missing <file.puml>')
        stderr().contains('Usage:')
    }

    def '--help lists the inspect subcommand'() {
        when:
        int exitCode = runCli('--help')

        then:
        exitCode == 0
        stdout().contains('inspect')
    }

    // --- helpers ---------------------------------------------------------------------

    private int runCli(String... args) {
        PlantFlowCli.execute(args as String[], new PrintStream(outBuffer), new PrintStream(errBuffer))
    }

    private File writePuml(String name, String content) {
        File file = tempDir.resolve(name).toFile()
        file.text = content
        return file
    }

    private String stdout() {
        outBuffer.toString('UTF-8')
    }

    private String stderr() {
        errBuffer.toString('UTF-8')
    }

    /** Parses stdout as a single JSON document. */
    private Map parsedStdout() {
        return Marshaller.fromJson(stdout(), Map)
    }
}
