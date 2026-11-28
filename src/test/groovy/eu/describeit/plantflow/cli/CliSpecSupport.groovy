package eu.describeit.plantflow.cli

import eu.describeit.plantflow.Marshaller
import groovy.cli.picocli.OptionAccessor
import spock.lang.Specification
import spock.lang.TempDir

import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.nio.file.Path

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

    @TempDir
    Path tempDir

    protected ByteArrayOutputStream outBuffer
    protected ByteArrayOutputStream errBuffer

    def setup() {
        outBuffer = new ByteArrayOutputStream()
        errBuffer = new ByteArrayOutputStream()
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

    // --- unit-level seams ---------------------------------------------------------------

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
