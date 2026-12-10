# Rest API: the Render Server

The Render Server library of the `restapi` subproject
(`eu.describeit.plantflow.restapi`, moved from the CLI's
`eu.describeit.plantflow.cli.server`), started by the CLI's `plantflow serve`
subcommand and rendering diagrams to SVG for the web UI over HTTP.

## Language

**Render Server**:
The long-running `plantflow serve` process behind the per-artifact endpoints of the OpenAPI contract (`docs/api/openapi.yaml`, served by the server itself at `/api/openapi.yaml` with schemas under `/api/schemas/` and a Swagger UI at `/api/docs/`; ADR-0013 as amended, spec #111): `POST /api/diagram/render` returns the blind PlantUML render of the posted source as an SVG envelope (the Diagram Preview artifact), `POST /api/petrinet/render` returns the compiled Petri net rendered to SVG (the Petri Net Preview artifact), and `POST /api/diagram/explain` returns the **Explanation** array (defined in the [CLI glossary](../cli/GLOSSARY.md)). The former bundled `POST /api/render` is removed and answers 404.
_Avoid_: Render service, PlantUML server, backend
