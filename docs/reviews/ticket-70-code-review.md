# Code review: ticket #70 — `9695360` (run --trace firing output)

Fixed point: `spec/63-plantflow-cli` (merge-base). Diff: 1 commit (FiringTrace new, RunCommand, RunOptionsParser, spec).
Spec source: issue #63 stories 24–25 + issue #70, GLOSSARY Firing.

## Standards

Hard violations: **none** (CodeNarc strict ruleset green; size/param/complexity limits respected; glossary terms used; spec follows CliSpecSupport patterns). Marking-diff verified sound: identity-based (`is()`) token diff, `Marking.copy()` snapshot, `selectTransition` mirrors `step()`'s `enabled.get(0)`, fork/join multiset handling correct, fork activations cannot leak into the diff.

Judgement calls (no action required): null-sentinel `firings` list when `--trace` absent; `NONE = '(none)'` literal re-declared across FiringTrace/RunCommand.

## Spec

- (a) All ACs met via `PlantFlowCli.execute`: text trace in execution order with transition + consumed/produced; `--json --trace` adds `firings: [{transition, consumed, produced}]` in execution order (token-id chaining asserted); no firing output without `--trace` (exact `{endTokens, context}` shape); conditional yes/no and fork/join traces show the actually-taken path; `validate`/`inspect --trace` exit 2.
- (b) Scope creep: none; library API unchanged.
- (c) Wrong-looking: none. JSON token shape `{id, timestamp, payload}` matches story 22. Minor notes (not AC violations): trace prints before the result block in text mode; partial firings are discarded on step-limit/handler-failure paths (ACs don't require them there).

## Summary

Standards: 0 hard, 2 cosmetic notes. Spec: all ACs met, 0 defects.
