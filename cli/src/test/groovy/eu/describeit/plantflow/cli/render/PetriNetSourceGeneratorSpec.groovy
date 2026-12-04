package eu.describeit.plantflow.cli.render

import eu.describeit.plantflow.engine.IncidenceMatrix
import eu.describeit.plantflow.engine.PetriNetBuilder
import eu.describeit.plantflow.engine.PetriNetStructure
import eu.describeit.plantflow.engine.Place
import eu.describeit.plantflow.engine.Transition
import spock.lang.Subject

/**
 * Unit spec for the petri-net source generator (ticket #92, spec #90): the pure
 * function {@code PetriNetStructure → petrinet PlantUML source String}. Golden-style
 * assertions on the emitted text: the {@code !pragma layout smetana} pragma, the
 * inlined plantuml-petrinets macros, the {@code P<index>}/{@code T<index>} aliases,
 * escaped labels, one arc per non-zero Incidence Matrix entry in each direction with
 * weight labels, the top-down {@code digraph}, and determinism.
 */
@Subject(PetriNetSourceGenerator)
class PetriNetSourceGeneratorSpec extends RenderSpecSupport {

    private final PetriNetSourceGenerator generator = new PetriNetSourceGenerator()

    def 'the generated source is one @startuml block: smetana pragma, inlined macros, digraph, @enduml'() {
        given:
        PetriNetStructure net = weightedNet()

        when:
        String source = generator.generate(net)

        then:
        source == expectedSource([
            '  Place("p0",P0)',
            '  Place("p1",P1)',
            '  HTrans("t0",T0)',
            '  HTrans("t1",T1)',
            '  Arc(P0,T0,"2")',
            '  Arc(T1,P0)',
            '  Arc(T0,P1,"3")',
            '  Arc(P1,T1)'])
        source.readLines().count { String line -> line == '@startuml' } == 1
        source.readLines().count { String line -> line == '@enduml' } == 1
    }

    def 'the inlined macros are the vendored library minus its own @startuml/@enduml wrapper, attribution header kept'() {
        given:
        PetriNetStructure net = sequentialNet()

        when:
        String source = generator.generate(net)

        then:
        List<String> lines = source.readLines()
        lines[0] == '@startuml'
        lines[1] == '!pragma layout smetana'
        lines[2..<lines.indexOf('digraph PTnet {')] == libraryLines()
        source.contains('!procedure Place(')
        source.contains('!procedure HTrans(')
        source.contains('!procedure Arc(')
        source.contains('Author: Eden_06')
        source.contains('License: MIT Licence')
        source.contains('Version: 0.1.2')
    }

    def 'places and transitions are keyed by P<index>/T<index> aliases with the label as display name'() {
        given:
        PetriNetStructure net = sequentialNet()

        when:
        String source = generator.generate(net)

        then:
        source.contains('  Place("Start",P0)')
        source.contains('  HTrans("do work",T0)')
        source.contains('  Place("End",P1)')
    }

    def 'one arc per non-zero incidence entry in each direction, weights > 1 labelled, weight 1 unlabelled'() {
        given:
        PetriNetStructure net = weightedNet()

        when:
        String source = generator.generate(net)

        then:
        linesStartingWith(source, 'Arc(') == ['  Arc(P0,T0,"2")', '  Arc(T1,P0)', '  Arc(T0,P1,"3")', '  Arc(P1,T1)']
    }

    def 'backslash and double-quote in labels are escaped'() {
        given:
        PetriNetStructure net = escapedLabelNet()

        when:
        String source = generator.generate(net)

        then:
        source.readLines().contains('  Place("back\\\\slash \\"quoted\\"",P0)')
        source.readLines().contains('  HTrans("a\\\\b",T0)')
    }

    def 'the digraph is top-down: no LeftToRight() call and no rankdir inside the digraph'() {
        given:
        PetriNetStructure net = sequentialNet()

        when:
        String source = generator.generate(net)

        then:
        source.contains('digraph PTnet {')
        String digraphSection = source.substring(source.indexOf('digraph'))
        !digraphSection.contains('LeftToRight()')
        !digraphSection.contains('rankdir')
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
        source.contains('  Place("only place",P0)')
        linesStartingWith(source, 'Arc(').isEmpty()
    }

    def 'a net whose places list is null emits its transitions and no arcs'() {
        given: 'a structure with one transition but a null places list, so both place loops are skipped'
        Transition only = new Transition(0, 'lonely action', null, null)
        PetriNetStructure net = stubNet(null, [only], new IncidenceMatrix(new int[0][1], new int[0][1]))

        when:
        String source = generator.generate(net)

        then:
        source.contains('  HTrans("lonely action",T0)')
        linesStartingWith(source, 'Place(').isEmpty()
        linesStartingWith(source, 'Arc(').isEmpty()
    }

    def 'a net whose transitions list is null emits its places and no arcs'() {
        given: 'a structure with one place but a null transitions list, so both transition loops are skipped'
        Place only = new Place(0, 'only place')
        PetriNetStructure net = stubNet([only], null, new IncidenceMatrix(new int[1][0], new int[1][0]))

        when:
        String source = generator.generate(net)

        then:
        source.contains('  Place("only place",P0)')
        linesStartingWith(source, 'HTrans(').isEmpty()
        linesStartingWith(source, 'Arc(').isEmpty()
    }

    def 'an empty net emits an empty digraph: header and footer only'() {
        given: 'a structure with neither places nor transitions'
        PetriNetStructure net = stubNet([], [], new IncidenceMatrix(new int[0][0], new int[0][0]))

        when:
        String source = generator.generate(net)

        then:
        source == expectedSource([])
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

    private static PetriNetStructure sequentialNet() {
        PetriNetBuilder builder = new PetriNetBuilder()
        Place start = builder.addPlace('Start')
        Place end = builder.addPlace('End')
        Transition action = builder.addTransition('do work')
        builder.connect(start, action)
        builder.connect(action, end)
        builder.setStartPlace(start)
        builder.setEndPlace(end)
        return builder.build()
    }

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

    private static PetriNetStructure escapedLabelNet() {
        PetriNetBuilder builder = new PetriNetBuilder()
        Place place = builder.addPlace('back\\slash "quoted"')
        Transition transition = builder.addTransition('a\\b')
        builder.connect(place, transition)
        builder.setStartPlace(place)
        builder.setEndPlace(place)
        return builder.build()
    }

    /** The vendored library lines as the generator inlines them: the resource minus its own @startuml/@enduml wrapper. */
    private static List<String> libraryLines() {
        return PetriNetSourceGenerator.stripDiagramWrapper(vendoredLibraryText())
    }

    /** The full expected generated source: @startuml, the smetana pragma, the inlined library, the digraph with {@code digraphBodyLines}, @enduml. */
    private static String expectedSource(List<String> digraphBodyLines) {
        List<String> lines = ['@startuml', '!pragma layout smetana'] + libraryLines() +
            (['digraph PTnet {'] + digraphBodyLines + ['}', '@enduml'])
        return lines.join('\n') + '\n'
    }

    /** The lines of {@code source} whose trimmed text starts with {@code prefix}, e.g. the {@code Arc(} lines. */
    private static List<String> linesStartingWith(String source, String prefix) {
        return source.readLines().findAll { String line -> line.trim().startsWith(prefix) }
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
