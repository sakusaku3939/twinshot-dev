"""Report output: JSON for tools and agents, an annotated PNG for humans."""

from __future__ import annotations

import json
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw

from . import __version__
from .compare import Result, Side

REPORT_SCHEMA = "twinshot/report@1"
PANEL_SCALE = 2
SHADE = {1: (64, 140, 255), 2: (255, 170, 0), 3: (120, 120, 120)}
"""Overlay colors for excluded areas: text, native controls, ignored/system."""


def to_dict(result: Result) -> dict:
    return {
        "schema": REPORT_SCHEMA,
        "tool": f"twinshot {__version__}",
        "passed": result.passed,
        "base": {"platform": result.base.capture.platform, "size": list(result.base.capture.size)},
        "target": {"platform": result.target.capture.platform, "size": list(result.target.capture.size)},
        "elements": {
            "base": len(result.base.elements),
            "target": len(result.target.elements),
            "matched": result.matched,
        },
        "coverage": result.coverage(),
        "findings": [f.to_dict() for f in result.findings],
    }


def summary(result: Result) -> str:
    coverage = result.coverage()
    lines = [
        f"{'PASS' if result.passed else 'FAIL'}: {len(result.findings)} finding(s), "
        f"{result.matched}/{len(result.base.elements)} elements matched, "
        f"{coverage['compared']:.0%} of the screen pixel-compared "
        f"(text {coverage['text']:.0%}, native {coverage['native']:.0%}, ignored {coverage['ignored']:.0%})"
    ]
    lines += [f"  [{f.check}] {f.message}" for f in result.findings]
    return "\n".join(lines)


def _panel(side: Side, title: str) -> Image.Image:
    rgb = Image.fromarray(side.rgb).resize(
        (side.shape[1] * PANEL_SCALE, side.shape[0] * PANEL_SCALE), Image.Resampling.LANCZOS
    )
    reason = np.kron(side.reason, np.ones((PANEL_SCALE, PANEL_SCALE), dtype=np.uint8))
    pixels = np.zeros((*reason.shape, 4), dtype=np.uint8)
    for value, color in SHADE.items():
        pixels[reason == value] = (*color, 90)
    overlay = Image.fromarray(pixels, "RGBA")
    image = Image.alpha_composite(rgb.convert("RGBA"), overlay)
    ImageDraw.Draw(image).text((8, 8), title, fill=(255, 0, 255, 255))
    return image


def _diff_panel(result: Result) -> Image.Image:
    side = result.target
    gray = Image.fromarray(side.rgb).convert("L").convert("RGB")
    gray = gray.resize((side.shape[1] * PANEL_SCALE, side.shape[0] * PANEL_SCALE), Image.Resampling.LANCZOS)
    pixels = np.asarray(gray, dtype=np.uint8).copy()
    pixels = (pixels * 0.5 + 127).astype(np.uint8)
    diff = np.kron(result.diff, np.ones((PANEL_SCALE, PANEL_SCALE), dtype=bool))
    pixels[diff] = (230, 20, 20)
    image = Image.fromarray(pixels).convert("RGBA")
    ImageDraw.Draw(image).text((8, 8), "diff", fill=(255, 0, 255, 255))
    return image


def _box(draw: ImageDraw.ImageDraw, frame: list[float], label: str, offset_x: int) -> None:
    x, y, w, h = (v * PANEL_SCALE for v in frame)
    draw.rectangle([x + offset_x, y, x + offset_x + w, y + h], outline=(230, 20, 20, 255), width=3)
    draw.text((x + offset_x + 4, y + 2), label, fill=(230, 20, 20, 255))


def write_image(result: Result, path: Path) -> None:
    panels = [
        _panel(result.base, f"base ({result.base.capture.platform})"),
        _panel(result.target, f"target ({result.target.capture.platform})"),
        _diff_panel(result),
    ]
    gap = 16
    width = sum(p.width for p in panels) + gap * (len(panels) - 1)
    height = max(p.height for p in panels)
    canvas = Image.new("RGBA", (width, height), (255, 255, 255, 255))
    offsets = []
    x = 0
    for panel in panels:
        canvas.paste(panel, (x, 0))
        offsets.append(x)
        x += panel.width + gap

    draw = ImageDraw.Draw(canvas)
    flagged = {f.element: f.check for f in result.findings}
    for key, check in flagged.items():
        label = f"{key}: {check}"
        a = result.base.elements.get(key)
        b = result.target.elements.get(key)
        if a is not None:
            _box(draw, a.node.frame.to_list(), label, offsets[0])
        if b is not None:
            _box(draw, b.node.frame.to_list(), label, offsets[1])
            _box(draw, b.node.frame.to_list(), label, offsets[2])
    canvas.convert("RGB").save(path)


def write(result: Result, out_dir: Path) -> tuple[Path, Path]:
    out_dir.mkdir(parents=True, exist_ok=True)
    json_path = out_dir / "report.json"
    json_path.write_text(json.dumps(to_dict(result), ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    image_path = out_dir / "report.png"
    write_image(result, image_path)
    return json_path, image_path

