# Code Review: ticket #114 — Render Server serves the OpenAPI contract and Swagger UI

Review of commits `8432a7a` (feature) and `88f8652` (tests) on
`ticket/114-serve-openapi-swagger`. Diff: 4 new main classes in `cli/.../server/`
(`ApiSpecHandler`, `ApiSchemaHandler`, `SwaggerUiHandler`, `ServerResponses`), the
`RenderServer` GET-route registration, one `swagger-ui/index.html` classpath resource,
the root `build.gradle.kts` `swaggerUiVersion` pin, the cli `build.gradle.kts` webjar
dependency + `processResources` copy of `docs/api`, and one new spec.

## Standards

- CodeNarc clean (main and test, 0 violations). The webjar base resolution reads both
  `java.class.path` and `URLClassLoader` URLs (Gradle test workers hide dependency jars
  behind the AppClassLoader); resource names carry a leading `/` because
  `Class#getResourceAsStream` resolves relative names against the class's package —
  caught by the byte-identity tests.
- The swagger-ui version is pinned once in the root build's shared `extra` block
  (`swaggerUiVersion = 5.36.0`, a current Maven Central release) and consumed by the
  cli-only `org.webjars:swagger-ui` dependency; the handler derives the webjar-internal
  base path from the `swagger-ui-<version>.jar` classpath entry, so code and build never
  drift.
- `cli` `processResources` copies `docs/api` onto the classpath as `api/`, so the served
  bytes are byte-identical to the committed files — asserted by the spec.
- Pitest green: the new GET handlers went from 20 surviving mutants to 2 each (the
  unobservable `InputStream.close()` removals); overall test strength 96%.

## Spec

Checked against ticket #114's acceptance criteria:

- `GET /api/openapi.yaml` → 200 `application/yaml`, byte-identical to
  `docs/api/openapi.yaml` (asserted against the classpath copy of the committed file);
  non-GET → 405 flat error — covered by `RenderServerContractSpec` over real HTTP on an
  ephemeral port.
- `GET /api/schemas/{name}.schema.json` → 200 `application/schema+json`, byte-identical
  for all six committed schemas; unknown name → 404; malformed name → 404; non-GET →
  405 — covered.
- `GET /api/docs/` → 200 `text/html` Swagger UI index referencing the same-origin
  `/api/openapi.yaml`; assets (`swagger-ui.css`, `swagger-ui-bundle.js`,
  `swagger-ui-standalone-preset.js`, `favicon-32x32.png`) load 200 with matching content
  types; unknown asset → 404; non-GET → 405 — covered.
- Exchange closing asserted per GET handler via mock exchanges (established pattern).
- `./gradlew :cli:build` + CodeNarc + Pitest green.

## Findings

None.
