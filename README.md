# plantflow

The repository is split into three Gradle subprojects: `core` holds the
workflow-engine library, `cli` the `plantflow` command-line tool that depends
on it, and `ui` the standalone PlantFlow-branded web UI. `./gradlew build`
from the root builds all of them: the root `build` lifecycle task depends on
`:ui:build`, so the UI production build (`npm ci` + `nuxt build` into
`ui/.output`) runs alongside the `core` and `cli` builds.

`./gradlew clean` from the root also cleans the generated Nuxt outputs
(`ui/.nuxt`, `ui/.output`) via `:ui:clean`, but deliberately keeps
`ui/node_modules` — installed npm dependencies are preserved, so a subsequent
`./gradlew build` succeeds without re-downloading them (`npm ci` only
reinstalls from the committed `package-lock.json` when it is actually needed).
The UI production output stays in `ui/.output` and is served independently;
it is never packaged into the `cli` distribution.

## Gradle build setup

The root `build.gradle.kts` only coordinates the subprojects — it contains no
source code. All shared settings live there so the subprojects stay
consistent: group `eu.describeit`, version `1.0-SNAPSHOT`, `mavenCentral()`,
and the pinned dependency versions in `rootProject.extra` (Groovy 5.1.2, SLF4J
2.0.19, Logback 1.6.3, JUnit 6.1.3, Spock 2.4-groovy-5.0, Jackson 2.22.2,
picocli 4.7.7, PlantUML-MIT 1.2026.10). PlantUML is always the MIT-licensed
`net.sourceforge.plantuml:plantuml-mit` artifact — never the GPL `plantuml`
artifact — and only in `cli` (`core` has no PlantUML dependency; see
[`serve`](#serve)). The `base` plugin gives the root project its own
`build`/`assemble`/`clean` lifecycle tasks, wired to the `ui` subproject as
described above.

`core` and `cli` are built with the JDK 25 toolchain. Their tests run on JUnit
5 (Jupiter + platform launcher) and Spock; byte-buddy and objenesis are on the
test classpath to enable Spock class mocking of concrete types. `core` exposes
shared test fixtures (`java-test-fixtures`: provider test doubles, ServiceLoader
registration, external-provider compiler) that the `cli` tests also consume
via `testFixtures(project(":core"))`. `core` depends on `slf4j-api` only — its
classes log through `groovy.util.logging.Slf4j`, and the Logback backend is
supplied by the `cli` app. `cli` declares `picocli` explicitly because
`groovy-cli-picocli` exposes it as runtime-only while the CLI uses picocli
types directly. The version printed by `plantflow --version` comes from
`plantflow-version.properties`, expanded by `:cli:processResources`.

Quality tooling for `core` and `cli` is configured centrally in the root build
file: CodeNarc 4.0.0, strict (`config/codenarc/rules.groovy` with
`maxPriority1Violations = 0`; test ruleset `config/codenarc/test-rules.groovy`),
JaCoCo with XML+HTML reports (`test` is finalized by `jacocoTestReport`, which
is finalized by the Cobertura conversion `jacocoTestReportToCobertura`), and
Pitest (JUnit 5 plugin, `-FGROOVY`, XML+HTML reports, one thread per available
processor, at least 2). The Pitest extension is set through Groovy
bean-property interop so the root script does not need the plugin's classes on
its compile classpath. See [docs/agents/quality.md](docs/agents/quality.md)
for the subproject-qualified commands. In `cli`, Pitest excludes `main()` — it
only delegates to `execute()` and calls `System.exit`, which cannot be
intercepted in-process on JDK 25 (SecurityManager is permanently disabled);
that path is covered by the forked-JVM test in `PlantFlowCliSpec`.

The `ui` subproject manages its own frontend tooling through Gradle tasks:
`:ui:npmCi` (`npm ci` from the committed lockfile), `:ui:npmUpdateLockfile`
(regenerates the committed `package-lock.json` via `npm install` — run it
whenever dependencies change), `:ui:npmBuild` (`nuxt build` into `ui/.output`),
`:ui:npmPrepare` (generates `.nuxt/tsconfig.json` for editor/TypeScript
support), plus `:ui:dev`, `:ui:start`, `:ui:test`, `:ui:smokeTest` described
below, and `:ui:testCoverage` (`vitest run --coverage`, on demand only —
deliberately not wired into `check`; `:ui:test` stays the gate). The
Gradle-managed Node.js runtime and its npm cache live in the git-ignored
`ui/.gradle/` directory.

`./gradlew :cli:serve` (task group `application`, defined in
`cli/build.gradle.kts`) depends on `:cli:installDist` and then runs the
generated launcher's `serve` subcommand — see [`serve`](#serve) below.

## Web UI (`ui`)

`ui` is a standalone Nuxt 4 + TypeScript app with default server-side
rendering. It needs no globally installed Node.js: the `ui` Gradle subproject
downloads and manages the pinned **Node.js 26.13.1 (LTS "Lithium")** runtime via
the `com.github.node-gradle.node` plugin, and installs the pinned **Nuxt 4.7.0**
(and TypeScript 5.9.3, CodeMirror 6, DOMPurify) reproducibly from the committed
`package-lock.json` (`npm ci`).

The UI has two pages: `/` renders the PlantFlow-branded placeholder card with
an **Open editor** link, and `/editor` is a split view with a CodeMirror 6
source editor (mounted client-only) on the left and a live **Diagram Preview**
on the right. The editor opens with a built-in sample Activity Diagram; every
edit re-renders the preview 300 ms after the last keystroke, and out-of-order
responses are dropped. The preview's SVG is fetched from the UI's own origin
(the Nitro route `POST /api/render` proxies to the Render Server — no CORS) and
sanitised with DOMPurify's SVG profile before it is inserted inline. On a
syntax error (`422`) the last good preview stays and the message and line are
shown below it. Clicking a **Preview Label** in the preview performs **Source
Navigation**: the matching source text (raw, case-sensitive substring match in
the current document) is selected, scrolled into view and highlighted in the
editor; repeated clicks on the same label cycle through all occurrences and
wrap, and the cycle resets on a different label or any edit. Anchor clicks in
the preview are always intercepted, so the page itself never navigates away.

The Diagram Preview therefore needs the Render Server running (default
`http://127.0.0.1:8080`). The `plantflow` launcher is generated by Gradle; it is
not available as a command until you install the CLI distribution. With JDK 25
installed, build the distribution and start the server using its generated
launcher:

```bash
./gradlew :cli:serve                 # installs the distribution if needed, then starts the Render Server
# or explicitly, in two steps:
./gradlew :cli:installDist
cli/build/install/plantflow/bin/plantflow serve
```

On Windows, run `gradlew.bat :cli:serve`, or the two-step variant with
`cli\build\install\plantflow\bin\plantflow.bat serve`. Alternatively, add
`cli/build/install/plantflow/bin` to your `PATH` and run `plantflow serve`.
When the server is down, `/editor` shows a "Render Server unavailable" notice
and retries on the next edit. Point the UI at another Render Server address
through the standard `NUXT_` environment variable (or
`runtimeConfig.plantflowApiUrl` in
`ui/nuxt.config.ts`, default `http://localhost:8080`):

```bash
NUXT_PLANTFLOW_API_URL=http://127.0.0.1:9000 ./gradlew :ui:start
```

Build the production output and run the standalone production server (it is
served independently of the `cli` distribution):

```bash
./gradlew :ui:build                 # managed Node.js + npm ci + nuxt build -> ui/.output (+ HTTP smoke test)
./gradlew :ui:test                  # Vitest unit tests of the pure app/lib modules (also run by :ui:check / build)
./gradlew :ui:start                 # standalone production server on http://localhost:3000
# or directly with the managed runtime's node:
node ui/.output/server/index.mjs    # PORT/HOST env vars override the defaults

curl http://localhost:3000          # placeholder page with the "Open editor" link
curl http://localhost:3000/editor   # /editor page (SSR shell; the editor mounts client-side)
```

`:ui:build` also runs the HTTP smoke test (`:ui:smokeTest`), which boots the production server on a test port and fetches `/`, `/editor` and `POST /api/render` (503 while no Render Server is running). The pure framework-free modules in `ui/app/lib` (the render pipeline and the Source Navigator behind the clickable Preview Labels) are covered by Vitest specs in `ui/test/` — real PlantUML 1.2026.10 SVG fixtures included — run by `:ui:test` (`npm test` = `vitest run`, jsdom environment), which `:ui:check` (and therefore `./gradlew build`) runs and fails on.

For development, `./gradlew :ui:dev` starts the Nuxt development server using
the Gradle-managed Node.js runtime and the locked npm dependencies
(`npm ci` runs automatically first):

```bash
./gradlew :ui:dev                   # starts the Nuxt dev server; stop with Ctrl+C
curl http://localhost:3000          # returns the PlantFlow-branded placeholder page
curl http://localhost:3000/editor   # the /editor page
```

The dev server listens on `http://localhost:3000` by default (override with
the `PORT` and `HOST` environment variables). Generated files
(`node_modules/`, `.nuxt/`, `.output/`, `dist/`) are git-ignored; `clean`
keeps `node_modules` (restorable via `npm ci`). See `ui/AGENTS.md`.

## Command line tool

`./gradlew :cli:installDist` builds the `plantflow` CLI and generates a
launcher script in `cli/build/install/plantflow/bin` (`plantflow` on
Linux/macOS, `plantflow.bat` on Windows). Add that `bin` directory to your
`PATH`, or call the launcher by its full path.

```bash
./gradlew :cli:installDist
cli/build/install/plantflow/bin/plantflow --help     # usage: subcommands and options
cli/build/install/plantflow/bin/plantflow --version  # prints "plantflow <version>"
```

Every subcommand except `serve` takes an Activity Diagram file (`<file.puml>`);
each accepts `--json` to print one pretty-printed JSON document instead of text
(this also applies to error output).

### `validate <file.puml>`

Parses and validates the Activity Diagram and reports structural errors.

```bash
plantflow validate flow.puml
# Diagram is valid: flow.puml        (exit code 0)

plantflow validate flow.puml --json
# {
#   "valid" : true,
#   "errors" : [ ]
# }
```

An invalid diagram exits `1` and lists the errors, in text and JSON alike:

```bash
plantflow validate broken.puml
# Validation error: Diagram must contain 'end' or 'stop'   (exit code 1)

plantflow validate broken.puml --json
# {
#   "valid" : false,
#   "errors" : [ "Diagram must contain 'end' or 'stop'" ]
# }
```

### `inspect <file.puml>`

Prints the compiled net: every Place with its role (Start, End, Decision,
Branch, Merge, ...), every Transition with its kind (Structural, Branch,
Action) and its Guard or action label, the Arcs, and finally the Guard and
action labels the diagram requires. Text output omits the Incidence Matrix;
`--json` includes it for algebraic analysis (ADR-0001).

```bash
plantflow inspect flow.puml
# Places:
#   [0] start (Start)
#   [1] end (End)
#   [2] P_if_1_decision (Decision)
#   ...
# Transitions:
#   [0] T_if_1_to_decision (Structural)
#   [1] T_if_1_yes (Branch, guard: actions['process all'])
#   ...
# Required labels:
#   Guards: !(actions['process all']), actions['process all']
#   Actions: process all, process none
```

```bash
plantflow inspect flow.puml --json
# {
#   "places" : [ {
#     "index" : 0,
#     "label" : "start",
#     "role" : "Start"
#   }, ... ],
#   "transitions" : [ ... ],
#   "arcs" : [ ... ],
#   "requiredGuards" : [ "!(actions['process all'])", "actions['process all']" ],
#   "requiredActions" : [ "process all", "process none" ],
#   "incidenceMatrix" : { ... }
# }
```

### `run <file.puml>`

Executes the diagram from the Start Place to the End Place. Guards and Action
Handlers are supplied by Handler Providers (see below), discovered through
`java.util.ServiceLoader`. Before anything fires, `run` checks every required
Guard and action label against the Handler Registry and reports all missing
labels at once (exit `1`). It then prints the End Place Token(s) — payload,
id and timestamp — and the final Execution Context variables.

```bash
plantflow run flow.puml --classpath providers.jar:libs --token '{"all": true}'
# End Place Token(s):
#   - id: 30ea56e6-44fb-48bc-9e6c-6671d313d3e9
#     timestamp: 2026-11-28T18:27:12.004068241Z
#     payload: [all:true]
# Execution Context:
#   processed: all
```

```bash
plantflow run flow.puml --token '{"all": false}' --json
# {
#   "endTokens" : [ {
#     "id" : "7f8bfa9e-336f-4dad-9eb1-ca409743625b",
#     "timestamp" : "2026-11-28T18:27:17.684291292Z",
#     "payload" : {
#       "all" : false
#     }
#   } ],
#   "context" : {
#     "processed" : "none"
#   }
# }
```

`run` options:

| Option | Description |
| ------ | ----------- |
| `--classpath <path[:path...]>` | Extra jars/directories added to the class loader before Handler Provider discovery, so providers off the launcher's classpath are still found. Multiple entries are separated by the platform path separator: `:` on Unix, `;` on Windows. |
| `--token <json>` | Seed Token payload as inline JSON or `@payload.json` to read it from a file. Default: an empty-payload seed Token. |
| `--context <json>` | Initial Execution Context variables as inline JSON or `@context.json`. Default: an empty Execution Context. |
| `--max-steps <N>` | Stop after `N` Firings (default 10 000), print the current Marking and exit `1`, so an Infinite Loop cannot hang the terminal. |
| `--trace` | Print every Firing in order: the Transition name and the consumed and produced Tokens. With `--json`, the Firings are emitted as a list of records. |

```bash
plantflow run flow.puml --trace
# Firings:
#   [1] T_if_1_to_decision
#       consumed:
#         - id: fd284fa4-d06f-4f50-a7c4-03c193a058bf
#           timestamp: 2026-11-28T18:27:13.086467656Z
#           payload: [all:true]
#       produced:
#         - id: fd284fa4-d06f-4f50-a7c4-03c193a058bf
#           ...
#   [2] T_if_1_yes
#   ...
# End Place Token(s):
#   ...
```

### `serve`

Starts the **Render Server** ([ADR-0013](docs/adr/0013-diagram-preview-rendered-by-cli-render-server.md)):
a long-running HTTP server that renders PlantUML source to SVG, e.g. for the
web UI's Diagram Preview. It uses the JDK's built-in HTTP server and the
MIT-licensed `net.sourceforge.plantuml:plantuml-mit` library (the `cli`
subproject only — `core` has no PlantUML dependency). The server prints its
listening address and runs until interrupted (Ctrl+C triggers a graceful
shutdown).

Render only: no Activity Diagram validation is applied, so any diagram
PlantUML accepts is rendered.

**Defaults:** the server binds to `127.0.0.1:8080` — loopback only, so it is
not reachable from the network unless you explicitly choose another host with
`--host`.

**Sandboxed rendering:** every render runs under PlantUML's `SANDBOX`
security profile, enforced by the server itself in code — not through
environment variables or system properties set by the operator. A diagram
therefore cannot read local files or fetch URLs through `!include`,
`!includeurl` or similar directives, even if the environment sets a more
permissive PlantUML security profile (such an include is refused with `422`).

```bash
./gradlew :cli:serve                 # installDist + plantflow serve, one step
# Render Server listening on http://127.0.0.1:8080

./gradlew :cli:serve -PserveArgs="--host 0.0.0.0 --port 9000"
# custom bind address (overrides the loopback default)

# or explicitly, in two steps:
./gradlew :cli:installDist
cli/build/install/plantflow/bin/plantflow serve
```

The launcher is created by `./gradlew :cli:installDist` (which `:cli:serve`
runs first) and requires JDK 25.
On Windows, use `gradlew.bat :cli:serve`, or the two-step variant with
`cli\build\install\plantflow\bin\plantflow.bat`.
If the distribution's `bin` directory is on your `PATH`, you can use the
shorter `plantflow serve` command.

`serve` options:

| Option | Description |
| ------ | ----------- |
| `--host <host>` | Host the Render Server binds to. Default: `127.0.0.1` (loopback only). |
| `--port <N>` | Port the Render Server binds to. Default: `8080`; `0` picks an ephemeral port. |

#### `POST /api/render`

The render endpoint. Request body: JSON `{"source": "<PlantUML text>"}`
(UTF-8). A request body larger than 1 MiB (1,048,576 bytes) is rejected with
`413` without being rendered.

| Status | Body | Meaning |
| ------ | ---- | ------- |
| `200` | `{"svg": "<svg …>"}` | The rendered PlantUML SVG document. |
| `422` | `{"error": {"line": <1-based line or null>, "message": "<PlantUML error text>"}}` | PlantUML syntax error (also a refused `!include`/`!includeurl` under `SANDBOX`). PlantUML's error image is never returned. |
| `413` | `{"error": {"message": "…"}}` | Request body over 1 MiB (1,048,576 bytes) — rejected without rendering. |
| `400` | `{"error": {"message": "…"}}` | Malformed JSON, or a missing/non-string `source`. |
| `405` | `{"error": {"message": "…"}}` | Any method other than `POST`. |

```bash
curl -s -X POST http://127.0.0.1:8080/api/render \
  -H 'Content-Type: application/json' \
  -d '{"source": "@startuml\nstart\n:Hello world;\nend\n@enduml"}'
# { "svg" : "<svg xmlns=\"http://www.w3.org/2000/svg\" …" }

curl -s -X POST http://127.0.0.1:8080/api/render \
  -H 'Content-Type: application/json' \
  -d '{"source": "@startuml\nstart\n:foo;\n:bar\nend\n@enduml"}'
# { "error" : { "line" : 3, "message" : "Syntax Error? …" } }   (HTTP 422)
```

### Writing a Handler Provider

Handlers come from a **Handler Provider**: an implementation of
`eu.describeit.plantflow.HandlerProvider` with a single
`register(HandlerRegistry)` method that populates the Handler Registry with
Guards and Action Handlers (see
[ADR-0012](core/docs/adr/0012-handler-discovery-via-service-loader.md) and the
[glossary](core/GLOSSARY.md)).

```groovy
import eu.describeit.plantflow.ExecutionContext
import eu.describeit.plantflow.HandlerProvider
import eu.describeit.plantflow.HandlerRegistry
import eu.describeit.plantflow.engine.Token

class DemoProvider implements HandlerProvider {
    @Override
    void register(HandlerRegistry registry) {
        registry.registerGuard("actions['process all']") { ExecutionContext ctx, Token tok ->
            tok.payload['all'] == true
        }.registerAction('process all') { ExecutionContext ctx, Token tok ->
            ctx.set('processed', 'all')
            return tok
        }
    }
}
```

Package the class in a jar (or directory) together with a ServiceLoader
registration file named exactly:

```
META-INF/services/eu.describeit.plantflow.HandlerProvider
```

containing one provider class name per line:

```
demo.DemoProvider
```

Then make it visible to the CLI:

```bash
plantflow run flow.puml --classpath path/to/providers.jar
```

All discovered providers are registered; if two providers register the same
Guard or action label, `run` fails fast (exit `1`) naming the label and both
providers.

### Exit codes

| Code | Meaning |
| ---- | ------- |
| `0` | Success |
| `1` | Invalid diagram, unreadable file, missing or duplicate handler labels, handler failure, or step limit reached |
| `2` | Usage error: unknown or missing subcommand, missing `<file.puml>` argument, an option that does not apply to the subcommand, or malformed `--token`/`--context` JSON |
