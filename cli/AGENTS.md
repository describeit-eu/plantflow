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

`plantflow render` (spec #90, ticket #91): a one-shot `render <file.puml>`
subcommand that renders the file's raw PlantUML source through the same
PlantUML renderer as the Render Server — enforcing the `SANDBOX` profile on
every render — and prints the SVG to stdout, exit 0. Render only, no Activity
Diagram Parser validation (ADR-0013); the `--kind petrinet` mode and the
`--json` envelope are later tickets of spec #90.

## Domain

Context glossary: `GLOSSARY.md` (Firing Trace, Render Server); engine terms
come from `../core/GLOSSARY.md`. No cli-scoped ADRs yet; create `docs/adr/`
here with the first one (global numbering). On consumption rules:
`../docs/agents/domain.md`.

## Quality

Code quality enforcement with CodeNarc, JaCoCo (with Cobertura conversion), and
Pitest runs for this subproject, scoped to its own code. On usage and the
subproject-qualified commands: `../docs/agents/quality.md`.
