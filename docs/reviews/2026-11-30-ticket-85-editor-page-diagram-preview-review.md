# Code Review: ticket #85 — `/editor` page with live Diagram Preview

Review of commit `63c20f8` (`feat(ui): add /editor page with live diagram preview via plantflow
serve`) against `feature/81-diagram-preview-source-navigation`. Diff: 17 files, +893/−80
(all in `ui/` plus `README.md`, root `AGENTS.md`, `.gitignore`).

## Standards

- No hard violations. Verified compliant with ui/AGENTS.md: `app/app.vue` → `<NuxtPage/>`,
  routes in `app/pages/`, SSR default with the CodeMirror editor under `<ClientOnly>`, pinned
  deps + committed lockfile (regenerated via `:ui:npmUpdateLockfile`), Gradle-managed Node for
  the smoke test (`NodeTask`, `process.execPath`), `:ui:smokeTest` wired into `check`,
  generated dirs git-ignored, ADR-0013 same-origin proxy + untrusted-SVG rule followed,
  "Diagram Preview" vocabulary used (no "link"-as-Arc synonym).
- Judgement calls:
  1. **Duplicated Code + Data Clumps** — `editor.vue` `sendRender`: three identical
     `await response.json().catch(() => null)` guard blocks and a repeated `{line, message}`
     clump in the 422/else branches → extract a `parseJsonBody()` helper and one error factory.
  2. **Speculative Generality** — `renderPipeline.ts`: `SequenceTracker.reset()` is never
     called; `RenderScheduler.schedule()` returns `seq` that its only caller ignores. (The
     injectable `setTimeoutFn`/`clearTimeoutFn` are fine — ui/AGENTS.md plans Vitest tests for
     this module in ticket #86.)
  3. **Middle Man (minor)** — `editor.vue` `scheduleRender(doc)` only wraps
     `scheduler.schedule(doc)` with an `import.meta.client` guard; could be inlined.
  4. **`.gitignore` workaround** — `!ui/app/lib/` negates the Java-style `lib/` rule; cleaner:
     scope the rule to `/*/lib/` so it never matches `ui/app/lib/`, dropping the negation.
  5. Repeated status-cascade in `sendRender` is the only dispatch — fine today.
  6. Doc drift: ADR-0013 status still says "implementation pending" — update now that the UI
     half landed.

## Spec

- All eight ticket #85 ACs are covered by the diff (verified incl. a fresh `./gradlew :ui:build`
  with smoke test: `GET /`, `GET /editor` → 200, `POST /api/render` → 503): pages move +
  "Open editor" link; split view with client-only CodeMirror and SSR elsewhere; sample diagram
  with all required elements incl. duplicated label and one Hyperlink; Nitro proxy relaying
  status/body to `runtimeConfig.plantflowApiUrl` (default `http://localhost:8080`,
  `NUXT_PLANTFLOW_API_URL`) with distinguishable 503; 300 ms debounce; sequence numbers
  dropping out-of-order responses; DOMPurify SVG profile before inline `v-html`; 422 keeps last
  good preview + shows message/line; 503 notice with `plantflow serve` hint + retry on next
  edit; `:ui:build` + smoke test fetches `/editor`; docs updated; lockfile regenerated.
- No scope creep: no #86 Source Navigation, no #87 hyperlink interception, no Vitest.
- Nothing implemented-but-wrong; nit: the smoke test was created new (no pre-existing smoke
  task in the base) and wired into `check` — behaviour matches the AC.

## Summary

- Standards: 0 hard findings + 4 actionable judgement calls (duplication in `sendRender`, dead
  `reset()`/unused `seq`, middle-man wrapper, `.gitignore` scoping) + 1 doc update.
- Spec: all ACs met, no scope creep, no incorrect behaviour.
- Worst issue per axis — Standards: duplicated response-parsing in `sendRender`. Spec: none.
