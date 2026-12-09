# CLI: plantflow Command-Line Application

The `plantflow` command-line application that validates, inspects, and runs Activity Diagrams with the core engine, renders diagrams to SVG (`render`), and serves rendered diagrams to the web UI.

## Language

**Explanation**:
The `explanation` array of the triple-property `POST /api/render` response and `render --json` document (spec #104): PlantUML's own line-by-line explanation of the raw source, produced by `DiagramExplainer` under the enforced SANDBOX profile, each element `{"input": [...], "explain": "...", "lineNumber": <1-based, omitted when no location>}`. It accompanies the artifact envelopes as the third top-level property; distinct from the **Render Server** itself, which produces it over HTTP.
_Avoid_: Diagram description, parse notes, annotation

**Firing Trace**:
The ordered record of every Firing in one `run --trace` execution, each naming the fired Transition with the Tokens it consumed and produced.
_Avoid_: Execution log, run history, step log

**Petri Net Renderer**:
The `cli` component that renders a compiled Petri net (`PetriNetStructure`) as an SVG: `PetriNetSourceGenerator` generates the net's PlantUML source and `PetriNetRenderer` renders that text through the PlantUML renderer. Distinct from the **Render Server**, which renders raw PlantUML source over HTTP.
_Avoid_: Net visualizer, graph renderer

**Render Server**:
The long-running `plantflow serve` process behind `POST /api/render` (spec #97 dual-envelope contract, spec #104 triple-property contract, ADR-0013 as amended). It returns the blind PlantUML render of the posted source (`plantuml`, for the Diagram Preview) and the compiled Petri net rendered to SVG (`petrinet`, for the Petri Net Preview) as per-artifact envelopes in one response, plus the **Explanation** array (`explanation`) as the third top-level property.
_Avoid_: Render service, PlantUML server, backend
