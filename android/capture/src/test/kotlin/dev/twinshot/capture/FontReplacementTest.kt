package dev.twinshot.capture

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Detects when a Compose update breaks the test font replacement, which
 * implements FontFamily.Resolver, sealed for Kotlin, with a JVM proxy.
 *
 * Text in the system default, built-in and app font families must render
 * exactly like text given the test font directly.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w402dp-h874dp-xxhdpi")
class FontReplacementTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val fonts = File(System.getProperty("twinshot.fonts")!!)
    private val testFont = FontFamily(
        Font(File(fonts, "NotoSansTwinshot-Regular.ttf"), FontWeight.Normal),
        Font(File(fonts, "NotoSansTwinshot-SemiBold.ttf"), FontWeight.SemiBold),
        Font(File(fonts, "NotoSansTwinshot-Bold.ttf"), FontWeight.Bold),
    )

    // An app font that looks different from the test font: the bold face as the regular weight.
    private val appFont = FontFamily(Font(File(fonts, "NotoSansTwinshot-Bold.ttf"), FontWeight.Normal))

    private val replaced = listOf(FontFamily.Default, FontFamily.SansSerif, FontFamily.Serif, FontFamily.Monospace, appFont)

    @Composable
    private fun Row(family: FontFamily) = Box(Modifier.fillMaxWidth().height(ROW.dp).background(Color.White)) {
        BasicText("Hamburgefonstiv 0123", style = TextStyle(fontFamily = family, fontSize = 20.sp, color = Color.Black))
    }

    @Test
    fun everyFontFamilyRendersAsTheTestFont() {
        rule.setContent {
            Column {
                Row(testFont)
                Row(appFont)
                val base = LocalFontFamilyResolver.current
                CompositionLocalProvider(LocalFontFamilyResolver provides TwinshotPreviews.testFontResolver(base, testFont)) {
                    replaced.forEach { Row(it) }
                }
            }
        }
        rule.waitForIdle()
        val rows = rows(2 + replaced.size)
        assertFalse("the app font must look different from the test font", rows[0].sameAs(rows[1]))
        replaced.forEachIndexed { i, family ->
            assertTrue("$family is not rendered with the test font", rows[0].sameAs(rows[2 + i]))
        }
    }

    private fun rows(count: Int): List<Bitmap> {
        lateinit var bitmap: Bitmap
        rule.runOnUiThread {
            val view = rule.activity.findViewById<View>(android.R.id.content)
            bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
        }
        val height = (ROW * rule.density.density).toInt()
        return List(count) { Bitmap.createBitmap(bitmap, 0, it * height, bitmap.width, height) }
    }

    private companion object {
        const val ROW = 40
    }
}
