# AGENTS (ui)

`ui` is the standalone PlantFlow web UI: a Nuxt 4 starter written in TypeScript
that renders a simply styled, PlantFlow-branded placeholder page with default
server-side rendering. Its production server (`ui/.output/server/index.mjs`)
runs independently of the `cli` subproject — no Activity Diagram functionality
or engine integration lives here.

Planned (spec #81, ADR-0013 in `../docs/adr/`): an `/editor` page with a
client-only CodeMirror 6 editor and a sanitised (DOMPurify) inline-SVG Diagram
Preview with Source Navigation. Its SVG comes from the `cli` Render Server
(`plantflow serve`) through a same-origin Nitro proxy, so the preview needs
`serve` running while the UI server itself is still built and served on its own.
That spec also adds Vitest unit tests (`:ui:test`, wired into the build) for
the pure Source Navigator module. Once it lands, update the "no frontend test
framework" convention and the Quality section below.

## Domain

Context glossary: `GLOSSARY.md` (Diagram Preview, Preview Label, Hyperlink,
Source Navigation); engine and CLI terms come from `../core/GLOSSARY.md` and
`../cli/GLOSSARY.md`. No ui-scoped ADRs yet; create `docs/adr/` here with the
first one (global numbering). On consumption rules: `../docs/agents/domain.md`.

## Conventions

- **Nuxt + TypeScript**: follow Nuxt conventions — `app/app.vue` as the entry
  component, `nuxt.config.ts` for configuration, and `tsconfig.json` extending
  the generated `.nuxt/tsconfig.json` (run `./gradlew :ui:npmPrepare` or any
  build first). Keep default SSR; no CSS framework and no frontend test
  framework.
- **npm**: dependencies are pinned in `package.json` (Nuxt 4.7.0, TypeScript
  5.9.3) and installed reproducibly from the committed `package-lock.json`
  via `npm ci` (`:ui:npmCi`). Regenerate the lockfile with
  `./gradlew :ui:npmUpdateLockfile` whenever dependencies change, and commit it.
- **Gradle-managed Node.js**: no global Node.js installation is needed. The
  `com.github.node-gradle.node` plugin downloads the pinned Node.js 26.x LTS
  runtime (26.13.1, "Lithium") into `ui/.gradle/nodejs`; the bundled npm is
  used. Do not bypass it with a system Node.js in build tasks.
- **Tasks**: `./gradlew :ui:build` (npm ci + `nuxt build` into `ui/.output`),
  `./gradlew :ui:dev` (Nuxt development server on http://localhost:3000,
  `PORT`/`HOST` override; stop with Ctrl+C), `./gradlew :ui:start` (standalone
  production server). `clean` removes `.nuxt`/`.output` but keeps
  `node_modules` (restorable via `npm ci`).
- Generated files (`node_modules/`, `.nuxt/`, `.output/`, `dist/`) are
  git-ignored; only sources, `package.json`, and `package-lock.json` are
  committed.

## Quality

CodeNarc, JaCoCo, and Pitest apply to the Groovy subprojects `:core` and `:cli`
only (on usage: `../docs/agents/quality.md`). The `ui` subproject is verified
by `./gradlew :ui:build` plus an HTTP smoke test of the production server
(curl the placeholder page), not by a frontend test framework.
