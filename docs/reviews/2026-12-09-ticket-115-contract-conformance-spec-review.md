# Code Review: ticket #115 — contract conformance spec against the committed OpenAPI document

Review of commit `d9935a8` on `ticket/115-contract-conformance-spec`. Diff: one new
spec (`RenderServerOpenApiConformanceSpec`), two test fixtures (`OpenApiContract`,
`JsonSchemaValidator`), the cli `build.gradle.kts` test-only
`jackson-dataformat-yaml` dependency (version from the root `jacksonVersion` pin), and
one contract amendment in `docs/api/openapi.yaml`.

## Standards

- CodeNarc clean (`./gradlew :cli:build` green; the test ruleset is empty, and the only
  non-test change is the Gradle build file).
- The spec never hardcodes a route: every path/method/status comes from the committed
  `docs/api/openapi.yaml` parsed off the classpath (`/api/openapi.yaml`, wired there by
  `:cli:processResources`), and every response body is validated against the committed
  JSON Schema files via the small `JsonSchemaValidator` (subset: `$ref`, `type`,
  `required`, `properties`, `items` — exactly what `docs/api/schemas/` uses). `$ref`s
  resolve to the committed `schemas/*.schema.json` classpath files.
- New dependency is test-only and version-pinned through the existing root
  `jacksonVersion` extra; no new version literal.
- `jackson-dataformat-yaml` is needed because the repo pins only `jackson-databind`;
  parsing the YAML contract by hand would be the fragile alternative.

## Spec

Checked against ticket #115's acceptance criteria:

- The spec iterates the OpenAPI document's paths/operations and verifies each against
  the running server: all three POST operations for 200 (schema-validated), 400
  (malformed JSON and missing `source`), 405 (non-POST), 413 (body over the 1 MiB cap),
  422 (artifact error, `ErrorEnvelope` shape) and 500 (`Rendering failed:` message,
  `ErrorEnvelope` shape on the render endpoints, flat `ErrorResponse` on the explain
  endpoint via a throwing step); the GET routes for 200 with the documented media types,
  the schema route for 404 (unknown name) and 405 (non-GET), and the removal of the old
  `/api/render` (absent from the document and answering 404).
- "Fails when an endpoint deviates": verified by mutation — adding a bogus
  `/api/bogus/route` POST to the committed document makes five conformance iterations
  fail (the server 404s the undocumented route); reverted afterwards.
- Contract amendment: `/api/docs/` now also documents its 405 (which
  `SwaggerUiHandler` already answered) so the GET routes are uniformly covered; the
  byte-identity spec of ticket #114 still passes because server and test read the same
  committed file.
- `./gradlew :cli:test` green (41 conformance iterations plus the existing server
  specs); `./gradlew :cli:build` green.
