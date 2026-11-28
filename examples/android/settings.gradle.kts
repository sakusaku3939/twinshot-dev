pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
    }
}
rootProject.name = "ProfileApp"
include(":app")
include(":twinshot-capture")
project(":twinshot-capture").projectDir = file("../../android/capture")
include(":twinshot-annotations")
project(":twinshot-annotations").projectDir = file("../../android/annotations")
