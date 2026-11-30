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
An explicit `[[…]]` target written in the diagram source and shown as a clickable Preview Label.
_Avoid_: Link, real link, URL link

**Source Navigation**:
Selecting and highlighting the source text that matches a clicked Preview Label in the editor.
_Avoid_: Go to source, jump to definition, preview linking
