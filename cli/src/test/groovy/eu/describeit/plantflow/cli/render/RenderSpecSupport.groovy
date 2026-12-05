package eu.describeit.plantflow.cli.render

import eu.describeit.plantflow.cli.CliSpecSupport
import eu.describeit.plantflow.engine.PetriNetBuilder
import eu.describeit.plantflow.engine.PetriNetStructure
import eu.describeit.plantflow.engine.Place
import eu.describeit.plantflow.engine.Transition
import net.sourceforge.plantuml.security.SecurityProfile
import net.sourceforge.plantuml.security.SecurityUtils

/**
 * Base for the render specs (the CLI-level render specs and the render-package
 * specs alike): living in the renderer's own package keeps its package-private
 * seams reachable. It offers the {@link PlantUmlRenderer#setSecurityProfile}
 * seam via {@link #installPermissiveProfile}, the SANDBOX-enforcement assertion
 * {@link #assertSandboxedRenderSuccess}, the shared readers of the vendored
 * plantuml-petrinets library classpath resource (ticket #92, ADR-0014), and the
 * shared Petri-net fixtures of the petrinet specs (tickets #92/#93).
 */
abstract class RenderSpecSupport extends CliSpecSupport {

    /**
     * Installs PlantUML's permissive {@code INSECURE} profile, as a
     * {@code PLANTUML_SECURITY_PROFILE} operator env var would set it, so the
     * render must enforce {@code SANDBOX} itself; the class-level
     * {@code cleanup} restores {@code SANDBOX} afterwards.
     */
    protected static void installPermissiveProfile() {
        PlantUmlRenderer.setSecurityProfile(SecurityProfile.INSECURE)
    }

    /**
     * Asserts a render that ran while a permissive profile was active (see
     * {@link #installPermissiveProfile}) still succeeded sandboxed: the SVG success
     * shape with the given labels, and the {@code SANDBOX} profile restored afterwards.
     */
    protected void assertSandboxedRenderSuccess(int exitCode, String... labels) {
        assertSvgSuccess(exitCode, *labels)
        assert SecurityUtils.getSecurityProfile() == SecurityProfile.SANDBOX
    }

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
