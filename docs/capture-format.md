# Capture format (`twinshot/capture@1`)

A capture is a directory with `capture.json` and the screenshot it names.
Anything that writes this format can feed `twinshot compare`; the Android
adapter and the XCUITest helper are two such writers.

```json
{
  "schema": "twinshot/capture@1",
  "platform": "android",
  "scale": 3.0,
  "size": [402, 874],
  "screenshot": "screenshot.png",
  "system_rects": [[0, 0, 402, 44], [0, 850, 402, 24]],
  "root": {
    "kind": "container",
    "frame": [0, 0, 402, 874],
    "children": [
      {"kind": "text", "id": "title", "text": "Profile", "frame": [16, 60, 88, 34]}
    ]
  }
}
```

| Field | Meaning |
|---|---|
| `scale` | Screenshot pixels per logical unit (dp / pt). |
| `size` | Screen size in logical units. |
| `system_rects` | Areas drawn by the OS (status bar, navigation bar, keyboard). Masked on both sides. |
| `root` | Element tree. The root spans the screen. |

Element fields:

| Field | Meaning |
|---|---|
| `kind` | One of `container text image button switch checkbox radio slider progress picker textfield navbar tabbar toolbar keyboard alert scroll webview other`. Unknown values read as `other`. |
| `frame` | `[x, y, width, height]` in logical units, screen coordinates. |
| `id` | Cross-platform element id. Repeated ids are matched by order (`chip`, `chip#2`, ...). |
| `text` | Rendered text, when the element shows text. Not an accessibility description. |
| `class` | Native class, for diagnostics only. |
| `children` | Child elements, in drawing order. |
