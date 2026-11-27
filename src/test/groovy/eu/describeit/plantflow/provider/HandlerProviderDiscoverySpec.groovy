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

    def 'discovers a provider through a child URLClassLoader built from a temp directory'() {
        given: 'a provider class compiled into the temp dir plus its service file'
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
