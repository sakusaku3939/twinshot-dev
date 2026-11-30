package dev.twinshot.capture

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Text that is laid out but not drawn is not an element, as on iOS. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w402dp-h874dp-xxhdpi")
class UndrawnTextTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val folder = TemporaryFolder()

    @Test fun transparentTextIsNotAnElement() {
        val directory = folder.newFolder()
        Twinshot.capture(rule, directory) {
            Column {
                Text("Shown")
                Text("Clear", Modifier.alpha(0f))
                Text("Faint", Modifier.alpha(0.5f))
                Text("Layer", Modifier.graphicsLayer(alpha = 0f))
                Column(Modifier.alpha(0f)) { Text("Inner") }
            }
        }
        val elements = JSONObject(File(directory, "capture.json").readText()).getJSONArray("elements")
        assertEquals(listOf("Shown", "Faint"), List(elements.length()) { elements.getJSONObject(it).getString("text") })
    }
}
