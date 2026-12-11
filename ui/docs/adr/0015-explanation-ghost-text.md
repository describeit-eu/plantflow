# ADR-0015: Explanation Ghost Text in /editor

## Status

Accepted; implemented — the pure formatting module (`ui/app/lib/ghostText.ts`,
ticket #121), the end-of-line ghost widgets replacing the line Explanation
Hover (`ui/app/lib/editorNavigation.ts`, `SourceEditor.vue`, `editor.vue`,
ticket #122), and the glossary/AGENTS prose (ticket #123), all spec #120.
Amended in place after implementation review: the original fixed 60-character
cap was dropped in favour of responsive pane-width truncation (Decision
below), and the native-`title` reveal now applies only to truncated ghosts.

## Context

Spec #104 (served per-artifact via spec #111) gives PlantUML's line-by-line
explanation of the diagram as an array of entries with an optional 1-based
`lineNumber`. In `/editor` (spec #81, ADR-0013) the only way to read an
explanation was the **Explanation Hover**: a CodeMirror `hoverTooltip` popping
on any hover over a source line. Explanations were therefore invisible at a
glance, unreachable on touch devices, and long texts were only readable inside
a hover popup.

## Decision

- The line-wide hover tooltip is **replaced** by **Explanation Ghost Text**: a
  muted, non-editable end-of-line CodeMirror widget decoration on every
  explained line, visually mimicking an inline `//` comment (GitLens blame
  style). The ghost shows `"// "` plus the line's explanation entries joined
  with `" · "`.
- The ghost shows the **full** joined explanation — there is no fixed character
  cap. Instead the visible ghost is **truncated responsively to the editor
  pane width**: per line, the available width is pane width minus the source
  line width minus a 1ch margin (measured via canvas char width against the
  editor font, refit on every pane resize through a `ResizeObserver`). When
  the ghost does not fit, it is hard-cut with a single `"…"` ellipsis; when
  there is no room at all, no widget is rendered. Line + ghost therefore
  never exceed the pane, so the ghost never forces horizontal scrolling — the
  editor's horizontal scrollbar appears only when an actual source line is
  wider than the pane. No word-boundary cutting.
- Hovering the ghost itself reveals the full untruncated text through a
  **native `title` attribute** on the widget DOM, set **only when the
  visible ghost is truncated**; hovering anywhere else on the line shows
  nothing. The full text also remains available without hover in the
  Explanation Preview tab.
- Ghost decorations **clear on every document edit** and rebuild only when a
  fresh explanation map arrives, so a ghost never attaches to the wrong line
  while typing.
- Widget decorations are inherently non-editable and excluded from selection
  and copy. The fitted widget adds no horizontal scroll width by construction
  (line + ghost ≤ pane width).
- Styling: muted green `#344b3f`, non-italic, the editor's monospace font,
  1ch left margin; on hover the ghost brightens toward the normal text color
  and the cursor becomes a pointer.

## Alternatives Considered

- **Keep the line-wide hover tooltip**: rejected — explanations invisible at a
  glance, unreachable on touch, long texts only readable in a popup.
- **Fixed character cap (the spec's original 60-char cap)**: rejected — it
  clips ghosts even on wide panes where the full text would fit, and the
  number is arbitrary. Viewport-relative truncation (chosen) always shows
  as much as fits. Word-boundary cutting is rejected — ragged cuts, and a
  hard cut plus ellipsis is predictable and testable.
- **Pinning the ghost at the visible right edge on over-long lines**: rejected
  — the ghost sits at the true end of the line (off-screen until scrolled),
  matching GitLens blame placement and keeping placement predictable.
- **Custom CodeMirror tooltip on ghost hover instead of native `title`**:
  rejected — the native `title` is simpler, accessible, and triggers only on
  the ghost element itself; a custom tooltip would re-introduce the hover
  machinery that was removed.

## Consequences

- The pure formatting rules (prefix, join, skip rules) and the width fit
  (`fitGhostText`) live in the framework-free `app/lib/ghostText.ts` and are
  covered by Vitest; the CodeMirror glue (StateField/StateEffect, widget,
  pane measurement, clear-on-edit) lives in `app/lib/editorNavigation.ts`
  and is covered by EditorView-level jsdom specs.
- `Explanation Hover` is redefined in the ui glossary as the ghost-hover
  full-text reveal; the old line-wide hover surface no longer exists.
