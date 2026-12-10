# AGENTS

## Subprojects

This repository is split into four Gradle subprojects; the root project only
coordinates them and contains no source code.

- `core/` — the workflow-engine library: Activity Diagram Parser, compiler,
  engine, Handler Registry, Handler Provider API, and marshalling, plus the
  `eu.describeit.plantflow.render` package (PlantUML renderer, Petri net
  source generator/renderer, vendored plantuml-petrinets resource), with its
  Spock specifications and test kit. No CLI-only dependencies (no picocli).
  Guidance: `core/AGENTS.md`.
- `cli/` — the `plantflow` command-line application depending on `core` and
  `restapi`: the picocli-based commands, the version resource, the CLI
  specifications, and the `plantflow` distribution and launcher
  (`cli/build/install/plantflow/bin`). Its `serve` subcommand (spec #81,
  ADR-0013) starts the Render Server from `restapi`. Guidance: `cli/AGENTS.md`.
- `restapi/` — the Render Server library: the `eu.describeit.plantflow.restapi`
  package (moved here from `cli`'s `eu.describeit.plantflow.cli.server`), a
  long-running HTTP server on the JDK's built-in HTTP server that renders
  PlantUML to SVG for the UI (spec #81, ADR-0013; per-artifact API spec #111),
  with its Spock specifications and a test-fixtures kit consumed by `cli`.
  Guidance: `restapi/AGENTS.md`.
- `ui/` — the standalone PlantFlow-branded Nuxt UI: a TypeScript starter with a
  Gradle-managed Node.js runtime, installed from a committed npm lockfile, whose
  production server (`ui/.output`) is served independently of `cli`.
  `/editor` (spec #81, ADR-0013): a CodeMirror editor plus a Diagram Preview
  whose SVG is rendered by `plantflow serve` through a same-origin proxy.
  Guidance: `ui/AGENTS.md`.

Build everything from the root: `./gradlew build` builds all subprojects.

## Build

The root `build.gradle.kts` only coordinates the subprojects — it contains no
source code. Shared settings live there so the subprojects stay consistent:
group `eu.describeit`, version `1.0-SNAPSHOT`, `mavenCentral()`, and the pinned
dependency versions in `rootProject.extra` (Groovy 5.1.2, SLF4J 2.0.19,
Logback 1.6.3, JUnit 6.1.3, Spock 2.4-groovy-5.0, Jackson 2.22.2, picocli
4.7.7, PlantUML-MIT 1.2026.10). PlantUML is always the MIT-licensed
`net.sourceforge.plantuml:plantuml-mit` artifact — never the GPL `plantuml`
artifact. The dependency lives in `core` (the `eu.describeit.plantflow.render`
package, ADR-0013 as amended); `cli` and `restapi` consume it through `core`.

`core`, `cli`, and `restapi` use the JDK 25 toolchain. Tests run on JUnit 5
(Jupiter + platform launcher) and Spock; byte-buddy and objenesis enable Spock
class mocking of concrete types. `core` exposes shared test fixtures
(`java-test-fixtures`: provider test doubles, ServiceLoader registration,
external-provider compiler) that `cli` and `restapi` tests also consume via
`testFixtures(project(":core"))`; `restapi` exposes its Render Server spec
support the same way, consumed by `cli` via `testFixtures(project(":restapi"))`. `core` depends on `slf4j-api` only — its
classes log through `groovy.util.logging.Slf4j`, and the Logback backend is
supplied by the `cli` app. `cli` declares `picocli` explicitly because
`groovy-cli-picocli` exposes it as runtime-only while the CLI uses picocli
types directly. The version printed by `plantflow --version` comes from
`plantflow-version.properties`, expanded by `:cli:processResources`.

The root `build`/`assemble`/`clean` lifecycle tasks (via the `base` plugin)
are wired to the `ui` subproject: root `build` depends on `:ui:build`, root
`clean` on `:ui:clean` (which keeps `ui/node_modules`, restorable via
`npm ci`). `./gradlew :cli:serve` (group `application`, defined in
`cli/build.gradle.kts`) depends on `:cli:installDist` and then runs the
generated launcher's `serve` subcommand, with `-PserveArgs` pass-through —
see `cli/AGENTS.md`. The `ui` Gradle tasks (`:ui:npmCi`, `:ui:npmUpdateLockfile`,
`:ui:npmBuild`, `:ui:npmPrepare`, `:ui:dev`, `:ui:start`, `:ui:test`,
`:ui:testCoverage`, `:ui:smokeTest`) and the git-ignored `ui/.gradle/` Node.js
runtime and npm cache are documented in `ui/AGENTS.md`.

## Issues

Use `gh` CLI for all GitHub issue operations. On conventions: `docs/agents/issue-tracker.md`.

## Triage

Apply canonical labels: `needs-triage`, `needs-info`, `ready-for-agent`, `ready-for-human`, `wontfix`. On label mappings: `docs/agents/triage-labels.md`.

## Domain

Multi-context, one context per subproject: `GLOSSARY-MAP.md` at root points to `core/GLOSSARY.md`, `cli/GLOSSARY.md`, `restapi/GLOSSARY.md`, and `ui/GLOSSARY.md`. System-wide ADRs live in `docs/adr/`, context ADRs in `<subproject>/docs/adr/` (engine ADRs 0001–0012 in `core/docs/adr/`); numbering is one global sequence. On consumption rules: `docs/agents/domain.md`.

## Quality

Code quality enforcement with CodeNarc, JaCoCo, and Pitest, applied per subproject (`:core`, `:cli`, `:restapi`). On usage: `docs/agents/quality.md`.
