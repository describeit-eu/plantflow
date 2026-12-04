package eu.describeit.plantflow.cli

import eu.describeit.plantflow.cli.RunOptionsParser.UsageError
import eu.describeit.plantflow.cli.server.RenderServer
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
        String host = CliOptions.optionValue(options, CliDefinition.OPT_HOST) ?: DEFAULT_HOST
        int port
        try {
            port = parsePort(CliOptions.optionValue(options, CliDefinition.OPT_PORT))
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

    /**
     * Blocks until the JVM shuts down (Ctrl+C runs the shutdown hook, which
     * stops the server and releases the latch) or the thread is interrupted.
     * Returns the registered shutdown hook, so the specs can prove the
     * registration with {@link Runtime#removeShutdownHook} and unregister it
     * again. Package-private seam like {@link #awaitStopped}.
     */
    static Thread blockUntilInterrupted(RenderServer server) {
        CountDownLatch stopped = new CountDownLatch(1)
        Thread hook = shutdownHook(server, stopped)
        Runtime.getRuntime().addShutdownHook(hook)
        awaitStopped(stopped, server)
        return hook
    }

    /**
     * Awaits {@code stopped} (counted down by the shutdown hook at JVM exit); when
     * the thread is interrupted instead, stops the server directly. Package-private
     * seam so the specs can drive both the count-down and the interrupt path.
     */
    static void awaitStopped(CountDownLatch stopped, RenderServer server) {
        try {
            stopped.await()
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt()
            server.stop()
        }
    }

    /**
     * The JVM shutdown hook of {@link #blockUntilInterrupted}: stops the server
     * and releases {@code stopped}. Package-private seam so the specs can run
     * the hook body without ending the test JVM.
     *
     * The hook body is an anonymous {@link Runnable}, not a Groovy closure, on
     * purpose: a closure's {@code doCall} ends in a {@code null} return, which
     * is an equivalent (unkillable) mutation-testing mutant, while a
     * {@code void run()} has no return value to mutate.
     */
    static Thread shutdownHook(RenderServer server, CountDownLatch stopped) {
        return new Thread(new Runnable() {
            @Override
            void run() {
                server.stop()
                stopped.countDown()
            }
        })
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
                // DIGITS_ONLY already guarantees value >= 0 == MIN_PORT, so only the upper bound can fail
                if (value <= MAX_PORT) {
                    return value
                }
            } catch (NumberFormatException ignored) {
                // digits beyond the int range: fall through to the usage error
            }
        }
        throw new UsageError("--${CliDefinition.OPT_PORT} must be an integer between ${MIN_PORT} and ${MAX_PORT}, got '${raw}'")
    }
}
