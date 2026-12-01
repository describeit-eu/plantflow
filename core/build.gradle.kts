plugins {
  groovy
  `java-library`
  `java-test-fixtures`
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
val junitVersion = rootProject.extra["junitVersion"] as String
val spockVersion = rootProject.extra["spockVersion"] as String
val jacksonVersion = rootProject.extra["jacksonVersion"] as String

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
  api("org.apache.groovy:groovy:$groovyVersion")
  api("com.fasterxml.jackson.core:jackson-databind:$jacksonVersion")
  api("com.fasterxml.jackson.datatype:jackson-datatype-jsr310:$jacksonVersion")
  // core classes use groovy.util.logging.Slf4j; the backend (logback) is supplied by the cli app
  api("org.slf4j:slf4j-api:$slf4jVersion")

  // Test dependencies
  testImplementation(platform("org.junit:junit-bom:$junitVersion"))
  testImplementation("org.junit.jupiter:junit-jupiter")
  testRuntimeOnly("org.junit.platform:junit-platform-launcher")
  testImplementation(platform("org.spockframework:spock-bom:$spockVersion"))
  testImplementation("org.spockframework:spock-core")
  // enable Spock class mocking (Stub/Mock of concrete classes)
  testImplementation("net.bytebuddy:byte-buddy:1.15.11")
  testRuntimeOnly("org.objenesis:objenesis:3.3")

  // Shared test fixtures (provider test doubles, service registration, external-provider compiler)
  testFixturesApi("org.apache.groovy:groovy:$groovyVersion")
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
