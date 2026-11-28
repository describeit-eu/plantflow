# Code review: ticket #71 — `1555351` (run --classpath child-classloader provider loading)

Fixed point: `spec/63-plantflow-cli` (merge-base). Diff: 1 commit (RunCommand, RunOptionsParser, new spec, README line).
Spec source: issue #63 story 14 + provider-loading decision + issue #71, ADR-0012.

## Standards

Hard violations: **none** (CodeNarc strict ruleset green; import ordering, size, complexity fine; test spec mirrors the HandlerProviderDiscoverySpec javac pattern with the JRE-only assumption). URLClassLoader left open is documented and sound for a one-shot CLI; parent-first delegation semantics correct (parent + child service files aggregate; a --classpath jar cannot override launcher classes — inherent, not a defect); pathSeparator splitting with Pattern.quote + per-entry existence check correct.

Judgement calls (no action): null-sentinel ternary around registerAll; writeExternalProvider test helper duplicates the javac+services block from HandlerProviderDiscoverySpec (test ruleset empty; could be extracted into CliSpecSupport during consolidation).

## Spec

- (a) All six behavioural ACs met via `PlantFlowCli.execute`: temp-dir compiled provider + service file discovered with `run --classpath <dir>` → exit 0 (text+json); same diagram without the option → pre-flight exit 1 with missing labels; multiple pathSeparator-joined dirs all loaded; nonexistent (or mixed) path → exit 2 naming the entry; validate/inspect --classpath → exit 2; discovery before pre-flight per ADR-0012; TCCL default preserved without the option.
- (b) Scope creep: one README example line — in-theme per spec #63's README decision, acceptable.
- (c) Wrong-looking: none.

## Summary

Standards: 0 hard, 2 soft notes. Spec: all ACs met, 0 defects.
