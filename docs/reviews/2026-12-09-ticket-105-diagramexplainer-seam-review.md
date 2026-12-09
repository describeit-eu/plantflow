# Code Review: ticket #105 — DiagramExplainer seam in cli (SANDBOX-enforced explanation array, PicoMcp shape)

Review of commit `8f8b2e4` (`feat(cli): add SANDBOX-enforced DiagramExplainer seam for the
explanation array (spec #104, ticket #105)`) against `spec/104-triple-property-explanation`
(6a90307). Diff: 3 files (+222/−0): new `cli/.../render/PlantUmlExplainer.groovy`, new
`cli/.../render/PlantUmlExplainerSpec.groovy`, `KEY_EXPLANATION` constant in
`cli/.../render/RenderEnvelope.groovy`.

## Standards

- No hard violations. The new class follows the cli render-package conventions exactly:
  `@CompileStatic`, javadoc on class/constants/methods, a package-private constructor seam
  for spec stubbing (same pattern as `RenderHandler`/`RenderCommand`), an index loop instead
  of for-in where Groovy's null checks would be dead (same as `PlantUmlRenderer.render`), and
  the deliberate broad catch carries `@SuppressWarnings(['CatchException', 'IllegalCatch'])`
  with a justification comment, matching the existing render catches.
- `KEY_EXPLANATION = 'explanation'` sits next to `KEY_PLANTUML`/`KEY_PETRINET` in
  `RenderEnvelope` with a javadoc naming spec #104/ticket #105 — one shared contract mapping,
  as the ticket requires.
- Quality gates verified green in the ticket worktree: `./gradlew :cli:build :cli:pitest`
  (CodeNarc main+test, all `:cli` tests, JaCoCo, Pitest) exit 0.
- Judgement calls:
  1. Pitest reports 2 SURVIVED mutants on `PlantUmlExplainer.explain`, both "replaced return
     value with Collections.emptyList" at the two `return []` sites (null list, catch). These
     are equivalent mutants: `[]` is the specified contract value for both paths, so no test
     can distinguish them. 12/14 killed; not fixable without changing the contract.
  2. The element keys (`input`/`explain`/`lineNumber`) live on `PlantUmlExplainer` while the
     top-level `explanation` key lives on `RenderEnvelope`. Deliberate: `RenderEnvelope` owns
     the per-artifact envelope keys shared by server and CLI; the element shape is owned by
     the seam that produces it. Consistent with the ticket wording ("the 'explanation'
     response-key constant added to the shared per-artifact envelope-mapping class").

## Spec

Checked against ticket #105's acceptance criteria and spec #104 (settled decisions:
`DiagramExplainer.explain`, PicoMcp element shape, 1-based `position + 1`, omitted when no
location, `[]` only when explain throws, SANDBOX enforced):

- New injectable class in the cli render package: met — `PlantUmlExplainer` calls
  `PlantUmlRenderer.enforceSandboxProfile()` before every explain, maps each
  `net.sourceforge.plantuml.explain.Explanation` to a plain map `input`/`explain`/
  `lineNumber` (only when `location != null`, value `position + 1`), returns
  `List<Map<String, Object>>` for the Jackson marshaller. Verified against the pinned
  `plantuml-mit` 1.2026.10 API (`javap`): `DiagramExplainer.explain(String) throws
  IOException`, `Explanation.getInput/getExplain/getLocation`, `LineLocation.getPosition`.
- Broad catch around `explain()` incl. `IOException` → `[]`; Errors not caught: met, and
  pinned by three specs (throwing stub → `[]`, `AssertionError` stub → `thrown`, null list
  stub → `[]`).
- `explanation` key constant in the shared envelope-mapping class: met —
  `RenderEnvelope.KEY_EXPLANATION`.
- Spock spec covers happy-path mapping with lineNumber (real run shows lineNumbers
  [2,3,4,5] for the sequential fixture; the `start` entry pins `lineNumber == 2`, killing the
  `position + 1` mutation), error entry without `lineNumber` (`input == []`, message
  contains `@start`, key absent), throw → `[]`, and SANDBOX enforcement under a permissive
  active profile for both `!include` and `!includeurl` (no `SECRET_TEXT` leak, profile
  restored to SANDBOX). 8/8 green.
- CodeNarc / JaCoCo / Pitest / `./gradlew :cli:build` green: met (run above).
- No scope creep: no changes to the server, CLI, or UI (those are tickets #106–#108); text
  mode untouched.
