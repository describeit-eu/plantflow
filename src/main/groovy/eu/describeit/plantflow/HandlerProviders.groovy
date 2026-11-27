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
        Iterator<HandlerProvider> iterator = ServiceLoader.load(HandlerProvider, classLoader).iterator()
        while (iterator.hasNext()) {
            providers.add(iterator.next())
        }
        return providers
    }

    /**
     * Discover all providers visible to the thread context class loader,
     * falling back to this class's class loader when the TCCL is null
     * (spec #63: "without the option, the default class loader is used").
     */
    static List<HandlerProvider> discover() {
        return discover(defaultClassLoader())
    }

    /**
     * Discover all providers visible to the given class loader and register
     * each of them into the registry. Returns the registry for chaining.
     */
    static HandlerRegistry registerAll(HandlerRegistry registry, ClassLoader classLoader) {
        Iterator<HandlerProvider> iterator = discover(classLoader).iterator()
        while (iterator.hasNext()) {
            iterator.next().register(registry)
        }
        return registry
    }

    /**
     * Discover all providers visible to the thread context class loader
     * (falling back to this class's class loader when the TCCL is null)
     * and register each of them into the registry. Returns the registry for chaining.
     */
    static HandlerRegistry registerAll(HandlerRegistry registry) {
        return registerAll(registry, defaultClassLoader())
    }

    private static ClassLoader defaultClassLoader() {
        ClassLoader tccl = Thread.currentThread().contextClassLoader
        return tccl != null ? tccl : HandlerProviders.classLoader
    }
}
