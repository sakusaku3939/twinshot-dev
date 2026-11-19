package dev.twinshot

import java.io.File
import java.nio.file.Files

/** Captures of the behavior corpus, by case number. */
object Fixtures {
    private val root = File(Fixtures::class.java.getResource("/corpus/cases")!!.toURI())

    fun base(case: String) = loadScreens(File(root, "$case/base")).values.single()
    fun target(case: String) = loadScreens(File(root, "$case/target")).values.single()

    /** A copy of [capture] saved as screen [name] under [parent], with its screenshot next to it. */
    fun copy(capture: Capture, parent: File, name: String, edit: (MutableList<Element>) -> Unit = {}): Capture {
        val dir = File(parent, name).apply { mkdirs() }
        val shot = File(dir, "screenshot.png")
        capture.screenshot.copyTo(shot, overwrite = true)
        val elements = capture.elements.toMutableList().also(edit)
        Capture(name, capture.platform, capture.scale, capture.size, shot, elements, capture.components).save(dir)
        return Capture.load(dir)
    }

    fun tempDir(): File = Files.createTempDirectory("twinshot-test").toFile()
}
