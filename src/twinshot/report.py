"""Report output: JSON for tools and agents, one annotated PNG per screen for humans."""

from __future__ import annotations

import json
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw

from . import __version__
from .approvals import Approval
from .compare import MASK_NATIVE, MASK_TEXT, Result, Side

REPORT_SCHEMA = "twinshot/report@2"
PANEL_SCALE = 2
SHADE = {MASK_TEXT: (26, 115, 232), MASK_NATIVE: (242, 153, 0)}
"""Overlay colors for masked areas: text (blue), platform controls (orange)."""


def to_dict(results: list[Result], missing: list[str], extra: list[str], stale: list[Approval]) -> dict:
    return {
        "schema": REPORT_SCHEMA,
        "tool": f"twinshot {__version__}",
        "passed": all(r.passed for r in results) and not missing and not extra,
        "screens": [
            {
                "name": r.name,
                "passed": r.passed,
                "base": r.base.capture.platform,
                "target": r.target.capture.platform,
                "coverage": r.coverage(),
                "findings": [f.to_dict() for f in r.findings],
                "notes": r.notes,
            }
            for r in results
        ],
        "missing_screens": missing,
        "extra_screens": extra,
        "stale_approvals": [{"screen": a.screen, "check": a.check, "label": a.label} for a in stale],
    }


def summary(results: list[Result], missing: list[str], extra: list[str], stale: list[Approval]) -> str:
    lines = []
    for r in results:
        coverage = r.coverage()
        approved = len(r.findings) - len(r.open_findings)
        lines.append(
            f"{'PASS' if r.passed else 'FAIL'} {r.name}: {len(r.open_findings)} finding(s)"
            + (f", {approved} approved" if approved else "")
            + f", {coverage['compared']:.0%} pixel-compared (text {coverage['text']:.0%}, controls {coverage['native']:.0%})"
        )
        lines += [f"  [{f.check}] {f.message}" for f in r.open_findings]
        lines += [f"  note: {note}" for note in r.notes]
    lines += [f"FAIL {name}: screen is not in the target" for name in missing]
    lines += [f"FAIL {name}: screen is only in the target" for name in extra]
    lines += [f"note: approval no longer used: {a.screen} [{a.check}] {a.label}" for a in stale]
    return "\n".join(lines)


def _scaled(rgb: np.ndarray, side: Side) -> Image.Image:
    return Image.fromarray(rgb).resize((side.shape[1] * PANEL_SCALE, side.shape[0] * PANEL_SCALE), Image.Resampling.LANCZOS)


def _panel(side: Side, mask: np.ndarray) -> Image.Image:
    image = _scaled(side.rgb, side).convert("RGBA")
    mask = np.kron(mask, np.ones((PANEL_SCALE, PANEL_SCALE), dtype=np.uint8))
    pixels = np.zeros((*mask.shape, 4), dtype=np.uint8)
    for value, color in SHADE.items():
        pixels[mask == value] = (*color, 110)
    return Image.alpha_composite(image, Image.fromarray(pixels, "RGBA"))


def _diff_panel(result: Result) -> Image.Image:
    side = result.target
    gray = _scaled(side.rgb, side).convert("L").convert("RGB")
    pixels = (np.asarray(gray, dtype=np.float32) * 0.5 + 127).astype(np.uint8)
    diff = np.kron(result.diff, np.ones((PANEL_SCALE, PANEL_SCALE), dtype=bool))
    pixels[diff] = (230, 20, 20)
    return Image.fromarray(pixels).convert("RGBA")


def write_image(result: Result, path: Path) -> None:
    panels = [_panel(result.base, result.mask), _panel(result.target, result.mask), _diff_panel(result)]
    gap, header = 16, 28
    width = sum(p.width for p in panels) + gap * (len(panels) - 1)
    height = max(p.height for p in panels) + header
    canvas = Image.new("RGBA", (width, height), (255, 255, 255, 255))
    draw = ImageDraw.Draw(canvas)
    titles = [f"base ({result.base.capture.platform})", f"target ({result.target.capture.platform})", "differing pixels"]
    offsets = []
    x = 0
    for panel, title in zip(panels, titles):
        canvas.paste(panel, (x, header))
        draw.text((x + 4, 6), title, fill=(32, 33, 36, 255))
        offsets.append(x)
        x += panel.width + gap
    for finding in result.open_findings:
        for rect, panel in ((finding.base, 0), (finding.target, 1), (finding.target, 2)):
            if rect is None:
                continue
            x0 = offsets[panel] + rect.x * PANEL_SCALE
            y0 = header + rect.y * PANEL_SCALE
            draw.rectangle([x0 - 2, y0 - 2, x0 + rect.w * PANEL_SCALE + 2, y0 + rect.h * PANEL_SCALE + 2], outline=(230, 20, 20, 255), width=3)
            draw.text((x0, y0 - 14), finding.check, fill=(230, 20, 20, 255))
    canvas.convert("RGB").save(path)


def write(results: list[Result], missing: list[str], extra: list[str], stale: list[Approval], out_dir: Path) -> Path:
    out_dir.mkdir(parents=True, exist_ok=True)
    json_path = out_dir / "report.json"
    json_path.write_text(
        json.dumps(to_dict(results, missing, extra, stale), ensure_ascii=False, indent=2) + "\n", encoding="utf-8"
    )
    for result in results:
        write_image(result, out_dir / f"{result.name}.png")
    return json_path
