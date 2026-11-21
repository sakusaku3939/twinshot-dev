package com.example.jetsnack

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.jetsnack.ui.components.JetsnackPreviewWrapper
import com.example.jetsnack.ui.home.cart.CartPreview
import com.example.jetsnack.ui.theme.LocalFontOverride
import dev.twinshot.capture.Twinshot
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w402dp-h874dp-xxhdpi")
class CartCaptureTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val fonts = File(System.getProperty("twinshot.fonts")!!)
    private val font = FontFamily(
        Font(File(fonts, "NotoSansTwinshot-Regular.ttf"), FontWeight.Normal),
        Font(File(fonts, "NotoSansTwinshot-SemiBold.ttf"), FontWeight.SemiBold),
        Font(File(fonts, "NotoSansTwinshot-Bold.ttf"), FontWeight.Bold),
    )

    @Test
    fun cart() = Twinshot.capture(rule, File(System.getProperty("twinshot.out")!!, "cart"), File(System.getProperty("twinshot.sources")!!)) {
        CompositionLocalProvider(LocalFontOverride provides font, LocalInspectionMode provides true) {
            JetsnackPreviewWrapper { CartPreview() }
        }
    }
}
