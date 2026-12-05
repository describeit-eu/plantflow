# ADR-0013: Diagram Preview Rendered by the CLI Render Server

## Status

Accepted; implemented — the Render Server (`plantflow serve`, `cli`, tickets
#83/#84), the `/editor` page with the live Diagram Preview via the same-origin
Nitro proxy (`ui`, ticket #85), Source Navigation with its Vitest specs
(`ui`, ticket #86), and Hyperlink clicks opening allowlisted targets in a new
tab (`ui`, ticket #87) are landed. Amended in place by spec #97 (tickets
#98–#102): `POST /api/render` now returns the dual-envelope contract (below),
`render --json` mirrors it, and `/editor` shows the Diagram Preview and the
Petri Net Preview as two tabs.

## Context

The web UI needs an SVG Diagram Preview of the Activity Diagram being edited.
PlantUML is available both as a TeaVM browser build (`@plantuml/core`, MIT)
that renders entirely client-side, and as a Java library. The UI so far runs
independently of the `cli` subproject.

## Decision

- The Diagram Preview is rendered by the Render Server (`plantflow serve`) in
  `cli`, using the MIT-licensed PlantUML Java library
  (`net.sourceforge.plantuml:plantuml-mit`), never by the browser.
- The Render Server binds to localhost by default, forces PlantUML's `SANDBOX`
  security profile, and only renders (no PlantFlow validation). Amended by
  spec #97: the sentence above described the original single-artifact
  contract; since tickets #99–#101 the server renders **both** artifacts of
  the dual-envelope contract on every `POST /api/render` request — see the
  amendment below.
- The UI reaches it through a same-origin Nitro proxy and treats the returned
  SVG as untrusted (sanitised before injection).

### Amendment (spec #97, tickets #99–#101): the dual-envelope `/api/render` contract

Every `POST /api/render` request `{"source": "<PlantUML>"}` (1 MiB body cap
unchanged) renders BOTH artifacts from the same `source`, sequentially and
independently (no fail-fast), each through the shared PlantUML renderer so the
enforced `SANDBOX` profile applies to both:

1. `plantuml` — the blind PlantUML render of the raw source (the original
   "render only" behavior above);
2. `petrinet` — the source parsed and compiled through the Activity Diagram
   Parser into a `PetriNetStructure`, rendered through the Petri Net Renderer.

The response body carries the keys `plantuml` and `petrinet` (the old
top-level `svg` key is removed — breaking rename); each value is an envelope
`{"svg": "<svg …>"}` on success or `{"error": {"line": <1-based or null>,
"message": "<text>"}}` on failure, with that artifact's real outcome. A
parser/compile failure maps to a `petrinet` envelope error with `line: null`
and the parser's message. Status codes: 200 iff both envelopes are SVGs; 422
if any envelope is an error (a succeeded artifact still delivers its SVG under
a 422); 500 with dual envelopes when a step throws unexpectedly (the throwing
step carries `{"error": {"line": null, "message": "Rendering failed: ..."}}`);
400 (malformed JSON / missing non-string source), 405 (non-POST) and 413 (over
the body cap) keep the flat `{"error": {"message": ...}}` bodies — no dual
envelopes. `plantflow render --json` mirrors the dual envelope (always renders
both kinds; exit 0 iff both succeed) while text mode keeps the single `--kind`
behavior; the `/editor` preview pane shows the two artifacts as the Diagram
Preview and Petri Net Preview tabs.

## Considered Options

- **In-browser `@plantuml/core`**: no server and the UI stays standalone;
  rejected in favour of keeping PlantUML on the JVM side, in `cli` next to the
  engine.
- **Nitro spawning a one-shot `plantflow render` per request**: no long-running
  process, but every debounced edit would pay JVM start-up.
- **Public PlantUML server**: no setup, but sends diagrams off-site.

## Consequences

- The `/editor` preview works only while `plantflow serve` is running; the UI
  shows a "Render Server unavailable" notice otherwise.
- `cli` gains an HTTP surface and a PlantUML dependency; `core` stays free of
  rendering.
- The GPL `net.sourceforge.plantuml:plantuml` artifact must not be used, to stay
  compatible with the repository's MIT licence.
- Amended by spec #97: every `/api/render` request now pays parse + compile +
  two sequential PlantUML renders (the doubled render cost per request is
  accepted for v1; parallelizing is out of scope), and both artifacts are
  always attempted independently so one view's failure never hides the other
  view's outcome.
