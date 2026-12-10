# Consolidated review of spec #111 — findings, plan and fixes

Consolidation of the seven per-ticket review reports (`docs/reviews/2026-12-09-ticket-11[2-8]-*`,
all "Findings: None") plus a fresh two-axis review of the whole
`develop..spec/111-per-artifact-render-api` diff (Standards and Spec sub-agents, fixed
point `develop` = 8b5eeda).

## Consolidated findings and disposition

| # | Finding (source) | Disposition |
| - | --- | --- |
| 1 | Per-ticket reports: no findings; #114 notes 2 surviving Pitest mutants per GET handler (unobservable `InputStream.close()`), #113 notes SANDBOX is enforced before parsing in `PetriNetRenderStep`, #115 amended the contract (`/api/docs/` 405) | Accepted as-is; no code change |
| 2 | Standards / Duplicated Code: the 500 `"Rendering failed: "` envelope was built in `DiagramRenderStep`, `PetriNetRenderStep.failure()` and (flat variant) `RenderHandler` | **Fixed**: shared `RenderHandler.stepFailure(Exception)` factory; both steps call it |
| 3 | Standards / Repeated Switches: `SwaggerUiHandler.contentTypeOf()` was a seven-branch `endsWith` chain | **Fixed**: `CONTENT_TYPES_BY_EXTENSION` suffix map + `getOrDefault` |
| 4 | Standards / Primitive Obsession: `SwaggerUiHandler.webjarBase()` parses `java.class.path` strings | Accepted: deliberate and javadoc-documented (Gradle test workers hide jars behind the AppClassLoader); byte-identity tests cover it |
| 5 | Spec: stale code comments still calling payloads "the `/api/render` payload/document" (`RenderCommand`, `PlantUmlExplainer`, `CliSpecSupport`, `RenderCommandSpec`, `PlantFlowCliRenderSpec`, `PlantFlowCliRenderPetrinetSpec`) | **Fixed**: reworded to the per-artifact endpoints / `diagram` envelope; remaining `/api/render` mentions are 404 assertions or removal notes |
| 6 | Spec / cosmetic: the transport guard's last-resort 500 prefix `"Rendering failed: "` is render-specific wording and would also appear on the explain endpoint's flat 500 | Accepted: shape still conforms to `ErrorResponse`; the explain step maps every `Exception` to a 200 array itself, so the guard's catch is unreachable for explain in practice; the render endpoints' documented `"Rendering failed: ..."` prefix must stay |

## Verification

- `./gradlew :cli:build` green (all tasks re-executed: tests + CodeNarc).
- `:cli:pitest` green on the fixes branch.
- Fresh Standards and Spec reviews of the full branch diff: no hard violations, no
  missing or partial spec requirements, no scope creep.
