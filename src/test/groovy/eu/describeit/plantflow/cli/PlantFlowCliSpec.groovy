package eu.describeit.plantflow.cli

import eu.describeit.plantflow.DiagramValidator
import eu.describeit.plantflow.Marshaller
import groovy.cli.picocli.CliBuilder
import groovy.cli.picocli.OptionAccessor
import spock.lang.Specification
import spock.lang.Subject
import spock.lang.TempDir
import spock.lang.Unroll

import java.lang.management.ManagementFactory
import java.lang.reflect.Method
import java.nio.file.Path
import java.util.concurrent.TimeUnit

/**
 * Behavioural spec for the plantflow CLI. Drives the primary test seam
 * {@code PlantFlowCli.execute(args, out, err)} with .puml files in a temp
 * directory and asserts on exit code, stdout and stderr (text and --json).
 */
@Subject(PlantFlowCli)
class PlantFlowCliSpec extends Specification {

    private static final String VALID_PUML = '@startuml\nstart\n:Hello world;\n:groovy goodness;\nend\n@enduml'
    private static final String MISSING_END_PUML = '@startuml\nstart\n:do something;\n@enduml'
    private static final String MISSING_ELSE_PUML = '@startuml\nstart\nif (g) then (yes)\n  :A;\nendif\nend\n@enduml'
    private static final String UNSUPPORTED_PUML = '@startuml\nstart\nif (g) then (yes)\n  :A;\nelseif (g2) then (yes)\n  :B;\nelse (no)\n  :C;\nendif\nend\n@enduml'

    @TempDir
    Path tempDir

    private ByteArrayOutputStream outBuffer
    private ByteArrayOutputStream errBuffer

    def setup() {
        outBuffer = new ByteArrayOutputStream()
        errBuffer = new ByteArrayOutputStream()
    }

    // --- validate: valid diagram -------------------------------------------------

    def 'validate exits 0 and prints a success message for a valid diagram'() {
        given:
        File puml = writePuml('valid.puml', VALID_PUML)

        when:
        int exitCode = runCli('validate', puml.path)

        then:
        exitCode == 0
        stdout().contains('valid')
        stderr().isEmpty()
    }

    def 'validate --json exits 0 and prints a single pretty-printed {valid: true, errors: []} document'() {
        given:
        File puml = writePuml('valid.puml', VALID_PUML)

        when:
        int exitCode = runCli('validate', puml.path, '--json')

        then:
        exitCode == 0
        stdout().contains('\n')
        def doc = Marshaller.fromJson(stdout(), Map)
        doc.valid == true
        doc.errors == []
        stderr().isEmpty()
    }

    // --- validate: invalid diagram -------------------------------------------------

    @Unroll
    def 'validate exits 1 and reports the DiagramValidator message "#expectedMessage" for an invalid diagram'() {
        given:
        File puml = writePuml('invalid.puml', content)

        when:
        int exitCode = runCli('validate', puml.path)

        then:
        exitCode == 1
        stderr().contains(expectedMessage)

        where:
        content           | expectedMessage
        MISSING_END_PUML  | DiagramValidator.ERR_MUST_CONTAIN_END
        MISSING_ELSE_PUML | DiagramValidator.ERR_NO_ELSE
    }

    def 'validate exits 1 and reports unsupported syntax as a diagram error'() {
        given:
        File puml = writePuml('unsupported.puml', UNSUPPORTED_PUML)

        when:
        int exitCode = runCli('validate', puml.path)

        then:
        exitCode == 1
        stderr().contains('Unsupported control syntax')
    }

    def 'validate --json exits 1 and reports the same DiagramValidator messages as a JSON document'() {
        given:
        File puml = writePuml('invalid.puml', MISSING_END_PUML)

        when:
        int exitCode = runCli('validate', puml.path, '--json')

        then:
        exitCode == 1
        def doc = Marshaller.fromJson(stdout(), Map)
        doc.valid == false
        doc.errors == [DiagramValidator.ERR_MUST_CONTAIN_END]
    }

    // --- validate: file problems ---------------------------------------------------

    def 'validate exits 1 with a clear message for a missing file'() {
        given:
        String missing = tempDir.resolve('no-such-file.puml').toString()

        when:
        int exitCode = runCli('validate', missing)

        then:
        exitCode == 1
        stderr().contains('Cannot read file')
        stderr().contains(missing)
    }

    def 'validate exits 1 with a JSON error document for a missing file in --json mode'() {
        given:
        String missing = tempDir.resolve('no-such-file.puml').toString()

        when:
        int exitCode = runCli('validate', missing, '--json')

        then:
        exitCode == 1
        def doc = Marshaller.fromJson(stdout(), Map)
        doc.error.contains('Cannot read file')
        doc.error.contains(missing)
    }

    def 'validate exits 1 when the argument is a directory, not a .puml file'() {
        when:
        int exitCode = runCli('validate', tempDir.toString())

        then:
        exitCode == 1
        stderr().contains('Cannot read file')
    }

    // --- usage errors (exit 2) ------------------------------------------------------

    def 'an unknown subcommand exits 2 and prints usage'() {
        when:
        int exitCode = runCli('frobnicate', 'flow.puml')

        then:
        exitCode == 2
        stderr().contains("Unknown subcommand: 'frobnicate'")
        stderr().contains('Usage:')
    }

    def 'an unknown subcommand with --help still exits 2 and prints usage'() {
        when:
        int exitCode = runCli('frobnicate', '--help')

        then:
        exitCode == 2
        stderr().contains("Unknown subcommand: 'frobnicate'")
        stderr().contains('Usage:')
    }

    def 'an unknown subcommand with --version still exits 2 and prints usage'() {
        when:
        int exitCode = runCli('frobnicate', 'flow.puml', '--version')

        then:
        exitCode == 2
        stderr().contains("Unknown subcommand: 'frobnicate'")
        stderr().contains('Usage:')
    }

    def 'a missing subcommand exits 2 and prints usage'() {
        when:
        int exitCode = runCli()

        then:
        exitCode == 2
        stderr().contains('Missing subcommand')
        stderr().contains('Usage:')
    }

    def 'validate without a .puml argument exits 2 and prints usage'() {
        when:
        int exitCode = runCli('validate')

        then:
        exitCode == 2
        stderr().contains('Missing <file.puml>')
        stderr().contains('Usage:')
    }

    def 'an unexpected extra argument exits 2 and prints usage'() {
        given:
        File puml = writePuml('valid.puml', VALID_PUML)

        when:
        int exitCode = runCli('validate', puml.path, 'extra.puml')

        then:
        exitCode == 2
        stderr().contains('Unexpected argument')
        stderr().contains('Usage:')
    }

    def 'an unknown option exits 2 and prints usage'() {
        when:
        int exitCode = runCli('--bogus')

        then:
        exitCode == 2
        stderr().contains('Unknown option')
        stderr().contains('Usage:')
    }

    def 'an option that does not apply to validate exits 2'() {
        given:
        File puml = writePuml('valid.puml', VALID_PUML)

        when:
        int exitCode = runCli('validate', puml.path, '--token', '{}')

        then:
        exitCode == 2
        stderr().contains("Option '--token' is not applicable to subcommand 'validate'")
        stderr().contains('Usage:')
    }

    // --- top-level --help and --version ---------------------------------------------

    def '--help exits 0 and lists the subcommands and options'() {
        when:
        int exitCode = runCli('--help')

        then:
        exitCode == 0
        stdout().contains('Usage: plantflow')
        stdout().contains('validate')
        stdout().contains('--json')
    }

    def '--version exits 0 and prints the PlantFlow version'() {
        when:
        int exitCode = runCli('--version')

        then:
        exitCode == 0
        stdout().contains('1.0-SNAPSHOT')
    }

    // --- several matched options at once ----------------------------------------------

    def '--help together with another option still exits 0 and prints usage'() {
        when:
        int exitCode = runCli('--json', '--help')

        then:
        exitCode == 0
        stdout().contains('Usage: plantflow')
    }

    // --- validate: unreadable / unreadable-at-read-time files --------------------------

    def 'run exits 1 for a file that exists but cannot be read'() {
        given:
        File unreadable = stubFile(tempDir.resolve('secret.puml').toString(), true, false)

        when:
        int exitCode = new ValidateCommand().run(unreadable, false, outStream(), errStream())

        then:
        exitCode == 1
        stderr().contains('Cannot read file')
        stderr().contains('secret.puml')
    }

    def 'run exits 1 and reports the I/O error message when reading an existing file fails'() {
        given: 'a File that claims to be readable but whose path does not exist'
        File broken = stubFile(tempDir.resolve('gone.puml').toString(), true, true)

        when:
        int exitCode = new ValidateCommand().run(broken, false, outStream(), errStream())

        then:
        exitCode == 1
        stderr().contains('Validation error:')
        stderr().contains('No such file or directory')
    }

    def 'ioErrorMessage falls back to the exception class name when the I/O error has no message'() {
        expect:
        ValidateCommand.ioErrorMessage(new IOException('boom')) == 'boom'
        ValidateCommand.ioErrorMessage(new IOException()) == 'IOException'
    }

    // --- CliDefinition registry ---------------------------------------------------------

    def 'applicableOptions falls back to the global options for an unregistered subcommand'() {
        expect:
        new CliDefinition().applicableOptions('no-such-command') == (CliDefinition.GLOBAL_OPTIONS as Set)
    }

    def 'register makes a subcommand known together with its own and the global options'() {
        given:
        CliDefinition definition = new CliDefinition()

        when:
        definition.register('run', ['trace'])

        then:
        definition.isSubcommand('run')
        definition.subcommands().containsAll(['validate', 'run'])
        definition.applicableOptions('run') == (CliDefinition.GLOBAL_OPTIONS + 'trace') as Set
    }

    // --- validation paths unreachable through execute() (private seams via reflection) ---

    def 'requireValidInvocation rejects an unknown subcommand with a usage error'() {
        given:
        CliDefinition definition = new CliDefinition()
        CliBuilder cli = definition.newCli(errStream())
        OptionAccessor options = cli.parse(['frobnicate'] as String[])

        when:
        String result = invokeCli('requireValidInvocation', definition, options, [], cli, errStream())

        then:
        result == null
        stderr().contains("Unknown subcommand: 'frobnicate'")
        stderr().contains('Usage:')
    }

    def 'requireValidInvocation returns null for a missing subcommand'() {
        given:
        CliDefinition definition = new CliDefinition()
        CliBuilder cli = definition.newCli(errStream())
        OptionAccessor options = cli.parse([] as String[])

        when:
        String result = invokeCli('requireValidInvocation', definition, options, [], cli, errStream())

        then:
        result == null
        stderr().contains('Missing subcommand')
    }

    def 'requireValidInvocation returns null for an option that does not apply to the subcommand'() {
        given:
        CliDefinition definition = new CliDefinition()
        CliBuilder cli = definition.newCli(errStream())
        OptionAccessor options = cli.parse(['validate', 'flow.puml', '--token', '{}'] as String[])
        List<String> given = invokeCli('givenOptions', options)

        when:
        String result = invokeCli('requireValidInvocation', definition, options, given, cli, errStream())

        then:
        result == null
        stderr().contains("Option '--token' is not applicable to subcommand 'validate'")
    }

    def 'requireValidInvocation returns null for a missing <file.puml> argument'() {
        given:
        CliDefinition definition = new CliDefinition()
        CliBuilder cli = definition.newCli(errStream())
        OptionAccessor options = cli.parse(['validate'] as String[])

        when:
        String result = invokeCli('requireValidInvocation', definition, options, [], cli, errStream())

        then:
        result == null
        stderr().contains('Missing <file.puml>')
    }

    def 'requireValidInvocation returns null for an unexpected extra argument'() {
        given:
        CliDefinition definition = new CliDefinition()
        CliBuilder cli = definition.newCli(errStream())
        OptionAccessor options = cli.parse(['validate', 'a.puml', 'b.puml'] as String[])

        when:
        String result = invokeCli('requireValidInvocation', definition, options, [], cli, errStream())

        then:
        result == null
        stderr().contains("Unexpected argument: 'b.puml'")
    }

    def 'usageError reports the error and returns the usage exit code'() {
        given:
        CliDefinition definition = new CliDefinition()
        CliBuilder cli = definition.newCli(errStream())

        when:
        int exitCode = invokeCli('usageError', cli, errStream(), 'boom')

        then:
        exitCode == PlantFlowCli.EXIT_USAGE
        stderr().contains('error: boom')
        stderr().contains('Usage:')
    }

    def 'loadVersion falls back to "unknown" when the version resource is absent from the classpath'() {
        given: 'a class loader that hides plantflow-version.properties and loads its own copy of the CLI'
        URL[] urls = System.getProperty('java.class.path').split(File.pathSeparator)
                .collect { String entry -> new File(entry).toURI().toURL() }
        URLClassLoader loader = new URLClassLoader(urls, ClassLoader.platformClassLoader) {
            @Override
            URL getResource(String name) {
                return name.endsWith('plantflow-version.properties') ? null : super.getResource(name)
            }
        }

        when:
        Class<?> cliClass = Class.forName('eu.describeit.plantflow.cli.PlantFlowCli', true, loader)
        Method loadVersion = cliClass.getDeclaredMethod('loadVersion')
        loadVersion.accessible = true
        Object version = loadVersion.invoke(null)

        then:
        version == 'unknown'

        cleanup:
        loader.close()
    }

    def 'collectErrors returns a regular list for a valid diagram'() {
        given:
        File puml = writePuml('valid.puml', VALID_PUML)
        Method collectErrors = ValidateCommand.getDeclaredMethod('collectErrors', File)
        collectErrors.accessible = true

        when:
        Object result = collectErrors.invoke(null, puml)

        then: 'the empty result is an ArrayList, not Collections.emptyList()'
        result instanceof ArrayList
        (result as List).isEmpty()
    }

    def 'dispatch returns the usage exit code for an unknown subcommand'() {
        when:
        int exitCode = invokeCli('dispatch', 'frobnicate', 'flow.puml', false, outStream(), errStream())

        then:
        exitCode == PlantFlowCli.EXIT_USAGE
    }

    def 'givenOptions returns the dash-less long names of all matched options'() {
        given:
        CliDefinition definition = new CliDefinition()
        CliBuilder cli = definition.newCli(errStream())
        OptionAccessor options = cli.parse(['--json', '--version'] as String[])

        when:
        List<String> names = invokeCli('givenOptions', options)

        then:
        names == ['json', 'version']
    }

    // --- main() in a forked JVM (System.exit cannot run in-process) ---------------------

    def 'main exits 0 for --version and prints the fallback version when the version resource is absent'() {
        given: 'a classpath without the processed resources, so plantflow-version.properties is missing'
        String javaBin = System.getProperty('java.home') + '/bin/java'
        String agentArg = ManagementFactory.runtimeMXBean.inputArguments.find { String arg -> arg.startsWith('-javaagent:') }
        assert agentArg != null: 'test JVM must run with the JaCoCo agent so the forked run is recorded'
        String classpath = System.getProperty('java.class.path').split(File.pathSeparator)
                .findAll { String entry -> !entry.replace('\\', '/').contains('/resources/main') }
                .join(File.pathSeparator)

        when: 'the CLI main class runs in a forked JVM reusing the JaCoCo agent (appends to test.exec)'
        Process process = new ProcessBuilder(javaBin, agentArg, '-cp', classpath,
                'eu.describeit.plantflow.cli.PlantFlowCli', '--version')
                .redirectErrorStream(true)
                .start()
        String output = process.inputStream.getText('UTF-8')
        boolean finished = process.waitFor(60, TimeUnit.SECONDS)

        then:
        finished
        process.exitValue() == 0
        output.contains('plantflow unknown')
    }

    // --- helpers ---------------------------------------------------------------------

    private int runCli(String... args) {
        PlantFlowCli.execute(args as String[], new PrintStream(outBuffer), new PrintStream(errBuffer))
    }

    private String stdout() {
        outBuffer.toString('UTF-8')
    }

    private String stderr() {
        errBuffer.toString('UTF-8')
    }

    private File writePuml(String name, String content) {
        File file = tempDir.resolve(name).toFile()
        file.text = content
        return file
    }

    private PrintStream outStream() {
        new PrintStream(outBuffer)
    }

    private PrintStream errStream() {
        new PrintStream(errBuffer)
    }

    /** A File with stubbed isFile()/canRead(), e.g. to simulate an unreadable file. */
    private static File stubFile(String path, boolean isFile, boolean canRead) {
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

    /** Invokes a private static method of {@link PlantFlowCli} via reflection. */
    private static Object invokeCli(String name, Object... args) {
        Method method = PlantFlowCli.getDeclaredMethods().find { Method m -> m.name == name && m.parameterCount == args.length }
        assert method != null: "no private static method '${name}' with ${args.length} parameters on PlantFlowCli"
        method.accessible = true
        return method.invoke(null, args as Object[])
    }
}
