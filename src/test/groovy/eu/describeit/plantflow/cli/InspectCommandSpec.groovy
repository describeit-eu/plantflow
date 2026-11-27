package eu.describeit.plantflow.cli

import eu.describeit.plantflow.engine.DefaultPetriNet
import eu.describeit.plantflow.engine.IncidenceMatrix
import eu.describeit.plantflow.engine.PetriNetStructure
import eu.describeit.plantflow.engine.Place
import spock.lang.Specification
import spock.lang.Subject
import spock.lang.TempDir

import java.nio.file.Path
import java.lang.reflect.Method

/**
 * Unit-level scenarios for {@link InspectCommand} paths that cannot be
 * reached through {@code PlantFlowCli.execute} with a real .puml file:
 * the IOException branch of {@code run} (the file must pass the readability
 * check and then fail to open) and the default {@code Place} role of
 * {@code roleOf} (no parsed diagram produces a place label outside the
 * known patterns).
 */
@Subject(InspectCommand)
class InspectCommandSpec extends Specification {

    @TempDir
    Path tempDir

    private ByteArrayOutputStream outBuffer
    private ByteArrayOutputStream errBuffer

    def setup() {
        outBuffer = new ByteArrayOutputStream()
        errBuffer = new ByteArrayOutputStream()
    }

    def 'run reports an IO error like an invalid diagram when the file cannot be opened after the readability check'() {
        given: 'a File that claims to be a readable file but points at a missing path'
        String missingPath = tempDir.resolve('ghost.puml').toString()
        File ghost = new File(missingPath) {
            @Override
            boolean isFile() { true }

            @Override
            boolean canRead() { true }
        }

        when:
        int exitCode = new InspectCommand().run(ghost, false, new PrintStream(outBuffer), new PrintStream(errBuffer))

        then: 'the IOException from parsing is reported like a validation error'
        exitCode == PlantFlowCli.EXIT_FAILURE
        stderr().startsWith('Validation error: ')
        stderr() != 'Validation error: \n'
        stdout().isEmpty()
    }

    def 'roleOf falls back to the plain Place role for a label outside the known patterns'() {
        given: 'a net whose middle place carries a label no pattern matches and is neither start nor end'
        Place start = new Place(0, 'start')
        Place custom = new Place(1, 'custom place')
        Place end = new Place(2, 'end')
        def matrix = new IncidenceMatrix([[1], [0], [0]] as int[][], [[0], [0], [1]] as int[][])
        PetriNetStructure net = new DefaultPetriNet([start, custom, end], [], matrix, start, end)
        Method roleOf = InspectCommand.getDeclaredMethod('roleOf', Place, PetriNetStructure)
        roleOf.accessible = true

        when:
        Object role = roleOf.invoke(null, custom, net)

        then:
        role == 'Place'
    }

    private String stdout() {
        outBuffer.toString('UTF-8')
    }

    private String stderr() {
        errBuffer.toString('UTF-8')
    }
}
