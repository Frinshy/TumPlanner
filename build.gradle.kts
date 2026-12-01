plugins {
    alias(libs.plugins.kotlin.multiplatform) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.compose) apply false
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.kmp.library) apply false
    alias(libs.plugins.ktlint) apply false
    alias(libs.plugins.detekt) apply false
}

/**
 * One version for the apps and the server: `app.version` from gradle.properties. CI builds of `main` set `APP_BUILD`
 * and get `-dev.<APP_BUILD>`; release builds from a version tag also set `APP_RELEASE=true` and keep the plain version.
 */
val appVersion by extra(
    providers.gradleProperty("app.version").get().let { base ->
        val build = providers.environmentVariable("APP_BUILD").orNull?.takeIf { it.isNotBlank() }
        val release = providers.environmentVariable("APP_RELEASE").orNull == "true"
        if (build != null && !release) "$base-dev.$build" else base
    },
)

subprojects {
    apply(plugin = "org.jlleitschuh.gradle.ktlint")
    apply(plugin = "dev.detekt")

    // Generated sources (e.g. AppConfig) are not ours to format.
    extensions.configure<org.jlleitschuh.gradle.ktlint.KtlintExtension> {
        filter { exclude { it.file.path.contains("/build/generated/") } }
    }

    extensions.configure<dev.detekt.gradle.extensions.DetektExtension> {
        buildUponDefaultConfig = true
        config.setFrom(rootProject.file("config/detekt/detekt.yml"))
        allRules = false
    }

    // Warnings as errors for every Kotlin target.
    tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompilationTask<*>>().configureEach {
        compilerOptions.allWarningsAsErrors.set(true)
    }
}
