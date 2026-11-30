package eu.describeit.plantflow.cli

import groovy.transform.CompileStatic
import net.sourceforge.plantuml.BlockUml
import net.sourceforge.plantuml.ErrorUml
import net.sourceforge.plantuml.FileFormat
import net.sourceforge.plantuml.FileFormatOption
import net.sourceforge.plantuml.SourceStringReader
import net.sourceforge.plantuml.core.Diagram
import net.sourceforge.plantuml.error.PSystemError
import net.sourceforge.plantuml.security.SecurityProfile
import net.sourceforge.plantuml.security.SecurityUtils

import java.lang.reflect.Field

/**
 * The PlantUML rendering seam of the Render Server (ticket #83, ADR-0013;
 * hardening ticket #84): renders PlantUML source to SVG with the
 * MIT-licensed {@code plantuml-mit} library. Render only — no Activity
 * Diagram Parser validation, so any diagram PlantUML accepts is rendered.
 * A PlantUML syntax error is reported as an {@link RenderOutcome} error
 * (1-based line plus PlantUML's message); the error image PlantUML would
 * otherwise draw is never produced.
 *
 * Every render runs under PlantUML's {@code SANDBOX} security profile,
 * enforced here in code (not via environment variables or system properties
 * set by the operator): {@code !include}, {@code !includeurl} and the other
 * file/URL accesses are impossible, so a diagram can neither read local
 * files nor make the server fetch remote resources.
 */
@CompileStatic
class PlantUmlRenderer {

    private static final String NO_DIAGRAM_MESSAGE = 'No @startuml found in the source'
    private static final String FALLBACK_MESSAGE = 'Syntax error'
    private static final FileFormatOption SVG_FORMAT = new FileFormatOption(FileFormat.SVG)

    /** PlantUML's lazily-initialised current-profile field; the only way to install a profile in code. */
    private static final Field CURRENT_PROFILE_FIELD = currentProfileField()

    /**
     * Installs PlantUML's {@code SANDBOX} security profile as the current one,
     * overriding whatever the environment ({@code PLANTUML_SECURITY_PROFILE})
     * configured. Called before every render, so every render is sandboxed.
     */
    static void enforceSandboxProfile() {
        setSecurityProfile(SecurityProfile.SANDBOX)
    }

    /**
     * Installs {@code profile} as PlantUML's current security profile in code.
     * Package-private seam: the specs use it to simulate an operator-set
     * (more permissive) profile and to restore {@code SANDBOX} afterwards.
     * PlantUML exposes no public setter — {@code SecurityUtils#getSecurityProfile}
     * lazily reads the environment only while its private {@code current}
     * field is null — so the field is set reflectively; a missing field fails
     * loudly rather than silently rendering unsandboxed.
     */
    static void setSecurityProfile(SecurityProfile profile) {
        try {
            CURRENT_PROFILE_FIELD.set(null, profile)
        } catch (IllegalAccessException e) {
            throw new IllegalStateException("Cannot install the PlantUML security profile ${profile}: ${e.message}", e)
        }
    }

    /**
     * Renders {@code source} to an SVG document, or reports the first PlantUML
     * syntax error found in any block (1-based line, or null when PlantUML
     * reports none). Always renders under the {@code SANDBOX} security profile
     * (see {@link #enforceSandboxProfile}).
     */
    RenderOutcome render(String source) {
        enforceSandboxProfile()
        SourceStringReader reader = new SourceStringReader(source)
        List<BlockUml> blocks = reader.blocks
        if (blocks.isEmpty()) {
            return RenderOutcome.error(null, NO_DIAGRAM_MESSAGE)
        }
        // index loop instead of for-in: Groovy's for-in emits null checks on the
        // iterable and its iterator that are dead here (blocks is never null)
        for (int i = 0; i < blocks.size(); i++) {
            RenderOutcome error = syntaxErrorOf(blocks[i])
            if (error != null) {
                return error
            }
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream()
        reader.outputImage(out, SVG_FORMAT)
        return RenderOutcome.success(out.toString('UTF-8'))
    }

    private static Field currentProfileField() {
        try {
            Field field = SecurityUtils.getDeclaredField('current')
            field.accessible = true
            return field
        } catch (NoSuchFieldException e) {
            throw new IllegalStateException("Cannot enforce the SANDBOX security profile: SecurityUtils.current not found (${e.message})", e)
        }
    }

    /** The syntax error of {@code block}'s diagram, or null when it is valid. */
    private static RenderOutcome syntaxErrorOf(BlockUml block) {
        Diagram diagram = block.diagram
        if (!(diagram instanceof PSystemError)) {
            return null
        }
        PSystemError error = (PSystemError) diagram
        ErrorUml first = error.firstError
        if (first == null) {
            // getWarningOrError() builds from a StringBuilder: never null or empty
            return RenderOutcome.error(null, error.warningOrError)
        }
        Integer line = first.position > 0 ? first.position : null
        return RenderOutcome.error(line, first.error ?: FALLBACK_MESSAGE)
    }
}
