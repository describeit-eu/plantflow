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
  Guidance: `cli/AGENTS.md`.
- `ui/` — the standalone PlantFlow-branded Nuxt UI: a TypeScript starter with a
  Gradle-managed Node.js runtime, installed from a committed npm lockfile, whose
  production server (`ui/.output`) is served independently of `cli`.
  Guidance: `ui/AGENTS.md`.

Build everything from the root: `./gradlew build` builds all subprojects.

## Issues

Use `gh` CLI for all GitHub issue operations. On conventions: `docs/agents/issue-tracker.md`.

## Triage

Apply canonical labels: `needs-triage`, `needs-info`, `ready-for-agent`, `ready-for-human`, `wontfix`. On label mappings: `docs/agents/triage-labels.md`.

## Domain

Single-context: `GLOSSARY.md` and `docs/adr/` at root. On consumption rules: `docs/agents/domain.md`.

## Quality

Code quality enforcement with CodeNarc, JaCoCo, and Pitest, applied per subproject (`:core`, `:cli`). On usage: `docs/agents/quality.md`.
