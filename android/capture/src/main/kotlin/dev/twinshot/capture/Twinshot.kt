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
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.platform.InspectableValue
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
import kotlin.math.absoluteValue

/**
 * Renders a composable and writes a twinshot capture (`capture.json` +
 * `screenshot.png`) to `directory`.
 *
 * Only what Compose exposes without app changes is recorded: text and
 * platform controls. Controls with a semantics role or state (switch,
 * checkbox, radio, slider, progress, text field, dropdown) are found from
 * the semantics tree; Material 3 bars, tabs, segmented buttons, date and
 * time pickers and search bars, from the composition (the data Layout
 * Inspector uses). Everything else is compared from pixels.
 *
 * With `sources` (the app's source directory), the composables the app's
 * code calls are recorded too, with their source line and bounds, from the
 * source information the Compose compiler keeps in debug builds (the data
 * Layout Inspector uses). Findings are named after them.
 */
@OptIn(UiToolingDataApi::class)
internal object Twinshot {
    const val SCHEMA = "twinshot/capture@5"

    fun capture(
        rule: AndroidComposeTestRule<*, out ComponentActivity>,
        directory: File,
        sources: File? = null,
        glyphs: TestFontGlyphs? = null,
        content: @Composable () -> Unit,
    ) {
        val tables = mutableSetOf<CompositionData>()
        rule.setContent {
            currentComposer.collectParameterInformation()
            tables.add(currentComposer.compositionData)
            CompositionLocalProvider(LocalInspectionTables provides tables, content = content)
        }
        rule.waitForIdle()
        val root = rule.onRoot(useUnmergedTree = true).fetchSemanticsNode()
        val density = rule.density.density
        glyphs?.check(drawnText(root, density))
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

        // Composition bounds are in window coordinates; the screenshot starts at the content view.
        val origin = IntArray(2)
        rule.runOnUiThread { rule.activity.findViewById<View>(android.R.id.content).getLocationInWindow(origin) }
        val window = Window(origin[0], origin[1], density)
        val materials = mutableListOf<Pair<String, FloatArray>>()
        tables.forEach { collectMaterial(it.asTree(), window, materials) }
        val semantics = JSONArray()
        collect(root, density, semantics)
        val elements = JSONArray()
        // What a Material control contains (its title, its items' labels and roles) is the control's.
        for (i in 0 until semantics.length()) {
            val element = semantics.getJSONObject(i)
            val frame = element.getJSONArray("frame").let { f -> FloatArray(4) { f.getDouble(it).toFloat() } }
            if (materials.none { contains(it.second, frame) }) elements.put(element)
        }
        for ((kind, frame) in materials) {
            elements.put(JSONObject().put("kind", kind).put("frame", JSONArray(frame.toList())))
        }
        val appFiles = sources?.walkTopDown()?.filter { it.extension == "kt" }?.map { it.name }?.toSet().orEmpty()
        val components = JSONArray()
        if (appFiles.isNotEmpty()) {
            tables.forEach { collectComponents(it.asTree(), appFiles, window, emptyList(), components) }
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

    /** Converts composition bounds (window pixels) to dp from the screenshot's origin. */
    private class Window(val x: Int, val y: Int, val density: Float) {
        fun frame(box: IntRect) = floatArrayOf((box.left - x) / density, (box.top - y) / density, box.width / density, box.height / density)
    }

    /** Composables called from the app's own files, with the app composables they are inside. */
    private fun collectComponents(group: Group, appFiles: Set<String>, window: Window, path: List<String>, out: JSONArray) {
        val location = group.location
        val name = group.name
        var inner = path
        if (name != null && location?.sourceFile in appFiles && group.box.width > 0 && group.box.height > 0) {
            out.put(
                JSONObject()
                    .put("name", name)
                    .put("source", "${location!!.sourceFile}:${location.lineNumber}")
                    .put("frame", JSONArray(window.frame(group.box).toList()))
                    .put("path", JSONArray(path)),
            )
            inner = path + name
        }
        group.children.forEach { collectComponents(it, appFiles, window, inner, out) }
    }

    /** Package hash the Compose compiler records in source information: `abs(packageName.hashCode())`. */
    private val MATERIAL3 = "androidx.compose.material3".hashCode().absoluteValue

    /** Material 3 composables that draw a platform control, by the kind of the iOS control they stand for. */
    private val MATERIAL_KINDS = mapOf(
        "navbar" to listOf("TopAppBar", "CenterAlignedTopAppBar", "MediumTopAppBar", "LargeTopAppBar"),
        "tabbar" to listOf("NavigationBar", "NavigationRail"),
        "toolbar" to listOf("BottomAppBar"),
        "tabs" to listOf("TabRow", "ScrollableTabRow", "PrimaryTabRow", "SecondaryTabRow", "PrimaryScrollableTabRow", "SecondaryScrollableTabRow"),
        "picker" to listOf("SingleChoiceSegmentedButtonRow", "MultiChoiceSegmentedButtonRow", "DatePicker", "DateRangePicker", "TimePicker"),
        "textfield" to listOf("SearchBar", "DockedSearchBar"),
    ).flatMap { (kind, names) -> names.map { it to kind } }.toMap()

    /**
     * Calls of Material 3 controls. A call group carries the called function's
     * name; its body's groups carry the package of the file they are in, which
     * tells Material's controls from app composables of the same name.
     */
    private fun collectMaterial(group: Group, window: Window, out: MutableList<Pair<String, FloatArray>>) {
        val kind = MATERIAL_KINDS[group.name]
        if (kind != null && group.box.width > 0 && group.box.height > 0 && group.children.any { it.location?.packageHash == MATERIAL3 }) {
            out.add(kind to window.frame(group.box))
            return
        }
        group.children.forEach { collectMaterial(it, window, out) }
    }

    /** Whether [inner] lies within [outer] (both `[x, y, w, h]`), allowing for rounding. */
    private fun contains(outer: FloatArray, inner: FloatArray): Boolean {
        val slack = 0.5f
        return inner[0] >= outer[0] - slack && inner[1] >= outer[1] - slack &&
            inner[0] + inner[2] <= outer[0] + outer[2] + slack && inner[1] + inner[3] <= outer[1] + outer[3] + slack
    }

    /**
     * Whether a graphics layer with alpha 0 (`Modifier.alpha(0f)`) on the node
     * or an ancestor keeps it from being drawn, from the modifiers' inspector
     * values (the data Layout Inspector uses).
     */
    private fun isTransparent(node: SemanticsNode): Boolean =
        generateSequence(node.layoutInfo) { it.parentInfo }.any { layout ->
            layout.getModifierInfo().any { info ->
                (info.modifier as? InspectableValue)?.inspectableElements.orEmpty().any { it.name == "alpha" && it.value == 0f }
            }
        }

    /** Every text the semantics tree says is drawn, controls' included, with its frame in dp. */
    private fun drawnText(node: SemanticsNode, density: Float): List<Pair<String, FloatArray>> {
        val b = node.boundsInRoot
        val frame = floatArrayOf(b.left / density, b.top / density, b.width / density, b.height / density)
        val texts = listOfNotNull(
            node.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text },
            node.config.getOrNull(SemanticsProperties.EditableText)?.text,
        ).filter { it.isNotEmpty() }.map { it to frame }
        return texts + node.children.flatMap { drawnText(it, density) }
    }

    private fun collect(node: SemanticsNode, density: Float, out: JSONArray) {
        val kind = kindOf(node)?.takeUnless { it == "text" && isTransparent(node) }
        val text = node.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }?.takeIf { it.isNotEmpty() }
        // Text without a string draws nothing, so it is not a text element.
        if (kind != null && (kind != "text" || text != null)) {
            val b = node.boundsInRoot
            val element = JSONObject()
                .put("kind", kind)
                .put("frame", JSONArray().put(b.left / density).put(b.top / density).put(b.width / density).put(b.height / density))
            text?.let { element.put("text", it) }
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
            // An exposed dropdown's anchor is a read-only text field with the dropdown role.
            role == Role.DropdownList -> "picker"
            config.contains(SemanticsProperties.EditableText) -> "textfield"
            role == Role.Switch -> "switch"
            role == Role.Checkbox -> "checkbox"
            role == Role.RadioButton -> "radio"
            // Sliders also carry progress info; the SetProgress action tells them apart.
            config.contains(SemanticsActions.SetProgress) -> "slider"
            config.contains(SemanticsProperties.ProgressBarRangeInfo) -> "progress"
            config.contains(SemanticsProperties.Text) -> "text"
            else -> null
        }
    }
}
