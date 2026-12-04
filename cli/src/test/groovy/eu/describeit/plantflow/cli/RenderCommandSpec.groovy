package eu.describeit.plantflow.cli

import eu.describeit.plantflow.cli.render.PlantUmlRenderer
import spock.lang.Subject
import spock.lang.Unroll

/**
 * Unit spec for the {@code render <file.puml>} subcommand (ticket #91,
 * spec #90): the injectable {@link PlantUmlRenderer} seam (a throwing renderer
 * is reported as a render error, never a crash), the read-time I/O failure,
 * the unreadable-file report and the default constructor wiring the real
 * renderer.
 */
@Subject(RenderCommand)
class RenderCommandSpec extends CliSpecSupport {

    def 'the default constructor renders with the real PlantUmlRenderer'() {
        when:
        int exitCode = new RenderCommand().run(writePuml('valid.puml', SEQUENTIAL_PUML), false, outStream(), errStream())

        then:
        assertSvgSuccess(exitCode, 'Hello world')
    }

    def 'a renderer that throws exits 1 with a render error on stderr and no SVG on stdout'() {
        given:
        PlantUmlRenderer throwing = Stub(PlantUmlRenderer) {
            render(_) >> { throw new IllegalStateException('boom') }
        }

        when:
        int exitCode = new RenderCommand(throwing).run(writePuml('valid.puml', SEQUENTIAL_PUML), false, outStream(), errStream())

        then:
        assertRenderFailure(exitCode, 'Render error', 'boom')
    }

    def 'a renderer that throws a message-less exception exits 1 and reports the exception class name'() {
        given:
        PlantUmlRenderer throwing = Stub(PlantUmlRenderer) {
            render(_) >> { throw new IllegalStateException() }
        }

        when:
        int exitCode = new RenderCommand(throwing).run(writePuml('valid.puml', SEQUENTIAL_PUML), false, outStream(), errStream())

        then:
        exitCode == 1
        stderr() == 'Render error: Rendering failed: IllegalStateException\n'
        stdout().isEmpty()
    }

    def 'a file that claims to be readable but cannot be read exits 1 with the I/O error message'() {
        given: 'a File that claims to be readable but whose path does not exist'
        File broken = stubFile(tempDir.resolve('gone.puml').toString(), true, true)

        when:
        int exitCode = new RenderCommand().run(broken, false, outStream(), errStream())

        then:
        assertRenderFailure(exitCode, 'Render error', 'No such file or directory')
    }

    @Unroll
    def 'an unreadable file exits 1 with the standard unreadable-file report (json: #json)'() {
        given:
        File unreadable = stubFile(tempDir.resolve('secret.puml').toString(), true, false)

        when:
        int exitCode = new RenderCommand().run(unreadable, json, outStream(), errStream())

        then:
        assertUnreadableFileReport(json, exitCode, unreadable.path)

        where:
        json << [false, true]
    }
}
