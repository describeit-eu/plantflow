# Glossary Map

## Contexts

- [Core](./core/GLOSSARY.md): the Coloured Petri Net workflow engine compiled from Activity Diagrams, including the `eu.describeit.plantflow.render` package that renders diagrams and Petri nets to SVG
- [CLI](./cli/GLOSSARY.md): the `plantflow` command-line application, whose `serve` subcommand starts the Render Server
- [Rest API](./restapi/GLOSSARY.md): the Render Server (`eu.describeit.plantflow.restapi`) serving rendered diagrams to the UI over HTTP
- [UI](./ui/GLOSSARY.md): the web UI for editing an Activity Diagram beside its Diagram Preview

## Relationships

- **CLI → Core**: the CLI parses, validates, and runs Activity Diagrams through the core engine and renders them through the core render package, and reports Firings as a Firing Trace
- **CLI → Rest API**: the `plantflow serve` subcommand starts the Render Server from the restapi subproject
- **UI → Rest API**: the UI obtains the Diagram Preview SVG from the Render Server over HTTP (via the CLI's `plantflow serve`); it never depends on the core engine directly
- **Shared language**: Activity Diagram is defined in Core and used unchanged by CLI and UI

## Decisions

System-wide ADRs live in `docs/adr/`; context-specific ADRs live in `<subproject>/docs/adr/`. Numbering is one global sequence across all ADR folders.
