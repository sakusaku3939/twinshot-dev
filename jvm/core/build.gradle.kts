plugins {
    kotlin("jvm")
    kotlin("plugin.serialization")
    application
}

kotlin { jvmToolchain(17) }

dependencies {
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")
    implementation("org.tomlj:tomlj:1.1.1")
    testImplementation(kotlin("test"))
}

application {
    applicationName = "twinshot"
    mainClass.set("dev.twinshot.CliKt")
    applicationDefaultJvmArgs = listOf("-Xmx4g", "-Djava.awt.headless=true")
}

tasks.processResources {
    val version = project.version.toString()
    inputs.property("version", version)
    filesMatching("**/version.properties") { expand("version" to version) }
}

tasks.test {
    useJUnitPlatform()
    maxHeapSize = "4g"
    systemProperty("java.awt.headless", "true")
}
