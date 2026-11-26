package dev.twinshot.example

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import dev.twinshot.capture.TwinshotPreview
import dev.twinshot.capture.TwinshotPreviews
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Renders each `twinshot:` preview on the JVM at the iPhone's logical size
 * (402x874 at 3x) with the shared test font, for comparison with the iOS
 * rendering.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w402dp-h874dp-xxhdpi")
class PreviewCaptureTest(private val preview: TwinshotPreview) {
    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun previews() = TwinshotPreviews.scan("dev.twinshot.example")
    }

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun capture() = TwinshotPreviews.capture(rule, preview)
}
