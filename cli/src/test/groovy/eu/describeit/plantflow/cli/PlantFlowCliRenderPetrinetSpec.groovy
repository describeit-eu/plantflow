package eu.describeit.plantflow.cli

import eu.describeit.plantflow.DiagramValidator
import eu.describeit.plantflow.Marshaller
import eu.describeit.plantflow.cli.render.RenderEnvelope
import eu.describeit.plantflow.cli.render.RenderSpecSupport
import spock.lang.Subject
import spock.lang.Unroll

/**
 * Behavioural spec for {@code render --kind petrinet <file.puml>} (ticket #93, spec #90,
 * ADR-0014; ticket #100 for the dual {@code --json} envelope mirroring the per-artifact endpoints):
 * drives the primary test seam {@code PlantFlowCli.execute(args, out, err)} with
 * the shared diagram fixtures in a temp directory. The petrinet kind parses and compiles
 * the file through the Activity Diagram Parser facade (invalid diagram or unreadable file
 * exit 1, reported exactly like validate/inspect), generates the net's PlantUML source with
 * the generator from #92, and renders it through the Petri Net Renderer under the enforced
 * {@code SANDBOX} profile — the resolved incantation renders through PlantUML's bundled
 * Smetana engine, so no external Graphviz {@code dot} binary is needed and the SVG is never
 * the suppressed DOT image.
 */
@Subject([PlantFlowCli, CliDefinition, RenderCommand])
class PlantFlowCliRenderPetrinetSpec extends RenderSpecSupport {

    // --- success: the net's SVG on stdout, exit 0, with the Place and Transition labels -----

    @Unroll
    def 'render --kind petrinet on #fixture exits 0 and the SVG contains the Place and Transition labels'() {
        when:
        int exitCode = runPuml('render', 'diagram.puml', content, '--kind', 'petrinet')

        then:
        assertSvgSuccess(exitCode, *labels)
        !stdout().contains('suppressed')

        where:
        fixture       | content           | labels
        'sequential'  | SEQUENTIAL_PUML   | ['start', 'P_1', 'end', 'Hello world', 'groovy goodness']
        'conditional' | CONDITIONAL_PUML  | ['start', 'end', 'P_if_1_decision', 'T_if_1_yes', 'approve', 'reject']
        'fork/join'   | FORK_JOIN_PUML    | ['start', 'end', 'branch a', 'branch b', 'after join', 'P_fork_1_join']
        'repeat'      | REPEAT_PUML       | ['start', 'end', 'iterate', 'done', 'P_repeat_1']
        'switch'      | SWITCH_PUML       | ['start', 'end', 'quick', 'thorough', 'P_switch_1_decision']
    }

    @Unroll
    def 'render --kind petrinet prints the net SVG on stdout in text mode and the dual envelope in --json mode, where --kind does not select the rendered kinds (json: #json)'() {
        when:
        int exitCode = runPuml('render', 'diagram.puml', SEQUENTIAL_PUML, '--kind', 'petrinet', *jsonArgs(json))

        then:
        assertRenderSuccess(json, exitCode, 'Hello world', 'groovy goodness', 'start', 'end')
        if (json) {
            Map doc = parsedStdout()
            assert dualSvg(doc, RenderEnvelope.KEY_DIAGRAM).contains('Hello world')
            assert dualSvg(doc, RenderEnvelope.KEY_PETRINET).contains('P_1')
        }

        where:
        json << [false, true]
    }

    def 'repeated renders of the same diagram produce the same SVG'() {
        when:
        int firstExit = runPuml('render', 'diagram.puml', SEQUENTIAL_PUML, '--kind', 'petrinet')
        String firstOut = stdout()
        resetBuffers()
        int secondExit = runPuml('render', 'diagram.puml', SEQUENTIAL_PUML, '--kind', 'petrinet')

        then:
        assertSvgSuccess(firstExit, 'Hello world')
        assertSvgSuccess(secondExit, 'Hello world')
        stdout() == firstOut
    }

    // --- invalid diagram / unreadable file: exit 1, exactly like validate/inspect ---------

    @Unroll
    def 'an invalid Activity Diagram exits 1: the report inspect prints in text mode, the dual envelope with a petrinet error (line null) in --json mode (json: #json)'() {
        given:
        File puml = writePuml('invalid.puml', INVALID_PUML)

        when: 'render --kind petrinet on the invalid diagram, in the given mode'
        int renderExit = runCli('render', puml.path, '--kind', 'petrinet', *jsonArgs(json))
        String renderErr = stderr()
        String renderOut = stdout()

        then: 'text mode: the parser error is reported exactly like validate/inspect, not as an error envelope; --json mode: the dual envelope carries it as a petrinet error with line null'
        assertFailureOutput(json, renderExit,
            { Map doc = assertJsonDualDocument(renderExit)
              Map petrinetError = dualError(doc, RenderEnvelope.KEY_PETRINET)
              assert petrinetError.line == null
              assert petrinetError.message == DiagramValidator.ERR_MUST_CONTAIN_END
              dualSvg(doc, RenderEnvelope.KEY_DIAGRAM)
              assert renderErr.isEmpty() },
            { assert renderErr == "Validation error: ${DiagramValidator.ERR_MUST_CONTAIN_END}\n"
              assert renderOut.isEmpty() })

        when: 'inspect runs on the same file'
        resetBuffers()
        int inspectExit = runCli('inspect', puml.path)

        then: 'the exit code matches inspect'
        renderExit == inspectExit

        where:
        json << [false, true]
    }

    @Unroll
    def 'a missing file exits 1 with the same unreadable-file report as validate (json: #json)'() {
        expect:
        assertRenderMissingFileReport(json, '--kind', 'petrinet')

        where:
        json << [false, true]
    }

    // --- usage errors (exit 2) --------------------------------------------------------------

    def 'an unknown --kind value exits 2 and prints usage'() {
        expect:
        assertUnknownKindUsageError('graphviz')
    }

    // --- the enforced SANDBOX profile also covers the generated source (ticket #93) ---------

    def 'petrinet rendering succeeds under an active permissive profile because the renderer enforces SANDBOX itself'() {
        given: 'a permissive profile installed, as a PLANTUML_SECURITY_PROFILE env var would set'
        installPermissiveProfile()

        when:
        int exitCode = runPuml('render', 'diagram.puml', SEQUENTIAL_PUML, '--kind', 'petrinet')

        then:
        assertSandboxedRenderSuccess(exitCode, 'Hello world', 'groovy goodness', 'start', 'end')
        !stdout().contains('suppressed')
    }
}
