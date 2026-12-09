# Code Review: ticket #113 — Render Server per-artifact endpoints

Review of commit `e7ee68f` (`feat(cli): Render Server per-artifact endpoints (spec #111,
ticket #113)`) on `ticket/113-per-artifact-endpoints`. Diff: 6 main classes in
`cli/.../server/` (3 new steps + `RenderStep`, `RenderHandler` and `RenderServer`
rewritten) and 7 spec files. No changes outside `cli`.

## Standards

- CodeNarc clean (`:cli:codenarcMain`/`:cli:codenarcTest`, 0 violations): each class
  stays under the 300-line ClassSize and 40-line MethodSize limits; constructors stay
  at the ParameterCount limit of 5 (the all-seams constructor composes three handlers
  through the 5-arg handler seam instead of taking six parameters); the deliberate
  broad catches keep their `CatchException`/`IllegalCatch` suppressions with the
  justification in the javadoc.
- The shared transport guards (405 with the handler's own path in the message, 413
  body cap, 400 JSON/source validation, respond/close) live once in `RenderHandler`;
  the per-endpoint semantics live once per `RenderStep` implementation, as the ticket
  asked. Existing seams (renderer / Petri Net Renderer / parser / explainer constructor
  injection, ephemeral-port HTTP specs) are reused unchanged in shape.
- Pitest: BUILD SUCCESSFUL, 611 mutations, 97% killed, test strength 98% — and zero
  SURVIVED mutants in every `cli.server` class (100% on the new code).
- Tests assert external behavior only: HTTP status + body over a real socket on an
  ephemeral port, or the forked-JVM serve; no handler internals except the two
  `handle()` exchange-closing tests that mock the exchange (established pattern).

## Spec

Checked against ticket #113's acceptance criteria:

- `POST /api/diagram/render` → 200 `{"svg": ...}`, 422 error envelope on a PlantUML
  error (line 3 on the syntax-error fixture, null on no-@startuml), 500 envelope
  `"Rendering failed: boom"` / `"Rendering failed: RuntimeException"` on throws —
  covered by `RenderServerSpec` (real server) and `RenderHandlerSpec` (stubbed seams).
- `POST /api/petrinet/render` → same envelope semantics; parser
  `IllegalArgumentException` → 422 `line: null` + parser message; unexpected parser /
  renderer throws → 500 envelope — covered.
- `POST /api/diagram/explain` → bare array, always 200 on a valid request, `[]` when the
  explain step throws (stubbed throwing explainer), error entries kept as data without
  `lineNumber` — covered.
- Shared transport on all three endpoints: 400 (malformed JSON / missing / non-string /
  array body), 405 (GET/PUT/DELETE, message names the path), 413 over 1 MiB with
  `0 *` on all four step mocks, at/under-limit still processed — covered in
  `RenderServerSpec`/`RenderServerHardeningSpec`.
- SANDBOX enforced on every endpoint including explain (permissive-profile test on all
  three; forked-JVM `PLANTUML_SECURITY_PROFILE=INSECURE` test) — covered. One design
  note: `PetriNetRenderStep` enforces the SANDBOX profile before parsing, so the
  profile is active even when the parser rejects the source before any PlantUML call.
- `POST /api/render` → 404 asserted in `RenderServerSpec`, `RenderServerLifecycleSpec`
  and the forked-JVM `PlantFlowCliServeSpec`.
- `./gradlew :cli:build` green (tests + CodeNarc); `:cli:pitest` green (97%/98%).

## Findings

None.
