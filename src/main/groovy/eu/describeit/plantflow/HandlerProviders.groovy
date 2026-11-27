package eu.describeit.plantflow

import groovy.transform.CompileStatic

/**
 * Library entry point that discovers {@link HandlerProvider}s with
 * {@link ServiceLoader} against a given class loader and registers them
 * into a {@link HandlerRegistry} (ADR-0012).
 */
@CompileStatic
final class HandlerProviders {

    private HandlerProviders() {
    }

    /**
     * Discover all providers visible to the given class loader through
     * {@code META-INF/services/eu.describeit.plantflow.HandlerProvider}.
     */
    static List<HandlerProvider> discover(ClassLoader classLoader) {
        List<HandlerProvider> providers = []
        for (HandlerProvider provider : ServiceLoader.load(HandlerProvider, classLoader)) {
            providers.add(provider)
        }
        return providers
    }

    /**
     * Discover all providers visible to this class's class loader.
     */
    static List<HandlerProvider> discover() {
        return discover(HandlerProviders.classLoader)
    }

    /**
     * Discover all providers visible to the given class loader and register
     * each of them into the registry. Returns the registry for chaining.
     */
    static HandlerRegistry registerAll(HandlerRegistry registry, ClassLoader classLoader) {
        for (HandlerProvider provider : discover(classLoader)) {
            provider.register(registry)
        }
        return registry
    }

    /**
     * Discover all providers visible to this class's class loader and
     * register each of them into the registry. Returns the registry for chaining.
     */
    static HandlerRegistry registerAll(HandlerRegistry registry) {
        return registerAll(registry, HandlerProviders.classLoader)
    }
}
