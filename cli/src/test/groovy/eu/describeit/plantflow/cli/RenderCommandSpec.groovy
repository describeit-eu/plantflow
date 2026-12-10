package eu.describeit.plantflow.cli

import eu.describeit.plantflow.DiagramValidator
import eu.describeit.plantflow.cli.render.PetriNetRenderer
import eu.describeit.plantflow.cli.render.PlantUmlExplainer
import eu.describeit.plantflow.cli.render.PlantUmlRenderer
import eu.describeit.plantflow.cli.render.RenderEnvelope
import eu.describeit.plantflow.cli.render.RenderOutcome
import eu.describeit.plantflow.engine.PetriNetStructure
import spock.lang.Subject
import spock.lang.Unroll

/**
 * Unit spec for the {@code render <file.puml>} subcommand (ticket #91 for the plantuml
 * kind, ticket #93 for the petrinet kind, ticket #94 for the {@code --json} envelope
 * mirroring the per-artifact endpoints; spec #90): the injectable renderer seams (a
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
    def 'a throwing #kind renderer exits 1 with a render error on stderr in text mode, or the dual envelope with that artifact\'s error and the other artifact\'s SVG in --json mode (message: #message, json: #json)'() {
        when:
        int exitCode = runRenderWithThrowingRenderer(kind, message, json)

        then: 'text mode: the render error on stderr, no SVG on stdout; --json mode: the dual envelope on stdout'
        String expectedMessage = "Rendering failed: ${message ?: 'IllegalStateException'}"
        Map<String, String> envelopeKeys = [(RenderCommand.KIND_PLANTUML): RenderEnvelope.KEY_DIAGRAM, (RenderCommand.KIND_PETRINET): RenderEnvelope.KEY_PETRINET]
        String throwingKey = envelopeKeys[kind]
        String otherKey = envelopeKeys.find { String k, String v -> k != kind }.value
        assertDual(json,
            { Map doc = assertJsonDualDocument(exitCode)
              Map error = dualError(doc, throwingKey)
              assert error.line == null
              assert error.message == expectedMessage
              assert dualSvg(doc, otherKey) == '<svg>ok</svg>' },
            { assertRenderFailure(exitCode, "Render error: ${expectedMessage}") })

        where:
        kind                        | message | json
        RenderCommand.KIND_PLANTUML | 'boom'  | false
        RenderCommand.KIND_PLANTUML | 'boom'  | true
        RenderCommand.KIND_PLANTUML | null    | false
        RenderCommand.KIND_PLANTUML | null    | true
        RenderCommand.KIND_PETRINET | 'boom'  | false
        RenderCommand.KIND_PETRINET | 'boom'  | true
        RenderCommand.KIND_PETRINET | null    | false
        RenderCommand.KIND_PETRINET | null    | true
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

    @Unroll
    def 'the petrinet kind renders the compiled net through the PetriNetRenderer: the SVG on stdout, exit 0 (json: #json)'() {
        given:
        PetriNetRenderer petriNet = Mock(PetriNetRenderer)

        when: 'text mode honors the single kind; --json mode always renders both kinds'
        int exitCode = runRender(RenderCommand.KIND_PETRINET, Stub(PlantUmlRenderer) { render(_) >> RenderOutcome.success('<svg>raw</svg>') }, petriNet, json)

        then:
        1 * petriNet.render({ PetriNetStructure net -> net.places*.label == ['start', 'P_1', 'end'] }) >> RenderOutcome.success('<svg>the net</svg>')
        assertDual(json,
            { Map doc = assertJsonDualSuccess(exitCode)
              assert dualSvg(doc, RenderEnvelope.KEY_DIAGRAM) == '<svg>raw</svg>'
              assert dualSvg(doc, RenderEnvelope.KEY_PETRINET) == '<svg>the net</svg>' },
            { assertRenderSuccessExact(false, exitCode, '<svg>the net</svg>') })

        where:
        json << [false, true]
    }

    @Unroll
    def 'the petrinet kind reports a render-outcome error as that artifact\'s envelope in the dual --json document (json: #json)'() {
        given:
        PetriNetRenderer petriNet = Stub(PetriNetRenderer) {
            render(_) >> RenderOutcome.error(12, 'Syntax Error?')
        }

        when:
        int exitCode = runRender(RenderCommand.KIND_PETRINET, Stub(PlantUmlRenderer) { render(_) >> RenderOutcome.success('<svg>raw</svg>') }, petriNet, json)

        then:
        assertDual(json,
            { Map doc = assertJsonDualDocument(exitCode)
              Map error = dualError(doc, RenderEnvelope.KEY_PETRINET)
              assert error.line == 12
              assert error.message == 'Syntax Error?'
              assert dualSvg(doc, RenderEnvelope.KEY_DIAGRAM) == '<svg>raw</svg>' },
            { assertRenderFailure(exitCode, 'Render error on line 12: Syntax Error?') })

        where:
        json << [false, true]
    }

    @Unroll
    def 'the plantuml kind emits the stubbed render outcome as the diagram envelope of the dual diagram/petrinet document in --json mode (json: #json)'() {
        given:
        PlantUmlRenderer plantUml = Stub(PlantUmlRenderer) {
            render(_) >> RenderOutcome.success('<svg>raw</svg>')
        }

        when:
        int exitCode = runRender(RenderCommand.KIND_PLANTUML, plantUml, Stub(PetriNetRenderer) { render(_) >> RenderOutcome.success('<svg>net</svg>') }, json)

        then:
        assertDual(json,
            { Map doc = assertJsonDualSuccess(exitCode)
              assert dualSvg(doc, RenderEnvelope.KEY_DIAGRAM) == '<svg>raw</svg>'
              assert dualSvg(doc, RenderEnvelope.KEY_PETRINET) == '<svg>net</svg>' },
            { assertRenderSuccessExact(false, exitCode, '<svg>raw</svg>') })

        where:
        json << [false, true]
    }

    def 'the petrinet kind on an invalid diagram exits 1 with the same validation report as inspect'() {
        when:
        int exitCode = runDefaultRender(RenderCommand.KIND_PETRINET, false, writePuml('invalid.puml', INVALID_PUML))

        then:
        exitCode == 1
        stderr() == "Validation error: ${DiagramValidator.ERR_MUST_CONTAIN_END}\n"
        stdout().isEmpty()
    }

    def 'in --json mode an invalid diagram exits 1 with the dual envelope: the plantuml SVG plus a petrinet error with line null and the parser message'() {
        when:
        int exitCode = runDefaultRender(RenderCommand.KIND_PETRINET, true, writePuml('invalid.puml', INVALID_PUML))

        then:
        Map doc = assertJsonDualDocument(exitCode)
        dualSvg(doc, RenderEnvelope.KEY_DIAGRAM)
        Map petrinetError = dualError(doc, RenderEnvelope.KEY_PETRINET)
        petrinetError.line == null
        petrinetError.message == DiagramValidator.ERR_MUST_CONTAIN_END
    }

    def 'in --json mode a file that claims to be readable but cannot be read exits 1 with the existing shared error report, not a dual envelope'() {
        given: 'a File that claims to be readable but whose path does not exist'
        File broken = stubFile(tempDir.resolve('gone.puml').toString(), true, true)

        when:
        int exitCode = runDefaultRender(RenderCommand.KIND_PLANTUML, true, broken)

        then:
        exitCode == 1
        assert parsedStdout().keySet() == ['error'] as Set
        (parsedStdout().error as String).contains('No such file or directory')
        stderr().isEmpty()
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

    // --- ticket #107 / spec #104: the explanation third property of the --json document ----

    def 'in --json mode a success prints the triple-property document with the explanation array as the last key, from the injected explainer on the file source'() {
        given: 'stubbed renderers that succeed and a mock explainer'
        PlantUmlExplainer explainer = Mock(PlantUmlExplainer)

        when:
        int exitCode = runRenderWithExplainer(RenderCommand.KIND_PLANTUML,
                Stub(PlantUmlRenderer) { render(_) >> RenderOutcome.success('<svg>raw</svg>') },
                Stub(PetriNetRenderer) { render(_) >> RenderOutcome.success('<svg>net</svg>') },
                explainer, true)

        then: 'the explainer was called exactly once, with the file source'
        1 * explainer.explain(SEQUENTIAL_PUML) >> [[(PlantUmlExplainer.KEY_INPUT): ['@startuml'], (PlantUmlExplainer.KEY_EXPLAIN): 'starts the diagram', (PlantUmlExplainer.KEY_LINE_NUMBER): 1]]

        and: 'exit 0 with the triple-property document, explanation last'
        Map doc = assertJsonDualSuccess(exitCode)
        doc.keySet().toList() == [RenderEnvelope.KEY_DIAGRAM, RenderEnvelope.KEY_PETRINET, RenderEnvelope.KEY_EXPLANATION]
        dualSvg(doc, RenderEnvelope.KEY_DIAGRAM) == '<svg>raw</svg>'
        dualSvg(doc, RenderEnvelope.KEY_PETRINET) == '<svg>net</svg>'
        dualExplanation(doc) == [[(PlantUmlExplainer.KEY_INPUT): ['@startuml'], (PlantUmlExplainer.KEY_EXPLAIN): 'starts the diagram', (PlantUmlExplainer.KEY_LINE_NUMBER): 1]]
    }

    def 'in --json mode a render failure exits 1 with the per-artifact error envelope and the explanation still present (the explanation never affects the exit code)'() {
        given: 'a throwing plantuml renderer, a succeeding petrinet stub and a stubbed explainer'
        PlantUmlExplainer explainer = Stub(PlantUmlExplainer) {
            explain(_) >> [[(PlantUmlExplainer.KEY_INPUT): ['start'], (PlantUmlExplainer.KEY_EXPLAIN): 'starts the workflow', (PlantUmlExplainer.KEY_LINE_NUMBER): 2]]
        }

        when:
        int exitCode = runRenderWithExplainer(RenderCommand.KIND_PLANTUML,
                Stub(PlantUmlRenderer) { render(_) >> { throw new RuntimeException('boom') } },
                Stub(PetriNetRenderer) { render(_) >> RenderOutcome.success('<svg>net</svg>') },
                explainer, true)

        then:
        Map doc = assertJsonDualDocument(exitCode)
        Map error = dualError(doc, RenderEnvelope.KEY_DIAGRAM)
        error.line == null
        error.message == 'Rendering failed: boom'
        dualSvg(doc, RenderEnvelope.KEY_PETRINET) == '<svg>net</svg>'
        dualExplanation(doc).size() == 1
    }

    def 'in --json mode an invalid diagram exits 1 with the petrinet error (line null) and the explanation still present'() {
        when: 'the real explainer runs on the invalid file source'
        int exitCode = runDefaultRender(RenderCommand.KIND_PETRINET, true, writePuml('invalid.puml', INVALID_PUML))

        then:
        Map doc = assertJsonDualDocument(exitCode)
        dualSvg(doc, RenderEnvelope.KEY_DIAGRAM)
        Map petrinetError = dualError(doc, RenderEnvelope.KEY_PETRINET)
        petrinetError.line == null
        petrinetError.message == DiagramValidator.ERR_MUST_CONTAIN_END
        dualExplanation(doc) != null
    }

    def 'in --json mode an explain step that throws maps to explanation [] with the exit code still from the two artifact outcomes'() {
        given: 'both renderers succeed but the injected explainer throws'
        PlantUmlExplainer explainer = Stub(PlantUmlExplainer)
        explainer.explain(_) >> { throw new RuntimeException('explain boom') }

        when:
        int exitCode = runRenderWithExplainer(RenderCommand.KIND_PLANTUML,
                Stub(PlantUmlRenderer) { render(_) >> RenderOutcome.success('<svg>raw</svg>') },
                Stub(PetriNetRenderer) { render(_) >> RenderOutcome.success('<svg>net</svg>') },
                explainer, true)

        then: 'still exit 0 — the explanation never affects the exit code — with explanation == []'
        Map doc = assertJsonDualSuccess(exitCode)
        dualExplanation(doc) == []
    }

    def 'text mode has no explanation output: stdout is exactly the single-kind SVG'() {
        when:
        int exitCode = runRenderWithExplainer(RenderCommand.KIND_PLANTUML,
                Stub(PlantUmlRenderer) { render(_) >> RenderOutcome.success('<svg>raw</svg>') },
                Stub(PetriNetRenderer) { render(_) >> RenderOutcome.success('<svg>net</svg>') },
                Stub(PlantUmlExplainer), false)

        then:
        assertRenderSuccessExact(false, exitCode, '<svg>raw</svg>')
    }

    // --- the unknown kind (usage error, exit 2) --------------------------------------------

    @Unroll
    def 'an unknown kind exits 2 with a usage report even in --json mode, where --kind does not select the rendered kinds (kind: #kind, json: #json)'() {
        when:
        int exitCode = runDefaultRender(kind, json)

        then:
        exitCode == PlantFlowCli.EXIT_USAGE
        assertDual(json,
            { assert parsedStdout().keySet() == ['error'] as Set
              assert (parsedStdout().error as String).contains("Unknown --kind value: '${kind}'")
              assert stderr().isEmpty() },
            { assert stderr().contains("error: Unknown --kind value: '${kind}'")
              assert stdout().isEmpty() })

        where:
        kind << ['dot', null]
        json << [false, true]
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

    /** Runs a RenderCommand with the given injected renderers and explainer on a fresh SEQUENTIAL_PUML file, plus {@code --json} when {@code json} (ticket #107 seam). */
    private int runRenderWithExplainer(String kind, PlantUmlRenderer plantUmlRenderer, PetriNetRenderer petriNetRenderer, PlantUmlExplainer explainer, boolean json = false) {
        return new RenderCommand(plantUmlRenderer, petriNetRenderer, explainer).run(writePuml('valid.puml', SEQUENTIAL_PUML), kind, json, outStream(), errStream())
    }

    /** Runs render with the seam renderer of {@code kind} replaced by one that throws an {@link IllegalStateException} with {@code message}, plus {@code --json} when {@code json}; the other kind's stub succeeds. */
    private int runRenderWithThrowingRenderer(String kind, String message, boolean json = false) {
        if (kind == RenderCommand.KIND_PETRINET) {
            PetriNetRenderer throwing = Stub(PetriNetRenderer) { render(_) >> { throw failure(message) } }
            return runRender(kind, Stub(PlantUmlRenderer) { render(_) >> RenderOutcome.success('<svg>ok</svg>') }, throwing, json)
        }
        PlantUmlRenderer throwing = Stub(PlantUmlRenderer) { render(_) >> { throw failure(message) } }
        return runRender(kind, throwing, Stub(PetriNetRenderer) { render(_) >> RenderOutcome.success('<svg>ok</svg>') }, json)
    }

    /** The IllegalStateException a throwing renderer stub raises: message-less when {@code message} is null. */
    private static IllegalStateException failure(String message) {
        return message == null ? new IllegalStateException() : new IllegalStateException(message)
    }
}
