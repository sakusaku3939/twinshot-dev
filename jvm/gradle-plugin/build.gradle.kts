plugins {
    `java-gradle-plugin`
    kotlin("jvm")
}

group = "dev.twinshot"
version = "0.1.0"

kotlin { jvmToolchain(17) }

gradlePlugin {
    plugins {
        create("twinshot") {
            id = "dev.twinshot"
            implementationClass = "dev.twinshot.gradle.TwinshotPlugin"
        }
    }
}
