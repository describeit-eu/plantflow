# Code Review: ticket #79 — split library into core and cli Gradle subprojects

Review of commit `1f4a722` (`feat(build): split library into core and cli Gradle subprojects`)
against `8c9854b`. Diff: 158 files changed, 288 insertions(+), 141 deletions(-); every source
file is a pure rename (0 content changes), so package names and behavior are unchanged by
construction.

## Standards

- Build scripts keep the existing Gradle Kotlin DSL style (2-space indent, same plugin versions,
  same CodeNarc/Pitest/JaCoCo blocks). The root `build.gradle.kts` now only coordinates
  subprojects (`allprojects` group/version/repositories plus shared version constants in
  `rootProject.extra`), matching the documented "root contains no source code" decision.
- `config/codenarc/*.groovy` stay at the root and are referenced via `rootProject.file(...)`
  from both subprojects — rule files remain single-copy, consistent with the single-context
  domain docs.
- AGENTS.md layout follows the ticket: root keeps Issues/Triage/Domain and adds a subproject
  map; `core/AGENTS.md` and `cli/AGENTS.md` carry the Groovy 5 / JDK 25 / Spock and quality
  guidance and point to `docs/agents/` instead of duplicating it. `docs/agents/quality.md`
  now uses subproject-qualified commands (`:core:`/`:cli:`) and per-subproject report paths.
- README documents the new launcher path `cli/build/install/plantflow/bin/plantflow` and the
  `:cli:installDist` build command.
- No baseline smells introduced: the per-subproject duplication of the quality-plugin blocks
  is inherent to Gradle multi-project builds and mirrors the previously single build file;
  no code smells in moved sources (they are byte-identical renames).
- Hard violations against documented standards: **none** (CodeNarc strict ruleset passes for
  `:core` and `:cli` via `./gradlew check`; configuration cache reused).

## Spec

Checked against the ticket #79 acceptance criteria (parent spec #75):

- Root has no `src/` and declares `core`/`cli` in `settings.gradle.kts`; `./gradlew build`
  builds both — verified (`BUILD SUCCESSFUL`, configuration cache stored/reused).
- `core` holds the library, its Spock specs, `PlantFlowTestKit`, and shared test fixtures
  (`src/testFixtures`, consumed by `cli` via `testFixtures(project(":core"))`); its
  dependencies are only Groovy, Jackson, and slf4j-api — no picocli/groovy-cli-picocli/logback.
- `cli` depends on `project(":core")` and owns the `eu.describeit.plantflow.cli` commands,
  `plantflow-version.properties`, `logback.xml`, the CLI specs, and the `plantflow`
  distribution (`application` plugin; launcher at `cli/build/install/plantflow/bin`).
- Package names unchanged (pure renames); all 1269 Spock tests pass across `:core` (62 spec
  classes) and `:cli` (11 spec classes), 0 failures/errors.
- CodeNarc, JaCoCo (+ Cobertura conversion), and Pitest run and pass for both subprojects,
  each scoped to its own classes (`eu.describeit.plantflow.*` within each subproject); the
  Pitest `main` exclusion moved to `cli`. Configuration cache remains usable.
- Launcher verified manually: `--help`, `--version` (`plantflow 1.0-SNAPSHOT`), `validate`,
  `inspect`, and `run` (including Handler Provider discovery via ServiceLoader and
  `--classpath`) behave as before.
- Glossary and ADRs untouched at the root (single-context).

Findings: none — no missing, partial, or scope-creep items.

## Summary

- Standards: 0 findings (worst: none).
- Spec: 0 findings (worst: none); all acceptance criteria verified.
