# Code Review: ticket #84 — Render Server hardening

Review of commit `7763e08` (`feat(cli): harden the Render Server with SANDBOX, the 1 MB limit
and loopback default`) against `feature/81-diagram-preview-source-navigation`. Diff: 8 files,
+431/−39 (all in `cli/` + `README.md`).

## Standards

- No hard violations of documented standards. MIT-only PlantUML in `cli`, loopback default,
  forced `SANDBOX`, "Render Server" glossary term, README consistency with ADR-0013: all conform.
- Judgement calls:
  1. Reflective `SecurityUtils.current` write in `PlantUmlRenderer` — kept: heavily documented
     (no public setter; lazy env read), fails loudly (`IllegalStateException` at class init),
     re-asserted per render; stronger than a one-shot system property. Residual note: it is
     JVM-global static state, so safety relies on `PlantUmlRenderer.render()` being the only
     production render path.
  2. `RenderHandler.MAX_BODY_BYTES` widened to public only for the spec — acceptable per the
     repo's seam pattern; doc nit: README/Javadoc say "1 MB" while the constant is 1_048_576
     (1 MiB) — align the wording.
  3. Duplicated code (test): `RenderServerHardeningSpec.forkCliWithEnv` duplicates
     `CliSpecSupport.forkCli` except for the env map → add a `forkCli(Map env, String... args)`
     overload in the shared base. The three SANDBOX tests in `PlantUmlRendererSpec` repeat the
     same given/cleanup shape → extract a small helper.
  4. Misplaced Javadoc in `RenderServerHardeningSpec`: the `renderBodyOfSize` doc block sits on
     `forkCliWithEnv`; `renderBodyOfSize` itself is undocumented.
  5. `ServeCommand.parsePort` relocation — pure diff noise.
  6. `RenderServer.getBoundAddress()` — new accessor used by the hardening spec; consistent
     with existing seam style; acceptable.

## Spec

- All three hardening ACs are implemented and spec'd: server-side per-render `SANDBOX`
  enforcement (incl. a forked JVM with `PLANTUML_SECURITY_PROFILE=INSECURE` proving the
  operator env cannot override it), `413` above 1 MB with just-under still processed (boundary
  tested at −1, =, +1; `0 * renderer.render(_)` on 413 — rejected before rendering, no
  off-by-one), loopback-only default bind with `--host` override (tested with `127.0.0.2`),
  README states defaults and sandbox behaviour.
- No error-image leak: a refused `!include` under SANDBOX yields 422 and the spec asserts the
  included file's secret text is absent from the body.
- Scope-creep notes (accepted): `getBoundAddress()` is a spec-only accessor; the reflective
  setter in main code doubles as a test seam — the forked-JVM test already covers the
  operator-env case end-to-end, the in-process setter serves the unit specs.
- Gates AC verified by the implementing run (`:cli:test`, CodeNarc, JaCoCo verification,
  Pitest all green; 484 mutations, 98% killed, no survivors in touched classes).

## Summary

- Standards: 0 hard findings + 4 judgement-call smells (2 actionable test-duplication items,
  1 javadoc misplacement, 1 doc wording nit).
- Spec: no missing ACs, no incorrect behaviour; 2 accepted spec-only seams.
- Worst issue per axis — Standards: JVM-global reflective SANDBOX write (documented, accepted).
  Spec: none blocking.
