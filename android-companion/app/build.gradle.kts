plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.amr.companion"
    compileSdk = 37
    compileSdkMinor = 2

    defaultConfig {
        applicationId = "com.amr.companion"
        minSdk = 33            // Android 13+: per-app language (LocaleManager)
        targetSdk = 37         // Android 17
        versionCode = 5
        versionName = "0.5.0-phase5"
        // The S25 Ultra and all current flagship phones are 64-bit ARM; this keeps
        // the SQLCipher native library small (other ABIs are dropped).
        ndk { abiFilters += "arm64-v8a" }
    }

    // Test-only signing key, committed on purpose so rebuilt APKs install over
    // the previous one. Never use it for a released app.
    signingConfigs {
        create("companionTest") {
            storeFile = rootProject.file("companion-test.keystore")
            storePassword = "feasibility"
            keyAlias = "feasibility"
            keyPassword = "feasibility"
        }
    }
    buildTypes {
        getByName("debug") { signingConfig = signingConfigs.getByName("companionTest") }
        getByName("release") {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("companionTest")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }
    androidResources { localeFilters += listOf("en", "ar") }
    packaging {
        dex.useLegacyPackaging = true   // compress dex: smaller file to copy to the phone
        resources.excludes += setOf("META-INF/DEPENDENCIES", "META-INF/LICENSE*", "META-INF/NOTICE*", "META-INF/*.kotlin_module", "META-INF/versions/9/previous-compilation-data.bin", "META-INF/native-image/**")
    }
}

dependencies {
    implementation(project(":core:security"))
    implementation(project(":core:data"))
    implementation(project(":ai"))
    implementation(project(":voice"))

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.navigation.compose)
    implementation(libs.core.ktx)

    testImplementation(libs.junit)
}
