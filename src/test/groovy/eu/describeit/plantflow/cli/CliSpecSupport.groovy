package eu.describeit.plantflow.cli

import eu.describeit.plantflow.Marshaller
import spock.lang.Specification
import spock.lang.TempDir

import java.nio.file.Path

/**
 * Shared base for the CLI behavioural specs. Drives the primary test seam
 * {@code PlantFlowCli.execute(args, out, err)} with .puml files in a temp
 * directory and offers stdout/stderr/JSON assertion helpers.
 */
abstract class CliSpecSupport extends Specification {

    @TempDir
    Path tempDir

    protected ByteArrayOutputStream outBuffer
    protected ByteArrayOutputStream errBuffer

    def setup() {
        outBuffer = new ByteArrayOutputStream()
        errBuffer = new ByteArrayOutputStream()
    }

    protected int runCli(String... args) {
        PlantFlowCli.execute(args as String[], new PrintStream(outBuffer), new PrintStream(errBuffer))
    }

    protected File writePuml(String name, String content) {
        File file = tempDir.resolve(name).toFile()
        file.text = content
        return file
    }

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

    /** Asserts the common shape of a usage error: exit code 2, the given messages and the usage on stderr. */
    protected void assertUsageError(int exitCode, String... expectedMessages) {
        assert exitCode == PlantFlowCli.EXIT_USAGE
        expectedMessages.each { String message -> assert stderr().contains(message) }
        assert stderr().contains('Usage:')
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
