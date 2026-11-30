# AGENTS

## Subprojects

This repository is split into three Gradle subprojects; the root project only
coordinates them and contains no source code.

- `core/` — the workflow-engine library: Activity Diagram Parser, compiler,
  engine, Handler Registry, Handler Provider API, and marshalling, with its
  Spock specifications and test kit. No CLI-only dependencies (no picocli).
  Guidance: `core/AGENTS.md`.
- `cli/` — the `plantflow` command-line application depending on `core`: the
  picocli-based commands, the version resource, the CLI specifications, and the
  `plantflow` distribution and launcher (`cli/build/install/plantflow/bin`).
  Planned (spec #81, ADR-0013): the `plantflow serve` Render Server that
  renders PlantUML to SVG for the UI. Guidance: `cli/AGENTS.md`.
- `ui/` — the standalone PlantFlow-branded Nuxt UI: a TypeScript starter with a
  Gradle-managed Node.js runtime, installed from a committed npm lockfile, whose
  production server (`ui/.output`) is served independently of `cli`.
  `/editor` (spec #81, ADR-0013): a CodeMirror editor plus a Diagram Preview
  whose SVG is rendered by `plantflow serve` through a same-origin proxy.
  Guidance: `ui/AGENTS.md`.

Build everything from the root: `./gradlew build` builds all subprojects.

## Issues

Use `gh` CLI for all GitHub issue operations. On conventions: `docs/agents/issue-tracker.md`.

## Triage

Apply canonical labels: `needs-triage`, `needs-info`, `ready-for-agent`, `ready-for-human`, `wontfix`. On label mappings: `docs/agents/triage-labels.md`.

## Domain

Multi-context, one context per subproject: `GLOSSARY-MAP.md` at root points to `core/GLOSSARY.md`, `cli/GLOSSARY.md`, and `ui/GLOSSARY.md`. System-wide ADRs live in `docs/adr/`, context ADRs in `<subproject>/docs/adr/` (engine ADRs 0001–0012 in `core/docs/adr/`); numbering is one global sequence. On consumption rules: `docs/agents/domain.md`.

## Quality

Code quality enforcement with CodeNarc, JaCoCo, and Pitest, applied per subproject (`:core`, `:cli`). On usage: `docs/agents/quality.md`.
