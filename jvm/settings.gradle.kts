pluginManagement {
    // Maven Central first: the Gradle Plugin Portal only mirrors the Kotlin plugin's dependencies, and its mirror has failed to serve them in CI.
    repositories {
        mavenCentral()
        gradlePluginPortal()
    }
}

rootProject.name = "twinshot"

dependencyResolutionManagement {
    repositories { mavenCentral() }
}

// Published as dev.twinshot:twinshot-core (the command line) and the dev.twinshot Gradle plugin.
include(":twinshot-core", ":twinshot-gradle-plugin")
project(":twinshot-core").projectDir = file("core")
project(":twinshot-gradle-plugin").projectDir = file("gradle-plugin")
