package eu.describeit.plantflow.cli.render

import eu.describeit.plantflow.engine.PetriNetStructure
import groovy.transform.CompileStatic

/**
 * The renderer half of the Petri Net Renderer (ticket #93, spec #90, ADR-0014):
 * composes the {@link PetriNetSourceGenerator} with the existing {@link PlantUmlRenderer}
 * into the existing {@link RenderOutcome} — the compiled net ({@link PetriNetStructure})
 * is generated to petrinet PlantUML source and that source is rendered to an SVG document,
 * or to a render error with the 1-based line and message. The generate-then-render
 * two-step stays internal: there is no CLI flag to print the intermediate text.
 *
 * <p>Rendering runs under the enforced {@code SANDBOX} security profile inside
 * {@link PlantUmlRenderer}, and the layout is the bundled Smetana engine
 * ({@code !pragma layout smetana} in the generated source), so no external Graphviz
 * {@code dot} binary is needed (ADR-0014: the resolved incantation).
 */
@CompileStatic
class PetriNetRenderer {

    private final PetriNetSourceGenerator generator
    private final PlantUmlRenderer renderer

    PetriNetRenderer() {
        this(new PetriNetSourceGenerator(), new PlantUmlRenderer())
    }

    /** Package-private seam: the specs inject stubbed components. */
    PetriNetRenderer(PetriNetSourceGenerator generator, PlantUmlRenderer renderer) {
        this.generator = generator
        this.renderer = renderer
    }

    /** Renders {@code net} to an SVG document, or reports the render error (1-based line + message). */
    RenderOutcome render(PetriNetStructure net) {
        return renderer.render(generator.generate(net))
    }
}
