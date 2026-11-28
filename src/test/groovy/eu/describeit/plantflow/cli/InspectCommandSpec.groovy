package eu.describeit.plantflow.cli

import eu.describeit.plantflow.engine.DefaultPetriNet
import eu.describeit.plantflow.engine.IncidenceMatrix
import eu.describeit.plantflow.engine.PetriNetStructure
import eu.describeit.plantflow.engine.Place
import spock.lang.Subject

import java.lang.reflect.Method

/**
 * Unit-level scenarios for {@link InspectCommand} paths that cannot be
 * reached through {@code PlantFlowCli.execute} with a real .puml file:
 * the IOException branch of {@code run} (the file must pass the readability
 * check and then fail to open) and the {@code roleOf} roles (start, end and
 * the default {@code Place} fallback for a label outside the known patterns).
 */
@Subject(InspectCommand)
class InspectCommandSpec extends CliSpecSupport {

    def 'run reports an IO error like an invalid diagram when the file cannot be opened after the readability check'() {
        given: 'a File that claims to be a readable file but points at a missing path'
        File ghost = stubFile(tempDir.resolve('ghost.puml').toString(), true, true)

        when:
        int exitCode = new InspectCommand().run(ghost, false, outStream(), errStream())

        then: 'the IOException from parsing is reported like a validation error'
        exitCode == PlantFlowCli.EXIT_FAILURE
        stderr().startsWith('Validation error: ')
        stderr().contains('No such file or directory')
        stderr() != 'Validation error: \n'
        stdout().isEmpty()
    }

    def 'roleOf maps start and end places and falls back to the plain Place role outside the known patterns'() {
        given: 'a net whose middle place carries a label no pattern matches and is neither start nor end'
        Place start = new Place(0, 'start')
        Place custom = new Place(1, 'custom place')
        Place end = new Place(2, 'end')
        def matrix = new IncidenceMatrix([[1], [0], [0]] as int[][], [[0], [0], [1]] as int[][])
        PetriNetStructure net = new DefaultPetriNet([start, custom, end], [], matrix, start, end)
        Method roleOf = InspectCommand.getDeclaredMethod('roleOf', Place, PetriNetStructure)
        roleOf.accessible = true

        expect:
        roleOf.invoke(null, start, net) == 'Start'
        roleOf.invoke(null, end, net) == 'End'
        roleOf.invoke(null, custom, net) == 'Place'
    }
}
