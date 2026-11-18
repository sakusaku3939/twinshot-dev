"""Platform-neutral capture format.

A capture is a directory holding ``capture.json`` and the screenshot it
references. It records one rendered screen and where text and platform
controls are, as far as the UI toolkit tells without app changes: text as
element frames with their visible strings. All geometry is in
logical units (dp on Android, pt on iOS); ``scale`` converts logical units to
screenshot pixels.
"""

from __future__ import annotations

import json
from dataclasses import dataclass, field
from pathlib import Path

SCHEMA = "twinshot/capture@4"

NATIVE_KINDS = ("switch", "checkbox", "radio", "slider", "progress", "picker", "textfield")
"""Controls whose look belongs to the platform. Only their position is compared."""

KINDS = ("text",) + NATIVE_KINDS


@dataclass(frozen=True)
class Rect:
    x: float
    y: float
    w: float
    h: float

    @classmethod
    def from_list(cls, values: list[float]) -> Rect:
        x, y, w, h = values
        return cls(float(x), float(y), float(w), float(h))

    def to_list(self) -> list[float]:
        return [round(self.x, 2), round(self.y, 2), round(self.w, 2), round(self.h, 2)]

    @property
    def center(self) -> tuple[float, float]:
        return self.x + self.w / 2, self.y + self.h / 2


@dataclass
class Element:
    kind: str
    frame: Rect
    text: str | None = None

    @classmethod
    def from_dict(cls, data: dict) -> Element:
        kind = data["kind"]
        if kind not in KINDS:
            raise ValueError(f"unknown element kind {kind!r}, expected one of {KINDS}")
        text = data.get("text")
        if kind == "text" and not isinstance(text, str):
            raise ValueError("text elements must include a string")
        return cls(kind=kind, frame=Rect.from_list(data["frame"]), text=text)

    def to_dict(self) -> dict:
        out: dict = {"kind": self.kind, "frame": self.frame.to_list()}
        if self.text is not None:
            out["text"] = self.text
        return out


@dataclass
class Component:
    """A composable or view called from the app's code, for naming findings."""

    name: str
    source: str
    frame: Rect
    path: list[str] = field(default_factory=list)
    """Names of the app components it is inside, outermost first."""

    @classmethod
    def from_dict(cls, data: dict) -> Component:
        return cls(data["name"], data["source"], Rect.from_list(data["frame"]), list(data.get("path", [])))

    def to_dict(self) -> dict:
        return {"name": self.name, "source": self.source, "frame": self.frame.to_list(), "path": self.path}

    def describe(self) -> str:
        inside = f" in {' > '.join(self.path[-2:])}" if self.path else ""
        source = f" ({self.source})" if self.source else ""
        return f"{self.name}{source}{inside}"


@dataclass
class Capture:
    name: str
    platform: str
    scale: float
    size: tuple[float, float]
    screenshot: Path
    elements: list[Element] = field(default_factory=list)
    components: list[Component] = field(default_factory=list)

    @classmethod
    def load(cls, path: Path) -> Capture:
        path = Path(path)
        json_path = path / "capture.json" if path.is_dir() else path
        data = json.loads(json_path.read_text(encoding="utf-8"))
        if data.get("schema") != SCHEMA:
            raise ValueError(f"{json_path}: unsupported schema {data.get('schema')!r}, expected {SCHEMA!r}")
        width, height = data["size"]
        return cls(
            name=json_path.parent.name,
            platform=data["platform"],
            scale=float(data["scale"]),
            size=(float(width), float(height)),
            screenshot=json_path.parent / data["screenshot"],
            elements=[Element.from_dict(e) for e in data.get("elements", [])],
            components=[Component.from_dict(c) for c in data.get("components", [])],
        )

    def save(self, directory: Path) -> Path:
        directory = Path(directory)
        directory.mkdir(parents=True, exist_ok=True)
        data = {
            "schema": SCHEMA,
            "platform": self.platform,
            "scale": self.scale,
            "size": [self.size[0], self.size[1]],
            "screenshot": self.screenshot.name,
            "elements": [e.to_dict() for e in self.elements],
        }
        if self.components:
            data["components"] = [c.to_dict() for c in self.components]
        out = directory / "capture.json"
        out.write_text(json.dumps(data, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
        return out


def load_screens(path: Path) -> dict[str, Capture]:
    """Captures under ``path``: the directory itself, or one per subdirectory."""
    path = Path(path)
    if (path / "capture.json").exists() or path.suffix == ".json":
        capture = Capture.load(path)
        return {capture.name: capture}
    screens = {d.name: Capture.load(d) for d in sorted(path.iterdir()) if (d / "capture.json").exists()}
    if not screens:
        raise ValueError(f"{path}: no capture.json found")
    return screens
