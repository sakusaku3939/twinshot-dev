plugins {
    `java-gradle-plugin`
    kotlin("jvm")
}

kotlin { jvmToolchain(17) }

gradlePlugin {
    plugins {
        create("twinshot") {
            id = "dev.twinshot"
            implementationClass = "dev.twinshot.gradle.TwinshotPlugin"
        }
    }
}

tasks.processResources {
    val version = project.version.toString()
    inputs.property("version", version)
    filesMatching("**/version.properties") { expand("version" to version) }
}
