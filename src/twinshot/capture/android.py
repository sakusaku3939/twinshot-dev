"""Capture from an Android device or emulator through adb.

Uses ``screencap`` for pixels and ``uiautomator dump`` for the accessibility
tree. Jetpack Compose exposes ``Modifier.testTag`` as the resource id only when
``testTagsAsResourceId`` is enabled on a parent semantics node.
"""

from __future__ import annotations

import re
import subprocess
import xml.etree.ElementTree as ET
from pathlib import Path

from PIL import Image

from ..model import Capture, Node, Rect

# Ordered: the first matching suffix wins. Compose reports roles through the
# same class names (Role.Button -> android.widget.Button, ...).
CLASS_KINDS = (
    ("Keyboard", "keyboard"),
    ("Switch", "switch"),
    ("SwitchCompat", "switch"),
    ("ToggleButton", "switch"),
    ("CheckBox", "checkbox"),
    ("RadioButton", "radio"),
    ("SeekBar", "slider"),
    ("RatingBar", "slider"),
    ("ProgressBar", "progress"),
    ("NumberPicker", "picker"),
    ("DatePicker", "picker"),
    ("TimePicker", "picker"),
    ("Spinner", "picker"),
    ("EditText", "textfield"),
    ("AutoCompleteTextView", "textfield"),
    ("Toolbar", "toolbar"),
    ("ActionBar", "toolbar"),
    ("TabWidget", "tabbar"),
    ("BottomNavigationView", "tabbar"),
    ("WebView", "webview"),
    ("ImageButton", "button"),
    ("Button", "button"),
    ("ImageView", "image"),
    ("TextView", "text"),
    ("ScrollView", "scroll"),
    ("RecyclerView", "scroll"),
    ("ListView", "scroll"),
    ("Layout", "container"),
    ("View", "container"),
)

BOUNDS = re.compile(r"\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]")
INSETS = re.compile(r"type=(statusBars|navigationBars|ime|mandatorySystemGestures)\b[^\n]*?frame=\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\][^\n]*?visible=(true|false)")


def kind_for(class_name: str) -> str:
    simple = class_name.rsplit(".", 1)[-1]
    for suffix, kind in CLASS_KINDS:
        if suffix in simple:
            return kind
    return "other"


def _rect(bounds: str, scale: float) -> Rect:
    match = BOUNDS.fullmatch(bounds)
    if not match:
        raise ValueError(f"unexpected bounds {bounds!r}")
    x0, y0, x1, y1 = (int(v) for v in match.groups())
    return Rect(x0 / scale, y0 / scale, (x1 - x0) / scale, (y1 - y0) / scale)


def _node(element: ET.Element, scale: float) -> Node:
    resource_id = element.get("resource-id") or ""
    if resource_id.startswith("android:id/"):
        # Framework containers (android:id/content, ...) are not app elements.
        resource_id = ""
    elif ":id/" in resource_id:
        resource_id = resource_id.split(":id/", 1)[1]
    class_name = element.get("class") or ""
    kind = kind_for(class_name)
    if kind in ("container", "other") and element.get("checkable") == "true":
        # Compose toggles (Switch, Checkbox) report a generic View class.
        kind = "switch"
    return Node(
        kind=kind,
        frame=_rect(element.get("bounds", "[0,0][0,0]"), scale),
        id=resource_id or None,
        native_class=class_name or None,
        text=element.get("text") or None,
        children=[_node(child, scale) for child in element.findall("node")],
    )


def parse_hierarchy(xml: str, scale: float, size: tuple[float, float]) -> Node:
    root = ET.fromstring(xml)
    return Node(
        kind="container",
        frame=Rect(0, 0, size[0], size[1]),
        children=[_node(child, scale) for child in root.findall("node")],
    )


def parse_system_insets(dumpsys: str, scale: float) -> list[Rect]:
    """System bar and IME frames from ``dumpsys window`` InsetsSource lines."""
    rects: list[Rect] = []
    for kind, x0, y0, x1, y1, visible in INSETS.findall(dumpsys):
        if kind == "mandatorySystemGestures" or visible != "true":
            continue
        rect = Rect(int(x0) / scale, int(y0) / scale, (int(x1) - int(x0)) / scale, (int(y1) - int(y0)) / scale)
        if rect.area > 0 and rect not in rects:
            rects.append(rect)
    return rects


def parse_density(output: str) -> int:
    override = re.search(r"Override density:\s*(\d+)", output)
    physical = re.search(r"Physical density:\s*(\d+)", output)
    match = override or physical
    if not match:
        raise ValueError(f"cannot read density from {output!r}")
    return int(match.group(1))


def _adb(serial: str | None, *args: str) -> bytes:
    command = ["adb", *(["-s", serial] if serial else []), *args]
    return subprocess.run(command, check=True, capture_output=True).stdout


def capture(out_dir: Path, serial: str | None = None) -> Capture:
    out_dir = Path(out_dir)
    out_dir.mkdir(parents=True, exist_ok=True)
    scale = parse_density(_adb(serial, "shell", "wm", "density").decode()) / 160

    png = _adb(serial, "exec-out", "screencap", "-p")
    screenshot = out_dir / "screenshot.png"
    screenshot.write_bytes(png)

    dump = _adb(serial, "exec-out", "uiautomator", "dump", "/dev/tty").decode("utf-8")
    xml = dump[: dump.rindex("</hierarchy>") + len("</hierarchy>")]
    (out_dir / "uiautomator.xml").write_text(xml, encoding="utf-8")

    with Image.open(screenshot) as image:
        size = (image.width / scale, image.height / scale)
    dumpsys = _adb(serial, "shell", "dumpsys", "window").decode("utf-8", errors="replace")
    result = Capture(
        platform="android",
        scale=scale,
        size=size,
        screenshot=screenshot,
        root=parse_hierarchy(xml, scale, size),
        system_rects=parse_system_insets(dumpsys, scale),
    )
    result.save(out_dir)
    return result
