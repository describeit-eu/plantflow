# ADR-0015: Explanation Ghost Text in /editor

## Status

Accepted; implemented — the pure formatting module (`ui/app/lib/ghostText.ts`,
ticket #121), the end-of-line ghost widgets replacing the line Explanation
Hover (`ui/app/lib/editorNavigation.ts`, `SourceEditor.vue`, `editor.vue`,
ticket #122), and the glossary/AGENTS prose (ticket #123), all spec #120.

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
- The joined explanation text is **capped at a fixed 60 characters** (the
  `"// "` prefix not counted), hard-cut plus a single `"…"` ellipsis when
  longer, so a line never wraps and never forces horizontal scrolling. No
  viewport-dynamic truncation, no word-boundary cutting, no other cap.
- Hovering the ghost itself reveals the full untruncated text through a
  **native `title` attribute** on the widget DOM — the browser tooltip is the
  reveal, and it triggers only on the ghost. Hovering anywhere else on the
  line shows nothing. The full text also remains available without hover in
  the Explanation Preview tab.
- Ghost decorations **clear on every document edit** and rebuild only when a
  fresh explanation map arrives, so a ghost never attaches to the wrong line
  while typing.
- Widget decorations are inherently non-editable and excluded from selection
  and copy. The capped widget is verified empirically to never add horizontal
  scroll width (clipped via CSS as a guard).
- Styling: gutter green `#5f8a74`, non-italic, the editor's monospace font;
  on hover the ghost brightens toward the normal text color and the cursor
  becomes a pointer.

## Alternatives Considered

- **Keep the line-wide hover tooltip**: rejected — explanations invisible at a
  glance, unreachable on touch, long texts only readable in a popup.
- **Viewport-dynamic truncation / word-boundary cutting**: rejected — a fixed
  60-char cap is predictable, deterministic, and testable; dynamic caps
  would reflow the ghost on every resize and complicate the clear-on-edit
  rule.
- **Pinning the ghost at the visible right edge on over-long lines**: rejected
  — the ghost sits at the true end of the line (off-screen until scrolled),
  matching GitLens blame placement and keeping placement predictable.
- **Custom CodeMirror tooltip on ghost hover instead of native `title`**:
  rejected — the native `title` is simpler, accessible, and triggers only on
  the ghost element itself; a custom tooltip would re-introduce the hover
  machinery that was removed.

## Consequences

- The pure formatting rules (join, cap, prefix, skip rules) live in the
  framework-free `app/lib/ghostText.ts` and are covered by Vitest; the
  CodeMirror glue (StateField/StateEffect, widget, clear-on-edit) lives in
  `app/lib/editorNavigation.ts` and is covered by EditorView-level jsdom
  specs.
- `Explanation Hover` is redefined in the ui glossary as the ghost-hover
  full-text reveal; the old line-wide hover surface no longer exists.
