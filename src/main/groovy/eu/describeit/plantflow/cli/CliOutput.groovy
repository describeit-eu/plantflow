package eu.describeit.plantflow.cli

import eu.describeit.plantflow.Marshaller
import groovy.transform.CompileStatic

/**
 * The output channel of one subcommand invocation: the {@code --json} flag
 * bundled with the out/err streams, so the commands no longer thread the
 * {@code (json, out, err)} data clump through every helper. One instance
 * emits exactly one result document per invocation.
 *
 * <p>{@link #emit(Map, Closure)} prints the payload as a pretty-printed JSON
 * document on out in {@code --json} mode, otherwise runs the text fallback
 * (usually on err for errors, on out for results). The shared error shapes
 * (unreadable file, single validation error, usage error) live here too.
 */
@CompileStatic
class CliOutput {

    private static final String ERR_UNREADABLE = 'Cannot read file'
    private static final String MSG_INVALID = 'Validation error'
    private static final String MSG_PREFIX = 'error: '
    private static final String ERR_KEY = 'error'

    final boolean json
    final PrintStream out
    final PrintStream err

    CliOutput(boolean json, PrintStream out, PrintStream err) {
        this.json = json
        this.out = out
        this.err = err
    }

    /**
     * Emits one result: the payload as a pretty-printed JSON document on out in
     * --json mode, otherwise runs the text fallback.
     */
    void emit(Map<String, Object> payload, Closure<?> textFallback) {
        if (json) {
            out.println(Marshaller.toJson(payload, true))
        } else {
            textFallback.call()
        }
    }

    /** Reports an unreadable input file; returns the failure exit code. */
    int reportUnreadableFile(File file) {
        String message = "${ERR_UNREADABLE}: '${file.path}'"
        emit([(ERR_KEY): message]) {
            err.println(message)
        }
        return PlantFlowCli.EXIT_FAILURE
    }

    /** Reports one validation error; returns the failure exit code. */
    int reportInvalid(String message) {
        emit([(ERR_KEY): message]) {
            err.println("${MSG_INVALID}: ${message}")
        }
        return PlantFlowCli.EXIT_FAILURE
    }

    /** Reports a usage error (exit 2) of the subcommand's own options; returns the usage exit code. */
    int reportUsage(String message) {
        emit([(ERR_KEY): message]) {
            err.println("${MSG_PREFIX}${message}")
        }
        return PlantFlowCli.EXIT_USAGE
    }
}
