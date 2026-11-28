plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "dev.twinshot.capture"
    compileSdk = 35
    defaultConfig {
        minSdk = 26
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
}

tasks.withType<Test>().configureEach {
    systemProperty("twinshot.fonts", rootDir.resolve("../../fonts").canonicalPath)
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-test-junit4")
    implementation("androidx.compose.ui:ui-tooling-data")
    implementation("androidx.activity:activity:1.9.3")
    api("io.github.sergio-sastre.ComposablePreviewScanner:android:0.10.0")
    implementation(project(":twinshot-annotations"))
    // The scanner's annotation info (the @Twinshot screen) is a ClassGraph type.
    implementation("io.github.classgraph:classgraph:4.8.184")

    testImplementation("androidx.compose.foundation:foundation")
    testImplementation("androidx.compose.material3:material3")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.test.ext:junit:1.2.1")
    testImplementation("androidx.compose.ui:ui-test-manifest")
    // The weekly check runs the tests on the latest Compose (-PcomposeBom=<version>), to
    // detect a release that breaks the font replacement before apps update to it.
    findProperty("composeBom")?.let { testRuntimeOnly(platform("androidx.compose:compose-bom:$it")) }
}

// The latest Compose asks for a newer compileSdk than this build uses; that is
// about compiling against it, which the check does not do.
if (findProperty("composeBom") != null) {
    tasks.matching { it.name == "checkDebugUnitTestAarMetadata" }.configureEach { enabled = false }
}
