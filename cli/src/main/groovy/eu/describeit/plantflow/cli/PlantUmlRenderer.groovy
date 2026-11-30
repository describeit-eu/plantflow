package eu.describeit.plantflow.cli

import groovy.transform.CompileStatic
import net.sourceforge.plantuml.BlockUml
import net.sourceforge.plantuml.ErrorUml
import net.sourceforge.plantuml.FileFormat
import net.sourceforge.plantuml.FileFormatOption
import net.sourceforge.plantuml.SourceStringReader
import net.sourceforge.plantuml.core.Diagram
import net.sourceforge.plantuml.error.PSystemError

/**
 * The PlantUML rendering seam of the Render Server (ticket #83, ADR-0013):
 * renders PlantUML source to SVG with the MIT-licensed {@code plantuml-mit}
 * library. Render only — no Activity Diagram Parser validation, so any
 * diagram PlantUML accepts is rendered. A PlantUML syntax error is reported
 * as an {@link RenderOutcome} error (1-based line plus PlantUML's message);
 * the error image PlantUML would otherwise draw is never produced.
 */
@CompileStatic
class PlantUmlRenderer {

    private static final String NO_DIAGRAM_MESSAGE = 'No @startuml found in the source'
    private static final String FALLBACK_MESSAGE = 'Syntax error'
    private static final FileFormatOption SVG_FORMAT = new FileFormatOption(FileFormat.SVG)

    /**
     * Renders {@code source} to an SVG document, or reports the first PlantUML
     * syntax error found in any block (1-based line, or null when PlantUML
     * reports none).
     */
    RenderOutcome render(String source) {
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
