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
val jacksonVersion = rootProject.extra["jacksonVersion"] as String
val plantumlVersion = rootProject.extra["plantumlVersion"] as String
val spockVersion = rootProject.extra["spockVersion"] as String

dependencies {
  api("org.apache.groovy:groovy:$groovyVersion")
  api("com.fasterxml.jackson.core:jackson-databind:$jacksonVersion")
  api("com.fasterxml.jackson.datatype:jackson-datatype-jsr310:$jacksonVersion")
  api("org.slf4j:slf4j-api:$slf4jVersion")
  api("net.sourceforge.plantuml:plantuml-mit:$plantumlVersion")

  testFixturesApi("org.apache.groovy:groovy:$groovyVersion")
  // RenderSpecSupport (shared with the cli specs) is a Spock Specification base
  testFixturesImplementation(platform("org.spockframework:spock-bom:$spockVersion"))
  testFixturesApi("org.spockframework:spock-core")
}
