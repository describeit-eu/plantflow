# Code Review: ticket #107 — render --json triple-property mirror of /api/render

Review of commit `e9df369` (`feat(cli): render --json triple-property document with the
explanation array (spec #104, ticket #107)`) against `spec/104-triple-property-explanation`
(4b7ed74). Diff: 3 files (+158/−26): `RenderCommand.groovy`, `CliSpecSupport.groovy`,
`RenderCommandSpec.groovy`.

## Standards

- No hard violations. `RenderCommand` keeps its shape: new `PlantUmlExplainer` field, the
  existing 2-arg seam delegates with a real explainer (existing callers untouched), new 3-arg
  package-private seam for the specs — same pattern as the #106 handler/server seams. The
  broad catch in `explainSource` carries the standard
  `@SuppressWarnings(['CatchException', 'IllegalCatch'])` + justification.
- The `explanation` key rides the shared `RenderEnvelope.KEY_EXPLANATION` constant as the last
  payload entry; `CliSpecSupport`'s `assertJsonDualSuccess`/`assertJsonDualDocument` now assert
  the triple key set and the explanation array, so the end-to-end `PlantFlowCliRender*Spec`s
  re-verify the contract with the real explainer. New `dualExplanation(doc)` helper next to
  `dualSvg`/`dualError`. `./gradlew :cli:build :cli:pitest` green (full `:cli:test`, CodeNarc,
  JaCoCo, Pitest).
- Judgement calls:
  1. Pitest: 1 SURVIVED mutant on `RenderCommand.explainSource` ("return value → emptyList" at
     the catch's `return []`) — equivalent mutant, `[]` is the specified contract value for a
     throwing explain step. The NO_COVERAGE mutant is on the pre-existing untouched
     `renderPetrinetOutcome`. Not actionable.
  2. The literal-0 return in `runDualJson` (pre-existing Pitest guard) is preserved; the
     explanation is computed before the payload but the exit code still reads only the two
     outcome errors — verified by spec.

## Spec

Checked against ticket #107's acceptance criteria and spec #104:

- `--json` adds the `explanation` third property (after plantuml/petrinet) via the shared key
  constant and the #105 seam on the file's source: met — `runDualJson` computes
  `explainSource(source)` after the two render outcomes; spec pins key order
  `[plantuml, petrinet, explanation]` and `1 * explainer.explain(SEQUENTIAL_PUML)` (the raw
  file source, exactly once).
- Exit-code semantics unchanged: met — specs cover triple property on success (exit 0), on
  render failure (exit 1, per-artifact error, explanation present), on invalid diagram
  (exit 1, petrinet error `line: null`, explanation present via the real explainer), and
  explain-throw → `explanation: []` with exit still 0 from the two outcomes. Unknown `--kind`
  (exit 2) and unreadable file (shared report, exit 1) tests are unchanged and still green —
  both assert the non-triple `['error']` document, proving no explanation leaks there.
- Text mode unchanged with no explanation output: met — explicit spec asserts stdout is
  exactly the single-kind SVG; all pre-existing text-mode cases green.
- `./gradlew :cli:test` and `:cli:build` green: met (run above, incl. CodeNarc/JaCoCo/Pitest).
- No scope creep: no server/UI changes; `validate`/`inspect`/`run` untouched.
