# Code Review: ticket #108 — UI Explanation preview tab in /editor

Review of commit `168c30f` (`feat(ui): Explanation preview tab in /editor driven by the
triple-property response (spec #104, ticket #108)`) against
`spec/104-triple-property-explanation` (6b93fd0). Diff: 3 files: `ui/app/lib/dualEnvelope.ts`,
`ui/app/pages/editor.vue`, `ui/test/dualEnvelope.spec.ts`.

## Standards

- No hard violations. ui conventions hold: no comments added (`:ui:lint` no-comments ratchet
  passes with 0 comment lines within baseline across 22 files), Vitest specs only for the
  pure `app/lib` module (no component/e2e tests added), `app/lib/dualEnvelope.ts` stays
  framework-free. `./gradlew :ui:test` (74 tests) and `:ui:build` (nuxt build + HTTP smoke
  test) green.
- The response type keeps the wire key optional: `parseExplanation(record.explanation)` maps
  absent/non-array to `[]`, so older servers without the key keep working; the parsed
  `DualRenderResponse.explanation` is always an array. plantuml/petrinet parsing stays strict
  (still returns null on missing keys).
- `PREVIEW_TABS` gains `{ id: 'explanation', label: 'Explanation' }` third; default tab stays
  Diagram (`DEFAULT_PREVIEW_TAB` unchanged). `PreviewTabId` widened to include `'explanation'`;
  `editor.vue` guards `activeArtifact` for the non-artifact tab.

## Spec

Checked against ticket #108's acceptance criteria:

- Optional explanation array typed as `{input: string[], explain: string, lineNumber?: number}`;
  absent or malformed becomes []: met — `parseExplanation` plus specs covering present array,
  error entries without `lineNumber` (key absent, not null), absent key → [], non-array/null
  key → [], and per-entry normalization (non-string input lines dropped, non-string explain →
  '', non-number lineNumber omitted).
- Tab list gains the Explanation tab; default stays Diagram; tab state supports the third tab:
  met — spec pins the three-tab order and switching to/from `explanation`.
- The editor page renders the Explanation tab (input lines as code, explanation text, line
  number when present, error entries styled as errors) from the same single debounced response
  — `explanation` rides `DualRenderResponse`, so one response drives all three tabs and stale
  responses are still dropped by the unchanged pipeline; the 503 case stays the single global
  banner (untouched); the Nitro proxy relays verbatim (untouched); SVG sanitization and Source
  Navigation unchanged — the preview surface keeps its ref and now uses Vue `@click` so the
  v-if/v-else tab swap cannot lose the click listener (previously attached once in onMounted).
- Missing `explanation` key (older server or 503 proxy body) renders the empty state
  ("No explanation available for this source.") without breaking the other tabs: met —
  `explanation` computed falls back to `[]`.
- Vitest specs for the lib module only; `:ui:test` and `:ui:build` (incl. the unchanged HTTP
  smoke test: `/`, `/editor`, 503 `POST /api/render`) green: met.
- No scope creep: no new endpoint, no proxy/debounce/sanitization changes.
