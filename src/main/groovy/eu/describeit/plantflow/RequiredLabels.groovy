package eu.describeit.plantflow

import eu.describeit.plantflow.engine.DefaultPetriNetEngine
import eu.describeit.plantflow.engine.PetriNetStructure
import eu.describeit.plantflow.engine.Transition
import groovy.transform.CompileStatic

/**
 * The handler labels a compiled {@link PetriNetStructure} requires: guard
 * labels from Branch Transitions (Loop Conditions and Case Branch conditions
 * included) and action labels from Action Transitions. The constant guards
 * {@code 'true'} and {@code 'false'} are not required, because the engine
 * evaluates both without a registered Guard.
 *
 * <p>This is the single piece of required-label logic: the {@code inspect}
 * subcommand prints it and the pre-flight check of {@code run} reuses it.
 */
@CompileStatic
class RequiredLabels {

    /**
     * Guard keys the engine treats as constants without a registry lookup.
     * Shared with {@link DefaultPetriNetEngine} so the two cannot drift apart;
     * pinned by RequiredLabelsSpec (the engine never looks up {@code 'false'}).
     */
    static final String CONSTANT_GUARD_TRUE = DefaultPetriNetEngine.CONSTANT_GUARD_TRUE
    static final String CONSTANT_GUARD_FALSE = DefaultPetriNetEngine.CONSTANT_GUARD_FALSE

    private static final Set<String> CONSTANT_GUARDS =
        [CONSTANT_GUARD_TRUE, CONSTANT_GUARD_FALSE] as Set<String>

    private static final String ERR_NET_NULL = 'net cannot be null'

    final List<String> guards
    final List<String> actions

    private RequiredLabels(List<String> guards, List<String> actions) {
        this.guards = Collections.unmodifiableList(new ArrayList<>(guards))
        this.actions = Collections.unmodifiableList(new ArrayList<>(actions))
    }

    /**
     * Walks the compiled net and collects the required guard labels (from
     * Branch Transitions only, excluding the constant guards) and the required
     * action labels (from Action Transitions), each de-duplicated and sorted.
     */
    static RequiredLabels collect(PetriNetStructure net) {
        if (net == null) {
            throw new IllegalArgumentException(ERR_NET_NULL)
        }
        List<String> guards = net.transitions
            .findAll { Transition t -> isBranch(t) }
            .collect { Transition t -> t.guardKey }
            .findAll { String key -> !CONSTANT_GUARDS.contains(key) }
            .unique()
            .sort()
        List<String> actions = net.transitions
            .findAll { Transition t -> t.actionKey != null }
            .collect { Transition t -> t.actionKey }
            .unique()
            .sort()
        return new RequiredLabels(guards, actions)
    }

    /**
     * A Branch Transition carries a guard and no action (same kind derivation
     * the engine and glossary use: guard-key presence defines Branch).
     */
    private static boolean isBranch(Transition t) {
        return t.guardKey != null && t.actionKey == null
    }
}
