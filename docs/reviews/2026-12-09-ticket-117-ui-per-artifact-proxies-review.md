# Code Review: ticket #117 — UI same-origin proxies with parallel fan-out

Review of commit `82f471f` on `ticket/117-ui-per-artifact-proxies`. Diff: the old
`server/api/render.post.ts` replaced by three proxies (`server/api/diagram/render.post.ts`,
`server/api/diagram/explain.post.ts`, `server/api/petrinet/render.post.ts`) sharing
`server/utils/renderProxy.ts`; `app/lib/dualEnvelope.ts` split into
`artifactEnvelope.ts` / `explanation.ts` / `previewTabs.ts` / `renderFanout.ts`;
`editor.vue` rewired to the fan-out; smoke test extended; new Vitest specs.

## Standards

- No-comments lint stays at zero for all new/changed files; the ratchet baseline was
  updated by hand for the added/removed paths and `:ui:lint` is green.
- The three proxies are one-liners over one shared relay, so status/body relaying and
  the 503 shape cannot drift between endpoints; the 503 body names the upstream path.
- The fan-out (`fetchArtifacts`) is pure and injectable (a `FetchFn`), so it is covered
  by Vitest like every other `app/lib` module; the debounce and the sequence guard
  (`createRenderScheduler`/`SequenceTracker`) are unchanged, so a stale response is
  still dropped — the guard now runs once per combined fan-out result.
- Tab ids renamed `plantuml` -> `diagram` in `previewTabs.ts`; the Diagram tab stays
  the default and the template is unchanged.

## Spec

Checked against ticket #117's acceptance criteria:

- `/editor` works end-to-end against a running `plantflow serve` (verified live:
  through the UI production server the three proxies returned 200 SVG, 422 parser
  envelope and 200 explanation array for one edit; with the Render Server stopped
  all three answer 503 with the distinguishable body).
- The 503 path works per proxy: `smoke-test.mjs` asserts 503 + `/unavailable/i` on all
  three paths while the Render Server is down — `:ui:smokeTest` green.
- `./gradlew :ui:test :ui:smokeTest :ui:build` green (81 Vitest tests, smoke test,
  nuxt build + lint).
