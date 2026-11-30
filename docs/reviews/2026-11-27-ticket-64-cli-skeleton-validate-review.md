# Code review: ticket #64 — `fa063b2` (CLI skeleton + validate)

Fixed point: `spec/63-plantflow-cli` (merge-base). Diff: `git diff spec/63-plantflow-cli...HEAD` (1 commit).
Spec source: issue #63 (spec) + issue #64 (ticket).

## Standards

Hard violations against documented standards: **none** (CodeNarc strict ruleset, AGENTS.md Groovy 5/Spock BDD, docs/agents/domain.md + core/GLOSSARY.md vocabulary, ADR-0012 — all clean; tool enforcement passed in `./gradlew check`).

Baseline smells (judgement calls):

1. **Speculative Generality** — `CliDefinition` declares `run`-only options and the `register` hook before `run` exists. *Suppressed*: spec #63 explicitly says "one `CliBuilder` defines every option" and the ticket requires an extensible applicability mechanism.
2. **Data Clumps** — `(PrintStream out, PrintStream err)` threaded through `execute → dispatch → ValidateCommand`. The `execute(String[], PrintStream, PrintStream)` signature is the spec-mandated test seam; internal bundling possible but low value.
3. **Duplicated Code** — `if (json) { out.println(Marshaller.toJson(...)) } else { ... }` repeated 3× in `ValidateCommand` (`printValid`, `printInvalid`, `reportUnreadableFile`). → extract one `emit(payload, textFallback)` helper.
4. **Mysterious Name** — `CliDefinition.ARG_JSON = 'json'` is reused as the *argName* for `--token`/`--context` values and duplicates the `OPT_JSON` literal; reads as a bug. → rename to e.g. `ARG_JSON_VALUE`.
5. **Repeated Switches (latent)** — `PlantFlowCli.dispatch` grows one case per subcommand; acceptable at 2 subcommands, revisit at 3+.

## Spec

- (a) Missing/partial requirements: **none** — every ticket #64 "What to build" item and applicable spec #63 decision is implemented (application plugin, launcher, `execute` seam, single CliBuilder, applicability check exit 2, `--help`/`--version`, `--json` via Marshaller, exit codes 0/1/2, `{valid, errors}` shape, DiagramValidator messages, README CLI section).
- (b) Scope creep: direct `info.picocli:picocli` dependency (needed to compile against `OptionSpec`; keep); new `src/main/resources/logback.xml` (benign, keeps stdout parseable; keep); extra README intro paragraph beyond the CLI section (trim).
- (c) Suspicious: `plantflow frobnicate --help` exits 0 because `--help` short-circuits before subcommand validation, while spec story 31 says an unknown subcommand exits 2 → make unknown subcommand win over `--help`.

## Summary

Standards: 0 hard, 5 judgement calls (worst: Duplicated Code #3 / Mysterious Name #4). Spec: 0 missing, 3 minor notes (worst: `--help` vs unknown-subcommand edge case).
