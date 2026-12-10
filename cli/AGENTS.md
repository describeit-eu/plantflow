# AGENTS (cli)

`cli` is the `plantflow` command-line application depending on `core` and
`restapi`. It uses
Groovy 5 (JDK 25) and Spock for BDD style testing, and owns the picocli-based
command implementations (`eu.describeit.plantflow.cli`), the version resource,
the CLI specifications, and the `plantflow` distribution and launcher
(`cli/build/install/plantflow/bin/plantflow` after `./gradlew :cli:installDist`).
`./gradlew :cli:serve` (group `application`) runs `installDist` first and then
the generated launcher's `serve` subcommand; extra options pass through with
`-PserveArgs="--host … --port …"`.

`plantflow serve` (spec #81, ADR-0013 as amended in `../docs/adr/`, spec #111):
a long-running `serve` subcommand that starts the Render Server from the
`restapi` subproject (`eu.describeit.plantflow.restapi`, see
`../restapi/AGENTS.md`), which renders PlantUML to
SVG for the UI's previews. Its per-artifact endpoints (committed OpenAPI 3
contract in `docs/api/`, served by the server itself at `/api/openapi.yaml` with
the JSON schemas under `/api/schemas/` and a Swagger UI at `/api/docs/`) are
`POST /api/diagram/render` (blind PlantUML render, SVG envelope),
`POST /api/petrinet/render` (compiled Petri net as SVG envelope) and
`POST /api/diagram/explain` (bare explanation array); the former bundled
`POST /api/render` is removed and answers 404. The server renders through the
`eu.describeit.plantflow.render` package in `core` (MIT-licensed
`net.sourceforge.plantuml:plantuml-mit`, never the GPL `plantuml` artifact),
binds localhost by default, enforces
the 1 MiB request limit, and forces PlantUML's `SANDBOX` security profile.

`plantflow render [--kind plantuml|petrinet] <file.puml>` (spec #90, tickets
#91–#94, ADR-0013/ADR-0014): a one-shot `render` subcommand that prints an
SVG to stdout, exit 0. `--kind plantuml` (the default) renders the file's raw
PlantUML source blindly through the same PlantUML renderer as the Render
Server — `SANDBOX` enforced on every render, no Activity Diagram Parser
validation (ADR-0013: render only). `--kind petrinet` parses and compiles the
file into a `PetriNetStructure`, generates its PlantUML source, and renders it
through the Petri Net Renderer (generator + PlantUML renderer → render
outcome) as a class-diagram encoding laid out by Smetana (`!pragma layout
smetana`, no external `dot`) under the same `SANDBOX` profile (ADR-0014);
invalid diagram or unreadable file exit 1 exactly like `validate`/`inspect`,
a render error exits 1 with the 1-based line and message on stderr in text
mode (in `--json` mode the error envelope goes to stdout, see below), an
unknown `--kind` exits 2 with usage. With the global `--json` (spec #97,
tickets #99/#100, spec #104 tickets #105/#107), `render`
prints one pretty-printed triple-property document on stdout mirroring the Render Server's
per-artifact endpoints: `{"diagram": E, "petrinet": E, "explanation": [...]}` with each `E` a
`{"svg": "<svg …>"}` or `{"error": {"line": <1-based or null>, "message": ...}}`
envelope and `explanation` PlantUML's line-by-line explanation array of the file's source
(`{"input": [...], "explain": "...", "lineNumber": <1-based, omitted when no location>}`,
`[]` when the explain step throws — never affecting the exit code); both kinds are always
rendered, exit 0 iff both succeed (a parse
failure is a `petrinet` error with `line: null`), `--kind` is still validated
but selects nothing in `--json` mode, and text mode is unchanged (single
`--kind`, today's exit codes, no explanation output).

## Domain

Context glossary: `GLOSSARY.md` (Firing Trace, Petri Net Renderer,
Explanation); the Render Server term lives in `../restapi/GLOSSARY.md`; engine
terms come from `../core/GLOSSARY.md`. No cli-scoped ADRs yet; create `docs/adr/`
here with the first one (global numbering). On consumption rules:
`../docs/agents/domain.md`.

## Quality

Code quality enforcement with CodeNarc, JaCoCo (with Cobertura conversion), and
Pitest runs for this subproject, scoped to its own code. On usage and the
subproject-qualified commands: `../docs/agents/quality.md`.
