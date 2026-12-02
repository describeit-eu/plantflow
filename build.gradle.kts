import groovy.lang.GroovyObject
import org.gradle.api.plugins.JavaPluginExtension
import org.gradle.api.plugins.quality.CodeNarc
import org.gradle.api.plugins.quality.CodeNarcExtension
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.provider.SetProperty
import org.gradle.api.tasks.testing.Test
import org.gradle.testing.jacoco.tasks.JacocoReport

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
    id("name.remal.jacoco-to-cobertura") version "2.0.4" apply false
    id("info.solidsoft.pitest") version "1.19.0" apply false
}

allprojects {
    group = "eu.describeit"
    version = "1.0-SNAPSHOT"

    repositories {
        mavenCentral()
    }
}

// Shared dependency versions, read by the subprojects via rootProject.extra
extra.set("groovyVersion", "5.1.2")
extra.set("slf4jVersion", "2.0.19")
extra.set("logbackVersion", "1.6.3")
extra.set("junitVersion", "6.1.3")
extra.set("spockVersion", "2.4-groovy-5.0")
extra.set("jacksonVersion", "2.22.2")
extra.set("picocliVersion", "4.7.7")
// MIT-licensed PlantUML (never the GPL net.sourceforge.plantuml:plantuml artifact);
// used by the cli Render Server only (spec #81, ADR-0013, ticket #83)
extra.set("plantumlVersion", "1.2026.10")

val junitVersion = extra["junitVersion"] as String
val spockVersion = extra["spockVersion"] as String

subprojects {
    val jvmProject = this
    if (name == "core" || name == "cli") {
        plugins.withId("java") {
            jvmProject.extensions.configure<JavaPluginExtension> {
                toolchain.languageVersion.set(JavaLanguageVersion.of(25))
            }

            jvmProject.dependencies.add(
                "testImplementation",
                jvmProject.dependencies.platform("org.junit:junit-bom:$junitVersion")
            )
            jvmProject.dependencies.add("testImplementation", "org.junit.jupiter:junit-jupiter")
            jvmProject.dependencies.add("testRuntimeOnly", "org.junit.platform:junit-platform-launcher")
            jvmProject.dependencies.add(
                "testImplementation",
                jvmProject.dependencies.platform("org.spockframework:spock-bom:$spockVersion")
            )
            jvmProject.dependencies.add("testImplementation", "org.spockframework:spock-core")
            // Enable Spock class mocking for concrete types used in specifications.
            jvmProject.dependencies.add("testImplementation", "net.bytebuddy:byte-buddy:1.15.11")
            jvmProject.dependencies.add("testRuntimeOnly", "org.objenesis:objenesis:3.3")
        }

        plugins.withId("codenarc") {
            jvmProject.extensions.configure<CodeNarcExtension> {
                toolVersion = "4.0.0"
                configFile = rootProject.file("config/codenarc/rules.groovy")
                reportFormat = "console"
                isIgnoreFailures = false
                maxPriority1Violations = 0
                sourceSets = listOf()
            }
            jvmProject.tasks.named<CodeNarc>("codenarcTest") {
                configFile = rootProject.file("config/codenarc/test-rules.groovy")
            }
        }

        @Suppress("UNCHECKED_CAST")
        plugins.withId("info.solidsoft.pitest") {
            // Access the extension through Groovy's bean-property interop so the
            // root script does not need the PIT plugin's class on its compile classpath.
            val pitest = jvmProject.extensions.getByName("pitest") as GroovyObject
            fun <T : Any> pitestProperty(name: String): Property<T> = pitest.getProperty(name) as Property<T>
            fun <T : Any> pitestSetProperty(name: String): SetProperty<T> = pitest.getProperty(name) as SetProperty<T>
            fun <T : Any> pitestListProperty(name: String): ListProperty<T> = pitest.getProperty(name) as ListProperty<T>

            pitestProperty<String>("junit5PluginVersion").set("1.2.3")
            pitestSetProperty<String>("targetClasses").set(setOf("eu.describeit.plantflow.*"))
            pitestSetProperty<String>("targetTests").set(setOf("eu.describeit.plantflow.*"))
            pitestProperty<Int>("threads").set(Runtime.getRuntime().availableProcessors().coerceAtLeast(2))
            pitestListProperty<String>("features").set(listOf("-FGROOVY"))
            pitestSetProperty<String>("outputFormats").set(setOf("XML", "HTML"))
            pitestProperty<Boolean>("timestampedReports").set(false)
        }

        plugins.withId("jacoco") {
            jvmProject.tasks.named<Test>("test") {
                useJUnitPlatform()
                finalizedBy(jvmProject.tasks.named("jacocoTestReport"))
            }
            jvmProject.tasks.named<JacocoReport>("jacocoTestReport") {
                reports {
                    xml.required.set(true)
                    html.required.set(true)
                }
            }
            jvmProject.plugins.withId("name.remal.jacoco-to-cobertura") {
                jvmProject.tasks.named<JacocoReport>("jacocoTestReport") {
                    // The Cobertura conversion consumes JaCoCo's generated XML report.
                    finalizedBy(jvmProject.tasks.named("jacocoTestReportToCobertura"))
                }
            }
        }
    }
}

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
