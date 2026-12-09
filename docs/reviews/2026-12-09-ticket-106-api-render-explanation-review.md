# Code Review: ticket #106 — Render Server /api/render triple-property contract

Review of commit `789dd89` (`feat(cli): /api/render triple-property contract — explanation
array on 200/422/500 (spec #104, ticket #106)`) against `spec/104-triple-property-explanation`
(0e1d994). Diff: 6 files (+234/−25): `RenderHandler.groovy`, `RenderServer.groovy`, and the
four server specs (`RenderServerSpecSupport`, `RenderHandlerSpec`, `RenderServerSpec`,
`RenderServerHardeningSpec`).

## Standards

- No hard violations. The handler keeps its existing shape: new `PlantUmlExplainer` field
  injected through an added package-private constructor (the 3-arg seam now delegates with a
  real explainer, so existing callers/specs are untouched); `RenderServer` gained the matching
  5-arg seam. The broad catch in `explainSource` carries the same
  `@SuppressWarnings(['CatchException', 'IllegalCatch'])` + justification pattern as the
  artifact catches.
- The `explanation` key is added via the shared `RenderEnvelope.KEY_EXPLANATION` constant as
  the last payload entry; Groovy map literals are insertion-ordered and Jackson preserves it,
  and the handler spec pins `keySet() == [plantuml, petrinet, explanation]`.
- Spec support updated in one place: `assertDualSuccessResponse`/`assertDualEnvelopeResponse`
  now also assert the `explanation` key is an array, `assertErrorResponse` asserts it is absent
  on 400/405/413 — so every pre-existing server/hardening/lifecycle spec re-verifies the new
  contract. `./gradlew :cli:build :cli:pitest` green (CodeNarc/JaCoCo/Pitest, 93 server+render
  tests).
- Judgement calls:
  1. Pitest: 1 SURVIVED mutant on `RenderHandler.explainSource` ("return value → emptyList" at
     the catch's `return []`) — an equivalent mutant: `[]` is the specified contract value for
     a throwing explain step. The 1 NO_COVERAGE mutant on `renderPetrinetArtifact` predates
     this change (untouched method). Not actionable.
  2. `explainSource` catches `Exception` even though `PlantUmlExplainer` already guarantees
     array-or-never-throw: the double guard is what makes "the explanation never influences
     the status code" hold even against a misbehaving seam, and the handler spec drives it
     with a throwing stub. Kept deliberately.

## Spec

Checked against ticket #106's acceptance criteria and spec #104 (triple property, last key,
raw source, independent parses, status from envelopes only, flat transport errors, SANDBOX on
the explain step, unchanged loopback/1 MiB):

- `explanation` added as the last key on every 200/422/500 response, computed via the #105
  seam from the raw request source, sequentially after the two artifact renders: met —
  `dualResponse` calls `explainSource(source)` after both artifact steps; handler spec pins
  key order and `1 * explainer.explain(SEQUENTIAL_PUML)` (raw source, exactly once).
- Status logic unchanged: met — the status branches below the payload are untouched;
  specs cover 200 + non-empty explanation, 422 (parser failure) + explanation present,
  500 (renderer throw) + explanation present, and explain-throw → `explanation: []` with the
  status still 200 from the envelopes.
- `[]` when the explain step throws; PlantUML error entries without `lineNumber` stay as
  array elements; parser failure (422) does not blank the explanation: met — handler-level
  stub tests plus an end-to-end `RenderServerSpec` case posting `hello world` (real explainer)
  asserting the error entry has `input == []`, an `@start` message and no `lineNumber` key.
- 400/405/413 stay flat without the key: met — `assertErrorResponse` now asserts the absence
  of `explanation` (exercised by the existing 400/405 specs and the hardening 413 spec), plus
  an explicit 405 test in `RenderHandlerSpec`.
- Constructor seam extended to inject the explainer (same pattern as renderer/petriNetRenderer/
  parser): met — 4-arg `RenderHandler` and 5-arg `RenderServer` seams, used by
  `startServer(..., explainer)` in the support base.
- Full matrix incl. SANDBOX on the explain step and unchanged loopback/1 MiB: met —
  hardening spec's sandbox cases now also assert the explanation array carries no leaked
  `SECRET_TEXT` and the profile is restored to SANDBOX; the 413 case injects a `Mock`
  explainer and asserts `0 * explainer.explain(_)` alongside the existing `0 *` render/parser
  checks; loopback-bind and lifecycle specs untouched and green.
- No scope creep: `ServeCommand`, the 2/3-arg constructors, and all pre-existing behavior are
  unchanged; text-mode CLI untouched (ticket #107's scope).
