package eu.describeit.plantflow.cli

import eu.describeit.plantflow.DiagramValidator
import eu.describeit.plantflow.cli.render.RenderSpecSupport
import net.sourceforge.plantuml.security.SecurityProfile
import net.sourceforge.plantuml.security.SecurityUtils
import spock.lang.Subject
import spock.lang.Unroll

/**
 * Behavioural spec for {@code render --kind petrinet <file.puml>} (ticket #93, spec #90,
 * ADR-0014): drives the primary test seam {@code PlantFlowCli.execute(args, out, err)} with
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
    def 'render --kind petrinet accepts the global --json option and prints the SVG (json: #json)'() {
        when:
        int exitCode = runPuml('render', 'diagram.puml', SEQUENTIAL_PUML, '--kind', 'petrinet', *jsonArgs(json))

        then: 'the render-specific JSON envelope is a later ticket; the SVG goes to stdout as-is'
        assertSvgSuccess(exitCode, 'Hello world', 'groovy goodness')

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

    def 'an invalid Activity Diagram exits 1 with exactly the report inspect prints'() {
        given:
        File puml = writePuml('invalid.puml', INVALID_PUML)

        when:
        int renderExit = runCli('render', puml.path, '--kind', 'petrinet')
        String renderErr = stderr()
        resetBuffers()
        int inspectExit = runCli('inspect', puml.path)

        then:
        renderExit == inspectExit
        renderExit == 1
        renderErr == stderr()
        renderErr == "Validation error: ${DiagramValidator.ERR_MUST_CONTAIN_END}\n"
        stdout().isEmpty()
    }

    @Unroll
    def 'a missing file exits 1 with the same unreadable-file report as validate (json: #json)'() {
        given:
        String missing = tempDir.resolve('no-such-file.puml').toString()

        when:
        int exitCode = runCli('render', missing, '--kind', 'petrinet', *jsonArgs(json))

        then:
        assertUnreadableFileReport(json, exitCode, missing)

        where:
        json << [false, true]
    }

    // --- usage errors (exit 2) --------------------------------------------------------------

    def 'an unknown --kind value exits 2 and prints usage'() {
        when:
        int exitCode = runPuml('render', 'valid.puml', SEQUENTIAL_PUML, '--kind', 'graphviz')

        then:
        assertUsageError(exitCode, "Unknown --kind value: 'graphviz'")
    }

    // --- the enforced SANDBOX profile also covers the generated source (ticket #93) ---------

    def 'petrinet rendering succeeds under an active permissive profile because the renderer enforces SANDBOX itself'() {
        given: 'a permissive profile installed, as a PLANTUML_SECURITY_PROFILE env var would set'
        installPermissiveProfile()

        when:
        int exitCode = runPuml('render', 'diagram.puml', SEQUENTIAL_PUML, '--kind', 'petrinet')

        then:
        assertSvgSuccess(exitCode, 'Hello world', 'groovy goodness', 'start', 'end')
        !stdout().contains('suppressed')
        SecurityUtils.getSecurityProfile() == SecurityProfile.SANDBOX
    }
}
