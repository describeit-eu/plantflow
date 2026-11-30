package eu.describeit.plantflow.cli

import eu.describeit.plantflow.ExecutionContext
import eu.describeit.plantflow.HandlerProvider
import eu.describeit.plantflow.HandlerRegistry
import eu.describeit.plantflow.engine.Token
import spock.lang.Specification
import spock.lang.Unroll

/**
 * Unit spec for {@link RecordingHandlerRegistry} (ticket #72; ADR-0012): a
 * provider re-registering its OWN guard or action label stays a silent
 * overwrite (the latest handler wins), while a DIFFERENT provider taking an
 * already-owned label throws {@link RecordingHandlerRegistry.DuplicateLabelException}.
 */
class RecordingHandlerRegistrySpec extends Specification {

    private static final String LABEL = 'shared'
    private static final Closure PASS_THROUGH_ACTION = { ctx, tok -> tok }
    private static final Closure ALWAYS_TRUE_GUARD = { ctx, tok -> true }

    RecordingHandlerRegistry registry

    def setup() {
        registry = new RecordingHandlerRegistry()
    }

    @Unroll
    def 'a provider re-registering its own #kind label stays a silent overwrite (latest wins)'() {
        given:
        def context = new ExecutionContext([count: 0])
        def token = Token.of([:])

        when:
        registry.registerProvider(new SelfReregisteringProvider(kind))

        then: 'no exception and the latest registration wins'
        if (kind == RecordingHandlerRegistry.KIND_ACTION) {
            registry.getAction(LABEL).execute(context, token)
            assert context['count'] == 2
        } else {
            assert registry.getGuard(LABEL).evaluate(context, token)
        }

        where:
        kind << [RecordingHandlerRegistry.KIND_ACTION, RecordingHandlerRegistry.KIND_GUARD]
    }

    def 'a different provider taking an already-owned label throws DuplicateLabelException'() {
        given:
        registry.registerProvider(new FirstActionProvider())

        when:
        registry.registerProvider(new SecondActionProvider())

        then:
        def ex = thrown(RecordingHandlerRegistry.DuplicateLabelException)
        ex.label == LABEL
        ex.kind == RecordingHandlerRegistry.KIND_ACTION
        ex.firstProvider == FirstActionProvider.name
        ex.secondProvider == SecondActionProvider.name
    }

    // --- named providers (distinct class names, unlike coerced closures) -----------------

    private static class SelfReregisteringProvider implements HandlerProvider {
        private final String kind

        SelfReregisteringProvider(String kind) {
            this.kind = kind
        }

        @Override
        void register(HandlerRegistry registry) {
            if (kind == RecordingHandlerRegistry.KIND_ACTION) {
                registry.registerAction(LABEL) { ctx, tok -> ctx['count'] = 1; return tok }
                registry.registerAction(LABEL) { ctx, tok -> ctx['count'] = 2; return tok }
            } else {
                registry.registerGuard(LABEL) { ctx, tok -> false }
                registry.registerGuard(LABEL, ALWAYS_TRUE_GUARD)
            }
        }
    }

    private abstract static class SharedLabelProvider implements HandlerProvider {
        @Override
        void register(HandlerRegistry registry) {
            registry.registerAction(LABEL, PASS_THROUGH_ACTION)
        }
    }

    private static class FirstActionProvider extends SharedLabelProvider {
    }

    private static class SecondActionProvider extends SharedLabelProvider {
    }
}
