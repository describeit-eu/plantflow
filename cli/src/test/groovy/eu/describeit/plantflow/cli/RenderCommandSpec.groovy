package eu.describeit.plantflow.cli

import eu.describeit.plantflow.DiagramValidator
import eu.describeit.plantflow.cli.render.PetriNetRenderer
import eu.describeit.plantflow.cli.render.PlantUmlRenderer
import eu.describeit.plantflow.cli.render.RenderOutcome
import eu.describeit.plantflow.engine.PetriNetStructure
import spock.lang.Subject
import spock.lang.Unroll

/**
 * Unit spec for the {@code render <file.puml>} subcommand (ticket #91 for the plantuml
 * kind, ticket #93 for the petrinet kind; spec #90): the injectable renderer seams (a
 * throwing renderer is reported as a render error, never a crash), the read-time I/O
 * failure, the unreadable-file report, the invalid-diagram report of the petrinet kind
 * (exactly like validate/inspect), the unknown-kind usage error, and the default
 * constructor wiring the real renderers.
 */
@Subject(RenderCommand)
class RenderCommandSpec extends CliSpecSupport {

    def 'the default constructor renders both kinds with the real renderers'() {
        when:
        int plantumlExit = runDefaultRender(RenderCommand.KIND_PLANTUML)
        String plantumlOut = stdout()
        resetBuffers()
        int petrinetExit = runDefaultRender(RenderCommand.KIND_PETRINET)

        then:
        assertSvgSuccess(plantumlExit, 'Hello world')
        plantumlOut != stdout()
        assertSvgSuccess(petrinetExit, 'Hello world', 'groovy goodness', 'start', 'end')
    }

    @Unroll
    def 'a throwing #kind renderer exits 1 with a render error on stderr and no SVG on stdout (message: #message)'() {
        when:
        int exitCode = runRenderWithThrowingRenderer(kind, message)

        then:
        if (message != null) {
            assertRenderFailure(exitCode, 'Render error', message)
        } else {
            assert exitCode == PlantFlowCli.EXIT_FAILURE
            assert stderr() == 'Render error: Rendering failed: IllegalStateException\n'
            assert stdout().isEmpty()
        }

        where:
        kind                        | message
        RenderCommand.KIND_PLANTUML | 'boom'
        RenderCommand.KIND_PLANTUML | null
        RenderCommand.KIND_PETRINET | 'boom'
        RenderCommand.KIND_PETRINET | null
    }

    def 'a file that claims to be readable but cannot be read exits 1 with the I/O error message'() {
        given: 'a File that claims to be readable but whose path does not exist'
        File broken = stubFile(tempDir.resolve('gone.puml').toString(), true, true)

        when:
        int exitCode = runDefaultRender(RenderCommand.KIND_PLANTUML, false, broken)

        then:
        assertRenderFailure(exitCode, 'Render error', 'No such file or directory')
    }

    @Unroll
    def 'an unreadable file exits 1 with the standard unreadable-file report (kind: #kind, json: #json)'() {
        given:
        File unreadable = stubFile(tempDir.resolve('secret.puml').toString(), true, false)

        when:
        int exitCode = runDefaultRender(kind, json, unreadable)

        then:
        assertUnreadableFileReport(json, exitCode, unreadable.path)

        where:
        kind                          | json
        RenderCommand.KIND_PLANTUML   | false
        RenderCommand.KIND_PLANTUML   | true
        RenderCommand.KIND_PETRINET   | false
        RenderCommand.KIND_PETRINET   | true
    }

    // --- the petrinet kind (ticket #93) ---------------------------------------------------

    def 'the petrinet kind renders the compiled net through the PetriNetRenderer: the SVG on stdout, exit 0'() {
        given:
        PetriNetRenderer petriNet = Mock(PetriNetRenderer)

        when:
        int exitCode = runRender(RenderCommand.KIND_PETRINET, Stub(PlantUmlRenderer), petriNet)

        then:
        1 * petriNet.render({ PetriNetStructure net -> net.places*.label == ['start', 'P_1', 'end'] }) >> RenderOutcome.success('<svg>the net</svg>')
        exitCode == 0
        stderr().isEmpty()
        stdout() == '<svg>the net</svg>\n'
    }

    def 'the petrinet kind reports a render-outcome error with line and message on stderr, exit 1, no SVG'() {
        given:
        PetriNetRenderer petriNet = Stub(PetriNetRenderer) {
            render(_) >> RenderOutcome.error(12, 'Syntax Error?')
        }

        when:
        int exitCode = runRender(RenderCommand.KIND_PETRINET, Stub(PlantUmlRenderer), petriNet)

        then:
        assertRenderFailure(exitCode, 'Render error on line 12: Syntax Error?')
    }

    def 'the petrinet kind on an invalid diagram exits 1 with the same validation report as inspect'() {
        when:
        int exitCode = runDefaultRender(RenderCommand.KIND_PETRINET, false, writePuml('invalid.puml', INVALID_PUML))

        then:
        exitCode == 1
        stderr() == "Validation error: ${DiagramValidator.ERR_MUST_CONTAIN_END}\n"
        stdout().isEmpty()
    }

    def 'the petrinet kind on a file that claims to be readable but cannot be parsed exits 1 with the I/O error as a validation report'() {
        given: 'a File that claims to be readable but whose path does not exist, so the parser hits an IOException'
        File broken = stubFile(tempDir.resolve('gone.puml').toString(), true, true)

        when:
        int exitCode = runDefaultRender(RenderCommand.KIND_PETRINET, false, broken)

        then:
        exitCode == 1
        stderr().startsWith('Validation error: ')
        stderr().contains('No such file or directory')
        stdout().isEmpty()
    }

    // --- the unknown kind (usage error, exit 2) --------------------------------------------

    @Unroll
    def 'an unknown kind exits 2 with a usage report (kind: #kind)'() {
        when:
        int exitCode = runDefaultRender(kind)

        then:
        exitCode == PlantFlowCli.EXIT_USAGE
        stderr().contains("error: Unknown --kind value: '${kind}'")
        stdout().isEmpty()

        where:
        kind << ['dot', null]
    }

    // --- helpers ---------------------------------------------------------------------------

    /** Runs the default-constructed RenderCommand (the real renderers) on a fresh SEQUENTIAL_PUML file, or on {@code puml} when given. */
    private int runDefaultRender(String kind, boolean json = false, File puml = null) {
        File file = puml != null ? puml : writePuml('valid.puml', SEQUENTIAL_PUML)
        return new RenderCommand().run(file, kind, json, outStream(), errStream())
    }

    /** Runs a RenderCommand with the given injected renderers on a fresh SEQUENTIAL_PUML file, plus {@code --json} when {@code json}. */
    private int runRender(String kind, PlantUmlRenderer plantUmlRenderer, PetriNetRenderer petriNetRenderer, boolean json = false) {
        return new RenderCommand(plantUmlRenderer, petriNetRenderer).run(writePuml('valid.puml', SEQUENTIAL_PUML), kind, json, outStream(), errStream())
    }

    /** Runs render with the seam renderer of {@code kind} replaced by one that throws an {@link IllegalStateException} with {@code message}. */
    private int runRenderWithThrowingRenderer(String kind, String message) {
        if (kind == RenderCommand.KIND_PETRINET) {
            PetriNetRenderer throwing = Stub(PetriNetRenderer) { render(_) >> { throw failure(message) } }
            return runRender(kind, Stub(PlantUmlRenderer), throwing)
        }
        PlantUmlRenderer throwing = Stub(PlantUmlRenderer) { render(_) >> { throw failure(message) } }
        return runRender(kind, throwing, Stub(PetriNetRenderer))
    }

    /** The IllegalStateException a throwing renderer stub raises: message-less when {@code message} is null. */
    private static IllegalStateException failure(String message) {
        return message == null ? new IllegalStateException() : new IllegalStateException(message)
    }
}
