package eu.describeit.plantflow.cli

import groovy.cli.picocli.CliBuilder
import groovy.cli.picocli.OptionAccessor
import groovy.transform.CompileStatic
import picocli.CommandLine

import java.nio.file.Paths

/**
 * Entry point of the {@code plantflow} command-line tool.
 *
 * <p>{@link #execute(String[], PrintStream, PrintStream)} is the primary test
 * seam: it runs the CLI and returns the exit code (0 = success, 1 = diagram or
 * file error, 2 = usage error). {@link #main(String[])} only delegates to it
 * and calls {@code System.exit}.
 */
@CompileStatic
class PlantFlowCli {

    static final int EXIT_SUCCESS = 0
    static final int EXIT_FAILURE = 1
    static final int EXIT_USAGE = 2

    private static final int EXPECTED_POSITIONALS = 2
    private static final String VERSION_RESOURCE = 'plantflow-version.properties'
    private static final String UNKNOWN_VERSION = 'unknown'
    private static final String DASH_PREFIX = '^--'

    static void main(String[] args) {
        int exitCode = execute(args, System.out, System.err)
        System.exit(exitCode)
    }

    static int execute(String[] args, PrintStream out, PrintStream err) {
        CliDefinition definition = new CliDefinition()
        CliBuilder cli = definition.newCli(err)
        OptionAccessor options = cli.parse(args)
        if (options == null) {
            // CliBuilder already reported the parse error and usage on err
            return EXIT_USAGE
        }
        List<String> given = givenOptions(options)
        // An unknown subcommand is a usage error even when --help/--version is
        // present; a *missing* subcommand with --help/--version is top-level help.
        List<String> positionals = options.arguments()
        String firstPositional = positionals.isEmpty() ? null : positionals[0]
        if (firstPositional != null && !definition.isSubcommand(firstPositional)) {
            usageError(cli, err, "Unknown subcommand: '${firstPositional}'")
            return EXIT_USAGE
        }
        if (given.contains(CliDefinition.OPT_HELP)) {
            printUsage(cli, out)
            return EXIT_SUCCESS
        }
        if (given.contains(CliDefinition.OPT_VERSION)) {
            out.println("plantflow ${loadVersion()}")
            return EXIT_SUCCESS
        }
        String subcommand = requireValidInvocation(definition, options, given, cli, err)
        if (subcommand == null) {
            return EXIT_USAGE
        }
        String fileArg = positionals.size() > 1 ? positionals[1] : null
        return dispatch(subcommand, fileArg, options, out, err)
    }

    /** Names of the options given on the command line, without leading dashes. */
    private static List<String> givenOptions(OptionAccessor options) {
        List<String> names = []
        Iterator<CommandLine.Model.OptionSpec> specs = options.parseResult.matchedOptions().iterator()
        while (specs.hasNext()) {
            names << specs.next().longestName().replaceFirst(DASH_PREFIX, '')
        }
        return names
    }

    /**
     * Checks subcommand, option applicability and positional arguments.
     * Returns the subcommand, or null after reporting a usage error on err.
     */
    private static String requireValidInvocation(CliDefinition definition, OptionAccessor options,
                                                 List<String> given, CliBuilder cli, PrintStream err) {
        List<String> positionals = options.arguments()
        String subcommand = positionals.isEmpty() ? null : positionals[0]
        if (subcommand == null) {
            usageError(cli, err, 'Missing subcommand')
            return null
        }
        if (!definition.isSubcommand(subcommand)) {
            usageError(cli, err, "Unknown subcommand: '${subcommand}'")
            return null
        }
        String inapplicable = given.find { String name -> !definition.applicableOptions(subcommand).contains(name) }
        if (inapplicable != null) {
            usageError(cli, err, "Option '--${inapplicable}' is not applicable to subcommand '${subcommand}'")
            return null
        }
        String invalidKind = invalidKindOf(subcommand, options)
        if (invalidKind != null) {
            usageError(cli, err, "${CliDefinition.MSG_UNKNOWN_KIND}: '${invalidKind}' (expected '${RenderCommand.KIND_PLANTUML}' or '${RenderCommand.KIND_PETRINET}')")
            return null
        }
        int expected = expectedPositionals(subcommand)
        if (positionals.size() < expected) {
            usageError(cli, err, "Missing <file.puml> argument for subcommand '${subcommand}'")
            return null
        }
        if (positionals.size() > expected) {
            usageError(cli, err, "Unexpected argument: '${positionals[expected]}'")
            return null
        }
        return subcommand
    }

    /** Subcommand only when it takes no file argument ({@code serve}), else subcommand + <file.puml>. */
    private static int expectedPositionals(String subcommand) {
        return CliDefinition.takesFileArg(subcommand) ? EXPECTED_POSITIONALS : 1
    }

    /**
     * The {@code --kind} value when it is not one of the render kinds, else null;
     * null when the subcommand is not {@code render} or {@code --kind} was not given
     * (the default {@code plantuml} is applied in {@link #dispatch}).
     */
    private static String invalidKindOf(String subcommand, OptionAccessor options) {
        if (subcommand != CliDefinition.CMD_RENDER) {
            return null
        }
        String kind = CliOptions.optionValue(options, CliDefinition.OPT_KIND)
        return kind != null && !RenderCommand.KINDS.contains(kind) ? kind : null
    }

    private static int dispatch(String subcommand, String fileArg, OptionAccessor options, PrintStream out, PrintStream err) {
        boolean json = givenOptions(options).contains(CliDefinition.OPT_JSON)
        if (subcommand == CliDefinition.CMD_SERVE) {
            return ServeCommand.run(options, out, err)
        }
        File file = Paths.get(fileArg).toFile()
        switch (subcommand) {
            case CliDefinition.CMD_VALIDATE:
                return new ValidateCommand().run(file, json, out, err)
            case CliDefinition.CMD_INSPECT:
                return new InspectCommand().run(file, json, out, err)
            case CliDefinition.CMD_RUN:
                return RunCommand.run(file, options, json, out, err)
            case CliDefinition.CMD_RENDER:
                String kind = CliOptions.optionValue(options, CliDefinition.OPT_KIND) ?: RenderCommand.KIND_PLANTUML
                return new RenderCommand().run(file, kind, json, out, err)
            default:
                return EXIT_USAGE
        }
    }

    private static int usageError(CliBuilder cli, PrintStream err, String message) {
        err.println("error: ${message}")
        printUsage(cli, err)
        return EXIT_USAGE
    }

    private static void printUsage(CliBuilder cli, PrintStream stream) {
        cli.writer = new PrintWriter(stream, true)
        cli.usage()
    }

    private static String loadVersion() {
        InputStream stream = PlantFlowCli.getResourceAsStream(VERSION_RESOURCE)
        if (stream == null) {
            return UNKNOWN_VERSION
        }
        Properties properties = new Properties()
        stream.withCloseable { InputStream s -> properties.load(s) }
        return properties.getProperty('version', UNKNOWN_VERSION)
    }
}
