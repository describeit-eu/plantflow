package eu.describeit.plantflow.cli

import spock.lang.Subject
import spock.lang.Unroll

/**
 * Behavioural spec for {@code run --trace} (ticket #70). Drives the primary
 * test seam {@code PlantFlowCli.execute(args, out, err)}: in text mode every
 * Firing is printed in execution order with the Transition name and the
 * consumed/produced Tokens; in {@code --json} mode the run document gains a
 * {@code firings} list of {@code {transition, consumed, produced}} records.
 */
@Subject(PlantFlowCli)
class PlantFlowCliRunTraceSpec extends CliSpecSupport {

    // --- text mode ------------------------------------------------------------------

    def 'run --trace prints each Firing in execution order with Transition and Tokens in text mode'() {
        when:
        int exitCode = runPuml('run', 'sequential.puml', SEQUENTIAL_PUML, '--trace')

        then:
        exitCode == 0
        stderr().isEmpty()
        def lines = stdout().readLines()
        lines[0] == 'Firings:'
        lines.findAll { String line -> line ==~ /  \[\d+] .+/ } == ['  [1] Hello world', '  [2] groovy goodness']
        and: 'each Firing lists its consumed and produced Tokens'
        lines.count { String line -> line == '      consumed:' } == 2
        lines.count { String line -> line == '      produced:' } == 2
        and: 'the produced Token of one Firing is the consumed Token of the next; the last one is the End Token'
        def tokenIds = lines.findAll { String line -> line.contains('- id:') }
            .collect { String line -> line.replaceAll(/.*- id: /, '') }
        tokenIds.size() == 5
        tokenIds[1] == tokenIds[2]
        tokenIds[3] == tokenIds[4]
        and: 'the trace is followed by the usual result output'
        lines.contains('End Place Token(s):')
        lines.contains('Execution Context:')
        lines.contains('  greeting: Hello world')
    }

    def 'run --trace prints the timestamp and payload line for every traced Token in text mode'() {
        when:
        int exitCode = runPuml('run', 'sequential.puml', SEQUENTIAL_PUML, '--trace')

        then:
        exitCode == 0
        def lines = stdout().readLines()
        and: 'the two Firings list 4 Tokens in total, each with its own timestamp and payload line'
        lines.count { String line -> line.startsWith('          timestamp: ') } == 4
        lines.count { String line -> line ==~ /          timestamp: \d{4}-\d{2}-\d{2}T.+/ } == 4
        lines.count { String line -> line.startsWith('          payload: ') } == 4
    }

    // --- --json mode ------------------------------------------------------------------

    def 'run --json --trace adds the firings list in execution order to the run document'() {
        when:
        int exitCode = runPuml('run', 'sequential.puml', SEQUENTIAL_PUML, '--json', '--trace')

        then:
        exitCode == 0
        stderr().isEmpty()
        def doc = parsedStdout()
        doc.keySet() == ['endTokens', 'context', 'firings'] as Set
        doc.firings.size() == 2
        doc.firings*.transition == ['Hello world', 'groovy goodness']
        doc.firings[0].consumed.size() == 1
        doc.firings[0].produced.size() == 1
        doc.firings[0].consumed[0].payload == [:]
        doc.firings[0].produced[0].id
        and: 'the token flows from firing to firing and ends in the End Place Token'
        doc.firings[0].produced[0].id == doc.firings[1].consumed[0].id
        doc.firings[1].produced[0].id == doc.endTokens[0].id
        doc.context == [greeting: 'Hello world']
    }

    @Unroll
    def 'run without --trace prints no firing output (json: #json)'() {
        when:
        int exitCode = runPuml('run', 'sequential.puml', SEQUENTIAL_PUML, *jsonArgs(json))

        then:
        exitCode == 0
        assertDual(json,
            { assert parsedStdout().keySet() == ['endTokens', 'context'] as Set },
            { assert !stdout().contains('Firings') })

        where:
        json << [false, true]
    }

    // --- the actually-taken path --------------------------------------------------------

    def 'run --json --trace on a conditional diagram shows the branch whose guard held'() {
        when: 'approved? holds, so the yes branch is taken'
        int exitCode = runPuml('run', 'conditional.puml', CONDITIONAL_PUML, '--json', '--trace')

        then:
        exitCode == 0
        def doc = parsedStdout()
        def transitions = doc.firings*.transition
        transitions.contains('T_if_1_yes')
        transitions.contains('approve')
        !transitions.contains('T_if_1_no')
        !transitions.contains('reject')
        doc.context.decision == 'approved'
    }

    def 'run --json --trace on a conditional diagram shows the else branch when the guard fails'() {
        when: 'no --token, so has seed? is false and the no branch is taken'
        int exitCode = runPuml('run', 'seed.puml',
            '@startuml\nstart\nif (has seed?) then (yes)\n  :record seed;\nelse (no)\n  :reject;\nendif\nend\n@enduml',
            '--json', '--trace')

        then:
        exitCode == 0
        def doc = parsedStdout()
        def transitions = doc.firings*.transition
        transitions.contains('T_if_1_no')
        transitions.contains('reject')
        !transitions.contains('T_if_1_yes')
        !transitions.contains('record seed')
        doc.context.decision == 'rejected'
    }

    def 'run --json --trace on a fork/join diagram shows both branches and the join consuming both Tokens'() {
        when:
        int exitCode = runPuml('run', 'forkjoin.puml', FORK_JOIN_PUML, '--json', '--trace')

        then:
        exitCode == 0
        def doc = parsedStdout()
        def firings = doc.firings
        def transitions = firings*.transition
        and: 'the fork fired, both branch actions fired, and the join merged them'
        transitions.contains('T_fork_1')
        transitions.contains('branch a')
        transitions.contains('branch b')
        transitions.contains('T_fork_1_join')
        transitions.contains('after join')
        and: 'the fork produced one Token per branch, the join consumed both branch Tokens'
        def fork = firings.find { Map f -> f.transition == 'T_fork_1' }
        fork.produced.size() == 2
        def join = firings.find { Map f -> f.transition == 'T_fork_1_join' }
        join.consumed.size() == 2
        join.produced.size() == 1
        and: 'the join output is what flows on to the End Place Token'
        doc.endTokens.size() == 1
        doc.firings.last().produced[0].id == doc.endTokens[0].id
    }

    // --- empty consumed/produced (detach) -------------------------------------------------

    private static final String DETACH_PUML = '@startuml\nstart\nrepeat\n  :iterate;\nrepeat while (more?) is (yes)\n-[hidden]->\ndetach\nend\n@enduml'

    def 'run --trace on a detach loop prints (none) for the produced Tokens of the detach Firing'() {
        when: 'more? is false, so the unguarded detach Transition fires instead of the loop-back'
        int exitCode = runPuml('run', 'detach.puml', DETACH_PUML, '--trace')

        then:
        exitCode == 0
        stderr().isEmpty()
        def lines = stdout().readLines()
        lines[0] == 'Firings:'
        and: 'the detach Firing consumed the loop Token but produced none'
        lines.count { String line -> line ==~ /  \[\d+] .+/ } == 4
        lines.findAll { String line -> line ==~ /  \[\d+] .+/ }.last() == '  [4] T_repeat_1_detach'
        lines.count { String line -> line == '      produced: (none)' } == 1
        and: 'the run ends with no End Place Token'
        lines.contains('End Place Token(s):')
        lines.contains('  (none)')
    }

    def 'run --json --trace on a detach loop records the detach Firing with an empty produced list'() {
        when:
        int exitCode = runPuml('run', 'detach.puml', DETACH_PUML, '--json', '--trace')

        then:
        exitCode == 0
        def doc = parsedStdout()
        def detach = doc.firings.last()
        detach.transition == 'T_repeat_1_detach'
        detach.consumed.size() == 1
        detach.produced == []
        doc.endTokens == []
    }

    // --- option applicability ------------------------------------------------------------

    @Unroll
    def 'run-only option --trace given to #subcommand exits 2'() {
        given:
        File puml = writePuml('sequential.puml', SEQUENTIAL_PUML)

        when:
        int exitCode = runCli(subcommand, puml.path, '--trace')

        then:
        assertUsageError(exitCode, "Option '--trace' is not applicable to subcommand '${subcommand}'")

        where:
        subcommand << ['validate', 'inspect']
    }
}
