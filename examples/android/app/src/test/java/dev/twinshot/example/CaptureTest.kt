package dev.twinshot.example

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.twinshot.capture.Twinshot
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Renders each screen on the JVM at the iPhone's logical size (402x874 at 3x)
 * with the shared test font, for comparison with the iOS rendering.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w402dp-h874dp-xxhdpi")
class CaptureTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val out = File(System.getProperty("twinshot.out")!!)
    private val fonts = File(System.getProperty("twinshot.fonts")!!)
    private val font = FontFamily(
        Font(File(fonts, "NotoSansTwinshot-Regular.ttf"), FontWeight.Normal),
        Font(File(fonts, "NotoSansTwinshot-SemiBold.ttf"), FontWeight.SemiBold),
        Font(File(fonts, "NotoSansTwinshot-Bold.ttf"), FontWeight.Bold),
    )

    @Test
    fun profile() = Twinshot.capture(rule, File(out, "profile")) {
        AppTheme(font) { ProfileScreen(mutated = false) }
    }

    @Test
    fun profileMutated() = Twinshot.capture(rule, File(out, "profile-mutated")) {
        AppTheme(font) { ProfileScreen(mutated = true) }
    }
}
