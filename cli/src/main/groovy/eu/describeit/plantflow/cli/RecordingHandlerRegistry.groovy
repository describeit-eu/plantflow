package eu.describeit.plantflow.cli

import eu.describeit.plantflow.ActionHandler
import eu.describeit.plantflow.GuardPredicate
import eu.describeit.plantflow.HandlerProvider
import eu.describeit.plantflow.HandlerRegistry
import groovy.transform.CompileStatic

/**
 * A recording view of a {@link HandlerRegistry} (ticket #72; ADR-0012): while
 * a {@link HandlerProvider} runs its {@code register(registry)} call, every
 * guard and action label it registers is recorded as owned by that provider's
 * class name. When a DIFFERENT provider then registers an already-taken label,
 * a {@link DuplicateLabelException} is thrown before anything fires, naming the
 * label, its kind (guard or action) and both provider class names.
 *
 * <p>The wrapped registry itself keeps overwriting silently — only this view
 * records ownership, and only the CLI uses it; programmatic users of
 * {@link HandlerRegistry} are unaffected.
 */
@CompileStatic
class RecordingHandlerRegistry extends HandlerRegistry {

    static final String KIND_GUARD = 'guard'
    static final String KIND_ACTION = 'action'

    private final Map<String, String> guardOwners = [:]
    private final Map<String, String> actionOwners = [:]
    private String currentProvider

    /**
     * Runs {@code provider}'s {@code register(this)} call, recording every
     * label it registers under the provider's class name.
     */
    void registerProvider(HandlerProvider provider) {
        String providerClass = provider.class.name
        try {
            currentProvider = providerClass
            provider.register(this)
        } finally {
            currentProvider = null
        }
    }

    @Override
    HandlerRegistry registerAction(String label, ActionHandler handler) {
        record(KIND_ACTION, label, actionOwners)
        return super.registerAction(label, handler)
    }

    @Override
    HandlerRegistry registerAction(String label, Closure handler) {
        record(KIND_ACTION, label, actionOwners)
        return super.registerAction(label, handler)
    }

    @Override
    HandlerRegistry registerGuard(String label, GuardPredicate predicate) {
        record(KIND_GUARD, label, guardOwners)
        return super.registerGuard(label, predicate)
    }

    @Override
    HandlerRegistry registerGuard(String label, Closure predicate) {
        record(KIND_GUARD, label, guardOwners)
        return super.registerGuard(label, predicate)
    }

    /**
     * Records {@code label} as owned by the provider currently registering.
     * Throws when a different provider already owns the label; the same
     * provider re-registering its own label stays a silent overwrite.
     */
    private void record(String kind, String label, Map<String, String> owners) {
        String owner = owners[label]
        if (owner != null && owner != currentProvider) {
            throw new DuplicateLabelException(label, kind, owner, currentProvider)
        }
        owners[label] = currentProvider
    }

    /** A label registered by two different Handler Providers (ticket #72). */
    @CompileStatic
    static class DuplicateLabelException extends RuntimeException {
        final String label
        final String kind
        final String firstProvider
        final String secondProvider

        DuplicateLabelException(String label, String kind, String firstProvider, String secondProvider) {
            super("Duplicate ${kind} label '${label}' registered by both ${firstProvider} and ${secondProvider}")
            this.label = label
            this.kind = kind
            this.firstProvider = firstProvider
            this.secondProvider = secondProvider
        }
    }
}
