# Code Review: ticket #76 — build and serve the Nuxt UI starter

Review of commit `ebdcf09` (`feat(ui): add standalone Nuxt UI starter with Gradle-managed Node.js`)
against `aaae6f4`. Diff: 12 files changed, 8419 insertions(+), 7 deletions(-); the bulk is the
committed `ui/package-lock.json` (8157 lines).

## Standards

- `ui/build.gradle.kts` keeps the repo's Gradle Kotlin DSL style (2-space indent, plugin block
  like `cli/build.gradle.kts`, `base` plugin for `assemble`/`build`/`clean` lifecycle). The
  `com.github.node-gradle.node` 7.1.0 plugin manages the pinned Node.js 26.13.1 runtime into
  `ui/.gradle/nodejs` (git-ignored via the existing `.gradle` rule); npm cache in
  `ui/.gradle/npm`. Tasks are configuration-cache compatible (stored/reused across runs).
- `settings.gradle.kts` declares `include("core", "cli", "ui")`; root `build.gradle.kts` comment
  and root `AGENTS.md` subproject map now list `ui`; `./gradlew build` still aggregates all
  subprojects and passes.
- `.gitignore` gains a Node/Nuxt section (`node_modules/`, `.nuxt/`, `.output/`, `ui/dist/`);
  `git check-ignore` confirms all generated dirs are ignored and `git add --dry-run ui/` shows
  only the 7 source files (incl. `package-lock.json`).
- `ui/AGENTS.md` follows the `core`/`cli` AGENTS.md pattern: short subproject description plus
  conventions, pointing to `../docs/agents/quality.md` instead of duplicating it. README gains a
  "Web UI" section in the existing style documenting pinned versions and commands.
- No Groovy sources touched, so CodeNarc is unaffected; the ui Gradle Kotlin DSL is clean.
- Baseline smells: none — the npm task registrations are repetitive but idiomatic Gradle DSL,
  not duplicated logic; no speculative abstractions.

## Spec

Checked against the ticket #76 acceptance criteria (parent spec #75):

- Standalone `ui` subproject owns its frontend tooling; `:ui:build` produces `ui/.output` using
  the Gradle-managed Node.js (no global Node.js) — verified (`BUILD SUCCESSFUL`, `nodeSetup`
  downloaded v26.13.1).
- Pinned compatible current stable versions: Node.js 26.13.1 (LTS "Lithium", the current LTS
  line on 2026-11-30; Nuxt 4.7.0 engines allow `>=26.0.0`), Nuxt 4.7.0 and TypeScript 5.9.3
  pinned in `package.json`; `package-lock.json` committed; install is `npm ci` (`:ui:npmCi`).
- Nuxt TypeScript conventions (`app/app.vue`, `nuxt.config.ts`, `tsconfig.json` extending the
  generated `.nuxt/tsconfig.json`); default SSR retained (`ssr` untouched; smoke-test HTML has
  `serverRendered:1`); simply styled PlantFlow-branded placeholder via scoped CSS (no CSS
  framework).
- Production output stays under `ui/.output`, separate from the `cli` distribution; generated
  frontend files are git-ignored; `:ui:clean` removes `.nuxt`/`.output` but keeps
  `node_modules` (verified).
- `ui/AGENTS.md` covers Nuxt, TypeScript, npm, and the Gradle-managed Node.js conventions; root
  `AGENTS.md` lists `ui` in the subproject map.
- README documents the chosen runtime versions and the commands `./gradlew :ui:build`,
  `./gradlew :ui:start` / `node ui/.output/server/index.mjs`, and the curl check.
- Standalone build + HTTP smoke test verified: production server started with the managed Node
  on port 3123 returned `HTTP/1.1 200 OK` with the SSR page containing "PlantFlow" and the
  placeholder tagline; root `./gradlew build` passes with configuration cache reused.
- No frontend test framework, CSS framework, Activity Diagram functionality, or engine
  integration introduced (dependencies are only `nuxt` and `typescript`).

Findings: none — no missing, partial, or scope-creep items.

## Summary

- Standards: 0 findings (worst: none).
- Spec: 0 findings (worst: none); all acceptance criteria verified.
