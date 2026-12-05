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
