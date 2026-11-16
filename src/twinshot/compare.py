"""Whole-screen comparison of one screen rendered on two platforms.

Pass/fail uses no structure at all:

1. **Mask.** Text (element frames, or the glyph mask from rendering twice)
   and platform controls of *both* sides are masked on both images.
2. **One pixel rule.** At screenshot resolution, a pixel differs when its
   color lies outside the range of colors within 1dp/pt on the other image
   by more than ``color_delta_e``, checked both ways. Anti-aliased edges are
   blends of their neighbors and fall inside that range; a recolored fill,
   an added line or a moved shape does not.
3. **Areas.** The screen fails when connected differing pixels reach
   ``min_cluster_area``.

Row alignment only explains: when the screen fails, the target's rows are
aligned to the base (see ``align``) and compared again, so a place with more
or less vertical space is reported once as ``spacing`` instead of
everything below it differing. Alignment never makes a failing screen pass.

Everything else only explains: nearby differing areas are grouped into one
finding, named after nearby text, with both colors and, when shifting the
area makes it match, how far it moved. Masked text is checked separately
(present on both sides, drawn size, position, color, lines, glyphs) and
controls by position. Text that cannot be checked is listed in notes.
"""

from __future__ import annotations

import math
from dataclasses import dataclass, field

from dataclasses import replace

import numpy as np
from PIL import Image
from scipy import ndimage as ndi

from .align import align_rows, gradual, stretches
from .config import Tolerance
from .imaging import delta_e, lab_to_hex, load_screenshot, rgb8_to_lab
from .model import NATIVE_KINDS, Capture, Component, Element, Rect

INK_DELTA_E = 20.0
"""ΔE from a text's background above which a pixel counts as glyph ink."""
GLYPH_REACH = 2 / 3
"""How far (dp) a glyph pixel's color is looked for on the other side. Shorter
than the 1dp of the pixel rule: within 1dp of most glyph pixels there is both
ink and background, so any change of a letter would fall inside that range."""
GLYPH_DELTA_E = 20.0
"""ΔE outside those colors above which a glyph pixel differs (the two
platforms anti-alias glyphs differently)."""
GLYPH_MIN_AREA = 0.4
"""Area (dp²) of connected differing glyph pixels at which a text's glyphs differ."""
GROUP_GAP = 4
"""Differing areas closer than this (dp) are reported as one finding."""
MOVE_SEARCH = 8
"""How far (dp) a differing area is shifted to find out whether it moved."""
WORD_GAP = 3
"""Glyphs closer than this (dp) on the same line form one text."""
SHAPE_SHARE = 0.05
"""Differing areas too small to fail on their own still fail when together
they cover this share of the shape they are on (a small icon drawn larger)."""
SHAPE_MIN_AREA = 2.0
"""Smallest total differing area (dp²) the shape share applies to."""
SHAPE_MARGIN = 12
"""How far (dp) around a differing area its shape is looked for."""
SHAPE_DELTA_E = 10.0
"""ΔE from the local background above which a pixel belongs to a shape."""
SPACING_LIMIT = 1.0
"""Vertical shifts (dp) absorbed by row alignment up to this size are platform
rounding; larger ones are reported as a spacing difference."""
MASK_TEXT, MASK_NATIVE = 1, 2
EIGHT = np.ones((3, 3), dtype=bool)


@dataclass
class Side:
    capture: Capture
    rgb: np.ndarray
    """Full-resolution sRGB."""
    lab: np.ndarray
    """Full-resolution CIELAB."""
    logical: np.ndarray
    """CIELAB at 1px per dp/pt."""
    elements: list[Element]
    glyphs: np.ndarray | None
    """Full-resolution glyph mask from the capture's ``text_mask``."""

    @property
    def scale(self) -> int:
        return round(self.capture.scale)

    @property
    def shape(self) -> tuple[int, int]:
        return self.logical.shape[0], self.logical.shape[1]


@dataclass
class Finding:
    check: str
    label: str
    message: str
    base: Rect | None
    target: Rect | None
    details: dict = field(default_factory=dict)
    approved: bool = False

    def to_dict(self) -> dict:
        out = {"check": self.check, "label": self.label, "message": self.message}
        if self.base is not None:
            out["base"] = self.base.to_list()
        if self.target is not None:
            out["target"] = self.target.to_list()
        out.update(self.details)
        if self.approved:
            out["approved"] = True
        return out


@dataclass
class Result:
    name: str
    base: Side
    target: Side
    aligned: Side
    """The target with its rows aligned to the base; what was compared."""
    findings: list[Finding]
    mask: np.ndarray
    """Logical-resolution mask: MASK_TEXT, MASK_NATIVE or 0 (compared)."""
    diff: np.ndarray
    """Logical-resolution differing pixels."""
    notes: list[str] = field(default_factory=list)
    """Text that is masked but could not be checked."""

    @property
    def open_findings(self) -> list[Finding]:
        return [f for f in self.findings if not f.approved]

    @property
    def passed(self) -> bool:
        return not self.open_findings

    def coverage(self) -> dict[str, float]:
        total = float(self.mask.size)
        return {
            "compared": round(float((self.mask == 0).sum()) / total, 4),
            "text": round(float((self.mask == MASK_TEXT).sum()) / total, 4),
            "native": round(float((self.mask == MASK_NATIVE).sum()) / total, 4),
        }


def prepare(capture: Capture) -> Side:
    rgb, logical = load_screenshot(capture.screenshot, capture.size)
    glyphs = None
    if capture.text_mask is not None:
        glyphs = np.asarray(Image.open(capture.text_mask).convert("L")) > 0
        if glyphs.shape != rgb.shape[:2]:
            raise ValueError(f"{capture.text_mask}: size {glyphs.shape[::-1]} differs from the screenshot")
    return Side(capture, rgb, rgb8_to_lab(rgb), logical, list(capture.elements), glyphs)


def _warp(side: Side, rows: np.ndarray) -> Side:
    """The side with its rows rearranged (``rows[i]`` becomes row ``i``)."""
    scale = side.scale
    rgb = side.rgb[rows]
    height, width = side.shape
    logical = rgb8_to_lab(np.asarray(Image.fromarray(rgb).resize((width, height), Image.Resampling.BOX), dtype=np.uint8))

    def moved(y: float) -> float:
        return float(np.searchsorted(rows, y * scale)) / scale

    elements = [
        Element(e.kind, Rect(e.frame.x, moved(e.frame.y), e.frame.w, moved(e.frame.y + e.frame.h) - moved(e.frame.y)), e.text)
        for e in side.elements
    ]
    glyphs = side.glyphs[rows] if side.glyphs is not None else None
    return Side(side.capture, rgb, side.lab[rows], logical, elements, glyphs)


def _unwarp(rect: Rect | None, rows: np.ndarray, scale: int) -> Rect | None:
    """A rect in aligned target coordinates, in the target's own coordinates."""
    if rect is None:
        return None
    last = len(rows) - 1
    top = rows[min(max(math.floor(rect.y * scale), 0), last)]
    bottom = rows[min(max(math.ceil((rect.y + rect.h) * scale) - 1, 0), last)] + 1
    return Rect(rect.x, top / scale, rect.w, (bottom - top) / scale)


def compare(base_capture: Capture, target_capture: Capture, tol: Tolerance) -> Result:
    base, target = prepare(base_capture), prepare(target_capture)
    if base.rgb.shape != target.rgb.shape or base.scale != target.scale:
        finding = Finding(
            "canvas",
            "screen",
            f"rendering is {target.rgb.shape[1]}x{target.rgb.shape[0]} px instead of {base.rgb.shape[1]}x{base.rgb.shape[0]} px",
            None,
            None,
        )
        empty = np.zeros(base.shape, dtype=bool)
        return Result(base_capture.name, base, target, target, [finding], empty.astype(np.uint8), empty)

    # Pass/fail comes from the screens as they are. Row alignment only runs
    # for a failing screen, to explain where vertical space differs.
    identity = np.arange(base.rgb.shape[0])
    judged = _compare_rows(base_capture.name, base, target, identity, None, tol)
    if not judged.findings:
        return judged
    base_masked = _own_controls(base)
    rows = align_rows(base.lab, target.lab, base_masked, _own_controls(target), base.scale)
    if np.array_equal(rows, identity):
        return judged
    explained = _compare_rows(base_capture.name, base, target, rows, base_masked, tol)
    # Alignment can absorb what failed the screen (differences under 1dp at
    # each place); then the unaligned findings are the explanation.
    return explained if explained.findings else judged


def _compare_rows(
    name: str, base: Side, original: Side, rows: np.ndarray, base_masked: np.ndarray | None, tol: Tolerance
) -> Result:
    """Compare with the target's rows rearranged by ``rows``."""
    scale = base.scale
    aligned = base_masked is not None
    target = _warp(original, rows) if aligned else original
    text, native, text_regions = _masks(base, target)
    excluded = text | native
    bad = _differing(base.lab, target.lab, excluded, scale, tol.color_delta_e)

    logical_mask = np.zeros(base.shape, dtype=np.uint8)
    logical_mask[_to_logical(text, scale)] = MASK_TEXT
    logical_mask[_to_logical(native, scale) & (logical_mask == 0)] = MASK_NATIVE
    texts = [e for side in (base, target) for e in side.elements if e.kind == "text" and e.text]

    findings = _spacing_findings(base, rows, base_masked, texts) if aligned else []
    findings += _pixel_findings(base, target, bad, _to_logical(excluded, scale), texts, tol)
    text_findings, notes = _text_findings(base, target, text_regions, texts, tol)
    findings += text_findings
    findings += _control_findings(base, target, tol)
    if aligned:
        for finding in findings:
            finding.target = _unwarp(finding.target, rows, scale)
    return Result(name, base, original, target, findings, logical_mask, _to_logical(bad, scale), notes)


def _spacing_findings(base: Side, rows: np.ndarray, base_masked: np.ndarray, texts: list[Element]) -> list[Finding]:
    findings = []
    width = base.shape[1]
    reported = stretches(rows, base.lab, base_masked, base.scale, SPACING_LIMIT)
    drift = gradual(rows, base.lab, base_masked, base.scale, SPACING_LIMIT)
    if drift is not None:
        first, worst, shift = drift
        rect = Rect(0, first, width, max(worst - first, 1))
        direction = "down" if shift > 0 else "up"
        findings.append(
            Finding(
                "spacing",
                f"gradual spacing from y={first:.0f}",
                f"the target's content drifts {direction} by {abs(shift):.1f} dp between y={first:.0f} and y={worst:.0f}, "
                f"in steps under {SPACING_LIMIT:g} dp each (e.g. every item slightly taller)",
                rect,
                rect,
                {"shift": shift, "gradual": True},
            )
        )
    for y, shift in reported:
        rect = Rect(0, y, width, 1)
        below = [t for t in texts if t.frame.y >= y]
        near = f' above "{min(below, key=lambda t: t.frame.y).text}"' if below else ""
        label = f"spacing at y={y:.0f}{near}"
        direction = "more" if shift > 0 else "less"
        findings.append(
            Finding(
                "spacing",
                label,
                f"the target has {abs(shift):.1f} dp {direction} vertical space at y={y:.0f}{near}",
                rect,
                rect,
                {"shift": shift},
            )
        )
    return findings


# --------------------------------------------------------------------------
# Masks


def _rect_pixels(rect: Rect, scale: int, shape: tuple[int, int], pad: int) -> tuple[slice, slice]:
    height, width = shape
    x0 = min(max(math.floor(rect.x * scale) - pad, 0), width)
    y0 = min(max(math.floor(rect.y * scale) - pad, 0), height)
    x1 = min(max(math.ceil((rect.x + rect.w) * scale) + pad, x0), width)
    y1 = min(max(math.ceil((rect.y + rect.h) * scale) + pad, y0), height)
    return slice(y0, y1), slice(x0, x1)


def _masks(base: Side, target: Side) -> tuple[np.ndarray, np.ndarray, np.ndarray]:
    """Masks from both sides.

    Returns the text and control masks at screenshot resolution, grown by
    1dp, which are excluded from the pixel comparison; and the text regions
    at 1px per dp, one connected region per line of text, which are checked
    as text.
    """
    shape = base.rgb.shape[:2]
    scale = base.scale
    text = np.zeros(shape, dtype=bool)
    native = np.zeros(shape, dtype=bool)
    regions = np.zeros(base.shape, dtype=bool)
    for side in (base, target):
        for element in side.elements:
            if element.kind in NATIVE_KINDS:
                native[_rect_pixels(element.frame, scale, shape, pad=scale)] = True
            else:
                text[_rect_pixels(element.frame, scale, shape, pad=scale)] = True
                regions[_rect_pixels(element.frame, 1, base.shape, pad=0)] = True
        if side.glyphs is not None:
            glyphs = side.glyphs
            text |= ndi.binary_dilation(glyphs, structure=np.ones((2 * scale + 1, 2 * scale + 1), dtype=bool))
            # Join glyphs along the line only, so stacked texts stay apart.
            regions |= ndi.binary_dilation(_to_logical(glyphs, scale), structure=np.ones((1, 2 * WORD_GAP + 1), dtype=bool))
    return text, native, regions


def _own_controls(side: Side) -> np.ndarray:
    """Platform controls of one side, grown by 1dp, at screenshot resolution."""
    shape = side.rgb.shape[:2]
    mask = np.zeros(shape, dtype=bool)
    for element in side.elements:
        if element.kind in NATIVE_KINDS:
            mask[_rect_pixels(element.frame, side.scale, shape, pad=side.scale)] = True
    return mask


def _to_logical(mask: np.ndarray, scale: int) -> np.ndarray:
    """Any-pixel downsampling to 1px per dp/pt."""
    height, width = mask.shape[0] // scale, mask.shape[1] // scale
    return mask[: height * scale, : width * scale].reshape(height, scale, width, scale).any(axis=(1, 3))


# --------------------------------------------------------------------------
# Pixels


def _differing(a: np.ndarray, b: np.ndarray, excluded: np.ndarray, scale: int, limit: float) -> np.ndarray:
    """``outside_range`` both ways, evaluated only where it can exceed ``limit``.

    A pixel lies within ``limit`` of the colors around it on the other image
    whenever it is within ``limit`` of the pixel at the same place, so only
    pixels that differ in place need their neighborhood examined.
    """
    candidates = (delta_e(a, b) > limit) & ~excluded
    ys, xs = np.nonzero(candidates)
    bad = np.zeros(candidates.shape, dtype=bool)
    if len(ys) == 0:
        return bad
    height, width = candidates.shape
    pa, pb = a[ys, xs], b[ys, xs]
    low_a, high_a = pa.copy(), pa.copy()
    low_b, high_b = pb.copy(), pb.copy()
    for dy in range(-scale, scale + 1):
        ny = np.clip(ys + dy, 0, height - 1)
        for dx in range(-scale, scale + 1):
            nx = np.clip(xs + dx, 0, width - 1)
            na, nb = a[ny, nx], b[ny, nx]
            np.minimum(low_a, na, out=low_a)
            np.maximum(high_a, na, out=high_a)
            np.minimum(low_b, nb, out=low_b)
            np.maximum(high_b, nb, out=high_b)
    outside = np.maximum(delta_e(pa, np.clip(pa, low_b, high_b)), delta_e(pb, np.clip(pb, low_a, high_a)))
    bad[ys, xs] = outside > limit
    return bad


def outside_range(pixels: np.ndarray, other: np.ndarray, reach: int) -> np.ndarray:
    """ΔE from each pixel to the box of colors within ``reach`` pixels on the
    other image (1dp is ``scale`` pixels).

    Anti-aliased pixels are blends of their neighbors and fall inside.
    """
    size = (2 * reach + 1, 2 * reach + 1, 1)
    low = ndi.minimum_filter(other, size=size, mode="nearest")
    high = ndi.maximum_filter(other, size=size, mode="nearest")
    return delta_e(pixels, np.clip(pixels, low, high))


def clusters(mask: np.ndarray) -> list[tuple[int, tuple[int, int, int, int]]]:
    """8-connected components of ``mask`` as (area, (x0, y0, x1, y1))."""
    labels, count = ndi.label(mask, structure=EIGHT)
    if count == 0:
        return []
    areas = ndi.sum(mask, labels, range(1, count + 1))
    return [
        (int(area), (part[1].start, part[0].start, part[1].stop, part[0].stop))
        for part, area in zip(ndi.find_objects(labels), areas)
    ]


def _pixel_findings(
    base: Side, target: Side, bad: np.ndarray, excluded: np.ndarray, texts: list[Element], tol: Tolerance
) -> list[Finding]:
    scale = base.scale
    labels, count = ndi.label(bad, structure=EIGHT)
    if count == 0:
        return []
    areas = ndi.sum(bad, labels, range(1, count + 1)) / scale**2
    failing = set((np.nonzero(areas >= tol.min_cluster_area)[0] + 1).tolist())
    shapes = _small_on_shape(base, target, labels, areas, excluded, tol)
    findings = [_shape_finding(base, target, labels, rect, indices, area, total, texts) for rect, (indices, area, total) in shapes.items()]
    kept = np.isin(labels, list(failing))
    if not kept.any():
        return findings
    # Group nearby areas: one shifted card shows up as two edges.
    grouped, groups = ndi.label(
        ndi.binary_dilation(kept, structure=EIGHT, iterations=GROUP_GAP * scale // 2), structure=EIGHT
    )
    for index, part in enumerate(ndi.find_objects(grouped), start=1):
        pixels = kept[part] & (grouped[part] == index)
        ys, xs = np.nonzero(pixels)
        y0, x0 = part[0].start + ys.min(), part[1].start + xs.min()
        y1, x1 = part[0].start + ys.max() + 1, part[1].start + xs.max() + 1
        rect = Rect(x0 / scale, y0 / scale, (x1 - x0) / scale, (y1 - y0) / scale)
        area = float(pixels.sum()) / scale**2
        window = (slice(y0, y1), slice(x0, x1))
        selected = pixels[ys.min() : ys.max() + 1, xs.min() : xs.max() + 1]
        color_a = lab_to_hex(np.median(base.lab[window][selected], axis=0))
        color_b = lab_to_hex(np.median(target.lab[window][selected], axis=0))
        label = _area_label(rect, texts, _components(base, target))
        details = {"area": round(area, 1), "base_color": color_a, "target_color": color_b}
        message = f"{label} differs over {area:.0f} dp² ({color_a} → {color_b})"
        moved = _movement(base, target, excluded, rect, tol)
        if moved is not None:
            details["moved"] = list(moved)
            message += f"; it matches when moved by ({moved[0]:+d}, {moved[1]:+d})"
        findings.append(Finding("pixels", label, message, rect, rect, details))
    return _merge_moves(findings, texts, _components(base, target))


def _components(base: Side, target: Side) -> list[Component]:
    """The side that recorded components (Android) names the findings."""
    return base.capture.components or target.capture.components


def _merge_moves(findings: list[Finding], texts: list[Element], components: list[Component]) -> list[Finding]:
    """One moved shape leaves two differing areas (where it was and where it is)
    that both match after the same shift: report them as one finding."""
    merged: list[Finding] = []
    for finding in findings:
        moved = finding.details.get("moved")
        partner = next(
            (
                m
                for m in merged
                if moved is not None
                and m.details.get("moved") == moved
                and _gap(m.base, finding.base) <= max(abs(moved[0]), abs(moved[1])) + GROUP_GAP
            ),
            None,
        )
        if partner is None:
            merged.append(finding)
            continue
        a, b = partner.base, finding.base
        x0, y0 = min(a.x, b.x), min(a.y, b.y)
        rect = Rect(x0, y0, max(a.x + a.w, b.x + b.w) - x0, max(a.y + a.h, b.y + b.h) - y0)
        area = partner.details["area"] + finding.details["area"]
        label = _area_label(rect, texts, components)
        partner.label, partner.base, partner.target = label, rect, rect
        partner.details["area"] = round(area, 1)
        partner.message = (
            f"{label} differs over {area:.0f} dp² ({partner.details['base_color']} → {partner.details['target_color']}); "
            f"it matches when moved by ({moved[0]:+d}, {moved[1]:+d})"
        )
    return merged


def _gap(a: Rect, b: Rect) -> float:
    dx = max(b.x - (a.x + a.w), a.x - (b.x + b.w), 0)
    dy = max(b.y - (a.y + a.h), a.y - (b.y + b.h), 0)
    return max(dx, dy)


def _small_on_shape(
    base: Side, target: Side, labels: np.ndarray, areas: np.ndarray, excluded: np.ndarray, tol: Tolerance
) -> dict[tuple[int, int, int, int], tuple[list[int], float, float]]:
    """Shapes on which differing areas below ``min_cluster_area`` together
    cover at least ``SHAPE_SHARE`` of the shape, as
    {shape bounds (x0, y0, x1, y1) in dp: (labels, shape area, differing area)}.

    The shape is what is drawn around the area on either side (pixels that
    differ from the local background), so a small icon drawn a size larger
    fails even though each differing sliver is small. Shapes larger than the
    search window (cards, photos) are left to ``min_cluster_area``.
    """
    scale = base.scale
    height, width = base.shape
    small = [i + 1 for i, area in enumerate(areas) if area < tol.min_cluster_area]
    if not small:
        return {}
    parts = ndi.find_objects(labels)
    totals: dict[tuple[int, int, int, int], list[int]] = {}
    shape_area: dict[tuple[int, int, int, int], float] = {}
    for index in small:
        found = _shape_around(base, target, parts[index - 1], excluded)
        if found is None:
            continue
        key, area = found
        totals.setdefault(key, []).append(index)
        shape_area[key] = max(shape_area.get(key, 0.0), area)
    failing = {}
    for key, indices in totals.items():
        total = float(sum(areas[i - 1] for i in indices))
        if total >= SHAPE_MIN_AREA and total >= SHAPE_SHARE * shape_area[key]:
            failing[key] = (indices, shape_area[key], total)
    return failing


def _shape_finding(
    base: Side, target: Side, labels: np.ndarray, bounds: tuple[int, int, int, int], indices: list[int],
    shape_area: float, total: float, texts: list[Element],
) -> Finding:
    x0, y0, x1, y1 = bounds
    rect = Rect(x0, y0, x1 - x0 + 1, y1 - y0 + 1)
    pixels = np.isin(labels, indices)
    color_a = lab_to_hex(np.median(base.lab[pixels], axis=0))
    color_b = lab_to_hex(np.median(target.lab[pixels], axis=0))
    label = _area_label(rect, texts, _components(base, target)).replace("area at", "shape at", 1)
    share = total / shape_area
    return Finding(
        "pixels",
        label,
        f"{label} differs over {total:.0f} dp², {share:.0%} of the shape ({color_a} → {color_b})",
        rect,
        rect,
        {"area": round(total, 1), "shape_share": round(share, 3), "base_color": color_a, "target_color": color_b},
    )


def _shape_around(
    base: Side, target: Side, part: tuple[slice, slice], excluded: np.ndarray
) -> tuple[tuple[int, int, int, int], float] | None:
    """Bounds and area (dp²) of the shape a differing area is on, or None
    when there is none or it is larger than the search allows."""
    scale = base.scale
    height, width = base.shape
    y0, x0 = part[0].start // scale, part[1].start // scale
    y1, x1 = -(-part[0].stop // scale), -(-part[1].stop // scale)
    for margin in (SHAPE_MARGIN, 2 * SHAPE_MARGIN, 4 * SHAPE_MARGIN):
        wy0, wy1 = max(y0 - margin, 0), min(y1 + margin, height)
        wx0, wx1 = max(x0 - margin, 0), min(x1 + margin, width)
        window_a, window_b = base.logical[wy0:wy1, wx0:wx1], target.logical[wy0:wy1, wx0:wx1]
        background = _dominant(window_a)
        drawn = (delta_e(window_a, background) > SHAPE_DELTA_E) | (delta_e(window_b, background) > SHAPE_DELTA_E)
        drawn &= ~excluded[wy0:wy1, wx0:wx1]
        shapes, _ = ndi.label(drawn, structure=EIGHT)
        near = shapes[max(y0 - wy0 - 1, 0) : y1 - wy0 + 1, max(x0 - wx0 - 1, 0) : x1 - wx0 + 1]
        touching = set(np.unique(near).tolist()) - {0}
        if not touching:
            return None
        shape = np.isin(shapes, list(touching))
        # Reaching the window's edge (other than the screen's): look wider.
        if (shape[0].any() and wy0 > 0) or (shape[-1].any() and wy1 < height) or (
            shape[:, 0].any() and wx0 > 0
        ) or (shape[:, -1].any() and wx1 < width):
            continue
        ys, xs = np.nonzero(shape)
        key = (wx0 + int(xs.min()), wy0 + int(ys.min()), wx0 + int(xs.max()), wy0 + int(ys.max()))
        return key, float(shape.sum())
    return None


def _component_at(point: tuple[float, float], components: list[Component]) -> Component | None:
    inside = [c for c in components if _inside(point, c.frame)]
    if not inside:
        return None
    # Smallest wins; among equal sizes the later (deeper) one.
    return min(reversed(inside), key=lambda c: c.frame.w * c.frame.h)


def _dominant(lab: np.ndarray) -> np.ndarray:
    pixels = lab.reshape(-1, 3)
    quantized = np.round(pixels / 2).astype(np.int32)
    values, counts = np.unique(quantized, axis=0, return_counts=True)
    return pixels[(quantized == values[counts.argmax()]).all(axis=1)].mean(axis=0)


def _movement(base: Side, target: Side, excluded: np.ndarray, rect: Rect, tol: Tolerance) -> tuple[int, int] | None:
    """The shift (dp) that makes the area match, if shifting explains it."""
    height, width = base.shape
    x0, y0 = max(math.floor(rect.x) - 2, 0), max(math.floor(rect.y) - 2, 0)
    x1, y1 = min(math.ceil(rect.x + rect.w) + 2, width), min(math.ceil(rect.y + rect.h) + 2, height)
    crop = base.logical[y0:y1, x0:x1]
    keep = ~excluded[y0:y1, x0:x1]
    scores = {}
    for dy in range(-MOVE_SEARCH, MOVE_SEARCH + 1):
        for dx in range(-MOVE_SEARCH, MOVE_SEARCH + 1):
            ty0, tx0 = y0 + dy, x0 + dx
            if ty0 < 0 or tx0 < 0 or ty0 + (y1 - y0) > height or tx0 + (x1 - x0) > width:
                continue
            valid = keep & ~excluded[ty0 : ty0 + (y1 - y0), tx0 : tx0 + (x1 - x0)]
            if valid.sum() < 0.5 * keep.sum():
                continue
            other = target.logical[ty0 : ty0 + (y1 - y0), tx0 : tx0 + (x1 - x0)]
            scores[(dx, dy)] = float(((delta_e(crop, other) > tol.color_delta_e) & valid).sum())
    if (0, 0) not in scores or scores[(0, 0)] == 0:
        return None
    best = min(scores, key=lambda s: (scores[s], abs(s[0]) + abs(s[1])))
    if best == (0, 0) or scores[best] > 0.1 * scores[(0, 0)]:
        return None
    return best


def _area_label(rect: Rect, texts: list[Element], components: list[Component] = ()) -> str:
    """Where an area is: the innermost app component containing its center
    when the capture has components, otherwise the nearest text."""
    x, y, w, h = (round(v) for v in rect.to_list())
    position = f"area at ({x}, {y}) {w}x{h}"
    component = _component_at(rect.center, components)
    if component is not None:
        return f"{position} in {component.describe()}"
    if not texts:
        return position
    cx, cy = rect.center
    nearest = min(texts, key=lambda t: math.dist(t.frame.center, (cx, cy)))
    return f'{position} near "{nearest.text}"'


# --------------------------------------------------------------------------
# Text


@dataclass
class Ink:
    rect: Rect
    color: np.ndarray
    lines: int


def _ink(side: Side, region: np.ndarray, window: tuple[slice, slice]) -> Ink | None:
    """Glyph ink inside a text region, from full-resolution pixels."""
    scale = side.scale
    rows, cols = window
    full = (slice(rows.start * scale, rows.stop * scale), slice(cols.start * scale, cols.stop * scale))
    lab = side.lab[full]
    inside = np.kron(region, np.ones((scale, scale), dtype=bool))
    ring = lab[~inside]
    if len(ring) == 0:
        return None
    background = np.median(ring, axis=0)
    distance = delta_e(lab, background)
    ink = (distance > INK_DELTA_E) & inside
    if not ink.any():
        return None
    ys, xs = np.nonzero(ink)
    rect = Rect(
        (full[1].start + xs.min()) / scale,
        (full[0].start + ys.min()) / scale,
        (xs.max() - xs.min() + 1) / scale,
        (ys.max() - ys.min() + 1) / scale,
    )
    strongest = distance >= np.percentile(distance[ink], 75)
    color = np.median(lab[strongest & ink], axis=0)
    rows_with_ink = ink.any(axis=1)
    max_gap = max(1, math.floor(1.5 * scale))
    lines, gap, inside_line = 0, 0, False
    for has_ink in rows_with_ink:
        if has_ink:
            if not inside_line and (lines == 0 or gap > max_gap):
                lines += 1
            inside_line, gap = True, 0
        else:
            gap += 1
            if gap > max_gap:
                inside_line = False
    return Ink(rect, color, lines)


def _text_findings(
    base: Side, target: Side, text: np.ndarray, texts: list[Element], tol: Tolerance
) -> tuple[list[Finding], list[str]]:
    findings, notes = [], []
    labels, _ = ndi.label(text, structure=EIGHT)
    height, width = text.shape
    for index, part in enumerate(ndi.find_objects(labels), start=1):
        # One dp of background around the region, for the background color.
        rows = slice(max(part[0].start - 1, 0), min(part[0].stop + 1, height))
        cols = slice(max(part[1].start - 1, 0), min(part[1].stop + 1, width))
        region = labels[rows, cols] == index
        rect = Rect(cols.start, rows.start, cols.stop - cols.start, rows.stop - rows.start)
        inside = [t.text for t in texts if _inside(t.frame.center, rect)]
        label = f'text "{inside[0]}"' if inside else f"text at ({rect.x:.0f}, {rect.y:.0f})"
        a, b = _ink(base, region, (rows, cols)), _ink(target, region, (rows, cols))
        if a is None and b is None:
            notes.append(f"{label}: no glyphs stand out from the background by ΔE {INK_DELTA_E:g} on either side; not checked")
            continue
        if b is None:
            findings.append(Finding("text_missing", label, f"{label} is not drawn in the target", a.rect, None))
            continue
        if a is None:
            findings.append(Finding("text_extra", label, f"{label} is only drawn in the target", None, b.rect))
            continue
        dw, dh = b.rect.w - a.rect.w, b.rect.h - a.rect.h
        same_breaks = a.lines == b.lines and (a.lines == 1 or abs(dw) <= tol.size)
        if a.lines > 1 or b.lines > 1:
            # Where a paragraph wraps is the platform's line breaking (e.g.
            # Japanese breaks per character on Android and per word on iOS),
            # so its line widths are not compared; height and lines are.
            dw = 0.0
        sized = abs(dw) > tol.size or abs(dh) > tol.size
        if sized:
            findings.append(
                Finding("text_size", label, f"{label} is drawn {dw:+.1f} wider and {dh:+.1f} taller", a.rect, b.rect, {"delta": [round(dw, 2), round(dh, 2)]})
            )
        dx = _aligned_delta(a.rect.x, a.rect.w, b.rect.x, b.rect.w)
        dy = _aligned_delta(a.rect.y, a.rect.h, b.rect.y, b.rect.h)
        if abs(dx) > tol.text_position or abs(dy) > tol.text_position:
            findings.append(
                Finding("text_position", label, f"{label} is offset by ({dx:+.1f}, {dy:+.1f})", a.rect, b.rect, {"delta": [round(dx, 2), round(dy, 2)]})
            )
        distance = float(delta_e(a.color, b.color))
        if distance > tol.color_delta_e:
            findings.append(
                Finding(
                    "text_color",
                    label,
                    f"{label} is {lab_to_hex(b.color)} instead of {lab_to_hex(a.color)}",
                    a.rect,
                    b.rect,
                    {"base_color": lab_to_hex(a.color), "target_color": lab_to_hex(b.color), "delta_e": round(distance, 1)},
                )
            )
        if a.lines != b.lines:
            findings.append(
                Finding("text_lines", label, f"{label} wraps to {b.lines} line(s) instead of {a.lines}", a.rect, b.rect, {"base_lines": a.lines, "target_lines": b.lines})
            )
        if sized or distance > tol.color_delta_e:
            continue
        if not same_breaks:
            notes.append(f"{label}: lines break differently on the two platforms; its glyphs are not compared")
            continue
        area = _glyph_difference(base, target, region, (rows, cols), a, b)
        if area >= GLYPH_MIN_AREA:
            findings.append(
                Finding("text_glyphs", label, f"{label} is drawn with different glyphs over {area:.1f} dp²; the wording may differ", a.rect, b.rect, {"area": round(area, 2)})
            )
    return findings, notes


def _glyph_difference(base: Side, target: Side, region: np.ndarray, window: tuple[slice, slice], a: Ink, b: Ink) -> float:
    """Largest connected area (dp²) where the text's pixels differ.

    Each glyph lands at a slightly different subpixel position on each
    platform, so along a line the offsets add up; the target is mapped so
    that both ink boxes line up at their start and end before comparing.
    Measured on both platforms' renderings with the test font: matching
    text differs over at most 0.11 dp², one changed letter over 0.78 dp² or
    more.
    """
    scale = base.scale
    rows, cols = window
    ys = np.arange(rows.start * scale, rows.stop * scale)
    xs = np.arange(cols.start * scale, cols.stop * scale)
    mapped_y = np.rint(b.rect.y * scale + (ys - a.rect.y * scale) * (b.rect.h / a.rect.h)).astype(int)
    mapped_x = np.rint(b.rect.x * scale + (xs - a.rect.x * scale) * (b.rect.w / a.rect.w)).astype(int)
    mapped = target.lab[np.ix_(np.clip(mapped_y, 0, target.lab.shape[0] - 1), np.clip(mapped_x, 0, target.lab.shape[1] - 1))]
    own = base.lab[ys[0] : ys[-1] + 1, xs[0] : xs[-1] + 1]
    reach = max(1, round(GLYPH_REACH * scale))
    differs = np.maximum(outside_range(own, mapped, reach), outside_range(mapped, own, reach)) > GLYPH_DELTA_E
    differs &= np.kron(region, np.ones((scale, scale), dtype=bool))
    if not differs.any():
        return 0.0
    labels, count = ndi.label(differs, structure=EIGHT)
    return float(ndi.sum(differs, labels, range(1, count + 1)).max()) / scale**2


def _inside(point: tuple[float, float], rect: Rect) -> bool:
    return rect.x <= point[0] < rect.x + rect.w and rect.y <= point[1] < rect.y + rect.h


def _aligned_delta(pos_a: float, size_a: float, pos_b: float, size_b: float) -> float:
    """Offset on whichever edge (start, center, end) agrees best."""
    candidates = (pos_b - pos_a, (pos_b + size_b / 2) - (pos_a + size_a / 2), (pos_b + size_b) - (pos_a + size_a))
    return min(candidates, key=abs)


# --------------------------------------------------------------------------
# Controls


def _control_findings(base: Side, target: Side, tol: Tolerance) -> list[Finding]:
    controls_a = [e for e in base.elements if e.kind in NATIVE_KINDS]
    controls_b = [e for e in target.elements if e.kind in NATIVE_KINDS]
    candidates = sorted(
        (math.dist(a.frame.center, b.frame.center), i, j)
        for i, a in enumerate(controls_a)
        for j, b in enumerate(controls_b)
        if a.kind == b.kind
    )
    pairs: dict[int, int] = {}
    used: set[int] = set()
    for _, i, j in candidates:
        if i not in pairs and j not in used:
            pairs[i] = j
            used.add(j)
    findings = []
    for i, a in enumerate(controls_a):
        if i not in pairs:
            findings.append(Finding("control_missing", a.kind, f"{a.kind} is not in the target", a.frame, None))
            continue
        b = controls_b[pairs[i]]
        dx = _aligned_delta(a.frame.x, a.frame.w, b.frame.x, b.frame.w)
        dy = _aligned_delta(a.frame.y, a.frame.h, b.frame.y, b.frame.h)
        if abs(dx) > tol.position or abs(dy) > tol.position:
            findings.append(
                Finding("control_position", a.kind, f"{a.kind} is offset by ({dx:+.1f}, {dy:+.1f})", a.frame, b.frame, {"delta": [round(dx, 2), round(dy, 2)]})
            )
    for j, b in enumerate(controls_b):
        if j not in used:
            findings.append(Finding("control_extra", b.kind, f"{b.kind} is only in the target", None, b.frame))
    return findings
