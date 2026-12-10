package eu.describeit.plantflow.render

import eu.describeit.plantflow.engine.PetriNetBuilder
import eu.describeit.plantflow.engine.PetriNetStructure
import eu.describeit.plantflow.engine.Place
import eu.describeit.plantflow.engine.Transition
import net.sourceforge.plantuml.security.SecurityProfile
import spock.lang.Specification
import spock.lang.TempDir

import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.nio.file.Path

/**
 * Base for the render specs (the render-package specs in core and, via
 * {@code CliSpecSupport}, the CLI-level render specs alike): living in the
 * renderer's own package keeps its package-private seams reachable, and living
 * in core's test fixtures makes it consumable by the cli specs. It offers the
 * {@link PlantUmlRenderer#setSecurityProfile} seam via {@link #installPermissiveProfile},
 * the shared readers of the vendored plantuml-petrinets library classpath
 * resource (ticket #92, ADR-0014), the shared diagram fixtures, the sandbox-escape
 * sources (ticket #84), the reflection helper for unit-level seams, and the
 * shared Petri-net fixtures of the petrinet specs (tickets #92/#93).
 */
abstract class RenderSpecSupport extends Specification {

    // --- shared diagram fixtures ----------------------------------------------------

    protected static final String SEQUENTIAL_PUML = '@startuml\nstart\n:Hello world;\n:groovy goodness;\nend\n@enduml'
    protected static final String CONDITIONAL_PUML = '@startuml\nstart\nif (approved?) then (yes)\n  :approve;\nelse (no)\n  :reject;\nendif\nend\n@enduml'
    protected static final String INVALID_PUML = '@startuml\nstart\n:do something;\n@enduml'
    /** A PlantUML syntax error on line 3 ({@code :bar} misses its semicolon). */
    protected static final String SYNTAX_ERROR_PUML = '@startuml\nstart\n:foo;\n:bar\nend\n@enduml'
    /** Marker text of a local file the Render Server must never leak through {@code !include} (ticket #84). */
    protected static final String SECRET_TEXT = 'TOPSECRET-12345'
    /** A diagram source whose {@code !includeurl} fetches a remote file — refused under the enforced {@code SANDBOX} profile (ticket #84). */
    protected static final String INCLUDEURL_SOURCE = '@startuml\n!includeurl http://127.0.0.1:1/remote.puml\n:action;\n@enduml'

    @TempDir
    Path tempDir

    protected File writePuml(String name, String content) {
        File file = tempDir.resolve(name).toFile()
        file.text = content
        return file
    }

    // --- ticket #84: sandbox-escape sources for the enforced SANDBOX security profile ----

    /** A diagram source whose {@code !include} reads the given local file — refused under the enforced {@code SANDBOX} profile (ticket #84). */
    protected static String includeLocalFileSource(File file) {
        return "@startuml\n!include ${file.absolutePath}\n:action;\n@enduml"
    }

    /**
     * A source with a sandbox-escaping directive — a {@code !include} of a local file holding
     * {@link #SECRET_TEXT}, or a {@code !includeurl} fetch — that the enforced {@code SANDBOX}
     * profile must refuse (ticket #84; re-verified for render by ticket #91).
     */
    protected String sandboxEscapeSource(boolean useLocalFile) {
        return useLocalFile ? includeLocalFileSource(writePuml('secret.txt', SECRET_TEXT)) : INCLUDEURL_SOURCE
    }

    // --- unit-level seams ---------------------------------------------------------------

    /** Invokes a private static method of {@code owner} via reflection, unwrapping the invocation cause. */
    protected static Object invokeStatic(Class<?> owner, String name, Object... args) {
        // a single explicitly-cast null argument arrives as a null varargs array; treat it as one null argument
        Object[] arguments = args == null ? [null] as Object[] : args
        Method method = owner.getDeclaredMethods().find { Method m -> m.name == name && m.parameterCount == arguments.length }
        assert method != null: "no private static method '${name}' with ${arguments.length} parameters on ${owner.simpleName}"
        method.accessible = true
        try {
            return method.invoke(null, arguments)
        } catch (InvocationTargetException e) {
            throw e.cause
        }
    }

    // --- security-profile seams (ticket #84) -------------------------------------------------

    /**
     * Installs PlantUML's permissive {@code INSECURE} profile, as a
     * {@code PLANTUML_SECURITY_PROFILE} operator env var would set it, so the
     * render must enforce {@code SANDBOX} itself; the class-level
     * {@code cleanup} restores {@code SANDBOX} afterwards.
     */
    protected static void installPermissiveProfile() {
        PlantUmlRenderer.setSecurityProfile(SecurityProfile.INSECURE)
    }

    // --- vendored plantuml-petrinets library resource (ticket #92, ADR-0014) ------------------

    /** The raw bytes of the vendored plantuml-petrinets library resource; fails loudly when it is missing from the classpath. */
    protected static byte[] vendoredLibraryBytes() {
        InputStream stream = RenderSpecSupport.getResourceAsStream(PetriNetSourceGenerator.LIBRARY_RESOURCE_PATH)
        assert stream != null: 'vendored plantuml-petrinets.iuml missing from the classpath'
        try {
            return stream.bytes
        } finally {
            stream.close()
        }
    }

    /** The UTF-8 text of the vendored plantuml-petrinets library resource. */
    protected static String vendoredLibraryText() {
        return new String(vendoredLibraryBytes(), 'UTF-8')
    }

    // --- shared Petri-net fixtures (tickets #92/#93) ----------------------------------------

    /** A start → action → end net built with the given labels ({@code 'start'/'end'/'do work'} by default). */
    protected static PetriNetStructure sequentialNet(String startLabel = 'start', String endLabel = 'end', String actionLabel = 'do work') {
        PetriNetBuilder builder = new PetriNetBuilder()
        Place start = builder.addPlace(startLabel)
        Place end = builder.addPlace(endLabel)
        Transition action = builder.addTransition(actionLabel)
        builder.connect(start, action)
        builder.connect(action, end)
        builder.setStartPlace(start)
        builder.setEndPlace(end)
        return builder.build()
    }

    /** A net whose place and transition labels carry a backslash and a double-quote (the label-escaping seam). */
    protected static PetriNetStructure escapedLabelNet() {
        PetriNetBuilder builder = new PetriNetBuilder()
        Place place = builder.addPlace('back\\slash "quoted"')
        Transition transition = builder.addTransition('a\\b')
        builder.connect(place, transition)
        builder.setStartPlace(place)
        builder.setEndPlace(place)
        return builder.build()
    }
}
