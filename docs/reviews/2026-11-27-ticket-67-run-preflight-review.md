# Code review: ticket #67 — `36bacb2` (run subcommand + pre-flight label check)

Fixed point: `spec/63-plantflow-cli` (merge-base). Diff: `git diff spec/63-plantflow-cli...HEAD` (1 commit).
Spec source: issue #63 + issue #67, ADR-0006/0011/0012.

## Standards

Hard violations: **none** (CodeNarc rulesets, glossary vocabulary, ADR-0006 fail-fast respected; `runUntilEnd` untouched).

Judgement calls:
1. **Data Clumps** — `(boolean json, PrintStream out, PrintStream err)` threaded through all seven `report*` methods + `emit` in `RunCommand`. → bundle into one small output/Reporter type shared with the other commands.
2. **Duplicated Code** — `RunCommand.emit(...)` is a verbatim copy of `ValidateCommand.emit(...)`; `reportUnreadableFile` mirrors ValidateCommand's. → extract one shared CLI output helper (CliSpecSupport already shows the test-side pattern).
3. **Duplicated Code / drift risk** — `RunCommand.selectTransition` re-implements `PlantFlow.step()`'s enabled-transition selection. Spec #63 sanctions this ("the CLI chooses the Enabled Transition and fires it itself, mirroring step()'s selection") — keep, but the mirror must stay faithful.

## Spec

- (a) All seven #67 acceptance criteria covered via `PlantFlowCli.execute` (text+JSON success, all-missing-labels exit 1 with nothing fired, handler exception naming transition in both modes, conditional/fork-join/repeat-loop/switch). Core #63 decisions hold (step-loop, default seed token + empty context, pre-flight before any firing, `{endTokens, context}` JSON, errors as JSON, exit codes 0/1/2).
- (b) Scope notes: minimal `--token`/`--context`/`--max-steps` wiring front-loads #68/#69 but does not break them (`RunOptionsParser` is their natural seam). `--trace`/`--classpath` accepted-but-inert is a misleading-UX risk (US 32) — acceptable only because #70/#71 land in this same loop. `ExecutionContext.getVariables()` is additive read-only library surface needed for US 23 — keep.
- (c) Suspect:
  1. **Guard double-evaluation per step**: `selectTransition` pre-scan evaluates all guards, then `step()` re-evaluates. Inherent to the spec-sanctioned mirror design (guards are pure predicates) — document the assumption.
  2. **Step-limit boundary misattribution**: `hasEnabledTransitions` swallows exceptions and returns true, so a guard throwing exactly at the limit is misreported as "Step limit reached" instead of a handler failure naming the transition. → don't swallow; route handler exceptions to the handler-failure path.
  3. Step-limit output lacks the current Marking (spec #63 US 26) — owned by ticket #69, note only.

## Summary

Standards: 0 hard, 3 judgement calls (worst: duplicated emit/output helpers #2). Spec: all #67 ACs met; 3 notes (worst: step-limit boundary misattribution #c2).
