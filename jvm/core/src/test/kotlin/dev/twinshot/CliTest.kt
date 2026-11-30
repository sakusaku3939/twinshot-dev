package dev.twinshot

import java.io.File
import javax.imageio.ImageIO
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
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
            val title = elements.indexOfFirst { it.kind == Kind.TEXT }
            elements[title] = elements[title].copy(text = "<b>Hallo</b>")
        })
        val out = File(a.parentFile, "out")
        assertEquals(1, runCli(listOf("compare", a.path, b.path, "--out", out.path, "--html")))
        val page = File(out, "report.html").readText()
        assertTrue("<img src=\"home.png\"" in page && File(out, "home.png").exists())
        assertTrue("[pixels]" in page && "[text_content]" in page)
        assertTrue("class=\"legend\"" in page)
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
    fun captureAllowsTextWithoutStringAndRequiresCurrentSchema() {
        val dir = Fixtures.tempDir()
        val capture = Fixtures.copy(Fixtures.base("001"), dir, "screen")
        val path = File(capture.screenshot.parentFile, "capture.json")
        val original = path.readText()
        path.writeText(original.replaceFirst("\"kind\": \"text\",", "\"kind\": \"text\", \"nope\": 1,").replace(Regex(",\\s*\"text\": \"[^\"]*\"\\s*}"), "}"))
        assertTrue(Capture.load(path).elements.any { it.kind == Kind.TEXT && it.text == null })
        path.writeText(original)
        path.writeText(path.readText().replace("twinshot/capture@5", "twinshot/capture@4"))
        val error = assertFailsWith<IllegalArgumentException> { Capture.load(path) }
        assertTrue("capture format 'twinshot/capture@4' is not 'twinshot/capture@5'" in error.message.orEmpty(), error.message)
        assertTrue("capture both sides again" in error.message.orEmpty(), error.message)
    }

    @Test
    fun malformedCapturesAreInputErrors() {
        val dir = Fixtures.tempDir()
        val capture = Fixtures.copy(Fixtures.base("001"), File(dir, "a"), "screen")
        Fixtures.copy(Fixtures.target("001"), File(dir, "b"), "screen")
        val path = File(capture.screenshot.parentFile, "capture.json")
        path.writeText(path.readText().replace("\"platform\"", "\"platfrom\""))
        assertEquals(2, runCli(listOf("compare", File(dir, "a").path, File(dir, "b").path, "--out", File(dir, "out").path)))
        path.writeText("[1, 2]")
        assertEquals(2, runCli(listOf("compare", File(dir, "a").path, File(dir, "b").path, "--out", File(dir, "out").path)))
    }

    @Test
    fun fractionalScaleIsAnInputError() {
        val dir = Fixtures.tempDir()
        Fixtures.copy(Fixtures.base("001").copy(scale = 2.625), File(dir, "a"), "screen")
        Fixtures.copy(Fixtures.target("001"), File(dir, "b"), "screen")
        assertEquals(2, runCli(listOf("compare", File(dir, "a").path, File(dir, "b").path, "--out", File(dir, "out").path)))
        val ex = assertFailsWith<IllegalArgumentException> { prepare(Fixtures.base("001").copy(scale = 2.625), Tolerance()) }
        assertTrue("not a whole number" in ex.message.orEmpty())
        val sized = assertFailsWith<IllegalArgumentException> { prepare(Fixtures.base("001").copy(scale = 2.0), Tolerance()) }
        assertTrue("size × scale" in sized.message.orEmpty())
    }

    @Test
    fun optionsAreChecked() {
        val (a, b) = pair("home", case = "001")
        assertEquals(2, runCli(listOf("compare", a.path, b.path, "--html=yes")))
        assertEquals(2, runCli(listOf("compare", a.path, b.path, "--nope")))
        assertEquals(0, runCli(listOf("compare", "-h")))
        assertEquals(0, runCli(listOf("approve", "--help")))
    }

    @Test
    fun toleranceValuesMustBeNumbers() {
        val path = File(Fixtures.tempDir(), "twinshot.toml")
        path.writeText("[tolerance]\nsize = \"3\"\n")
        assertFailsWith<IllegalArgumentException> { Tolerance.load(path) }
        path.writeText("[tolerance]\nsize = true\n")
        assertFailsWith<IllegalArgumentException> { Tolerance.load(path) }
    }

    @Test
    fun manyScreensAreComparedOneAtATime() {
        // Each full-size screen needs about 230 MB while it is compared; holding them all ran out of memory at 14.
        val dir = Fixtures.tempDir()
        for (side in listOf("a", "b")) for (i in 1..20) {
            Fixtures.copy(if (side == "a") Fixtures.base("001") else Fixtures.target("001"), File(dir, side), "screen-%02d".format(i))
        }
        val runtime = Runtime.getRuntime()
        var peak = 0L
        val watcher = Thread {
            while (!Thread.currentThread().isInterrupted) {
                peak = maxOf(peak, runtime.totalMemory() - runtime.freeMemory())
                try { Thread.sleep(5) } catch (e: InterruptedException) { break }
            }
        }.apply { isDaemon = true; start() }
        assertEquals(0, runCli(listOf("compare", File(dir, "a").path, File(dir, "b").path, "--out", File(dir, "out").path)))
        watcher.interrupt()
        assertEquals(20, File(dir, "out").list()!!.count { it.endsWith(".png") })
        assertTrue(peak < runtime.maxMemory(), "peak $peak")
    }

    @Test
    fun approveSelectsFindingsById() {
        // Corpus 017: a corner radius change, reported as 4 findings; approve one of them by id.
        val (a, b) = pair("screen", case = "017")
        val out = File(a.parentFile, "out")
        assertEquals(1, runCli(listOf("compare", a.path, b.path, "--out", out.path)))
        val report = kotlinx.serialization.json.Json.parseToJsonElement(File(out, "report.json").readText()).jsonObject
        val findings = report.getValue("screens").jsonArray[0].jsonObject.getValue("findings").jsonArray.map { it.jsonObject }
        assertTrue(findings.size >= 2, "case 017 needs several findings")
        val chosen = findings[0].getValue("id").jsonPrimitive.content
        val approvals = File(a.parentFile, "approvals")
        assertEquals(0, runCli(listOf("approve", a.path, b.path, "--approvals", approvals.path, "--reason", "test", "--finding", chosen)))
        assertEquals(1, runCli(listOf("compare", a.path, b.path, "--out", out.path, "--approvals", approvals.path)))
        val after = kotlinx.serialization.json.Json.parseToJsonElement(File(out, "report.json").readText()).jsonObject
            .getValue("screens").jsonArray[0].jsonObject.getValue("findings").jsonArray.map { it.jsonObject }
        assertEquals(listOf(chosen), after.filter { it["approved"]?.jsonPrimitive?.content == "true" }.map { it.getValue("id").jsonPrimitive.content })
    }

    @Test
    fun unverifiedScreenExitsWithOneUntilItsNoteIsApproved() {
        // Corpus 115: the screens match, but the target's capture left out a presented sheet.
        val dir = Fixtures.tempDir()
        val a = File(dir, "a")
        val b = File(dir, "b")
        Fixtures.copy(Fixtures.base("115"), a, "help")
        Fixtures.copy(Fixtures.target("115"), b, "help")
        val out = File(dir, "out")
        val (code, printed) = output { runCli(listOf("compare", a.path, b.path, "--out", out.path, "--html")) }
        assertEquals(1, code)
        assertTrue("UNVERIFIED help: 0 finding(s), 1 not compared" in printed, printed)
        assertTrue("  [unchecked] in the target: the preview presents a sheet" in printed, printed)
        val report = kotlinx.serialization.json.Json.parseToJsonElement(File(out, "report.json").readText()).jsonObject
        assertEquals("unverified", report.getValue("status").jsonPrimitive.content)
        assertEquals("false", report.getValue("passed").jsonPrimitive.content)
        val screen = report.getValue("screens").jsonArray[0].jsonObject
        assertEquals("unverified", screen.getValue("status").jsonPrimitive.content)
        val note = screen.getValue("notes").jsonArray.single().jsonObject
        assertEquals("unchecked", note.getValue("kind").jsonPrimitive.content)
        val page = File(out, "report.html").readText()
        assertTrue("<span class=\"status unverified\">UNVERIFIED</span>" in page, page)

        val approvals = File(dir, "approvals")
        val id = note.getValue("id").jsonPrimitive.content
        assertEquals(0, runCli(listOf("approve", a.path, b.path, "--approvals", approvals.path, "--reason", "the sheet is checked by hand", "--finding", id)))
        val (after, again) = output { runCli(listOf("compare", a.path, b.path, "--out", out.path, "--approvals", approvals.path)) }
        assertEquals(0, after, again)
        assertTrue("PASS help: 0 finding(s), 1 approved" in again, again)
        val approved = kotlinx.serialization.json.Json.parseToJsonElement(File(out, "report.json").readText()).jsonObject
        assertEquals("pass", approved.getValue("status").jsonPrimitive.content)
    }

    @Test
    fun infoNotesDoNotAffectTheResult() {
        // Corpus 057: text with no glyphs on either side is noted; the screens match.
        val (a, b) = pair("screen", case = "057")
        val out = File(a.parentFile, "out")
        val (code, printed) = output { runCli(listOf("compare", a.path, b.path, "--out", out.path)) }
        assertEquals(0, code, printed)
        assertTrue("PASS screen:" in printed && "  note: " in printed, printed)
    }

    @Test
    fun textTheImageDoesNotShowIsNotCheckedAsText() {
        // Text that is laid out but not drawn (hidden, fully transparent) is in the capture of one side only.
        // The image shows nothing in its frame, so it is not checked as text and the screens still match.
        val (a, b) = pair("screen", { elements ->
            val capture = Fixtures.target("057")
            val shot = ImageIO.read(capture.screenshot)
            val scale = capture.scale.toInt()
            val (w, h) = 40 to 12
            fun free(x: Int, y: Int) = elements.none { e ->
                x < e.frame.x + e.frame.w + 2 && e.frame.x - 2 < x + w && y < e.frame.y + e.frame.h + 2 && e.frame.y - 2 < y + h
            }
            fun flat(x: Int, y: Int): Boolean {
                val color = shot.getRGB(x * scale, y * scale)
                return (y * scale until (y + h) * scale).all { py -> (x * scale until (x + w) * scale).all { px -> shot.getRGB(px, py) == color } }
            }
            val (x, y) = (0..capture.size.height.toInt() - h step 4).firstNotNullOf { y ->
                (0..capture.size.width.toInt() - w step 4).firstOrNull { x -> free(x, y) && flat(x, y) }?.let { it to y }
            }
            elements.add(Element(Kind.TEXT, Rect(x.toDouble(), y.toDouble(), w.toDouble(), h.toDouble()), "Hidden"))
        }, case = "057")
        val out = File(a.parentFile, "out")
        val (code, printed) = output { runCli(listOf("compare", a.path, b.path, "--out", out.path)) }
        assertEquals(0, code, printed)
        assertTrue("PASS screen:" in printed && "text 'Hidden'" in printed && "is not visible in the target (covered)" in printed, printed)
    }

    @Test
    fun findingsWithTheSameLabelGetDifferentIds() {
        // Two missing switches are both labelled "switch".
        val findings = List(2) { Finding(Check.CONTROL_MISSING, "switch", "switch is not in the target", Rect(0.0, 0.0, 1.0, 1.0), null) } +
            Finding(Check.PIXELS, "area at (0, 0) 1x1", "differs", null, null)
        assignIds("screen", findings)
        assertEquals(3, findings.map { it.id }.toSet().size)
        val again = List(1) { Finding(Check.CONTROL_MISSING, "switch", "switch is not in the target", Rect(0.0, 0.0, 1.0, 1.0), null) }
        assignIds("screen", again)
        assertEquals(findings[0].id, again[0].id, "the first keeps the plain id")
    }

    @Test
    fun approvingAnUnknownIdIsAnErrorAndRecordsNothing() {
        val (a, b) = pair("screen", case = "017")
        val approvals = File(a.parentFile, "approvals")
        assertEquals(2, runCli(listOf("approve", a.path, b.path, "--approvals", approvals.path, "--reason", "test", "--finding", "0000000000")))
        assertFalse(File(approvals, Approvals.FILE).exists())
    }

    private fun output(block: () -> Int): Pair<Int, String> {
        val buffer = java.io.ByteArrayOutputStream()
        val original = System.out
        System.setOut(java.io.PrintStream(buffer, true, Charsets.UTF_8))
        try {
            return block() to buffer.toString(Charsets.UTF_8)
        } finally {
            System.setOut(original)
        }
    }

    private fun texts(vararg strings: String): (MutableList<Element>) -> Unit = { elements ->
        val text = elements.first { it.kind == Kind.TEXT }
        elements.removeAll { it.kind == Kind.TEXT }
        strings.forEach { elements.add(text.copy(text = it)) }
    }

    @Test
    fun pairSuggestsUnpairedScreensThatShowTheSameStrings() {
        val dir = Fixtures.tempDir()
        val a = File(dir, "a")
        val b = File(dir, "b")
        Fixtures.copy(Fixtures.base("001"), a, "CartKt.CartPreview[default]", texts("Cart", "Total", "Checkout"))
        Fixtures.copy(Fixtures.base("001"), a, "ProfileKt.ProfilePreview", texts("Profile", "Followers"))
        Fixtures.copy(Fixtures.base("001"), a, "shared")
        Fixtures.copy(Fixtures.target("001"), b, "ProfileScreen.swift:40", texts("Profile", "Followers"))
        Fixtures.copy(Fixtures.target("001"), b, "CartScreen.swift:12[default]", texts("Cart", "Total", "Checkout"))
        Fixtures.copy(Fixtures.target("001"), b, "shared")
        val (code, out) = output { runCli(listOf("pair", a.path, b.path)) }
        assertEquals(0, code)
        assertTrue("CartKt.CartPreview[default] <-> CartScreen.swift:12[default]  (text 1.00" in out, out)
        assertTrue("mark both previews as \"cart\"" in out, out)
        assertTrue("ProfileKt.ProfilePreview <-> ProfileScreen.swift:40  (text 1.00" in out, out)
        assertTrue("mark both previews as \"profile\"" in out, out)
        assertFalse("shared" in out, out)
    }

    @Test
    fun pairListsScreensWithoutCandidates() {
        val dir = Fixtures.tempDir()
        val a = File(dir, "a")
        val b = File(dir, "b")
        Fixtures.copy(Fixtures.base("001"), a, "CartKt.CartPreview")
        Fixtures.copy(Fixtures.base("001"), a, "ProfileKt.ProfilePreview")
        Fixtures.copy(Fixtures.target("001"), b, "CartScreen.swift:12")
        val (code, out) = output { runCli(listOf("pair", a.path, b.path)) }
        assertEquals(0, code)
        assertEquals(1, out.lines().count { "<->" in it }, out)
        assertTrue(out.lines().any { it.startsWith("no candidate in the target for ") }, out)
    }

    @Test
    fun pairReportsWhenEveryScreenIsPaired() {
        val (a, b) = pair("home", case = "001")
        assertEquals(0 to "every screen is paired\n", output { runCli(listOf("pair", a.path, b.path)) })
    }

    @Test
    fun suggestedNamesComeFromThePreviewFunctionOrFile() {
        assertEquals("snack-detail", Pairing.suggestName("SnackDetailKt.SnackDetailPreview[default]#1"))
        assertEquals("cart-screen", Pairing.suggestName("CartScreen.swift:12[dark]"))
        assertEquals("profile", Pairing.suggestName("profile"))
    }
}
