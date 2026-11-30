# AGENTS (core)

`core` is the plantflow workflow-engine library. It uses Groovy 5 (JDK 25) and
Spock for BDD style testing, and contains the library code, its Spock
specifications, and the `PlantFlowTestKit` test kit (plus shared test fixtures
under `src/testFixtures`, consumed by `cli` tests too). It has no CLI-only
dependencies such as picocli — the `eu.describeit.plantflow.cli` package lives
in `../cli`.

## Quality

Code quality enforcement with CodeNarc, JaCoCo (with Cobertura conversion), and
Pitest runs for this subproject, scoped to its own code. On usage and the
subproject-qualified commands: `../docs/agents/quality.md`.
