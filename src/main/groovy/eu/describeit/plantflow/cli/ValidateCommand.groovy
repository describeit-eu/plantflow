package eu.describeit.plantflow.cli

import eu.describeit.plantflow.ActivityDiagramParser
import groovy.transform.CompileStatic

/**
 * The {@code validate <file.puml>} subcommand: parses and validates an
 * Activity Diagram and reports the same messages as {@code DiagramValidator}.
 * Exit 0 when valid, 1 when the diagram is invalid or the file cannot be read.
 */
@CompileStatic
class ValidateCommand {

    private static final String MSG_VALID = 'Diagram is valid'
    private static final String MSG_INVALID = 'Validation error'

    /**
     * The message of an I/O error, falling back to the exception class name
     * when the error carries no message. Package-private so specs can cover
     * the fallback directly (JDK file APIs never throw a messageless IOException).
     */
    static String ioErrorMessage(IOException e) {
        return e.message ?: e.class.simpleName
    }

    int run(File file, boolean json, PrintStream out, PrintStream err) {
        CliOutput cli = new CliOutput(json, out, err)
        if (!file.isFile() || !file.canRead()) {
            return cli.reportUnreadableFile(file)
        }
        List<String> errors = collectErrors(file)
        if (errors.isEmpty()) {
            printValid(file, cli)
            return PlantFlowCli.EXIT_SUCCESS
        }
        printInvalid(errors, cli)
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

    private static void printValid(File file, CliOutput cli) {
        cli.emit([valid: true, errors: []]) {
            cli.out.println("${MSG_VALID}: ${file.name}")
        }
    }

    private static void printInvalid(List<String> errors, CliOutput cli) {
        cli.emit([valid: false, errors: errors]) {
            errors.each { String error -> cli.err.println("${MSG_INVALID}: ${error}") }
        }
    }
}
