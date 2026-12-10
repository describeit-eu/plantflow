# CLI: plantflow Command-Line Application

The `plantflow` command-line application that validates, inspects, and runs Activity Diagrams with the core engine, renders diagrams to SVG (`render`), and serves rendered diagrams to the web UI.

## Language

**Explanation**:
The bare JSON array returned by `POST /api/diagram/explain` and carried as the `explanation` property of the `render --json` document (spec #104, spec #111): PlantUML's own line-by-line explanation of the raw source, produced by `DiagramExplainer` under the enforced SANDBOX profile, each element `{"input": [...], "explain": "...", "lineNumber": <1-based, omitted when no location>}`. Distinct from the **Render Server** itself, which produces it over HTTP.
_Avoid_: Diagram description, parse notes, annotation

**Firing Trace**:
The ordered record of every Firing in one `run --trace` execution, each naming the fired Transition with the Tokens it consumed and produced.
_Avoid_: Execution log, run history, step log

**Petri Net Renderer**:
The `cli` component that renders a compiled Petri net (`PetriNetStructure`) as an SVG: `PetriNetSourceGenerator` generates the net's PlantUML source and `PetriNetRenderer` renders that text through the PlantUML renderer. Distinct from the **Render Server**, which renders raw PlantUML source over HTTP.
_Avoid_: Net visualizer, graph renderer

**Render Server**:
The long-running `plantflow serve` process behind the per-artifact endpoints of the OpenAPI contract (`docs/api/openapi.yaml`, served by the server itself at `/api/openapi.yaml` with schemas under `/api/schemas/` and a Swagger UI at `/api/docs/`; ADR-0013 as amended, spec #111): `POST /api/diagram/render` returns the blind PlantUML render of the posted source as an SVG envelope (the Diagram Preview artifact), `POST /api/petrinet/render` returns the compiled Petri net rendered to SVG (the Petri Net Preview artifact), and `POST /api/diagram/explain` returns the **Explanation** array. The former bundled `POST /api/render` is removed and answers 404.
_Avoid_: Render service, PlantUML server, backend
