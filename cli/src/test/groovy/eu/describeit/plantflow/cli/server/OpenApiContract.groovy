package eu.describeit.plantflow.cli.server

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory

/**
 * The committed OpenAPI 3 contract of the Render Server (spec #111, ticket #112:
 * {@code docs/api/openapi.yaml} plus {@code docs/api/schemas/*.schema.json},
 * wired onto the classpath under {@code /api/} by {@code :cli:processResources})
 * as parsed data, so the contract conformance spec (ticket #115) can iterate
 * the documented paths/operations instead of hardcoding them. {@code $ref}s of
 * the form {@code ./schemas/<file>} resolve to the committed schema files on the
 * classpath.
 */
class OpenApiContract {

    /** The classpath resource of the committed OpenAPI document. */
    static final String RESOURCE = '/api/openapi.yaml'

    /** The classpath prefix of the committed JSON Schema files. */
    static final String SCHEMAS_RESOURCE = '/api/schemas/'

    private static final ObjectMapper YAML_MAPPER = new ObjectMapper(new YAMLFactory())
    private static final ObjectMapper JSON_MAPPER = new ObjectMapper()

    final Map document

    private OpenApiContract(Map document) {
        this.document = document
    }

    /** Loads and parses the committed {@code /api/openapi.yaml} from the classpath. */
    static OpenApiContract load() {
        InputStream stream = OpenApiContract.getResourceAsStream(RESOURCE)
        assert stream != null: "committed OpenAPI document ${RESOURCE} missing from the classpath (build wiring)"
        try {
            return new OpenApiContract(YAML_MAPPER.readValue(stream, Map))
        } finally {
            stream.close()
        }
    }

    /** The documented paths with their lower-case HTTP methods, e.g. {@code ['/api/diagram/render': ['post': …]]}. */
    Map<String, Map<String, Map>> operations() {
        Map paths = document.paths as Map
        return paths.collectEntries { String path, Map ops ->
            [(path): ops.collectEntries { String method, Map op -> [(method.toLowerCase()): op] }]
        }
    }

    /** The documented paths that have a POST operation. */
    List<String> postPaths() {
        return operations().findAll { String path, Map ops -> ops.containsKey('post') }.keySet().toList()
    }

    /** The documented paths that have a GET operation. */
    List<String> getPaths() {
        return operations().findAll { String path, Map ops -> ops.containsKey('get') }.keySet().toList()
    }

    /** The operation map of {@code path} for the lower-case {@code method}. */
    Map operation(String path, String method) {
        return operations()[path][method.toLowerCase()] as Map
    }

    /** The documented response statuses of {@code operation}, e.g. {@code ['200', '400', '405']}. */
    static Set<String> statusesOf(Map operation) {
        return (((Map) operation.responses).keySet()*.toString()) as Set<String>
    }

    /** The documented media type of {@code operation}'s {@code status} response, e.g. {@code application/json}. */
    static String mediaTypeOf(Map operation, String status) {
        Map content = responseOf(operation, status).content as Map
        assert !content.isEmpty(): "operation documents no content for response ${status}"
        return content.keySet().first() as String
    }

    /** The documented response schema of {@code operation}'s {@code status}; a {@code $ref} resolves to the committed schema file. */
    Map schemaOf(Map operation, String status) {
        Map schema = (responseOf(operation, status).content.values().first() as Map).schema as Map
        return resolve(schema)
    }

    /** Resolves a schema's {@code $ref} ({@code ./schemas/<file>}) against the committed classpath files; non-ref schemas pass through. */
    Map resolve(Map schema) {
        Object ref = schema['$ref']
        if (ref == null) {
            return schema
        }
        String file = (ref as String) - './'
        assert file.startsWith('schemas/'): "unsupported $ref ${ref} (only ./schemas/* is committed)"
        return loadSchema(SCHEMAS_RESOURCE + file.substring('schemas/'.length()))
    }

    /** The base names of all committed schemas, from the document's {@code components.schemas} refs. */
    List<String> schemaNames() {
        Map components = ((Map) document.components).schemas as Map
        return components.collect { String name, Map ref ->
            ((ref['$ref'] as String) - './schemas/' - '.schema.json')
        }
    }

    /** Loads and parses one committed schema file from the classpath, e.g. {@code /api/schemas/RenderRequest.schema.json}. */
    static Map loadSchema(String resource) {
        InputStream stream = OpenApiContract.getResourceAsStream(resource)
        assert stream != null: "committed schema ${resource} missing from the classpath (build wiring)"
        try {
            return JSON_MAPPER.readValue(stream, Map)
        } finally {
            stream.close()
        }
    }

    private static Map responseOf(Map operation, String status) {
        Map response = ((Map) operation.responses)[status] as Map
        assert response != null: "operation documents no response ${status}"
        return response
    }
}
