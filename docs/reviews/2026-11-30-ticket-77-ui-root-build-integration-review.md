# Code Review: ticket #77 — integrate the Nuxt UI into the root build

Review of commit `a3ac933` (`feat(build): integrate ui production build into root build and clean`)
against `def50d1`. Diff: 2 files changed (`build.gradle.kts`, `README.md`).

## Standards

- Root `build.gradle.kts` keeps the repo's Gradle Kotlin DSL style (4-space indent, comment
  blocks matching the existing header comment). Applying the `base` plugin at the root is the
  idiomatic way to give the root project its own `build`/`assemble`/`clean` lifecycle tasks;
  the `tasks { ... }` block with `dependsOn(":ui:...")` cross-project references is
  configuration-cache compatible (verified: "Configuration cache entry stored", then
  "Configuration cache entry reused" on the next run).
- The wiring is explicit rather than relying on Gradle's name-matched task execution, so even
  `./gradlew :build` / `./gradlew :clean` on the root alone drive the ui subproject.
- README documentation follows the existing style and sits in the existing intro section; it
  documents the integrated root build, the clean behavior (`.nuxt`/`.output` removed,
  `node_modules` kept), and that the UI output never enters the `cli` distribution.
- No Groovy sources touched, so the CodeNarc/JaCoCo/Pitest gates on `:core`/`:cli` are
  unaffected; the root and `ui` Gradle Kotlin DSL stays clean (`./gradlew clean build`
  succeeds without script warnings).
- Baseline smells: none — the `build`/`assemble`/`clean` `dependsOn` trio is idiomatic
  lifecycle wiring, not duplicated logic; no speculative abstraction was added.

## Spec

Checked against the ticket #77 acceptance criteria (parent spec #75), all verified with Gradle
commands and observable behavior, not task internals:

- Root `./gradlew build` invokes the UI production build and succeeds alongside `core`/`cli`:
  `./gradlew clean build` from the root ended `BUILD SUCCESSFUL` with `:ui:npmCi`,
  `:ui:npmBuild`, `:ui:assemble`, `:ui:build` in the executed graph.
- Root `clean` removes generated Nuxt outputs but preserves npm dependencies; a subsequent
  build succeeds: after `./gradlew clean`, `ui/.nuxt` and `ui/.output` were gone while
  `ui/node_modules` remained, and the following `./gradlew build` showed `:ui:npmCi UP-TO-DATE`
  (no re-download) and `BUILD SUCCESSFUL`.
- Configuration cache remains usable: entry stored on `clean build`, reused on the next
  `./gradlew build` ("Configuration cache entry reused").
- `./gradlew :cli:installDist` works and `cli/build/install/plantflow` contains only `bin/` and
  `lib/*.jar` — zero `.nuxt`/`.output`/`node_modules` entries; the UI production output stays
  separate from the CLI distribution.
- Documentation: README now explains the integrated root build (`:ui:build` wired into the
  root `build`) and the clean behavior (`node_modules` preserved).
- Production HTTP behavior: `./gradlew :ui:start` served the PlantFlow-branded placeholder page
  with HTTP 200 on `http://localhost:3123/`.

No missing requirements, no scope creep, no incorrect implementations found.
