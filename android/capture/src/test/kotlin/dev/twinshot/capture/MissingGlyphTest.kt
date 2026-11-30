package dev.twinshot.capture

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Text with characters the test font lacks would be drawn with each
 * platform's system font; such a capture fails instead of being written.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w402dp-h874dp-xxhdpi")
class MissingGlyphTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val folder = TemporaryFolder()

    private val fonts = File(System.getProperty("twinshot.fonts")!!)
    private val glyphs = TestFontGlyphs(fonts)

    private fun capture(content: @Composable () -> Unit): Pair<File, Throwable?> {
        val directory = File(folder.root, "screen")
        return directory to runCatching { Twinshot.capture(rule, directory, glyphs = glyphs, content = content) }.exceptionOrNull()
    }

    @Test
    fun readsTheCharactersOfTheTestFont() {
        assertTrue(glyphs.has('A'.code))
        assertTrue(glyphs.has('ж'.code))
        assertFalse(glyphs.has('設'.code))
        assertFalse(glyphs.has(0x1F44B))
    }

    @Test
    fun textTheTestFontDrawsIsCaptured() {
        val (directory, error) = capture { BasicText("Settings 1 / 3 — ¿Qué?") }
        assertEquals(null, error)
        assertTrue(File(directory, "capture.json").exists())
    }

    @Test
    fun japaneseTextFailsWithTheJapaneseFontDirectory() {
        val (directory, error) = capture {
            Column {
                BasicText("Settings")
                BasicTextField("設定 1 / 3", onValueChange = {})
            }
        }
        val message = error!!.message!!
        assertTrue(message, "\"設\" (U+8A2D), \"定\" (U+5B9A) in text \"設定 1 / 3\" at (0.0, " in message)
        assertFalse(message, "Settings" in message)
        assertTrue(message, "set twinshot.fonts to ${File(fonts, "japanese")}" in message)
        assertFalse(directory.exists())
    }

    @Test
    fun otherCharactersFailWithoutAFontToUse() {
        val (directory, error) = capture { BasicText("Hello 👋") }
        val message = error!!.message!!
        assertTrue(message, "\"👋\" (U+1F44B) in text \"Hello 👋\"" in message)
        assertTrue(message, "no test font has these characters" in message)
        assertFalse(directory.exists())
    }
}
