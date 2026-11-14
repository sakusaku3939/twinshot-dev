# twinshot

Visual parity checker for iOS ⇔ Android UIs.

When a screen is ported from one platform to the other, twinshot tells you
whether the port *looks* the same: layout, spacing, sizes, colors, shapes,
images and text. Differences the platforms are supposed to have are left
out: glyph rendering and platform controls (switches, pickers).

Either platform can be the reference. It needs **no element ids and no
changes to how screens are built**: screens are rendered in isolation with
the same test font on both sides, and compared from pixels plus the text and
controls the UI toolkit already exposes. Intended differences are approved
once, in a file reviewed like code.

![Android base, iOS target with three planted differences, and the differing pixels](docs/demo-report.png)

```
$ twinshot compare captures/android captures/ios
FAIL profile: 7 finding(s), 86% pixel-compared (text 8%, controls 1%)
  [color] box containing "Follow" is filled with #6C63FF instead of #5B6CFF
  [pixels] box containing "Follow": 1 differing area(s), largest 13059 dp²
  [size] box containing "128" is +3 wider and +0 taller
  [shape] box containing "4.2k" outline differs in 1 place(s), largest 7 dp²
  [size] box containing "312" is +3 wider and +0 taller
  [color] box near "Followers" at (152, 327) 56x57 is filled with #2EC4B6 instead of #06D6A0
  [pixels] box near "Followers" at (152, 327) 56x57: 1 differing area(s), largest 2881 dp²
```

> Status: prototype, validated on one sample screen (see [`examples/`](examples/)).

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

1. **Render.** Each screen is rendered off-device at the same logical size
   and scale on both platforms (e.g. 402×874 at 3x): Compose on the JVM with
   Robolectric, SwiftUI with `UIHostingController` in a unit test. Both use
   the same test font (Noto Sans, in [`fonts/`](fonts/)), so text takes the
   same space and cannot push the rest of the layout around.
2. **Mask.** Text and platform controls come from what the toolkit exposes
   without app changes (Compose semantics, SwiftUI accessibility). Their areas
   are masked from the pixel comparison and checked separately.
3. **Boxes from pixels.** Inside a region, the dominant color is the
   background and every connected area of another color is a child box: a
   card, a button, an avatar, a chip. Boxes nest a few levels deep. No ids
   are needed.
4. **Match and compare.** Child boxes of matched parents are paired by
   overlap. Each pair is compared on its own: drawn size, position in its
   parent, fill color, outline, and its own pixels. One shifted box is one
   finding, not a cascade.
5. **One pixel rule.** A pixel differs when its color lies outside the range
   of colors within 1dp on the other side by more than `color_delta_e`,
   checked both ways. Anti-aliased edges fall inside that range; an added
   line or a recolored fill does not. A box fails when connected differing
   pixels reach `min_cluster_area`.
6. **Text.** Texts are paired by string. Their drawn ink (not the layout box,
   which the platforms size differently) is compared for size, position in
   its box, color and line count.

## Install

```sh
uv tool install git+https://github.com/sakusaku3939/twinshot
```

Python 3.11+.

## Usage

### 1. Give the app one place to swap the font

Production code keeps its fonts; tests pass the shared font through a single
entry point.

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

iOS, in a unit test hosted by the app, with the `TwinshotCapture` Swift package:

```swift
func testProfile() throws {
    try Twinshot.capture(
        ProfileScreen().environment(\.appFontFaces, testFaces),
        size: CGSize(width: 402, height: 874),
        to: URL(fileURLWithPath: out).appendingPathComponent("profile")
    )
}
```

Each call writes one capture directory. Name screens the same on both sides.

### 3. Compare

```sh
twinshot compare captures/android captures/ios --approvals twinshot-approvals
```

The first argument is the reference. Exit code 0 means every finding is
approved, 1 means open findings or missing screens, 2 means an input error.
`twinshot-out/` holds `report.json` and one PNG per screen (base, target,
differing pixels; text tinted blue, controls orange).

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
| `size` | A box is more than `size` wider or taller |
| `position` | A box is offset by more than `position` within its parent box |
| `color` | A box's fill differs by more than `color_delta_e` |
| `shape` | A box's outline differs (corner radius, notch) by at least `min_cluster_area` |
| `pixels` | Connected differing pixels inside a box reach `min_cluster_area` |
| `missing` / `extra` | A box exists on one side only |
| `text_missing` / `text_extra` | A string is on one side only (also how a changed string shows up) |
| `text_size` / `text_position` | Drawn text differs in size or position within its box |
| `text_color` / `text_lines` | Ink color or line count differs |
| `control_missing` / `control_extra` / `control_position` | A platform control is on one side only or offset |
| `canvas` | The renderings have different sizes |

## Configuration

Optional `twinshot.toml`, passed with `--config`:

```toml
[tolerance]
position = 2.0          # dp/pt
size = 2.0              # dp/pt
color_delta_e = 5.0     # CIELAB ΔE
min_cluster_area = 6.0  # dp²
```

## Limitations

- Validated on one rendered screen pair (see [`examples/`](examples/)).
  [`tests/test_patterns.py`](tests/test_patterns.py) draws 15 synthetic screen
  patterns twice with a small rendering perturbation. 7 pass; 8 are known
  failures, marked in the test with the reason: 1dp dividers and borders,
  a dialog over a dimmed screen, shadows with a different blur, gradients and
  photos.
- A box whose size differs is compared by size and fill color only; its
  pixels are compared once the size matches.
- Boxes are named after nearby text and their position, not after
  components.
- iOS: SwiftUI builds its accessibility tree only while an assistive
  technology is active. The capture helper switches it on for the test
  process through a private accessibility API
  (`_AXSApplicationAccessibilitySetEnabled`). Test-only, never in the app.
- iOS: an icon-only button exposes a description rather than visible text
  and is compared as pixels. Text fields and progress indicators are not
  recognized yet.
- Platform controls are matched by kind in reading order; two adjacent
  controls of the same kind can be swapped without a finding.

## Development

```sh
uv sync
uv run pytest
./examples/run-demo.sh   # needs Xcode with a booted simulator and a JDK
```

See [CONTRIBUTING.md](CONTRIBUTING.md) and the
[capture format](docs/capture-format.md).

## License

[Apache-2.0](LICENSE). The test font in [`fonts/`](fonts/) is Noto Sans under
the [SIL Open Font License](fonts/OFL.txt).
