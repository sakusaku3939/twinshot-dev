package dev.twinshot.gradle

import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.JavaExec

/**
 * Adds `twinshotCompare`, which runs `twinshot compare` on two capture
 * directories (for example the Robolectric captures of this project and the
 * iOS captures copied next to them) and writes the report.
 */
abstract class TwinshotExtension {
    /** Reference capture directory (one subdirectory per screen), e.g. the Android captures. */
    abstract val base: DirectoryProperty
    /** Capture directory to check, laid out like [base], e.g. the iOS captures. */
    abstract val target: DirectoryProperty
    /** Approvals directory to honor (optional). */
    abstract val approvals: DirectoryProperty
    /** `twinshot.toml` with tolerances (optional). */
    abstract val config: RegularFileProperty
    /** Report directory; defaults to `build/twinshot`. */
    abstract val out: DirectoryProperty
    /** Also write `report.html`; defaults to true. */
    abstract val html: Property<Boolean>
    /** Only these screens (all when empty). */
    abstract val screens: ListProperty<String>
}

class TwinshotPlugin : Plugin<Project> {
    override fun apply(project: Project) {
        val extension = project.extensions.create("twinshot", TwinshotExtension::class.java)
        extension.out.convention(project.layout.buildDirectory.dir("twinshot"))
        extension.html.convention(true)
        val version = TwinshotPlugin::class.java.`package`.implementationVersion ?: VERSION
        val classpath = project.configurations.create("twinshot") {
            it.isCanBeConsumed = false
            it.isCanBeResolved = true
            it.isVisible = false
            it.description = "The twinshot command line"
            it.defaultDependencies { deps -> deps.add(project.dependencies.create("dev.twinshot:twinshot-core:$version")) }
        }
        project.tasks.register("twinshotCompare", JavaExec::class.java) { task ->
            task.group = "verification"
            task.description = "Compares the target screen captures with the base captures (fails on open findings)."
            task.classpath = classpath
            task.mainClass.set("dev.twinshot.CliKt")
            task.maxHeapSize = "4g"
            task.systemProperty("java.awt.headless", "true")
            task.argumentProviders.add {
                buildList {
                    add("compare")
                    add(extension.base.get().asFile.path)
                    add(extension.target.get().asFile.path)
                    add("--out")
                    add(extension.out.get().asFile.path)
                    if (extension.html.get()) add("--html")
                    if (extension.approvals.isPresent) { add("--approvals"); add(extension.approvals.get().asFile.path) }
                    if (extension.config.isPresent) { add("--config"); add(extension.config.get().asFile.path) }
                    for (screen in extension.screens.getOrElse(emptyList())) { add("--screen"); add(screen) }
                }
            }
        }
    }

    private companion object {
        const val VERSION = "0.1.0"
    }
}
