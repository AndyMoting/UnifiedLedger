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
            // D-134 D2-D3 / D-136: glass effect layer, pinned exactly per the D2 adoption
            // gate (spec section 3/E-1). D-375 批 3 retired the old HIG glass stack, so the only
            // consumer left is the P8 two-piece encapsulation in theme/glass/Glass.kt (the dock
            // surface) — the artifact stays for it.
            implementation("io.github.kyant0:backdrop:2.0.1")
            // 2026-12-11 界面修订（计划 D2）：Miuix 的组件、主题与玻璃层（Apache-2.0）。
            // miuix-blur 提供 dock 与悬浮钮用的 drawBackdrop / 高光 / 倾斜传感器；miuix-icons 提供图标。
            implementation("top.yukonga.miuix.kmp:miuix-ui:0.9.4")
            implementation("top.yukonga.miuix.kmp:miuix-blur:0.9.4")
            implementation("top.yukonga.miuix.kmp:miuix-icons:0.9.4")
        }

        commonTest.dependencies {
            implementation(kotlin("test"))
        }
    }
}
