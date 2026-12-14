plugins {
    id("com.android.application")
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

// Optional CI dev-release signing inputs. All four must be present (and the decoded keystore must
// exist) before the debug build is re-signed; otherwise the default debug signing config is kept.
val devKeystorePath =
    providers.environmentVariable("UL_DEV_KEYSTORE_PATH").orNull?.takeIf { path -> path.isNotBlank() }
val devKeystoreFile = devKeystorePath?.let { path -> file(path) }
val devKeystorePassword = providers.environmentVariable("UL_DEV_KEYSTORE_PASSWORD").orNull
val devKeyAlias = providers.environmentVariable("UL_DEV_KEY_ALIAS").orNull
val devKeyPassword = providers.environmentVariable("UL_DEV_KEY_PASSWORD").orNull

android {
    namespace = "com.unifiedledger.android"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.unifiedledger.android"
        minSdk = 34
        targetSdk = 37
        // P5-04.5-FOUND-001 T-C: instrumented fail-closed evidence runs as a manual gate on the
        // managed emulator (CI keeps zero connectedAndroidTest); test-only configuration.
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // Optional CI dev-release overrides; local builds keep the defaults when the properties
        // are absent. The workflow passes both through `-PulVersionCode` / `-PulVersionName`.
        versionCode = providers.gradleProperty("ulVersionCode").map(String::toInt).getOrElse(1)
        versionName = providers.gradleProperty("ulVersionName").getOrElse("0.1.0-dev")
    }

    // Shared pure test helpers are exercised by JVM negatives and the device chain.
    sourceSets.getByName("test").kotlin.srcDir("src/scaleTest/kotlin")
    sourceSets.getByName("androidTest").kotlin.srcDir("src/scaleTest/kotlin")

    // AGP 9 built-in Kotlin (no org.jetbrains.kotlin.android): the Kotlin jvmTarget
    // defaults to android.compileOptions.targetCompatibility; align both with JDK 21.
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    // CI dev releases only: when all four signing values are present and the decoded keystore
    // exists, sign the debug APK with it. Local builds and standard CI leave `debug.signingConfig`
    // untouched, so the ordinary debug signing behaviour stays exactly as before.
    if (
        devKeystoreFile != null &&
        devKeystoreFile.exists() &&
        !devKeystorePassword.isNullOrBlank() &&
        !devKeyAlias.isNullOrBlank() &&
        !devKeyPassword.isNullOrBlank()
    ) {
        signingConfigs.create("devRelease") {
            storeFile = devKeystoreFile
            storePassword = devKeystorePassword
            keyAlias = devKeyAlias
            keyPassword = devKeyPassword
        }
        buildTypes.getByName("debug").signingConfig = signingConfigs.getByName("devRelease")
    }
}

dependencies {
    implementation(project(":app-ui"))
    implementation(project(":ledger-application"))
    implementation(project(":ledger-data"))
    // F-2 analog (IMP-11): the composition root consumes the Android system SQLite driver
    // itself; ledger-data declares it as implementation and does not expose it to consumers.
    implementation("app.cash.sqldelight:android-driver:2.3.2")
    // P7-07 07.D (D-184): the budget config-reader lambda adapts the application port whose
    // invoke signature carries kotlinx.datetime.YearMonth; the artifact is already in the repo
    // (application/app-ui), this only puts it on THIS module's main classpath.
    implementation("org.jetbrains.kotlinx:kotlinx-datetime:0.8.0")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation(compose.runtime)
    // D-128: compose.foundation supplies Box/fillMaxSize/statusBarsPadding for the root status bar padding.
    implementation(compose.foundation)

    // Debug-only Compose preview tooling for the core-screen gallery
    // (`app-ui`'s `HigScreenPreviewGallery` and the `@Preview` entry points in `src/debug`).
    debugImplementation(compose.uiTooling)
    debugImplementation(compose.preview)

    // P5-04.4 S2/S3: JVM unit tests for AndroidStartupController (no Robolectric; the
    // controller's ledger-open lambda and log channel are injected, so no Android framework
    // is needed at test time). Standard Kotlin test over the JUnit runner only.
    testImplementation(kotlin("test-junit"))

    // P5-04.5-FOUND-001 T-C: smallest instrumented-test set (runner brings monitor +
    // JUnit4; ext:junit brings the AndroidJUnit4 runner class). Deviation against the D-132
    // zero-new-dependencies clause is disclosed for reviewer adjudication: these are
    // androidTestImplementation-scoped test-only artifacts and never enter the product build.
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
}
