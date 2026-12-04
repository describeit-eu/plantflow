package eu.describeit.plantflow.cli.render

import eu.describeit.plantflow.cli.CliSpecSupport
import net.sourceforge.plantuml.security.SecurityProfile

/**
 * Base for the render-package specs: living in the renderer's own package
 * keeps its package-private seams reachable. It offers the
 * {@link PlantUmlRenderer#setSecurityProfile} seam via
 * {@link #installPermissiveProfile} and the shared readers of the vendored
 * plantuml-petrinets library classpath resource (ticket #92, ADR-0014).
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
}
