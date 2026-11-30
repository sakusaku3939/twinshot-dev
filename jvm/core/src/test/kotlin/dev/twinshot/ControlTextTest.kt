package dev.twinshot

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ControlTextTest {
    /** One side shows a platform bar with its title; the other draws the bar and the title itself. */
    @Test
    fun textInsideTheOtherSidesControlIsNotChecked() {
        val dir = Fixtures.tempDir()
        val base = Fixtures.copy(Fixtures.base("001"), dir, "base") { elements ->
            elements.removeAll { it.kind == Kind.TEXT }
            elements.add(Element(Kind.NAVBAR, Rect(0.0, 100.0, 200.0, 40.0)))
        }
        val target = Fixtures.copy(Fixtures.target("001"), dir, "target")
        val result = compare(base, target, Tolerance())
        assertEquals(listOf(Check.CONTROL_MISSING), result.findings.map { it.check })
        assertEquals("navbar is not in the target", result.findings.single().message)
        assertTrue(result.notes.any { it.kind == NoteKind.INFO && "'Hello'" in it.message && "inside a platform control" in it.message }, result.notes.joinToString { it.message })
    }
}

class ReportControlsTest {
    /** The screen image outlines each side's own platform controls, so it shows which side has them. */
    @Test
    fun screenImageOutlinesControlsOnTheSideThatHasThem() {
        val dir = Fixtures.tempDir()
        val base = Fixtures.copy(Fixtures.base("001"), dir, "base")
        val target = Fixtures.copy(Fixtures.target("001"), dir, "target") { elements -> elements.removeAll { it.kind == Kind.SWITCH } }
        val result = compare(base, target, Tolerance())
        val file = java.io.File(dir, "screen.png")
        Report.writeImage(result, file)
        val image = javax.imageio.ImageIO.read(file)
        val switch = base.elements.single { it.kind == Kind.SWITCH }.frame
        // Left edge of the outline, below its label, on the base panel and at the same place on the target panel.
        val x = (switch.x * 2).toInt()
        val y = 28 + (switch.y * 2).toInt() + 20
        val panel = result.base.width * 2 + 16
        val outline = java.awt.Color(196, 102, 0).rgb and 0xFFFFFF
        assertEquals(outline, image.getRGB(x, y) and 0xFFFFFF)
        assertTrue(image.getRGB(panel + x, y) and 0xFFFFFF != outline)
    }
}
