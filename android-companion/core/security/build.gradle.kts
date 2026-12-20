plugins {
    id("com.android.library")

}

android {
    namespace = "com.amr.companion.security"
    compileSdk = 37
    compileSdkMinor = 2
    defaultConfig { minSdk = 33 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

}

dependencies {

    testImplementation(libs.junit)
}
