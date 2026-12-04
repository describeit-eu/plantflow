# Code Review: ticket #92 — vendored plantuml-petrinets + Petri-net source generator

Review of commit `69efa85` (`feat(cli): vendor plantuml-petrinets and add Petri-net source
generator`) against `spec/90-render-subcommand` (611c16b). Diff: 5 new files
(`PetriNetSourceGenerator.groovy`, vendored `plantuml-petrinets.iuml`,
`PetriNetSourceGeneratorSpec.groovy`, `VendoredPetrinetsLibrarySpec.groovy`, ADR-0014 draft).

## Standards

- No hard violations of documented standards. PlantUML stays `plantuml-mit`-only and cli-only;
  the vendored `.iuml` is a cli classpath resource (no new Maven dependency, `core`
  untouched); MIT licence of the vendored library is compatible (ADR-0013). ADR-0014 numbering
  continues the single global sequence in root `docs/adr/`, following ADR-0013 precedent. The
  generator inlines the library macros with the wrapper stripped instead of `!include`
  (SANDBOX-compliant); the spec asserts exactly one wrapper in the emitted block. CodeNarc
  strict passes (class 98 lines, methods ≤ 10 lines, `static final` constants).
- ADR-0014 draft vs ADR-FORMAT: the draft uses `## Status`/`## Context`/`## Decision` like the
  existing ADR-0013 (repo precedent) rather than the literal ADR-FORMAT template — judgement
  call, finalisation belongs to ticket #95.
- Baseline smells (judgement calls):
  1. **Duplicated Code** — the `P<index>`/`T<index>` alias scheme is built in both
     `appendNodes` and `appendArcs` → extract `placeAlias`/`transitionAlias`.
  2. **Duplicated Code** — `PetriNetSourceGeneratorSpec.libraryText()` re-implements
     `loadLibrarySource(LIBRARY_RESOURCE_PATH)` → call the existing package-private seam.
  3. **Data Clumps / Primitive Obsession (minor)** — `addArc(lines, from, to, weight)` passes
     alias strings + raw weight.
  4. **Feature Envy (mild, forced by the engine seam)** — `appendArcs` reaches through
     `net.incidenceMatrix`/`place.index`/`transition.index`; the engine API exposes only the
     matrix.
- Not smells: SHA-256 pinning of the vendored file (deliberate, spec-enforced); the
  parameterised `loadLibrarySource`/`stripDiagramWrapper` seams follow the repo's documented
  package-private spec-seam pattern.

## Spec

Checked against ticket #92's "What to build" / acceptance criteria and spec #90:

- All acceptance criteria met: byte-verbatim v0.1.2 vendored with author/MIT header
  (SHA-256 `37de5e46…` pinned in `VendoredPetrinetsLibrarySpec`); provenance recorded
  (Eden-06/plantuml-petrinets, upstream `main` declaring v0.1.2); no Maven dependency; generator
  emits `@startuml` + `!pragma layout smetana` + inlined macros (wrapper stripped) + top-down
  `digraph PTnet` (no `LeftToRight()`), `Place`/`HTrans` keyed `P<i>`/`T<i>`, backslash-before-
  quote escaping, arcs per non-zero input (P→T) / output (T→P) entry with weight label only
  when > 1, plain styling; deterministic (pure function, cross-JVM hash-verified); pure-
  function unit specs; `:cli:check` green, pitest 98% with zero survivors in the new class.
- Scope creep (accepted): `docs/adr/0014-*.md` drafted with Status "Accepted" — ticket #95 owns
  ADR finalisation (format reconciliation, glossary term, cli/AGENTS.md); the draft is kept as
  early provenance. No glossary change (correctly absent).
- At-risk item handed to ticket #93 (recorded in ADR-0014 Consequences): verified against the
  resolved `plantuml-mit` 1.2026.10, a raw `digraph` inside `@startuml` is rejected ("Please use
  @startdot") and `@startdot` routes to the external Graphviz process. The generated text
  follows #92's letter; the `--kind petrinet` end-to-end ticket must resolve the renderable
  incantation (likely `@startdot`/`@enddot` + `!pragma layout smetana`, which selects the
  bundled Smetana engine without an external `dot` binary) and verify empirically.

## Verdict

Standards: pass (no hard violations; four minor smells, two actionable). Spec: pass (all #92
ACs met; ADR draft accepted as #95's input; renderability caveat flagged for #93). Worst per
axis: Standards — alias-scheme duplication; Spec — the `@startuml`+`digraph` renderability risk
for the follow-up ticket, documented in ADR-0014.

## Resolution

Implemented on branch `feature/92-vendor-petrinets-generator` (Refs: #92):

1. **Alias-scheme duplication** — extracted private static helpers `placeAlias(Place)` and
   `transitionAlias(Transition)` in `PetriNetSourceGenerator.groovy`; both `appendNodes` and
   `appendArcs` now use them. Output stays byte-identical — the golden assertions in
   `PetriNetSourceGeneratorSpec` (full-block equality, arc lines, escaping) pass unchanged.
2. **Spec re-implementing the resource load** — `PetriNetSourceGeneratorSpec.libraryText()`
   removed; `libraryLines()` now calls the package-private seam
   `PetriNetSourceGenerator.loadLibrarySource(PetriNetSourceGenerator.LIBRARY_RESOURCE_PATH)`
   (then `stripDiagramWrapper`). Added a positive spec for the seam
   ("loadLibrarySource reads the vendored library from the classpath") alongside the existing
   failure spec.
3. **`addArc(lines, from, to, weight)` data clump** — left as-is: the method already centralises
   arc emission and its four parameters are one cohesive tuple (from alias, to alias, weight);
   introducing an arc value type would add a class without changing behaviour and would obscure
   the golden-line mapping, so no refactor.

Build results: `./gradlew :cli:check --console=plain` green (tests + CodeNarc strict +
coverage); `./gradlew :cli:pitest --console=plain` green — 535 mutations, 524 killed (98%),
0 without coverage; all 33 mutations in `PetriNetSourceGenerator` killed, zero survivors.
ADR-0014 draft, generated source format, and feature scope untouched (owned by #95/#93).
