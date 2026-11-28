package eu.describeit.plantflow.cli

import eu.describeit.plantflow.DiagramValidator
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

    // diagram fixtures shared with the other CLI specs live in CliSpecSupport;
    // the ones below are specific to the run scenarios
    private static final String MISSING_PUML = '@startuml\nstart\nif (unknown guard?) then (yes)\n  :unknown action;\nelse (no)\n  :also unknown;\nendif\nend\n@enduml'
    private static final String BOOM_PUML = '@startuml\nstart\n:boom;\nend\n@enduml'
    private static final String EXPLODE_PUML = '@startuml\nstart\nif (explode?) then (yes)\n  :approve;\nelse (no)\n  :reject;\nendif\nend\n@enduml'
    private static final String GUARD_AT_LIMIT_PUML = '@startuml\nstart\n:Hello world;\nif (explode?) then (yes)\n  :approve;\nelse (no)\n  :reject;\nendif\nend\n@enduml'
    private static final String SECOND_BOOM_PUML = '@startuml\nstart\n:Hello world;\n:boom;\nend\n@enduml'
    private static final String ONLY_MISSING_ACTION_PUML = '@startuml\nstart\n:unknown action;\nend\n@enduml'
    private static final String ONLY_MISSING_GUARD_PUML = '@startuml\nstart\nif (unknown guard?) then (yes)\n  :approve;\nelse (no)\n  :reject;\nendif\nend\n@enduml'
    private static final String STUCK_PUML = '@startuml\nstart\nif (stuck?) then (yes)\n  :approve;\nelse (no)\n  :reject;\nendif\nend\n@enduml'
    private static final String SILENT_BOOM_PUML = '@startuml\nstart\n:silent boom;\nend\n@enduml'
    private static final String SEED_PUML = '@startuml\nstart\nif (has seed?) then (yes)\n  :record seed;\nelse (no)\n  :reject;\nendif\nend\n@enduml'
    private static final String MODE_PUML = '@startuml\nstart\nif (mode fast?) then (yes)\n  :echo mode;\nelse (no)\n  :other mode;\nendif\nend\n@enduml'

    // --- successful runs: text mode ----------------------------------------------------

    def 'run exits 0 and prints the End Place Token(s) and the Execution Context in text mode'() {
        when:
        int exitCode = runPuml('run', 'sequential.puml', SEQUENTIAL_PUML)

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
        int exitCode = runPuml('run', 'conditional.puml', CONDITIONAL_PUML)

        then:
        exitCode == 0
        stdout().contains('Execution Context:')
        stdout().contains('  decision: approved')
    }

    def 'run of a fork/join diagram ends with a single End Place Token'() {
        when:
        int exitCode = runPuml('run', 'forkjoin.puml', FORK_JOIN_PUML, '--json')

        then:
        exitCode == 0
        parsedStdout().endTokens.size() == 1
    }

    def 'run of a repeat-loop diagram fires the loop-back edge until the guard fails'() {
        when:
        int exitCode = runPuml('run', 'repeat.puml', REPEAT_PUML, '--json')

        then: 'iterate ran twice (loops counter proves the back edge fired once)'
        exitCode == 0
        parsedStdout().context.loops == 2
        parsedStdout().endTokens.size() == 1
    }

    def 'run of a switch diagram takes the matching case'() {
        when:
        int exitCode = runPuml('run', 'switch.puml', SWITCH_PUML, '--json')

        then:
        exitCode == 0
        parsedStdout().context.path == 'fast'
        parsedStdout().endTokens.size() == 1
    }

    // --- successful runs: --json mode ---------------------------------------------------

    def 'run --json exits 0 and emits one document {endTokens, context}'() {
        when:
        int exitCode = runPuml('run', 'sequential.puml', SEQUENTIAL_PUML, '--json')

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
        int exitCode = runPuml('run', 'conditional.puml', CONDITIONAL_PUML, *jsonArgs(json))

        then:
        exitCode == 0
        assertDual(json,
            { assert parsedStdout().context == [decision: 'approved'] },
            { assert stdout().contains('  decision: approved') })

        where:
        json << [false, true]
    }

    // --- pre-flight label check ---------------------------------------------------------

    def 'run reports ALL missing guard and action labels at once and exits 1 without firing anything'() {
        when:
        int exitCode = runPuml('run', 'missing.puml', MISSING_PUML)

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
        int exitCode = runPuml('run', 'missing.puml', MISSING_PUML, '--json')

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
        int exitCode = runPuml('run', 'only-action.puml', ONLY_MISSING_ACTION_PUML, *jsonArgs(json))

        then:
        assertFailureOutput(json, exitCode,
            { def doc = parsedStdout()
              assert doc.missingGuards == []
              assert doc.missingActions == ['unknown action'] },
            { assert stderr().contains("missing action: 'unknown action'")
              assert !stderr().contains('missing guard:')
              assert stdout().isEmpty() })

        where:
        json << [false, true]
    }

    @Unroll
    def 'run reports only the missing guard labels when every action is registered (json: #json)'() {
        when:
        int exitCode = runPuml('run', 'only-guard.puml', ONLY_MISSING_GUARD_PUML, *jsonArgs(json))

        then:
        assertFailureOutput(json, exitCode,
            { def doc = parsedStdout()
              assert doc.missingGuards == ['!(unknown guard?)', 'unknown guard?']
              assert doc.missingActions == [] },
            { assert stderr().contains("missing guard: 'unknown guard?'")
              assert !stderr().contains('missing action:') })

        where:
        json << [false, true]
    }

    // --- handler failures during the run -------------------------------------------------

    @Unroll
    def 'run exits 1 and names the failing Transition when an action throws (json: #json)'() {
        when:
        int exitCode = runPuml('run', 'boom.puml', BOOM_PUML, *jsonArgs(json))

        then:
        assertHandlerFailure(json, exitCode, 'boom', 'kaput')

        where:
        json << [false, true]
    }

    def 'run exits 1 and names the Transition whose guard throws'() {
        when:
        int exitCode = runPuml('run', 'explode.puml', EXPLODE_PUML)

        then:
        assertHandlerFailure(false, exitCode, 'T_if_1_yes', 'guard kaput')
    }

    // --- run-only options -----------------------------------------------------------------

    def 'run accepts the run-only options --token/--context/--max-steps/--trace/--classpath'() {
        given:
        File payloadFile = writeJsonFile('payload.json', '{"seed":"yes"}')

        when: 'all run-only options are given at once'
        int exitCode = runPuml('run', 'sequential.puml', SEQUENTIAL_PUML, '--json',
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
        int exitCode = runWithOptions('sequential.puml', SEQUENTIAL_PUML, true, '--token', '{"seed":"inline"}')

        then:
        exitCode == 0
        parsedStdout().endTokens[0].payload == [seed: 'inline']
    }

    // --- --token / --context input (ticket #68) -------------------------------------------

    @Unroll
    def 'run --token #source payload reaches guards and actions and appears in the End Token (json: #json)'() {
        given: 'the token argument, inline JSON or an @file'
        File payloadFile = writeJsonFile('payload.json', '{"seed":"fromFile"}')
        String tokenArg = source == '@file' ? "@${payloadFile.path}" : '{"seed":"inline"}'
        String seed = source == '@file' ? 'fromFile' : 'inline'

        when: 'the guard reads the seed payload and the action records it into the context'
        int exitCode = runWithOptions('seed.puml', SEED_PUML, json, '--token', tokenArg)

        then: 'the payload reaches the guard/action and the End Token'
        exitCode == 0
        assertSeedReached(json, seed)

        where:
        source   | json
        'inline' | false
        'inline' | true
        '@file'  | false
        '@file'  | true
    }

    def 'run without --token uses the default seed Token and the guard sees its empty payload'() {
        when:
        int exitCode = runPuml('run', 'seed.puml', SEED_PUML, '--json')

        then: 'the !(has seed?) branch fires, proving the guard observed the empty default payload'
        exitCode == 0
        def doc = parsedStdout()
        doc.endTokens[0].payload == [:]
        doc.context.decision == 'rejected'
        !doc.context.containsKey('seenSeed')
    }

    @Unroll
    def 'run --context #source variable is visible to guards and actions and appears in the final context (json: #json)'() {
        given: 'the context argument, inline JSON or an @file'
        File contextFile = writeJsonFile('context.json', '{"mode":"fast"}')
        String contextArg = source == '@file' ? "@${contextFile.path}" : '{"mode":"fast"}'

        when: 'the guard branches on the context variable and the action echoes it back'
        int exitCode = runWithOptions('mode.puml', MODE_PUML, json, '--context', contextArg)

        then: 'the guard saw the variable (fast branch) and it appears in the final context output'
        exitCode == 0
        assertContextEchoed(json)

        where:
        source   | json
        'inline' | false
        'inline' | true
        '@file'  | false
        '@file'  | true
    }

    def 'run without --context uses an empty Execution Context and guards see no variables'() {
        when:
        int exitCode = runPuml('run', 'mode.puml', MODE_PUML, '--json')

        then: 'the !(mode fast?) branch fires, proving the guard observed the empty default context'
        exitCode == 0
        def doc = parsedStdout()
        doc.context.echoed == 'other'
        !doc.context.containsKey('mode')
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
            ['--context', '@no-such-file.json'],
            ['--max-steps', 'abc'],
            ['--max-steps', '0'],
            ['--max-steps', '-3'],
            ['--max-steps', '99999999999999999999'],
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
        int exitCode = runPuml('run', fileName, content, *jsonArgs(json), '--max-steps', '1')

        then:
        assertFailureOutput(json, exitCode,
            { assert parsedStdout().error.contains('Step limit') },
            { assert stderr().contains('Step limit') })

        where:
        name         | fileName       | content          | json
        'sequential' | 'seq.puml'     | SEQUENTIAL_PUML  | false
        'sequential' | 'seq.puml'     | SEQUENTIAL_PUML  | true
        'infinite'   | 'infinite.puml'| INFINITE_PUML    | false
    }

    @Unroll
    def 'run reports a guard that throws at the step-limit boundary as a handler failure, not as step limit (json: #json)'() {
        when: 'the two allowed firings move the Token to the decision Place; the boundary enabled-check then hits the throwing guard'
        int exitCode = runPuml('run', 'guard-at-limit.puml', GUARD_AT_LIMIT_PUML, *jsonArgs(json), '--max-steps', '2')

        then: 'exit 1 as a handler failure naming the failing Transition'
        assertHandlerFailure(json, exitCode, 'T_if_1_yes', 'guard kaput')

        and: 'never misattributed as the step limit'
        assertDual(json,
            { assert parsedStdout().error.contains('Handler failed') },
            { assert !stderr().contains('Step limit') })

        where:
        json << [false, true]
    }

    @Unroll
    def 'run reports an action that throws on the Nth (limit) firing as a handler failure (json: #json)'() {
        when: 'the second of the two allowed firings is the throwing action'
        int exitCode = runPuml('run', 'second-boom.puml', SECOND_BOOM_PUML, *jsonArgs(json), '--max-steps', '2')

        then:
        assertHandlerFailure(json, exitCode, 'boom', 'kaput')
        assertDual(json,
            { assert parsedStdout().error.contains('Handler failed') },
            { assert !stderr().contains('Step limit') })

        where:
        json << [false, true]
    }

    def 'run completes with exit 0 when the diagram finishes exactly at --max-steps'() {
        when: 'the sequential diagram needs exactly 2 firings and --max-steps is 2'
        int exitCode = runPuml('run', 'sequential.puml', SEQUENTIAL_PUML, '--json', '--max-steps', '2')

        then: 'the limit was reached but nothing was left enabled, so this is a success'
        exitCode == 0
        parsedStdout().endTokens.size() == 1
    }

    // --- --max-steps runaway protection with the current Marking (ticket #69) -----------

    @Unroll
    def 'run on an Infinite Loop with a small --max-steps exits 1 and prints the current Marking (json: #json)'() {
        when:
        int exitCode = runPuml('run', 'infinite.puml', INFINITE_PUML, *jsonArgs(json), '--max-steps', '5')

        then:
        assert exitCode == PlantFlowCli.EXIT_FAILURE
        if (json) {
            def doc = parsedStdout()
            assert doc.error == 'Step limit reached after 5 firings (--max-steps)'
            assert doc.maxSteps == 5
            assert doc.marking.containsKey('tokens')
            def occupied = doc.marking.tokens.findAll { List tokens -> !tokens.isEmpty() }
            assert occupied.size() == 1
            assert occupied[0].size() == 1
            assert occupied[0][0].id
            assert occupied[0][0].payload == [:]
        } else {
            def errLines = stderr().readLines()
            assert errLines[0] == 'Step limit reached after 5 firings (--max-steps)'
            assert errLines[1] == 'Current Marking:'
            assert errLines.count { String line -> line ==~ /  \[\d+] .+: 1 token\(s\)/ } == 1
            assert errLines.count { String line -> line ==~ /  \[\d+] .+: 0 token\(s\)/ } >= 1
            assert errLines.count { String line -> line ==~ /    - id: [0-9a-f-]{36}/ } == 1
        }

        where:
        json << [false, true]
    }

    def 'run without --max-steps applies the default limit of 10000 to an Infinite Loop'() {
        when: 'the Infinite Loop cycles under the default limit'
        int exitCode = runPuml('run', 'infinite.puml', INFINITE_PUML, '--json')

        then: 'the run stops at exactly 10000 firings, exit 1, with the Marking in the error document'
        exitCode == PlantFlowCli.EXIT_FAILURE
        RunCommand.DEFAULT_MAX_STEPS == 10_000
        def doc = parsedStdout()
        assert doc.error == 'Step limit reached after 10000 firings (--max-steps)'
        assert doc.maxSteps == 10_000
        assert doc.marking.tokens.findAll { List tokens -> !tokens.isEmpty() }.size() == 1
    }

    def 'run of a cycling repeat-loop net that finishes within the default limit is unaffected'() {
        when: 'the repeat loop fires its back edge once and then exits, well under 10000 firings'
        int exitCode = runPuml('run', 'repeat.puml', REPEAT_PUML, '--json')

        then:
        exitCode == 0
        parsedStdout().context.loops == 2
        parsedStdout().endTokens.size() == 1
    }

    def 'run of a normal diagram that finishes within a small --max-steps exits 0'() {
        when: 'the sequential diagram needs 2 firings and --max-steps allows 100'
        int exitCode = runPuml('run', 'sequential.puml', SEQUENTIAL_PUML, '--json', '--max-steps', '100')

        then:
        exitCode == 0
        parsedStdout().endTokens.size() == 1
        parsedStdout().context.greeting == 'Hello world'
    }

    @Unroll
    def 'run accepts a large --max-steps within long range and exits 0 (value: #value, json: #json)'() {
        when: 'the sequential diagram needs 2 firings, far below the huge limit'
        int exitCode = runPuml('run', 'sequential.puml', SEQUENTIAL_PUML, *jsonArgs(json), '--max-steps', value)

        then:
        exitCode == 0
        assertDual(json,
            { assert parsedStdout().endTokens.size() == 1 },
            { assert stdout().contains('End Place Token(s):') })

        where:
        value             | json
        '1000000000'      | false
        '1000000000'      | true
        '9223372036854775807' | false
        '9223372036854775807' | true
    }

    @Unroll
    def 'run of a fork/join diagram stopped at --max-steps reports a Marking with a Token in each branch (json: #json)'() {
        given: 'three firings move one Token into each fork-branch end Place and enable the merge'
        when:
        int exitCode = runPuml('run', 'forkjoin-limit.puml', FORK_JOIN_PUML, *jsonArgs(json), '--max-steps', '3')

        then:
        assert exitCode == PlantFlowCli.EXIT_FAILURE
        if (json) {
            def doc = parsedStdout()
            assert doc.error == 'Step limit reached after 3 firings (--max-steps)'
            assert doc.maxSteps == 3
            def occupied = doc.marking.tokens.findAll { List tokens -> !tokens.isEmpty() }
            assert occupied.size() == 2
            assert occupied.every { List tokens -> tokens.size() == 1 && tokens[0].id }
        } else {
            def errLines = stderr().readLines()
            assert errLines[0] == 'Step limit reached after 3 firings (--max-steps)'
            assert errLines[1] == 'Current Marking:'
            assert errLines.count { String line -> line ==~ /  \[\d+] .+: 1 token\(s\)/ } == 2
            assert errLines.count { String line -> line ==~ /    - id: [0-9a-f-]{36}/ } == 2
        }

        where:
        json << [false, true]
    }

    @Unroll
    def 'run with an invalid --max-steps value exits 2 with a JSON error document in --json mode (value: #value)'() {
        given:
        File puml = writePuml('sequential.puml', SEQUENTIAL_PUML)

        when:
        int exitCode = runCli('run', puml.path, '--json', '--max-steps', value)

        then:
        exitCode == PlantFlowCli.EXIT_USAGE
        def doc = parsedStdout()
        assert doc.error.contains('--max-steps')
        assert doc.error.contains('positive integer')
        assert doc.error.contains(value)

        where:
        value << ['abc', '0', '-3', '1.5', '', '9223372036854775808', '99999999999999999999']
    }

    @Unroll
    def 'run-only option --max-steps given to #subcommand exits 2'() {
        given:
        File puml = writePuml('sequential.puml', SEQUENTIAL_PUML)

        when:
        int exitCode = runCli(subcommand, puml.path, '--max-steps', '5')

        then:
        assertUsageError(exitCode, "Option '--max-steps' is not applicable to subcommand '${subcommand}'")

        where:
        subcommand << ['validate', 'inspect']
    }

    @Unroll
    def 'run prints (none) for the End Place Token(s) when the Token stalls before the End Place (json: #json)'() {
        given: 'both the guard and its negation are registered but false, so no Transition is ever enabled'
        when:
        int exitCode = runPuml('run', 'stuck.puml', STUCK_PUML, *jsonArgs(json))

        then:
        exitCode == 0
        assertDual(json,
            { assert parsedStdout().endTokens == [] },
            { def lines = stdout().readLines()
              assert lines[0] == 'End Place Token(s):'
              assert lines[1] == '  (none)' })

        where:
        json << [false, true]
    }

    @Unroll
    def 'run names the exception class when a handler throws without a message (json: #json)'() {
        when:
        int exitCode = runPuml('run', 'silent-boom.puml', SILENT_BOOM_PUML, *jsonArgs(json))

        then:
        assertHandlerFailure(json, exitCode, 'silent boom', 'RuntimeException')

        where:
        json << [false, true]
    }

    def 'run on a file that exists but cannot be read exits 1 with a clear message'() {
        given:
        File unreadable = stubFile(tempDir.resolve('secret.puml').toString(), true, false)
        def options = parseArgs('run', unreadable.path)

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

    @Unroll
    def 'run with an @file that exists but cannot be read exits 2 (#option)'() {
        given:
        File puml = writePuml('sequential.puml', SEQUENTIAL_PUML)
        File secret = writeJsonFile('secret.json', '{"a":1}')
        assert secret.setReadable(false)

        when:
        int exitCode = runCli('run', puml.path, option, "@${secret.path}")

        then:
        exitCode == PlantFlowCli.EXIT_USAGE
        stderr().contains("${option} file cannot be read: '${secret.path}'")

        cleanup:
        secret?.setReadable(true)

        where:
        option << ['--token', '--context']
    }

    @Unroll
    def 'run-only options given to validate or inspect exit 2 (#subcommand #option)'() {
        given:
        File puml = writePuml('sequential.puml', SEQUENTIAL_PUML)

        when:
        int exitCode = runCli(subcommand, puml.path, option, '{"a":1}')

        then:
        assertUsageError(exitCode, "Option '${option}' is not applicable to subcommand '${subcommand}'")

        where:
        subcommand | option
        'validate' | '--token'
        'validate' | '--context'
        'inspect'  | '--token'
        'inspect'  | '--context'
    }

    def 'run-only option --trace given to validate exits 2'() {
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
        int exitCode = runCli('run', missing, *jsonArgs(json))

        then:
        assertFailureOutput(json, exitCode,
            { assert parsedStdout().error.contains('Cannot read file') },
            { assert stderr().contains('Cannot read file')
              assert stderr().contains(missing) })

        where:
        json << [false, true]
    }

    @Unroll
    def 'run on an invalid diagram exits 1 like validate (json: #json)'() {
        when:
        int exitCode = runPuml('run', 'invalid.puml', INVALID_PUML, *jsonArgs(json))

        then:
        assertFailureOutput(json, exitCode,
            { assert parsedStdout().error.contains(DiagramValidator.ERR_MUST_CONTAIN_END) },
            { assert stderr().contains("Validation error: ${DiagramValidator.ERR_MUST_CONTAIN_END}") })

        where:
        json << [false, true]
    }

    def 'run exits 1 with the I/O error message when reading an existing file fails'() {
        given: 'a File that claims to be readable but whose path does not exist'
        File broken = stubFile(tempDir.resolve('gone.puml').toString(), true, true)
        def options = parseArgs('run', broken.path)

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

    // --- shared dual-mode assertions for the --token/--context scenarios -------------------

    /** Asserts the seed payload reached both the End Token and the Execution Context. */
    private void assertSeedReached(boolean json, String seed) {
        assertDual(json,
            { def doc = parsedStdout()
              assert doc.endTokens[0].payload == [seed: seed]
              assert doc.context.seenSeed == seed },
            { assert stdout().contains("payload: [seed:${seed}]")
              assert stdout().contains("  seenSeed: ${seed}") })
    }

    /** Asserts the 'mode' context variable was visible to the guard and echoed into the final context. */
    private void assertContextEchoed(boolean json) {
        assertDual(json,
            { def doc = parsedStdout()
              assert doc.context.mode == 'fast'
              assert doc.context.echoed == 'fast' },
            { assert stdout().contains('  mode: fast')
              assert stdout().contains('  echoed: fast') })
    }
}
