package eu.describeit.plantflow.cli.server

import eu.describeit.plantflow.ActivityDiagramParser
import eu.describeit.plantflow.cli.render.PetriNetRenderer
import eu.describeit.plantflow.cli.render.PlantUmlRenderer
import eu.describeit.plantflow.cli.render.RenderEnvelope
import eu.describeit.plantflow.cli.render.RenderOutcome
import eu.describeit.plantflow.engine.PetriNetStructure
import groovy.transform.CompileStatic

/**
 * The {@code POST /api/petrinet/render} step (spec #111, ticket #113): the posted
 * source is parsed and compiled by the {@link ActivityDiagramParser} seam into a
 * {@link PetriNetStructure}, then rendered by the {@link PetriNetRenderer} seam.
 * Maps the outcome to the bare artifact envelope like {@link DiagramRenderStep}:
 * {@code 200 {"svg": ...}}, {@code 422} error envelope — an
 * {@link IllegalArgumentException} from the parser is a {@code 422} with
 * {@code line: null} and the parser's message — and {@code 500}
 * {@code "Rendering failed: ..."} (never the error image) on any other throw.
 */
@CompileStatic
class PetriNetRenderStep implements RenderStep {

    private static final int STATUS_OK = 200
    private static final int STATUS_SYNTAX_ERROR = 422
    private static final int STATUS_INTERNAL_ERROR = 500
    private static final String MSG_RENDER_FAILED = 'Rendering failed: '

    private final PetriNetRenderer petriNetRenderer
    private final ActivityDiagramParser parser

    PetriNetRenderStep(PetriNetRenderer petriNetRenderer, ActivityDiagramParser parser) {
        this.petriNetRenderer = petriNetRenderer
        this.parser = parser
    }

    /**
     * The catches stay broad on purpose for the same reason as
     * {@link DiagramRenderStep#execute}: the endpoint contract requires a JSON 500
     * envelope rather than letting an exception escape to the transport guard.
     * {@code Error}s are deliberately not caught. The CodeNarc
     * CatchException/IllegalCatch suppressions cover exactly these deliberate
     * catches; the ruleset itself is unchanged.
     */
    @Override
    @SuppressWarnings(['CatchException', 'IllegalCatch'])
    RenderHandler.Response execute(String source) {
        // enforce SANDBOX up front, so the profile is active even when the parser
        // rejects the source before any PlantUML call (the renderer re-enforces it)
        PlantUmlRenderer.enforceSandboxProfile()
        PetriNetStructure net
        try {
            net = parser.parse(source)
        } catch (IllegalArgumentException e) {
            return new RenderHandler.Response(STATUS_SYNTAX_ERROR, RenderEnvelope.of(RenderOutcome.error(null, e.message)))
        } catch (Exception e) {
            return failure(e)
        }
        try {
            RenderOutcome outcome = petriNetRenderer.render(net)
            int status = outcome.error ? STATUS_SYNTAX_ERROR : STATUS_OK
            return new RenderHandler.Response(status, RenderEnvelope.of(outcome))
        } catch (Exception e) {
            return failure(e)
        }
    }

    /** The 500 artifact: an error envelope with {@code line: null} and {@code "Rendering failed: ..."}. */
    private static RenderHandler.Response failure(Exception e) {
        // plain concatenation keeps the message a JSON string (a GString would marshal as an object)
        return new RenderHandler.Response(STATUS_INTERNAL_ERROR,
                RenderEnvelope.of(RenderOutcome.error(null, MSG_RENDER_FAILED + (e.message ?: e.class.simpleName))))
    }
}
