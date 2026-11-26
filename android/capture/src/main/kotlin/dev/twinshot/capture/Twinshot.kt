package dev.twinshot.capture

import androidx.activity.ComponentActivity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.currentComposer
import androidx.compose.runtime.tooling.CompositionData
import androidx.compose.runtime.tooling.LocalInspectionTables
import androidx.compose.ui.tooling.data.Group
import androidx.compose.ui.tooling.data.UiToolingDataApi
import androidx.compose.ui.tooling.data.asTree
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.onRoot
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Renders a composable and writes a twinshot capture (`capture.json` +
 * `screenshot.png`) to `directory`.
 *
 * Only what Compose exposes without app changes is recorded: text and
 * platform controls (switch, checkbox, radio, slider, progress, text field).
 * Everything else is compared from pixels.
 *
 * With `sources` (the app's source directory), the composables the app's
 * code calls are recorded too, with their source line and bounds, from the
 * source information the Compose compiler keeps in debug builds (the data
 * Layout Inspector uses). Findings are named after them.
 */
@OptIn(UiToolingDataApi::class)
internal object Twinshot {
    const val SCHEMA = "twinshot/capture@4"

    fun capture(
        rule: AndroidComposeTestRule<*, out ComponentActivity>,
        directory: File,
        sources: File? = null,
        content: @Composable () -> Unit,
    ) {
        val tables = mutableSetOf<CompositionData>()
        rule.setContent {
            currentComposer.collectParameterInformation()
            CompositionLocalProvider(LocalInspectionTables provides tables, content = content)
        }
        rule.waitForIdle()
        directory.mkdirs()
        // Drawn directly rather than with captureToImage, which waits for a
        // window redraw that Robolectric never delivers.
        lateinit var bitmap: Bitmap
        rule.runOnUiThread {
            val view = rule.activity.findViewById<View>(android.R.id.content)
            bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            // The content view does not draw the window background; without
            // it, anything the screen leaves unpainted would be transparent.
            rule.activity.window.decorView.background?.let {
                it.setBounds(0, 0, view.width, view.height)
                it.draw(canvas)
            }
            view.draw(canvas)
        }
        File(directory, "screenshot.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }

        val root = rule.onRoot(useUnmergedTree = true).fetchSemanticsNode()
        val density = rule.density.density
        val elements = JSONArray()
        collect(root, density, elements)
        val appFiles = sources?.walkTopDown()?.filter { it.extension == "kt" }?.map { it.name }?.toSet().orEmpty()
        val components = JSONArray()
        if (appFiles.isNotEmpty()) {
            tables.forEach { collectComponents(it.asTree(), appFiles, density, emptyList(), components) }
        }
        val json = JSONObject()
            .put("schema", SCHEMA)
            .put("platform", "android")
            .put("scale", density.toDouble())
            .put("size", JSONArray().put(bitmap.width / density.toDouble()).put(bitmap.height / density.toDouble()))
            .put("screenshot", "screenshot.png")
            .put("elements", elements)
            .put("components", components)
        File(directory, "capture.json").writeText(json.toString(2))
    }

    /** Composables called from the app's own files, with the app composables they are inside. */
    private fun collectComponents(group: Group, appFiles: Set<String>, density: Float, path: List<String>, out: JSONArray) {
        val location = group.location
        val name = group.name
        var inner = path
        if (name != null && location?.sourceFile in appFiles && group.box.width > 0 && group.box.height > 0) {
            val box = group.box
            out.put(
                JSONObject()
                    .put("name", name)
                    .put("source", "${location!!.sourceFile}:${location.lineNumber}")
                    .put("frame", JSONArray().put(box.left / density).put(box.top / density).put(box.width / density).put(box.height / density))
                    .put("path", JSONArray(path)),
            )
            inner = path + name
        }
        group.children.forEach { collectComponents(it, appFiles, density, inner, out) }
    }

    private fun collect(node: SemanticsNode, density: Float, out: JSONArray) {
        val kind = kindOf(node)
        if (kind != null) {
            val b = node.boundsInRoot
            val element = JSONObject()
                .put("kind", kind)
                .put("frame", JSONArray().put(b.left / density).put(b.top / density).put(b.width / density).put(b.height / density))
            node.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }?.takeIf { it.isNotEmpty() }
                ?.let { element.put("text", it) }
            out.put(element)
            // Controls are recorded as one element; their parts are the platform's.
            if (kind != "text") return
        }
        node.children.forEach { collect(it, density, out) }
    }

    private fun kindOf(node: SemanticsNode): String? {
        val config = node.config
        val role = config.getOrNull(SemanticsProperties.Role)
        return when {
            config.contains(SemanticsProperties.EditableText) -> "textfield"
            role == Role.Switch -> "switch"
            role == Role.Checkbox -> "checkbox"
            role == Role.RadioButton -> "radio"
            role == Role.DropdownList -> "picker"
            // Sliders also carry progress info; the SetProgress action tells them apart.
            config.contains(SemanticsActions.SetProgress) -> "slider"
            config.contains(SemanticsProperties.ProgressBarRangeInfo) -> "progress"
            config.contains(SemanticsProperties.Text) -> "text"
            else -> null
        }
    }
}
