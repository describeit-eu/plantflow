# Code Review: ticket #95 — ADR-0014 finalisation, Petri Net Renderer glossary, cli/AGENTS.md

Review of commit `b1ec3b2` (`docs: finalise ADR-0014 and add Petri Net Renderer glossary term`)
against `spec/90-render-subcommand` (1140322). Diff: 3 docs files only (+19/−6):
`docs/adr/0014-vendored-plantuml-petrinets-library.md`, `cli/GLOSSARY.md`, `cli/AGENTS.md`.

## Standards

- No hard violations. ADR-0014 is next in the one global sequence and sits in system-wide
  `docs/adr/` (ADR-0013 precedent); structure Status/Context/Decision/Considered
  Options/Consequences matches the repo format. Glossary entry **Petri Net Renderer** follows
  GLOSSARY-FORMAT (definition + `_Avoid_: Net visualizer, graph renderer`, alphabetical,
  distinct from **Render Server**). All `cli/AGENTS.md` claims verified accurate against
  `RenderCommand`/`CliDefinition`/`PlantFlowCli`/`CliOutput`/`RenderHandler` (kinds, exit
  codes, `--json` envelope key names, pretty-printing). Docs-only diff; conventional commit.
- Judgement calls:
  1. "Render error … on stderr" in the render paragraph is text-mode-only — in `--json` mode
     the error envelope goes to stdout. Minor ambiguity; the following `--json` paragraph
     mostly disambiguates. Fix: one clarifying clause.
  2. ADR-0014 is cli-internal in substance but lives in system-wide `docs/adr/` while
     `cli/AGENTS.md` says "No cli-scoped ADRs yet" — consistent with the ADR-0013 precedent;
     noted for a future boundary clarification, not a violation.

## Spec

Checked against ticket #95's ACs and spec #90 (Implementation Decisions domain-docs bullet,
US21/US22):

- All four ACs met: ADR-0014 in the system-wide ADR dir, repo format, covering the vendored
  MIT library (SHA-256 `37de5e46…`, 4759 bytes, provenance recorded), inlining forced by
  SANDBOX, Smetana layout (no external Graphviz), top-down layout, plain styling; glossary
  term present with definition + avoid-synonyms; `cli/AGENTS.md` mentions
  `plantflow render [--kind plantuml|petrinet] <file.puml>` next to `serve`; docs-only, build
  green.
- Documented deviation (not silent): spec #90/#95 literally say "top-down `digraph`" with the
  library's `Place`/`HTrans`/`Arc` macro calls; plantuml-mit 1.2026.10 suppresses DOT→SVG under
  SANDBOX (`SecurityProfile.allowDotSvg()` false, upstream issue #2495) and rejects raw
  `digraph` in `@startuml`, so the generator emits direct class-diagram lines
  (`interface "…" as P<i>`, `class "…" as T<i>`, `A --> B [: weight]`) with the vendored
  macros inlined but defined-not-called. ADR-0014 explicitly amends the spec wording with the
  empirical justification; ADR claims verified accurate against the code. Accepted.
- Cosmetic consequence disclosed in the ADR: the verbatim-inlined library's old-style `!_`
  variables draw a yellow deprecation note in the SVG (accepted for v1 under the SHA-256 pin).
- Scope creep: none.

## Verdict

Standards: pass (one minor wording ambiguity to fix). Spec: pass (all #95 ACs met; the
digraph→class-diagram amendment is explicit and code-accurate). Worst per axis: Standards —
text-mode stderr wording ambiguity in `cli/AGENTS.md`; Spec — none (deviation documented).

## Resolution

- **Actionable (fixed):** the "Render error … on stderr" phrase in the `cli/AGENTS.md`
  render paragraph was text-mode-only — in `--json` mode the error envelope goes to
  stdout. Clarified the sentence to "… on stderr in text mode (in `--json` mode the error
  envelope goes to stdout, see below)" so the doc is unambiguous in both modes.
- **Non-actionable (recorded only):** ADR-0014 is cli-internal in substance but lives in the
  system-wide `docs/adr/` while `cli/AGENTS.md` says "No cli-scoped ADRs yet". This is
  consistent with the ADR-0013 precedent (also cli-internal, also in `docs/adr/`), so it is
  noted here for a future boundary clarification rather than treated as a violation.
