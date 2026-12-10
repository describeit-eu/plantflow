plugins {
  groovy
  `java-library`
  `java-test-fixtures`
  jacoco
  codenarc
  id("name.remal.jacoco-to-cobertura")
  id("info.solidsoft.pitest")
}

val groovyVersion = rootProject.extra["groovyVersion"] as String
val slf4jVersion = rootProject.extra["slf4jVersion"] as String
val swaggerUiVersion = rootProject.extra["swaggerUiVersion"] as String
val jacksonVersion = rootProject.extra["jacksonVersion"] as String
val spockVersion = rootProject.extra["spockVersion"] as String

dependencies {
  api(project(":core"))

  api("org.apache.groovy:groovy:$groovyVersion")

  implementation("org.slf4j:slf4j-api:$slf4jVersion")

  // Swagger UI static assets for the Render Server's GET /api/docs/ route (spec #111, ticket #114)
  implementation("org.webjars:swagger-ui:$swaggerUiVersion")

  // RenderServerSpecSupport (shared with the cli serve specs) is a Spock Specification base
  testFixturesApi(testFixtures(project(":core")))
  testFixturesApi("org.apache.groovy:groovy:$groovyVersion")
  testFixturesImplementation(platform("org.spockframework:spock-bom:$spockVersion"))
  testFixturesApi("org.spockframework:spock-core")

  // YAML parsing of the committed OpenAPI document in the contract conformance spec (spec #111, ticket #115)
  testImplementation("com.fasterxml.jackson.dataformat:jackson-dataformat-yaml:$jacksonVersion")
}

tasks.processResources {
  // the Render Server serves the committed API contract byte-identical from the
  // classpath (GET /api/openapi.yaml, /api/schemas/*; spec #111, ticket #114)
  from(rootProject.projectDir.resolve("docs/api")) {
    into("api")
  }
}
