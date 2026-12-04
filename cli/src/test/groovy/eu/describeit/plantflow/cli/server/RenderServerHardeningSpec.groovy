package eu.describeit.plantflow.cli.server

import eu.describeit.plantflow.Marshaller
import eu.describeit.plantflow.cli.PlantFlowCli
import eu.describeit.plantflow.cli.ServeCommand
import eu.describeit.plantflow.cli.render.PlantUmlRenderer
import eu.describeit.plantflow.cli.render.RenderOutcome
import net.sourceforge.plantuml.security.SecurityProfile
import net.sourceforge.plantuml.security.SecurityUtils
import spock.lang.Subject
import spock.lang.Timeout
import spock.lang.Unroll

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
 *   <li>the 1 MiB (1,048,576 bytes) request-body limit — a body over the limit returns {@code 413}
 *       without being rendered, a body at or just under the limit is still
 *       processed;</li>
 *   <li>loopback by default — without {@code --host} the server binds to a
 *       loopback address only; {@code --host} overrides it.</li>
 * </ul>
 * The 200/422/400/405 contract of ticket #83 stays intact (see
 * {@link RenderServerSpec}).
 */
@Subject([RenderServer, RenderHandler, PlantUmlRenderer, ServeCommand])
class RenderServerHardeningSpec extends RenderServerSpecSupport {

    // --- sandboxed rendering: SANDBOX is enforced by the server itself -----------------------

    @Unroll
    def 'POST /api/render with #directive is refused (422) under the enforced SANDBOX profile, even with a permissive profile active'() {
        given: 'a permissive profile (as an operator env var would set) and the server running'
        installPermissiveProfile()
        startServer()
        String source = useLocalFile ? includeLocalFileSource(writePuml('secret.txt', SECRET_TEXT)) : INCLUDEURL_SOURCE

        when:
        HttpResponse<String> response = postJson([source: source])

        then: 'the directive is refused and the file content never appears in the response'
        Map body = assertErrorResponse(response, 422)
        body.error.message != null
        !response.body().contains(SECRET_TEXT)

        and: 'the render left the SANDBOX profile active again'
        SecurityUtils.getSecurityProfile() == SecurityProfile.SANDBOX

        where:
        directive       | useLocalFile
        'a !include'    | true
        'a !includeurl' | false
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
        given: 'a readable local file with a secret, and a forked serve whose operator environment sets the permissive profile'
        File secret = writePuml('secret.txt', SECRET_TEXT)
        ForkedServe serve = forkServeWithEnv(['PLANTUML_SECURITY_PROFILE': 'INSECURE'])

        when: 'a diagram that includes the secret file is rendered'
        HttpResponse<String> response = sendTo(serve.address, 'POST', Marshaller.toJson([source: includeLocalFileSource(secret)]))

        then: 'the include is still refused and the file content never appears in the response'
        assertErrorResponse(response, 422)
        !response.body().contains(SECRET_TEXT)
    }

    // --- the 1 MiB (1,048,576 bytes) request-body limit: 413 without rendering, at or under still processed ---

    def 'POST /api/render with a body over 1 MiB (1,048,576 bytes) returns 413 without the renderer being called'() {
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

    @Unroll
    def 'POST /api/render with a body at or just under 1 MiB (offset #offset) is still processed'() {
        given: 'a renderer mock that records the render call'
        PlantUmlRenderer renderer = Mock(PlantUmlRenderer)
        startServer(renderer)

        when:
        HttpResponse<String> response = post(renderBodyOfSize(RenderHandler.MAX_BODY_BYTES + offset))

        then: 'the body was rendered and answered with 200'
        assertSvgResponse(response) == '<svg/>'
        1 * renderer.render(_) >> RenderOutcome.success('<svg/>')

        where:
        offset << [0, -1]
    }

    // --- loopback by default: no --host means a loopback bind, --host overrides it ------------

    def 'without --host the server binds to the loopback address only (DEFAULT_HOST is a loopback address)'() {
        given: 'a RenderServer on the default host with an ephemeral port'
        server = new RenderServer(ServeCommand.DEFAULT_HOST, 0)
        server.start()

        expect:
        InetAddress.getByName(ServeCommand.DEFAULT_HOST).isLoopbackAddress()
        server.boundAddress.address.isLoopbackAddress()
    }

    @Unroll
    def 'run serve #argsDesc exits 0 and prints a listening address on #expectedHost'() {
        when: 'serve runs on the already-interrupted test thread, so it returns right after starting'
        int exitCode = runServeOnInterruptedThread(extraArgs as String[])

        then:
        exitCode == PlantFlowCli.EXIT_SUCCESS
        String address = listeningAddressFrom(stdout().trim())
        address != null
        URI.create(address).getHost() == expectedHost

        where:
        argsDesc         | extraArgs                              | expectedHost
        'without --host' | ['--port', '0']                        | ServeCommand.DEFAULT_HOST
        'with --host'    | ['--host', '127.0.0.2', '--port', '0'] | '127.0.0.2'
    }

    // --- helpers -----------------------------------------------------------------------------

    /**
     * A valid {@code POST /api/render} JSON body of exactly {@code targetBytes}
     * UTF-8 bytes: a small Activity Diagram padded with a single-line PlantUML
     * comment ({@code 'aaaa…}) of {@code 'a'} characters to reach the target
     * size — a comment keeps the real render fast while the body stays valid
     * JSON (all ASCII, so one byte per character).
     */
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
