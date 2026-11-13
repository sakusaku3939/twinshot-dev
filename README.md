# twinshot

Visual parity checker for iOS ⇔ Android UIs.

When an app is ported from one platform to the other, twinshot tells you
whether the port *looks* the same: layout, spacing, colors, images and custom
drawing. Differences the platforms are supposed to have are left out by
design: system fonts, native controls (switches, pickers), blur, system bars
and keyboards.

Either platform can be the reference. The report is JSON first, so a coding
agent can read the findings and fix the port in a loop.

![Android base, iOS target with three planted differences, and the diff](docs/demo-report.png)

```
$ twinshot compare captures/android captures/ios
FAIL: 5 finding(s), 25/25 elements matched, 75% of the screen pixel-compared (text 6%, native 1%, ignored 9%)
  [pixels] follow_button: 98.9% of compared pixels differ (mean ΔE 8.2)
  [size] stat is +2.7 wider and +0.0 taller than the base
  [size] stat#2 is +2.7 wider and +0.0 taller than the base
  [size] stat#3 is +2.7 wider and +0.0 taller than the base
  [pixels] chip#3: 95.3% of compared pixels differ (mean ΔE 23.9)
```

> Status: prototype. The approach is validated on one sample screen in
> [`examples/`](examples/); thresholds will need tuning on real apps.

## How it works

Comparing two whole screenshots fails immediately: a font that is 1pt taller
pushes every pixel below it, and the whole screen turns red. twinshot
compares **region by region** along the UI tree instead.

1. **Same canvas.** Both devices run at the same logical size and scale
   (e.g. 402×874 at 3x), so 1dp = 1pt = 3px. Screenshots are converted to sRGB
   and downscaled to 1px per dp/pt, which averages out sub-pixel
   anti-aliasing differences between Skia and Core Graphics.
2. **Pixel ownership.** Every pixel belongs to the deepest element with an id
   that covers it. Elements without an id fold into their parent, so
   undecorated dividers and backgrounds are still compared.
3. **Masking by kind.** Each element is compared in one of four modes,
   chosen from its kind:

   | Mode | Kinds (default) | What is compared |
   |---|---|---|
   | `pixel` | container, image, button, scroll, toolbar, other | Pixels, after alignment |
   | `text` | text, labelled buttons | String, background color, ink color, line count. Never glyphs |
   | `frame` | switch, checkbox, radio, slider, progress, picker, textfield, navbar, tabbar, webview | Position only |
   | `ignore` | keyboard, alert, system bars | Nothing |

   Elements of unknown kind are compared (`pixel`), so a gap in the rules
   shows up as a finding instead of a silent miss.
4. **Per-region alignment.** Each matched pair is aligned on its own within a
   few dp before its pixels are compared. The offset is then reported as a
   position difference relative to the parent. A shifted element produces one
   finding, not a cascade.
5. **Drawn bounds.** Accessibility frames include touch-target padding
   (Compose reports 48dp for a 44dp button). Size and position are measured on
   what is actually drawn inside the frame.
6. **Perceptual color.** Pixels differ when their CIELAB ΔE exceeds the
   threshold and no neighbor on the other side matches. On edges, partial
   coverage is tolerated in proportion to local contrast.

The report states how much of the screen was pixel-compared and how much was
masked, so a pass on a screen that is mostly text or native controls is
visibly weaker than a pass on a custom-drawn one.

## Install

```sh
uv tool install git+https://github.com/sakusaku3939/twinshot
# or, from a checkout
uv sync && uv run twinshot --help
```

Python 3.11+.

## Usage

### 1. Give elements the same ids on both platforms

| Platform | Id |
|---|---|
| Jetpack Compose | `Modifier.testTag("follow_button")`, with `Modifier.semantics { testTagsAsResourceId = true }` on a root |
| Android View | `android:id="@+id/follow_button"` |
| SwiftUI | `.accessibilityIdentifier("follow_button")`; containers also need `.accessibilityElement(children: .contain)` |
| UIKit | `view.accessibilityIdentifier = "follow_button"` |

When a coding agent ports a screen, tell it to carry ids over unchanged.

### 2. Put both devices on the same canvas

Pick an iOS simulator and make the Android emulator match its logical size at
the same scale. For a 402×874pt iPhone at 3x:

```sh
adb shell wm size 1206x2622
adb shell wm density 480
adb shell settings put system font_scale 1.0
```

Freeze dynamic content (clock, network, notifications) with
`xcrun simctl status_bar <udid> override ...` and Android's
[System UI demo mode](https://android.googlesource.com/platform/frameworks/base/+/master/packages/SystemUI/docs/demo_mode.md).

### 3. Capture

Android, with the screen open on the device:

```sh
twinshot capture android --out captures/android
```

iOS, from an XCUITest. Add this repository as a Swift package to the UI test
target and link `TwinshotCapture`:

```swift
import TwinshotCapture

func testCaptureProfile() throws {
    let app = XCUIApplication()
    app.launch()
    try Twinshot.capture(app, to: URL(fileURLWithPath: "/tmp/captures/ios"))
}
```

Simulator UI tests run on the host Mac, so any host path works.

### 4. Compare

```sh
twinshot compare captures/android captures/ios --out twinshot-out
```

The first argument is the reference. Exit code 0 means no findings, 1 means
findings, 2 means an input error. `twinshot-out/` holds `report.json` and
`report.png` (base, target, diff; text areas tinted blue, native controls
orange, ignored areas gray).

## Findings

| Check | Meaning |
|---|---|
| `missing` / `extra` | Element exists on one side only |
| `size` | Drawn size differs by more than `size` (text: relative `text_width_ratio`; height via line count) |
| `position` | Offset from the parent differs by more than `position`, on the best-agreeing edge (start, center, end) |
| `pixels` | More than `pixel_mismatch_ratio` of the region's pixels differ |
| `color` | Regions of different size: dominant color differs |
| `text` | Different string |
| `text_color` / `background` | Ink or background color of a text or label differs |
| `text_lines` | Different number of lines (estimated from pixels) |

## Configuration

Optional `twinshot.toml`, passed with `--config`:

```toml
[tolerance]
position = 2.0              # dp/pt
size = 2.0                  # dp/pt
text_width_ratio = 0.15     # fonts differ in advance width
text_position = 4.0         # fonts differ in ascent and line height
color_delta_e = 5.0         # CIELAB ΔE per pixel
pixel_mismatch_ratio = 0.02
search_radius = 4           # alignment search, dp/pt
edge = 1                    # border pixels skipped per region

[kinds]                     # change the mode of a whole kind
navbar = "pixel"            # e.g. when the app bar is custom-drawn on both sides

[ids]                       # change the mode of one element
hero_blur = "frame"         # a blurred background that cannot match
```

Overrides are for elements whose look *should* differ. There is no need to
register elements up front: run once, and turn each intentional difference
into an `[ids]` entry.

## Limitations

- Only elements with an id get their own findings. Unidentified elements are
  still pixel-compared, but differences are attributed to their parent.
- Text inside a `pixel` region without its own element (e.g. drawn on a
  canvas) is compared as pixels and will differ between fonts.
- Regions whose size differs are compared by dominant color only.
- The iOS home indicator is not reported by XCUITest. System areas of either
  side are masked on both, so against Android the navigation bar mask covers
  it; iOS-to-iOS comparisons would compare it as part of the root.
- Line counts are estimated from rows of ink pixels.
- Validated so far on one screen pair (see [`examples/`](examples/)).

## Development

```sh
uv sync
uv run pytest
./examples/run-demo.sh   # needs a booted simulator and a running emulator
```

See [CONTRIBUTING.md](CONTRIBUTING.md) and the
[capture format](docs/capture-format.md).

## License

[Apache-2.0](LICENSE)
