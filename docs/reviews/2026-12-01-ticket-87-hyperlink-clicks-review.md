# Code Review: ticket #87 — Hyperlink clicks: safe open plus Source Navigation

Review of commit `f5c8d3f` (`feat(ui): open allowlisted Hyperlink targets in a new tab on preview
click`) against `feature/81-diagram-preview-source-navigation`. Diff: 7 files, +428/−27
(`ui/app/lib/previewClick.ts` new, editor.vue wiring, specs, docs).

## Standards

- No hard violations. Vitest rule satisfied (pure `app/lib` module, spec under `test/`, jsdom,
  no component/e2e tests); domain vocabulary correct in production code and docs.
- Soft violation: a comment in `ui/test/previewClick.spec.ts:463` says "links" — the glossary's
  avoided synonym of Arc is "link"; use "Hyperlinks" in comments too.
- Judgement calls:
  1. Duplicated outcome literal `{ defaultPrevented, opened: false, range: null }` at four early
     returns in `routePreviewClick` → one `inert(defaultPrevented)` helper.
  2. Raw-markup setup (`createElement` + innerHTML + `extractFromDocument`) repeated 3× in
     `previewClick.spec.ts` → move to `rawPairs(markup)` in `ui/test/helpers.ts`.
  3. `windowOpen` default applied twice (`openHyperlink` default parameter AND
     `options.windowOpen ?? browserWindowOpen`) → rely on one.
  4. Naming nit (security-relevant): `openHyperlink` reads as unconditional; the allowlist gate
     should be visible in the name (e.g. `openHyperlinkIfAllowlisted`) — predicate
     `isAllowedHyperlinkScheme` itself is well-named and sound.
  5. editor.vue's `onPreviewClick` wrapper is acceptable (owns Vue glue + `selectRange` side
     effect), not a Middle Man violation.

## Spec

- All five #87 ACs met and spec'd (52/52 green): anchor clicks always intercepted
  (`preventDefault` first, asserted via `defaultPrevented`); allowlisted http/https/mailto open
  with exactly `('_blank', 'noopener,noreferrer')`; blocked schemes (`javascript:`, `file:`,
  `data:`, `vbscript:`, `tel:`, protocol-relative, absolute path, whitespace-prefixed, empty)
  and relative targets never open but still Source-Navigate on the href; aliased `[[url Alias]]`
  navigates to the url; href cycling/wrap covered.
- Security check: allowlist parsing fails closed (control-char strip, strict scheme regex,
  case-insensitive match, relative blocked); `window.open` receives the same raw string that was
  validated; search runs on the ancestor `<a>` href, never the display text. No defects.
- No scope creep. One ambiguity to document: an allowlisted href that does NOT occur in the
  current document is not opened (clickability gate from #86/#81 story 18 applies to all label
  actions) — consistent reading; add a one-line clarification.

## Summary

- Standards: 0 hard + 1 soft (comment vocabulary) + 4 minor judgement calls.
- Spec: all ACs met, no security defects; 1 doc clarification needed.
- Worst issue per axis — Standards: none serious (comment synonym). Spec: none; allowlist is
  fail-closed.
