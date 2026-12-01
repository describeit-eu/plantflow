# UI: PlantFlow Web UI

The PlantFlow web UI, where users edit an Activity Diagram's PlantUML source next to its rendered preview.

## Language

**Diagram Preview**:
The rendered SVG picture of the Activity Diagram currently being edited.
_Avoid_: Diagram image, render, viewer

**Preview Label**:
One piece of visible text in the Diagram Preview, corresponding to a single SVG text fragment; a long or hyperlinked label may appear as several Preview Labels.
_Avoid_: Link, synthetic link, hotspot, link data

**Hyperlink**:
An explicit `[[…]]` target written in the diagram source and shown as a clickable Preview Label. Only `http:`, `https:` and `mailto:` targets are on the allowlist — every other scheme and every relative target is never opened — while Source Navigation still runs on the href. (Opening allowlisted targets is ticket #87.)
_Avoid_: Link, real link, URL link

**Source Navigation**:
Selecting, scrolling to and highlighting the source text that matches a clicked Preview Label in the editor. Matching is a raw, case-sensitive substring search in the current document; repeated clicks on the same Preview Label cycle through all occurrences and wrap, and the cycle resets on a different label or any edit. The highlight mark is cleared by the next Source Navigation or any edit.
_Avoid_: Go to source, jump to definition, preview linking
