plugins {
  groovy
  application
  jacoco
  codenarc
  id("name.remal.jacoco-to-cobertura")
  id("info.solidsoft.pitest")
}

val groovyVersion = rootProject.extra["groovyVersion"] as String
val slf4jVersion = rootProject.extra["slf4jVersion"] as String
val logbackVersion = rootProject.extra["logbackVersion"] as String
val picocliVersion = rootProject.extra["picocliVersion"] as String
val plantumlVersion = rootProject.extra["plantumlVersion"] as String

application {
  mainClass = "eu.describeit.plantflow.cli.PlantFlowCli"
  applicationName = "plantflow"
}

pitest {
  // main() only delegates to execute() and calls System.exit, which cannot be
  // intercepted in-process on JDK 25 (SecurityManager is permanently disabled);
  // its behaviour is covered by the forked-JVM test in PlantFlowCliSpec.
  excludedMethods.set(listOf("main"))
}

dependencies {
  implementation(project(":core"))

  implementation("org.apache.groovy:groovy:$groovyVersion")
  implementation("org.apache.groovy:groovy-cli-picocli:$groovyVersion")
  // groovy-cli-picocli exposes picocli as runtime-only; the CLI uses picocli types directly
  implementation("info.picocli:picocli:$picocliVersion")

  // Render Server (ticket #83, ADR-0013): MIT-licensed PlantUML, cli only — never
  // in :core and never the GPL net.sourceforge.plantuml:plantuml artifact
  implementation("net.sourceforge.plantuml:plantuml-mit:$plantumlVersion")

  // Logging dependencies
  implementation("org.slf4j:slf4j-api:${slf4jVersion}")
  implementation("ch.qos.logback:logback-classic:${logbackVersion}")

  // Test dependencies
  testImplementation(testFixtures(project(":core")))
}

// Expose the project version to the CLI at runtime (--version)
tasks.processResources {
  val projectVersion = version.toString()
  inputs.property("projectVersion", projectVersion)
  filesMatching("eu/describeit/plantflow/cli/plantflow-version.properties") {
    expand("version" to projectVersion)
  }
}
