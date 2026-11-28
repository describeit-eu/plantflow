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

val groovyVersion  = "5.1.2"
val slf4jVersion   = "2.0.19"
val logbackVersion = "1.6.3"
val junitVersion   = "6.1.3"
val spockVersion   = "2.4-groovy-5.0"
val jacksonVersion = "2.22.2"
val picocliVersion = "4.7.7"

group = "eu.describeit"
version = "1.0-SNAPSHOT"

application {
  mainClass = "eu.describeit.plantflow.cli.PlantFlowCli"
  applicationName = "plantflow"
}

repositories {
  mavenCentral()
}

codenarc {
  toolVersion = "4.0.0"
  configFile = file("${rootProject.projectDir}/config/codenarc/rules.groovy")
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
  configFile = file("${rootProject.projectDir}/config/codenarc/test-rules.groovy")
}

dependencies {
  implementation("org.apache.groovy:groovy:$groovyVersion")
  implementation("org.apache.groovy:groovy-cli-picocli:$groovyVersion")
  // groovy-cli-picocli exposes picocli as runtime-only; the CLI uses picocli types directly
  implementation("info.picocli:picocli:$picocliVersion")
  implementation("com.fasterxml.jackson.core:jackson-databind:$jacksonVersion")
  implementation("com.fasterxml.jackson.datatype:jackson-datatype-jsr310:$jacksonVersion")

  // Logging dependencies
  implementation("org.slf4j:slf4j-api:${slf4jVersion}")
  implementation("ch.qos.logback:logback-classic:${logbackVersion}")

  // Test dependencies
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
