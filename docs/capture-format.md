# Capture format (`twinshot/capture@3`)

A capture is a directory with `capture.json` and the screenshot it names,
for one rendered screen. Anything that writes this format can feed
`twinshot compare`; `android/capture` (Compose) and the `TwinshotCapture`
Swift package (SwiftUI) are two such writers. A directory of captures holds
one subdirectory per screen, named the same on both platforms.

```json
{
  "schema": "twinshot/capture@3",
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
| `text_mask` | Optional image at screenshot resolution whose non-black pixels are glyphs (written by the iOS helper). |
| `components` | Optional. Composables called from the app's code: `name`, `source` (`File.kt:line`), `frame`, and `path` (the app composables it is inside). Used only to name findings. |

Element fields:

| Field | Meaning |
|---|---|
| `kind` | `text`, or a platform control: `switch`, `checkbox`, `radio`, `slider`, `progress`, `picker`, `textfield`. |
| `frame` | `[x, y, width, height]` in logical units. |
| `text` | Visible text, for `text`. Optional; used to name findings. |

Text can be given as frames, as a mask, or both. Everything else on screen
(cards, images, dividers, backgrounds) is compared as pixels and needs no
entry.
