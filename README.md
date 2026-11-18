# twinshot

Visual parity checker for iOS ⇔ Android UIs.

When a screen is ported from one platform to the other, twinshot tells you
whether the port *looks* the same: layout, spacing, sizes, colors, shapes,
images and text. Differences the platforms are supposed to have are left
out: glyph rendering and platform controls (switches, pickers).

Either platform can be the reference. It needs **no element ids**: screens
are rendered in isolation with the same test font on both sides and compared
pixel by pixel, with text and platform controls masked. Tests supply the
font and disable shadows through app-level entry points. The iOS helper
uses internal SwiftUI view-debug APIs to read text and component bounds.
Intended differences are approved once, in a file reviewed like code.

![Android base, iOS target with three planted differences, and the differing pixels](docs/demo-report.png)

```
$ twinshot compare captures/android captures/ios
FAIL profile: 9 finding(s), 91% pixel-compared (text 8%, controls 1%)
  [pixels] area at (32, 165) 338x44 in ProfileScreen differs over 13446 dp² (#5B6CFF → #6C63FF)
  [pixels] area at (127, 241) 7x69 in ProfileScreen differs over 160 dp² (#F4F5FA → #FFFFFF); it matches when moved by (+3, +0)
  [pixels] area at (268, 241) 7x69 in ProfileScreen differs over 160 dp² (#F4F5FA → #FFFFFF); it matches when moved by (-3, +0)
  [pixels] area at (142, 257) 1x37 in ProfileScreen differs over 24 dp² (#F4F5FA → #FFFFFF); it matches when moved by (-1, +0)
  [pixels] area at (259, 257) 1x37 in ProfileScreen differs over 24 dp² (#F4F5FA → #FFFFFF); it matches when moved by (+1, +0)
  [pixels] area at (152, 325) 56x56 in ProfileScreen differs over 2968 dp² (#06D6A0 → #2EC4B6)
  [text_position] text at (55, 251) 39x29 in ProfileScreen is offset by (+1.3, +0.0)
  [text_position] text at (308, 251) 39x29 in ProfileScreen is offset by (-1.3, +0.0)
  [text_position] text at (296, 280) 63x20 in ProfileScreen is offset by (-1.3, +0.0)
```

> Status: prototype. See [Limitations](#limitations) for the screens it has been validated on.

## Scope

| In scope | Out of scope |
|---|---|
| Jetpack Compose and SwiftUI screens rendered in isolation with fixed data | Running apps on devices or emulators |
| Layout, spacing, sizes, fills, outlines, lines, images | Status bar, safe areas, system navigation, dialogs, keyboards |
| Text: string, drawn size, position, color, line count | Glyph rendering and the production font |
| Platform controls: position | Their look, which belongs to the platform |
| Approving intended differences | Shadows, blur, animation, transitions, pressed states |
| | Tracking changes over time on one platform (use Roborazzi, swift-snapshot-testing, ...) |

## How it works

Pass/fail is one pixel comparison of the whole screen. Nothing about the
screen's structure is guessed, so cards, photos, gradients, thin lines and
overlays are all handled the same way.

1. **Render.** Each screen is rendered off-device at the same logical size
   and 3x scale on both platforms (e.g. 402×874): Compose on the JVM with
   Robolectric, SwiftUI with `UIHostingController` in a unit test. Both use
   the same test font (Noto Sans Twinshot, in [`fonts/`](fonts/)), so text
   takes the same space. Its line height is set so that every line is a
   whole number of pixels at 3x: Android rounds each line and iOS rounds a
   paragraph's total, and with fractional lines the two drift apart by a
   pixel per paragraph.
2. **Find text and controls.**
   - Android: text frames and controls from Compose's public semantics.
   - iOS: render once and read text frames, resolved strings and app view
     names from SwiftUI's internal view-debug trees. Every hosting view is
     visited, including separate List and Form rows. Controls are found in
     the rendered view hierarchy by UIKit class (`UISwitch`, `UISlider`, ...).
3. **Mask.** Text and controls of *both* sides are masked on both images.
4. **Compare pixels.** At screenshot resolution, a pixel differs when its
   color lies outside the range of colors within 1dp on the other image by
   more than `color_delta_e`, checked both ways. Anti-aliased edges are
   blends of their neighbors and fall inside that range; a recolored fill, a
   1dp line or a moved shape does not.
5. **Fail on areas.** The screen fails when connected differing pixels reach
   `min_cluster_area`, or when smaller differing areas on one shape (what is
   drawn there, e.g. a 24dp icon) together cover 5% of it: an icon drawn a
   size larger only differs in slivers along its strokes. Pass/fail ends
   here: nothing after this step can turn a failing screen into a passing
   one.
6. **Align rows (failing screens only).** To explain the failure, the
   target's rows are aligned to the base: a row of plain space that repeats
   the row above may be skipped on either side, one pixel at a time; rows
   with content always have to match. Then the screen is compared again. A
   place with more or less vertical space becomes one `spacing` finding
   instead of everything below it differing, and many small steps that add
   up (every list item slightly taller) become one gradual `spacing` finding.
7. **Explain.** Nearby differing areas become one finding with coordinates,
   both colors, the containing app component, and, when shifting the area
   makes it match, how far it moved. Text regions are paired by their overlap,
   not by matching wording. Their strings are compared exactly; drawn size,
   position, color and line count are checked separately. A text that wraps
   is not compared by width because line breaking differs by platform.
   Unmeasurable drawn styles are listed as notes, but their strings are
   still checked. Controls are checked by position.

## Install

```sh
uv tool install git+https://github.com/sakusaku3939/twinshot
```

Python 3.11+.

## Usage

### 1. Give the app one place to swap the font, and to turn shadows off

Production code keeps its fonts; tests pass the shared font through a single
entry point. Use whole font sizes: fractional sizes are laid out slightly
wider on one platform.

Shadows are out of scope (Robolectric does not draw them, and each platform
draws its own kind), so give the app a way to render without them in tests,
the same way as the font.

- **Compose**: provide `LocalTextStyle` with the font family in the app's
  theme composable, and use that theme in tests.
- **SwiftUI**: route text styling through one modifier that reads the font
  from the environment (see [`AppFont.swift`](examples/ios/ProfileApp/AppFont.swift)).

### 2. Render screens in tests

Android, with Robolectric (`android/capture`):

```kotlin
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w402dp-h874dp-xxhdpi")
class CaptureTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun profile() = Twinshot.capture(rule, File(out, "profile")) {
        AppTheme(testFont) { ProfileScreen() }
    }
}
```

iOS, in a unit test hosted by the app, with the `TwinshotCapture` Swift
package. Register the test font and build the screen:

```swift
func testProfile() throws {
    try Twinshot.capture(
        size: CGSize(width: 402, height: 874),
        to: URL(fileURLWithPath: out).appendingPathComponent("profile")
    ) {
        ProfileScreen().environment(\.appFontFaces, testFaces)
    }
}
```

Launch the iOS test process with `SWIFTUI_VIEW_DEBUG=287`. When using xcodebuild, set
`TEST_RUNNER_SWIFTUI_VIEW_DEBUG=287` in its environment (see Development).

Missing view-debug data or an unsupported serialized text format fails the
capture explicitly. This dependency is for simulator tests, never app targets.

Each call writes one capture directory. Name screens the same on both sides.
The CLI pairs output directories by name. Preview source names can differ;
write the corresponding captures to directories with the same name.

Pass the app's source directory as `sources` to record which composable of
the app's code draws each place (from the source information the Compose
compiler keeps in debug builds, as Layout Inspector does). Findings are then
named like `in Icon (Snacks.kt:121) in Row > IconButton`. This works with
recent Compose (checked with BOM 2026.09); with Compose 1.7 nothing is
recorded and findings use coordinates. SwiftUI records app view names and
ancestry, without source file or line information. Reports prefer the target
platform's component names.

### 3. Compare

```sh
twinshot compare captures/android captures/ios --approvals twinshot-approvals
```

The first argument is the reference. Exit code 0 means every finding is
approved, 1 means open findings or missing screens, 2 means an input error.
`twinshot-out/` holds `report.json` and one PNG per screen (base, target,
differing pixels; text tinted blue, controls orange). Each screen in
`report.json` lists its `findings` and `notes`: text whose drawn style could
not be measured. Notes do not fail the screen.

### 4. Approve intended differences

```sh
twinshot approve captures/android captures/ios \
    --approvals twinshot-approvals --reason "iOS uses its own back chevron"
```

This records the open findings, with crops of both renderings, in
`twinshot-approvals/`. Commit it; the pull request is where a person reviews
what was accepted. An approval applies only while both crops still render
the same, so it never hides a later change in the same area. Approvals that
no longer match anything are listed as notes.

Do not let a coding agent run `approve`: it can make any difference pass.
Require human review for the approvals directory (for example with
CODEOWNERS).

## Findings

| Check | Meaning |
|---|---|
| `pixels` | Connected differing pixels reach `min_cluster_area`, or cover 5% of a small shape (`shape_share`). Reports both colors and, if shifting explains it, `moved` |
| `spacing` | The target has more or less vertical space at a place, by more than 1dp (`shift`); or its content drifts by more than 1dp in smaller steps (`gradual`) |
| `text_missing` / `text_extra` | A line of text is drawn on one side only |
| `text_size` / `text_position` | Drawn text differs in size or position |
| `text_color` / `text_lines` | Ink color or line count differs |
| `text_content` | Strings differ in the corresponding text region (`expected`, `actual`), including small Unicode differences |
| `control_missing` / `control_extra` / `control_position` | A platform control is on one side only or offset |
| `canvas` | The renderings have different sizes |

## Configuration

Optional `twinshot.toml`, passed with `--config`:

```toml
[tolerance]
position = 2.0          # dp/pt, platform controls
text_position = 1.0     # dp/pt, drawn text
size = 2.0              # dp/pt, drawn text
color_delta_e = 3.0     # CIELAB ΔE
min_cluster_area = 6.0  # dp²
```

## Limitations

- Validated on one rendered screen pair (see [`examples/`](examples/)), on
  the home feed of Jetsnack (android/compose-samples) and a SwiftUI port of
  it, in light and dark themes and with Japanese strings, on Japanese test
  screens rendered on both platforms (long lists, wrapping paragraphs,
  fractional sizes, custom line heights, two columns), and on 15 synthetic
  screen patterns ([`tests/test_patterns.py`](tests/test_patterns.py)).
- Two columns side by side that drift apart independently (e.g. fractional
  font sizes in one column) cannot be aligned and are reported.
- Fractional font sizes: line heights do not come out in whole pixels, so
  long screens drift (reported as gradual spacing), and lines come out about
  0.15dp per character wider on one platform. Use whole sizes in tests.
- The test font's line metrics assume 3x rendering.
- iOS text capture depends on SwiftUI's internal view-debug API and serialized
  tree layout. Validated with iOS 26.5; other versions need verification. The
  regression suite covers List, Form, lazy stacks, grids, nested scrolling,
  navigation content, mixed styling and Unicode strings. UIKit navigation
  titles are not present in this tree and remain pixel-compared.
- Text regions that overlap are treated as one region; independently layered
  text can be ambiguous. Strings are checked even when their color contrast
  is too low to measure drawn size or color.
- Truncated text (an ellipsis at the end) is cut at a different character on
  each platform and is reported; approve it.
- Text that does not go through the app's font entry point (system fonts set
  directly, emoji, scripts the test font lacks) has its string and frame
  recorded when SwiftUI exposes it, but can still
  cause font-driven layout or rendering differences. Text embedded in images
  is compared only as pixels. The bundled test font covers Latin,
  Greek and Cyrillic; `fonts/make_test_fonts.py --japanese` makes a Japanese
  one.
- iOS controls are found by the UIKit class SwiftUI draws them with, which
  Apple does not guarantee. Switches, progress views, sliders, steppers,
  segmented, wheel and date pickers and text fields are checked by
  [`NativeControlsTests`](ios/Tests/TwinshotCaptureTests/NativeControlsTests.swift),
  which fails when an iOS release changes this. Menu pickers
  (`.pickerStyle(.menu)`) and gauges are not found. A control that is not
  found is compared as pixels and shows up as a difference.
- iOS renders taller or wider than 8192 pixels come out blank, so the capture
  refuses them; split long screens.
- Composables drawn through a shared-element overlay
  (`renderInSharedTransitionScopeOverlay`) are missing from the recorded
  components; findings there use coordinates when no containing component is recorded.
- Shadows and blur are not compared; render without them (see Usage).

## Development

```sh
uv sync
uv run pytest
TEST_RUNNER_SWIFTUI_VIEW_DEBUG=287 xcodebuild test -scheme TwinshotCapture -destination 'platform=iOS Simulator,name=iPhone 17 Pro'
./examples/run-demo.sh   # needs Xcode with a booted simulator and a JDK
```

See [CONTRIBUTING.md](CONTRIBUTING.md) and the
[capture format](docs/capture-format.md).

## License

[Apache-2.0](LICENSE). The test fonts in [`fonts/`](fonts/) (Noto Sans
Twinshot) are renamed modified versions of Noto Sans
([`fonts/source/`](fonts/source/)) under the
[SIL Open Font License](fonts/OFL.txt), made with
[`fonts/make_test_fonts.py`](fonts/make_test_fonts.py).
