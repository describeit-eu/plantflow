# ADR-0014: Vendored plantuml-petrinets Library and Petri-Net Source Generation

## Status

Accepted; implemented — vendoring and the generator with ticket #92, the `render
--kind petrinet` end-to-end path with ticket #93, the `--json` envelope with
ticket #94 (all spec #90). The renderability incantation below was resolved
empirically during ticket #93 and amends spec #90's original digraph/macro
wording (see Decision and Consequences).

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
  **byte-verbatim** as a `core` classpath resource:
  `core/src/main/resources/eu/describeit/plantflow/render/plantuml-petrinets.iuml`.
  It is not a Maven dependency. Its author/licence header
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
- The generator (`PetriNetSourceGenerator` in `core`'s
  `eu.describeit.plantflow.render` package, ticket #92,
  reworked by ticket #93) is a pure function `PetriNetStructure` → petrinet PlantUML
  source `String`, deterministic (same net → identical text). It emits one
  `@startuml` block containing `!pragma layout smetana`, the vendored library's macro
  definitions inlined with its own `@startuml`/`@enduml` wrapper stripped (SANDBOX
  forbids `!include`), and then the net itself as direct **class-diagram** lines that
  mirror the library's `Place`/`HTrans`/`Arc` semantics: each Place an `interface`
  keyed by alias `P<index>` with the Place label as display name (rendered as a
  circle), each Transition a `class` keyed by `T<index>`; backslash is escaped as
  `\\` and double-quote as `""` in labels; one `-->` arc per non-zero Incidence
  Matrix entry in each direction (input weight → place→transition, output weight →
  transition→place), labelled with the weight when greater than 1. The class diagram
  is laid out top-down by default (no `left to right direction`). Styling is plain
  (no Start/End colours).
- This amends spec #90's Implementation Decisions, which originally specified a
  top-down `digraph` emitted with the library's `Place`/`HTrans`/`Arc` macro
  calls: under the enforced `SANDBOX` profile DOT→SVG is suppressed entirely
  (Consequences), so the net is emitted as direct class-diagram lines instead.
  The vendored library is still inlined verbatim — its macros are defined in the
  generated block but never called.

## Considered Options

- **Maven dependency on plantuml-petrinets**: rejected — upstream publishes no
  artifact, only a git repository/release asset; vendoring keeps the dependency
  tree unchanged and the file pinned by hash.
- **`!include` of the vendored file at render time**: impossible — the enforced
  `SANDBOX` profile (ADR-0013) forbids includes, so the macros are inlined into the
  generated block with the wrapper stripped.
- **External Graphviz `dot` for layout**: rejected — not installed everywhere the
  JVM runs; `!pragma layout smetana` uses the engine bundled in `plantuml-mit`.
- **`@startdot`/`@enddot` wrapper around a `digraph` + `!pragma layout smetana`**
  (the incantation first expected for ticket #93): rejected after empirical
  verification against the resolved `plantuml-mit` 1.2026.10 artifact — see
  Consequences.
- **Calling the vendored macros from the generated block**: rejected — a raw
  `digraph` inside `@startuml` is rejected ("Please use @startdot"), and PlantUML
  macro *arguments* cannot carry double quotes, so labels containing `"` would
  break the generated source (spec #90 user story 18); the net is therefore emitted
  as direct class-diagram lines.
- **Left-to-right layout**: rejected — long action chains read more naturally
  top-down.

## Consequences

- The vendored resource must never be edited in place; the SHA-256-pinned spec
  fails otherwise. Upgrading the library is a conscious re-vendor with a new hash.
- The generated source is plain text and unit-testable without rendering
  (golden-style specs on `PetriNetSourceGenerator`).
- **Resolved renderability incantation (ticket #93, verified empirically against
  the resolved `plantuml-mit` 1.2026.10 artifact with a scratch program under the
  enforced `SANDBOX` profile):**
  - `@startdot` + `!pragma layout smetana` + a `digraph` does **not** render to SVG
    under `SANDBOX`: `PSystemDot.exportDiagramNow` checks
    `SecurityProfile.allowDotSvg()`, which is false for `SANDBOX` (true only for
    `INTERNET_WITH_DOTSVG`/`INSECURE`), and returns the "This feature has been
    suppressed" SVG instead (upstream plantuml issue #2495: DOT→SVG disabled since
    1.2026.0 over JavaScript-injection CVEs). A raw `digraph` inside `@startuml` is
    likewise rejected ("Assumed diagram type: sequence").
  - What **does** render under `SANDBOX` with no external `dot` binary is a
    CucaDiagram-family diagram (here: a class diagram) with `!pragma layout smetana`:
    `!pragma layout smetana` sets `TitledDiagram.useSmetana`, and
    `net.atmp.CucaDiagram` then lays out through the bundled Smetana engine
    (`net.sourceforge.plantuml.sdot.CucaDiagramFileMakerSmetana`) — no
    `PSystemDot`, no suppression, real SVG with the node labels. The generator
    therefore emits `@startuml` + `!pragma layout smetana` + the inlined vendored
    library + direct class-diagram node/arc lines (`interface "…" as P<i>`,
    `class "…" as T<i>`, `A --> B [: weight]`).
  - Verified end-to-end by the specs: `render --kind petrinet` on the shared diagram
    fixtures exits 0 with an SVG containing the Place/Transition labels, never the
    suppressed DOT image, in an environment without Graphviz.
  - Cosmetic side effect of inlining the vendored library verbatim: its
    old-style `!_token`/`!_placeStyle`/`!_transStyle` variable declarations make
    PlantUML 1.2026.10 draw a yellow deprecation note at the top of the SVG. Accepted
    for v1 (the vendored file is byte-pinned); removing it would mean editing the
    vendored resource, which the SHA-256 pin forbids.
- The `Petri Net Renderer` (`PetriNetRenderer` in `core`'s
  `eu.describeit.plantflow.render` package, ticket #93)
  composes this generator with the existing `PlantUmlRenderer` into the existing
  render outcome (SVG, or error with 1-based line + message); the generate-then-
  render two-step stays internal — there is no CLI flag to print the intermediate
  text.
