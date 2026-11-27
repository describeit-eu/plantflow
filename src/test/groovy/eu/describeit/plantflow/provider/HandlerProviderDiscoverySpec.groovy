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

    private static final ClassLoader SPEC_CLASS_LOADER = HandlerProviderDiscoverySpec.classLoader

    @TempDir
    Path tempDir

    def 'discovers the test provider listed in test META-INF/services'() {
        when:
        List<HandlerProvider> providers = HandlerProviders.discover(SPEC_CLASS_LOADER)

        then:
        providers*.class.name.contains(TestHandlerProvider.name)
    }

    def 'discovered provider populates the registry with resolvable guards and actions'() {
        given:
        def registry = new HandlerRegistry()

        when:
        testProvider().register(registry)

        then:
        assertTestProviderRegistered(registry)
    }

    def 'registerAll discovers providers and registers them into the given registry'() {
        given:
        def registry = new HandlerRegistry()

        when:
        def result = HandlerProviders.registerAll(registry, SPEC_CLASS_LOADER)

        then:
        result.is(registry)
        assertTestProviderRegistered(registry)
    }

    def 'no-arg discover uses the thread context class loader when one is set'() {
        expect: 'nothing is found, proving the TCCL (not HandlerProviders.classLoader) was consulted'
        withTccl(emptyClassLoader()) { HandlerProviders.discover() }.isEmpty()
    }

    def 'no-arg discover finds the test provider when the TCCL sees it'() {
        expect:
        withTccl(SPEC_CLASS_LOADER) { HandlerProviders.discover() }*.class.name.contains(TestHandlerProvider.name)
    }

    def 'no-arg discover falls back to the HandlerProviders class loader when the TCCL is null'() {
        expect:
        withTccl(null) { HandlerProviders.discover() }*.class.name.contains(TestHandlerProvider.name)
    }

    def 'no-arg registerAll discovers through the thread context class loader'() {
        given:
        def registry = new HandlerRegistry()

        when:
        def result = withTccl(SPEC_CLASS_LOADER) { HandlerProviders.registerAll(registry) }

        then:
        result.is(registry)
        assertTestProviderRegistered(registry)
    }

    def 'discovers a provider through a child URLClassLoader built from a temp directory'() {
        given: 'a JDK to compile the external provider (clean skip on a JRE-only runtime)'
        // Spock 2.4 no longer ships assume* helpers; a JUnit assumption aborts the feature cleanly
        assumeTrue(ToolProvider.systemJavaCompiler != null, 'system Java compiler unavailable on this runtime')

        and: 'a child class loader holding a compiled external provider plus its service file'
        def childLoader = externalProviderClassLoader(tempDir)

        when:
        List<HandlerProvider> providers = HandlerProviders.discover(childLoader)
        def external = providers.find { it.class.name == 'external.ExternalHandlerProvider' }
        def registry = new HandlerRegistry()
        external.register(registry)

        then: 'the provider came from the child loader and its handlers resolve'
        external != null
        external.class.classLoader.is(childLoader)
        assertProviderHandlersResolvable(registry, 'external guard', 'external action', [b: 2])
    }

    def 'discover with a class loader that sees no providers returns an empty list'() {
        expect:
        HandlerProviders.discover(emptyClassLoader()).isEmpty()
    }

    def 'registerAll with a class loader that sees no providers returns the registry unchanged'() {
        given:
        def registry = new HandlerRegistry()

        when:
        def result = HandlerProviders.registerAll(registry, emptyClassLoader())

        then: 'chaining still works and nothing was registered'
        result.is(registry)
        assertNoTestProviderRegistered(registry)
    }

    def 'no-arg registerAll falls back to the HandlerProviders class loader when the TCCL is null'() {
        given:
        def registry = new HandlerRegistry()

        when:
        def result = withTccl(null) { HandlerProviders.registerAll(registry) }

        then:
        result.is(registry)
        assertTestProviderRegistered(registry)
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

    // --- shared helpers -----------------------------------------------------------------

    /** A class loader with no parent and no URLs, so no service files are visible. */
    private static ClassLoader emptyClassLoader() {
        return new URLClassLoader([] as URL[], null)
    }

    /** Runs the action with the given thread context class loader, restoring the original afterwards. */
    private static <T> T withTccl(ClassLoader replacement, Closure<T> action) {
        Thread thread = Thread.currentThread()
        ClassLoader original = thread.contextClassLoader
        try {
            thread.contextClassLoader = replacement
            return action.call()
        } finally {
            thread.contextClassLoader = original
        }
    }

    private static HandlerProvider testProvider() {
        return ServiceLoader.load(HandlerProvider, SPEC_CLASS_LOADER)
            .find { it instanceof TestHandlerProvider }
    }

    private static void assertTestProviderRegistered(HandlerRegistry registry) {
        assertProviderHandlersResolvable(registry, TestHandlerProvider.GUARD_LABEL, TestHandlerProvider.ACTION_LABEL, [a: 1])
    }

    private static void assertNoTestProviderRegistered(HandlerRegistry registry) {
        assert !registry.hasGuard(TestHandlerProvider.GUARD_LABEL)
        assert !registry.hasAction(TestHandlerProvider.ACTION_LABEL)
    }

    private static void assertProviderHandlersResolvable(HandlerRegistry registry, String guardLabel, String actionLabel, Map payload) {
        assert registry.hasGuard(guardLabel)
        assert registry.hasAction(actionLabel)
        assert registry.getGuard(guardLabel).evaluate(new ExecutionContext([:]), Token.of([:]))
        assert registry.getAction(actionLabel).execute(new ExecutionContext([:]), Token.of(payload)).payload == payload
    }

    /** Compiles an external provider into the dir, writes its service file, and returns a child loader that sees it. */
    private static URLClassLoader externalProviderClassLoader(Path dir) {
        compileExternalProvider(dir)
        Files.createDirectories(dir.resolve('META-INF/services'))
        Files.writeString(dir.resolve('META-INF/services/eu.describeit.plantflow.HandlerProvider'),
            'external.ExternalHandlerProvider\n')
        return new URLClassLoader([dir.toUri().toURL()] as URL[], HandlerProvider.classLoader)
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
