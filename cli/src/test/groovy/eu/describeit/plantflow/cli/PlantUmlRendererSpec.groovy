package eu.describeit.plantflow.cli

import spock.lang.Subject

/**
 * Spec for the PlantUML rendering seam of the Render Server (ticket #83,
 * ADR-0013): PlantUML source in, either the rendered SVG or the syntax-error
 * line and message out. Render only — no Activity Diagram Parser validation.
 */
@Subject(PlantUmlRenderer)
class PlantUmlRendererSpec extends CliSpecSupport {

    private final PlantUmlRenderer renderer = new PlantUmlRenderer()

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
        String source = '@startuml\nstart\n:foo;\n:bar\nend\n@enduml'

        when:
        RenderOutcome outcome = renderer.render(source)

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
}
