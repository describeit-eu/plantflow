# CLI: plantflow Command-Line Application

The `plantflow` command-line application that validates, inspects, and runs Activity Diagrams with the core engine, renders diagrams to SVG (`render`), and serves rendered diagrams to the web UI.

## Language

**Firing Trace**:
The ordered record of every Firing in one `run --trace` execution, each naming the fired Transition with the Tokens it consumed and produced.
_Avoid_: Execution log, run history, step log

**Petri Net Renderer**:
The `cli` component that renders a compiled Petri net (`PetriNetStructure`) as an SVG: `PetriNetSourceGenerator` generates the net's PlantUML source and `PetriNetRenderer` renders that text through the PlantUML renderer. Distinct from the **Render Server**, which renders raw PlantUML source over HTTP.
_Avoid_: Net visualizer, graph renderer

**Render Server**:
The long-running `plantflow serve` process that renders PlantUML source to SVG for the Diagram Preview.
_Avoid_: Render service, PlantUML server, backend
