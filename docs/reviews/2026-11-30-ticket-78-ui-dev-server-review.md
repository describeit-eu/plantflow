# Code Review: ticket #78 — run the Nuxt UI dev server through Gradle

Review of commit `fc590c8` (`feat(ui): expose :ui:dev task to start the Nuxt development server`)
against `f38db35`. Diff: 3 files changed (`README.md`, `ui/AGENTS.md`, `ui/build.gradle.kts`).

## Standards

- `ui/build.gradle.kts` keeps the repo's Gradle Kotlin DSL style: the renamed `dev` task stays
  an `NpmTask` with the same `args.set(listOf("run", "dev"))` / `dependsOn(npmCi)` wiring as the
  other frontend tasks, so it runs through the Gradle-managed Node.js runtime and the bundled
  npm — no system Node.js is bypassed (per `ui/AGENTS.md`). Moving the task from group `build`
  to `application` matches the sibling long-running `start` task, which is also in `application`.
- The comment block documents the long-running nature (Ctrl+C) and the default URL, consistent
  with the comment style on the `start` task.
- Configuration cache remains usable: `./gradlew :ui:tasks --all` listed `dev` under
  "Application tasks", and `./gradlew build` from the root ended `BUILD SUCCESSFUL` with
  "Configuration cache entry stored" then "Configuration cache entry reused" on the next run.
- Documentation updates in `README.md` and `ui/AGENTS.md` follow the existing style: same
  code-block conventions, same task-list bullet format; all `:ui:npmDev` references were
  updated consistently (grep confirms no stale references remain).
- No Groovy sources touched, so the CodeNarc/JaCoCo/Pitest gates on `:core`/`:cli` are
  unaffected; no frontend test framework, Activity Diagram functionality, or engine integration
  was introduced.
- Baseline smells: none — renaming a task registration is not duplicated logic, and no
  speculative abstraction was added.

## Spec

Checked against the ticket #78 acceptance criteria (parent spec #75), verified with Gradle
commands and observable HTTP behavior:

- `:ui:dev` is exposed and starts the Nuxt development server using the Gradle-managed Node.js
  runtime and locked npm dependencies: `./gradlew :ui:dev` ran `npm ci` (via `dependsOn`) and
  then `nuxt dev`; the log showed `Ready in 1.27s → http://localhost:3000/`.
- Documentation explains how to start the dev server and access the UI: README.md and
  `ui/AGENTS.md` both document `./gradlew :ui:dev` and `http://localhost:3000`
  (with `PORT`/`HOST` overrides).
- Running the documented command starts the dev server and an HTTP request returns the
  PlantFlow placeholder page: `curl http://localhost:3000` returned HTTP 200 with a body
  containing "PlantFlow" and the placeholder tagline; the server was stopped afterwards
  (connection refused).
- No frontend test framework, Activity Diagram functionality, or engine integration was
  introduced — the change is confined to one task registration and docs.
- Root `./gradlew build` still passes with the configuration cache reused, as required by the
  parent spec.

No missing requirements, no scope creep, no incorrect implementations found.
