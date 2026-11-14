# Capture format (`twinshot/capture@2`)

A capture is a directory with `capture.json` and the screenshot it names,
for one rendered screen. Anything that writes this format can feed
`twinshot compare`; `android/capture` (Compose) and the `TwinshotCapture`
Swift package (SwiftUI) are two such writers. A directory of captures holds
one subdirectory per screen, named the same on both platforms.

```json
{
  "schema": "twinshot/capture@2",
  "platform": "android",
  "scale": 3.0,
  "size": [402, 874],
  "screenshot": "screenshot.png",
  "elements": [
    {"kind": "text", "frame": [16, 16, 91.7, 38.3], "text": "Profile"},
    {"kind": "button", "frame": [32, 168, 338, 44], "text": "Follow"},
    {"kind": "switch", "frame": [318, 409.7, 52, 32]}
  ]
}
```

| Field | Meaning |
|---|---|
| `scale` | Screenshot pixels per logical unit (dp / pt). |
| `size` | Rendering size in logical units. |
| `elements` | What the UI toolkit exposes without app changes. Order does not matter. |

Element fields:

| Field | Meaning |
|---|---|
| `kind` | `text`; `button` (a button whose visible title is merged into it); or a platform control: `switch`, `checkbox`, `radio`, `slider`, `progress`, `picker`, `textfield`. |
| `frame` | `[x, y, width, height]` in logical units. |
| `text` | Visible text, for `text` and `button`. Not an accessibility description. |

Everything else on screen (cards, images, dividers, backgrounds) is found
from pixels and needs no entry.
