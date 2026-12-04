package eu.describeit.plantflow.cli.render

import eu.describeit.plantflow.cli.CliSpecSupport
import net.sourceforge.plantuml.security.SecurityProfile

/**
 * Base for the specs that drive the package-private
 * {@link PlantUmlRenderer#setSecurityProfile} seam: living in the renderer's
 * own package keeps that seam package-private.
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
}
