package eu.describeit.plantflow.cli

import eu.describeit.plantflow.DiagramValidator
import eu.describeit.plantflow.engine.Transition
import spock.lang.Subject
import spock.lang.Unroll

/**
 * Behavioural spec for the {@code run} subcommand. Drives the primary test
 * seam {@code PlantFlowCli.execute(args, out, err)} with .puml files in a temp
 * directory; the guards and actions come from the test providers registered in
 * {@code src/test/resources/META-INF/services}.
 */
@Subject(PlantFlowCli)
class PlantFlowCliRunSpec extends CliSpecSupport {

    private static final String SEQUENTIAL_PUML = '@startuml\nstart\n:Hello world;\n:groovy goodness;\nend\n@enduml'
    private static final String CONDITIONAL_PUML = '@startuml\nstart\nif (approved?) then (yes)\n  :approve;\nelse (no)\n  :reject;\nendif\nend\n@enduml'
    private static final String FORK_JOIN_PUML = '@startuml\nstart\nfork\n  :branch a;\nfork again\n  :branch b;\nend fork\n:after join;\nend\n@enduml'
    private static final String REPEAT_PUML = '@startuml\nstart\nrepeat\n  :iterate;\nrepeat while (more?) is (yes) not (no)\n:done;\nend\n@enduml'
    private static final String SWITCH_PUML = '@startuml\nstart\nswitch (mode?)\ncase (fast)\n  :quick;\ncase (slow)\n  :thorough;\nendswitch\nend\n@enduml'
    private static final String MISSING_PUML = '@startuml\nstart\nif (unknown guard?) then (yes)\n  :unknown action;\nelse (no)\n  :also unknown;\nendif\nend\n@enduml'
    private static final String BOOM_PUML = '@startuml\nstart\n:boom;\nend\n@enduml'
    private static final String EXPLODE_PUML = '@startuml\nstart\nif (explode?) then (yes)\n  :approve;\nelse (no)\n  :reject;\nendif\nend\n@enduml'
    private static final String INFINITE_PUML = '@startuml\nstart\nrepeat\n  :spin;\nrepeat while (true) is (true)\n-[hidden]->\ndetach\nend\n@enduml'
    private static final String GUARD_AT_LIMIT_PUML = '@startuml\nstart\n:Hello world;\nif (explode?) then (yes)\n  :approve;\nelse (no)\n  :reject;\nendif\nend\n@enduml'
    private static final String SECOND_BOOM_PUML = '@startuml\nstart\n:Hello world;\n:boom;\nend\n@enduml'
    private static final String INVALID_PUML = '@startuml\nstart\n:do something;\n@enduml'
    private static final String ONLY_MISSING_ACTION_PUML = '@startuml\nstart\n:unknown action;\nend\n@enduml'
    private static final String ONLY_MISSING_GUARD_PUML = '@startuml\nstart\nif (unknown guard?) then (yes)\n  :approve;\nelse (no)\n  :reject;\nendif\nend\n@enduml'
    private static final String STUCK_PUML = '@startuml\nstart\nif (stuck?) then (yes)\n  :approve;\nelse (no)\n  :reject;\nendif\nend\n@enduml'
    private static final String SILENT_BOOM_PUML = '@startuml\nstart\n:silent boom;\nend\n@enduml'

    // --- successful runs: text mode ----------------------------------------------------

    def 'run exits 0 and prints the End Place Token(s) and the Execution Context in text mode'() {
        when:
        int exitCode = runRun('sequential.puml', SEQUENTIAL_PUML)

        then:
        exitCode == 0
        stderr().isEmpty()
        def lines = stdout().readLines()
        lines[0] == 'End Place Token(s):'
        lines[1] ==~ /  - id: [0-9a-f-]{36}/
        lines[2] ==~ /    timestamp: \d{4}-\d{2}-\d{2}T.*/
        lines[3] == '    payload: [:]'
        lines[4] == 'Execution Context:'
        lines[5] == '  greeting: Hello world'
        lines.size() == 6
    }

    def 'run of a conditional diagram takes the branch whose guard holds'() {
        when:
        int exitCode = runRun('conditional.puml', CONDITIONAL_PUML)

        then:
        exitCode == 0
        stdout().contains('Execution Context:')
        stdout().contains('  decision: approved')
    }

    def 'run of a fork/join diagram ends with a single End Place Token'() {
        when:
        int exitCode = runRun('forkjoin.puml', FORK_JOIN_PUML, '--json')

        then:
        exitCode == 0
        parsedStdout().endTokens.size() == 1
    }

    def 'run of a repeat-loop diagram fires the loop-back edge until the guard fails'() {
        when:
        int exitCode = runRun('repeat.puml', REPEAT_PUML, '--json')

        then: 'iterate ran twice (loops counter proves the back edge fired once)'
        exitCode == 0
        parsedStdout().context.loops == 2
        parsedStdout().endTokens.size() == 1
    }

    def 'run of a switch diagram takes the matching case'() {
        when:
        int exitCode = runRun('switch.puml', SWITCH_PUML, '--json')

        then:
        exitCode == 0
        parsedStdout().context.path == 'fast'
        parsedStdout().endTokens.size() == 1
    }

    // --- successful runs: --json mode ---------------------------------------------------

    def 'run --json exits 0 and emits one document {endTokens, context}'() {
        when:
        int exitCode = runRun('sequential.puml', SEQUENTIAL_PUML, '--json')

        then:
        exitCode == 0
        stderr().isEmpty()
        def doc = parsedStdout()
        doc.keySet() == ['endTokens', 'context'] as Set
        doc.endTokens.size() == 1
        doc.endTokens[0].id
        doc.endTokens[0].timestamp
        doc.endTokens[0].payload == [:]
        doc.context == [greeting: 'Hello world']
    }

    @Unroll
    def 'run of a conditional diagram reports the context in --json (json: #json)'() {
        when:
        int exitCode = runRun('conditional.puml', CONDITIONAL_PUML, *(json ? ['--json'] : []))

        then:
        exitCode == 0
        if (json) {
            assert parsedStdout().context == [decision: 'approved']
        } else {
            assert stdout().contains('  decision: approved')
        }

        where:
        json << [false, true]
    }

    // --- pre-flight label check ---------------------------------------------------------

    def 'run reports ALL missing guard and action labels at once and exits 1 without firing anything'() {
        when:
        int exitCode = runRun('missing.puml', MISSING_PUML)

        then:
        exitCode == 1
        stderr().contains('Missing handler labels')
        stderr().contains("missing guard: 'unknown guard?'")
        stderr().contains("missing guard: '!(unknown guard?)'")
        stderr().contains("missing action: 'unknown action'")
        stderr().contains("missing action: 'also unknown'")
        and: 'no run output was produced: no Transition fired'
        stdout().isEmpty()
    }

    def 'run --json reports all missing labels in one JSON document and exits 1'() {
        when:
        int exitCode = runRun('missing.puml', MISSING_PUML, '--json')

        then:
        exitCode == 1
        def doc = parsedStdout()
        doc.error
        doc.missingGuards == ['!(unknown guard?)', 'unknown guard?']
        doc.missingActions == ['also unknown', 'unknown action']
        !doc.containsKey('endTokens')
    }

    @Unroll
    def 'run reports only the missing action labels when every guard is registered (json: #json)'() {
        when:
        int exitCode = runRun('only-action.puml', ONLY_MISSING_ACTION_PUML, *(json ? ['--json'] : []))

        then:
        exitCode == 1
        if (json) {
            def doc = parsedStdout()
            assert doc.missingGuards == []
            assert doc.missingActions == ['unknown action']
        } else {
            assert stderr().contains("missing action: 'unknown action'")
            assert !stderr().contains('missing guard:')
            assert stdout().isEmpty()
        }

        where:
        json << [false, true]
    }

    @Unroll
    def 'run reports only the missing guard labels when every action is registered (json: #json)'() {
        when:
        int exitCode = runRun('only-guard.puml', ONLY_MISSING_GUARD_PUML, *(json ? ['--json'] : []))

        then:
        exitCode == 1
        if (json) {
            def doc = parsedStdout()
            assert doc.missingGuards == ['!(unknown guard?)', 'unknown guard?']
            assert doc.missingActions == []
        } else {
            assert stderr().contains("missing guard: 'unknown guard?'")
            assert !stderr().contains('missing action:')
        }

        where:
        json << [false, true]
    }

    // --- handler failures during the run -------------------------------------------------

    @Unroll
    def 'run exits 1 and names the failing Transition when an action throws (json: #json)'() {
        when:
        int exitCode = runRun('boom.puml', BOOM_PUML, *(json ? ['--json'] : []))

        then:
        exitCode == 1
        if (json) {
            def doc = parsedStdout()
            assert doc.error.contains('boom')
            assert doc.error.contains('kaput')
            assert doc.transition == 'boom'
        } else {
            assert stderr().contains("Handler failed on transition 'boom': kaput")
            assert stdout().isEmpty()
        }

        where:
        json << [false, true]
    }

    def 'run exits 1 and names the Transition whose guard throws'() {
        when:
        int exitCode = runRun('explode.puml', EXPLODE_PUML)

        then:
        exitCode == 1
        stderr().contains('T_if_1_yes')
        stderr().contains('guard kaput')
    }

    // --- run-only options -----------------------------------------------------------------

    def 'run accepts the run-only options --token/--context/--max-steps/--trace/--classpath'() {
        given:
        File payloadFile = tempDir.resolve('payload.json').toFile()
        payloadFile.text = '{"seed":"yes"}'

        when: 'all run-only options are given at once'
        int exitCode = runRun('sequential.puml', SEQUENTIAL_PUML, '--json',
            '--token', "@${payloadFile.path}", '--context', '{"start":1}',
            '--max-steps', '100', '--trace', '--classpath', tempDir.toString())

        then: 'the run succeeds; the seed payload flows to the End Place and the initial context is visible'
        exitCode == 0
        def doc = parsedStdout()
        doc.endTokens[0].payload == [seed: 'yes']
        doc.context.start == 1
        doc.context.greeting == 'Hello world'
    }

    def 'run accepts an inline JSON seed token with --token'() {
        when:
        int exitCode = runRun('sequential.puml', SEQUENTIAL_PUML, '--json', '--token', '{"seed":"inline"}')

        then:
        exitCode == 0
        parsedStdout().endTokens[0].payload == [seed: 'inline']
    }

    @Unroll
    def 'run with malformed option input exits 2 (args: #args)'() {
        given:
        File puml = writePuml('sequential.puml', SEQUENTIAL_PUML)

        when:
        int exitCode = runCli('run', puml.path, *args)

        then:
        exitCode == PlantFlowCli.EXIT_USAGE
        stderr().contains('error:')

        where:
        args << [
            ['--token', '{oops'],
            ['--context', '{oops'],
            ['--token', '[1,2]'],
            ['--context', '"text"'],
            ['--token', '@no-such-file.json'],
            ['--max-steps', 'abc'],
            ['--max-steps', '0'],
            ['--max-steps', '-3'],
        ]
    }

    def 'run with malformed --token exits 2 with a JSON error document in --json mode'() {
        given:
        File puml = writePuml('sequential.puml', SEQUENTIAL_PUML)

        when:
        int exitCode = runCli('run', puml.path, '--json', '--token', '{oops')

        then:
        exitCode == PlantFlowCli.EXIT_USAGE
        parsedStdout().error.contains('--token')
    }

    @Unroll
    def 'run stops after --max-steps firings and exits 1 (diagram: #name)'() {
        when:
        int exitCode = runRun(fileName, content, *(json ? ['--json'] : []), '--max-steps', '1')

        then:
        exitCode == 1
        if (json) {
            assert parsedStdout().error.contains('Step limit')
        } else {
            assert stderr().contains('Step limit')
        }

        where:
        name         | fileName       | content          | json
        'sequential' | 'seq.puml'     | SEQUENTIAL_PUML  | false
        'sequential' | 'seq.puml'     | SEQUENTIAL_PUML  | true
        'infinite'   | 'infinite.puml'| INFINITE_PUML    | false
    }

    @Unroll
    def 'run reports a guard that throws at the step-limit boundary as a handler failure, not as step limit (json: #json)'() {
        when: 'the two allowed firings move the Token to the decision Place; the boundary enabled-check then hits the throwing guard'
        int exitCode = runRun('guard-at-limit.puml', GUARD_AT_LIMIT_PUML, *(json ? ['--json'] : []), '--max-steps', '2')

        then: 'exit 1 as a handler failure naming the failing Transition'
        exitCode == 1
        if (json) {
            def doc = parsedStdout()
            assert doc.error.contains('T_if_1_yes')
            assert doc.error.contains('guard kaput')
            assert doc.transition == 'T_if_1_yes'
        } else {
            assert stderr().contains("Handler failed on transition 'T_if_1_yes': guard kaput")
            assert stdout().isEmpty()
        }

        and: 'never misattributed as the step limit'
        if (json) {
            assert parsedStdout().error.contains('Handler failed')
        } else {
            assert !stderr().contains('Step limit')
        }

        where:
        json << [false, true]
    }

    @Unroll
    def 'run reports an action that throws on the Nth (limit) firing as a handler failure (json: #json)'() {
        when: 'the second of the two allowed firings is the throwing action'
        int exitCode = runRun('second-boom.puml', SECOND_BOOM_PUML, *(json ? ['--json'] : []), '--max-steps', '2')

        then:
        exitCode == 1
        if (json) {
            def doc = parsedStdout()
            assert doc.error.contains('boom')
            assert doc.error.contains('kaput')
            assert doc.transition == 'boom'
        } else {
            assert stderr().contains("Handler failed on transition 'boom': kaput")
            assert stdout().isEmpty()
            assert !stderr().contains('Step limit')
        }

        where:
        json << [false, true]
    }

    def 'run completes with exit 0 when the diagram finishes exactly at --max-steps'() {
        when: 'the sequential diagram needs exactly 2 firings and --max-steps is 2'
        int exitCode = runRun('sequential.puml', SEQUENTIAL_PUML, '--json', '--max-steps', '2')

        then: 'the limit was reached but nothing was left enabled, so this is a success'
        exitCode == 0
        parsedStdout().endTokens.size() == 1
    }

    @Unroll
    def 'run prints (none) for the End Place Token(s) when the Token stalls before the End Place (json: #json)'() {
        given: 'both the guard and its negation are registered but false, so no Transition is ever enabled'
        when:
        int exitCode = runRun('stuck.puml', STUCK_PUML, *(json ? ['--json'] : []))

        then:
        exitCode == 0
        if (json) {
            assert parsedStdout().endTokens == []
        } else {
            def lines = stdout().readLines()
            lines[0] == 'End Place Token(s):'
            lines[1] == '  (none)'
        }

        where:
        json << [false, true]
    }

    @Unroll
    def 'run names the exception class when a handler throws without a message (json: #json)'() {
        when:
        int exitCode = runRun('silent-boom.puml', SILENT_BOOM_PUML, *(json ? ['--json'] : []))

        then:
        exitCode == 1
        if (json) {
            def doc = parsedStdout()
            assert doc.error == "Handler failed on transition 'silent boom': RuntimeException"
            assert doc.transition == 'silent boom'
        } else {
            assert stderr().contains("Handler failed on transition 'silent boom': RuntimeException")
            assert stdout().isEmpty()
        }

        where:
        json << [false, true]
    }

    def 'run on a file that exists but cannot be read exits 1 with a clear message'() {
        given:
        File unreadable = stubFile(tempDir.resolve('secret.puml').toString(), true, false)
        CliDefinition definition = new CliDefinition()
        def options = definition.newCli(errStream()).parse(['run', unreadable.path] as String[])

        when:
        int exitCode = RunCommand.run(unreadable, options, false, outStream(), errStream())

        then:
        exitCode == 1
        assert stderr().contains('Cannot read file')
        assert stderr().contains('secret.puml')
    }

    def 'run prints (empty) for an Execution Context without variables'() {
        given: 'a diagram whose only action does not touch the context'
        File puml = writePuml('plain.puml', '@startuml\nstart\n:branch a;\nend\n@enduml')

        when:
        int exitCode = runCli('run', puml.path)

        then:
        exitCode == 0
        def lines = stdout().readLines()
        lines[4] == 'Execution Context:'
        lines[5] == '  (empty)'
    }

    def 'run with malformed --token exits 2 and names the malformed JSON in the message'() {
        given:
        File puml = writePuml('sequential.puml', SEQUENTIAL_PUML)

        when:
        int exitCode = runCli('run', puml.path, '--token', '{oops')

        then:
        exitCode == PlantFlowCli.EXIT_USAGE
        assert stderr().contains('Malformed --token JSON')
        assert stderr().contains('Unexpected character')
    }

    def 'run-only options given to validate or inspect exit 2'() {
        given:
        File puml = writePuml('sequential.puml', SEQUENTIAL_PUML)

        when:
        int exitCode = runCli('validate', puml.path, '--trace')

        then:
        assertUsageError(exitCode, "Option '--trace' is not applicable to subcommand 'validate'")
    }

    // --- file and diagram problems ---------------------------------------------------------

    @Unroll
    def 'run on a missing file exits 1 with a clear message (json: #json)'() {
        given:
        String missing = tempDir.resolve('no-such-file.puml').toString()

        when:
        int exitCode = runCli('run', missing, *(json ? ['--json'] : []))

        then:
        exitCode == 1
        if (json) {
            assert parsedStdout().error.contains('Cannot read file')
        } else {
            assert stderr().contains('Cannot read file')
            assert stderr().contains(missing)
        }

        where:
        json << [false, true]
    }

    @Unroll
    def 'run on an invalid diagram exits 1 like validate (json: #json)'() {
        when:
        int exitCode = runRun('invalid.puml', INVALID_PUML, *(json ? ['--json'] : []))

        then:
        exitCode == 1
        if (json) {
            assert parsedStdout().error.contains(DiagramValidator.ERR_MUST_CONTAIN_END)
        } else {
            assert stderr().contains("Validation error: ${DiagramValidator.ERR_MUST_CONTAIN_END}")
        }

        where:
        json << [false, true]
    }

    def 'run exits 1 with the I/O error message when reading an existing file fails'() {
        given: 'a File that claims to be readable but whose path does not exist'
        File broken = stubFile(tempDir.resolve('gone.puml').toString(), true, true)
        CliDefinition definition = new CliDefinition()
        def options = definition.newCli(errStream()).parse(['run', broken.path] as String[])

        when:
        int exitCode = RunCommand.run(broken, options, false, outStream(), errStream())

        then:
        exitCode == 1
        assert stderr().contains('Validation error:')
        assert stderr().contains('No such file or directory')
    }

    def 'run without a .puml argument exits 2 and prints usage'() {
        when:
        int exitCode = runCli('run')

        then:
        assertUsageError(exitCode, 'Missing <file.puml>')
    }

    def '--help lists the run subcommand'() {
        when:
        int exitCode = runCli('--help')

        then:
        exitCode == 0
        stdout().contains('run')
    }

    // --- helpers ---------------------------------------------------------------------------

    /** Writes {@code content} to a .puml file in the temp dir and runs {@code run} on it. */
    private int runRun(String fileName, String content, String... extraArgs) {
        File puml = writePuml(fileName, content)
        return runCli('run', puml.path, *extraArgs)
    }
}
