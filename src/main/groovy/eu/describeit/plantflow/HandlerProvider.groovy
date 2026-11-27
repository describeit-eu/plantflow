package eu.describeit.plantflow

import groovy.transform.CompileStatic

/**
 * A pluggable supplier that populates a {@link HandlerRegistry} with Guards
 * and Action Handlers (ADR-0012). Implementations are discovered through
 * {@link java.util.ServiceLoader} via
 * {@code META-INF/services/eu.describeit.plantflow.HandlerProvider}.
 */
@FunctionalInterface
@CompileStatic
interface HandlerProvider {
    void register(HandlerRegistry registry)
}
