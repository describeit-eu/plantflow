package eu.describeit.plantflow.cli

import eu.describeit.plantflow.DiagramValidator
import eu.describeit.plantflow.Marshaller
import eu.describeit.plantflow.engine.DefaultPetriNet
import eu.describeit.plantflow.engine.IncidenceMatrix
import eu.describeit.plantflow.engine.PetriNetStructure
import eu.describeit.plantflow.engine.Place
import eu.describeit.plantflow.engine.Transition
import spock.lang.Specification
import spock.lang.Subject
import spock.lang.TempDir
import spock.lang.Unroll

import java.lang.reflect.Method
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

    def 'inspect text mode prints the exact full document for a conditional diagram'() {
        given:
        File puml = writePuml('conditional.puml', CONDITIONAL_PUML)

        when:
        int exitCode = runCli('inspect', puml.path)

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
            stderr() == "Validation error: ${DiagramValidator.ERR_MUST_CONTAIN_END}\n"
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
            stderr() == "Cannot read file: '${missing}'\n"
        }

        where:
        json << [false, true]
    }

    def 'inspect exits 1 for a file that exists but cannot be read'() {
        given:
        File unreadable = stubFile(tempDir.resolve('secret.puml').toString(), true, false)

        when:
        int exitCode = new InspectCommand().run(unreadable, false, new PrintStream(outBuffer), new PrintStream(errBuffer))

        then:
        exitCode == 1
        stderr().contains('Cannot read file')
        stderr().contains('secret.puml')
    }

    def 'inspect exits 1 and reports the I/O error when reading an existing file fails'() {
        given: 'a File that claims to be readable but whose path does not exist'
        File gone = stubFile(tempDir.resolve('gone.puml').toString(), true, true)

        when:
        int exitCode = new InspectCommand().run(gone, false, new PrintStream(outBuffer), new PrintStream(errBuffer))

        then:
        exitCode == 1
        stderr().contains('Validation error:')
        stderr().contains('No such file or directory')
    }

    def 'roleOf falls back to the generic Place role for a label that matches no role pattern'() {
        given: 'a net with a place whose label matches no role pattern'
        Place start = new Place(0, 'start')
        Place custom = new Place(1, 'custom checkpoint')
        Place end = new Place(2, 'end')
        Transition action = new Transition(0, 'T_do', 'do it', null)
        IncidenceMatrix matrix = new IncidenceMatrix([[1], [0], [0]] as int[][], [[0], [1], [0]] as int[][])
        PetriNetStructure net = new DefaultPetriNet([start, custom, end], [action], matrix, start, end)
        Method roleOf = InspectCommand.getDeclaredMethod('roleOf', Place, PetriNetStructure)
        roleOf.accessible = true

        expect:
        roleOf.invoke(null, start, net) == 'Start'
        roleOf.invoke(null, end, net) == 'End'
        roleOf.invoke(null, custom, net) == 'Place'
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

    /** A File with stubbed isFile()/canRead(), e.g. to simulate an unreadable file. */
    private static File stubFile(String path, boolean isFile, boolean canRead) {
        return new File(path) {
            @Override
            boolean isFile() {
                return isFile
            }

            @Override
            boolean canRead() {
                return canRead
            }
        }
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
