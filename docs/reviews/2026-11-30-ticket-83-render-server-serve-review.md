# Code Review: ticket #83 — `plantflow serve` Render Server

Review of commit `4a5ab11` (`feat(cli): add plantflow serve render server`) against
`feature/81-diagram-preview-source-navigation` (831ebdb). Diff: 13 files changed, +857/−9
(`README.md`, root + `cli` build files, 5 new main classes + 3 new spec classes in `cli`).

## Standards

- Hard violation (deferred by design): PlantUML `SANDBOX` security profile is not forced in
  this commit. `cli/AGENTS.md` and ADR-0013 describe the end state, but ticket #83 explicitly
  defers the safety limits ("forced `SANDBOX` profile, 1 MB body limit, loopback-only default
  bind") to follow-up ticket #84, which is blocked by this ticket and lands in the same
  integration branch. Resolution: accepted for #83; #84 must close it.
- Compliant with the other documented constraints: MIT artifact `plantuml-mit` in `cli` only
  (version in root `extra`), localhost default (`DEFAULT_HOST = '127.0.0.1'`), render-only
  (no parser validation), "Render Server" glossary term used consistently, JDK HTTP server.
- Baseline smells (judgement calls):
  1. **Duplicated Code** — `ServeCommand.optionValue` is a verbatim copy of
     `RunOptionsParser.optionValue`; extract one shared helper.
  2. **Duplicated Code / Repeated Switches** — the "serve takes no file argument" special case
     lives in both `CliDefinition.fileArgOf` and `PlantFlowCli.expectedPositionals`; one shared
     predicate (e.g. `takesFileArg(cmd)`) kills both.
  3. **Middle Man** — `RenderServerSpec.postJson` purely delegates to `postRaw` (test-only).
  4. **Broad catch** — `RenderHandler.renderOutcome` catches `Exception` → 500 with
     `@SuppressWarnings(['CatchException','IllegalCatch'])`; deliberate, but works around the
     strict CodeNarc ruleset rather than satisfying it.
- Tooling-enforced items (naming, size, complexity, imports, unused code) are covered by the
  active CodeNarc rulesets and were skipped.

## Spec

Checked against ticket #83's acceptance criteria and parent spec #81 ("Render Server (cli)",
"Testing Decisions"), ADR-0013:

- All eight implementable ACs are met: serve starts/prints address/honours `--host`/`--port`;
  `--help` lists `serve`; option-applicability errors (exit 2) in both directions; 200/422/400/405
  contract with in-process Spock specs on an ephemeral port; `plantuml-mit:1.2026.10` in `cli`
  only; README documents `serve`; no `ui`/`core` changes.
- No scope creep: no SANDBOX/413/1 MB/`!include` handling leaked from #84; the only additions
  beyond the status table are `--port 0` (needed by the forked-JVM spec) and a `500` for
  internal render failure — both defensible.
- 422 never leaks PlantUML's error image: `PlantUmlRenderer` detects `PSystemError` before
  rendering and the spec asserts no `<svg` in the 422 body. Error line is 1-based via
  `ErrorUml.getPosition()` or `null`. Defaults `127.0.0.1:8080` match stories 26/28.
- Doc nitpick: README claims Ctrl+C "exits 0"; a SIGINT-killed JVM usually reports 130.
- Open: the ninth AC (CodeNarc/JaCoCo/Pitest gates) is verified by the build, not the diff —
  the implementing run reports all gates green.

## Summary

- Standards: 1 hard finding (deferred to #84 by ticket scope) + 4 judgement-call smells.
- Spec: no missing ACs, no scope creep, no incorrect behaviour; 1 doc nitpick.
- Worst issue per axis — Standards: SANDBOX not yet forced (owned by #84). Spec: none blocking.
