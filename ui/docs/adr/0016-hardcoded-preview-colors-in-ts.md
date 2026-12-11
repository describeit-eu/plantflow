# ADR-0016: Hardcoded Preview Colors in ui TypeScript

## Status

Accepted; in effect — the constants live in `ui/app/lib/sanitizeSvg.ts`
(`PREVIEW_FOREGROUND`, `PREVIEW_SHAPE_BACKGROUND`) since the transparent,
theme-colored Diagram Preview / Petri Net Preview landed on spec #120's
branch.

## Context

The preview SVGs come from the Render Server as untrusted markup and are
inserted via `v-html` after `sanitizeSvg` (ADR-0013). PlantUML paints a
white root background and dark ink (`#181818` strokes/text, `#F1F1F1` shape
fills); on the dark editor theme those are wrong, so `sanitizeSvg` restyles
every node in a DOMPurify hook. That hook runs in TS, where the Vue scoped
CSS cannot reach, so the target colors are hardcoded as exported constants in
`app/lib/sanitizeSvg.ts`:

- `PREVIEW_FOREGROUND = '#e8f5ee'` — lines and text; mirrors the source
  text color of the CodeMirror theme in `app/components/SourceEditor.vue`
  (`EditorView.theme` `color`).
- `PREVIEW_SHAPE_BACKGROUND = '#1d4a31'` — shape fills; mirrors the
  active preview tab background in `app/pages/editor.vue`
  (`.preview-tab-active`).

Related CSS-only theme values (pane `#10241a`, ghost `#344b3f`, borders
`#2e7d5b`, …) live in the `.vue` style blocks and are not covered by this
ADR's constants.

## Decision

- The two preview colors are **hardcoded TS constants** in `sanitizeSvg.ts`,
  deliberately duplicating the CSS theme values, because the sanitize hook
  cannot read CSS. They are exported so tests and any future consumer share
  the single definition.
- **Sync obligation:** when the ui CSS design changes or the UI is skinned,
  update these constants together with the corresponding CSS values
  (`SourceEditor.vue` theme color, `editor.vue` `.preview-tab-active`
  background). The Vitest cases in `test/sanitizeSvg.spec.ts` pin the
  constants' effect on sanitized output but cannot detect drift from the CSS.

## Alternatives Considered

- **Restyle via scoped CSS with `:deep()`** (e.g. `.preview-surface
  :deep(rect) { fill: … }`): rejected — CSS selectors into untrusted SVG are
  fragile (element-specific rules, `fill="none"` vs painted fills, UA link
  colors) and cannot express "text vs shape" cleanly; the DOM hook sees
  the real element types.
- **CSS custom properties read from TS** (`getComputedStyle`): rejected —
  the sanitize path must stay pure and jsdom-testable; reading live CSS would
  make output depend on runtime theme state and break deterministic tests.
- **Central theme-token module imported by both TS and CSS**: deferred — a
  single source of truth for all ui colors would be the cleaner long-term
  design, but the ui currently has exactly two TS-side colors; introduce the
  token module when a third appears or when skinning actually starts.

## Consequences

- Skinning or redesigning the ui requires touching both the `.vue` CSS and
  the two constants in `sanitizeSvg.ts`; missing one leaves the preview SVG
  in the old colors.
- The constants are covered by `test/sanitizeSvg.spec.ts` (sanitized output
  uses exactly these values and drops PlantUML's ink colors), so accidental
  changes to them fail the ui test suite.
