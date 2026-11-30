package dev.twinshot.capture

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.BottomAppBar
import androidx.compose.material3.Button
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.DockedSearchBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MediumTopAppBar
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.MultiChoiceSegmentedButtonRow
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.RadioButton
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.SearchBar
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.SecondaryScrollableTabRow
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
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

/**
 * Platform controls are found from the semantics tree and, for Material 3
 * controls without a distinctive role, from the composition. A Material
 * update that renames a control or moves it out of its package fails here.
 */
@OptIn(ExperimentalMaterial3Api::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w402dp-h874dp-xxhdpi")
class PlatformControlsTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val folder = TemporaryFolder()

    private fun elements(content: @Composable () -> Unit): List<Pair<String, List<Double>>> {
        val directory = folder.newFolder()
        Twinshot.capture(rule, directory) { Box(Modifier.padding(16.dp)) { content() } }
        val elements = JSONObject(File(directory, "capture.json").readText()).getJSONArray("elements")
        return List(elements.length()) { i ->
            val element = elements.getJSONObject(i)
            val frame = element.getJSONArray("frame")
            element.getString("kind") to List(4) { frame.getDouble(it) }
        }
    }

    private fun expect(kinds: List<String>, content: @Composable () -> Unit) {
        assertEquals(kinds, elements(content).map { it.first }.filter { it != "text" })
    }

    @Test fun topAppBar() = expect(listOf("navbar")) { TopAppBar(title = { Text("Title") }, actions = { IconButton(onClick = {}) { Text("A") } }) }

    @Test fun centerAlignedTopAppBar() = expect(listOf("navbar")) { CenterAlignedTopAppBar(title = { Text("Title") }) }

    @Test fun mediumTopAppBar() = expect(listOf("navbar")) { MediumTopAppBar(title = { Text("Title") }) }

    @Test fun largeTopAppBar() = expect(listOf("navbar")) { LargeTopAppBar(title = { Text("Title") }) }

    @Test fun navigationBar() = expect(listOf("tabbar")) {
        NavigationBar {
            NavigationBarItem(selected = true, onClick = {}, icon = { Text("i") }, label = { Text("Home") })
            NavigationBarItem(selected = false, onClick = {}, icon = { Text("i") }, label = { Text("Search") })
        }
    }

    @Test fun navigationRail() = expect(listOf("tabbar")) {
        NavigationRail { NavigationRailItem(selected = true, onClick = {}, icon = { Text("i") }, label = { Text("Home") }) }
    }

    @Test fun bottomAppBar() = expect(listOf("toolbar")) { BottomAppBar { IconButton(onClick = {}) { Text("A") } } }

    @Composable
    private fun tabs() {
        Tab(selected = true, onClick = {}, text = { Text("One") })
        Tab(selected = false, onClick = {}, text = { Text("Two") })
    }

    @Test fun tabRows() = expect(List(6) { "tabs" }) {
        Column {
            TabRow(selectedTabIndex = 0) { tabs() }
            ScrollableTabRow(selectedTabIndex = 0) { tabs() }
            PrimaryTabRow(selectedTabIndex = 0) { tabs() }
            SecondaryTabRow(selectedTabIndex = 0) { tabs() }
            PrimaryScrollableTabRow(selectedTabIndex = 0) { tabs() }
            SecondaryScrollableTabRow(selectedTabIndex = 0) { tabs() }
        }
    }

    @Test fun segmentedButtons() = expect(listOf("picker")) {
        SingleChoiceSegmentedButtonRow {
            SegmentedButton(selected = true, onClick = {}, shape = SegmentedButtonDefaults.itemShape(0, 2)) { Text("S") }
            SegmentedButton(selected = false, onClick = {}, shape = SegmentedButtonDefaults.itemShape(1, 2)) { Text("M") }
        }
    }

    @Test fun multiChoiceSegmentedButtons() = expect(listOf("picker")) {
        MultiChoiceSegmentedButtonRow {
            SegmentedButton(checked = true, onCheckedChange = {}, shape = SegmentedButtonDefaults.itemShape(0, 2)) { Text("B") }
            SegmentedButton(checked = false, onCheckedChange = {}, shape = SegmentedButtonDefaults.itemShape(1, 2)) { Text("I") }
        }
    }

    @Test fun datePicker() = expect(listOf("picker")) { DatePicker(state = rememberDatePickerState(initialSelectedDateMillis = 1_700_000_000_000)) }

    @Test fun dateRangePicker() = expect(listOf("picker")) { DateRangePicker(state = rememberDateRangePickerState()) }

    @Test fun timePicker() = expect(listOf("picker")) { TimePicker(state = rememberTimePickerState(initialHour = 9, initialMinute = 30)) }

    @Test fun searchBar() = expect(listOf("textfield")) {
        SearchBar(
            inputField = { SearchBarDefaults.InputField(query = "", onQueryChange = {}, onSearch = {}, expanded = false, onExpandedChange = {}) },
            expanded = false,
            onExpandedChange = {},
        ) {}
    }

    @Test fun dockedSearchBar() = expect(listOf("textfield")) {
        DockedSearchBar(
            inputField = { SearchBarDefaults.InputField(query = "", onQueryChange = {}, onSearch = {}, expanded = false, onExpandedChange = {}) },
            expanded = false,
            onExpandedChange = {},
        ) {}
    }

    @Test fun exposedDropdown() = expect(listOf("picker")) {
        ExposedDropdownMenuBox(expanded = false, onExpandedChange = {}) {
            TextField(value = "M", onValueChange = {}, readOnly = true, modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable))
        }
    }

    @Test fun semanticControls() = expect(listOf("switch", "checkbox", "radio", "slider", "progress", "progress", "textfield", "textfield")) {
        Column {
            Switch(checked = true, onCheckedChange = {})
            Checkbox(checked = true, onCheckedChange = {})
            RadioButton(selected = true, onClick = {})
            Slider(value = 0.3f, onValueChange = {})
            LinearProgressIndicator(progress = { 0.4f })
            CircularProgressIndicator()
            OutlinedTextField(value = "Ada", onValueChange = {})
            BasicTextField(value = "Ada", onValueChange = {})
        }
    }

    /** Buttons take the app's colors and shapes on both platforms; they are compared as pixels. */
    @Test fun appStyledComposablesAreNotControls() = expect(emptyList()) {
        Column {
            Button(onClick = {}) { Text("Follow") }
            FloatingActionButton(onClick = {}) { Text("+") }
        }
    }

    /** An empty Text draws nothing, and text elements must carry a string. */
    @Test fun emptyTextIsNotAnElement() {
        val directory = folder.newFolder()
        Twinshot.capture(rule, directory) {
            Column {
                Text("")
                Text("Shown")
                OutlinedTextField(value = "", onValueChange = {})
            }
        }
        val elements = JSONObject(File(directory, "capture.json").readText()).getJSONArray("elements")
        val found = List(elements.length()) { i -> elements.getJSONObject(i).let { it.getString("kind") to it.optString("text", null) } }
        assertEquals(listOf("text" to "Shown", "textfield" to null), found)
    }

    /** A composable of the app that has a Material control's name is the app's. */
    @Test fun appComposableWithMaterialName() = expect(emptyList()) { TopAppBar() }

    @Test fun controlFrameAndContents() {
        val elements = elements { TopAppBar(title = { Text("Title") }) }
        // The title is inside the bar, so it is part of it rather than text to check.
        assertEquals(listOf("navbar"), elements.map { it.first })
        // From the screenshot's origin, inside the 16dp padding: 64dp tall, full width.
        assertEquals(listOf(16.0, 16.0, 402.0 - 32, 64.0), elements.single().second)
    }
}

@Composable
private fun TopAppBar() {
    Text("Not a bar")
}
