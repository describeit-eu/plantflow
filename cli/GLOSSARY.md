# CLI: plantflow Command-Line Application

The `plantflow` command-line application that validates, inspects, and runs Activity Diagrams with the core engine, and serves rendered diagrams to the web UI.

## Language

**Firing Trace**:
The ordered record of every Firing in one `run --trace` execution, each naming the fired Transition with the Tokens it consumed and produced.
_Avoid_: Execution log, run history, step log

**Render Server**:
The long-running `plantflow serve` process that renders PlantUML source to SVG for the Diagram Preview.
_Avoid_: Render service, PlantUML server, backend
