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
        int plantumlExit = new RenderCommand().run(writePuml('valid.puml', SEQUENTIAL_PUML), RenderCommand.KIND_PLANTUML, false, outStream(), errStream())
        String plantumlOut = stdout()
        resetBuffers()
        int petrinetExit = new RenderCommand().run(writePuml('valid.puml', SEQUENTIAL_PUML), RenderCommand.KIND_PETRINET, false, outStream(), errStream())

        then:
        assertSvgSuccess(plantumlExit, 'Hello world')
        plantumlOut != stdout()
        assertSvgSuccess(petrinetExit, 'Hello world', 'groovy goodness', 'start', 'end')
    }

    def 'a renderer that throws exits 1 with a render error on stderr and no SVG on stdout'() {
        given:
        PlantUmlRenderer throwing = Stub(PlantUmlRenderer) {
            render(_) >> { throw new IllegalStateException('boom') }
        }

        when:
        int exitCode = new RenderCommand(throwing, Stub(PetriNetRenderer)).run(writePuml('valid.puml', SEQUENTIAL_PUML), RenderCommand.KIND_PLANTUML, false, outStream(), errStream())

        then:
        assertRenderFailure(exitCode, 'Render error', 'boom')
    }

    def 'a renderer that throws a message-less exception exits 1 and reports the exception class name'() {
        given:
        PlantUmlRenderer throwing = Stub(PlantUmlRenderer) {
            render(_) >> { throw new IllegalStateException() }
        }

        when:
        int exitCode = new RenderCommand(throwing, Stub(PetriNetRenderer)).run(writePuml('valid.puml', SEQUENTIAL_PUML), RenderCommand.KIND_PLANTUML, false, outStream(), errStream())

        then:
        exitCode == 1
        stderr() == 'Render error: Rendering failed: IllegalStateException\n'
        stdout().isEmpty()
    }

    def 'a file that claims to be readable but cannot be read exits 1 with the I/O error message'() {
        given: 'a File that claims to be readable but whose path does not exist'
        File broken = stubFile(tempDir.resolve('gone.puml').toString(), true, true)

        when:
        int exitCode = new RenderCommand().run(broken, RenderCommand.KIND_PLANTUML, false, outStream(), errStream())

        then:
        assertRenderFailure(exitCode, 'Render error', 'No such file or directory')
    }

    @Unroll
    def 'an unreadable file exits 1 with the standard unreadable-file report (kind: #kind, json: #json)'() {
        given:
        File unreadable = stubFile(tempDir.resolve('secret.puml').toString(), true, false)

        when:
        int exitCode = new RenderCommand().run(unreadable, kind, json, outStream(), errStream())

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
        int exitCode = new RenderCommand(Stub(PlantUmlRenderer), petriNet).run(writePuml('valid.puml', SEQUENTIAL_PUML), RenderCommand.KIND_PETRINET, false, outStream(), errStream())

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
        int exitCode = new RenderCommand(Stub(PlantUmlRenderer), petriNet).run(writePuml('valid.puml', SEQUENTIAL_PUML), RenderCommand.KIND_PETRINET, false, outStream(), errStream())

        then:
        assertRenderFailure(exitCode, 'Render error on line 12: Syntax Error?')
    }

    def 'a PetriNetRenderer that throws exits 1 with a render error on stderr and no SVG on stdout'() {
        given:
        PetriNetRenderer throwing = Stub(PetriNetRenderer) {
            render(_) >> { throw new IllegalStateException('boom') }
        }

        when:
        int exitCode = new RenderCommand(Stub(PlantUmlRenderer), throwing).run(writePuml('valid.puml', SEQUENTIAL_PUML), RenderCommand.KIND_PETRINET, false, outStream(), errStream())

        then:
        assertRenderFailure(exitCode, 'Render error', 'boom')
    }

    def 'a PetriNetRenderer that throws a message-less exception exits 1 and reports the exception class name'() {
        given:
        PetriNetRenderer throwing = Stub(PetriNetRenderer) {
            render(_) >> { throw new IllegalStateException() }
        }

        when:
        int exitCode = new RenderCommand(Stub(PlantUmlRenderer), throwing).run(writePuml('valid.puml', SEQUENTIAL_PUML), RenderCommand.KIND_PETRINET, false, outStream(), errStream())

        then:
        exitCode == 1
        stderr() == 'Render error: Rendering failed: IllegalStateException\n'
        stdout().isEmpty()
    }

    def 'the petrinet kind on an invalid diagram exits 1 with the same validation report as inspect'() {
        when:
        int exitCode = new RenderCommand().run(writePuml('invalid.puml', INVALID_PUML), RenderCommand.KIND_PETRINET, false, outStream(), errStream())

        then:
        exitCode == 1
        stderr() == "Validation error: ${DiagramValidator.ERR_MUST_CONTAIN_END}\n"
        stdout().isEmpty()
    }

    def 'the petrinet kind on a file that claims to be readable but cannot be parsed exits 1 with the I/O error as a validation report'() {
        given: 'a File that claims to be readable but whose path does not exist, so the parser hits an IOException'
        File broken = stubFile(tempDir.resolve('gone.puml').toString(), true, true)

        when:
        int exitCode = new RenderCommand().run(broken, RenderCommand.KIND_PETRINET, false, outStream(), errStream())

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
        int exitCode = new RenderCommand().run(writePuml('valid.puml', SEQUENTIAL_PUML), kind, false, outStream(), errStream())

        then:
        exitCode == PlantFlowCli.EXIT_USAGE
        stderr().contains("error: Unknown --kind value: '${kind}'")
        stdout().isEmpty()

        where:
        kind << ['dot', null]
    }
}
