package eu.describeit.plantflow.cli.server

import eu.describeit.plantflow.ActivityDiagramParser
import eu.describeit.plantflow.Marshaller
import eu.describeit.plantflow.cli.render.PetriNetRenderer
import eu.describeit.plantflow.cli.render.PlantUmlExplainer
import eu.describeit.plantflow.cli.render.PlantUmlRenderer
import eu.describeit.plantflow.cli.render.RenderOutcome
import spock.lang.Subject
import spock.lang.Unroll

import java.net.http.HttpResponse

/**
 * Contract conformance spec (spec #111, ticket #115): boots the real Render
 * Server on an ephemeral port and asserts every route of the committed OpenAPI
 * document ({@code docs/api/openapi.yaml}, loaded from the classpath through
 * {@link OpenApiContract}) against the live server — paths, methods, statuses,
 * media types and response shapes (validated against the committed JSON Schema
 * files by {@link JsonSchemaValidator}), including the 400/405/413/422/500
 * error shapes and the GET spec/schema/docs routes. Because the spec iterates
 * the document rather than hardcoding routes, any deviation between the served
 * implementation and the committed contract fails it.
 */
@Subject(RenderServer)
class RenderServerOpenApiConformanceSpec extends RenderServerSpecSupport {

    private static final String VALID_SOURCE = '@startuml\nalice -> bob\n@enduml'
    private static final String REMOVED_BUNDLED_PATH = '/api/render'

    private PlantUmlRenderer renderer
    private PetriNetRenderer petriNetRenderer
    private ActivityDiagramParser parser
    private PlantUmlExplainer explainer
    private OpenApiContract contract

    def setup() {
        renderer = Stub(PlantUmlRenderer)
        petriNetRenderer = Stub(PetriNetRenderer)
        parser = Stub(ActivityDiagramParser)
        explainer = Stub(PlantUmlExplainer)
        startServer(renderer, petriNetRenderer, parser, explainer)
        contract = OpenApiContract.load()
    }

    // --- the documented POST operations: success and transport errors --------------------------

    @Unroll
    def 'POST #path answers 200 on a valid request, conforming to the documented 200 schema'() {
        given:
        stubAllSeamsSuccessful()
        when:
        HttpResponse<String> response = postJson(path, [source: VALID_SOURCE])
        then:
        assertConforms(response, path, 'post', '200')
        where:
        path << OpenApiContract.load().postPaths()
    }

    @Unroll
    def 'POST #path answers 400 with the documented shape on a malformed JSON body'() {
        when:
        HttpResponse<String> response = post(path, 'this is not json {')
        then:
        assertConforms(response, path, 'post', '400')
        where:
        path << OpenApiContract.load().postPaths()
    }

    @Unroll
    def 'POST #path answers 400 with the documented shape on a missing source'() {
        when:
        HttpResponse<String> response = postJson(path, [:])
        then:
        assertConforms(response, path, 'post', '400')
        where:
        path << OpenApiContract.load().postPaths()
    }

    @Unroll
    def 'a non-POST method on #path answers 405 with the documented shape'() {
        when:
        HttpResponse<String> response = send(path, 'GET', '')
        then:
        assertConforms(response, path, 'post', '405')
        where:
        path << OpenApiContract.load().postPaths()
    }

    @Unroll
    def 'POST #path answers 413 with the documented shape on a body over the 1 MiB cap'() {
        when:
        HttpResponse<String> response = post(path, oversizedBody())
        then:
        assertConforms(response, path, 'post', '413')
        where:
        path << OpenApiContract.load().postPaths()
    }

    // --- the documented POST operations: artifact errors and unexpected failures ----------------

    @Unroll
    def 'POST #path answers 422 with the documented ErrorEnvelope shape on an artifact error'() {
        given:
        stubArtifactError(path)
        when:
        HttpResponse<String> response = postJson(path, [source: VALID_SOURCE])
        then:
        assertConforms(response, path, 'post', '422')
        where:
        path << [RenderServer.DIAGRAM_RENDER_PATH, RenderServer.PETRINET_RENDER_PATH]
    }

    @Unroll
    def 'POST #path answers 500 with the documented shape and a "Rendering failed:" message on an unexpected throw'() {
        given:
        stubUnexpectedThrow(path)
        when:
        HttpResponse<String> response = postJson(path, [source: VALID_SOURCE])
        then:
        assertConforms(response, path, 'post', '500')
        Map error = Marshaller.fromJson(response.body(), Map).error as Map
        assert (error.message as String).startsWith('Rendering failed:')
        where:
        path << [RenderServer.DIAGRAM_RENDER_PATH, RenderServer.PETRINET_RENDER_PATH]
    }

    @Unroll
    def 'POST /api/diagram/explain answers 200 with an array conforming to the documented schema (#caseDescription)'() {
        given:
        explainer.explain(_) >> (fail ? { String source -> throw new RuntimeException('explain boom') } : entries)
        when:
        HttpResponse<String> response = postJson(RenderServer.DIAGRAM_EXPLAIN_PATH, [source: VALID_SOURCE])
        then:
        assertConforms(response, RenderServer.DIAGRAM_EXPLAIN_PATH, 'post', '200')
        where:
        caseDescription                | fail   | entries
        'normal explanation entries'   | false  | [[input: ['@startuml'], explain: 'starts the diagram', lineNumber: 1]]
        'empty when the step throws'   | true   | null
    }

    def 'POST /api/diagram/explain answers 500 with the documented flat ErrorResponse when the step throws outside the explain call'() {
        given:
        server.stop()
        RenderStep failingStep = { String source -> throw new IllegalStateException('boom') } as RenderStep
        RenderHandler failingHandler = new RenderHandler(RenderServer.DIAGRAM_EXPLAIN_PATH, failingStep)
        server = new RenderServer('127.0.0.1', 0, failingHandler, failingHandler, failingHandler)
        server.start()
        when:
        HttpResponse<String> response = postJson(RenderServer.DIAGRAM_EXPLAIN_PATH, [source: VALID_SOURCE])
        then:
        assertConforms(response, RenderServer.DIAGRAM_EXPLAIN_PATH, 'post', '500')
    }

    // --- the documented GET routes ---------------------------------------------------------------

    @Unroll
    def 'GET #path answers 200 with the documented media type'() {
        when:
        HttpResponse<String> response = send(path, 'GET', '')
        then:
        response.statusCode() == 200
        String mediaType = OpenApiContract.mediaTypeOf(contract.operation(templateOf(path), 'get'), '200')
        assert response.headers().firstValue('Content-Type').orElse('').startsWith(mediaType)
        where:
        path << concreteGetPaths()
    }

    @Unroll
    def 'GET schema #name answers 200 with the committed schema document'() {
        when:
        HttpResponse<String> response = send("${RenderServer.SCHEMAS_PATH}${name}.schema.json", 'GET', '')
        then:
        response.statusCode() == 200
        String mediaType = OpenApiContract.mediaTypeOf(contract.operation(RenderServer.SCHEMAS_PATH + '{name}.schema.json', 'get'), '200')
        assert response.headers().firstValue('Content-Type').orElse('').startsWith(mediaType)
        Marshaller.fromJson(response.body(), Map) == OpenApiContract.loadSchema("${OpenApiContract.SCHEMAS_RESOURCE}${name}.schema.json")
        where:
        name << OpenApiContract.load().schemaNames()
    }

    def 'GET /api/schemas/ with an unknown name answers 404 with the documented shape'() {
        when:
        HttpResponse<String> response = send("${RenderServer.SCHEMAS_PATH}NoSuchSchema.schema.json", 'GET', '')
        then:
        assertConforms(response, RenderServer.SCHEMAS_PATH + '{name}.schema.json', 'get', '404')
    }

    @Unroll
    def 'a non-GET method on #path answers 405 with the documented shape'() {
        when:
        HttpResponse<String> response = send(path, 'POST', '{}')
        then:
        assertConforms(response, templateOf(path), 'get', '405')
        where:
        path << concreteGetPaths()
    }

    def 'the removed bundled /api/render endpoint is absent from the document and answers 404 on the server'() {
        expect:
        !contract.operations().containsKey(REMOVED_BUNDLED_PATH)
        send(REMOVED_BUNDLED_PATH, 'POST', '{"source":"@startuml"}').statusCode() == 404
    }

    // --- helpers -------------------------------------------------------------------------------

    /** Asserts {@code response} carries {@code status}, the documented media type, and a body conforming to the documented schema of {@code path}/{@code method}/{@code status}. */
    private void assertConforms(HttpResponse<String> response, String path, String method, String status) {
        Map operation = contract.operation(path, method)
        assert OpenApiContract.statusesOf(operation).contains(status): "${method.toUpperCase()} ${path} documents no ${status} response"
        assert response.statusCode() == Integer.parseInt(status): "${method.toUpperCase()} ${path} answered ${response.statusCode()}, the document declares ${status}"
        String mediaType = OpenApiContract.mediaTypeOf(operation, status)
        assert response.headers().firstValue('Content-Type').orElse('').startsWith(mediaType)
        Object parsed = Marshaller.fromJson(response.body(), Object)
        List<String> violations = JsonSchemaValidator.violations(parsed, contract.schemaOf(operation, status), contract.&resolve)
        assert violations == []: "${method.toUpperCase()} ${path} ${status} body deviates from the committed schema: ${violations}"
    }

    /** All documented GET paths with the {@code {name}} template substituted by a real schema name. */
    private static List<String> concreteGetPaths() {
        String firstSchema = OpenApiContract.load().schemaNames().first()
        return OpenApiContract.load().getPaths().collect { String path -> path.replace('{name}', firstSchema) }
    }

    /** The documented (templated) path behind a concrete request path. */
    private static String templateOf(String concretePath) {
        return concretePath.replaceFirst(/\/api\/schemas\/[A-Za-z]+\.schema\.json/, '/api/schemas/{name}.schema.json')
    }

    /** A JSON body just over the 1 MiB raw-body cap. */
    private static String oversizedBody() {
        return '{"source":"' + 'x' * (RenderHandler.MAX_BODY_BYTES + 1) + '"}'
    }

    private void stubAllSeamsSuccessful() {
        renderer.render(_) >> RenderOutcome.success('<svg>diagram</svg>')
        petriNetRenderer.render(_) >> RenderOutcome.success('<svg>net</svg>')
        parser.parse(_) >> sequentialNet()
        explainer.explain(_) >> [[input: ['@startuml'], explain: 'starts the diagram', lineNumber: 1]]
    }

    private void stubArtifactError(String path) {
        if (path == RenderServer.DIAGRAM_RENDER_PATH) {
            renderer.render(_) >> RenderOutcome.error(3, 'syntax error on line 3')
        } else {
            parser.parse(_) >> sequentialNet()
            petriNetRenderer.render(_) >> RenderOutcome.error(null, 'net render error')
        }
    }

    private void stubUnexpectedThrow(String path) {
        if (path == RenderServer.DIAGRAM_RENDER_PATH) {
            renderer.render(_) >> { String source -> throw new RuntimeException('kaboom') }
        } else {
            parser.parse(_) >> sequentialNet()
            petriNetRenderer.render(_) >> { String source -> throw new RuntimeException('kaboom') }
        }
    }
}
