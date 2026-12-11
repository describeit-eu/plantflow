# UI: PlantFlow Web UI

The PlantFlow web UI, where users edit an Activity Diagram's PlantUML source next to its rendered preview.

## Language

**Diagram Preview**:
The `diagram` tab (default) of the `/editor` preview pane: the blind PlantUML render of the Activity Diagram currently being edited, fed by the `POST /api/diagram/render` response through the same-origin proxy (spec #111).
_Avoid_: Diagram image, render, viewer

**Explanation Ghost Text**:
The muted, non-editable end-of-line decoration shown on every explained line of the source editor in `/editor`: a `// ` prefix plus the `explain` text of the `explanation` array entry whose 1-based `lineNumber` matches the line (several entries on one line joined with ` · `, truncated with a `…` ellipsis when the ghost does not fit the editor pane width), styled like an inline comment in a muted green. It clears on every edit and reappears only with fresh explanation data. Fed by the `POST /api/diagram/explain` response of the same debounced edit as the Explanation Preview.
_Avoid_: Inline comment, ghost annotation, line decoration

**Explanation Hover**:
The full untruncated explanation revealed when hovering the Explanation Ghost Text on a source line in `/editor`: the browser-native `title` tooltip of the ghost widget, showing the `explain` texts of the matching `explanation` entries joined newline-separated; hovering anywhere else on the line shows nothing.
_Avoid_: Line tooltip, hover popup, ghost tooltip

**Explanation Preview**:
The `explanation` tab ("Explanation") of the `/editor` preview pane: PlantUML's line-by-line explanation of the Activity Diagram currently being edited, fed by the bare JSON array of the `POST /api/diagram/explain` response (spec #104, spec #111) — each entry's input line(s), explanation text and 1-based line number when present, error entries shown as error text. Distinct from the Diagram Preview and Petri Net Preview, which show rendered SVGs.
_Avoid_: Parse output, diagram notes, tooltip

**Petri Net Preview**:
The `petrinet` tab of the `/editor` preview pane: the compiled Petri net of the Activity Diagram currently being edited, fed by the `POST /api/petrinet/render` response through the same-origin proxy (spec #111). Distinct from the Diagram Preview, which shows the raw source's render.
_Avoid_: Net preview, graph view, compiled diagram

**Preview Label**:
One piece of visible text in the active preview tab (Diagram Preview or Petri Net Preview), corresponding to a single SVG text fragment; a long or hyperlinked label may appear as several Preview Labels.
_Avoid_: Link, synthetic link, hotspot, link data

**Hyperlink**:
An explicit `[[…]]` target written in the diagram source and shown as a clickable Preview Label. Clicking one never navigates the editor page itself (the anchor click is always intercepted); an allowlisted target (`http:`, `https:`, `mailto:`) additionally opens in a new tab with `noopener,noreferrer`, while every other scheme and every relative target is never opened. In both cases Source Navigation runs on the href, selecting the target inside `[[…]]`. An allowlisted Hyperlink whose href does not occur in the current document is not clickable (the spec #81 story 18 gate applies to every Preview Label action) and is therefore not opened — opening and Source Navigation only happen for clickable labels.
_Avoid_: Link, real link, URL link

**Source Navigation**:
Selecting, scrolling to and highlighting the source text that matches a clicked Preview Label in the editor. Matching is a raw, case-sensitive substring search in the current document; repeated clicks on the same Preview Label cycle through all occurrences and wrap, and the cycle resets on a different label or any edit. The highlight mark is cleared by the next Source Navigation or any edit.
_Avoid_: Go to source, jump to definition, preview linking
