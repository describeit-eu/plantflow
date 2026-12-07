package eu.describeit.plantflow.cli.render

import eu.describeit.plantflow.ActivityDiagramParser
import eu.describeit.plantflow.engine.PetriNetStructure
import net.sourceforge.plantuml.security.SecurityProfile
import net.sourceforge.plantuml.security.SecurityUtils
import spock.lang.Subject

/**
 * Unit spec for the Petri Net Renderer (ticket #93, spec #90, ADR-0014): the component
 * composing the {@link PetriNetSourceGenerator} with the existing {@link PlantUmlRenderer}
 * into the existing {@link RenderOutcome}. It asserts the composition (the generated source
 * is exactly what the renderer receives), the pass-through of error outcomes (1-based line
 * + message), and the end-to-end renderability of the generated source under the enforced
 * {@code SANDBOX} profile — the resolved incantation verified against plantuml-mit
 * 1.2026.10: the SVG carries the Place/Transition labels and is never the suppressed
 * DOT image, with no external Graphviz {@code dot} binary.
 */
@Subject(PetriNetRenderer)
class PetriNetRendererSpec extends RenderSpecSupport {

    def 'composes generator then renderer: the generated source is exactly what the PlantUML renderer receives'() {
        given:
        PetriNetStructure net = sequentialNet()
        PetriNetSourceGenerator generator = Stub(PetriNetSourceGenerator) {
            generate(net) >> 'GENERATED SOURCE'
        }
        PlantUmlRenderer renderer = Stub(PlantUmlRenderer) {
            render('GENERATED SOURCE') >> RenderOutcome.success('<svg>net</svg>')
        }

        when:
        RenderOutcome outcome = new PetriNetRenderer(generator, renderer).render(net)

        then:
        !outcome.error
        outcome.svg == '<svg>net</svg>'
    }

    def 'passes a render error outcome through with its 1-based line and message'() {
        given:
        PetriNetSourceGenerator generator = Stub(PetriNetSourceGenerator) {
            generate(_) >> 'GENERATED SOURCE'
        }
        PlantUmlRenderer renderer = Stub(PlantUmlRenderer) {
            render('GENERATED SOURCE') >> RenderOutcome.error(7, 'Syntax Error?')
        }

        when:
        RenderOutcome outcome = new PetriNetRenderer(generator, renderer).render(sequentialNet())

        then:
        outcome.error
        outcome.line == 7
        outcome.message == 'Syntax Error?'
        outcome.svg == null
    }

    def 'the default constructor renders a compiled net end-to-end: the SVG contains the Place and Transition labels'() {
        given:
        PetriNetStructure net = new ActivityDiagramParser().parse(SEQUENTIAL_PUML)

        when:
        RenderOutcome outcome = new PetriNetRenderer().render(net)

        then:
        !outcome.error
        outcome.svg.startsWith('<svg')
        outcome.svg.contains('start')
        outcome.svg.contains('P_1')
        outcome.svg.contains('end')
        outcome.svg.contains('Hello world')
        outcome.svg.contains('groovy goodness')
        !outcome.svg.contains('deprecated')
    }

    def 'places render as plain circles and transitions as plain rectangles — no UML interface/class icons'() {
        given:
        PetriNetStructure net = new ActivityDiagramParser().parse(SEQUENTIAL_PUML)

        when:
        RenderOutcome outcome = new PetriNetRenderer().render(net)

        then:
        !outcome.error
        String svg = outcome.svg
        String placeGroup = entityGroup(svg, 'P0')
        (placeGroup.contains('<circle') || placeGroup.contains('<ellipse'))
        !placeGroup.contains('#B4A7E5') && !placeGroup.contains('#ADD1B2')
        !placeGroup.contains('font-style="italic"')
        String transitionGroup = entityGroup(svg, 'T0')
        transitionGroup.contains('<rect')
        !transitionGroup.contains('#B4A7E5') && !transitionGroup.contains('#ADD1B2')
        !transitionGroup.contains('font-style="italic"')
    }

    private static String entityGroup(String svg, String name) {
        int start = svg.indexOf("data-qualified-name=\"${name}\"")
        assert start >= 0: "no entity ${name} in the SVG"
        int end = svg.indexOf('</g>', start)
        return svg.substring(start, end)
    }

    def 'the generated source never yields the suppressed DOT image: rendering works with no external Graphviz dot binary'() {
        given:
        PetriNetStructure net = new ActivityDiagramParser().parse(CONDITIONAL_PUML)

        when:
        RenderOutcome outcome = new PetriNetRenderer().render(net)

        then:
        !outcome.error
        !outcome.svg.contains('suppressed')
        outcome.svg.contains('approve')
        outcome.svg.contains('reject')
        outcome.svg.contains('P_if_1_decision')
    }

    def 'a label with backslash and double-quote still renders: the escaping keeps the generated source parseable'() {
        given:
        PetriNetStructure net = escapedLabelNet()

        when:
        RenderOutcome outcome = new PetriNetRenderer().render(net)

        then:
        !outcome.error
        outcome.svg.contains('back\\slash')
        outcome.svg.contains('quoted')
        outcome.svg.contains('a\\b')
    }

    def 'a generated source PlantUML rejects yields the error outcome (no @startuml)'() {
        given:
        PetriNetSourceGenerator generator = Stub(PetriNetSourceGenerator) {
            generate(_) >> 'plain text, no diagram'
        }

        when:
        RenderOutcome outcome = new PetriNetRenderer(generator, new PlantUmlRenderer()).render(sequentialNet())

        then:
        outcome.error
        outcome.line == null
        outcome.message.contains('No @startuml')
    }

    def 'rendering succeeds under an active permissive profile because the PlantUML renderer enforces SANDBOX itself'() {
        given: 'a permissive profile installed, as a PLANTUML_SECURITY_PROFILE env var would set'
        installPermissiveProfile()
        PetriNetStructure net = new ActivityDiagramParser().parse(SEQUENTIAL_PUML)

        when:
        RenderOutcome outcome = new PetriNetRenderer().render(net)

        then:
        !outcome.error
        outcome.svg.startsWith('<svg')
        SecurityUtils.getSecurityProfile() == SecurityProfile.SANDBOX
    }
}
