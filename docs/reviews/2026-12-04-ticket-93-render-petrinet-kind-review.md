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

## Resolution

Implemented on branch `feature/93-render-petrinet-kind` (Refs: #93):

1. **Stale `cli/AGENTS.md` render paragraph (hard violation)** — rewritten to document the
   landed `plantflow render [--kind plantuml|petrinet] <file.puml>`: `plantuml` (default) is the
   blind SANDBOX render of the raw source (ADR-0013), `petrinet` parses + compiles + generates +
   renders via the Petri Net Renderer as a class-diagram encoding under Smetana (ADR-0014);
   only the render-specific `--json` envelope remains pending (ticket #94). The final docs pass
   (incl. `cli/GLOSSARY.md`) stays with ticket #95.
2. **Duplicated Code (runPetrinet/runPlantuml tail)** — extracted one private
   `emitOutcome(RenderOutcome, CliOutput, PrintStream)` helper in `RenderCommand.groovy` for the
   shared report-error → println(svg) → return 0 tail; both kinds call it. Behaviour is
   byte-identical — `RenderCommandSpec`, `PlantFlowCliRenderSpec`, and
   `PlantFlowCliRenderPetrinetSpec` pin stderr/stdout/exit codes and pass unchanged.
3. **Duplicated literal ("Unknown --kind value")** — now the single constant
   `CliDefinition.MSG_UNKNOWN_KIND`, defined next to `OPT_KIND` and referenced by both
   `PlantFlowCli` and `RenderCommand`.
4. **Middle Man** — accepted: `PetriNetRenderer.render`'s one-line delegation is the named,
   injectable composition seam of ADR-0014 (generator + `PlantUmlRenderer` → `RenderOutcome`);
   no change.
5. **Primitive Obsession (`kind` as String)** — accepted per repo convention (`CliOptions` /
   `CliDefinition` carry option values as Strings); no change.
6. **Glossary gap ("Petri Net Renderer" in `cli/GLOSSARY.md`)** — deferred to ticket #95, which
   owns the final docs pass.
