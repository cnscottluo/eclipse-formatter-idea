import org.jetbrains.changelog.Changelog
import org.jetbrains.intellij.platform.gradle.TestFrameworkType
import org.jetbrains.kotlin.gradle.dsl.JvmDefaultMode

fun properties(key: String) = providers.gradleProperty(key)

plugins {
    id("java")
    id("org.jetbrains.kotlin.jvm") version "2.2.21"
    id("org.jetbrains.intellij.platform") version "2.18.1"
    id("org.jetbrains.changelog") version "2.5.0"
}

group = properties("pluginGroup").get()
version = properties("pluginVersion").get()

kotlin {
    jvmToolchain(21)
    compilerOptions {
        jvmDefault = JvmDefaultMode.NO_COMPATIBILITY
    }
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(21)
    }
}

val eclipseJdt: Configuration by configurations.creating {
    isCanBeConsumed = false
    isCanBeResolved = true
    isTransitive = true
}

val googleJavaFormat: Configuration by configurations.creating {
    isCanBeConsumed = false
    isCanBeResolved = true
    isTransitive = true
}

val eclipseJdtDir = layout.buildDirectory.dir("eclipse-jdt")
val googleJavaFormatDir = layout.buildDirectory.dir("google-java-format")

repositories {
    mavenCentral()
    intellijPlatform {
        defaultRepositories()
    }
}

dependencies {
    intellijPlatform {
        val localPath = properties("platformLocalPath")
        if (localPath.isPresent && localPath.get().isNotBlank()) {
            local(localPath)
        } else {
            intellijIdea(properties("platformVersion"))
        }
        bundledPlugin("com.intellij.java")
        testFramework(TestFrameworkType.Platform)
        testFramework(TestFrameworkType.JUnit5)
    }

    eclipseJdt("org.eclipse.jdt:org.eclipse.jdt.core:${properties("eclipseJdtVersion").get()}")
    eclipseJdt("org.eclipse.platform:org.eclipse.jface.text:3.29.0")
    googleJavaFormat("com.google.googlejavaformat:google-java-format:1.28.0")
    implementation("com.diffplug.spotless:spotless-lib:4.9.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.junit.jupiter:junit-jupiter:5.12.2")
    testImplementation("org.mybatis:mybatis:3.5.19")
    testRuntimeOnly("org.xerial:sqlite-jdbc:3.50.3.0")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

intellijPlatform {
    pluginConfiguration {
        id = properties("pluginId")
        name = "Eclipse Code Formatter"
        version = properties("pluginVersion")
        ideaVersion {
            sinceBuild = properties("pluginSinceBuild")
            untilBuild = provider { null }
        }
        changeNotes = providers.provider {
            with(changelog) {
                renderItem(
                    (getOrNull(properties("pluginVersion").get()) ?: getUnreleased())
                        .withHeader(false)
                        .withEmptySections(false),
                    Changelog.OutputType.HTML,
                )
            }
        }
    }

    pluginVerification {
        ides {
            recommended()
        }
    }

    signing {
        certificateChain = providers.environmentVariable("CERTIFICATE_CHAIN")
        privateKey = providers.environmentVariable("PRIVATE_KEY")
        password = providers.environmentVariable("PRIVATE_KEY_PASSWORD")
    }

    publishing {
        token = providers.environmentVariable("PUBLISH_TOKEN")
        channels = provider { listOf("default") }
    }
}

changelog {
    groups.empty()
    repositoryUrl = properties("pluginRepositoryUrl")
}

val syncEclipseJdt by tasks.registering(Sync::class) {
    from(eclipseJdt)
    into(eclipseJdtDir)
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
}

val syncGoogleJavaFormat by tasks.registering(Sync::class) {
    from(googleJavaFormat)
    into(googleJavaFormatDir)
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
}

tasks {
    withType<JavaCompile>().configureEach {
        options.encoding = "UTF-8"
    }

    test {
        useJUnitPlatform()
        dependsOn(syncEclipseJdt, syncGoogleJavaFormat)
        systemProperty("eclipse.jdt.home", eclipseJdtDir.get().asFile.absolutePath)
        systemProperty("google.java.format.home", googleJavaFormatDir.get().asFile.absolutePath)
    }

    prepareSandbox {
        dependsOn(syncEclipseJdt, syncGoogleJavaFormat)
        from(eclipseJdtDir) {
            into("eclipse-formatter-idea/lib/eclipse-jdt")
        }
        from(googleJavaFormatDir) {
            into("eclipse-formatter-idea/lib/google-java-format")
        }
        from(files("LICENSE", "NOTICE", "THIRD_PARTY_LICENSES.md")) {
            into("eclipse-formatter-idea")
        }
    }

    buildSearchableOptions {
        enabled = false
    }

    wrapper {
        gradleVersion = "9.3.1"
    }

    named<JavaExec>("runIde") {
        args(layout.projectDirectory.dir("demo-project").asFile.absolutePath)
        jvmArgs("-Didea.trust.all.projects=true")
    }
}
