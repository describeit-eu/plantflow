package eu.describeit.plantflow.cli.render

import eu.describeit.plantflow.engine.IncidenceMatrix
import eu.describeit.plantflow.engine.PetriNetBuilder
import eu.describeit.plantflow.engine.PetriNetStructure
import eu.describeit.plantflow.engine.Place
import eu.describeit.plantflow.engine.Transition
import spock.lang.Subject

/**
 * Unit spec for the petri-net source generator (ticket #92, spec #90, ADR-0014): the pure
 * function {@code PetriNetStructure → petrinet PlantUML source String}. Golden-style
 * assertions on the emitted text: the {@code !pragma layout smetana} pragma, the inlined
 * plantuml-petrinets macros, the class-diagram node and arc lines mirroring the library's
 * Place/HTrans/Arc semantics (ticket #93's resolved incantation: DOT cannot render under
 * the enforced SANDBOX profile, so the net is not emitted as DOT or macro calls), the
 * {@code P<index>}/{@code T<index>} aliases, escaped labels, one arc per non-zero
 * Incidence Matrix entry in each direction with weight labels, the top-down layout, and
 * determinism.
 */
@Subject(PetriNetSourceGenerator)
class PetriNetSourceGeneratorSpec extends RenderSpecSupport {

    private final PetriNetSourceGenerator generator = new PetriNetSourceGenerator()

    def 'the generated source is one @startuml block: smetana pragma, inlined macros, node and arc lines, @enduml'() {
        given:
        PetriNetStructure net = weightedNet()

        when:
        String source = generator.generate(net)

        then:
        source == expectedSource([
            '  interface "p0" as P0',
            '  interface "p1" as P1',
            '  class "t0" as T0',
            '  class "t1" as T1',
            '  P0 --> T0 : 2',
            '  T1 --> P0',
            '  T0 --> P1 : 3',
            '  P1 --> T1'])
        source.readLines().count { String line -> line == '@startuml' } == 1
        source.readLines().count { String line -> line == '@enduml' } == 1
    }

    def 'the inlined macros are the vendored library minus its own @startuml/@enduml wrapper, attribution header kept'() {
        given:
        PetriNetStructure net = sequentialNet('Start', 'End')

        when:
        String source = generator.generate(net)

        then:
        List<String> lines = source.readLines()
        lines[0] == '@startuml'
        lines[1] == '!pragma layout smetana'
        lines[2..<(2 + libraryLines().size())] == libraryLines()
        source.contains('!procedure Place(')
        source.contains('!procedure HTrans(')
        source.contains('!procedure Arc(')
        source.contains('Author: Eden_06')
        source.contains('License: MIT Licence')
        source.contains('Version: 0.1.2')
    }

    def 'the net is emitted as direct class-diagram lines, not as DOT statements and not as macro calls (ADR-0014 resolved incantation)'() {
        given:
        PetriNetStructure net = sequentialNet('Start', 'End')

        when:
        List<String> body = bodyOf(generator.generate(net))

        then:
        body == ['  interface "Start" as P0', '  interface "End" as P1', '  class "do work" as T0', '  P0 --> T0', '  T0 --> P1']
        !body.join('\n').contains('digraph')
        !body.join('\n').contains('Place(')
        !body.join('\n').contains('HTrans(')
        !body.join('\n').contains('Arc(')
        !body.join('\n').contains('shape=')
    }

    def 'places and transitions are keyed by P<index>/T<index> aliases with the label as display name'() {
        given:
        PetriNetStructure net = sequentialNet('Start', 'End')

        when:
        String source = generator.generate(net)

        then:
        source.contains('  interface "Start" as P0')
        source.contains('  class "do work" as T0')
        source.contains('  interface "End" as P1')
    }

    def 'one arc per non-zero incidence entry in each direction, weights > 1 labelled, weight 1 unlabelled'() {
        given:
        PetriNetStructure net = weightedNet()

        when:
        String source = generator.generate(net)

        then:
        linesContaining(source, ' --> ') == ['  P0 --> T0 : 2', '  T1 --> P0', '  T0 --> P1 : 3', '  P1 --> T1']
    }

    def 'backslash is escaped as double backslash and double-quote as doubled quote in labels'() {
        given:
        PetriNetStructure net = escapedLabelNet()

        when:
        String source = generator.generate(net)

        then:
        source.readLines().contains('  interface "back\\\\slash ""quoted""" as P0')
        source.readLines().contains('  class "a\\\\b" as T0')
    }

    def 'the layout is top-down: the emitted body has no digraph, no rankdir, no LeftToRight(), no left-to-right direction'() {
        given:
        PetriNetStructure net = sequentialNet('Start', 'End')

        when:
        String body = bodyOf(generator.generate(net)).join('\n')

        then:
        !body.contains('digraph')
        !body.contains('rankdir')
        !body.contains('LeftToRight()')
        !body.contains('left to right direction')
    }

    def 'deterministic: the same structure always yields identical text'() {
        given:
        PetriNetStructure net = weightedNet()

        expect:
        generator.generate(net) == new PetriNetSourceGenerator().generate(net)
        generator.generate(net) == generator.generate(net)
        generator.generate(weightedNet()) == generator.generate(net)
    }

    def 'a net without transitions emits its places and no arcs'() {
        given:
        PetriNetBuilder builder = new PetriNetBuilder()
        Place only = builder.addPlace('only place')
        builder.setStartPlace(only)
        builder.setEndPlace(only)
        PetriNetStructure net = builder.build()

        when:
        String source = generator.generate(net)

        then:
        source.contains('  interface "only place" as P0')
        linesContaining(source, ' --> ').isEmpty()
    }

    def 'a net whose places list is null emits its transitions and no arcs'() {
        given: 'a structure with one transition but a null places list, so both place loops are skipped'
        Transition only = new Transition(0, 'lonely action', null, null)
        PetriNetStructure net = stubNet(null, [only], new IncidenceMatrix(new int[0][1], new int[0][1]))

        when:
        String source = generator.generate(net)

        then:
        source.contains('  class "lonely action" as T0')
        linesContaining(source, 'interface ').isEmpty()
        linesContaining(source, ' --> ').isEmpty()
    }

    def 'a net whose transitions list is null emits its places and no arcs'() {
        given: 'a structure with one place but a null transitions list, so both transition loops are skipped'
        Place only = new Place(0, 'only place')
        PetriNetStructure net = stubNet([only], null, new IncidenceMatrix(new int[1][0], new int[1][0]))

        when:
        String source = generator.generate(net)

        then:
        source.contains('  interface "only place" as P0')
        linesContaining(source, 'class ').isEmpty()
        linesContaining(source, ' --> ').isEmpty()
    }

    def 'an empty net emits no nodes and no arcs: header, pragma, inlined macros, @enduml only'() {
        given: 'a structure with neither places nor transitions'
        PetriNetStructure net = stubNet([], [], new IncidenceMatrix(new int[0][0], new int[0][0]))

        when:
        String source = generator.generate(net)

        then:
        source == expectedSource([])
    }

    def 'the inlined library copy normalizes the deprecated bare _var variables to $_var (no deprecation warning in the SVG)'() {
        given:
        PetriNetStructure net = sequentialNet('Start', 'End')

        when:
        String source = generator.generate(net)

        then:
        source.contains('!$_token=')
        source.contains('!$_placeStyle=')
        source.contains('!$_transStyle=')
        !source.readLines().any { String line -> line ==~ /!_[A-Za-z]+=.*/ }
        source.contains('!procedure Place($_name')
    }

    def 'normalizeLegacyVariables prefixes every bare _var token with $ and leaves other text alone'() {
        expect:
        PetriNetSourceGenerator.normalizeLegacyVariables(['!_token="x"', 'rankdir="LR"', '// _comment stays', 'a _b and _c'])
                == ['!$_token="x"', 'rankdir="LR"', '// $_comment stays', 'a $_b and $_c']
    }

    def 'stripDiagramWrapper removes the library own @startuml/@enduml wrapper lines'() {
        expect:
        PetriNetSourceGenerator.stripDiagramWrapper('@startuml\n!procedure X()\n!end procedure\n@enduml\n') ==
            ['!procedure X()', '!end procedure']
    }

    def 'loadLibrarySource reads the vendored library from the classpath verbatim'() {
        expect:
        PetriNetSourceGenerator.loadLibrarySource(PetriNetSourceGenerator.LIBRARY_RESOURCE_PATH) == vendoredLibraryText()
    }

    def 'loadLibrarySource fails loudly when the vendored resource is not on the classpath'() {
        when:
        PetriNetSourceGenerator.loadLibrarySource('/no/such/plantuml-petrinets.iuml')

        then:
        IllegalStateException e = thrown()
        e.message.contains('/no/such/plantuml-petrinets.iuml')
    }

    // --- fixtures and helpers -----------------------------------------------------------------

    /** A two-place/two-transition net with weights 2 and 3 on two arcs (the weight-label seam). */
    private static PetriNetStructure weightedNet() {
        PetriNetBuilder builder = new PetriNetBuilder()
        Place p0 = builder.addPlace('p0')
        Place p1 = builder.addPlace('p1')
        Transition t0 = builder.addTransition('t0')
        Transition t1 = builder.addTransition('t1')
        builder.connect(p0, t0, 2)
        builder.connect(t0, p1, 3)
        builder.connect(p1, t1)
        builder.connect(t1, p0)
        builder.setStartPlace(p0)
        builder.setEndPlace(p1)
        return builder.build()
    }

    /** The vendored library lines as the generator inlines them: the resource minus its own @startuml/@enduml wrapper, with legacy variables normalized. */
    private static List<String> libraryLines() {
        return PetriNetSourceGenerator.normalizeLegacyVariables(PetriNetSourceGenerator.stripDiagramWrapper(vendoredLibraryText()))
    }

    /** The full expected generated source: @startuml, the smetana pragma, the inlined library, the node/arc lines, @enduml. */
    private static String expectedSource(List<String> bodyLines) {
        List<String> lines = ['@startuml', '!pragma layout smetana'] + libraryLines() + bodyLines + ['@enduml']
        return lines.join('\n') + '\n'
    }

    /** The node/arc lines of {@code source}: everything after the inlined library, without the trailing @enduml. */
    private static List<String> bodyOf(String source) {
        List<String> lines = source.readLines()
        return lines[(2 + libraryLines().size())..<lines.size() - 1]
    }

    /** The lines of {@code source} containing {@code marker}, e.g. the {@code  --> } arc lines. */
    private static List<String> linesContaining(String source, String marker) {
        return source.readLines().findAll { String line -> line.contains(marker) }
    }

    /** A PetriNetStructure stub with the given places, transitions and Incidence Matrix (the null-list seams). */
    private PetriNetStructure stubNet(List<Place> places, List<Transition> transitions, IncidenceMatrix matrix) {
        return Stub(PetriNetStructure) {
            getPlaces() >> places
            getTransitions() >> transitions
            getIncidenceMatrix() >> matrix
        }
    }
}
