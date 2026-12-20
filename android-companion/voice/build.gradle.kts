plugins {
    id("com.android.library")

}

android {
    namespace = "com.amr.companion.voice"
    compileSdk = 37
    compileSdkMinor = 2
    defaultConfig { minSdk = 33 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

}

dependencies {
    api(libs.coroutines.android)
    testImplementation(libs.coroutines.test)
    testImplementation(libs.junit)
}
