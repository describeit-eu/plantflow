package eu.describeit.plantflow.cli

import eu.describeit.plantflow.cli.RunOptionsParser.UsageError
import groovy.cli.picocli.OptionAccessor
import groovy.transform.CompileStatic

import java.util.concurrent.CountDownLatch

/**
 * The {@code serve} subcommand (ticket #83, ADR-0013): starts the Render
 * Server on {@code --host}/{@code --port} (defaults {@value #DEFAULT_HOST}:
 * {@value #DEFAULT_PORT}), prints the listening address and runs until the
 * JVM is interrupted (Ctrl+C). Render only — no Activity Diagram Parser
 * validation. An invalid {@code --port} is a usage error (exit 2); a bind
 * failure exits 1 with the reason.
 */
@CompileStatic
class ServeCommand {

    static final String DEFAULT_HOST = '127.0.0.1'
    static final int DEFAULT_PORT = 8080

    private static final int MIN_PORT = 0
    private static final int MAX_PORT = 65_535
    private static final String DIGITS_ONLY = /\d+/
    private static final String MSG_LISTENING = 'Render Server listening on '
    private static final String MSG_BIND_FAILED = 'Cannot start the Render Server on '

    /**
     * Starts the Render Server and blocks until interrupted. Returns the exit
     * code: 0 after a clean shutdown, 2 for an invalid {@code --port}, 1 when
     * the address cannot be bound.
     */
    static int run(OptionAccessor options, PrintStream out, PrintStream err) {
        String host = optionValue(options, CliDefinition.OPT_HOST) ?: DEFAULT_HOST
        int port
        try {
            port = parsePort(optionValue(options, CliDefinition.OPT_PORT))
        } catch (UsageError e) {
            return new CliOutput(false, out, err).reportUsage(e.message)
        }
        RenderServer server
        try {
            server = new RenderServer(host, port)
            server.start()
        } catch (IOException e) {
            err.println("error: ${MSG_BIND_FAILED}http://${host}:${port} (${ValidateCommand.ioErrorMessage(e)})")
            return PlantFlowCli.EXIT_FAILURE
        }
        out.println("${MSG_LISTENING}${server.address}")
        blockUntilInterrupted(server)
        return PlantFlowCli.EXIT_SUCCESS
    }

    /** The {@code --port} value: default 8080, else an integer in [0, 65535] (0 = ephemeral). */
    private static int parsePort(String raw) {
        if (raw == null) {
            return DEFAULT_PORT
        }
        String trimmed = raw.trim()
        if (trimmed ==~ DIGITS_ONLY) {
            try {
                int value = Integer.parseInt(trimmed)
                if (value >= MIN_PORT && value <= MAX_PORT) {
                    return value
                }
            } catch (NumberFormatException ignored) {
                // digits beyond the int range: fall through to the usage error
            }
        }
        throw new UsageError("--${CliDefinition.OPT_PORT} must be an integer between ${MIN_PORT} and ${MAX_PORT}, got '${raw}'")
    }

    private static String optionValue(OptionAccessor options, String name) {
        if (!options.parseResult.hasMatchedOption(name)) {
            return null
        }
        Object value = options.parseResult.matchedOptionValue(name, null)
        return value == null ? null : value.toString()
    }

    /**
     * Blocks until the JVM shuts down (Ctrl+C runs the shutdown hook, which
     * stops the server and releases the latch) or the thread is interrupted.
     */
    private static void blockUntilInterrupted(RenderServer server) {
        CountDownLatch stopped = new CountDownLatch(1)
        Runtime.getRuntime().addShutdownHook(new Thread({ ->
            server.stop()
            stopped.countDown()
        } as Runnable))
        try {
            stopped.await()
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt()
            server.stop()
        }
    }
}
