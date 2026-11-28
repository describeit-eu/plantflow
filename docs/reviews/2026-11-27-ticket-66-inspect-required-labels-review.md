# Code review: ticket #66 — `8a14705` (inspect subcommand + required-label lookup)

Fixed point: `spec/63-plantflow-cli` (merge-base). Diff: `git diff spec/63-plantflow-cli...HEAD` (1 commit).
Spec source: issue #63 + issue #66, ADR-0001, ADR-0011.

## Standards

Hard violations: **none** (@CompileStatic, matches #64/#65 CLI patterns, CodeNarc size limits respected, GLOSSARY vocabulary used).

Judgement calls:
1. **Duplicated engine constant / semantic drift** — `RequiredLabels.CONSTANT_GUARD_TRUE = 'true'` re-declares `DefaultPetriNetEngine`'s private constant, and the engine also short-circuits `'false'` (line 249) while `collect()` only excludes `'true'`: a `repeat while (false)` would report guard `'false'` as required even though the engine never queries it. → exclude both constant guards (and document/pin the constants).
2. **Role derivation from label regex** — `InspectCommand.ROLE_BY_LABEL` re-implements `NamingContext`'s label scheme (two sources of truth); unavoidable while `Place` carries no role metadata, but fragile. Keep, note the coupling.
3. **Kind from key presence** — mirrors glossary/engine semantics; acceptable.

## Spec

- (a) Missing/partial: **none** — all six behavioural ACs implemented and tested via `PlantFlowCli.execute` (text sections, exact `--json` key set, required labels for all six diagram shapes, invalid → exit 1, run-only options → exit 2).
- (b) Scope creep: none (`RequiredLabels` in library root package is spec-mandated for reuse by `run`).
- (c) Suspect:
  1. Guards collected from ALL transitions (`net.transitions*.guardKey`) instead of Branch Transitions only — spec-literal mismatch; behaviourally equivalent today. → filter to branch-kind transitions.
  2. Only `'true'` excluded, not `'false'` (see Standards #1).
  3. Role labels `Fork Branch` / `Fork Branch End` / `Intermediate` / `Place` don't match GLOSSARY vocabulary (Fork/Join, Repeat Loop) — spec story 5 says "and so on", but align where the glossary defines a term.
  4. JSON arcs use synthetic ids (`P0`/`T1`) while text uses labels — minor inconsistency; spec only says "Arcs".

Verified correct: text omits incidence matrix; JSON incidenceMatrix shape matches `IncidenceMatrixMarshallerSpec`; negated loop guard `!(x)` reported correctly; Infinite Loop reports no guard; errors as JSON docs; exit codes.

## Summary

Standards: 0 hard, 3 judgement calls (worst: constant-guard drift #1). Spec: 0 missing, 4 notes (worst: guard collection not restricted to Branch Transitions).
