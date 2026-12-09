# UI: PlantFlow Web UI

The PlantFlow web UI, where users edit an Activity Diagram's PlantUML source next to its rendered preview.

## Language

**Diagram Preview**:
The `plantuml` tab (default) of the `/editor` preview pane: the blind PlantUML render of the Activity Diagram currently being edited, fed by the `plantuml` envelope of the triple-property `POST /api/render` response (spec #97, spec #104).
_Avoid_: Diagram image, render, viewer

**Explanation Hover**:
The tooltip shown when hovering a line of the source editor in `/editor`: the `explain` text of the `explanation` array entry whose 1-based `lineNumber` matches the hovered line (several entries on one line are joined newline-separated); lines without an entry show no tooltip. Fed by the same single debounced `POST /api/render` response as the Explanation Preview.
_Avoid_: Tooltip, hover popup, line annotation

**Explanation Preview**:
The `explanation` tab ("Explanation") of the `/editor` preview pane: PlantUML's line-by-line explanation of the Activity Diagram currently being edited, fed by the `explanation` array of the triple-property `POST /api/render` response (spec #104) — each entry's input line(s), explanation text and 1-based line number when present, error entries shown as error text. The key is optional: against an older Render Server that does not send it, the tab renders an empty state and the other tabs keep working. Distinct from the Diagram Preview and Petri Net Preview, which show rendered SVGs.
_Avoid_: Parse output, diagram notes, tooltip

**Petri Net Preview**:
The `petrinet` tab of the `/editor` preview pane: the compiled Petri net of the Activity Diagram currently being edited, fed by the `petrinet` envelope of the triple-property `POST /api/render` response (spec #97, spec #104). Distinct from the Diagram Preview, which shows the raw source's render.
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
