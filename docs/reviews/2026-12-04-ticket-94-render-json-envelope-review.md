# Code Review: ticket #94 — `render --json` envelope mirroring `/api/render`

Review of commit `9810dbe` (`feat(cli): render --json envelope mirroring /api/render`) against
`spec/90-render-subcommand` (233a6bc). Diff: 6 files (+197/−61) — `RenderCommand.groovy`,
`CliSpecSupport.groovy`, the three render specs, `cli/AGENTS.md`.

## Standards

- No hard violations. Matches the updated `cli/AGENTS.md` render contract; ADR-0013 untouched
  (render-only, SANDBOX, no PlantUML in core, MIT artifact only); payload keys
  (`svg`/`error`/`line`/`message`) deliberately reuse `RenderHandler`'s key constants and the
  same `RenderOutcome` mapping — no ADR conflict; both new `CliOutput.emit` call sites comply
  with its one-document-per-invocation contract (JSON → stdout, text fallback → stderr);
  new `KEY_*` constants avoid `DuplicateStringLiteral`; CodeNarc-clean.
- Baseline smells (judgement calls, acceptable as-is, consistent with repo patterns):
  1. **Duplicated Code** — the four payload-key constants also exist privately in
     `RenderHandler`; per-class key constants are the established pattern (`CliOutput.ERR_KEY`).
  2. **Duplicated Code (tests)** — the two new `CliSpecSupport` JSON helpers share a
     parse-stdout preamble; matches the file's one-helper-per-assertion style.
  3. **Data Clumps** — `reportRenderError(cli, line, message)` carries the pair, but that is
     `RenderOutcome`'s own shape; pre-existing signature.

## Spec

Checked against ticket #94's ACs, spec #90 (user stories 9/10, Implementation Decisions), and
`RenderHandler.groovy`:

- All ACs met: both kinds support `--json` and text mode; success payload exactly
  `{"svg": …}`; render-failure payload exactly `{"error": {"line": <1-based|null>, "message": …}}`
  (key-set equality asserted; `"line": null` covered); exit codes 0/1/2 unchanged; text mode
  unchanged (SVG stdout, errors stderr, empty stderr in json mode); specs via the
  `PlantFlowCli.execute` seam for plantuml success+failure and petrinet success in both modes.
- Notes (documented, not defects):
  1. Pretty-print differs from the server: `/api/render` bodies are compact
     (`Marshaller.toJson(payload)`), the CLI emits pretty-printed per the ticket/spec wording
     ("one pretty-printed JSON document") — mirroring holds at key/value level, not byte level.
  2. The petrinet render-failure `{"error": {line, message}}` shape is asserted at the
     `RenderCommand` stub seam, not via `PlantFlowCli.execute`: generated petrinet source is
     always valid PlantUML, so a render failure is not triggerable end-to-end through `execute`.
     The plantuml kind covers the execute-seam failure shape.
  3. Two `error` value shapes coexist in `--json` mode by design: shared file/validation reports
     stay `{"error": "<string>"}` (spec stories 12/13), render failures are
     `{"error": {"line", "message"}}`; a consumer discriminates by value type. Pinned by specs.
- Scope creep: none — `serve`/RenderHandler/`ui` untouched per spec #90 Out of Scope.

## Verdict

Standards: pass (no hard violations). Spec: pass (all #94 ACs met; three documented notes).
Worst per axis: Standards — payload-key duplication with RenderHandler (accepted pattern);
Spec — petrinet render-failure only reachable at the stub seam (documented, inherent).

## Resolution (2026-12-05)

Each documented note was re-verified against the code at `def56e5`; all three are
non-actionable, so no code change was made.

1. **Payload-key duplication with `RenderHandler` — accepted, no change.**
   `RenderCommand` keeps its own private `KEY_SVG`/`KEY_ERROR`/`KEY_LINE`/`KEY_MESSAGE`
   (`RenderCommand.groovy:49-52`), exactly as `RenderHandler` keeps its own
   (`RenderHandler.groovy:36-39`) and `CliOutput` keeps `ERR_KEY` (`CliOutput.groovy:23`):
   per-class key constants are the established repo pattern, and sharing them across the
   CLI/server packages would create a new coupling the packages currently avoid.
2. **Pretty-print vs compact server bodies — spec-conformant, no change.** Ticket #94
   mandates "one pretty-printed JSON document", and `CliOutput.emit` honors that with
   `Marshaller.toJson(payload, true)` (`CliOutput.groovy:41`, pretty printer in
   `Marshaller.toJson`). The Render Server's compact bodies (`Marshaller.toJson(payload)`
   in `RenderHandler.respond`) differ at byte level only; the `/api/render` mirroring
   holds at the key/value contract level, which is what the ticket specifies.
3. **Petrinet render-failure shape pinned at the `RenderCommand` stub seam — confirmed,
   no new test needed.** `RenderCommandSpec` ("the petrinet kind reports a render-outcome
   error as the `{"error": {"line": …, "message": …}}` envelope in --json mode") asserts
   the exact payload `[error: [line: 12, message: 'Syntax Error?']]` in both modes via a
   stubbed `PetriNetRenderer` returning `RenderOutcome.error(12, 'Syntax Error?')`.
   Through the `PlantFlowCli.execute` seam a petrinet render failure is not triggerable:
   `PetriNetSourceGenerator.generate` always emits a well-formed `@startuml`/`@enduml`
   block whose labels are escaped (`escapeLabel` escapes `\` and `"`), so the generated
   source is always valid PlantUML; `PlantFlowCliRenderPetrinetSpec` therefore covers only
   success (both modes) plus the validation/unreadable-file reports. The execute-seam
   failure shape is covered by the plantuml kind in `PlantFlowCliRenderSpec` (syntax
   error → line 3, missing `@startuml` → `line: null`, both modes). The shape is pinned
   wherever it is reachable.
