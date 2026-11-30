package eu.describeit.plantflow.cli

import eu.describeit.plantflow.ActivityDiagramParser
import eu.describeit.plantflow.ExecutionContext
import eu.describeit.plantflow.HandlerProvider
import eu.describeit.plantflow.HandlerProviders
import eu.describeit.plantflow.HandlerRegistry
import eu.describeit.plantflow.Marshaller
import eu.describeit.plantflow.PlantFlow
import eu.describeit.plantflow.RequiredLabels
import eu.describeit.plantflow.cli.RunOptionsParser.Params
import eu.describeit.plantflow.cli.RunOptionsParser.UsageError
import eu.describeit.plantflow.engine.Marking
import eu.describeit.plantflow.engine.PetriNetStructure
import eu.describeit.plantflow.engine.Place
import eu.describeit.plantflow.engine.Token
import eu.describeit.plantflow.engine.Transition
import groovy.cli.picocli.OptionAccessor
import groovy.transform.CompileStatic

import java.nio.file.Paths

/**
 * The {@code run <file.puml>} subcommand: executes an Activity Diagram from the
 * Start Place to the End Place with every discovered Handler Provider
 * registered into one {@link HandlerRegistry}. Before anything fires, the
 * required labels from {@link RequiredLabels} are checked against the registry;
 * every missing label is reported at once and the run exits 1. The CLI then
 * calls {@link PlantFlow#step()} itself until no Transition is enabled (or
 * {@code --max-steps} is reached, reported with the current Marking);
 * {@code runUntilEnd} is not used.
 *
 * <p>Text output prints the End Place Token(s) with payload, id and timestamp,
 * then the final Execution Context variables; {@code --json} emits one document
 * {@code {endTokens, context}}. With {@code --trace} every Firing is recorded as
 * {@code {transition, consumed, produced}} (see {@link FiringTrace}) and printed
 * in execution order in text mode or added as a {@code firings} list in
 * {@code --json} mode. Errors exit 1 and are JSON documents in {@code --json} mode.
 */
@CompileStatic
class RunCommand {

    /** Default firing limit, a safety net against cycling nets (spec #63). */
    static final int DEFAULT_MAX_STEPS = 10_000

    private static final String ERR_KEY = 'error'
    private static final String MSG_MISSING = 'Missing handler labels'
    private static final String PREFIX_GUARD = '  missing guard: '
    private static final String PREFIX_ACTION = '  missing action: '
    private static final String MSG_LIMIT = 'Step limit reached'
    private static final String NONE = '(none)'
    private static final String EMPTY = '(empty)'

    static int run(File file, OptionAccessor options, boolean json, PrintStream out, PrintStream err) {
        CliOutput cli = new CliOutput(json, out, err)
        Params params
        try {
            params = RunOptionsParser.parse(options)
        } catch (UsageError e) {
            return cli.reportUsage(e.message)
        }
        if (!file.isFile() || !file.canRead()) {
            return cli.reportUnreadableFile(file)
        }
        PetriNetStructure net
        try {
            net = new ActivityDiagramParser().parse(file)
        } catch (IllegalArgumentException e) {
            return cli.reportInvalid(e.message)
        } catch (IOException e) {
            return cli.reportInvalid(ValidateCommand.ioErrorMessage(e))
        }
        try {
            params.registry = registerProviders(params)
        } catch (RecordingHandlerRegistry.DuplicateLabelException e) {
            return reportDuplicateLabel(e, cli)
        }
        RequiredLabels required = RequiredLabels.collect(net)
        List<String> missingGuards = required.guards.findAll { String label -> !params.registry.hasGuard(label) }
        List<String> missingActions = required.actions.findAll { String label -> !params.registry.hasAction(label) }
        if (!missingGuards.isEmpty() || !missingActions.isEmpty()) {
            return reportMissingLabels(missingGuards, missingActions, cli)
        }
        return executeAndReport(net, params, cli)
    }

    // --- provider discovery (ticket #71: --classpath; ticket #72: duplicate-label detection) ---

    /**
     * Registers every discovered Handler Provider into a fresh
     * {@link RecordingHandlerRegistry}. With {@code --classpath} entries,
     * discovery runs against a child {@link URLClassLoader} whose parent is the
     * CLI's class loader, so the entries' {@code META-INF/services} files are
     * found in addition to the default class path; without the option the
     * default class loader is used (unchanged behaviour). The child loader is
     * deliberately not closed: the registered handlers may still load classes
     * from it during the run.
     *
     * <p>Each provider's {@code register(registry)} call runs against the
     * recording view, so a label already taken by a DIFFERENT provider fails
     * the run before anything fires with a {@code DuplicateLabelException}
     * (ticket #72); {@link HandlerRegistry} itself keeps overwriting silently.
     */
    private static HandlerRegistry registerProviders(Params params) {
        ClassLoader providerLoader = classpathClassLoader(params.classpathEntries)
        RecordingHandlerRegistry registry = new RecordingHandlerRegistry()
        List<HandlerProvider> providers = providerLoader != null ? HandlerProviders.discover(providerLoader) : HandlerProviders.discover()
        for (HandlerProvider provider : providers) {
            registry.registerProvider(provider)
        }
        return registry
    }

    /** A child {@link URLClassLoader} over the {@code --classpath} entries, or null when none were given. */
    private static ClassLoader classpathClassLoader(List<String> entries) {
        if (entries.isEmpty()) {
            return null
        }
        URL[] urls = entries.collect { String entry -> Paths.get(entry).toUri().toURL() }
        return new URLClassLoader(urls, RunCommand.classLoader)
    }

    // --- execution ---------------------------------------------------------------------

    private static int executeAndReport(PetriNetStructure net, Params params, CliOutput cli) {
        PlantFlow flow = new PlantFlow(net, params.registry, params.context)
        flow.seedToken(params.seedToken)
        List<Map<String, Object>> firings = params.trace ? [] : null
        try {
            long steps = runLoop(flow, net, params.maxSteps, firings)
            if (steps >= params.maxSteps && selectTransition(flow, net) != null) {
                return reportStepLimit(params.maxSteps, flow, net, cli)
            }
        } catch (HandlerFailure failure) {
            return reportHandlerFailure(failure.transition, failure.cause, cli)
        }
        printResult(flow, cli, firings)
        return PlantFlowCli.EXIT_SUCCESS
    }

    /**
     * Calls {@link PlantFlow#step()} until no Transition is enabled or the
     * firing limit is reached. A handler exception is wrapped in a
     * {@link HandlerFailure} naming the Transition that was being fired.
     *
     * <p>Guard purity assumption (spec #63's mirror design): the loop
     * pre-scans the enabled Transitions via {@link #selectTransition} and then
     * {@code step()} re-evaluates the same guards, so every guard is
     * evaluated twice per firing. Guards must therefore be pure predicates
     * over the Execution Context and the consumed Tokens, with no side
     * effects, or the two evaluations could disagree.
     *
     * <p>When {@code firings} is non-null ({@code --trace}), each step is
     * recorded through {@link FiringTrace#record} by diffing the Marking
     * around the step; the pre-scanned Transition is the one {@code step()}
     * fires, so the CLI picks the Enabled Transition and reports it itself.
     */
    @SuppressWarnings(['CatchException', 'IllegalCatch'])
    private static long runLoop(PlantFlow flow, PetriNetStructure net, long maxSteps, List<Map<String, Object>> firings) {
        long steps = 0
        while (steps < maxSteps) {
            Transition firing = selectTransition(flow, net)
            if (firing == null) {
                return steps
            }
            Marking before = firings != null ? flow.petriNet.marking.copy() : null
            try {
                flow.step()
            } catch (Exception e) {
                throw new HandlerFailure(firing, e)
            }
            if (firings != null) {
                firings.add(FiringTrace.record(firing, before, flow.petriNet.marking, net.places))
            }
            steps++
        }
        return steps
    }

    /**
     * The Transition {@code step()} would fire: the first enabled Transition in
     * net order, mirroring {@code step()}'s selection. A guard that throws is
     * reported against its own Transition, never swallowed — also at the
     * step-limit boundary, where a throwing guard must surface as a handler
     * failure, not as "Step limit reached". Returns null when none is enabled.
     *
     * <p>Like {@code step()} itself, this re-evaluates guards that the pre-scan
     * already evaluated (see {@link #runLoop}); guards must be pure predicates.
     */
    @SuppressWarnings(['CatchException', 'IllegalCatch'])
    private static Transition selectTransition(PlantFlow flow, PetriNetStructure net) {
        for (Transition t : net.transitions) {
            try {
                if (flow.isEnabled(t)) {
                    return t
                }
            } catch (Exception e) {
                throw new HandlerFailure(t, e)
            }
        }
        return null
    }

    // --- output --------------------------------------------------------------------------

    private static void printResult(PlantFlow flow, CliOutput cli, List<Map<String, Object>> firings) {
        List<Token> endTokens = flow.endTokens
        Map<String, Object> variables = variablesOf(flow.executionContext)
        if (cli.json) {
            Map<String, Object> doc = [endTokens: endTokens.collect { Token t -> FiringTrace.tokenDoc(t) }, context: variables]
            if (firings != null) {
                doc.firings = firings
            }
            cli.out.println(Marshaller.toJson(doc, true))
        } else {
            if (firings != null) {
                FiringTrace.printText(firings, cli.out)
            }
            printTextResult(endTokens, variables, cli.out)
        }
    }

    /**
     * The final variables of the run. {@link ExecutionContext} keeps its
     * variables private (the library surface stays unchanged, spec #63), so
     * the CLI reads them through the context's existing property access.
     */
    private static Map<String, Object> variablesOf(ExecutionContext context) {
        return context.getProperty('variables') as Map<String, Object>
    }

    private static void printTextResult(List<Token> endTokens, Map<String, Object> variables, PrintStream out) {
        out.println('End Place Token(s):')
        if (endTokens.isEmpty()) {
            out.println("  ${NONE}")
        }
        for (Token token : endTokens) {
            out.println("  - id: ${token.id}")
            out.println("    timestamp: ${token.timestamp}")
            out.println("    payload: ${token.payload}")
        }
        out.println('Execution Context:')
        if (variables.isEmpty()) {
            out.println("  ${EMPTY}")
        }
        for (Map.Entry<String, Object> entry : variables.entrySet()) {
            out.println("  ${entry.key}: ${entry.value}")
        }
    }

    // --- error reporting -------------------------------------------------------------------

    private static int reportMissingLabels(List<String> guards, List<String> actions, CliOutput cli) {
        cli.emit([(ERR_KEY): MSG_MISSING, missingGuards: guards, missingActions: actions]) {
            cli.err.println(MSG_MISSING)
            guards.each { String label -> cli.err.println("${PREFIX_GUARD}'${label}'") }
            actions.each { String label -> cli.err.println("${PREFIX_ACTION}'${label}'") }
        }
        return PlantFlowCli.EXIT_FAILURE
    }

    /**
     * Reports a duplicate label registered by two different providers (ticket
     * #72): exit 1 before anything fires. The error names the label, its kind
     * (guard or action) and both provider class names; in {@code --json} mode
     * the error document carries them as {@code label}, {@code kind} and
     * {@code providers}.
     */
    private static int reportDuplicateLabel(RecordingHandlerRegistry.DuplicateLabelException e, CliOutput cli) {
        cli.emit([(ERR_KEY): e.message, label: e.label, kind: e.kind, providers: [e.firstProvider, e.secondProvider]]) {
            cli.err.println(e.message)
        }
        return PlantFlowCli.EXIT_FAILURE
    }

    private static int reportHandlerFailure(Transition transition, Throwable cause, CliOutput cli) {
        String detail = cause.message ?: cause.class.simpleName
        String text = transition != null ? "Handler failed on transition '${transition.label}': ${detail}" : "Handler failed: ${detail}"
        cli.emit([(ERR_KEY): text, transition: transition?.label]) {
            cli.err.println(text)
        }
        return PlantFlowCli.EXIT_FAILURE
    }

    /**
     * Reports the step limit: exit 1 with the limit message plus the current
     * Marking. In {@code --json} mode the error document carries the Marking
     * serialized like in the marshaller specs ({@code tokens}, …); in text mode
     * the Marking is printed place by place on err.
     */
    private static int reportStepLimit(long maxSteps, PlantFlow flow, PetriNetStructure net, CliOutput cli) {
        String text = "${MSG_LIMIT} after ${maxSteps} firings (--${CliDefinition.OPT_MAX_STEPS})"
        Marking marking = flow.petriNet.marking
        cli.emit([(ERR_KEY): text, maxSteps: maxSteps, marking: marking]) {
            cli.err.println(text)
            printMarkingText(marking, net, cli.err)
        }
        return PlantFlowCli.EXIT_FAILURE
    }

    private static void printMarkingText(Marking marking, PetriNetStructure net, PrintStream err) {
        err.println('Current Marking:')
        for (Place place : net.places) {
            int count = marking.getTokenCount(place)
            err.println("  [${place.index}] ${place.label}: ${count} token(s)")
            for (Token token : marking.getTokens(place)) {
                err.println("    - id: ${token.id}")
            }
        }
    }

    /** A handler exception during the run, naming the Transition that was being fired. */
    @CompileStatic
    static class HandlerFailure extends RuntimeException {
        final Transition transition

        HandlerFailure(Transition transition, Throwable cause) {
            super(cause)
            this.transition = transition
        }
    }
}
