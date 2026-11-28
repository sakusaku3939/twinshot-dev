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
        assertTrue(result.notes.any { "'Hello'" in it && "inside a platform control" in it }, "${result.notes}")
    }
}
