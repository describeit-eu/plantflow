package eu.describeit.plantflow.cli

import eu.describeit.plantflow.restapi.RenderServer
import eu.describeit.plantflow.restapi.RenderServerSpecSupport
import groovy.cli.picocli.OptionAccessor

/**
 * Shared base for the {@code serve}-command specs (ticket #83, ADR-0013): the
 * server-side helpers of the restapi subproject's {@link RenderServerSpecSupport}
 * plus the {@code serve} seams — the listening-address line, {@code serve} arg
 * parsing with the real {@link CliDefinition}, forked {@code serve} JVMs, and
 * running {@code serve} on an interrupted thread. The forked-JVM helpers come
 * from {@link CliSpecSupport} (same package).
 */
abstract class ServeSpecSupport extends RenderServerSpecSupport {

    /** The stdout prefix of the {@code serve} listening-address line. */
    protected static final String LISTENING_PREFIX = 'Render Server listening on '

    protected ByteArrayOutputStream outBuffer
    protected ByteArrayOutputStream errBuffer

    /** Forked {@code serve} processes started via {@link #forkServe}, killed again in {@code cleanup}. */
    private final List<Process> forkedProcesses = []

    def setup() {
        outBuffer = new ByteArrayOutputStream()
        errBuffer = new ByteArrayOutputStream()
    }

    def cleanup() {
        forkedProcesses.each { Process process -> CliSpecSupport.killProcess(process) }
        forkedProcesses.clear()
    }

    // --- driving the CLI ------------------------------------------------------------

    protected int runCli(String... args) {
        PlantFlowCli.execute(args as String[], outStream(), errStream())
    }

    /** Parses CLI args with the real {@link CliDefinition}, returning the OptionAccessor. */
    protected OptionAccessor parseArgs(String... args) {
        new CliDefinition().newCli(errStream()).parse(args as String[])
    }

    protected String stdout() {
        outBuffer.toString('UTF-8')
    }

    protected String stderr() {
        errBuffer.toString('UTF-8')
    }

    protected PrintStream outStream() {
        new PrintStream(outBuffer)
    }

    protected PrintStream errStream() {
        new PrintStream(errBuffer)
    }

    /** Asserts the common shape of a usage error: exit code 2, the given messages and the usage on stderr. */
    protected void assertUsageError(int exitCode, String... expectedMessages) {
        assert exitCode == PlantFlowCli.EXIT_USAGE
        expectedMessages.each { String message -> assert stderr().contains(message) }
        assert stderr().contains('Usage:')
    }

    // --- serve seams --------------------------------------------------------------------------

    /** Parses {@code serve} plus {@code extraArgs} with the real {@link CliDefinition} (see {@link #parseArgs}). */
    protected OptionAccessor parseServeArgs(String... extraArgs) {
        return parseArgs((['serve'] + extraArgs.toList()) as String[])
    }

    /**
     * Runs {@code body} with the current thread's interrupt flag set (cleared again
     * afterwards), so blocking seams return immediately; returns the body's result.
     */
    protected static Object withInterruptFlag(Closure<?> body) {
        Thread.currentThread().interrupt()
        try {
            return body.call()
        } finally {
            Thread.interrupted()
        }
    }

    /**
     * Runs {@code serve} (plus {@code extraArgs}) on the current, already interrupted
     * thread, so {@link ServeCommand#run} returns right after starting the server;
     * returns the exit code and clears the interrupt flag again.
     */
    protected int runServeOnInterruptedThread(String... extraArgs) {
        OptionAccessor options = parseServeArgs(extraArgs)
        return withInterruptFlag { ServeCommand.run(options, outStream(), errStream()) } as int
    }

    /**
     * A forked {@code serve} JVM together with the listening address it printed.
     * The process is killed again in {@code cleanup}.
     */
    protected static final class ForkedServe {
        final Process process
        final String address

        ForkedServe(Process process, String address) {
            this.process = process
            this.address = address
        }
    }

    /**
     * Forks {@code serve --port 0} (plus {@code extraArgs}) in a new JVM, waits for
     * its listening-address line and returns the process and the address; the
     * process is killed again in {@code cleanup}.
     */
    protected ForkedServe forkServe(String... extraArgs) {
        return forkServeWithEnv(Collections.emptyMap(), extraArgs)
    }

    /**
     * Like {@link #forkServe}, with extra environment variables for the forked JVM
     * (e.g. an operator-set {@code PLANTUML_SECURITY_PROFILE}).
     */
    protected ForkedServe forkServeWithEnv(Map<String, String> env, String... extraArgs) {
        Process process = CliSpecSupport.forkCli(env, (['serve', '--port', '0'] + extraArgs.toList()) as String[])
        forkedProcesses << process
        try {
            return new ForkedServe(process, readListeningAddress(process))
        } catch (Throwable failure) {
            forkedProcesses.remove(process)
            CliSpecSupport.killProcess(process)
            throw failure
        }
    }

    /** The listening address carried by {@code line}, or null when the line is not the listening-address line. */
    protected static String listeningAddressFrom(String line) {
        return line != null && line.startsWith(LISTENING_PREFIX) ? line.substring(LISTENING_PREFIX.length()).trim() : null
    }

    /** Polls stdout until the {@code serve} listening-address line appears and returns the address. */
    protected String waitForListeningAddress(long timeoutMillis) {
        long deadline = System.currentTimeMillis() + timeoutMillis
        while (System.currentTimeMillis() < deadline) {
            String out
            synchronized (outBuffer) {
                out = outBuffer.toString('UTF-8')
            }
            String address = out.readLines().findResult { String line -> listeningAddressFrom(line) }
            if (address != null) {
                return address
            }
            Thread.sleep(50)
        }
        throw new AssertionError("no listening address printed within ${timeoutMillis} ms; stdout so far: ${stdout()}")
    }

    /** Reads the stdout lines of a forked {@code serve} process until the listening-address line appears. */
    private static String readListeningAddress(Process process) {
        BufferedReader reader = new BufferedReader(new InputStreamReader(process.inputStream, 'UTF-8'))
        String line = reader.readLine()
        while (line != null && listeningAddressFrom(line) == null) {
            line = reader.readLine()
        }
        String address = listeningAddressFrom(line)
        assert address != null: 'the forked serve process printed no listening address (exit or hang)'
        return address
    }
}
