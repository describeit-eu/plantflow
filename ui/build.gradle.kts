import com.github.gradle.node.npm.task.NpmTask
import com.github.gradle.node.task.NodeTask

plugins {
  base
  id("com.github.node-gradle.node") version "7.1.0"
}

val nodeLtsVersion = "26.13.1"

node {
  version.set(nodeLtsVersion)
  download.set(true)
  workDir.set(file(".gradle/nodejs"))
  npmWorkDir.set(file(".gradle/npm"))
}

tasks {
  val copyExampleDiagrams = project.tasks.register<Copy>("copyExampleDiagrams") {
    group = "build"
    description = "Copies core/src/test/data/puml/*.puml into app/examples/ so the Nuxt build and tests bundle them as editor examples."
    from(file("../core/src/test/data/puml"))
    include("*.puml")
    into("app/examples")
    inputs.dir("../core/src/test/data/puml")
    outputs.dir("app/examples")
  }

  val npmCi = project.tasks.register<NpmTask>("npmCi") {
    group = "build"
    description = "Installs npm dependencies reproducibly from package-lock.json (npm ci)."
    args.set(listOf("ci", "--no-audit", "--no-fund"))
    inputs.file("package.json")
    inputs.file("package-lock.json")
    outputs.dir("node_modules")
  }

  project.tasks.register<NpmTask>("npmUpdateLockfile") {
    group = "build"
    description = "Runs npm install to regenerate the committed package-lock.json."
    args.set(listOf("install", "--no-audit", "--no-fund"))
    inputs.file("package.json")
    outputs.file("package-lock.json")
    outputs.dir("node_modules")
  }

  val npmBuild = project.tasks.register<NpmTask>("npmBuild") {
    group = "build"
    description = "Builds the Nuxt production output into .output/ (nuxt build)."
    args.set(listOf("run", "build"))
    dependsOn(npmCi, copyExampleDiagrams)
    inputs.file("package.json")
    inputs.file("package-lock.json")
    inputs.file("nuxt.config.ts")
    inputs.file("tsconfig.json")
    inputs.dir("app")
    outputs.dir(".nuxt")
    outputs.dir(".output")
  }

  project.tasks.register<NpmTask>("dev") {
    group = "application"
    description = "Starts the Nuxt development server on http://localhost:3000 (nuxt dev)."
    args.set(listOf("run", "dev"))
    dependsOn(npmCi, copyExampleDiagrams)
  }

  project.tasks.register<NpmTask>("npmPrepare") {
    group = "build"
    description = "Generates .nuxt/tsconfig.json for editor and TypeScript support (nuxt prepare)."
    args.set(listOf("run", "prepare"))
    dependsOn(npmCi)
    outputs.dir(".nuxt")
  }

  project.tasks.register<NodeTask>("start") {
    group = "application"
    description = "Starts the standalone production server (ui/.output/server/index.mjs)."
    script.set(file(".output/server/index.mjs"))
    dependsOn(npmBuild)
  }

  val lint = project.tasks.register<NpmTask>("lint") {
    group = "verification"
    description = "Runs the no-comments ratchet lint (npm run lint): fails when comment lines exceed lint/no-comments-baseline.json."
    args.set(listOf("run", "lint"))
    dependsOn(npmCi, copyExampleDiagrams)
    inputs.file("package.json")
    inputs.dir("app")
    inputs.dir("server")
    inputs.dir("test")
    inputs.file("lint/no-comments.mjs")
    inputs.file("lint/no-comments-baseline.json")
    inputs.file("nuxt.config.ts")
    inputs.file("vitest.config.ts")
  }

  val test = project.tasks.register<NpmTask>("test") {
    group = "verification"
    description = "Runs the Vitest unit tests of the pure app/lib modules (npm run test)."
    args.set(listOf("run", "test"))
    dependsOn(npmCi, copyExampleDiagrams)
    inputs.file("package.json")
    inputs.file("package-lock.json")
    inputs.file("vitest.config.ts")
    inputs.dir("app/lib")
    inputs.dir("test")
  }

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

  val smokeTest = project.tasks.register<NodeTask>("smokeTest") {
    group = "verification"
    description = "HTTP smoke test: starts the production server and fetches /, /editor and POST /api/diagram/render, /api/diagram/explain, /api/petrinet/render."
    script.set(file("smoke-test.mjs"))
    dependsOn(npmBuild)
    inputs.file("smoke-test.mjs")
  }

  named("check") {
    dependsOn(smokeTest, test, lint)
  }

  assemble {
    dependsOn(npmBuild)
  }

  clean {
    delete(".nuxt", ".output", "app/examples")
  }
}
