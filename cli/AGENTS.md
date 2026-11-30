# AGENTS (cli)

`cli` is the `plantflow` command-line application depending on `core`. It uses
Groovy 5 (JDK 25) and Spock for BDD style testing, and owns the picocli-based
command implementations (`eu.describeit.plantflow.cli`), the version resource,
the CLI specifications, and the `plantflow` distribution and launcher
(`cli/build/install/plantflow/bin/plantflow` after `./gradlew :cli:installDist`).

## Quality

Code quality enforcement with CodeNarc, JaCoCo (with Cobertura conversion), and
Pitest runs for this subproject, scoped to its own code. On usage and the
subproject-qualified commands: `../docs/agents/quality.md`.
