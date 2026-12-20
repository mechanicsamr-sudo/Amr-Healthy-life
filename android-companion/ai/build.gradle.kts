plugins {
    id("com.android.library")

}

android {
    namespace = "com.amr.companion.ai"
    compileSdk = 37
    compileSdkMinor = 2
    defaultConfig { minSdk = 33 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

}

dependencies {
    implementation(libs.anthropic.java)
    api(libs.coroutines.android)
    testImplementation(libs.coroutines.test)
    testImplementation(libs.junit)
    testImplementation(libs.json)   // real org.json for JVM unit tests (Android provides it at runtime)
}
