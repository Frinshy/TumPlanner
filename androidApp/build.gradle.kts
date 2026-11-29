plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose)
}

/** CI build number (`APP_BUILD`); becomes the versionCode so each CI APK installs as an update over the last. */
val appBuild = providers.environmentVariable("APP_BUILD").orNull?.toIntOrNull()

/** Release signing key from the environment (CI secrets). Without it, release builds use the debug key. */
val releaseKeystore = providers.environmentVariable("ANDROID_KEYSTORE_PATH").orNull

android {
    namespace = "app.tumplanner"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }
    defaultConfig {
        applicationId = "app.tumplanner"
        minSdk = 26
        targetSdk = 36
        versionCode = appBuild ?: 1
        // Same as BuildInfo.VERSION (shared/build.gradle.kts).
        versionName = providers.gradleProperty("app.version").get().let { if (appBuild != null) "$it-dev.$appBuild" else it }
    }
    signingConfigs {
        if (releaseKeystore != null) {
            create("release") {
                storeFile = file(releaseKeystore)
                storePassword = providers.environmentVariable("ANDROID_KEYSTORE_PASSWORD").get()
                keyAlias = providers.environmentVariable("ANDROID_KEY_ALIAS").get()
                keyPassword = providers.environmentVariable("ANDROID_KEY_PASSWORD").get()
            }
        }
    }
    buildTypes {
        // Debug builds run Compose interpreted and with debug checks: they stutter on real phones. Use
        // `./gradlew :androidApp:installRelease` to judge performance; it is not debuggable, so ART compiles it
        // ahead of time with the baseline profiles the Compose libraries ship. Signed with the debug key for local
        // installs; swap in a real signing config before publishing.
        // CI signs with the release key from ANDROID_KEYSTORE_* when those are set.
        release {
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
            isMinifyEnabled = false
        }
    }
}

dependencies {
    implementation(project(":composeApp"))
    implementation(libs.androidx.activity.compose)
    implementation(libs.glance.appwidget)
}
