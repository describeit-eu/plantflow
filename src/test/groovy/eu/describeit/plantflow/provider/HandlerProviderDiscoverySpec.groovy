package eu.describeit.plantflow.provider

import eu.describeit.plantflow.ExecutionContext
import eu.describeit.plantflow.HandlerProvider
import eu.describeit.plantflow.HandlerProviders
import eu.describeit.plantflow.HandlerRegistry
import eu.describeit.plantflow.engine.Token
import spock.lang.Specification
import spock.lang.Subject
import spock.lang.TempDir

import javax.tools.ToolProvider

import static org.junit.jupiter.api.Assumptions.assumeTrue
import java.nio.file.Files
import java.nio.file.Path

/**
 * Seam 2 of spec #63: the Handler Provider contract (ADR-0012) without the
 * CLI. Providers listed in test {@code META-INF/services} must be discovered
 * by ServiceLoader, and discovery must also work through a child class loader
 * built from a directory holding a provider class and its service file.
 */
@Subject(HandlerProviders)
class HandlerProviderDiscoverySpec extends Specification {

    @TempDir
    Path tempDir

    def 'discovers the test provider listed in test META-INF/services'() {
        when:
        List<HandlerProvider> providers = HandlerProviders.discover(HandlerProviderDiscoverySpec.classLoader)

        then:
        providers*.class.name.contains(TestHandlerProvider.name)
    }

    def 'discovered provider populates the registry with resolvable guards and actions'() {
        given:
        def registry = new HandlerRegistry()
        def provider = ServiceLoader.load(HandlerProvider, HandlerProviderDiscoverySpec.classLoader)
            .find { it instanceof TestHandlerProvider }

        when:
        provider.register(registry)

        then:
        registry.hasGuard(TestHandlerProvider.GUARD_LABEL)
        registry.hasAction(TestHandlerProvider.ACTION_LABEL)
        registry.getGuard(TestHandlerProvider.GUARD_LABEL).evaluate(new ExecutionContext([:]), Token.of([:]))
        registry.getAction(TestHandlerProvider.ACTION_LABEL).execute(new ExecutionContext([:]), Token.of([a: 1])).payload == [a: 1]
    }

    def 'registerAll discovers providers and registers them into the given registry'() {
        given:
        def registry = new HandlerRegistry()

        when:
        def result = HandlerProviders.registerAll(registry, HandlerProviderDiscoverySpec.classLoader)

        then:
        result.is(registry)
        registry.hasGuard(TestHandlerProvider.GUARD_LABEL)
        registry.hasAction(TestHandlerProvider.ACTION_LABEL)
    }

    def 'no-arg discover uses the thread context class loader when one is set'() {
        given: 'a TCCL that sees no providers at all'
        def original = Thread.currentThread().contextClassLoader
        def emptyLoader = new URLClassLoader([] as URL[], null)

        when: 'discovery runs with that TCCL active'
        Thread.currentThread().contextClassLoader = emptyLoader
        List<HandlerProvider> providers = HandlerProviders.discover()

        then: 'nothing is found, proving the TCCL (not HandlerProviders.classLoader) was consulted'
        providers.isEmpty()

        cleanup:
        Thread.currentThread().contextClassLoader = original
    }

    def 'no-arg discover finds the test provider when the TCCL sees it'() {
        given:
        def original = Thread.currentThread().contextClassLoader

        when:
        Thread.currentThread().contextClassLoader = HandlerProviderDiscoverySpec.classLoader
        List<HandlerProvider> providers = HandlerProviders.discover()

        then:
        providers*.class.name.contains(TestHandlerProvider.name)

        cleanup:
        Thread.currentThread().contextClassLoader = original
    }

    def 'no-arg discover falls back to the HandlerProviders class loader when the TCCL is null'() {
        given:
        def original = Thread.currentThread().contextClassLoader

        when:
        Thread.currentThread().contextClassLoader = null
        List<HandlerProvider> providers = HandlerProviders.discover()

        then:
        providers*.class.name.contains(TestHandlerProvider.name)

        cleanup:
        Thread.currentThread().contextClassLoader = original
    }

    def 'no-arg registerAll discovers through the thread context class loader'() {
        given:
        def original = Thread.currentThread().contextClassLoader
        def registry = new HandlerRegistry()

        when:
        Thread.currentThread().contextClassLoader = HandlerProviderDiscoverySpec.classLoader
        def result = HandlerProviders.registerAll(registry)

        then:
        result.is(registry)
        registry.hasGuard(TestHandlerProvider.GUARD_LABEL)
        registry.hasAction(TestHandlerProvider.ACTION_LABEL)

        cleanup:
        Thread.currentThread().contextClassLoader = original
    }

    def 'discovers a provider through a child URLClassLoader built from a temp directory'() {
        given: 'a JDK to compile the external provider (clean skip on a JRE-only runtime)'
        // Spock 2.4 no longer ships assume* helpers; a JUnit assumption aborts the feature cleanly
        assumeTrue(ToolProvider.systemJavaCompiler != null, 'system Java compiler unavailable on this runtime')

        and: 'a provider class compiled into the temp dir plus its service file'
        compileExternalProvider(tempDir)
        Files.createDirectories(tempDir.resolve('META-INF/services'))
        Files.writeString(tempDir.resolve('META-INF/services/eu.describeit.plantflow.HandlerProvider'),
            'external.ExternalHandlerProvider\n')
        def childLoader = new URLClassLoader([tempDir.toUri().toURL()] as URL[], HandlerProvider.classLoader)

        when:
        List<HandlerProvider> providers = HandlerProviders.discover(childLoader)
        def external = providers.find { it.class.name == 'external.ExternalHandlerProvider' }
        def registry = new HandlerRegistry()
        external.register(registry)

        then: 'the provider came from the child loader and its handlers resolve'
        external != null
        external.class.classLoader.is(childLoader)
        registry.hasGuard('external guard')
        registry.hasAction('external action')
        registry.getGuard('external guard').evaluate(new ExecutionContext([:]), Token.of([:]))
        registry.getAction('external action').execute(new ExecutionContext([:]), Token.of([b: 2])).payload == [b: 2]
    }

    def 'discover with a class loader that sees no providers returns an empty list'() {
        given: 'a class loader with no parent and no URLs, so no service files are visible'
        def emptyLoader = new URLClassLoader([] as URL[], null)

        expect:
        HandlerProviders.discover(emptyLoader).isEmpty()
    }

    def 'registerAll with a class loader that sees no providers returns the registry unchanged'() {
        given:
        def registry = new HandlerRegistry()
        def emptyLoader = new URLClassLoader([] as URL[], null)

        when:
        def result = HandlerProviders.registerAll(registry, emptyLoader)

        then: 'chaining still works and nothing was registered'
        result.is(registry)
        !registry.hasAction(TestHandlerProvider.ACTION_LABEL)
        !registry.hasGuard(TestHandlerProvider.GUARD_LABEL)
    }

    def 'no-arg registerAll falls back to the HandlerProviders class loader when the TCCL is null'() {
        given:
        def original = Thread.currentThread().contextClassLoader
        def registry = new HandlerRegistry()

        when:
        Thread.currentThread().contextClassLoader = null
        def result = HandlerProviders.registerAll(registry)

        then:
        result.is(registry)
        registry.hasGuard(TestHandlerProvider.GUARD_LABEL)
        registry.hasAction(TestHandlerProvider.ACTION_LABEL)

        cleanup:
        Thread.currentThread().contextClassLoader = original
    }

    def 'private constructor of the utility class is only reachable via reflection'() {
        when: 'the private constructor is invoked reflectively'
        def constructor = HandlerProviders.getDeclaredConstructor()
        constructor.accessible = true
        def instance = constructor.newInstance()

        then: 'the constructor body executed and produced an instance'
        instance != null
        instance instanceof HandlerProviders
    }

    private static void compileExternalProvider(Path dir) {
        Path source = dir.resolve('ExternalHandlerProvider.java')
        Files.writeString(source, '''package external;

import eu.describeit.plantflow.HandlerProvider;
import eu.describeit.plantflow.HandlerRegistry;

public class ExternalHandlerProvider implements HandlerProvider {
    @Override
    public void register(HandlerRegistry registry) {
        registry.registerGuard("external guard", (ctx, tok) -> true);
        registry.registerAction("external action", (ctx, tok) -> tok);
    }
}
''')
        int exitCode = ToolProvider.systemJavaCompiler.run(
            null, null, null,
            '-classpath', System.getProperty('java.class.path'),
            '-d', dir.toString(),
            source.toString())
        assert exitCode == 0: 'external provider must compile'
    }
}
