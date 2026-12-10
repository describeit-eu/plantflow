import groovy.lang.GroovyObject
import org.gradle.api.plugins.JavaPluginExtension
import org.gradle.api.plugins.quality.CodeNarc
import org.gradle.api.plugins.quality.CodeNarcExtension
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.provider.SetProperty
import org.gradle.api.tasks.testing.Test
import org.gradle.testing.jacoco.tasks.JacocoReport

plugins {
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

extra.set("groovyVersion", "5.1.2")
extra.set("slf4jVersion", "2.0.19")
extra.set("logbackVersion", "1.6.3")
extra.set("junitVersion", "6.1.3")
extra.set("spockVersion", "2.4-groovy-5.0")
extra.set("jacksonVersion", "2.22.2")
extra.set("picocliVersion", "4.7.7")
extra.set("plantumlVersion", "1.2026.10")
extra.set("swaggerUiVersion", "5.36.0")

val junitVersion = extra["junitVersion"] as String
val spockVersion = extra["spockVersion"] as String

subprojects {
    val jvmProject = this
    if (name == "core" || name == "cli" || name == "restapi") {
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
            jvmProject.plugins.withId("java-test-fixtures") {
                jvmProject.tasks.named<CodeNarc>("codenarcTestFixtures") {
                    configFile = rootProject.file("config/codenarc/test-rules.groovy")
                }
            }
        }

        @Suppress("UNCHECKED_CAST")
        plugins.withId("info.solidsoft.pitest") {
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
                    finalizedBy(jvmProject.tasks.named("jacocoTestReportToCobertura"))
                }
            }
        }
    }
}

tasks {
    build {
        dependsOn(":ui:build")
    }
    assemble {
        dependsOn(":ui:assemble")
    }
    clean {
        dependsOn(":ui:clean")
    }
}
