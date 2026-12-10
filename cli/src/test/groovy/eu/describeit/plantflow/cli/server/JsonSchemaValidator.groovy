package eu.describeit.plantflow.cli.server

/**
 * A deliberately small JSON Schema validator for the contract conformance spec
 * (spec #111, ticket #115): it supports exactly the subset the committed
 * {@code docs/api/schemas/*.schema.json} files use — {@code $ref} (resolved by
 * the caller through {@link OpenApiContract#resolve}), {@code type} (a single
 * type name or a list of them), {@code required}, {@code properties} and
 * {@code items} — and reports every violation it finds, so a response that
 * deviates from the committed schema fails the spec.
 */
class JsonSchemaValidator {

    /**
     * Validates {@code instance} against {@code schema}; returns the list of
     * human-readable violations (empty when the instance conforms).
     * {@code refResolver} resolves a {@code $ref} schema map to the referenced one.
     */
    static List<String> violations(Object instance, Map schema, Closure<Map> refResolver) {
        Object ref = schema['$ref']
        if (ref != null) {
            return violations(instance, refResolver.call([('$ref'): ref]), refResolver)
        }
        List<String> found = []
        Object type = schema['type']
        if (type != null && !typeMatches(instance, type)) {
            found << "expected type ${type}, got ${instance == null ? 'null' : instance.getClass().simpleName}"
            return found
        }
        if (instance instanceof Map) {
            Map object = (Map) instance
            List required = (schema['required'] ?: []) as List
            found += required.findAll { !object.containsKey(it) }*.collect { "missing required property '${it}'" }
            Map properties = (schema['properties'] ?: [:]) as Map
            for (entry in properties.entrySet()) {
                if (object.containsKey(entry.key)) {
                    found += violations(object[entry.key], entry.value as Map, refResolver)*.collect { "property '${entry.key}': ${it}" }
                }
            }
        }
        if (instance instanceof List) {
            Map items = schema['items'] as Map
            if (items != null) {
                ((List) instance).eachWithIndex { Object element, int index ->
                    found += violations(element, items, refResolver)*.collect { "item ${index}: ${it}" }
                }
            }
        }
        return found
    }

    private static boolean typeMatches(Object instance, Object type) {
        List types = (type instanceof List ? type : [type]) as List
        return types.any { String name -> typeMatchesOne(instance, name) }
    }

    private static boolean typeMatchesOne(Object instance, String name) {
        switch (name) {
            case 'object': return instance instanceof Map
            case 'array': return instance instanceof List
            case 'string': return instance instanceof String
            case 'integer': return instance instanceof Integer || instance instanceof Long
            case 'number': return instance instanceof Number
            case 'boolean': return instance instanceof Boolean
            case 'null': return instance == null
            default: throw new IllegalArgumentException("unsupported schema type '${name}'")
        }
    }
}
