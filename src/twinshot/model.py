"""Platform-neutral capture format.

A capture is a directory holding ``capture.json`` and the screenshot it
references. All geometry is in logical units (dp on Android, pt on iOS);
``scale`` converts logical units to screenshot pixels.
"""

from __future__ import annotations

import json
from dataclasses import dataclass, field
from pathlib import Path

SCHEMA = "twinshot/capture@1"
ROOT_ID = "__root__"

KINDS = (
    "container",
    "text",
    "image",
    "button",
    "switch",
    "checkbox",
    "radio",
    "slider",
    "progress",
    "picker",
    "textfield",
    "navbar",
    "tabbar",
    "toolbar",
    "keyboard",
    "alert",
    "scroll",
    "webview",
    "other",
)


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
    def area(self) -> float:
        return max(self.w, 0.0) * max(self.h, 0.0)


@dataclass
class Node:
    kind: str
    frame: Rect
    id: str | None = None
    native_class: str | None = None
    text: str | None = None
    children: list[Node] = field(default_factory=list)

    @classmethod
    def from_dict(cls, data: dict) -> Node:
        kind = data.get("kind", "other")
        if kind not in KINDS:
            kind = "other"
        return cls(
            kind=kind,
            frame=Rect.from_list(data["frame"]),
            id=data.get("id") or None,
            native_class=data.get("class"),
            text=data.get("text") or None,
            children=[cls.from_dict(c) for c in data.get("children", [])],
        )

    def to_dict(self) -> dict:
        out: dict = {"kind": self.kind, "frame": self.frame.to_list()}
        if self.id:
            out["id"] = self.id
        if self.native_class:
            out["class"] = self.native_class
        if self.text:
            out["text"] = self.text
        if self.children:
            out["children"] = [c.to_dict() for c in self.children]
        return out


@dataclass
class Capture:
    platform: str
    scale: float
    size: tuple[float, float]
    screenshot: Path
    root: Node
    system_rects: list[Rect] = field(default_factory=list)

    @classmethod
    def load(cls, path: Path) -> Capture:
        path = Path(path)
        json_path = path / "capture.json" if path.is_dir() else path
        data = json.loads(json_path.read_text(encoding="utf-8"))
        if data.get("schema") != SCHEMA:
            raise ValueError(f"{json_path}: unsupported schema {data.get('schema')!r}, expected {SCHEMA!r}")
        width, height = data["size"]
        return cls(
            platform=data["platform"],
            scale=float(data["scale"]),
            size=(float(width), float(height)),
            screenshot=json_path.parent / data["screenshot"],
            root=Node.from_dict(data["root"]),
            system_rects=[Rect.from_list(r) for r in data.get("system_rects", [])],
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
            "system_rects": [r.to_list() for r in self.system_rects],
            "root": self.root.to_dict(),
        }
        out = directory / "capture.json"
        out.write_text(json.dumps(data, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
        return out
