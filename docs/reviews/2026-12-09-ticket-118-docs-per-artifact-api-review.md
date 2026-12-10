# Code Review: ticket #118 — docs amended for the per-artifact Render Server API

Review of commit `aa4ce5f` on `ticket/118-docs-per-artifact-api`. Diff: ADR-0013
amendment, `cli/GLOSSARY.md`, `ui/GLOSSARY.md`, `cli/AGENTS.md`, `ui/AGENTS.md`,
`README.md`, and the `:ui:smokeTest` task description in `ui/build.gradle.kts`.

## Standards

- Repo convention followed: ADR-0013 is amended in place; the spec #97/#104
  amendments remain as history and the new spec #111 amendment sits between them
  and "Considered Options".
- The no-comments lint scope (ui `app/`, `server/`, `test/`, configs) is untouched —
  only `ui/build.gradle.kts` prose changed, which is out of the lint scope.

## Spec

Checked against ticket #118's acceptance criteria:

- ADR-0013's current state (Status + the new amendment) describes the three POST
  endpoints, the GET routes (`/api/openapi.yaml`, `/api/schemas/{name}.schema.json`,
  `/api/docs/`), the `/api/render` removal, and the `render --json` re-key; the old
  triple-property contract survives only inside the earlier amendment sections.
- Glossary entries use the new endpoint paths and the `diagram` tab id.
- "Checked against the running server": booted `plantflow serve` from this branch —
  `/api/openapi.yaml` 200 `application/yaml`, `/api/schemas/SvgEnvelope.schema.json`
  200 `application/schema+json`, `/api/docs/` 200 `text/html`, `POST /api/render`
  404 — matching the amended docs.
- `grep api/render` outside `docs/reviews/` (historical review records) now finds
  only removal notes ("answers 404") and ADR amendment history.
