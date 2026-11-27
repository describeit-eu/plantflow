package eu.describeit.plantflow.cli

import eu.describeit.plantflow.ActivityDiagramParser
import eu.describeit.plantflow.Marshaller
import groovy.transform.CompileStatic

/**
 * The {@code validate <file.puml>} subcommand: parses and validates an
 * Activity Diagram and reports the same messages as {@code DiagramValidator}.
 * Exit 0 when valid, 1 when the diagram is invalid or the file cannot be read.
 */
@CompileStatic
class ValidateCommand {

    private static final String ERR_UNREADABLE = 'Cannot read file'
    private static final String MSG_VALID = 'Diagram is valid'
    private static final String MSG_INVALID = 'Validation error'

    int run(File file, boolean json, PrintStream out, PrintStream err) {
        if (!file.isFile() || !file.canRead()) {
            return reportUnreadableFile(file, json, out, err)
        }
        List<String> errors = collectErrors(file)
        if (errors.isEmpty()) {
            printValid(file, json, out)
            return PlantFlowCli.EXIT_SUCCESS
        }
        printInvalid(errors, json, out, err)
        return PlantFlowCli.EXIT_FAILURE
    }

    private static List<String> collectErrors(File file) {
        try {
            new ActivityDiagramParser().parse(file)
            return []
        } catch (IllegalArgumentException e) {
            return [e.message]
        } catch (IOException e) {
            return [ioErrorMessage(e)]
        }
    }

    /**
     * The message of an I/O error, falling back to the exception class name
     * when the error carries no message. Package-private so specs can cover
     * the fallback directly (JDK file APIs never throw a messageless IOException).
     */
    static String ioErrorMessage(IOException e) {
        return e.message ?: e.class.simpleName
    }

    private static void printValid(File file, boolean json, PrintStream out) {
        emit([valid: true, errors: []], json, out) {
            out.println("${MSG_VALID}: ${file.name}")
        }
    }

    private static void printInvalid(List<String> errors, boolean json, PrintStream out, PrintStream err) {
        emit([valid: false, errors: errors], json, out) {
            errors.each { String error -> err.println("${MSG_INVALID}: ${error}") }
        }
    }

    /**
     * Emits one result: the payload as a pretty-printed JSON document on out in
     * --json mode, otherwise runs the text fallback.
     */
    private static void emit(Map<String, Object> payload, boolean json, PrintStream out, Closure<?> textFallback) {
        if (json) {
            out.println(Marshaller.toJson(payload, true))
        } else {
            textFallback.call()
        }
    }

    private int reportUnreadableFile(File file, boolean json, PrintStream out, PrintStream err) {
        String message = "${ERR_UNREADABLE}: '${file.path}'"
        emit([error: message], json, out) {
            err.println(message)
        }
        return PlantFlowCli.EXIT_FAILURE
    }
}
