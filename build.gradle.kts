plugins {
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.serialization) apply false
}

subprojects {
    repositories {
        mavenCentral()
    }
    // Don't use jvmToolchain — that would have Gradle fetch/manage a JDK behind the scenes.
    // Instead pin both javac and kotlinc to JVM 25 bytecode and rely on the user having JDK 25
    // installed (see ../install_dependencies.sh for the supported way to provision it).
    plugins.withId("org.jetbrains.kotlin.jvm") {
        extensions.configure<JavaPluginExtension>("java") {
            sourceCompatibility = JavaVersion.VERSION_25
            targetCompatibility = JavaVersion.VERSION_25
        }
        extensions.configure<org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension>("kotlin") {
            compilerOptions {
                jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_25)
            }
        }
        // Standard test deps + JUnit5 for every Kotlin module. Add `testImplementation` of
        // domain-specific helpers (kotlinx-serialization, etc.) per module if needed.
        dependencies {
            "testImplementation"(rootProject.libs.kotlin.test)
            "testImplementation"(rootProject.libs.kotlin.test.junit5)
            "testImplementation"(rootProject.libs.junit.jupiter)
            "testRuntimeOnly"(rootProject.libs.junit.platform.launcher)
            "testImplementation"(rootProject.libs.assertk)
        }
        tasks.withType<Test> {
            useJUnitPlatform()
        }
    }
}

// Surface the version catalog at the root project for the subprojects block above.
val Project.libs: org.gradle.accessors.dm.LibrariesForLibs
    get() = the()
