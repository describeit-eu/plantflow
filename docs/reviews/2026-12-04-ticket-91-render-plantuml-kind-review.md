# Code Review: ticket #91 — `plantflow render` (plantuml kind, tracer bullet)

Review of commit `00045d3` (`feat(cli): add render subcommand (plantuml kind)`) against
`spec/90-render-subcommand` (849ee43). Diff: 6 files changed, +427
(`cli/AGENTS.md`, `CliDefinition.groovy`, `PlantFlowCli.groovy`, new `RenderCommand.groovy`,
new `PlantFlowCliRenderSpec.groovy` + `RenderCommandSpec.groovy`).

## Standards

- No hard violations of documented standards. PlantUML stays MIT `plantuml-mit` in `cli`
  only (`core` untouched); the render path reuses the same `PlantUmlRenderer` as the Render
  Server, so the enforced `SANDBOX` profile applies to every render (spec-verified with a
  permissive profile installed, restored after); render-only, no parser validation; the broad
  `catch (Exception)` in `RenderCommand` carries `@SuppressWarnings(['CatchException',
  'IllegalCatch'])` with a javadoc rationale — the established pattern of
  `RenderHandler.groovy` / `RunCommand.groovy`; commit message is a valid Conventional
  Commit; `cli/AGENTS.md` updated in the same commit.
- Baseline smells (judgement calls, all inherited from existing sibling-command patterns,
  not introduced by this diff):
  1. **Duplicated Code** — the unreadable-file guard `if (!file.isFile() || !file.canRead())`
     is now the fourth copy (`ValidateCommand`, `InspectCommand`, `RunCommand`,
     `RenderCommand`); candidate for one shared `CliOutput` helper in a future cleanup.
  2. **Duplicated Code (minor)** — `RenderCommand` re-declares `UTF_8` and the
     "Rendering failed: " prefix + message fallback, mirroring `RenderHandler.groovy`.
  3. **Data Clumps (pre-existing)** — `run(File, boolean json, PrintStream out, PrintStream
     err)` still threads `(json, out, err)` before re-bundling into `CliOutput`.
- Speculative Generality / Repeated Switches / Shotgun Surgery: checked and cleared — the
  `json` flag is only JSON-aware for the shared unreadable-file report (the render-specific
  envelope is deliberately a later ticket), the renderer seam exists only for specs, and the
  dispatch/registration pattern is the registry design itself.
- Tooling-enforced items (naming, size, complexity, imports, unused code) are covered by the
  active CodeNarc rulesets and were skipped.

## Spec

Checked against ticket #91's "What to build" / "Acceptance criteria" and parent spec #90:

- All acceptance criteria are met: `render valid.puml` → exit 0, SVG with the diagram's
  labels on stdout; PlantUML syntax error → exit 1 with 1-based line + message on stderr, no
  SVG on stdout; unreadable/missing file → exit 1 with the shared `reportUnreadableFile`
  (spec asserts stderr byte-identical to `validate`); missing file / inapplicable option /
  extra positional → exit 2 with usage; usage footer lists `render <file.puml>`;
  `SANDBOX` enforced (`!include`/`!includeurl` refused under a permissive profile, never
  rendered unsandboxed); specs drive `PlantFlowCli.execute(args, out, err)` via
  `CliSpecSupport`/`RenderSpecSupport`; `:cli:check` green (CodeNarc, tests, JaCoCo, Pitest
  98%).
- Missing/partial requirements: none against ticket #91. Observation (not an AC): `README.md`
  documents every other subcommand but has no `render` section yet.
- Scope creep (defensible, kept deliberately): the catch-all `catch (Exception)` around
  `renderer.render` converts unexpected renderer crashes into exit 1 "Render error: …",
  mirroring the Render Server's 500 path (ADR-0013); read-time `IOException` is reported in
  the same render-error shape rather than the `validate`/`inspect` wording — accepted, the
  ticket only specifies the unreadable/missing-file report.
- Nothing implemented wrong: exit codes 0/1/2 verified; `serve`, the HTTP contract, `core`,
  and `ui` untouched, matching spec #90.

## Verdict

Standards: pass (no hard violations; three pre-existing duplication smells noted for future
cleanup). Spec: pass (all #91 ACs met; no incorrect behaviour; two deliberate scope notes
recorded above). Worst issue per axis: Standards — the fourth copy of the unreadable-file
guard (pre-existing pattern); Spec — no `render` section in `README.md` (docs gap, addressed
by ticket #95's docs pass / follow-up).

## Resolution

- **Docs gap (Spec axis):** closed — `README.md` now has a `render <file.puml>` section
  (blind SANDBOX-enforced render, SVG on stdout, exit codes 0/1/2), matching the style of
  the other subcommand sections. The `--kind petrinet` mode and the `--json` envelope are
  deliberately left undocumented here; they land in later tickets of spec #90.
- **Duplication smells (Standards axis):** accepted as-is for #91. The unreadable-file
  guard copies, the `UTF_8`/"Rendering failed: " prefix duplication, and the
  `(json, out, err)` data clump are pre-existing patterns inherited from the sibling
  commands (`ValidateCommand`, `InspectCommand`, `RunCommand`, `RenderHandler`), not
  introduced by this diff — refactoring them here would be scope creep. They are
  candidates for a future cleanup ticket (e.g. one shared `CliOutput` helper for the
  unreadable-file guard).
- **Deliberate scope notes:** no code change, as recorded above — the catch-all render
  error mirrors the Render Server's 500 path (ADR-0013), and the read-time `IOException`
  uses the render-error shape; the ticket only specifies the unreadable/missing-file
  report.
