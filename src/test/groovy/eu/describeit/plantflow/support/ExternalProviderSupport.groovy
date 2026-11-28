package eu.describeit.plantflow.support

import eu.describeit.plantflow.HandlerProvider

import javax.tools.ToolProvider
import java.nio.file.Files
import java.nio.file.Path

/**
 * Shared test support for ticket #71 / ADR-0012: compiles an external
 * {@code HandlerProvider} into a directory that is NOT on the test classpath,
 * together with its {@code META-INF/services} file, so that discovery can only
 * succeed through an explicitly supplied class loader or {@code --classpath}.
 * Used by both the CLI {@code --classpath} spec and the provider discovery spec.
 */
class ExternalProviderSupport {

    static final String SERVICE_FILE = 'META-INF/services/eu.describeit.plantflow.HandlerProvider'

    /**
     * Compiles {@code external.<className>} into {@code baseDir/<dirName>}, registering an
     * action under {@code actionLabel} (and a guard under {@code guardLabel} when given),
     * writes the {@code META-INF/services} file and returns the provider directory.
     */
    static Path writeExternalProvider(Path baseDir, String dirName, String className, String actionLabel, String guardLabel = null) {
        Path dir = Files.createDirectories(baseDir.resolve(dirName))
        String guardRegistration = guardLabel == null ? '' :
            "        registry.registerGuard(\"${guardLabel}\", (ctx, tok) -> true);\n"
        Path source = dir.resolve("${className}.java")
        Files.writeString(source, """package external;

import eu.describeit.plantflow.HandlerProvider;
import eu.describeit.plantflow.HandlerRegistry;

public class ${className} implements HandlerProvider {
    @Override
    public void register(HandlerRegistry registry) {
${guardRegistration}        registry.registerAction("${actionLabel}", (ctx, tok) -> tok);
    }
}
""")
        int exitCode = ToolProvider.systemJavaCompiler.run(
            null, null, null,
            '-classpath', System.getProperty('java.class.path'),
            '-d', dir.toString(),
            source.toString())
        assert exitCode == 0: "external provider ${className} must compile"
        writeServiceFile(dir, "external.${className}")
        return dir
    }

    /** Writes the {@code META-INF/services} file naming {@code providerClassName} into {@code dir}. */
    static void writeServiceFile(Path dir, String providerClassName) {
        Files.createDirectories(dir.resolve('META-INF/services'))
        Files.writeString(dir.resolve(SERVICE_FILE), "${providerClassName}\n")
    }

    /** A child {@code URLClassLoader} that sees {@code dir} plus the plantflow classes via its parent. */
    static URLClassLoader classLoaderFor(Path dir) {
        return new URLClassLoader([dir.toUri().toURL()] as URL[], HandlerProvider.classLoader)
    }
}
