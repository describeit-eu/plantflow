package eu.describeit.plantflow.cli

import groovy.cli.picocli.CliBuilder
import groovy.transform.CompileDynamic

/**
 * Central definition of the plantflow CLI: a single {@link CliBuilder} that
 * knows every option, plus the registry mapping each subcommand to the
 * options that apply to it. Later subcommands register their options through
 * {@link #register(String, List)}.
 *
 * Marked {@code @CompileDynamic} because the CliBuilder option DSL is
 * dynamic by nature.
 */
@CompileDynamic
class CliDefinition {

    static final String CMD_VALIDATE = 'validate'
    static final String CMD_INSPECT = 'inspect'
    static final String CMD_RUN = 'run'
    static final String CMD_RENDER = 'render'
    static final String CMD_SERVE = 'serve'

    static final String OPT_HELP = 'help'
    static final String OPT_VERSION = 'version'
    static final String OPT_JSON = 'json'
    static final String OPT_CLASSPATH = 'classpath'
    static final String OPT_TOKEN = 'token'
    static final String OPT_CONTEXT = 'context'
    static final String OPT_MAX_STEPS = 'max-steps'
    static final String OPT_TRACE = 'trace'
    static final String OPT_HOST = 'host'
    static final String OPT_PORT = 'port'
    static final String OPT_KIND = 'kind'

    /** The usage-error message for an unknown {@code --kind} value (render only, spec #90). */
    static final String MSG_UNKNOWN_KIND = 'Unknown --kind value'

    /** Options that apply to every subcommand. */
    static final List<String> GLOBAL_OPTIONS = [OPT_HELP, OPT_VERSION, OPT_JSON]

    /** Options that only apply to {@code run} (spec #63). */
    static final List<String> RUN_ONLY_OPTIONS = [OPT_CLASSPATH, OPT_TOKEN, OPT_CONTEXT, OPT_MAX_STEPS, OPT_TRACE]

    /** Options that only apply to {@code serve} (ticket #83, the Render Server). */
    static final List<String> SERVE_ONLY_OPTIONS = [OPT_HOST, OPT_PORT]

    /** Options that only apply to {@code render} (spec #90, ticket #93). */
    static final List<String> RENDER_ONLY_OPTIONS = [OPT_KIND]

    private static final String FILE_ARG = '<file.puml>'
    private static final String USAGE_LINE = 'plantflow [options] <command> [file.puml]'
    private static final String ARG_JSON_VALUE = 'json'
    private static final String ARG_NUMBER = 'N'
    private static final String ARG_KIND = 'kind'

    /**
     * Whether {@code subcommand} takes a {@code <file.puml>} positional argument.
     * {@code serve} takes none (it starts the Render Server); every other
     * subcommand takes exactly one. This is the single predicate behind both the
     * usage footer ({@link #fileArgOf}) and the positional-argument check in
     * {@link PlantFlowCli}.
     */
    static boolean takesFileArg(String subcommand) {
        return subcommand != CMD_SERVE
    }

    private final Map<String, Set<String>> subcommandOptions = [:]

    CliDefinition() {
        register(CMD_VALIDATE, [])
        register(CMD_INSPECT, [])
        register(CMD_RUN, RUN_ONLY_OPTIONS)
        register(CMD_RENDER, RENDER_ONLY_OPTIONS)
        register(CMD_SERVE, SERVE_ONLY_OPTIONS)
    }

    /**
     * Registers a subcommand together with the options that apply to it.
     * Global options (help, version, json) always apply.
     */
    void register(String subcommand, List<String> options) {
        subcommandOptions[subcommand] = (GLOBAL_OPTIONS + options) as Set
    }

    boolean isSubcommand(String name) {
        subcommandOptions.containsKey(name)
    }

    List<String> subcommands() {
        subcommandOptions.keySet().toList()
    }

    Set<String> applicableOptions(String subcommand) {
        subcommandOptions[subcommand] ?: (GLOBAL_OPTIONS as Set)
    }

    /** Builds the single CliBuilder; parse/usage output goes to {@code err}. */
    CliBuilder newCli(PrintStream err) {
        CliBuilder cli = new CliBuilder(usage: USAGE_LINE, footer: footerText())
        cli.stopAtNonOption = false
        // picocli's own @argfile expansion would mangle '--token @file' values;
        // the CLI reads @files itself (run-only options).
        cli.expandArgumentFiles = false
        cli.writer = new PrintWriter(err, true)
        return defineOptions(cli)
    }

    /** The {@code <file.puml>} suffix of {@code cmd} in the usage footer, empty when it takes no file. */
    private static String fileArgOf(String cmd) {
        return takesFileArg(cmd) ? " ${FILE_ARG}" : ''
    }

    /**
     * Registers every option on the builder. The closure returns the builder
     * itself: {@code with} propagates the closure result, so the return value
     * stays observable (a discarded closure return would be an equivalent
     * Pitest mutant no test can kill).
     */
    private static CliBuilder defineOptions(CliBuilder cli) {
        return cli.with {
            h(longOpt: OPT_HELP, 'Print this usage message and exit')
            v(longOpt: OPT_VERSION, 'Print the PlantFlow version and exit')
            json(longOpt: OPT_JSON, 'Print output as one pretty-printed JSON document')
            classpath(longOpt: OPT_CLASSPATH, args: 1, argName: 'path', 'Extra classpath entries for handler discovery (run only)')
            token(longOpt: OPT_TOKEN, args: 1, argName: ARG_JSON_VALUE, 'Seed Token as inline JSON or @file (run only)')
            context(longOpt: OPT_CONTEXT, args: 1, argName: ARG_JSON_VALUE, 'Initial Execution Context as inline JSON or @file (run only)')
            'max-steps'(longOpt: OPT_MAX_STEPS, args: 1, argName: ARG_NUMBER, 'Stop after N firings (run only)')
            trace(longOpt: OPT_TRACE, 'Print every Firing (run only)')
            host(longOpt: OPT_HOST, args: 1, argName: OPT_HOST, "Host the Render Server binds to (serve only, default ${ServeCommand.DEFAULT_HOST})")
            'port'(longOpt: OPT_PORT, args: 1, argName: ARG_NUMBER, "Port the Render Server binds to (serve only, default ${ServeCommand.DEFAULT_PORT})")
            kind(longOpt: OPT_KIND, args: 1, argName: ARG_KIND, 'Diagram kind to render: plantuml (default) or petrinet (render only)')
            cli
        }
    }

    private String footerText() {
        List<String> lines = subcommands().collect { String cmd -> "  ${cmd}${fileArgOf(cmd)}" }
        return 'commands:\n' + lines.join('\n')
    }
}
