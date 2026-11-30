package eu.describeit.plantflow.cli

import eu.describeit.plantflow.Marshaller
import groovy.cli.picocli.OptionAccessor
import net.sourceforge.plantuml.security.SecurityProfile
import net.sourceforge.plantuml.security.SecurityUtils
import spock.lang.Subject
import spock.lang.Timeout

import java.net.InetAddress
import java.net.URI
import java.net.http.HttpResponse
import java.util.concurrent.TimeUnit

/**
 * Hardening spec of the Render Server (ticket #84, parent spec #81, ADR-0013),
 * on an ephemeral port via {@link RenderServerSpecSupport}:
 * <ul>
 *   <li>sandboxed rendering — every render runs under PlantUML's {@code SANDBOX}
 *       security profile enforced by the server itself, so a {@code !include} of
 *       a readable local file is refused even when a more permissive profile was
 *       active (as an operator environment would set it);</li>
 *   <li>the 1 MB request-body limit — a body over the limit returns {@code 413}
 *       without being rendered, a body just under the limit is still
 *       processed;</li>
 *   <li>loopback by default — without {@code --host} the server binds to a
 *       loopback address only; {@code --host} overrides it.</li>
 * </ul>
 * The 200/422/400/405 contract of ticket #83 stays intact (see
 * {@link RenderServerSpec}).
 */
@Subject([RenderServer, RenderHandler, PlantUmlRenderer, ServeCommand])
class RenderServerHardeningSpec extends RenderServerSpecSupport {

    def cleanup() {
        // never leave a permissive profile behind for other specs (the base cleanup stops the server)
        PlantUmlRenderer.enforceSandboxProfile()
    }

    // --- sandboxed rendering: SANDBOX is enforced by the server itself -----------------------

    def 'POST /api/render with a !include of a readable local file is refused, even with a permissive profile active'() {
        given: 'a readable local file with a secret, a permissive profile (as an operator env var would set), and the server running'
        File secret = writePuml('secret.txt', SECRET_TEXT)
        PlantUmlRenderer.setSecurityProfile(SecurityProfile.INSECURE)
        startServer()
        String source = "@startuml\n!include ${secret.absolutePath}\n:action;\n@enduml"

        when:
        HttpResponse<String> response = postJson([source: source])

        then: 'the include is refused (422) and the file content never appears in the response'
        Map body = assertErrorResponse(response, 422)
        body.error.message != null
        !response.body().contains(SECRET_TEXT)

        and: 'the render left the SANDBOX profile active again'
        SecurityUtils.getSecurityProfile() == SecurityProfile.SANDBOX
    }

    def 'POST /api/render with a !includeurl is refused under the enforced SANDBOX profile'() {
        given: 'a permissive profile active before the request, as an operator env var would set'
        PlantUmlRenderer.setSecurityProfile(SecurityProfile.INSECURE)
        startServer()

        when:
        HttpResponse<String> response = postJson([source: '@startuml\n!includeurl http://127.0.0.1:1/remote.puml\n:action;\n@enduml'])

        then:
        assertErrorResponse(response, 422)
        SecurityUtils.getSecurityProfile() == SecurityProfile.SANDBOX
    }

    def 'POST /api/render with a valid diagram still returns 200 under the enforced SANDBOX profile'() {
        given:
        startServer()

        when:
        HttpResponse<String> response = postJson([source: SEQUENTIAL_PUML])

        then:
        assertSvgResponse(response).contains('Hello world')
        SecurityUtils.getSecurityProfile() == SecurityProfile.SANDBOX
    }

    @Timeout(value = 120, unit = TimeUnit.SECONDS)
    def 'a forked serve with PLANTUML_SECURITY_PROFILE=INSECURE in its environment still refuses a !include (SANDBOX enforced by the server itself)'() {
        given: 'a readable local file with a secret'
        File secret = writePuml('secret.txt', SECRET_TEXT)
        String source = "@startuml\n!include ${secret.absolutePath}\n:action;\n@enduml"

        and: 'a forked plantflow serve on an ephemeral port whose operator environment sets the permissive profile'
        Process process = forkCliWithEnv(['PLANTUML_SECURITY_PROFILE': 'INSECURE'], 'serve', '--port', '0')

        when: 'the listening address is read from stdout'
        String address = readListeningAddress(process)

        then: 'the include is still refused and the file content never appears in the response'
        HttpResponse<String> response = sendTo(address, 'POST', Marshaller.toJson([source: source]))
        assertErrorResponse(response, 422)
        !response.body().contains(SECRET_TEXT)

        cleanup:
        killProcess(process)
    }

    // --- the 1 MB request-body limit: 413 without rendering, just under still processed ------

    def 'POST /api/render with a body over 1 MB returns 413 without the renderer being called'() {
        given: 'a renderer mock that records whether it was called at all'
        PlantUmlRenderer renderer = Mock(PlantUmlRenderer)
        startServer(renderer)

        when: 'the body is one byte over the limit'
        HttpResponse<String> response = post(renderBodyOfSize(RenderHandler.MAX_BODY_BYTES + 1))

        then: '413 with a JSON error body, and the body was never rendered'
        Map body = assertErrorResponse(response, 413)
        body.error.message.contains("${RenderHandler.MAX_BODY_BYTES}")
        0 * renderer.render(_)
    }

    def 'POST /api/render with a body of exactly 1 MB is still processed'() {
        given:
        PlantUmlRenderer renderer = Mock(PlantUmlRenderer)
        startServer(renderer)

        when:
        HttpResponse<String> response = post(renderBodyOfSize(RenderHandler.MAX_BODY_BYTES))

        then:
        assertSvgResponse(response) == '<svg/>'
        1 * renderer.render(_) >> RenderOutcome.success('<svg/>')
    }

    def 'POST /api/render with a body just under 1 MB is still rendered end-to-end'() {
        given: 'the real server on an ephemeral port'
        startServer()

        when: 'the body is one byte under the limit'
        HttpResponse<String> response = post(renderBodyOfSize(RenderHandler.MAX_BODY_BYTES - 1))

        then: 'the request was processed: 200 with an SVG (not 413)'
        assertSvgResponse(response)
    }

    // --- loopback by default: no --host means a loopback bind, --host overrides it ------------

    def 'the default serve host constant is a loopback address'() {
        expect:
        InetAddress.getByName(ServeCommand.DEFAULT_HOST).isLoopbackAddress()
    }

    def 'without --host the server binds to the loopback address only'() {
        given: 'a RenderServer on the default host with an ephemeral port'
        server = new RenderServer(ServeCommand.DEFAULT_HOST, 0)
        server.start()

        expect: 'the bound address is a loopback address'
        server.boundAddress.address.isLoopbackAddress()
    }

    def 'run without --host prints a loopback listening address and binds only loopback'() {
        given: 'the test thread is already interrupted, so run returns immediately after starting'
        OptionAccessor options = parseServeArgs('--port', '0')
        Thread.currentThread().interrupt()

        when:
        int exitCode = ServeCommand.run(options, outStream(), errStream())

        then: 'exit 0 and the printed listening address is loopback'
        exitCode == PlantFlowCli.EXIT_SUCCESS
        String address = listeningAddressFrom(stdout().trim())
        address != null
        String host = URI.create(address).getHost()
        InetAddress.getByName(host).isLoopbackAddress()

        cleanup:
        Thread.interrupted()
    }

    def '--host overrides the loopback default'() {
        given: 'the test thread is already interrupted, so run returns immediately after starting'
        OptionAccessor options = parseServeArgs('--host', '127.0.0.2', '--port', '0')
        Thread.currentThread().interrupt()

        when:
        int exitCode = ServeCommand.run(options, outStream(), errStream())

        then: 'the printed listening address carries the requested host, not the default'
        exitCode == PlantFlowCli.EXIT_SUCCESS
        String address = listeningAddressFrom(stdout().trim())
        address ==~ /http:\/\/127\.0\.0\.2:\d+/
        URI.create(address).getHost() != ServeCommand.DEFAULT_HOST

        cleanup:
        Thread.interrupted()
    }

    // --- helpers -----------------------------------------------------------------------------

    /**
     * A valid {@code POST /api/render} JSON body of exactly {@code targetBytes}
     * UTF-8 bytes: a small Activity Diagram padded with a single-line PlantUML
     * comment ({@code 'aaaa…}) of {@code 'a'} characters to reach the target
     * size — a comment keeps the real render fast while the body stays valid
     * JSON (all ASCII, so one byte per character).
     */
    /** Forks a plantflow JVM (test classpath) with extra environment variables, like {@link CliSpecSupport#forkCli} but with {@code env} set. */
    private static Process forkCliWithEnv(Map<String, String> env, String... args) {
        String javaBin = System.getProperty('java.home') + '/bin/java'
        String classpath = System.getProperty('java.class.path')
        ProcessBuilder builder = new ProcessBuilder(javaBin, '-cp', classpath, PlantFlowCli.name, *args)
        builder.environment().putAll(env)
        return builder.start()
    }

    private static String renderBodyOfSize(int targetBytes) {
        String probeSource = "@startuml\n'\nstart\n:x;\nend\n@enduml"
        int probeLength = Marshaller.toJson([source: probeSource]).getBytes('UTF-8').length
        int pad = targetBytes - probeLength
        assert pad >= 0: "target ${targetBytes} bytes is smaller than the unpadded body (${probeLength})"
        String source = "@startuml\n'" + ('a' * pad) + "\nstart\n:x;\nend\n@enduml"
        String padded = Marshaller.toJson([source: source])
        assert padded.getBytes('UTF-8').length == targetBytes
        return padded
    }
}
