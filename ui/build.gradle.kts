import com.github.gradle.node.npm.task.NpmTask
import com.github.gradle.node.task.NodeTask

// ui subproject: standalone PlantFlow-branded Nuxt UI. It owns its frontend
// tooling and uses a Gradle-managed Node.js runtime (com.github.node-gradle.node),
// so no global Node.js installation is required. The production output
// (ui/.output) is served independently of the cli distribution.

plugins {
  base
  id("com.github.node-gradle.node") version "7.1.0"
}

// Pinned compatible current stable versions (2026-11-30): Node.js 26.x LTS
// ("Lithium") managed by Gradle; Nuxt 4.x and TypeScript are pinned in
// package.json and installed reproducibly from the committed package-lock.json.
val nodeLtsVersion = "26.13.1"

node {
  version.set(nodeLtsVersion)
  // Download the managed runtime; use the npm version bundled with it.
  download.set(true)
  // Keep the managed runtime and its npm cache inside the git-ignored .gradle dir.
  workDir.set(file(".gradle/nodejs"))
  npmWorkDir.set(file(".gradle/npm"))
}

tasks {
  // Reproducible dependency install from the committed lockfile (npm ci).
  val npmCi = project.tasks.register<NpmTask>("npmCi") {
    group = "build"
    description = "Installs npm dependencies reproducibly from package-lock.json (npm ci)."
    args.set(listOf("ci", "--no-audit", "--no-fund"))
    inputs.file("package.json")
    inputs.file("package-lock.json")
    outputs.dir("node_modules")
  }

  // Regenerates the committed lockfile (npm install); run when dependencies change.
  project.tasks.register<NpmTask>("npmUpdateLockfile") {
    group = "build"
    description = "Runs npm install to regenerate the committed package-lock.json."
    args.set(listOf("install", "--no-audit", "--no-fund"))
    inputs.file("package.json")
    outputs.file("package-lock.json")
    outputs.dir("node_modules")
  }

  // Production build: nuxt build -> ui/.output (served standalone, not part of cli).
  val npmBuild = project.tasks.register<NpmTask>("npmBuild") {
    group = "build"
    description = "Builds the Nuxt production output into .output/ (nuxt build)."
    args.set(listOf("run", "build"))
    dependsOn(npmCi)
    inputs.file("package.json")
    inputs.file("package-lock.json")
    inputs.file("nuxt.config.ts")
    inputs.file("tsconfig.json")
    inputs.dir("app")
    outputs.dir(".nuxt")
    outputs.dir(".output")
  }

  // Development server (nuxt dev): long-running, stop with Ctrl+C.
  // Serves the UI on http://localhost:3000 (override with PORT/HOST).
  project.tasks.register<NpmTask>("dev") {
    group = "application"
    description = "Starts the Nuxt development server on http://localhost:3000 (nuxt dev)."
    args.set(listOf("run", "dev"))
    dependsOn(npmCi)
  }

  // Generates .nuxt/tsconfig.json for editor/TypeScript support (nuxt prepare).
  project.tasks.register<NpmTask>("npmPrepare") {
    group = "build"
    description = "Generates .nuxt/tsconfig.json for editor and TypeScript support (nuxt prepare)."
    args.set(listOf("run", "prepare"))
    dependsOn(npmCi)
    outputs.dir(".nuxt")
  }

  // Standalone production server: serves ui/.output independently of :cli.
  // Long-running; stop with Ctrl+C. Port via PORT (default 3000), host via HOST.
  project.tasks.register<NodeTask>("start") {
    group = "application"
    description = "Starts the standalone production server (ui/.output/server/index.mjs)."
    script.set(file(".output/server/index.mjs"))
    dependsOn(npmBuild)
  }

  // Vitest unit tests of the pure, framework-free modules in app/lib
  // (ticket #86, spec #81): `npm run test` = `vitest run` in a jsdom
  // environment (see vitest.config.ts and test/). Wired into check, so
  // `./gradlew build` runs the specs and fails when one fails.
  val test = project.tasks.register<NpmTask>("test") {
    group = "verification"
    description = "Runs the Vitest unit tests of the pure app/lib modules (npm run test)."
    args.set(listOf("run", "test"))
    dependsOn(npmCi)
    inputs.file("package.json")
    inputs.file("package-lock.json")
    inputs.file("vitest.config.ts")
    inputs.dir("app/lib")
    inputs.dir("test")
  }

  // Vitest coverage report of the pure app/lib modules (ticket #86):
  // `npm run test:coverage` = `vitest run --coverage` (see vitest.config.ts).
  // Deliberately NOT wired into check — plain `vitest run` (:ui:test) stays
  // the gate; run the report on demand via `./gradlew :ui:testCoverage`.
  project.tasks.register<NpmTask>("testCoverage") {
    group = "verification"
    description = "Runs the Vitest coverage report of the pure app/lib modules (npm run test:coverage). Not part of check."
    args.set(listOf("run", "test:coverage"))
    dependsOn(npmCi)
    inputs.file("package.json")
    inputs.file("package-lock.json")
    inputs.file("vitest.config.ts")
    inputs.dir("app/lib")
    inputs.dir("test")
  }

  // HTTP smoke test of the production build (smoke-test.mjs, run with the
  // Gradle-managed Node.js): boots .output/server/index.mjs on a test port and
  // fetches /, /editor and POST /api/render (503 while no Render Server runs).
  // Wired into check, so :ui:build (and the root build) run it.
  val smokeTest = project.tasks.register<NodeTask>("smokeTest") {
    group = "verification"
    description = "HTTP smoke test: starts the production server and fetches /, /editor and POST /api/render."
    script.set(file("smoke-test.mjs"))
    dependsOn(npmBuild)
    inputs.file("smoke-test.mjs")
  }

  named("check") {
    dependsOn(smokeTest, test)
  }

  assemble {
    dependsOn(npmBuild)
  }

  // Clean generated frontend output but keep node_modules (restorable via npm ci).
  clean {
    delete(".nuxt", ".output")
  }
}
