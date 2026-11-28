plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
}

// Only the @Twinshot annotation, for the app's own code; capturing lives in android/capture.
android {
    namespace = "dev.twinshot.annotations"
    compileSdk = 35
    defaultConfig {
        minSdk = 21
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}
