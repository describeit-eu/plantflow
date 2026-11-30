package eu.describeit.plantflow.provider

import eu.describeit.plantflow.HandlerProvider
import eu.describeit.plantflow.HandlerRegistry

/**
 * Test-only provider registered through
 * {@code src/test/resources/META-INF/services/eu.describeit.plantflow.HandlerProvider}
 * so that ServiceLoader discovery can be exercised without the CLI.
 */
class TestHandlerProvider implements HandlerProvider {

    static final String GUARD_LABEL = 'test provider guard'
    static final String ACTION_LABEL = 'test provider action'

    @Override
    void register(HandlerRegistry registry) {
        registry.registerGuard(GUARD_LABEL) { ctx, tok -> true }
        registry.registerAction(ACTION_LABEL) { ctx, tok -> tok }
    }
}
