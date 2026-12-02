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

dependencies {
  api("org.apache.groovy:groovy:$groovyVersion")
  api("com.fasterxml.jackson.core:jackson-databind:$jacksonVersion")
  api("com.fasterxml.jackson.datatype:jackson-datatype-jsr310:$jacksonVersion")
  api("org.slf4j:slf4j-api:$slf4jVersion")

  testFixturesApi("org.apache.groovy:groovy:$groovyVersion")
}
