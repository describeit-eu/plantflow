# AGENTS (restapi)

`restapi` is the Render Server library depending on `core`. It uses Groovy 5
(JDK 25) and Spock for BDD style testing, and owns the
`eu.describeit.plantflow.restapi` package (moved here from `cli`'s
`eu.describeit.plantflow.cli.server`), the committed API contract resources
(`docs/api/`, copied onto the classpath as `/api/` by `:restapi:processResources`),
the Swagger UI index resource, the Render Server specifications, and a
test-fixtures kit (`RenderServerSpecSupport`) that the `cli` serve specs
consume via `testFixtures(project(":restapi"))`.

The Render Server (spec #81, ADR-0013 as amended in `../docs/adr/`, spec
#111): a long-running HTTP server on the JDK's built-in HTTP server that
renders PlantUML to SVG for the UI's previews. Its per-artifact endpoints
(committed OpenAPI 3 contract in `docs/api/`, served by the server itself at
`/api/openapi.yaml` with the JSON schemas under `/api/schemas/` and a Swagger
UI at `/api/docs/`) are `POST /api/diagram/render` (blind PlantUML render, SVG
envelope), `POST /api/petrinet/render` (compiled Petri net as SVG envelope)
and `POST /api/diagram/explain` (bare explanation array); the former bundled
`POST /api/render` is removed and answers 404. It renders through the
`eu.describeit.plantflow.render` package in `core` (MIT-licensed
`net.sourceforge.plantuml:plantuml-mit`, never the GPL `plantuml` artifact),
binds localhost by default, enforces the 1 MiB request limit, and forces
PlantUML's `SANDBOX` security profile. It is started by the `serve`
subcommand of the `cli` subproject (`plantflow serve`, `./gradlew :cli:serve`);
this subproject only provides the server, not the launcher.

## Domain

Context glossary: `GLOSSARY.md` (Render Server); engine terms come from
`../core/GLOSSARY.md`, the Explanation term shared with the CLI's
`render --json` lives in `../cli/GLOSSARY.md`. No restapi-scoped ADRs yet; create
`docs/adr/` here with the first one (global numbering). On consumption rules:
`../docs/agents/domain.md`.

## Quality

Code quality enforcement with CodeNarc, JaCoCo (with Cobertura conversion), and
Pitest runs for this subproject, scoped to its own code. On usage and the
subproject-qualified commands: `../docs/agents/quality.md`.
