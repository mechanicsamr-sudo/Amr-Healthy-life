plugins {
    id("com.android.library")
    id("com.google.devtools.ksp")
}

android {
    namespace = "com.amr.companion.data"
    compileSdk = 37
    compileSdkMinor = 2
    defaultConfig { minSdk = 33 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

}

dependencies {
    api(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    api(libs.datastore.preferences)
    api(libs.coroutines.android)
    implementation(libs.sqlcipher)
    testImplementation(libs.junit)
}

// Room schema history: needed for generated (auto) migrations that keep user data.
ksp { arg("room.schemaLocation", "$projectDir/schemas") }
