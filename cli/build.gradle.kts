plugins {
  groovy
  application
  jacoco
  codenarc
  id("name.remal.jacoco-to-cobertura") version "2.0.4"
  id("info.solidsoft.pitest") version "1.19.0"
}

java {
  toolchain {
    languageVersion = JavaLanguageVersion.of(25)
  }
}

val groovyVersion = rootProject.extra["groovyVersion"] as String
val slf4jVersion = rootProject.extra["slf4jVersion"] as String
val logbackVersion = rootProject.extra["logbackVersion"] as String
val junitVersion = rootProject.extra["junitVersion"] as String
val spockVersion = rootProject.extra["spockVersion"] as String
val picocliVersion = rootProject.extra["picocliVersion"] as String
val plantumlVersion = rootProject.extra["plantumlVersion"] as String

application {
  mainClass = "eu.describeit.plantflow.cli.PlantFlowCli"
  applicationName = "plantflow"
}

codenarc {
  toolVersion = "4.0.0"
  configFile = rootProject.file("config/codenarc/rules.groovy")
  reportFormat = "console"
  isIgnoreFailures = false
  maxPriority1Violations = 0
  sourceSets = listOf()
}

pitest {
  junit5PluginVersion.set("1.2.3")
  // main() only delegates to execute() and calls System.exit, which cannot be
  // intercepted in-process on JDK 25 (SecurityManager is permanently disabled);
  // its behaviour is covered by the forked-JVM test in PlantFlowCliSpec.
  excludedMethods.set(listOf("main"))
  targetClasses.set(listOf("eu.describeit.plantflow.*"))
  targetTests.set(listOf("eu.describeit.plantflow.*"))
  threads.set(Runtime.getRuntime().availableProcessors().coerceAtLeast(2))
  features.set(listOf("-FGROOVY"))
  outputFormats.set(listOf("XML", "HTML"))
  timestampedReports.set(false)
}

tasks.codenarcTest {
  configFile = rootProject.file("config/codenarc/test-rules.groovy")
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
  testImplementation(platform("org.junit:junit-bom:$junitVersion"))
  testImplementation("org.junit.jupiter:junit-jupiter")
  testRuntimeOnly("org.junit.platform:junit-platform-launcher")
  testImplementation(platform("org.spockframework:spock-bom:$spockVersion"))
  testImplementation("org.spockframework:spock-core")
  // enable Spock class mocking (Stub/Mock of concrete classes such as picocli's ParseResult)
  testImplementation("net.bytebuddy:byte-buddy:1.15.11")
  testRuntimeOnly("org.objenesis:objenesis:3.3")
}

// Expose the project version to the CLI at runtime (--version)
tasks.processResources {
  val projectVersion = version.toString()
  inputs.property("projectVersion", projectVersion)
  filesMatching("eu/describeit/plantflow/cli/plantflow-version.properties") {
    expand("version" to projectVersion)
  }
}

tasks.test {
  useJUnitPlatform()
  // Ensure tests run before generating the report, and conversion runs after
  finalizedBy(tasks.jacocoTestReport)
}

tasks.jacocoTestReport {
  reports {
    xml.required.set(true) // Required for the conversion
    html.required.set(true)
  }
  finalizedBy(tasks.jacocoTestReportToCobertura)
}
