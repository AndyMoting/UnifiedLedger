import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    kotlin("multiplatform")
    id("com.android.kotlin.multiplatform.library")
    id("org.jetbrains.compose")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jlleitschuh.gradle.ktlint")
}

ktlint {
    filter {
        exclude("**/build/**")
        // Patterns apply relative to each source-directory root, so a literal
        // "**/build/**" does not reach generated sources (their root is already
        // inside build/). Match the absolute path to exclude build/generated.
        exclude {
            it.file.absolutePath
                .replace('\\', '/')
                .contains("/build/")
        }
    }
}

kotlin {
    jvmToolchain(21)

    jvm {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_21)
        }
    }

    android {
        namespace = "com.unifiedledger.ui"
        minSdk = 34
        compileSdk = 37
    }

    sourceSets {
        commonMain.dependencies {
            api(project(":ledger-application"))
            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.material3)
            // D-374 section 8.1: the motion tokens name the shared curve and the durations through
            // `androidx.compose.animation.core` (Easing/CubicBezierEasing/LinearEasing). Same Compose
            // release, no third-party artifact.
            implementation(compose.animation)
            // D-131 R2: fixed Asia/Shanghai TimeZone/LocalDateTime conversion for the
            // occurred-at picker and the confirmation display (spec 3.1; the only new
            // direct dependency of this batch).
            implementation("org.jetbrains.kotlinx:kotlinx-datetime:0.8.0")
            implementation("io.github.feice11:mochi-compose:0.7.0")
            implementation("io.github.feice11:mochi-ios:0.7.0")
            implementation("io.github.feice11:mochi-nothing:0.7.0")
            implementation("io.github.feice11:mochi-icons:0.7.0")
        }

        commonTest.dependencies {
            implementation(kotlin("test"))
        }

        jvmTest.dependencies {
            // Headless Compose scene tests for pointer/keyboard/accessibility activation
            // need the desktop Skiko runtime on the JVM test classpath.
            implementation(compose.desktop.currentOs)
        }
    }
}
