package eu.describeit.plantflow.cli

import eu.describeit.plantflow.ExecutionContext
import eu.describeit.plantflow.HandlerProvider
import eu.describeit.plantflow.HandlerRegistry
import eu.describeit.plantflow.engine.Token
import spock.lang.Specification

/**
 * Unit spec for {@link RecordingHandlerRegistry} (ticket #72; ADR-0012): a
 * provider re-registering its OWN guard or action label stays a silent
 * overwrite (the latest handler wins), while a DIFFERENT provider taking an
 * already-owned label throws {@link RecordingHandlerRegistry.DuplicateLabelException}.
 */
class RecordingHandlerRegistrySpec extends Specification {

    private static final Closure PASS_THROUGH_ACTION = { ctx, tok -> tok }
    private static final Closure ALWAYS_TRUE_GUARD = { ctx, tok -> true }

    RecordingHandlerRegistry registry

    def setup() {
        registry = new RecordingHandlerRegistry()
    }

    def 'a provider re-registering its own ACTION label stays a silent overwrite'() {
        given:
        def context = new ExecutionContext([count: 0])
        def token = Token.of([:])

        when:
        registry.registerProvider(new SelfReregisteringActionProvider())

        then: 'no exception and the latest handler wins'
        registry.getAction('act').execute(context, token)
        context['count'] == 2
    }

    def 'a provider re-registering its own GUARD label stays a silent overwrite'() {
        given:
        def context = new ExecutionContext([:])
        def token = Token.of([:])

        when:
        registry.registerProvider(new SelfReregisteringGuardProvider())

        then: 'no exception and the latest predicate wins'
        registry.getGuard('grd').evaluate(context, token)
    }

    def 'a different provider taking an already-owned label throws DuplicateLabelException'() {
        given:
        registry.registerProvider(new FirstActionProvider())

        when:
        registry.registerProvider(new SecondActionProvider())

        then:
        def ex = thrown(RecordingHandlerRegistry.DuplicateLabelException)
        ex.label == 'shared'
        ex.kind == RecordingHandlerRegistry.KIND_ACTION
        ex.firstProvider == FirstActionProvider.name
        ex.secondProvider == SecondActionProvider.name
    }

    // --- named providers (distinct class names, unlike coerced closures) -----------------

    private static class SelfReregisteringActionProvider implements HandlerProvider {
        @Override
        void register(HandlerRegistry registry) {
            registry.registerAction('act') { ctx, tok -> ctx['count'] = 1; return tok }
            registry.registerAction('act') { ctx, tok -> ctx['count'] = 2; return tok }
        }
    }

    private static class SelfReregisteringGuardProvider implements HandlerProvider {
        @Override
        void register(HandlerRegistry registry) {
            registry.registerGuard('grd') { ctx, tok -> false }
            registry.registerGuard('grd', ALWAYS_TRUE_GUARD)
        }
    }

    private static class FirstActionProvider implements HandlerProvider {
        @Override
        void register(HandlerRegistry registry) {
            registry.registerAction('shared', PASS_THROUGH_ACTION)
        }
    }

    private static class SecondActionProvider implements HandlerProvider {
        @Override
        void register(HandlerRegistry registry) {
            registry.registerAction('shared', PASS_THROUGH_ACTION)
        }
    }
}
