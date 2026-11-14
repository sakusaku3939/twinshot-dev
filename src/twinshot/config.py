"""Tolerances, optionally read from ``twinshot.toml``."""

from __future__ import annotations

import tomllib
from dataclasses import dataclass, fields
from pathlib import Path


@dataclass
class Tolerance:
    position: float = 2.0
    """Allowed position difference of platform controls, in dp/pt (their
    intrinsic sizes differ per platform)."""
    text_position: float = 1.0
    """Allowed position difference of drawn text, in dp/pt. With the shared
    test font, matching text lands within 0.7dp."""
    size: float = 2.0
    """Allowed width/height difference of drawn text, in dp/pt."""
    color_delta_e: float = 3.0
    """CIELAB ΔE by which a pixel may fall outside the colors within 1dp/pt on the other side."""
    min_cluster_area: float = 6.0
    """Area of connected differing pixels at which the screen fails, in dp²/pt²."""

    @classmethod
    def load(cls, path: Path | None) -> Tolerance:
        tolerance = cls()
        if path is None:
            return tolerance
        data = tomllib.loads(Path(path).read_text(encoding="utf-8"))
        known = {f.name for f in fields(cls)}
        for key, value in data.get("tolerance", {}).items():
            if key not in known:
                raise ValueError(f"{path}: unknown tolerance {key!r}")
            setattr(tolerance, key, float(value))
        unknown = set(data) - {"tolerance"}
        if unknown:
            raise ValueError(f"{path}: unknown section(s) {sorted(unknown)}")
        return tolerance
