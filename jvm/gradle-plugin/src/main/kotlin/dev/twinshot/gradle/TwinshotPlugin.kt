package dev.twinshot.gradle

import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.JavaExec
import org.gradle.work.DisableCachingByDefault
import java.util.Properties

/** Settings of the `twinshot { }` block; [TwinshotCompare] takes them as conventions. */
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

/** Runs `twinshot compare`; fails when findings are open, parts of screens were not compared, or screens are missing. */
@DisableCachingByDefault(because = "It fails on open findings, and the report is written either way")
abstract class TwinshotCompare : JavaExec() {
    @get:InputDirectory @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val base: DirectoryProperty

    @get:InputDirectory @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val target: DirectoryProperty

    @get:Optional @get:InputDirectory @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val approvals: DirectoryProperty

    @get:Optional @get:InputFile @get:PathSensitive(PathSensitivity.NONE)
    abstract val config: RegularFileProperty

    @get:OutputDirectory
    abstract val out: DirectoryProperty

    @get:Input
    abstract val html: Property<Boolean>

    @get:Input
    abstract val screens: ListProperty<String>

    init {
        mainClass.set("dev.twinshot.CliKt")
        maxHeapSize = "4g"
        systemProperty("java.awt.headless", "true")
    }

    override fun exec() {
        args = buildList {
            add("compare")
            add(base.get().asFile.path)
            add(target.get().asFile.path)
            add("--out")
            add(out.get().asFile.path)
            if (html.get()) add("--html")
            approvals.orNull?.let { add("--approvals"); add(it.asFile.path) }
            config.orNull?.let { add("--config"); add(it.asFile.path) }
            for (screen in screens.get()) {
                add("--screen")
                add(screen)
            }
        }
        super.exec()
    }
}

class TwinshotPlugin : Plugin<Project> {
    override fun apply(project: Project) {
        val extension = project.extensions.create("twinshot", TwinshotExtension::class.java)
        extension.out.convention(project.layout.buildDirectory.dir("twinshot"))
        extension.html.convention(true)
        extension.screens.convention(emptyList())
        val classpath = project.configurations.create("twinshot") {
            it.isCanBeConsumed = false
            it.isCanBeResolved = true
            it.description = "The twinshot command line"
            it.defaultDependencies { deps -> deps.add(project.dependencies.create("dev.twinshot:twinshot-core:$VERSION")) }
        }
        project.tasks.register("twinshotCompare", TwinshotCompare::class.java) { task ->
            task.group = "verification"
            task.description = "Compares the target screen captures with the base captures (fails unless every screen passes)."
            task.classpath = classpath
            task.base.convention(extension.base)
            task.target.convention(extension.target)
            task.approvals.convention(extension.approvals)
            task.config.convention(extension.config)
            task.out.convention(extension.out)
            task.html.convention(extension.html)
            task.screens.convention(extension.screens)
        }
    }

    private companion object {
        /** The version set in `jvm/gradle.properties`; the plugin runs the command line of the same version. */
        val VERSION: String = Properties().apply {
            TwinshotPlugin::class.java.getResourceAsStream("version.properties").use { load(it) }
        }.getProperty("version")
    }
}
