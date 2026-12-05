# Code Review: ticket #93 — `render --kind petrinet` end-to-end

Review of commit `c62ec04` (`feat(cli): add render --kind petrinet via Petri Net Renderer`)
against `spec/90-render-subcommand` (78685e7). Diff: RenderCommand, CliDefinition,
CliOptions, PlantFlowCli, new render/PetriNetRenderer, PetriNetSourceGenerator (class-diagram
body), specs, docs/adr/0014 update.

## Standards

- **Hard violation (stale doc)**: `cli/AGENTS.md` render paragraph still says "the `--kind
  petrinet` mode and the `--json` envelope are later tickets of spec #90" — `--kind petrinet`
  just landed. Fix: update the paragraph to describe landed `--kind plantuml|petrinet` (only
  the `--json` envelope remains pending, ticket #94; cli/AGENTS.md final touch-up in #95).
- Otherwise compliant: PlantUML stays `plantuml-mit` in `cli` only; `core` untouched; vendored
  `.iuml` byte-unchanged (SHA-256 pin holds); ADR-0014 numbering/format follows repo precedent;
  CodeNarc limits respected; SANDBOX asserted by spec.
- Baseline smells (judgement calls):
  1. **Duplicated Code** — `runPetrinet`/`runPlantuml` share the try/catch → report →
     println → `return 0` tail → extract one `emitOutcome` helper.
  2. **Duplicated literal** — "Unknown --kind value" lives in both `PlantFlowCli` and
     `RenderCommand` → single constant.
  3. **Middle Man** — `PetriNetRenderer.render` one-line delegation; accepted (named injectable
     composition seam per ADR-0014).
  4. **Divergent Change** — `RenderCommand` now serves two kinds; contained by the
     runPlantuml/runPetrinet split.
  5. **Primitive Obsession** — `kind` as String matches repo convention (`CliOptions`); not
     flagged.
- Glossary gap (not a violation, ticket #95 owns it): "Petri Net Renderer" absent from
  `cli/GLOSSARY.md`.

## Spec

Checked against ticket #93's ACs and spec #90:

- All #93 ACs met: `--kind` render-only (default plantuml, unknown → exit 2 + usage, rejected on
  other subcommands); petrinet on all five shared fixtures (sequential, conditional, fork/join,
  repeat, switch) → exit 0, SVG contains Place/Transition labels, never the suppressed DOT image;
  invalid diagram → exit 1 byte-identical to `inspect`; unreadable file → exit 1 shared report;
  SANDBOX re-verified under an installed permissive profile; Petri Net Renderer = generator +
  PlantUmlRenderer → RenderOutcome, spec'd at the `PlantFlowCli.execute` seam and unit level;
  render-outcome error → exit 1 with line + message on stderr; no Graphviz needed.
- **The digraph/macro → class-diagram deviation is justified**: spec #90's Implementation
  Decisions describe `digraph` + library macros, but empirical verification against
  plantuml-mit 1.2026.10 (runtime + bytecode: `SecurityProfile.allowDotSvg()` false under
  SANDBOX, upstream issue #2495; raw `digraph` in `@startuml` rejected; macro args cannot carry
  double quotes — which would break user story 18) forces the class-diagram encoding
  (`interface "label" as P<i>`, `class "label" as T<i>`, `P --> T : weight`) inside
  `@startuml` + `!pragma layout smetana`. All user stories are still satisfied (labels, arcs per
  non-zero incidence entry, weight labels, top-down, Smetana/no dot, SANDBOX, escaping,
  determinism, vendored library byte-pinned, separate generator/renderer). Residual cosmetic
  deviations documented in ADR-0014: transitions are rectangles not black bars; the verbatim
  vendored `!_` variables draw a yellow deprecation note (accepted for v1 under the SHA-256 pin).
- Scope creep: none (`--json` envelope correctly left to #94).
- Observation for #95: spec #90 user story 22 requires the **Petri Net Renderer** glossary term
  in `cli/GLOSSARY.md` — still missing at HEAD.

## Verdict

Standards: one hard violation (stale `cli/AGENTS.md` render paragraph) + minor smells. Spec:
pass — faithful to #93; the encoding deviation is a documented, user-story-preserving resolution
of an empirically discovered SANDBOX constraint. Worst per axis: Standards — stale AGENTS.md
paragraph; Spec — none (deviation justified, ADR-0014 amends the spec text adequately).
