# Code Review: ticket #112 — OpenAPI 3.0.4 contract and JSON schemas (docs/api)

Review of commit `5d016b9` (`docs(api): OpenAPI 3.0.4 contract + JSON Schema 2020-12 files
for the per-artifact Render Server API`) on `ticket/112-openapi-contract`. Diff: 7 new
files under `docs/api/` only (+368/−0). No code changes.

## Standards

- No hard violations. New `docs/api/` directory holds the canonical contract: one
  `openapi.yaml` plus one file per component under `schemas/`, matching the spec #111
  deliverables. All `$ref`s in the spec are relative (`./schemas/<Name>.schema.json`) and
  resolve to committed files (verified programmatically); the one internal schema-to-schema
  ref (`ErrorEnvelope` -> `ArtifactError.schema.json`) also resolves.
- `openapi: 3.0.4`, `info` title "PlantFlow Render API", version 1.0.0,
  `servers: [http://localhost:8080]` — all per ticket. The description records the
  deliberate 3.0.4-spec / 2020-12-schema dialect mismatch in its own paragraph.
- Every schema file declares `$schema: https://json-schema.org/draft/2020-12/schema`.

## Spec

Checked against ticket #112's acceptance criteria:

- `docs/api/openapi.yaml` parses as OpenAPI 3.0.4 (PyYAML round-trip) and documents all six
  routes: the three POSTs with 200/422/500 (explain: 200/500) plus shared 400/405/413, the
  two GET spec/schema routes with 200/404/405 as applicable, and `GET /api/docs/` — all
  verified against the parsed document, and all six components
  (RenderRequest, SvgEnvelope, ErrorEnvelope, ArtifactError, ExplanationEntry,
  ErrorResponse) are present under `components.schemas`.
- Every `docs/api/schemas/*.schema.json` is valid JSON with the 2020-12 dialect URI; every
  `$ref` in the spec resolves to one of them.
- The dialect-mismatch note is in `info.description`.
- No route, example, or description references `/api/render`; the description explicitly
  records it as hard-removed (404).

## Findings

None. One YAML quoting fix during authoring (an unquoted description containing
`` `line: null` `` broke parsing) — corrected before commit; the committed file parses
cleanly.
