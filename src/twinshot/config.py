"""Comparison rules and tolerances.

Every element is compared in one of four modes:

``pixel``
    The element's own pixels (minus excluded descendants) are compared after
    aligning the two regions.
``text``
    Glyphs are never compared. The string, background color, ink color and
    line count are compared instead. Used for text.

A ``pixel`` element that shows a merged label (a button whose title is not a
separate element) has only the drawn label area masked; its label gets the
``text`` checks except background, which the pixel comparison covers.
``frame``
    Only position is compared. Used for OS-native controls whose look and
    intrinsic size are owned by the platform (switches, pickers, ...).
``ignore``
    Nothing is compared and the area is masked out (keyboards, alerts).

The mode of an element comes from its kind. Users override it per kind or
per element id in ``twinshot.toml``.
"""

from __future__ import annotations

import tomllib
from dataclasses import dataclass, field
from pathlib import Path

from .model import KINDS

MODES = ("pixel", "text", "frame", "ignore")

DEFAULT_KIND_MODES: dict[str, str] = {
    "container": "pixel",
    "image": "pixel",
    "button": "pixel",
    "scroll": "pixel",
    "toolbar": "pixel",
    "other": "pixel",
    "text": "text",
    "switch": "frame",
    "checkbox": "frame",
    "radio": "frame",
    "slider": "frame",
    "progress": "frame",
    "picker": "frame",
    "textfield": "frame",
    "navbar": "frame",
    "tabbar": "frame",
    "webview": "frame",
    "keyboard": "ignore",
    "alert": "ignore",
}


@dataclass
class Tolerance:
    position: float = 2.0
    """Allowed position difference relative to the parent, in dp/pt."""
    size: float = 2.0
    """Allowed width/height difference, in dp/pt."""
    text_width_ratio: float = 0.15
    """Allowed relative width difference for text, since fonts differ in advance width."""
    text_position: float = 4.0
    """Allowed position difference for text, since fonts differ in ascent and line height."""
    color_delta_e: float = 5.0
    """CIELAB ΔE by which a pixel may fall outside the colors within 1dp/pt on the other side."""
    min_cluster_area: float = 6.0
    """Area of connected differing pixels at which a region fails, in dp²/pt²."""
    search_radius: int = 4
    """Alignment search radius, in dp/pt."""


@dataclass
class Config:
    tolerance: Tolerance = field(default_factory=Tolerance)
    kind_modes: dict[str, str] = field(default_factory=lambda: dict(DEFAULT_KIND_MODES))
    id_modes: dict[str, str] = field(default_factory=dict)

    @classmethod
    def load(cls, path: Path | None) -> Config:
        config = cls()
        if path is None:
            return config
        data = tomllib.loads(Path(path).read_text(encoding="utf-8"))
        for key, value in data.get("tolerance", {}).items():
            if not hasattr(config.tolerance, key):
                raise ValueError(f"{path}: unknown tolerance {key!r}")
            setattr(config.tolerance, key, type(getattr(config.tolerance, key))(value))
        for kind, mode in data.get("kinds", {}).items():
            if kind not in KINDS:
                raise ValueError(f"{path}: unknown kind {kind!r}")
            config.kind_modes[kind] = _check_mode(path, mode)
        for element_id, mode in data.get("ids", {}).items():
            config.id_modes[element_id] = _check_mode(path, mode)
        return config


def _check_mode(path: Path, mode: str) -> str:
    if mode not in MODES:
        raise ValueError(f"{path}: unknown mode {mode!r}, expected one of {MODES}")
    return mode
