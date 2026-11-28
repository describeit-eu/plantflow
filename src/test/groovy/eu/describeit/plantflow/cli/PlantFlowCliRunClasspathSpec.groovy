package eu.describeit.plantflow.cli

import spock.lang.Subject
import spock.lang.Unroll

import javax.tools.ToolProvider
import java.nio.file.Files
import java.nio.file.Path

import static org.junit.jupiter.api.Assumptions.assumeTrue

/**
 * Behavioural spec for ticket #71: {@code run --classpath <path[:path...]>}.
 * A compiled provider class plus its {@code META-INF/services} file are written
 * into temp directories that are NOT on the test classpath; only
 * {@code --classpath} makes them discoverable. Everything is driven through the
 * primary test seam {@code PlantFlowCli.execute(args, out, err)}.
 */
@Subject(PlantFlowCli)
class PlantFlowCliRunClasspathSpec extends CliSpecSupport {

    private static final String EXTERNAL_ACTION_PUML = '@startuml\nstart\n:external action;\nend\n@enduml'
    private static final String TWO_ACTIONS_PUML = '@startuml\nstart\n:cp action one;\n:cp action two;\nend\n@enduml'

    def setup() {
        // Spock 2.4 no longer ships assume* helpers; a JUnit assumption aborts the feature cleanly
        assumeTrue(ToolProvider.systemJavaCompiler != null, 'system Java compiler unavailable on this runtime')
    }

    // --- discovery through --classpath ---------------------------------------------------

    @Unroll
    def 'run --classpath <dir> discovers the external provider and the diagram completes with exit 0 (json: #json)'() {
        given: 'a compiled provider with its service file in a temp dir off the test classpath'
        Path providerDir = writeExternalProvider('ext', 'ExternalHandlerProvider', 'external action')
        File puml = writePuml('external.puml', EXTERNAL_ACTION_PUML)

        when:
        int exitCode = runCli('run', puml.path, *jsonArgs(json), '--classpath', providerDir.toString())

        then:
        exitCode == 0
        assertDual(json,
            { assert parsedStdout().endTokens.size() == 1 },
            { assert stdout().contains('End Place Token(s):') })

        where:
        json << [false, true]
    }

    @Unroll
    def 'the same diagram without --classpath fails the pre-flight check with exit 1 (json: #json)'() {
        given: 'the external provider exists on disk but is not passed via --classpath'
        writeExternalProvider('ext', 'ExternalHandlerProvider', 'external action')

        when:
        int exitCode = runPuml('run', 'external.puml', EXTERNAL_ACTION_PUML, *jsonArgs(json))

        then:
        assertFailureOutput(json, exitCode,
            { def doc = parsedStdout()
              assert doc.error
              assert doc.missingGuards == []
              assert doc.missingActions == ['external action'] },
            { assert stderr().contains('Missing handler labels')
              assert stderr().contains("missing action: 'external action'")
              assert stdout().isEmpty() })

        where:
        json << [false, true]
    }

    def 'run --classpath with multiple pathSeparator-joined entries loads all of them'() {
        given: 'two separate provider dirs, each off the test classpath, each supplying one action'
        Path dirOne = writeExternalProvider('ext-one', 'OneProvider', 'cp action one')
        Path dirTwo = writeExternalProvider('ext-two', 'TwoProvider', 'cp action two')
        String joined = "${dirOne}${File.pathSeparator}${dirTwo}"
        File puml = writePuml('two-actions.puml', TWO_ACTIONS_PUML)

        when:
        int exitCode = runCli('run', puml.path, '--json', '--classpath', joined)

        then: 'both providers were discovered, so the pre-flight check passes and the run completes'
        exitCode == 0
        parsedStdout().endTokens.size() == 1
    }

    def 'the multi-provider diagram without --classpath reports both action labels as missing'() {
        given:
        writeExternalProvider('ext-one', 'OneProvider', 'cp action one')
        writeExternalProvider('ext-two', 'TwoProvider', 'cp action two')

        when:
        int exitCode = runPuml('run', 'two-actions.puml', TWO_ACTIONS_PUML, '--json')

        then:
        exitCode == 1
        parsedStdout().missingActions == ['cp action one', 'cp action two']
    }

    def 'run --classpath with an existing but provider-less entry still discovers the default providers'() {
        given: 'an empty directory on the --classpath; the child loader delegates to the CLI class loader'
        Path emptyDir = Files.createDirectories(tempDir.resolve('empty-cp'))

        when:
        int exitCode = runPuml('run', 'sequential.puml', SEQUENTIAL_PUML, '--json', '--classpath', emptyDir.toString())

        then: 'the test-classpath providers are visible through the parent loader, so the run succeeds'
        exitCode == 0
        parsedStdout().context.greeting == 'Hello world'
    }

    // --- usage errors ----------------------------------------------------------------------

    @Unroll
    def 'run --classpath with a nonexistent path exits 2 with a clear message (json: #json)'() {
        given:
        String missing = tempDir.resolve('no-such-dir').toString()
        File puml = writePuml('sequential.puml', SEQUENTIAL_PUML)

        when:
        int exitCode = runCli('run', puml.path, *jsonArgs(json), '--classpath', missing)

        then:
        assert exitCode == PlantFlowCli.EXIT_USAGE
        assertDual(json,
            { assert parsedStdout().error.contains('--classpath')
              assert parsedStdout().error.contains(missing) },
            { assert stderr().contains('--classpath')
              assert stderr().contains(missing) })

        where:
        json << [false, true]
    }

    def 'run --classpath with one existing and one nonexistent entry exits 2'() {
        given:
        Path existing = writeExternalProvider('ext', 'ExternalHandlerProvider', 'external action')
        String missing = tempDir.resolve('no-such-dir').toString()
        File puml = writePuml('external.puml', EXTERNAL_ACTION_PUML)

        when:
        int exitCode = runCli('run', puml.path, '--classpath', "${existing}${File.pathSeparator}${missing}")

        then:
        exitCode == PlantFlowCli.EXIT_USAGE
        stderr().contains(missing)
    }

    @Unroll
    def 'run-only option --classpath given to #subcommand exits 2'() {
        given:
        File puml = writePuml('sequential.puml', SEQUENTIAL_PUML)

        when:
        int exitCode = runCli(subcommand, puml.path, '--classpath', tempDir.toString())

        then:
        assertUsageError(exitCode, "Option '--classpath' is not applicable to subcommand '${subcommand}'")

        where:
        subcommand << ['validate', 'inspect']
    }

    // --- helpers ---------------------------------------------------------------------------

    /**
     * Compiles {@code external.<className>} into {@code tempDir/<dirName>}, registering an
     * action under {@code label}, writes the {@code META-INF/services} file and returns the
     * provider directory (which is not on the test classpath).
     */
    private Path writeExternalProvider(String dirName, String className, String label) {
        Path dir = Files.createDirectories(tempDir.resolve(dirName))
        Path source = dir.resolve("${className}.java")
        Files.writeString(source, """package external;

import eu.describeit.plantflow.HandlerProvider;
import eu.describeit.plantflow.HandlerRegistry;

public class ${className} implements HandlerProvider {
    @Override
    public void register(HandlerRegistry registry) {
        registry.registerAction("${label}", (ctx, tok) -> tok);
    }
}
""")
        int exitCode = ToolProvider.systemJavaCompiler.run(
            null, null, null,
            '-classpath', System.getProperty('java.class.path'),
            '-d', dir.toString(),
            source.toString())
        assert exitCode == 0: "external provider ${className} must compile"
        Files.createDirectories(dir.resolve('META-INF/services'))
        Files.writeString(dir.resolve('META-INF/services/eu.describeit.plantflow.HandlerProvider'),
            "external.${className}\n")
        return dir
    }
}
