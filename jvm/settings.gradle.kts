rootProject.name = "twinshot"

dependencyResolutionManagement {
    repositories { mavenCentral() }
}

// Published as dev.twinshot:twinshot-core (the command line) and the dev.twinshot Gradle plugin.
include(":twinshot-core", ":twinshot-gradle-plugin")
project(":twinshot-core").projectDir = file("core")
project(":twinshot-gradle-plugin").projectDir = file("gradle-plugin")
