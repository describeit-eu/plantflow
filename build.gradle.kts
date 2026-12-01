// Root project: coordinates the subprojects only. It contains no source code.
//   core/ - the workflow-engine library (Groovy 5, JDK 25, Spock specs, test kit)
//   cli/  - the plantflow command-line application depending on core
//   ui/   - the standalone PlantFlow-branded Nuxt UI (Gradle-managed Node.js)
// Shared settings (group, version, repositories, dependency versions) live here
// so the subprojects stay consistent.

plugins {
    // Gives the root project its own build/clean lifecycle tasks so the root
    // build explicitly drives the ui subproject's production build and clean.
    base
}

allprojects {
    group = "eu.describeit"
    version = "1.0-SNAPSHOT"

    repositories {
        mavenCentral()
    }
}

// Shared dependency versions, read by the subprojects via rootProject.extra
val groovyVersion by extra("5.1.2")
val slf4jVersion by extra("2.0.19")
val logbackVersion by extra("1.6.3")
val junitVersion by extra("6.1.3")
val spockVersion by extra("2.4-groovy-5.0")
val jacksonVersion by extra("2.22.2")
val picocliVersion by extra("4.7.7")
// MIT-licensed PlantUML (never the GPL net.sourceforge.plantuml:plantuml artifact);
// used by the cli Render Server only (spec #81, ADR-0013, ticket #83)
val plantumlVersion by extra("1.2026.10")

tasks {
    // The root build builds all three subprojects; make the ui production
    // build (npm ci + nuxt build -> ui/.output) an explicit dependency of the
    // root lifecycle tasks, not just a name-matched task.
    build {
        dependsOn(":ui:build")
    }
    assemble {
        dependsOn(":ui:assemble")
    }
    // Root clean also cleans the generated Nuxt outputs (ui/.nuxt, ui/.output)
    // via :ui:clean, which keeps ui/node_modules (restorable via npm ci).
    clean {
        dependsOn(":ui:clean")
    }
}
