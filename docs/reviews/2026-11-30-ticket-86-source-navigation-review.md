# Code Review: ticket #86 — Source Navigation from Preview Labels

Review of commit `a8d7a5a` (`feat(ui): add Source Navigator with Vitest specs and preview-click
wiring`) against `feature/81-diagram-preview-source-navigation`. Diff: 19 files, +1373/−37
(all in `ui/` + docs).

## Standards

- No hard violations. Compliant with the new ui/AGENTS.md Vitest rule (pure `app/lib` module,
  no Vue/CodeMirror imports, jsdom env, `test` script, `:ui:test` in `:ui:check`, pinned deps +
  committed lockfile, real PlantUML 1.2026.10 fixtures with `<?plantuml 1.2026.10?>` markers),
  quality.md scoping, and domain vocabulary (no "link"-as-Arc synonym).
- Judgement calls:
  1. **Mysterious Name (shadowing)** — `const navigator = createSourceNavigator()` in
     `editor.vue` and the spec shadows `window.navigator` → rename to `sourceNavigator`.
  2. **Duplicated Code** — `refreshPreviewLabels` and `onPreviewClick` both run
     `querySelectorAll('text')`; spec has near-identical `fixtureSvg`/`fixtureSource` accessors
     over Records → one helper / one fixture record.
  3. **Fragile positional coupling** — `currentLabels` (from the SVG string) zipped by index with
     DOM `<text>` elements → see Spec finding C1; fix by pairing labels with live DOM elements.
  4. Anonymous inline `{ selectRange: … }` handle type in `editor.vue` → name it.
  5. Dead defensive `if (from === undefined) return null` in `sourceNavigator.ts` → remove.

## Spec

- All #86 ACs verified present and green (20/20 specs): framework-free navigator, Preview Label
  extraction rules, clickability against the current document, raw/case-sensitive/
  non-overlapping matching, `{from,to}` resolution, cycling + both resets, CodeMirror wiring
  (selection + scrollIntoView + mark + focus, cleared on next navigation or doc change), Vitest
  wiring, real fixtures, all listed cases, AGENTS.md rule swap. Minor gap: no fixture exercises a
  loop/case label (AC says loop conditions and case labels navigate like actions) — mechanism is
  text-generic, but add one.
- Scope creep: borderline — `isAllowedHyperlinkScheme` + tests + glossary "opened in a new tab"
  wording landed here while new-tab opening belongs to #87 (acceptable: spec #81 assigns the
  policy to the navigator; keep the glossary wording policy-only until #87 lands).
- **Implemented-but-wrong (real bug):** `editor.vue` pairs `currentLabels[i]` with
  `querySelectorAll('text')[i]`, but `extractPreviewLabels` skips empty `<text>` while
  `querySelectorAll` includes them — `labels.svg` proves PlantUML emits a whitespace-only
  `<text>` (nbsp) for a trailing `\n` (10 elements → 9 labels), so any diagram with such a
  fragment shifts every later label: wrong element gets the clickable class and the click
  resolves to the wrong range. Same desync risk if DOMPurify's DOM differs from the parsed
  string. Fix: derive labels from the live inserted DOM (filter empty fragments there too), so
  element↔label pairing is 1:1 by construction.

## Summary

- Standards: 0 hard + 5 judgement calls (shadowed `navigator`, duplicated queries/accessors,
  positional coupling, anonymous handle type, dead defensive code).
- Spec: all ACs met, but 1 real correctness bug (label↔DOM misalignment on empty `<text>`) +
  1 coverage gap (no loop/case fixture).
- Worst issue per axis — Standards: positional label↔DOM coupling. Spec: the same misalignment
  as a functional bug (wrong selection on diagrams with empty text fragments).
