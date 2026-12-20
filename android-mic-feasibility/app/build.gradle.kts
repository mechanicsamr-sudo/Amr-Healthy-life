plugins {
    id("com.android.application")
}

android {
    namespace = "com.amr.micfeasibility"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.amr.micfeasibility"
        minSdk = 31          // Android 12+: TelephonyCallback, AudioManager mode listener
        targetSdk = 37       // Android 17
        versionCode = 1
        versionName = "1.0-phase1"
    }

    // Test-only signing key, committed on purpose so every rebuild can be
    // installed over the previous one. NOT for any production app.
    signingConfigs {
        create("feasibility") {
            storeFile = file("feasibility-test.keystore")
            storePassword = "feasibility"
            keyAlias = "feasibility"
            keyPassword = "feasibility"
        }
    }

    buildTypes {
        getByName("debug") {
            signingConfig = signingConfigs.getByName("feasibility")
        }
        getByName("release") {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("feasibility")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.20.0")
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}
