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
val swaggerUiVersion = rootProject.extra["swaggerUiVersion"] as String
val jacksonVersion = rootProject.extra["jacksonVersion"] as String

application {
  mainClass = "eu.describeit.plantflow.cli.PlantFlowCli"
  applicationName = "plantflow"
}

pitest {
  excludedMethods.set(listOf("main"))
}

dependencies {
  implementation(project(":core"))

  implementation("org.apache.groovy:groovy:$groovyVersion")
  implementation("org.apache.groovy:groovy-cli-picocli:$groovyVersion")
  implementation("info.picocli:picocli:$picocliVersion")

  implementation("net.sourceforge.plantuml:plantuml-mit:$plantumlVersion")

  // Swagger UI static assets for the Render Server's GET /api/docs/ route (spec #111, ticket #114)
  implementation("org.webjars:swagger-ui:$swaggerUiVersion")

  implementation("org.slf4j:slf4j-api:${slf4jVersion}")
  implementation("ch.qos.logback:logback-classic:${logbackVersion}")

  testImplementation(testFixtures(project(":core")))

  // YAML parsing of the committed OpenAPI document in the contract conformance spec (spec #111, ticket #115)
  testImplementation("com.fasterxml.jackson.dataformat:jackson-dataformat-yaml:$jacksonVersion")
}

tasks.processResources {
  val projectVersion = version.toString()
  inputs.property("projectVersion", projectVersion)
  filesMatching("eu/describeit/plantflow/cli/plantflow-version.properties") {
    expand("version" to projectVersion)
  }
  // the Render Server serves the committed API contract byte-identical from the
  // classpath (GET /api/openapi.yaml, /api/schemas/*; spec #111, ticket #114)
  from(rootProject.projectDir.resolve("docs/api")) {
    into("api")
  }
}

val serveLauncher = layout.buildDirectory.file(
  "install/plantflow/bin/plantflow${if (System.getProperty("os.name").startsWith("Windows")) ".bat" else ""}"
)
val serveArgs = (findProperty("serveArgs") as String?)
  ?.split(Regex("\\s+"))
  ?.filter { it.isNotBlank() }
  ?: emptyList<String>()
tasks.register<Exec>("serve") {
  group = "application"
  description = "Installs the plantflow distribution and starts the Render Server (plantflow serve, default http://127.0.0.1:8080); stop with Ctrl+C."
  dependsOn("installDist")
  if (System.getProperty("os.name").startsWith("Windows")) {
    commandLine("cmd", "/c", serveLauncher.get().asFile.absolutePath, "serve", *serveArgs.toTypedArray())
  } else {
    commandLine(serveLauncher.get().asFile.absolutePath, "serve", *serveArgs.toTypedArray())
  }
}
