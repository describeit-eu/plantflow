# Code Review: ticket #109 — ADR-0013 amendment, glossaries, AGENTS.md for the triple-property contract

Review of commit `f08ef58` (`docs: ADR-0013 amendment, glossaries, AGENTS.md for the
triple-property contract (spec #104, ticket #109)`) against
`spec/104-triple-property-explanation` (20449d7). Diff: 5 docs files only (+82/−20):
`docs/adr/0013-…render-server.md`, `cli/GLOSSARY.md`, `ui/GLOSSARY.md`, `cli/AGENTS.md`,
`ui/AGENTS.md`. No code or spec changes.

## Standards

- No hard violations. ADR-0013 is amended in place (no new ADR number — one global sequence,
  per docs/agents/domain.md), with a new "Amendment (spec #104, tickets #105–#109)" subsection
  next to the spec #97 one and matching Status/Consequences updates, matching the #97/#102
  amendment precedent. The amendment quotes the extended dual-envelope paragraph ("The
  response body carries the keys `plantuml` and `petrinet` …") as required.
- Glossary entries follow the repo format (definition + `_Avoid_:` line, alphabetical):
  cli gains **Explanation** (before Firing Trace) and its **Render Server** entry now names
  the third property; ui gains **Explanation Preview** (between Diagram Preview and Petri
  Net Preview) and the two SVG-preview entries now say triple-property response.
- AGENTS.md contract paragraphs updated in both contexts: cli describes the `POST /api/render`
  triple-property contract and the `render --json` triple-property document (explanation
  shape, `[]`-on-throw, exit codes unchanged, text mode without explanation); ui describes
  the three-tab preview pane and the optional-key parsing. All claims verified against the
  landed code (`RenderHandler`, `RenderCommand`, `PlantUmlExplainer`, `dualEnvelope.ts`,
  `editor.vue`).
- Docs-only diff confirmed (`git diff --stat`: 5 markdown files, no code).

## Spec

Checked against ticket #109's acceptance criteria:

- ADR-0013's `/api/render` amendment extended: 200/422/500 bodies
  `{"plantuml": E, "petrinet": E, "explanation": [...]}`; element shape input/explain/
  lineNumber (1-based, omitted when no location); error entries stay in the array; `[]` only
  when the explain step throws; 400/405/413 stay flat; explanation runs on the raw source
  with its own PlantUML parse under the enforced SANDBOX profile; additive/non-breaking for
  tolerant clients; the extended dual-envelope paragraph is quoted; the accepted added
  sequential cost of the explain step is recorded in Consequences (three sequential steps,
  parallelizing out of scope) — all met.
- cli glossary gains the **Explanation** term in the Render Server context; ui glossary
  gains the **Explanation Preview** tab term — met.
- cli/AGENTS.md and ui/AGENTS.md contract paragraphs updated to the triple-property response
  and the third tab — met.
- Docs-only diff, no code or spec changes — met.
