# Capture format (`twinshot/capture@4`)

A capture is a directory with `capture.json` and the screenshot it names,
for one rendered screen. Anything that writes this format can feed
`twinshot compare`; `android/capture` (Compose) and the `TwinshotCapture`
Swift package (SwiftUI) are two such writers. A directory of captures holds
one subdirectory per screen, named the same on both platforms.

```json
{
  "schema": "twinshot/capture@4",
  "platform": "android",
  "scale": 3.0,
  "size": [402, 874],
  "screenshot": "screenshot.png",
  "elements": [
    {"kind": "text", "frame": [16, 16, 91.7, 38.3], "text": "Profile"},
    {"kind": "switch", "frame": [318, 409.7, 52, 32]}
  ]
}
```

| Field | Meaning |
|---|---|
| `scale` | Screenshot pixels per logical unit (dp / pt). |
| `size` | Rendering size in logical units. |
| `elements` | Text frames and platform controls. Order does not matter. |
| `components` | Optional. App composables or SwiftUI views: `name`, `source` (`File.kt:line`, empty for iOS), `frame`, and `path` (the app composables it is inside). Used only to name findings. |

Element fields:

| Field | Meaning |
|---|---|
| `kind` | `text`, or a platform control: `switch`, `checkbox`, `radio`, `slider`, `progress`, `picker`, `textfield`. |
| `frame` | `[x, y, width, height]` in logical units. |
| `text` | Required string for `kind: text`. Compared exactly after regions are paired by position. |

Version 4 requires text frames and strings on both platforms. Older captures
must be rendered again; there is no conversion or compatibility mode.

Everything else on screen
(cards, images, dividers, backgrounds) is compared as pixels and needs no
entry.
