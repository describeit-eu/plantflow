# AGENTS (cli)

`cli` is the `plantflow` command-line application depending on `core`. It uses
Groovy 5 (JDK 25) and Spock for BDD style testing, and owns the picocli-based
command implementations (`eu.describeit.plantflow.cli`), the version resource,
the CLI specifications, and the `plantflow` distribution and launcher
(`cli/build/install/plantflow/bin/plantflow` after `./gradlew :cli:installDist`).
`./gradlew :cli:serve` (group `application`) runs `installDist` first and then
the generated launcher's `serve` subcommand; extra options pass through with
`-PserveArgs="--host … --port …"`.

`plantflow serve` (spec #81, ADR-0013 in `../docs/adr/`): a long-running
`serve` subcommand, the Render Server, which renders PlantUML to SVG for the
UI's Diagram Preview. It uses the MIT-licensed
`net.sourceforge.plantuml:plantuml-mit` in `cli` only (never the GPL
`plantuml` artifact, never in `core`), binds localhost by default, enforces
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
tickets #99/#100), `render`
prints one pretty-printed dual envelope on stdout mirroring the Render Server's
`/api/render` contract: `{"plantuml": E, "petrinet": E}` with each `E` a
`{"svg": "<svg …>"}` or `{"error": {"line": <1-based or null>, "message": ...}}`
envelope; both kinds are always rendered, exit 0 iff both succeed (a parse
failure is a `petrinet` error with `line: null`), `--kind` is still validated
but selects nothing in `--json` mode, and text mode is unchanged (single
`--kind`, today's exit codes).

## Domain

Context glossary: `GLOSSARY.md` (Firing Trace, Petri Net Renderer, Render
Server); engine terms
come from `../core/GLOSSARY.md`. No cli-scoped ADRs yet; create `docs/adr/`
here with the first one (global numbering). On consumption rules:
`../docs/agents/domain.md`.

## Quality

Code quality enforcement with CodeNarc, JaCoCo (with Cobertura conversion), and
Pitest runs for this subproject, scoped to its own code. On usage and the
subproject-qualified commands: `../docs/agents/quality.md`.
