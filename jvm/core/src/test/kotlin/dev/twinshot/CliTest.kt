package dev.twinshot

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CliTest {
    private fun pair(baseName: String, edit: (MutableList<Element>) -> Unit = {}, case: String = "037"): Pair<File, File> {
        val dir = Fixtures.tempDir()
        Fixtures.copy(Fixtures.base(case), File(dir, "a"), baseName)
        Fixtures.copy(Fixtures.target(case), File(dir, "b"), baseName, edit)
        return File(dir, "a") to File(dir, "b")
    }

    @Test
    fun htmlReportListsFindingsNextToEachScreen() {
        val (a, b) = pair("home", edit = { elements ->
            val title = elements.indexOfFirst { it.kind == "text" }
            elements[title] = Element("text", elements[title].frame, "<b>Hallo</b>")
        })
        val out = File(a.parentFile, "out")
        assertEquals(1, runCli(listOf("compare", a.path, b.path, "--out", out.path, "--html")))
        val page = File(out, "report.html").readText()
        assertTrue("<img src=\"home.png\"" in page && File(out, "home.png").exists())
        assertTrue("[pixels]" in page && "[text_content]" in page)
        assertTrue("<b>Hallo</b>" !in page && "&lt;b&gt;Hallo&lt;/b&gt;" in page)
    }

    @Test
    fun htmlReportIsOnlyWrittenWhenAsked() {
        val (a, b) = pair("home", case = "001")
        val out = File(a.parentFile, "out")
        assertEquals(0, runCli(listOf("compare", a.path, b.path, "--out", out.path)))
        assertFalse(File(out, "report.html").exists())
    }

    @Test
    fun htmlReportLinksWorkForScreenNamesWithUrlCharacters() {
        val (a, b) = pair("home #1", case = "001")
        val out = File(a.parentFile, "out")
        assertEquals(0, runCli(listOf("compare", a.path, b.path, "--out", out.path, "--html")))
        val page = File(out, "report.html").readText()
        assertTrue("<img src=\"home%20%231.png\"" in page && File(out, "home #1.png").exists())
        assertTrue("<a href=\"#home%20%231\">" in page && "<section id=\"home #1\">" in page)
    }

    @Test
    fun inputErrorsExitWithTwo() {
        assertEquals(2, runCli(listOf("compare", "/nonexistent/a", "/nonexistent/b")))
        assertEquals(2, runCli(listOf("compare", "only-one")))
    }

    @Test
    fun unknownConfigKeysAreRejected() {
        val path = File(Fixtures.tempDir(), "twinshot.toml")
        path.writeText("[tolerance]\nnope = 1\n")
        assertFailsWith<IllegalArgumentException> { Tolerance.load(path) }
        path.writeText("[tolerance]\nsize = 3\n[other]\nx = 1\n")
        assertFailsWith<IllegalArgumentException> { Tolerance.load(path) }
        path.writeText("[tolerance]\nsize = 3\ncolor_delta_e = 2.5\n")
        val tol = Tolerance.load(path)
        assertEquals(3.0, tol.size)
        assertEquals(2.5, tol.colorDeltaE)
    }

    @Test
    fun captureRequiresTextStringsAndCurrentSchema() {
        val e = assertFailsWith<IllegalArgumentException> {
            Element.fromJson(kotlinx.serialization.json.Json.parseToJsonElement("""{"kind": "text", "frame": [0, 0, 10, 10]}""") as kotlinx.serialization.json.JsonObject)
        }
        assertTrue("must include a string" in e.message!!)
        val dir = Fixtures.tempDir()
        val capture = Fixtures.copy(Fixtures.base("001"), dir, "screen")
        val path = File(capture.screenshot.parentFile, "capture.json")
        path.writeText(path.readText().replace("twinshot/capture@4", "twinshot/capture@3"))
        val error = assertFailsWith<IllegalArgumentException> { Capture.load(path) }
        assertTrue("unsupported schema" in error.message!!)
    }
}
