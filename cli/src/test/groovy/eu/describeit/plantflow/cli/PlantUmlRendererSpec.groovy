package eu.describeit.plantflow.cli

import net.sourceforge.plantuml.BlockUml
import net.sourceforge.plantuml.ErrorUml
import net.sourceforge.plantuml.ErrorUmlType
import net.sourceforge.plantuml.core.Diagram
import net.sourceforge.plantuml.core.UmlSource
import net.sourceforge.plantuml.error.PSystemErrorEmpty
import net.sourceforge.plantuml.preproc.PreprocessingArtifact
import net.sourceforge.plantuml.security.SecurityProfile
import net.sourceforge.plantuml.security.SecurityUtils
import net.sourceforge.plantuml.text.StringLocated
import spock.lang.Subject

import java.lang.reflect.Field

/**
 * Spec for the PlantUML rendering seam of the Render Server (ticket #83,
 * ADR-0013; hardening ticket #84): PlantUML source in, either the rendered SVG
 * or the syntax-error line and message out. Render only — no Activity Diagram
 * Parser validation. Every render enforces PlantUML's {@code SANDBOX} security
 * profile itself, so {@code !include}/{@code !includeurl} can never read local
 * files or fetch URLs, even when the environment set a more permissive
 * profile.
 */
@Subject(PlantUmlRenderer)
class PlantUmlRendererSpec extends CliSpecSupport {

    private final PlantUmlRenderer renderer = new PlantUmlRenderer()

    def cleanup() {
        // never leave a permissive profile behind for other specs
        PlantUmlRenderer.enforceSandboxProfile()
    }

    def 'a valid Activity Diagram renders to a PlantUML SVG document'() {
        when:
        RenderOutcome outcome = renderer.render(SEQUENTIAL_PUML)

        then:
        !outcome.error
        outcome.svg.startsWith('<svg')
        outcome.svg.contains('Hello world')
        outcome.line == null
        outcome.message == null
    }

    def 'a diagram the PlantFlow parser would reject still renders (render only, no validation)'() {
        when:
        RenderOutcome outcome = renderer.render(INVALID_PUML)

        then:
        !outcome.error
        outcome.svg.startsWith('<svg')
    }

    def 'a PlantUML syntax error reports the 1-based line and PlantUML message, never an SVG'() {
        given: 'a source with a syntax error on line 3'
        when:
        RenderOutcome outcome = renderer.render(SYNTAX_ERROR_PUML)

        then:
        outcome.error
        outcome.svg == null
        outcome.line == 3
        outcome.message.contains('Syntax Error')
    }

    def 'a source without @startuml is an error with no line'() {
        when:
        RenderOutcome outcome = renderer.render('hello world')

        then:
        outcome.error
        outcome.svg == null
        outcome.line == null
        outcome.message != null
    }

    def 'a source with several @startuml blocks renders all of them into one SVG document'() {
        when:
        RenderOutcome outcome = renderer.render('@startuml\n:A;\n@enduml\n@startuml\n:B;\n@enduml')

        then:
        !outcome.error
        outcome.svg.startsWith('<svg')
    }

    def 'a syntax error in a later block is reported with its 1-based line in the whole source'() {
        given: 'a valid first block and a syntax error in the second block (source line 6)'
        String source = '@startuml\n:A;\n@enduml\n' + SYNTAX_ERROR_PUML

        when:
        RenderOutcome outcome = renderer.render(source)

        then:
        outcome.error
        outcome.svg == null
        outcome.line == 6
        outcome.message.contains('Syntax Error')
    }

    // --- ticket #84: the SANDBOX security profile is enforced by the renderer itself --------

    def 'setSecurityProfile installs the given PlantUML profile (the seam the specs use to simulate an operator-set profile)'() {
        when: 'a more permissive profile is installed, as a PLANTUML_SECURITY_PROFILE env var would'
        PlantUmlRenderer.setSecurityProfile(SecurityProfile.INSECURE)

        then:
        SecurityUtils.getSecurityProfile() == SecurityProfile.INSECURE
    }

    def 'render enforces SANDBOX even when a more permissive profile is active: a !include of a readable local file is refused'() {
        given: 'a readable local file with a secret, and a permissive profile active before the render'
        File secret = writePuml('secret.txt', SECRET_TEXT)
        installPermissiveProfile()
        String source = "@startuml\n!include ${secret.absolutePath}\n:action;\n@enduml"

        when:
        RenderOutcome outcome = renderer.render(source)

        then: 'the include is refused and the profile is SANDBOX again after the render'
        outcome.error
        outcome.svg == null
        outcome.message != null
        SecurityUtils.getSecurityProfile() == SecurityProfile.SANDBOX
    }

    def 'render enforces SANDBOX even when a more permissive profile is active: a !includeurl cannot fetch a URL'() {
        given: 'a permissive profile active before the render'
        installPermissiveProfile()
        String source = '@startuml\n!includeurl http://127.0.0.1:1/remote.puml\n:action;\n@enduml'

        when:
        RenderOutcome outcome = renderer.render(source)

        then:
        outcome.error
        outcome.svg == null
        SecurityUtils.getSecurityProfile() == SecurityProfile.SANDBOX
    }

    def 'a !include of a readable local file never leaks its content, whatever profile was active before'() {
        given: 'a readable local file with a secret and a permissive profile (worst case)'
        File secret = writePuml('secret.txt', SECRET_TEXT)
        installPermissiveProfile()
        String source = "@startuml\n!include ${secret.absolutePath}\n:action;\n@enduml"

        when:
        RenderOutcome outcome = renderer.render(source)

        then: 'the outcome is an error or an SVG without the secret — never the file content'
        outcome.error || !outcome.svg.contains(SECRET_TEXT)
    }

    // --- syntaxErrorOf: the PlantUML error shapes the real sources never produce ----------

    def 'syntaxErrorOf returns null for a diagram that is not a PlantUML error'() {
        given:
        BlockUml block = Stub(BlockUml) { getDiagram() >> Stub(Diagram) }

        expect:
        invokeStatic(PlantUmlRenderer, 'syntaxErrorOf', block) == null
    }

    def 'syntaxErrorOf reports a null line with PlantUML text when the error diagram carries no ErrorUml'() {
        given: 'a PSystemError whose firstError is null'
        BlockUml block = Stub(BlockUml) { getDiagram() >> errorDiagram(null) }

        when:
        RenderOutcome outcome = invokeStatic(PlantUmlRenderer, 'syntaxErrorOf', block)

        then:
        outcome.error
        outcome.svg == null
        outcome.line == null
        outcome.message != null
    }

    def 'syntaxErrorOf maps a non-positive error position to a null line'() {
        given: 'an ErrorUml with position 0 (no source line)'
        ErrorUml errorUml = new ErrorUml(ErrorUmlType.SYNTAX_ERROR, 'boom')
        BlockUml block = Stub(BlockUml) { getDiagram() >> errorDiagram(errorUml) }

        when:
        RenderOutcome outcome = invokeStatic(PlantUmlRenderer, 'syntaxErrorOf', block)

        then:
        outcome.error
        outcome.line == null
        outcome.message == 'boom'
    }

    def 'syntaxErrorOf falls back to a generic message when the ErrorUml carries no error text'() {
        given: 'an ErrorUml stub whose final getError() reads a null field'
        ErrorUml errorUml = Stub(ErrorUml)
        BlockUml block = Stub(BlockUml) { getDiagram() >> errorDiagram(errorUml) }

        when:
        RenderOutcome outcome = invokeStatic(PlantUmlRenderer, 'syntaxErrorOf', block)

        then:
        outcome.error
        outcome.line == null
        outcome.message == 'Syntax error'
    }

    // --- the reflective fail-loudly paths: a missing/inaccessible profile field must never
    // --- silently render unsandboxed, so both lookups turn reflection failures into
    // --- IllegalStateException (ticket #84 hardening, driven through the test seams) -------

    def 'currentProfileField fails loudly when PlantUML declares no field of that name (NoSuchFieldException seam)'() {
        when: 'the field lookup runs against a name SecurityUtils does not declare'
        invokeStatic(PlantUmlRenderer, 'currentProfileField', 'noSuchProfileField')

        then: 'an IllegalStateException naming the missing field, caused by the NoSuchFieldException'
        IllegalStateException e = thrown()
        e.message.contains('Cannot enforce the SANDBOX security profile')
        e.message.contains('noSuchProfileField')
        e.cause instanceof NoSuchFieldException
    }

    def 'setSecurityProfile fails loudly when the profile field cannot be set (IllegalAccessException seam)'() {
        given: 'the real profile field without accessible=true, which Field.set always rejects'
        Field notAccessible = SecurityUtils.getDeclaredField('current')

        when:
        PlantUmlRenderer.setSecurityProfile(SecurityProfile.SANDBOX, notAccessible)

        then: 'an IllegalStateException naming the profile, caused by the IllegalAccessException'
        IllegalStateException e = thrown()
        e.message.contains('Cannot install the PlantUML security profile')
        e.message.contains(SecurityProfile.SANDBOX.name())
        e.cause instanceof IllegalAccessException
    }

    // --- helpers ---------------------------------------------------------------------------

    /**
     * Installs a permissive security profile for the feature, as a
     * {@code PLANTUML_SECURITY_PROFILE} env var would set it, so the render
     * must enforce {@code SANDBOX} itself; the class-level {@code cleanup}
     * restores {@code SANDBOX} afterwards.
     */
    private static void installPermissiveProfile() {
        PlantUmlRenderer.setSecurityProfile(SecurityProfile.INSECURE)
    }

    /** A real PlantUML error diagram ({@code PSystemErrorEmpty}) carrying {@code error} as its single error. */
    private static PSystemErrorEmpty errorDiagram(ErrorUml error) {
        List<StringLocated> lines = [new StringLocated('@startuml', null), new StringLocated('@enduml', null)]
        UmlSource source = UmlSource.create(lines, true)
        return new PSystemErrorEmpty(source, lines, error, new PreprocessingArtifact())
    }
}
