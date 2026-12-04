# ADR-0014: Vendored plantuml-petrinets Library and Petri-Net Source Generation

## Status

Accepted; vendoring and generator implemented (ticket #92, spec #90). The `render
--kind petrinet` subcommand that composes the generator with the PlantUML renderer
lands with the remaining tickets of spec #90.

## Context

Spec #90 wants the compiled Petri net (`PetriNetStructure`) drawn as an SVG. The
MIT-licensed [plantuml-petrinets](https://github.com/Eden-06/plantuml-petrinets)
library (v0.1.2) provides the `Place`/`HTrans`/`Arc` macros for exactly that, but is
an includable `.iuml` file: using it would need `!include` in the generated source.
Every render in this repository runs under PlantUML's enforced `SANDBOX` security
profile (ADR-0013), which forbids `!include`/`!includeurl`, so the library must be
vendored and inlined. The library normally falls back to Graphviz; this environment
has no `dot` binary, and `plantuml-mit` bundles the Smetana engine, hence the
`!pragma layout smetana`.

## Decision

- The plantuml-petrinets library v0.1.2 (MIT Licence, author Eden_06) is vendored
  **byte-verbatim** as a `cli` classpath resource:
  `cli/src/main/resources/eu/describeit/plantflow/cli/render/plantuml-petrinets.iuml`.
  It is not a Maven dependency; `core` gains nothing. Its author/licence header
  stays inside the file as attribution. Byte-verbatim is pinned by
  `VendoredPetrinetsLibrarySpec` (SHA-256 below) so a future edit is a deliberate act.
- Provenance of the vendored file (upstream `main`, the version the README and the
  file header declare as 0.1.2; upstream's only git tag is the v0.1.1 prerelease):
  - repository: <https://github.com/Eden-06/plantuml-petrinets> (MIT Licence)
  - raw file: <https://raw.githubusercontent.com/Eden-06/plantuml-petrinets/main/plantuml-petrinets.iuml>
  - commit: `73966610df091d7884459410260770a8fa56012a`
  - git blob: `c4dfa73f743e899337480285c70329d872239ce9`
  - size: 4759 bytes, LF line endings
  - SHA-256: `37de5e46413800205451a6cb48e2e4f88c14bdfab9958d0b4665a581fea40b23`
- The generator (`PetriNetSourceGenerator` in `cli`'s render package, ticket #92)
  is a pure function `PetriNetStructure` → petrinet PlantUML source `String`,
  deterministic (same net → identical text). It emits one `@startuml` block
  containing `!pragma layout smetana`, the vendored library's macro definitions
  inlined with its own `@startuml`/`@enduml` wrapper stripped (SANDBOX forbids
  `!include`), and a top-down `digraph` (no `LeftToRight()`). Each Place is emitted
  via the `Place` macro keyed by alias `P<index>` with the Place label as display
  name; each Transition via `HTrans` keyed by `T<index>`; backslash and double-quote
  in labels are escaped; one `Arc` per non-zero Incidence Matrix entry in each
  direction (input weight → place→transition, output weight → transition→place),
  labelled with the weight when greater than 1. Styling is plain (no Start/End
  colours).

## Considered Options

- **Maven dependency on plantuml-petrinets**: rejected — upstream publishes no
  artifact, only a git repository/release asset; vendoring keeps the dependency
  tree unchanged and the file pinned by hash.
- **`!include` of the vendored file at render time**: impossible — the enforced
  `SANDBOX` profile (ADR-0013) forbids includes, so the macros are inlined into the
  generated block with the wrapper stripped.
- **External Graphviz `dot` for layout**: rejected — not installed everywhere the
  JVM runs; `!pragma layout smetana` uses the engine bundled in `plantuml-mit`.
- **Left-to-right layout**: rejected — long action chains read more naturally
  top-down.

## Consequences

- The vendored resource must never be edited in place; the SHA-256-pinned spec
  fails otherwise. Upgrading the library is a conscious re-vendor with a new hash.
- The generated source is plain text and unit-testable without rendering
  (golden-style specs on `PetriNetSourceGenerator`).
- Verified against the resolved `plantuml-mit` 1.2026.10 artifact: the Smetana
  engine is bundled (the `h/…` classes) and `!pragma layout smetana` is accepted.
  Note for the rendering tickets of spec #90: in this version a raw `digraph`
  inside `@startuml` is rejected ("use @startdot"), and `@startdot` diagrams route
  to the external Graphviz process (SVG-suppressed without a permissive profile) —
  so end-to-end SVG rendering of the generated text needs the renderer-side
  resolution worked out there.
