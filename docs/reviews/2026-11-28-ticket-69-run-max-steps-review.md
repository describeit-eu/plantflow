# Code review: ticket #69 — `242414e` (run --max-steps prints Marking on limit)

Fixed point: `spec/63-plantflow-cli` (merge-base). Diff: 1 commit (RunCommand + RunSpec).
Spec source: issue #63 story 26 + issue #69, ADR-0011, MarkingMarshallerSpec.

## Standards

Hard violations: **none** (CodeNarc size/param/complexity limits respected; "Marking" glossary term used; Marking JSON shape intentional via Jackson annotations).
Judgement calls: (1) `reportStepLimit` takes `PlantFlow` but only uses `flow.petriNet.marking` — could take `Marking` directly (low value); (2) cosmetic text-indentation echo of printTextResult. No action required.

## Spec

- (a) All ACs covered via `PlantFlowCli.execute`: Infinite Loop + small `--max-steps` → exit 1 with current Marking in text (`Current Marking:` section) and `--json` (`{error, maxSteps, marking}`, shape matches MarkingMarshallerSpec); default 10 000 proven (exit 1 at exactly 10000 + constant asserted); normal diagrams within limit exit 0; invalid values (`abc`,`0`,`-3`,`1.5`,``) → exit 2; `validate`/`inspect --max-steps` → exit 2; enforcement in CLI step-loop, `runUntilEnd` untouched; no off-by-one at the boundary.
- (b) Scope creep: none.
- (c) **Real defect**: `RunOptionsParser.groovy:25` validates `--max-steps` with regex `/\d{1,9}/`, so a valid positive integer like `1000000000` is wrongly rejected with exit 2. Spec #63: "Users with long-running nets can raise it." → accept any positive long.

## Summary

Standards: 0 hard, 2 cosmetic notes. Spec: all ACs met, 1 real defect (max-steps digit cap).
