# Code review: ticket #72 — `48c9b3f` (duplicate-label detection across Handler Providers)

Fixed point: `spec/63-plantflow-cli` (merge-base). Diff: 1 commit (RecordingHandlerRegistry new, RunCommand wiring, spec, test helpers).
Spec source: issue #63 story 17 + duplicate-detection decision + issue #72, ADR-0012, ADR-0006.

## Standards

Hard violations: **none**. `RecordingHandlerRegistry` is a legitimate decorator (not Middle Man): all four `register*` overloads overridden, each records then delegates; fail-fast before the wrapped registry is touched; `HandlerRegistry` untouched (ADR-0006). Narrow catch of `DuplicateLabelException`; error reporting mirrors existing report* methods.

Judgement calls (no action required): null label briefly lands in the owners map before super's null-validation (harmless); `writeChainingExternalProvider` duplicates compile/service-file boilerplate with `writeExternalProvider` (test scaffolding; could be extracted in consolidation).

## Spec

- (a) All testable ACs met via `PlantFlowCli.execute`: same action label from two temp `--classpath` providers → exit 1 naming label+kind+both provider class names (text+json); same for guard labels; conflict vs default-classpath provider (bonus); non-overlapping providers exit 0; conflicting providers only in temp dirs off the test classpath; direct-registry silent overwrite pinned by pre-existing HandlerRegistrySpec test.
- (b) Scope creep: minimal (cosmetic re-indent in RunTestHandlerProvider).
- (c) Correctness verified: detection before pre-flight and before any firing; error content and JSON shape `{error, label, kind, providers}` correct. **Minor gap**: same-provider re-registration staying a silent overwrite is implemented (`owner == currentProvider` guard) but has no dedicated test.

## Summary

Standards: 0 hard, 2 soft notes. Spec: all ACs met; 1 minor gap (same-provider re-registration untested).
