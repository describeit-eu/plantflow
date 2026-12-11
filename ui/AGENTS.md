# AGENTS (ui)

`ui` is the standalone PlantFlow web UI: a Nuxt 4 app written in TypeScript
with default server-side rendering. `/` renders the PlantFlow-branded
placeholder card with an "Open editor" link; `/editor` (spec #81, spec #97, spec #104, ADR-0013 as amended —
`../docs/adr/`) is a split view with a client-only CodeMirror 6 source editor
on the left and a two-tab preview pane on the right (Diagram Preview, default,
and Petri Net Preview), pre-filled with a built-in
sample Activity Diagram. Every explained source line shows Explanation Ghost
Text: a muted, non-editable end-of-line widget (`// ` prefix plus the
`explain` texts joined with ` · `, truncated with a `…` ellipsis to fit the
editor pane width) whose hover reveals the full untruncated text via a
native `title` tooltip when the ghost is truncated — the Explanation Hover
(pure formatting in `app/lib/ghostText.ts`, CodeMirror glue in
`app/lib/editorNavigation.ts`, ADR-0015). The previews come from the `restapi` Render Server
(started by the `cli` launcher's `plantflow serve`) through three same-origin Nitro proxies
(`POST /api/diagram/render`, `POST /api/petrinet/render`,
`POST /api/diagram/explain`, spec #111), fired in parallel per debounced edit,
so the preview needs `plantflow serve` running while the UI production server
(`ui/.output/server/index.mjs`) is still built and served on its own. The
Render Server address is `runtimeConfig.plantflowApiUrl` (default
`http://localhost:8080`, override with `NUXT_PLANTFLOW_API_URL`).

Source Navigation landed with ticket #86 (spec #81): clicking a clickable
Preview Label in the Diagram Preview selects, scrolls to and highlights the
matching source text in the editor, with occurrence cycling; the pure logic
lives in `app/lib/sourceNavigator.ts` and is covered by Vitest (`:ui:test`).
Hyperlink clicks landed with ticket #87: clicking a Hyperlink never navigates
the editor page (anchor clicks are intercepted), an allowlisted href (`http:`,
`https:`, `mailto:` — the predicate lives in `sourceNavigator.ts`) opens in a
new tab with `noopener,noreferrer` through the injectable `windowOpen` seam in
`app/lib/previewClick.ts`, and Source Navigation runs on the href in both
cases.

## Domain

Context glossary: `GLOSSARY.md` (Diagram Preview, Explanation Ghost Text,
Explanation Hover, Preview Label, Hyperlink,
Source Navigation); engine and CLI terms come from `../core/GLOSSARY.md` and
`../cli/GLOSSARY.md`. ui-scoped ADRs live in `docs/adr/` (ADR-0015,
Explanation Ghost Text, is the first; ADR-0016 records the hardcoded
preview colors in TS; global numbering). On consumption
rules: `../docs/agents/domain.md`.

## Conventions

- **Nuxt + TypeScript**: follow Nuxt conventions — `app/app.vue` as the entry
  component rendering `<NuxtPage />`, routes in `app/pages/`, `nuxt.config.ts`
  for configuration, and `tsconfig.json` extending the generated
  `.nuxt/tsconfig.json` (run `./gradlew :ui:npmPrepare` or any build first).
  Keep default SSR; the CodeMirror editor is mounted client-only via
  `<ClientOnly>`. No CSS framework.
- **No comments (lint rule)**: comments are banned in the `ui` sources (`app/`,
  `server/`, `test/`, `nuxt.config.ts`, `vitest.config.ts`). `npm run lint`
  (`node lint/no-comments.mjs`, Gradle task `:ui:lint`, wired into `check`)
  fails when any file's comment-line count exceeds its entry in
  `lint/no-comments-baseline.json` — a ratchet: the baseline only ever goes
  down (`npm run lint:update` after deleting comments). If a comment carries a
  non-obvious decision, record it in this file or an ADR instead of in code.
  `/// <reference ... />` directives are not comments and stay allowed.
- **Frontend tests (Vitest rule)**: Vitest unit tests exist, but only for the
  modules in `app/lib` — no component tests and no end-to-end tests. They run
  in a jsdom environment (DOMParser/DOMPurify need a DOM) via the npm `test`
  script (`vitest run`, configured in `vitest.config.ts`, specs and real
  PlantUML SVG fixtures in `test/`), exposed as the Gradle task `:ui:test` and
  wired into `:ui:check`, so `./gradlew build` runs them and fails when a spec
  fails. The `app/lib` modules are pure and framework-free (no Vue, no
  CodeMirror imports — the test seam), with ONE exception:
  `app/lib/editorNavigation.ts`, the CodeMirror half of Source Navigation
  (the `applySourceNavigation` dispatch behind `SourceEditor.vue`'s exposed
  `selectRange`), is exercised by `test/editorNavigation.spec.ts` against a
  real `EditorView` in the jsdom environment — that spec is the regression
  net for the `selection.main`-on-a-`SelectionRange` crash (dispatch threw
  "Cannot read properties of undefined (reading 'to')" on every Preview
  Label click).
- **Render proxy and preview**: the browser only talks to the UI's own origin.
  `server/api/diagram/render.post.ts`, `server/api/diagram/explain.post.ts` and
  `server/api/petrinet/render.post.ts` (spec #111, ticket #117) forward the
  matching `POST /api/...` route to `runtimeConfig.plantflowApiUrl` via the
  shared `server/utils/renderProxy.ts` and relay status + body unchanged (503
  with a distinguishable error when the Render Server is unreachable). The
  editor fires all three in parallel per debounced edit; `app/lib/renderFanout.ts`
  combines the three responses into the typed per-artifact results
  (`app/lib/artifactEnvelope.ts` parses an SVG/error envelope,
  `app/lib/explanation.ts` the explanation array, which feeds the Explanation
  Ghost Text), and `app/lib/previewTabs.ts`
  owns the active preview tab (default Diagram, with Petri Net
  alongside); each SVG tab's content is untrusted:
  `app/lib/sanitizeSvg.ts` sanitises it with DOMPurify's SVG
  profile before inline insertion, and returns an empty string when DOMPurify
  is unsupported — unsanitised markup is never inserted. Edit → render
  debounce (300 ms) and sequence numbering live in the framework-free
  `app/lib/renderPipeline.ts`; a slow, stale render response is always dropped
  in favour of a newer one, and the three per-edit responses drive the two
  SVG tabs and the ghost text (switching tabs needs no new request). The
  sample document is `app/lib/sampleDiagram.ts`.
- **Source Navigation** (ticket #86, spec #81): `app/lib/sourceNavigator.ts` is
  the framework-free test seam — given sanitised SVG markup and the current
  document it extracts Preview Labels (one per non-empty SVG `<text>`
  fragment; Hyperlinks search the closest ancestor `<a>`'s href), decides
  clickability (raw, case-sensitive, non-overlapping substring search in the
  current document) and resolves clicks to `{from, to}` ranges with occurrence
  cycling; it also owns the Hyperlink scheme allowlist (`http:`, `https:`,
  `mailto:`). Decision records: labels extracted from the live inserted DOM
  are paired with their `<text>` elements 1:1 by construction (empty fragments
  are skipped on the same pass) — never index-zipped against a separately
  parsed string; SVG markup is parsed as strict `image/svg+xml` first with a
  `text/html` fallback, because DOMPurify-serialised markup can contain HTML
  entities that are undefined in XML; the Hyperlink scheme is matched
  case-insensitively after stripping leading whitespace/C0 control characters,
  which a browser would also strip before resolving the scheme, so a padded
  `" javascript:…"` href can never slip through. `app/lib/previewClick.ts` routes preview clicks (ticket #87): every
  anchor click is intercepted (`preventDefault`, so the page never navigates
  away), an allowlisted Hyperlink href opens in a new tab with
  `noopener,noreferrer` via the injectable `windowOpen` seam (every other
  scheme or relative target never opens), and Source Navigation runs on the
  href in both cases. `app/pages/editor.vue` marks clickable labels in the
  preview (class `preview-label-clickable`) and routes preview clicks through
  `routePreviewClick` against the current document;
  `app/components/SourceEditor.vue` exposes `selectRange`, which delegates to
  `applySourceNavigation` in `app/lib/editorNavigation.ts`: it dispatches the
  CodeMirror selection with `scrollIntoView`, adds the highlight mark
  decoration over the same range and focuses the editor. The mark is
  cleared by the next Source Navigation and by any document change.
- **npm**: dependencies are pinned in `package.json` (Nuxt 4.7.0, TypeScript
  5.9.3, `codemirror` 6.0.2, `@codemirror/state` 6.7.6, `@codemirror/view`
  6.44.2, `dompurify` 3.5.0; devDependencies `vitest` 5.1.2, `vite` 8.4.0 —
  the peer Vitest 5 needs, and the same major that Nuxt 4.7's vite-builder
  already uses — `jsdom` 31.0.1, and `@vitest/coverage-v8` 5.1.2, the exact
  peer version of `vitest` 5.1.2) and installed reproducibly from the
  committed `package-lock.json` via `npm ci` (`:ui:npmCi`). Regenerate the
  lockfile with `./gradlew :ui:npmUpdateLockfile` whenever dependencies change,
  and commit it.
- **Gradle-managed Node.js**: no global Node.js installation is needed. The
  `com.github.node-gradle.node` plugin downloads the pinned Node.js 26.x LTS
  runtime (26.13.1, "Lithium") into `ui/.gradle/nodejs`; the bundled npm is
  used. Do not bypass it with a system Node.js in build tasks.
- **Tasks**: `./gradlew :ui:build` (npm ci + `nuxt build` into `ui/.output` +
  the HTTP smoke test), `./gradlew :ui:test` (npm ci + `vitest run`, the
  pure-module unit tests), `./gradlew :ui:testCoverage` (npm ci +
  `vitest run --coverage`: the on-demand v8 coverage report of the pure
  `app/lib` modules, reporters text + json — deliberately NOT wired into
  `check`, plain `vitest run` stays the gate), `./gradlew :ui:dev` (Nuxt development server on
  http://localhost:3000, `PORT`/`HOST` override; stop with Ctrl+C),
  `./gradlew :ui:start` (standalone production server),
  `./gradlew :ui:smokeTest` (HTTP smoke test alone: boots the production
  server on a test port and fetches `/`, `/editor` and the three proxy routes
  `POST /api/diagram/render`, `POST /api/diagram/explain`, `POST /api/petrinet/render`).
  `check` depends on `:ui:test` and `:ui:smokeTest`, so `./gradlew build` runs
  both. `clean` removes `.nuxt`/`.output` but keeps `node_modules` (restorable
  via `npm ci`).
- Generated files (`node_modules/`, `.nuxt/`, `.output/`, `dist/`,
  `coverage/`) are git-ignored; only sources (incl. `smoke-test.mjs`,
  `vitest.config.ts` and `test/`), `package.json`, and `package-lock.json`
  are committed.

## Quality

CodeNarc, JaCoCo, and Pitest apply to the Groovy subprojects `:core` and `:cli`
only (on usage: `../docs/agents/quality.md`). The `ui` subproject is verified
by the Vitest unit tests of the pure `app/lib` modules (`:ui:test`, wired into
`check` so `./gradlew build` runs them and fails when a spec fails), by
`./gradlew :ui:build` (nuxt build), plus the HTTP smoke test `:ui:smokeTest`
(wired into `check` as well): `smoke-test.mjs` starts the production server on
a test port and fetches `/` (placeholder card + "Open editor" link), `/editor`
(SSR page shell with the Diagram Preview), and the three proxy routes
`POST /api/diagram/render`, `POST /api/diagram/explain`, `POST /api/petrinet/render`
(503 while no Render Server is running).
