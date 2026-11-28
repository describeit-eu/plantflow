# Code review: ticket #65 — `bde5e86` (HandlerProvider + ServiceLoader discovery)

Fixed point: `spec/63-plantflow-cli` (merge-base). Diff: `git diff spec/63-plantflow-cli...HEAD` (1 commit).
Spec source: issue #63 + issue #64... #65, ADR-0012, ADR-0006.

## Standards

Hard violations: **none** (CodeNarc rulesets, GLOSSARY vocabulary, ADR-0006/ADR-0012 all respected; `HandlerProvider` matches the existing `ActionHandler` shape; service-file path matches ADR-0012; the `ValidateCommand.groovy` hunk is a pure method relocation required to keep codenarcMain green).

Baseline smells (judgement calls):
1. **Speculative Generality** — no-arg `HandlerProviders.discover()` / `registerAll(registry)` overloads unused in-repo. *Suppressed*: spec #63 requires "without the option, the default class loader is used", so the no-arg overloads are spec-sanctioned public library API.
2. **Duplicated Code** — `HandlerProviderDiscoverySpec` repeats `hasGuard/hasAction` + `ExecutionContext`/`Token.of` setup across three features. Low severity; handle in test-consolidation step.
3. **Message Chains (trivial)** — `e.class.simpleName` in `ValidateCommand.ioErrorMessage`; no action.

## Spec

- (a) Missing/partial: ticket's own items all implemented and tested. `--classpath` → child-loader production wiring and duplicate-label detection are assigned to later tickets (#71, #72) — expected absent here.
- (b) Scope creep: `ValidateCommand.groovy` reorder is a gate-required drive-by, zero behavioural delta — keep.
- (c) Suspect:
  1. **Default discovery uses the wrong loader**: `HandlerProviders.discover()` passes `HandlerProviders.classLoader` instead of the thread context class loader (which is `ServiceLoader.load(...)`'s own default). In container/embedded setups with providers on the TCCL, discovery silently finds nothing. → make the no-arg `discover()` use the TCCL, falling back to `HandlerProviders.classLoader` when TCCL is null.
  2. `hasGuard`/`hasAction` semantics vs ADR-0006: correct, no issue.
  3. Child-loader test fragility: `ToolProvider.systemJavaCompiler` is null on a JRE-only runtime (NPE instead of clean skip). → guard with Spock `assumeNotNull`.

## Summary

Standards: 0 hard, 3 judgement calls (worst: test duplication #2, deferred to consolidation). Spec: 0 missing for this ticket, 3 notes (worst: TCCL default loader in `discover()`).
