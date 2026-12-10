# AGENTS (core)

`core` is the plantflow workflow-engine library. It uses Groovy 5 (JDK 25) and
Spock for BDD style testing, and contains the library code, its Spock
specifications, and the `PlantFlowTestKit` test kit (plus shared test fixtures
under `src/testFixtures`, consumed by `cli` tests too). It also hosts the
`eu.describeit.plantflow.render` package — the PlantUML renderer, the Petri net
source generator/renderer, and the vendored plantuml-petrinets resource — and
therefore the MIT-licensed `plantuml-mit` dependency (ADR-0013 as amended). It
has no CLI-only dependencies such as picocli — the
`eu.describeit.plantflow.cli` package lives in `../cli`.

## Domain

Context glossary: `GLOSSARY.md` (Activity Diagram, Place, Transition, Token,
Marking, Handler Registry, …). Engine decisions (ADR-0001–0012) live in
`docs/adr/`; system-wide ADRs in `../docs/adr/`. On consumption rules:
`../docs/agents/domain.md`.

## Quality

Code quality enforcement with CodeNarc, JaCoCo (with Cobertura conversion), and
Pitest runs for this subproject, scoped to its own code. On usage and the
subproject-qualified commands: `../docs/agents/quality.md`.
