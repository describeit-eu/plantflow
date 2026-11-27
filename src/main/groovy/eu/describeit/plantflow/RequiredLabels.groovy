package eu.describeit.plantflow

import eu.describeit.plantflow.engine.PetriNetStructure
import groovy.transform.CompileStatic

/**
 * The handler labels a compiled {@link PetriNetStructure} requires: guard
 * labels from Branch Transitions (Loop Conditions and Case Branch conditions
 * included) and action labels from Action Transitions. Constant-true loop
 * guards are not required, because the engine evaluates them without a
 * registered Guard.
 *
 * <p>This is the single piece of required-label logic: the {@code inspect}
 * subcommand prints it and the pre-flight check of {@code run} reuses it.
 */
@CompileStatic
class RequiredLabels {

    /** Guard key the engine treats as constant true without a registry lookup. */
    static final String CONSTANT_GUARD_TRUE = 'true'

    private static final String ERR_NET_NULL = 'net cannot be null'

    final List<String> guards
    final List<String> actions

    private RequiredLabels(List<String> guards, List<String> actions) {
        this.guards = Collections.unmodifiableList(new ArrayList<>(guards))
        this.actions = Collections.unmodifiableList(new ArrayList<>(actions))
    }

    /**
     * Walks the compiled net and collects the required guard labels (from
     * Branch Transitions, excluding constant-true guards) and the required
     * action labels (from Action Transitions), each de-duplicated and sorted.
     */
    static RequiredLabels collect(PetriNetStructure net) {
        if (net == null) {
            throw new IllegalArgumentException(ERR_NET_NULL)
        }
        List<String> guards = net.transitions*.guardKey
            .findAll { String key -> key != null && key != CONSTANT_GUARD_TRUE }
            .unique()
            .sort()
        List<String> actions = net.transitions*.actionKey
            .findAll { String key -> key != null }
            .unique()
            .sort()
        return new RequiredLabels(guards, actions)
    }
}
