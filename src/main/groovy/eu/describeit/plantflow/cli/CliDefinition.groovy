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

    static final String OPT_HELP = 'help'
    static final String OPT_VERSION = 'version'
    static final String OPT_JSON = 'json'

    /** Options that apply to every subcommand. */
    static final List<String> GLOBAL_OPTIONS = [OPT_HELP, OPT_VERSION, OPT_JSON]

    private static final String FILE_ARG = '<file.puml>'
    private static final String USAGE_LINE = 'plantflow [options] <command> [file.puml]'
    private static final String ARG_JSON_VALUE = 'json'

    private final Map<String, Set<String>> subcommandOptions = [:]

    CliDefinition() {
        register(CMD_VALIDATE, [])
        register(CMD_INSPECT, [])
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
        cli.writer = new PrintWriter(err, true)
        return defineOptions(cli)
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
            classpath(longOpt: 'classpath', args: 1, argName: 'path', 'Extra classpath entries for handler discovery (run only)')
            token(longOpt: 'token', args: 1, argName: ARG_JSON_VALUE, 'Seed Token as inline JSON or @file (run only)')
            context(longOpt: 'context', args: 1, argName: ARG_JSON_VALUE, 'Initial Execution Context as inline JSON or @file (run only)')
            'max-steps'(longOpt: 'max-steps', args: 1, argName: 'N', 'Stop after N firings (run only)')
            trace(longOpt: 'trace', 'Print every Firing (run only)')
            cli
        }
    }

    private String footerText() {
        List<String> lines = subcommands().collect { String cmd -> "  ${cmd} ${FILE_ARG}" }
        return 'commands:\n' + lines.join('\n')
    }
}
