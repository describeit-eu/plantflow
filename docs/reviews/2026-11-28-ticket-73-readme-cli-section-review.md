# Code review: ticket #73 — `d913550` (README CLI usage section)

Fixed point: `spec/63-plantflow-cli` (merge-base). Diff: 1 commit, README.md only (+198/−9).
Spec source: issue #63 README decision + issue #73.

## Standards

Glossary consumption: **clean** — all mandated terms (Handler Provider, Execution Context, Token, Firing, Marking, Place, Transition, Guard, Action Handler, Incidence Matrix, …) used verbatim per core/GLOSSARY.md; README style consistent. Accuracy of launcher path, --help/--version, validate text/JSON, run text/JSON/trace, option names, defaults, exit-code table, ADR-0012 link and service-file path: all verified against the CLI sources.

## Spec

- (a) All "What to build" bullets present: installDist + launcher path; validate/inspect/run text + --json examples; run options table (--classpath/--token/--context/--max-steps/--trace, @file form, defaults); Handler Provider example + META-INF/services entry + ADR-0012/glossary links; exit-code table 0/1/2.
- (b) **One real defect (AC "examples match the CLI's actual output")**: the `inspect --json` example shows a single `"requiredLabels"` key after `incidenceMatrix`; the CLI actually emits top-level `requiredGuards` and `requiredActions` arrays with `incidenceMatrix` last: `{places, transitions, arcs, requiredGuards, requiredActions, incidenceMatrix}`. → fix the README example.
- (c) Minor portability nit: `--classpath <path[:path...]>` uses `:` but the parser splits on `File.pathSeparator` (`;` on Windows). → note "platform path separator" in the README.
- Glossary drift: none.

## Summary

Standards: clean. Spec: all bullets present; 1 real defect (inspect JSON keys), 1 nit (classpath separator notation).
