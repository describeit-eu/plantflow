# CLI: plantflow Command-Line Application

The `plantflow` command-line application that validates, inspects, and runs Activity Diagrams with the core engine and renders diagrams to SVG (`render`). Its `serve` subcommand starts the Render Server, which lives in the [restapi subproject](../restapi/GLOSSARY.md).

## Language

**Explanation**:
The bare JSON array returned by `POST /api/diagram/explain` and carried as the `explanation` property of the `render --json` document (spec #104, spec #111): PlantUML's own line-by-line explanation of the raw source, produced by `DiagramExplainer` under the enforced SANDBOX profile, each element `{"input": [...], "explain": "...", "lineNumber": <1-based, omitted when no location>}`. Distinct from the **Render Server** (restapi subproject), which serves it over HTTP at `POST /api/diagram/explain`.
_Avoid_: Diagram description, parse notes, annotation

**Firing Trace**:
The ordered record of every Firing in one `run --trace` execution, each naming the fired Transition with the Tokens it consumed and produced.
_Avoid_: Execution log, run history, step log
