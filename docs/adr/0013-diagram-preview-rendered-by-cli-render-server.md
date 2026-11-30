# ADR-0013: Diagram Preview Rendered by the CLI Render Server

## Status

Accepted; implemented — the Render Server (`plantflow serve`, `cli`, tickets
#83/#84), the `/editor` page with the live Diagram Preview via the same-origin
Nitro proxy (`ui`, ticket #85), and Source Navigation with its Vitest specs
(`ui`, ticket #86) are landed. Opening allowlisted Hyperlink targets in a new
tab remains open under ticket #87.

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
  security profile, and only renders (no PlantFlow validation).
- The UI reaches it through a same-origin Nitro proxy and treats the returned
  SVG as untrusted (sanitised before injection).

## Considered Options

- **In-browser `@plantuml/core`**: no server and the UI stays standalone;
  rejected in favour of keeping PlantUML on the JVM side, in `cli` next to the
  engine.
- **Nitro spawning a one-shot `plantflow render` per request**: no long-running
  process, but every debounced edit would pay JVM start-up.
- **Public PlantUML server**: no setup, but sends diagrams off-site.

## Consequences

- The `/editor` Diagram Preview works only while `plantflow serve` is running;
  the UI shows a "Render Server unavailable" notice otherwise.
- `cli` gains an HTTP surface and a PlantUML dependency; `core` stays free of
  rendering.
- The GPL `net.sourceforge.plantuml:plantuml` artifact must not be used, to stay
  compatible with the repository's MIT licence.
