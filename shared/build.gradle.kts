plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.android.kmp.library)
}

kotlin {
    android {
        namespace = "app.uniplaner.shared"
        compileSdk = 37
        minSdk = 26
    }
    // Same bytecode level as the server and desktop app; otherwise it follows the build JDK and breaks older runtimes.
    jvm { compilerOptions.jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
    // Browser tests run in Karma; karma.config.d/ raises Mocha's 2 s timeout for the sync simulation.
    wasmJs { browser() }

    sourceSets {
        commonMain.dependencies {
            api(libs.kotlinx.serialization.json)
            api(libs.kotlinx.coroutines.core)
            api(libs.ktor.client.core)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.ktor.client.mock)
        }
        // Code for both JVM targets (desktop and Android): java.nio files, CIO engine.
        val jvmSharedMain by creating {
            dependsOn(commonMain.get())
            dependencies { implementation(libs.ktor.client.cio) }
        }
        jvmMain.get().dependsOn(jvmSharedMain)
        androidMain.get().dependsOn(jvmSharedMain)
        wasmJsMain.dependencies { implementation(libs.ktor.client.js) }
    }
}
