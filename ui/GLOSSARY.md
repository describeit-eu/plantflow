# UI: PlantFlow Web UI

The PlantFlow web UI, where users edit an Activity Diagram's PlantUML source next to its rendered preview.

## Language

**Diagram Preview**:
The rendered SVG picture of the Activity Diagram currently being edited: the `plantuml` tab (default) of the `/editor` preview pane, fed by the `plantuml` envelope of the dual-envelope `POST /api/render` response (spec #97).
_Avoid_: Diagram image, render, viewer

**Petri Net Preview**:
The rendered SVG picture of the compiled Petri net of the Activity Diagram currently being edited: the `petrinet` tab of the `/editor` preview pane, fed by the `petrinet` envelope of the dual-envelope `POST /api/render` response (spec #97). Distinct from the Diagram Preview, which shows the blind PlantUML render of the raw source.
_Avoid_: Net preview, graph view, compiled diagram

**Preview Label**:
One piece of visible text in the Diagram Preview, corresponding to a single SVG text fragment; a long or hyperlinked label may appear as several Preview Labels.
_Avoid_: Link, synthetic link, hotspot, link data

**Hyperlink**:
An explicit `[[…]]` target written in the diagram source and shown as a clickable Preview Label. Clicking one never navigates the editor page itself (the anchor click is always intercepted); an allowlisted target (`http:`, `https:`, `mailto:`) additionally opens in a new tab with `noopener,noreferrer`, while every other scheme and every relative target is never opened. In both cases Source Navigation runs on the href, selecting the target inside `[[…]]`. An allowlisted Hyperlink whose href does not occur in the current document is not clickable (the spec #81 story 18 gate applies to every Preview Label action) and is therefore not opened — opening and Source Navigation only happen for clickable labels.
_Avoid_: Link, real link, URL link

**Source Navigation**:
Selecting, scrolling to and highlighting the source text that matches a clicked Preview Label in the editor. Matching is a raw, case-sensitive substring search in the current document; repeated clicks on the same Preview Label cycle through all occurrences and wrap, and the cycle resets on a different label or any edit. The highlight mark is cleared by the next Source Navigation or any edit.
_Avoid_: Go to source, jump to definition, preview linking
