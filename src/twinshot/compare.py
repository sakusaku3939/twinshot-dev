"""Comparison of one rendered screen across platforms, without element ids.

1. **Masking.** Text and platform controls come from the capture's element
   list. Their areas are masked; text is checked separately (string, drawn
   size, position, color, lines) and controls by position only.
2. **Boxes.** Everything else is split into boxes from pixels: inside a
   region, the dominant color is the background and every connected area of
   another color is a child box (a card, a button, an avatar, ...). Boxes
   nest a few levels deep.
3. **Matching.** Child boxes of matched parents are paired by overlap. Each
   pair is compared on its own: drawn size, position in its parent, fill
   color, and its own pixels after alignment, so one shifted box produces one
   finding instead of a cascade.
4. **Pixels.** A pixel differs when its color lies outside the range of
   colors within 1dp/pt on the other side by more than ``color_delta_e``,
   checked both ways. A box fails when connected differing pixels reach
   ``min_cluster_area``.
"""

from __future__ import annotations

import math
from dataclasses import dataclass, field

import numpy as np
from scipy import ndimage as ndi

from .config import Tolerance
from .imaging import delta_e, lab_to_hex, load_screenshot, rgb8_to_lab
from .model import NATIVE_KINDS, Capture, Rect

DRAWN_DELTA_E = 2.0
"""ΔE from a region's background above which a pixel belongs to a child box."""
INK_DELTA_E = 20.0
"""ΔE from a text's background above which a pixel counts as glyph ink."""
MIN_BOX_AREA = 16
"""Connected areas smaller than this (dp²) stay part of their parent box."""
MAX_DEPTH = 4
MASK_TEXT, MASK_NATIVE = 1, 2
EIGHT = np.ones((3, 3), dtype=bool)


@dataclass(eq=False)
class Box:
    path: str
    region: np.ndarray
    """Full-screen mask of the box, holes filled."""
    own: np.ndarray
    """Full-screen mask of the pixels compared for this box (not children, not masked)."""
    bounds: tuple[int, int, int, int]
    background: np.ndarray | None
    parent: Box | None
    children: list[Box] = field(default_factory=list)
    label: str = ""

    @property
    def rect(self) -> Rect:
        x0, y0, x1, y1 = self.bounds
        return Rect(x0, y0, x1 - x0, y1 - y0)

    def walk(self):
        yield self
        for child in self.children:
            yield from child.walk()


@dataclass
class Text:
    text: str
    frame: Rect
    ink: Rect | None = None
    ink_color: np.ndarray | None = None
    lines: int = 0


@dataclass
class Native:
    kind: str
    frame: Rect


@dataclass
class Side:
    capture: Capture
    rgb: np.ndarray
    lab: np.ndarray
    mask: np.ndarray
    texts: list[Text]
    natives: list[Native]
    root: Box

    @property
    def shape(self) -> tuple[int, int]:
        return self.lab.shape[0], self.lab.shape[1]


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
    findings: list[Finding]
    compared: np.ndarray
    diff: np.ndarray

    @property
    def open_findings(self) -> list[Finding]:
        return [f for f in self.findings if not f.approved]

    @property
    def passed(self) -> bool:
        return not self.open_findings

    def coverage(self) -> dict[str, float]:
        total = float(self.compared.size)
        return {
            "compared": round(float(self.compared.sum()) / total, 4),
            "text": round(float((self.base.mask == MASK_TEXT).sum()) / total, 4),
            "native": round(float((self.base.mask == MASK_NATIVE).sum()) / total, 4),
        }


# --------------------------------------------------------------------------
# Preparation


def bounds(rect: Rect, shape: tuple[int, int], pad: int = 0) -> tuple[int, int, int, int]:
    height, width = shape
    x0 = min(max(math.floor(rect.x) - pad, 0), width)
    y0 = min(max(math.floor(rect.y) - pad, 0), height)
    x1 = min(max(math.ceil(rect.x + rect.w) + pad, x0), width)
    y1 = min(max(math.ceil(rect.y + rect.h) + pad, y0), height)
    return x0, y0, x1, y1


def prepare(capture: Capture) -> Side:
    rgb, lab = load_screenshot(capture.screenshot, capture.size)
    mask = np.zeros(lab.shape[:2], dtype=np.uint8)
    texts: list[Text] = []
    natives: list[Native] = []
    for element in capture.elements:
        if element.kind in NATIVE_KINDS:
            x0, y0, x1, y1 = bounds(element.frame, mask.shape, pad=1)
            mask[y0:y1, x0:x1] = MASK_NATIVE
            natives.append(Native(element.kind, element.frame))
            continue
        if not element.text:
            continue
        frame = element.frame
        if element.kind == "button":
            # The title is merged into the button: mask only its glyphs and
            # keep comparing the button's shape around them.
            frame = label_bounds(lab, frame)
            if frame is None:
                continue
        x0, y0, x1, y1 = bounds(frame, mask.shape, pad=1)
        mask[y0:y1, x0:x1] = MASK_TEXT
        texts.append(measure_text(rgb, capture.scale, element.text, frame))
    texts.sort(key=lambda t: (round(t.frame.y), t.frame.x))
    natives.sort(key=lambda n: (round(n.frame.y), n.frame.x))
    root = segment(lab, mask != 0, np.ones(mask.shape, dtype=bool), "root", None, 0)
    side = Side(capture, rgb, lab, mask, texts, natives, root)
    for box in root.walk():
        box.label = _box_label(box, texts)
    return side


def dominant(lab: np.ndarray, selection: np.ndarray) -> np.ndarray | None:
    pixels = lab[selection]
    if len(pixels) == 0:
        return None
    quantized = np.round(pixels / 2).astype(np.int32)
    values, counts = np.unique(quantized, axis=0, return_counts=True)
    return pixels[(quantized == values[counts.argmax()]).all(axis=1)].mean(axis=0)


def segment(lab: np.ndarray, masked: np.ndarray, region: np.ndarray, path: str, parent: Box | None, depth: int) -> Box:
    ys, xs = np.nonzero(region)
    box_bounds = (int(xs.min()), int(ys.min()), int(xs.max()) + 1, int(ys.max()) + 1)
    x0, y0, x1, y1 = box_bounds
    window = (slice(y0, y1), slice(x0, x1))
    usable = region & ~masked
    background = dominant(lab[window], usable[window])
    box = Box(path, region, usable, box_bounds, background, parent)
    if background is None or depth >= MAX_DEPTH:
        return box

    # A box's own anti-aliased rim is not a child of it.
    inner = usable[window] if parent is None else usable[window] & ndi.binary_erosion(region[window], structure=EIGHT)
    foreground = inner & (delta_e(lab[window], background) > DRAWN_DELTA_E)
    labels, count = ndi.label(foreground, structure=EIGHT)
    if count == 0:
        return box
    total = usable[window].sum()
    children_union = np.zeros(region.shape, dtype=bool)
    areas = ndi.sum(foreground, labels, range(1, count + 1))
    candidates = []
    for index, (part, area) in enumerate(zip(ndi.find_objects(labels), areas), start=1):
        if area < MIN_BOX_AREA or area > 0.95 * total:
            continue
        filled = ndi.binary_fill_holes(labels[part] == index)
        child = np.zeros(region.shape, dtype=bool)
        child[y0 + part[0].start : y0 + part[0].stop, x0 + part[1].start : x0 + part[1].stop] = filled
        child &= region
        candidates.append(child)
    candidates.sort(key=lambda m: (int(np.nonzero(m.any(axis=1))[0][0]), int(np.nonzero(m.any(axis=0))[0][0])))
    for number, child in enumerate(candidates, start=1):
        box.children.append(segment(lab, masked, child, f"{path}/{number}", box, depth + 1))
        children_union |= child
    # Children anti-alias a little past their edge; that ring is theirs.
    box.own = usable & ~ndi.binary_dilation(children_union, structure=EIGHT)
    return box


def _box_label(box: Box, texts: list[Text]) -> str:
    if box.parent is None:
        return "screen"
    inside = [t for t in texts if _contains(box, t.frame.center)]
    if inside:
        return f'box containing "{inside[0].text}"'
    if not texts:
        return f"box at {box.rect.to_list()}"
    # Prefer text in the same parent box, so a box is named after its neighbors.
    siblings = [t for t in texts if box.parent.parent is None or _contains(box.parent, t.frame.center)] or texts
    cx, cy = box.rect.center
    nearest = min(siblings, key=lambda t: math.dist(t.frame.center, (cx, cy)))
    x, y, w, h = (round(v) for v in box.rect.to_list())
    return f'box near "{nearest.text}" at ({x}, {y}) {w}x{h}'


def _contains(box: Box, point: tuple[float, float]) -> bool:
    x, y = int(point[0]), int(point[1])
    return 0 <= y < box.region.shape[0] and 0 <= x < box.region.shape[1] and bool(box.region[y, x])


def label_bounds(lab: np.ndarray, rect: Rect) -> Rect | None:
    """Drawn area of a title merged into a control.

    Ink is what differs from the control's dominant color, inside the control
    and away from its ends (by half the height, the largest corner radius).
    Ink touching the border is the control's own anti-aliased edge.
    """
    inset = min(rect.h / 2, rect.w / 4)
    inner = Rect(rect.x + inset, rect.y, rect.w - 2 * inset, rect.h)
    x0, y0, x1, y1 = bounds(inner, lab.shape[:2])
    if x1 <= x0 or y1 <= y0:
        return None
    region = lab[y0:y1, x0:x1]
    background = np.median(region.reshape(-1, 3), axis=0)
    ink = delta_e(region, background) > INK_DELTA_E
    labels, count = ndi.label(ink, structure=EIGHT)
    h, w = ink.shape
    glyphs = [
        part
        for part in ndi.find_objects(labels)
        if part is not None and part[0].start > 0 and part[0].stop < h and part[1].start > 0 and part[1].stop < w
    ]
    if not glyphs:
        return None
    gx0 = min(p[1].start for p in glyphs)
    gy0 = min(p[0].start for p in glyphs)
    gx1 = max(p[1].stop for p in glyphs)
    gy1 = max(p[0].stop for p in glyphs)
    return Rect(float(x0 + gx0), float(y0 + gy0), float(gx1 - gx0), float(gy1 - gy0))


def measure_text(rgb: np.ndarray, scale: float, text: str, rect: Rect) -> Text:
    """Drawn glyph bounds, ink color and line count of a text, from full-resolution pixels."""
    result = Text(text, rect)
    full = Rect(rect.x * scale, rect.y * scale, rect.w * scale, rect.h * scale)
    x0, y0, x1, y1 = bounds(full, rgb.shape[:2], pad=round(scale))
    if x1 - x0 < 3 or y1 - y0 < 3:
        return result
    lab = rgb8_to_lab(rgb[y0:y1, x0:x1])
    ring = np.concatenate([lab[0], lab[-1], lab[:, 0], lab[:, -1]])
    background = np.median(ring, axis=0)
    distance = delta_e(lab, background)
    ink = distance > INK_DELTA_E
    if not ink.any():
        return result
    ys, xs = np.nonzero(ink)
    result.ink = Rect(
        (x0 + xs.min()) / scale, (y0 + ys.min()) / scale, (xs.max() - xs.min() + 1) / scale, (ys.max() - ys.min() + 1) / scale
    )
    strongest = distance >= np.percentile(distance[ink], 75)
    result.ink_color = np.median(lab[strongest & ink], axis=0)
    rows = ink.any(axis=1)
    max_gap = max(1, math.floor(1.5 * scale))
    lines, gap, inside = 0, 0, False
    for has_ink in rows:
        if has_ink:
            if not inside and (lines == 0 or gap > max_gap):
                lines += 1
            inside, gap = True, 0
        else:
            gap += 1
            if gap > max_gap:
                inside = False
    result.lines = lines
    return result


# --------------------------------------------------------------------------
# Comparison


def compare(base_capture: Capture, target_capture: Capture, tol: Tolerance) -> Result:
    base, target = prepare(base_capture), prepare(target_capture)
    findings: list[Finding] = []
    if base.shape != target.shape:
        findings.append(
            Finding(
                "canvas",
                "screen",
                f"canvas is {target.shape[1]}x{target.shape[0]} instead of {base.shape[1]}x{base.shape[0]}",
                None,
                None,
            )
        )
        return Result(base_capture.name, base, target, findings, np.zeros(base.shape, bool), np.zeros(target.shape, bool))

    compared = np.zeros(base.shape, dtype=bool)
    diff = np.zeros(target.shape, dtype=bool)
    pairs: dict[int, Box] = {}
    _compare_box(base, target, base.root, target.root, pairs, findings, compared, diff, tol)
    findings.extend(_compare_texts(base, target, pairs, tol))
    findings.extend(_compare_natives(base, target, pairs, tol))
    return Result(base_capture.name, base, target, findings, compared, diff)


def _compare_box(
    base: Side,
    target: Side,
    a: Box,
    b: Box,
    pairs: dict[int, Box],
    findings: list[Finding],
    compared: np.ndarray,
    diff: np.ndarray,
    tol: Tolerance,
) -> None:
    pairs[id(a)] = b
    ra, rb = a.rect, b.rect
    size_differs = False
    if a.parent is not None:
        dw, dh = rb.w - ra.w, rb.h - ra.h
        if abs(dw) > tol.size or abs(dh) > tol.size:
            size_differs = True
            findings.append(
                Finding("size", a.label, f"{a.label} is {dw:+.0f} wider and {dh:+.0f} taller", ra, rb, {"delta": [dw, dh]})
            )
        pa, pb = a.parent.rect, b.parent.rect
        dx = _aligned_delta(ra.x - pa.x, ra.w, rb.x - pb.x, rb.w)
        dy = _aligned_delta(ra.y - pa.y, ra.h, rb.y - pb.y, rb.h)
        if abs(dx) > tol.position or abs(dy) > tol.position:
            findings.append(
                Finding(
                    "position",
                    a.label,
                    f"{a.label} is offset by ({dx:+.0f}, {dy:+.0f}) within {a.parent.label}",
                    ra,
                    rb,
                    {"delta": [dx, dy]},
                )
            )
    if a.background is not None and b.background is not None:
        distance = float(delta_e(a.background, b.background))
        if distance > tol.color_delta_e:
            findings.append(
                Finding(
                    "color",
                    a.label,
                    f"{a.label} is filled with {lab_to_hex(b.background)} instead of {lab_to_hex(a.background)}",
                    ra,
                    rb,
                    {"base_color": lab_to_hex(a.background), "target_color": lab_to_hex(b.background), "delta_e": round(distance, 1)},
                )
            )
    if not size_differs:
        if a.parent is not None:
            finding = _compare_shape(a, b, tol)
            if finding is not None:
                findings.append(finding)
        finding = _compare_pixels(base, target, a, b, compared, diff, tol)
        if finding is not None:
            findings.append(finding)

    offset = (rb.x - ra.x, rb.y - ra.y)
    matched_b: set[int] = set()
    for child_a, child_b in _match_boxes(a.children, b.children, offset):
        if child_b is None:
            findings.append(Finding("missing", child_a.label, f"{child_a.label} is not in the target", child_a.rect, None))
            continue
        matched_b.add(id(child_b))
        _compare_box(base, target, child_a, child_b, pairs, findings, compared, diff, tol)
    for child_b in b.children:
        if id(child_b) not in matched_b:
            findings.append(Finding("extra", child_b.label, f"{child_b.label} is only in the target", None, child_b.rect))


def _match_boxes(boxes_a: list[Box], boxes_b: list[Box], offset: tuple[float, float]) -> list[tuple[Box, Box | None]]:
    candidates = []
    for i, a in enumerate(boxes_a):
        ra = a.rect
        moved = Rect(ra.x + offset[0], ra.y + offset[1], ra.w, ra.h)
        for j, b in enumerate(boxes_b):
            overlap = _iou(moved, b.rect)
            if overlap > 0.1:
                candidates.append((overlap, i, j))
    used_a: dict[int, int] = {}
    used_b: set[int] = set()
    for _, i, j in sorted(candidates, reverse=True):
        if i not in used_a and j not in used_b:
            used_a[i] = j
            used_b.add(j)
    return [(a, boxes_b[used_a[i]] if i in used_a else None) for i, a in enumerate(boxes_a)]


def _iou(a: Rect, b: Rect) -> float:
    w = min(a.x + a.w, b.x + b.w) - max(a.x, b.x)
    h = min(a.y + a.h, b.y + b.h) - max(a.y, b.y)
    if w <= 0 or h <= 0:
        return 0.0
    inter = w * h
    return inter / (a.w * a.h + b.w * b.h - inter)


def _aligned_delta(pos_a: float, size_a: float, pos_b: float, size_b: float) -> float:
    """Offset on whichever edge (start, center, end) agrees best."""
    candidates = (pos_b - pos_a, (pos_b + size_b / 2) - (pos_a + size_a / 2), (pos_b + size_b) - (pos_a + size_a))
    return min(candidates, key=abs)


def _compare_pixels(
    base: Side, target: Side, a: Box, b: Box, compared: np.ndarray, diff: np.ndarray, tol: Tolerance
) -> Finding | None:
    ax0, ay0, ax1, ay1 = a.bounds
    bx0, by0, bx1, by1 = b.bounds
    width, height = min(ax1 - ax0, bx1 - bx0), min(ay1 - ay0, by1 - by0)
    own_a = a.own[ay0 : ay0 + height, ax0 : ax0 + width]
    if not own_a.any():
        return None
    pad = 2
    lab_a = np.pad(base.lab, ((pad, pad), (pad, pad), (0, 0)), mode="edge")
    lab_b = np.pad(target.lab, ((pad, pad), (pad, pad), (0, 0)), mode="edge")
    own_b = np.pad(b.own, pad, constant_values=False)
    pixels_a = lab_a[ay0 + pad : ay0 + pad + height, ax0 + pad : ax0 + pad + width]
    neighbors_a = lab_a[ay0 + pad - 1 : ay0 + pad + height + 1, ax0 + pad - 1 : ax0 + pad + width + 1]

    best = None
    for dy in (-1, 0, 1):
        for dx in (-1, 0, 1):
            y0, x0 = by0 + dy + pad, bx0 + dx + pad
            valid = own_a & own_b[y0 : y0 + height, x0 : x0 + width]
            if valid.sum() < 0.6 * own_a.sum():
                continue
            pixels_b = lab_b[y0 : y0 + height, x0 : x0 + width]
            neighbors_b = lab_b[y0 - 1 : y0 + height + 1, x0 - 1 : x0 + width + 1]
            outside = np.maximum(outside_range(pixels_a, neighbors_b), outside_range(pixels_b, neighbors_a))
            bad = (outside > tol.color_delta_e) & valid
            score = (int(bad.sum()), abs(dx) + abs(dy))
            if best is None or score < best[0]:
                best = (score, dx, dy, valid, bad)
    if best is None:
        return None
    _, dx, dy, valid, bad = best
    compared[ay0 : ay0 + height, ax0 : ax0 + width] |= valid
    ty0, tx0 = by0 + dy, bx0 + dx
    _paste(diff, bad, tx0, ty0)
    areas = [c for c in clusters(bad) if c[0] >= tol.min_cluster_area]
    if not areas:
        return None
    area, (cx0, cy0, cx1, cy1) = max(areas)
    return Finding(
        "pixels",
        a.label,
        f"{a.label}: {len(areas)} differing area(s), largest {area} dp²",
        Rect(ax0 + cx0, ay0 + cy0, cx1 - cx0, cy1 - cy0),
        Rect(tx0 + cx0, ty0 + cy0, cx1 - cx0, cy1 - cy0),
        {"areas": len(areas), "largest_area": area},
    )


def _compare_shape(a: Box, b: Box, tol: Tolerance) -> Finding | None:
    """Outline difference (corner radius, notches, cut-outs) of two boxes of equal size.

    Each outline is only known to within its anti-aliased rim, so a 1dp/pt
    band around the base outline is not counted.
    """
    ax0, ay0, ax1, ay1 = a.bounds
    bx0, by0, bx1, by1 = b.bounds
    width, height = min(ax1 - ax0, bx1 - bx0), min(ay1 - ay0, by1 - by0)
    shape_a = a.region[ay0 : ay0 + height, ax0 : ax0 + width]
    shape_b = b.region[by0 : by0 + height, bx0 : bx0 + width]
    rim = ndi.binary_dilation(shape_a, structure=EIGHT) & ~ndi.binary_erosion(shape_a, structure=EIGHT)
    areas = [c for c in clusters((shape_a ^ shape_b) & ~rim) if c[0] >= tol.min_cluster_area]
    if not areas:
        return None
    area, (cx0, cy0, cx1, cy1) = max(areas)
    return Finding(
        "shape",
        a.label,
        f"{a.label} outline differs in {len(areas)} place(s), largest {area} dp²",
        Rect(ax0 + cx0, ay0 + cy0, cx1 - cx0, cy1 - cy0),
        Rect(bx0 + cx0, by0 + cy0, cx1 - cx0, cy1 - cy0),
        {"areas": len(areas), "largest_area": area},
    )


def outside_range(pixels: np.ndarray, neighbors: np.ndarray) -> np.ndarray:
    """ΔE from each pixel to the box of colors in its 3x3 neighborhood.

    ``neighbors`` is one pixel larger than ``pixels`` on every side.
    Anti-aliased pixels are blends of their neighbors and fall inside.
    """
    height, width = pixels.shape[:2]
    windows = [neighbors[y : y + height, x : x + width] for y in range(3) for x in range(3)]
    low = np.minimum.reduce(windows)
    high = np.maximum.reduce(windows)
    return delta_e(pixels, np.clip(pixels, low, high))


def clusters(mask: np.ndarray) -> list[tuple[int, tuple[int, int, int, int]]]:
    """8-connected components of ``mask`` as (area, (x0, y0, x1, y1))."""
    labels, count = ndi.label(mask, structure=EIGHT)
    if count == 0:
        return []
    areas = ndi.sum(mask, labels, range(1, count + 1))
    out = []
    for part, area in zip(ndi.find_objects(labels), areas):
        out.append((int(area), (part[1].start, part[0].start, part[1].stop, part[0].stop)))
    return out


def _paste(target: np.ndarray, mask: np.ndarray, x0: int, y0: int) -> None:
    h, w = mask.shape
    ys0, xs0 = max(y0, 0), max(x0, 0)
    ys1, xs1 = min(y0 + h, target.shape[0]), min(x0 + w, target.shape[1])
    if ys1 > ys0 and xs1 > xs0:
        target[ys0:ys1, xs0:xs1] |= mask[ys0 - y0 : ys1 - y0, xs0 - x0 : xs1 - x0]


def _container(side: Side, rect: Rect) -> Box:
    """Deepest box whose region contains the center of ``rect``."""
    box = side.root
    point = rect.center
    while True:
        inner = next((c for c in box.children if _contains(c, point)), None)
        if inner is None:
            return box
        box = inner


def _relative_delta(base: Side, a: Rect, target: Side, b: Rect, pairs: dict[int, Box]) -> tuple[float, float]:
    container_a = _container(base, a)
    while id(container_a) not in pairs:
        container_a = container_a.parent
    ca, cb = container_a.rect, pairs[id(container_a)].rect
    dx = _aligned_delta(a.x - ca.x, a.w, b.x - cb.x, b.w)
    dy = _aligned_delta(a.y - ca.y, a.h, b.y - cb.y, b.h)
    return dx, dy


def _match_in_order(items_a: list, items_b: list, key) -> list[tuple[object, object | None]]:
    """Pair items with equal keys, nearest first; unmatched items get None."""
    candidates = []
    for i, a in enumerate(items_a):
        for j, b in enumerate(items_b):
            if key(a) == key(b):
                candidates.append((math.dist(a.frame.center, b.frame.center), i, j))
    used_a: dict[int, int] = {}
    used_b: set[int] = set()
    for _, i, j in sorted(candidates):
        if i not in used_a and j not in used_b:
            used_a[i] = j
            used_b.add(j)
    pairs = [(a, items_b[used_a[i]] if i in used_a else None) for i, a in enumerate(items_a)]
    pairs += [(None, b) for j, b in enumerate(items_b) if j not in used_b]
    return pairs


def _compare_texts(base: Side, target: Side, pairs: dict[int, Box], tol: Tolerance) -> list[Finding]:
    findings = []
    for a, b in _match_in_order(base.texts, target.texts, key=lambda t: " ".join(t.text.split())):
        if b is None:
            findings.append(Finding("text_missing", f'text "{a.text}"', f'text "{a.text}" is not in the target', a.frame, None))
            continue
        if a is None:
            findings.append(Finding("text_extra", f'text "{b.text}"', f'text "{b.text}" is only in the target', None, b.frame))
            continue
        label = f'text "{a.text}"'
        if a.ink is None or b.ink is None:
            continue
        dw, dh = b.ink.w - a.ink.w, b.ink.h - a.ink.h
        if abs(dw) > tol.size or abs(dh) > tol.size:
            findings.append(
                Finding("text_size", label, f"{label} is drawn {dw:+.1f} wider and {dh:+.1f} taller", a.ink, b.ink, {"delta": [round(dw, 2), round(dh, 2)]})
            )
        dx, dy = _relative_delta(base, a.ink, target, b.ink, pairs)
        if abs(dx) > tol.position or abs(dy) > tol.position:
            findings.append(
                Finding("text_position", label, f"{label} is offset by ({dx:+.1f}, {dy:+.1f}) within its box", a.ink, b.ink, {"delta": [round(dx, 2), round(dy, 2)]})
            )
        if a.ink_color is not None and b.ink_color is not None:
            distance = float(delta_e(a.ink_color, b.ink_color))
            if distance > tol.color_delta_e:
                findings.append(
                    Finding(
                        "text_color",
                        label,
                        f"{label} is {lab_to_hex(b.ink_color)} instead of {lab_to_hex(a.ink_color)}",
                        a.ink,
                        b.ink,
                        {"base_color": lab_to_hex(a.ink_color), "target_color": lab_to_hex(b.ink_color), "delta_e": round(distance, 1)},
                    )
                )
        if a.lines != b.lines:
            findings.append(
                Finding("text_lines", label, f"{label} wraps to {b.lines} line(s) instead of {a.lines}", a.ink, b.ink, {"base_lines": a.lines, "target_lines": b.lines})
            )
    return findings


def _compare_natives(base: Side, target: Side, pairs: dict[int, Box], tol: Tolerance) -> list[Finding]:
    findings = []
    for a, b in _match_in_order(base.natives, target.natives, key=lambda n: n.kind):
        if b is None:
            findings.append(Finding("control_missing", a.kind, f"{a.kind} is not in the target", a.frame, None))
            continue
        if a is None:
            findings.append(Finding("control_extra", b.kind, f"{b.kind} is only in the target", None, b.frame))
            continue
        dx, dy = _relative_delta(base, a.frame, target, b.frame, pairs)
        if abs(dx) > tol.position or abs(dy) > tol.position:
            findings.append(
                Finding("control_position", a.kind, f"{a.kind} is offset by ({dx:+.1f}, {dy:+.1f}) within its box", a.frame, b.frame, {"delta": [round(dx, 2), round(dy, 2)]})
            )
    return findings
