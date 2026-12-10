# Code Review: ticket #116 — render --json re-keyed to diagram / petrinet / explanation

Review of commit `bbfc2aa` on `ticket/116-render-json-rekey`. Diff: a pure rename
across 6 files — `RenderEnvelope.KEY_PLANTUML` (`'plantuml'`) becomes
`RenderEnvelope.KEY_DIAGRAM` (`'diagram'`) in `RenderCommand.runDualJson`, with the
key constants' doc comments and the spec/support references updated to match.

## Standards

- The key lives in exactly one place (`RenderEnvelope`), so the rename is total:
  `grep KEY_PLANTUML` is empty afterwards; every spec asserts through the constant,
  so the tests now pin `{"diagram": …, "petrinet": …, "explanation": […]}`.
- `--kind plantuml` (the CLI option value, `RenderCommand.KIND_PLANTUML`) is
  deliberately untouched — the ticket re-keys only the JSON document, not the
  command-line vocabulary; text mode and exit codes are unchanged.
- CodeNarc clean, `./gradlew :cli:build --rerun-tasks` green (tests + CodeNarc).

## Spec

Checked against ticket #116's acceptance criteria:

- `--json` stdout has the keys `diagram`, `petrinet`, `explanation` (asserted via
  `doc.keySet() == [KEY_DIAGRAM, KEY_PETRINET, KEY_EXPLANATION]` in
  `RenderCommandSpec`/`CliSpecSupport`) and no `plantuml` key anywhere.
- Exit codes and text mode unchanged: no behavioral code changed, only the payload
  key; the existing exit-code specs pass unmodified.
- `./gradlew :cli:build` green.
