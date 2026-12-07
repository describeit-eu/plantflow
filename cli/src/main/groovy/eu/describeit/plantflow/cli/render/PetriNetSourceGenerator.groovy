package eu.describeit.plantflow.cli.render

import eu.describeit.plantflow.engine.IncidenceMatrix
import eu.describeit.plantflow.engine.PetriNetStructure
import eu.describeit.plantflow.engine.Place
import eu.describeit.plantflow.engine.Transition
import groovy.transform.CompileStatic

import java.util.regex.Matcher
import java.util.regex.Pattern

/**
 * The generator half of the Petri Net Renderer (ticket #92, spec #90, ADR-0014):
 * a pure function {@link PetriNetStructure} → petrinet PlantUML source {@code String},
 * so the same net always yields identical text. The emitted text is one
 * {@code @startuml} block containing the {@code !pragma layout smetana} pragma
 * (PlantUML's bundled pure-Java Graphviz replacement — no external {@code dot}
 * binary) and the macro definitions of the vendored plantuml-petrinets library
 * inlined with its own {@code @startuml}/{@code @enduml} wrapper stripped (the
 * enforced {@code SANDBOX} profile forbids {@code !include}). The net itself is
 * emitted as direct class-diagram lines mirroring the library's {@code Place}/
 * {@code HTrans}/{@code Arc} semantics — not as macro calls and not as DOT —
 * because (verified against the resolved plantuml-mit 1.2026.10, ADR-0014):
 * DOT only parses inside {@code @startdot} and DOT→SVG is suppressed under the
 * enforced {@code SANDBOX} profile (upstream issue #2495), while macro arguments
 * cannot carry double quotes; class-diagram lines render through the bundled
 * Smetana engine. Each Place is a {@code circle} keyed by alias
 * {@code P<index>} with the Place label as display name (rendered as a plain
 * circle, not as a UML interface), each Transition a {@code rectangle} keyed
 * by {@code T<index>} (a plain box, not as a UML class); backslash is
 * escaped as {@code \\} and double-quote as {@code ""} in labels; one arc
 * ({@code -->}) per non-zero Incidence Matrix entry in each direction (input
 * weight → place→transition, output weight → transition→place), labelled with
 * the weight when greater than 1. The class diagram is laid out top-down by
 * default (no {@code left to right direction}). Styling is plain (no Start/End
 * colours).
 */
@CompileStatic
class PetriNetSourceGenerator {

    /** The vendored plantuml-petrinets library as a cli classpath resource (ADR-0014 provenance). */
    static final String LIBRARY_RESOURCE_PATH = '/eu/describeit/plantflow/cli/render/plantuml-petrinets.iuml'

    private static final String STARTUML = '@startuml'
    private static final String ENDUML = '@enduml'
    private static final String SMETANA_PRAGMA = '!pragma layout smetana'
    private static final String PLACE_LINE = 'circle'
    private static final String TRANSITION_LINE = 'rectangle'
    private static final String ARC = ' --> '
    private static final String WEIGHT_LABEL = ' : '
    private static final String INDENT = '  '
    private static final String NEWLINE = '\n'
    private static final String UTF_8 = 'UTF-8'

    /** The library's bare {@code _var} variable tokens; PlantUML deprecates them in favor of {@code $_var}. */
    private static final Pattern LEGACY_VARIABLE = Pattern.compile('\\b(_[A-Za-z]+)')

    private final List<String> libraryLines = normalizeLegacyVariables(stripDiagramWrapper(loadLibrarySource(LIBRARY_RESOURCE_PATH)))

    /** Reads the vendored library from the classpath; fails loudly when it is missing. Package-private seam for the specs. */
    static String loadLibrarySource(String resourcePath) {
        InputStream stream = PetriNetSourceGenerator.getResourceAsStream(resourcePath)
        if (stream == null) {
            throw new IllegalStateException("Vendored plantuml-petrinets library not found on the classpath: ${resourcePath}")
        }
        return stream.getText(UTF_8)
    }

    /** Strips the library's own {@code @startuml}/{@code @enduml} wrapper so its macros can be inlined into our block. */
    static List<String> stripDiagramWrapper(String librarySource) {
        return librarySource.readLines().findAll { String line -> line.trim() != STARTUML && line.trim() != ENDUML }
    }

    /**
     * Rewrites the library's deprecated bare {@code _var} variable tokens to PlantUML's
     * {@code $_var} form, so the inlined copy renders no "declared without '$'" deprecation
     * warning into the SVG. Applied to the inlined copy only — the vendored resource stays
     * byte-verbatim upstream. Package-private seam for the specs.
     */
    static List<String> normalizeLegacyVariables(List<String> lines) {
        return lines.collect { String line ->
            Matcher matcher = LEGACY_VARIABLE.matcher(line)
            StringBuilder out = new StringBuilder()
            while (matcher.find()) {
                matcher.appendReplacement(out, Matcher.quoteReplacement('$' + matcher.group(1)))
            }
            matcher.appendTail(out)
            out.toString()
        }
    }

    /** Generates the petrinet PlantUML source of {@code net}; deterministic for a given structure. */
    String generate(PetriNetStructure net) {
        List<String> lines = [STARTUML, SMETANA_PRAGMA]
        lines.addAll(libraryLines)
        appendNodes(lines, net)
        appendArcs(lines, net)
        lines.add(ENDUML)
        return lines.join(NEWLINE) + NEWLINE
    }

    private static void appendNodes(List<String> lines, PetriNetStructure net) {
        for (Place place : net.places) {
            lines.add(INDENT + "${PLACE_LINE} \"${escapeLabel(place.label)}\" as ${placeAlias(place)}")
        }
        for (Transition transition : net.transitions) {
            lines.add(INDENT + "${TRANSITION_LINE} \"${escapeLabel(transition.label)}\" as ${transitionAlias(transition)}")
        }
    }

    private static void appendArcs(List<String> lines, PetriNetStructure net) {
        IncidenceMatrix matrix = net.incidenceMatrix
        for (Place place : net.places) {
            for (Transition transition : net.transitions) {
                addArc(lines, placeAlias(place), transitionAlias(transition), matrix.getInputWeight(place.index, transition.index))
                addArc(lines, transitionAlias(transition), placeAlias(place), matrix.getOutputWeight(place.index, transition.index))
            }
        }
    }

    private static String placeAlias(Place place) {
        return "P${place.index}"
    }

    private static String transitionAlias(Transition transition) {
        return "T${transition.index}"
    }

    private static void addArc(List<String> lines, String from, String to, int weight) {
        if (weight > 0) {
            String weightLabel = weight > 1 ? "${WEIGHT_LABEL}${weight}" : ''
            lines.add(INDENT + "${from}${ARC}${to}${weightLabel}")
        }
    }

    private static String escapeLabel(String label) {
        return label.replace('\\', '\\\\').replace('"', '""')
    }
}
