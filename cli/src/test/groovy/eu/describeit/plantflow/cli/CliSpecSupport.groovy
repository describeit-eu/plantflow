package eu.describeit.plantflow.cli

import eu.describeit.plantflow.Marshaller
import eu.describeit.plantflow.cli.render.RenderEnvelope
import eu.describeit.plantflow.cli.render.PlantUmlRenderer
import eu.describeit.plantflow.engine.Marking
import eu.describeit.plantflow.engine.Place
import eu.describeit.plantflow.engine.Token
import groovy.cli.picocli.OptionAccessor
import spock.lang.Specification
import spock.lang.TempDir

import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.nio.file.Path
import java.util.concurrent.TimeUnit

/**
 * Shared base for the CLI behavioural specs. Drives the primary test seam
 * {@code PlantFlowCli.execute(args, out, err)} with .puml files in a temp
 * directory and offers stdout/stderr/JSON assertion helpers, shared diagram
 * fixtures and reflection/parse utilities for the unit-level seams.
 */
abstract class CliSpecSupport extends Specification {

    // --- shared diagram fixtures ----------------------------------------------------

    protected static final String SEQUENTIAL_PUML = '@startuml\nstart\n:Hello world;\n:groovy goodness;\nend\n@enduml'
    protected static final String CONDITIONAL_PUML = '@startuml\nstart\nif (approved?) then (yes)\n  :approve;\nelse (no)\n  :reject;\nendif\nend\n@enduml'
    protected static final String FORK_JOIN_PUML = '@startuml\nstart\nfork\n  :branch a;\nfork again\n  :branch b;\nend fork\n:after join;\nend\n@enduml'
    protected static final String REPEAT_PUML = '@startuml\nstart\nrepeat\n  :iterate;\nrepeat while (more?) is (yes) not (no)\n:done;\nend\n@enduml'
    protected static final String SWITCH_PUML = '@startuml\nstart\nswitch (mode?)\ncase (fast)\n  :quick;\ncase (slow)\n  :thorough;\nendswitch\nend\n@enduml'
    protected static final String INFINITE_PUML = '@startuml\nstart\nrepeat\n  :spin;\nrepeat while (true) is (true)\n-[hidden]->\ndetach\nend\n@enduml'
    protected static final String INVALID_PUML = '@startuml\nstart\n:do something;\n@enduml'
    /** A PlantUML syntax error on line 3 ({@code :bar} misses its semicolon). */
    protected static final String SYNTAX_ERROR_PUML = '@startuml\nstart\n:foo;\n:bar\nend\n@enduml'
    /** Marker text of a local file the Render Server must never leak through {@code !include} (ticket #84). */
    protected static final String SECRET_TEXT = 'TOPSECRET-12345'
    /** A diagram source whose {@code !includeurl} fetches a remote file — refused under the enforced {@code SANDBOX} profile (ticket #84). */
    protected static final String INCLUDEURL_SOURCE = '@startuml\n!includeurl http://127.0.0.1:1/remote.puml\n:action;\n@enduml'

    @TempDir
    Path tempDir

    protected ByteArrayOutputStream outBuffer
    protected ByteArrayOutputStream errBuffer

    def setup() {
        outBuffer = new ByteArrayOutputStream()
        errBuffer = new ByteArrayOutputStream()
    }

    def cleanup() {
        // never leave a permissive profile behind for other specs (ticket #84)
        PlantUmlRenderer.enforceSandboxProfile()
    }

    // --- driving the CLI ------------------------------------------------------------

    protected int runCli(String... args) {
        PlantFlowCli.execute(args as String[], new PrintStream(outBuffer), new PrintStream(errBuffer))
    }

    protected File writePuml(String name, String content) {
        File file = tempDir.resolve(name).toFile()
        file.text = content
        return file
    }

    /** Writes {@code content} to a .puml file in the temp dir and runs {@code subcommand} on it. */
    protected int runPuml(String subcommand, String fileName, String content, String... extraArgs) {
        File puml = writePuml(fileName, content)
        return runCli(subcommand, puml.path, *extraArgs)
    }

    /** Writes {@code json} content to a .json file in the temp dir and returns the File. */
    protected File writeJsonFile(String name, String json) {
        File file = tempDir.resolve(name).toFile()
        file.text = json
        return file
    }

    /** Writes the puml and runs {@code run} with {@code --json} (when {@code json}) plus the extra options. */
    protected int runWithOptions(String fileName, String content, boolean json, String... options) {
        String[] args = (['run', writePuml(fileName, content).path] + jsonArgs(json).toList() + options.toList()) as String[]
        return runCli(args)
    }

    /** Parses CLI args with the real {@link CliDefinition}, returning the OptionAccessor. */
    protected OptionAccessor parseArgs(String... args) {
        new CliDefinition().newCli(errStream()).parse(args as String[])
    }

    /** The {@code --json} flag as args when {@code json} is true, else an empty array. */
    protected static String[] jsonArgs(boolean json) {
        return json ? ['--json'] as String[] : [] as String[]
    }

    // --- output access ----------------------------------------------------------------

    protected String stdout() {
        outBuffer.toString('UTF-8')
    }

    protected String stderr() {
        errBuffer.toString('UTF-8')
    }

    /** Parses stdout as a single JSON document. */
    protected Map parsedStdout() {
        return Marshaller.fromJson(stdout(), Map)
    }

    /** Clears both buffers, e.g. before a second {@code runCli} invocation in the same feature. */
    protected void resetBuffers() {
        outBuffer.reset()
        errBuffer.reset()
    }

    protected PrintStream outStream() {
        new PrintStream(outBuffer)
    }

    protected PrintStream errStream() {
        new PrintStream(errBuffer)
    }

    // --- shared assertions ------------------------------------------------------------

    /** Asserts the common shape of a usage error: exit code 2, the given messages and the usage on stderr. */
    protected void assertUsageError(int exitCode, String... expectedMessages) {
        assert exitCode == PlantFlowCli.EXIT_USAGE
        expectedMessages.each { String message -> assert stderr().contains(message) }
        assert stderr().contains('Usage:')
    }

    /** Runs the json-mode or the text-mode assertion block depending on {@code json}. */
    protected void assertDual(boolean json, Closure<?> jsonBlock, Closure<?> textBlock) {
        if (json) {
            jsonBlock.call()
        } else {
            textBlock.call()
        }
    }

    /** Asserts exit 1 plus the error payload in --json mode or the exact stderr line in text mode. */
    protected void assertErrorOutput(boolean json, int exitCode, Closure<?> jsonAssertions, String expectedTextLine) {
        assert exitCode == PlantFlowCli.EXIT_FAILURE
        if (json) {
            jsonAssertions.call(parsedStdout())
        } else {
            assert stderr() == expectedTextLine
        }
    }

    /** Asserts exit 1 and dispatches to the json-mode or text-mode error assertions. */
    protected void assertFailureOutput(boolean json, int exitCode, Closure<?> jsonAssertions, Closure<?> textAssertions) {
        assert exitCode == PlantFlowCli.EXIT_FAILURE
        assertDual(json, jsonAssertions, textAssertions)
    }

    // --- render helpers (ticket #91: the shared assertion blocks of the render specs) ----

    /** Asserts a successful render: exit 0, empty stderr, and an SVG document on stdout containing each given label. */
    protected void assertSvgSuccess(int exitCode, String... labels) {
        assert exitCode == PlantFlowCli.EXIT_SUCCESS
        assert stderr().isEmpty()
        assert stdout().trim().startsWith('<svg')
        labels.each { String label -> assert stdout().contains(label) }
    }

    /** Asserts a failed render: exit 1, the given fragments on stderr, and no SVG on stdout. */
    protected void assertRenderFailure(int exitCode, String... stderrFragments) {
        assert exitCode == PlantFlowCli.EXIT_FAILURE
        stderrFragments.each { String fragment -> assert stderr().contains(fragment) }
        assert stdout().isEmpty()
    }

    // --- render helpers (ticket #94: the --json envelope mirroring the per-artifact endpoints) ----------

    /** Parses stdout as a single JSON document, asserting it is pretty-printed (more than one line), not one compact line. */
    private Map parsedPrettyStdout() {
        assert stdout().readLines().size() > 1: 'the JSON document must be pretty-printed, not one compact line'
        return parsedStdout()
    }

    /**
     * Asserts a successful render in --json mode (ticket #94): exit 0, empty stderr, and
     * exactly one pretty-printed {@code {"svg": ...}} document on stdout — the
     * diagram render success payload — whose SVG contains each given label.
     */
    protected void assertJsonSvgSuccess(int exitCode, String... labels) {
        assert exitCode == PlantFlowCli.EXIT_SUCCESS
        assert stderr().isEmpty()
        Map doc = parsedPrettyStdout()
        assert doc.keySet() == ['svg'] as Set
        String svg = doc.svg as String
        assert svg.trim().startsWith('<svg')
        labels.each { String label -> assert svg.contains(label) }
    }

    /**
     * Asserts a failed render in --json mode (ticket #94): exit 1, empty stderr, and
     * exactly one pretty-printed {@code {"error": {"line": ..., "message": ...}}}
     * document on stdout — the diagram render 422 payload, with a null line when
     * PlantUML reports none — whose message contains {@code messageFragment}.
     */
    protected void assertJsonRenderFailure(int exitCode, Integer line, String messageFragment) {
        assert exitCode == PlantFlowCli.EXIT_FAILURE
        assert stderr().isEmpty()
        Map doc = parsedPrettyStdout()
        assert doc.keySet() == ['error'] as Set
        Map error = doc.error as Map
        assert error.keySet() == ['line', 'message'] as Set
        assert error.line == line
        assert (error.message as String).contains(messageFragment)
    }

    // --- render helpers (ticket #100: the dual {"diagram": ..., "petrinet": ...} --json envelope mirroring the per-artifact endpoints;
    // --- ticket #107 / spec #104: the triple-property {"diagram": ..., "petrinet": ..., "explanation": [...]} document, re-keyed by ticket #116) ----

    /**
     * Asserts the triple-property {@code --json} success (ticket #100; ticket #107, spec #104):
     * exit 0, empty stderr, and exactly one pretty-printed document on stdout keyed
     * {@code plantuml}/{@code petrinet}/{@code explanation}, the first two SVG envelopes and the
     * last an array; returns the document.
     */
    protected Map assertJsonDualSuccess(int exitCode) {
        assert exitCode == PlantFlowCli.EXIT_SUCCESS
        assert stderr().isEmpty()
        Map doc = parsedPrettyStdout()
        assert doc.keySet() == [RenderEnvelope.KEY_DIAGRAM, RenderEnvelope.KEY_PETRINET, RenderEnvelope.KEY_EXPLANATION] as Set
        assert (doc[RenderEnvelope.KEY_DIAGRAM] as Map).keySet() == [RenderEnvelope.KEY_SVG] as Set
        assert (doc[RenderEnvelope.KEY_PETRINET] as Map).keySet() == [RenderEnvelope.KEY_SVG] as Set
        assert dualSvg(doc, RenderEnvelope.KEY_DIAGRAM).trim().startsWith('<svg')
        assert dualSvg(doc, RenderEnvelope.KEY_PETRINET).trim().startsWith('<svg')
        assert dualExplanation(doc) != null
        return doc
    }

    /** Asserts the triple-property {@code --json} document carries the artifact keys and the explanation array; returns the document. */
    protected Map assertJsonDualDocument(int exitCode) {
        assert exitCode == PlantFlowCli.EXIT_FAILURE
        assert stderr().isEmpty()
        Map doc = parsedPrettyStdout()
        assert doc.keySet() == [RenderEnvelope.KEY_DIAGRAM, RenderEnvelope.KEY_PETRINET, RenderEnvelope.KEY_EXPLANATION] as Set
        assert dualExplanation(doc) != null
        return doc
    }

    /** The SVG of the {@code key} envelope of a dual --json document. */
    protected static String dualSvg(Map doc, String key) {
        return (doc[key] as Map)[RenderEnvelope.KEY_SVG] as String
    }

    /** The {@code explanation} array of a triple-property --json document (spec #104); asserts it is a JSON array. */
    protected static List dualExplanation(Map doc) {
        assert doc.containsKey(RenderEnvelope.KEY_EXPLANATION)
        return doc[RenderEnvelope.KEY_EXPLANATION] as List
    }

    /** Asserts the {@code key} envelope of a dual --json document is an error envelope; returns the error map. */
    protected static Map dualError(Map doc, String key) {
        Map envelope = doc[key] as Map
        assert envelope != null && envelope.containsKey(RenderEnvelope.KEY_ERROR)
        Map error = envelope[RenderEnvelope.KEY_ERROR] as Map
        assert error.keySet() == [RenderEnvelope.KEY_LINE, RenderEnvelope.KEY_MESSAGE] as Set
        return error
    }

    // --- render helpers (dual mode: the raw SVG in text mode vs the --json envelope) ------

    /**
     * Asserts a successful render in the given mode (spec #90, ticket #94, dual ticket #100):
     * with {@code json} the pretty-printed dual {@code {"diagram": ..., "petrinet": ...}}
     * envelope on stdout, without it the raw SVG — both exit 0 with an empty stderr; each
     * given label appears in at least one of the two SVGs in --json mode, in the SVG in text mode.
     */
    protected void assertRenderSuccess(boolean json, int exitCode, String... labels) {
        assertDual(json,
            { Map doc = assertJsonDualSuccess(exitCode)
              labels.each { String label ->
                  assert dualSvg(doc, RenderEnvelope.KEY_DIAGRAM).contains(label) || dualSvg(doc, RenderEnvelope.KEY_PETRINET).contains(label)
              } },
            { assertSvgSuccess(exitCode, *labels) })
    }

    /**
     * Asserts a successful render whose SVG is exactly {@code expectedSvg} in the given mode:
     * with {@code json} the exact {@code {"svg": expectedSvg}} payload on stdout, without it
     * the exact SVG line on stdout — both exit 0 with an empty stderr.
     */
    protected void assertRenderSuccessExact(boolean json, int exitCode, String expectedSvg) {
        assertDual(json,
            { assertJsonSvgSuccess(exitCode)
              assert parsedStdout() == [svg: expectedSvg] },
            { assert exitCode == PlantFlowCli.EXIT_SUCCESS
              assert stderr().isEmpty()
              assert stdout() == expectedSvg + '\n' })
    }

    /**
     * Asserts a failed plantuml render in the given mode (spec #90, ticket #94, dual ticket
     * #100): with {@code json} the pretty-printed dual envelope on stdout whose
     * {@code plantuml} envelope is the {@code {"error": {"line": ..., "message": ...}}}
     * with the given line and message fragment, without it the given stderr fragments and
     * no SVG on stdout — both exit 1.
     */
    protected void assertRenderFailure(boolean json, int exitCode, Integer line, String messageFragment, String... stderrFragments) {
        assertDual(json,
            { Map doc = assertJsonDualDocument(exitCode)
              Map error = dualError(doc, RenderEnvelope.KEY_DIAGRAM)
              assert error.line == line
              assert (error.message as String).contains(messageFragment) },
            { assertRenderFailure(exitCode, *stderrFragments) })
    }

    /**
     * Asserts the standard unreadable-file report (exit 1) shared by the file subcommands
     * (validate/inspect/run/render): in --json mode an error document on stdout naming
     * 'Cannot read file' and the path (stderr stays empty), in text mode the exact stderr line.
     */
    protected void assertUnreadableFileReport(boolean json, int exitCode, String path) {
        assertErrorOutput(json, exitCode,
            { Map doc ->
                assert doc.error.contains('Cannot read file')
                assert doc.error.contains(path)
                assert stderr().isEmpty()
            },
            "Cannot read file: '${path}'\n")
        if (!json) {
            assert stdout().isEmpty()
        }
    }

    /**
     * Asserts that an unknown {@code --kind} value on {@code render} is a usage error
     * (spec #90): runs render on a fresh valid .puml with {@code --kind <kindValue>} and
     * asserts exit 2 with the unknown-kind message and the usage on stderr.
     */
    protected void assertUnknownKindUsageError(String kindValue) {
        int exitCode = runPuml('render', 'valid.puml', SEQUENTIAL_PUML, '--kind', kindValue)
        assertUsageError(exitCode, "Unknown --kind value: '${kindValue}'")
    }

    /**
     * Asserts the missing-file report of the {@code render} subcommand (exit 1, exactly
     * like validate/inspect), with optional extra render args such as {@code --kind petrinet}.
     */
    protected void assertRenderMissingFileReport(boolean json, String... extraArgs) {
        String missing = tempDir.resolve('no-such-file.puml').toString()
        List<String> args = ['render', missing] + extraArgs.toList() + jsonArgs(json).toList()
        int exitCode = runCli(args as String[])
        assertUnreadableFileReport(json, exitCode, missing)
    }

    /** Runs {@code subcommand} on a fresh valid .puml with the inapplicable {@code optionArgs} and asserts the exit-2 usage error naming the first option. */
    protected void assertOptionNotApplicable(String subcommand, String... optionArgs) {
        File puml = writePuml('valid.puml', SEQUENTIAL_PUML)
        int exitCode = runCli(subcommand, puml.path, *optionArgs)
        assertUsageError(exitCode, "Option '${optionArgs[0]}' is not applicable to subcommand '${subcommand}'")
    }

    /** Asserts {@code --help} exits 0 and the usage footer lists each expected (trimmed) line, e.g. {@code 'render <file.puml>'}. */
    protected void assertUsageFooterLists(String... expectedLines) {
        int exitCode = runCli('--help')
        assert exitCode == PlantFlowCli.EXIT_SUCCESS
        List<String> lines = stdout().readLines()
        expectedLines.each { String line -> assert lines.any { String footerLine -> footerLine.trim() == line } }
    }

    // --- duplicate-label helpers (ticket #72) ----------------------------------------------

    /**
     * Asserts the duplicate-label failure (exit 1) for {@code label} of {@code kind} registered
     * by two different providers: in --json mode the error document names the label, the kind and
     * both provider class names; in text mode the stderr message does and stdout stays empty.
     */
    protected void assertDuplicateLabel(boolean json, int exitCode, String label, String kind, Collection<String> providers) {
        assertFailureOutput(json, exitCode,
            { def doc = parsedStdout()
              assert doc.error.contains(label)
              assert doc.error.contains(kind)
              providers.each { String provider -> assert doc.error.contains(provider) }
              assert doc.label == label
              assert doc.kind == kind
              assert (doc.providers as List).toSet() == providers.toSet() },
            { assert stderr().contains("Duplicate ${kind} label '${label}'")
              providers.each { String provider -> assert stderr().contains(provider) }
              assert stdout().isEmpty() })
    }

    // --- --max-steps helpers (ticket #69) -------------------------------------------------

    /**
     * Asserts the step-limit failure: exit 1, the exact limit message, {@code maxSteps} and the
     * current Marking — as a JSON error document in --json mode or as stderr lines in text mode.
     * {@code occupiedPlaces} is the expected number of non-empty Places in the Marking.
     * Optional extra closures receive the parsed JSON document / the stderr lines.
     */
    protected void assertStepLimit(boolean json, int exitCode, int steps, int occupiedPlaces, Closure<?> jsonExtra = null, Closure<?> textExtra = null) {
        assert exitCode == PlantFlowCli.EXIT_FAILURE
        String message = "Step limit reached after ${steps} firings (--max-steps)"
        if (json) {
            def doc = parsedStdout()
            assert doc.error == message
            assert doc.maxSteps == steps
            assertOccupiedMarking(doc.marking, occupiedPlaces)
            jsonExtra?.call(doc)
        } else {
            def errLines = stderr().readLines()
            assert errLines[0] == message
            assert errLines[1] == 'Current Marking:'
            assert errLines.count { String line -> line ==~ /  \[\d+] .+: 1 token\(s\)/ } == occupiedPlaces
            assert errLines.count { String line -> line ==~ /  \[\d+] .+: 0 token\(s\)/ } >= 1
            assert errLines.count { String line -> line ==~ /    - id: [0-9a-f-]{36}/ } == occupiedPlaces
            textExtra?.call(errLines)
        }
    }

    /** Asserts the --json Marking holds exactly {@code occupiedPlaces} non-empty Places, each with a single Token that has an id. */
    protected static void assertOccupiedMarking(Map marking, int occupiedPlaces) {
        assert marking.containsKey('tokens')
        def occupied = marking.tokens.findAll { List tokens -> !tokens.isEmpty() }
        assert occupied.size() == occupiedPlaces
        assert occupied.every { List tokens -> tokens.size() == 1 && tokens[0].id }
    }

    /** Asserts the failure output is NOT attributed to the step limit, in --json or text mode. */
    protected void assertNotStepLimit(boolean json) {
        assertDual(json,
            { assert !parsedStdout().error.contains('Step limit') },
            { assert !stderr().contains('Step limit') })
    }

    /** Asserts the handler-failure report (exit 1) naming the failing Transition, in --json or text mode. */
    protected void assertHandlerFailure(boolean json, int exitCode, String transition, String detail) {
        assert exitCode == PlantFlowCli.EXIT_FAILURE
        String message = "Handler failed on transition '${transition}': ${detail}"
        if (json) {
            def doc = parsedStdout()
            assert doc.error == message
            assert doc.transition == transition
        } else {
            assert stderr().contains(message)
            assert stdout().isEmpty()
        }
    }

    // --- --trace helpers (ticket #70) ----------------------------------------------------

    /** Writes {@code content} to a .puml file and runs {@code run --trace}, plus {@code --json} when {@code json}. */
    protected int runTraced(String fileName, String content, boolean json) {
        List<String> args = ['run', writePuml(fileName, content).path] + jsonArgs(json).toList() + ['--trace']
        return runCli(args as String[])
    }

    /** The {@code '  [n] Transition'} lines of a text-mode trace, in execution order. */
    protected List<String> firingLines() {
        return stdout().readLines().findAll { String line -> line ==~ /  \[\d+] .+/ }
    }

    /** The Token ids listed as {@code '- id:'} lines, in output order. */
    protected static List<String> tokenIds(List<String> lines) {
        return lines.findAll { String line -> line.contains('- id:') }
            .collect { String line -> line.replaceAll(/.*- id: /, '') }
    }

    /** Asserts the firings of a parsed run document fired exactly {@code expectedTransitions}, in execution order. */
    protected static void assertFirings(Map doc, List<String> expectedTransitions) {
        assert (doc.firings as List)*.transition == expectedTransitions
    }

    /** Asserts the traced Transitions include all of {@code present} and none of {@code absent} (the actually-taken path). */
    protected static void assertTracedPath(Map doc, List<String> present, List<String> absent) {
        List<String> transitions = (doc.firings as List)*.transition
        present.each { String transition -> assert transitions.contains(transition) }
        absent.each { String transition -> assert !transitions.contains(transition) }
    }

    /** Asserts a Firing consumed {@code consumed} and produced {@code produced} Tokens. */
    protected static void assertFiringTokenCounts(Map firing, int consumed, int produced) {
        assert (firing.consumed as List).size() == consumed
        assert (firing.produced as List).size() == produced
    }

    /**
     * Asserts the Token flow of a run document: each Firing consumes exactly what the
     * previous Firing produced, and the last Firing produces the End Place Token(s).
     */
    protected static void assertTokenChain(Map doc) {
        List firings = doc.firings as List
        (1..<firings.size()).each { int i ->
            assert firings[i].consumed*.id == firings[i - 1].produced*.id:
                "Firing ${i + 1} (${firings[i].transition}) does not consume the Tokens produced by Firing ${i} (${firings[i - 1].transition})"
        }
        assert firings.last().produced*.id == (doc.endTokens as List)*.id:
            'the last Firing does not produce the End Place Token(s)'
    }

    // --- --classpath helpers (ticket #71) --------------------------------------------------

    /** Runs {@code run} on the given .puml file with {@code --classpath <classpath>}, plus {@code --json} when {@code json}. */
    protected int runWithClasspath(File puml, boolean json, String classpath) {
        return runCli('run', puml.path, *jsonArgs(json), '--classpath', classpath)
    }

    /** Writes {@code content} to a .puml file in the temp dir and runs {@code run --classpath <classpath>} on it, plus {@code --json} when {@code json}. */
    protected int runWithClasspath(String fileName, String content, String classpath, boolean json = false) {
        return runWithClasspath(writePuml(fileName, content), json, classpath)
    }

    // --- ticket #84: fixtures and seams for the enforced SANDBOX security profile ----------

    /** A diagram source whose {@code !include} reads the given local file — refused under the enforced {@code SANDBOX} profile (ticket #84). */
    protected static String includeLocalFileSource(File file) {
        return "@startuml\n!include ${file.absolutePath}\n:action;\n@enduml"
    }

    /**
     * A source with a sandbox-escaping directive — a {@code !include} of a local file holding
     * {@link #SECRET_TEXT}, or a {@code !includeurl} fetch — that the enforced {@code SANDBOX}
     * profile must refuse (ticket #84; re-verified for render by ticket #91).
     */
    protected String sandboxEscapeSource(boolean useLocalFile) {
        return useLocalFile ? includeLocalFileSource(writePuml('secret.txt', SECRET_TEXT)) : INCLUDEURL_SOURCE
    }

    // --- forked-JVM helpers ---------------------------------------------------------------

    /** Forks a plantflow JVM (test classpath, {@link PlantFlowCli} main class) with {@code args}; the caller must terminate it via {@link #killProcess}. */
    protected static Process forkCli(String... args) {
        return forkCli(Collections.emptyMap(), args)
    }

    /** Forks a plantflow JVM (test classpath, {@link PlantFlowCli} main class) with {@code args} and the extra environment variables {@code env}; the caller must terminate it via {@link #killProcess}. */
    protected static Process forkCli(Map<String, String> env, String... args) {
        String javaBin = System.getProperty('java.home') + '/bin/java'
        String classpath = System.getProperty('java.class.path')
        ProcessBuilder builder = new ProcessBuilder(javaBin, '-cp', classpath, PlantFlowCli.name, *args)
        builder.environment().putAll(env)
        return builder.start()
    }

    /** Forcibly kills a forked CLI process and waits (up to 30 s) for its termination. */
    protected static void killProcess(Process process) {
        process?.destroyForcibly()
        process?.waitFor(30, TimeUnit.SECONDS)
    }

    // --- unit-level seams ---------------------------------------------------------------

    /** Builds a Marking holding {@code tokens} on {@code place}, in the given order. */
    protected static Marking markingWith(Place place, Token... tokens) {
        Marking marking = new Marking(1)
        tokens.each { Token token -> marking.addToken(place, token) }
        return marking
    }

    /** Asserts the ids of the consumed Tokens of a Firing recorded by {@link FiringTrace#record}. */
    protected static void assertConsumedIds(Map<String, Object> firing, List<String> expectedIds) {
        assert (firing.consumed as List<Map<String, Object>>)*.id == expectedIds
    }

    /** Asserts the ids of the produced Tokens of a Firing recorded by {@link FiringTrace#record}. */
    protected static void assertProducedIds(Map<String, Object> firing, List<String> expectedIds) {
        assert (firing.produced as List<Map<String, Object>>)*.id == expectedIds
    }

    /** Invokes a private static method of {@code owner} via reflection, unwrapping the invocation cause. */
    protected static Object invokeStatic(Class<?> owner, String name, Object... args) {
        // a single explicitly-cast null argument arrives as a null varargs array; treat it as one null argument
        Object[] arguments = args == null ? [null] as Object[] : args
        Method method = owner.getDeclaredMethods().find { Method m -> m.name == name && m.parameterCount == arguments.length }
        assert method != null: "no private static method '${name}' with ${arguments.length} parameters on ${owner.simpleName}"
        method.accessible = true
        try {
            return method.invoke(null, arguments)
        } catch (InvocationTargetException e) {
            throw e.cause
        }
    }

    /** A File with stubbed isFile()/canRead(), e.g. to simulate an unreadable file. */
    protected static File stubFile(String path, boolean isFile, boolean canRead) {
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
}
