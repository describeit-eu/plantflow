package eu.describeit.plantflow.cli

import eu.describeit.plantflow.DiagramValidator
import eu.describeit.plantflow.Marshaller
import spock.lang.Specification
import spock.lang.Subject
import spock.lang.TempDir
import spock.lang.Unroll

import java.nio.file.Path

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
}
