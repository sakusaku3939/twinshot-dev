package com.example.jetsnack

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.example.jetsnack.ui.components.JetsnackPreviewWrapper
import dev.twinshot.capture.TwinshotPreview
import dev.twinshot.capture.TwinshotPreviews
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w402dp-h874dp-xxhdpi")
class PreviewCaptureTest(private val preview: TwinshotPreview) {
    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun previews() = TwinshotPreviews.scan("com.example.jetsnack")
    }

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    // The cart's destination bar needs the shared element scope that
    // JetsnackPreviewWrapper provides.
    @Test
    fun capture() = TwinshotPreviews.capture(rule, preview) { JetsnackPreviewWrapper { it() } }
}
