package dev.twinshot

import java.io.File
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

class ImagingTest {
    private fun resource(name: String) = File(javaClass.getResource("/resize/$name")!!.toURI())

    /** Expected images are Pillow 13's `resize(size, BOX)` output; both pass orders occur. */
    @Test
    fun boxResizeMatchesPillow() {
        for ((name, size) in listOf("wide" to (200 to 320), "tall" to (100 to 320))) {
            val actual = boxResize(Rgb.read(resource("$name.png")), size.first, size.second)
            val expected = Rgb.read(resource("$name-expected.png"))
            assertEquals(expected.width, actual.width)
            assertContentEquals(expected.data, actual.data, name)
        }
    }

    @Test
    fun labMatchesTheReferenceFormula() {
        val lab = srgbToLab(0x1A / 255.0, 0x73 / 255.0, 0xE8 / 255.0)
        assertEquals("#1A73E8", labToHex(lab))
        assertEquals(0.0, deltaE(lab, lab))
    }

    /** Messages read the same as the Python implementation's: half-to-even on the exact value, repr quoting. */
    @Test
    fun pythonFormatting() {
        assertEquals("2", Py.fixed(2.5, 0))
        assertEquals("4", Py.fixed(3.5, 0))
        assertEquals("+1.2", Py.fixed(1.25, 1, plus = true))
        assertEquals("-0.0", Py.fixed(-0.04, 1))
        assertEquals("\"it's\"", Py.repr("it's"))
        assertEquals("'a\\nb'", Py.repr("a\nb"))
        assertEquals("12%", Py.percent(0.125))
        assertEquals("1", Py.g(1.0))
    }
}
