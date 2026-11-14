"""Region-decomposed visual comparison.

The screen is split along the element tree: every logical pixel belongs to the
deepest *identified* element covering it (elements without an id fold into
their nearest identified ancestor). Each matched pair of elements is then
aligned on its own and compared, so a font-induced height change in one text
shows up as one finding instead of shifting every pixel below it.
"""

from __future__ import annotations

import math
from collections import Counter
from dataclasses import dataclass, field

import numpy as np

from .config import Config, Tolerance
from .imaging import delta_e, lab_to_hex, load_screenshot, rgb8_to_lab
from .model import ROOT_ID, Capture, Node, Rect

# Exclusion reasons painted into the per-pixel reason map.
COMPARED, EXCLUDED_TEXT, EXCLUDED_NATIVE, EXCLUDED_IGNORED = 0, 1, 2, 3

INK_DELTA_E = 20.0
"""ΔE from the background above which a pixel counts as text ink."""

DRAWN_DELTA_E = 2.0
"""ΔE from the surrounding color above which a pixel counts as drawn by an element."""


@dataclass
class Element:
    key: str
    node: Node
    mode: str
    parent: Element | None
    index: int
    visual: Rect | None = None
    """Drawn bounds, when they are tighter than the accessibility frame."""
    label: Rect | None = None
    """Drawn area of a merged label, masked from the pixel comparison."""

    @property
    def frame(self) -> Rect:
        return self.visual or self.node.frame


@dataclass
class Side:
    capture: Capture
    rgb: np.ndarray
    lab: np.ndarray
    owner: np.ndarray
    reason: np.ndarray
    elements: dict[str, Element]

    @property
    def shape(self) -> tuple[int, int]:
        return self.lab.shape[0], self.lab.shape[1]


@dataclass
class Finding:
    element: str
    check: str
    message: str
    details: dict = field(default_factory=dict)

    def to_dict(self) -> dict:
        return {"element": self.element, "check": self.check, "message": self.message, **self.details}


@dataclass
class Result:
    base: Side
    target: Side
    findings: list[Finding]
    compared: np.ndarray
    """Base-space mask of logical pixels that were actually pixel-compared."""
    diff: np.ndarray
    """Target-space mask of logical pixels that differ."""
    matched: int

    @property
    def passed(self) -> bool:
        return not self.findings

    def coverage(self) -> dict[str, float]:
        total = float(self.base.reason.size)
        reason = self.base.reason
        return {
            "compared": round(float(self.compared.sum()) / total, 4),
            "text": round(float((reason == EXCLUDED_TEXT).sum()) / total, 4),
            "native": round(float((reason == EXCLUDED_NATIVE).sum()) / total, 4),
            "ignored": round(float((reason == EXCLUDED_IGNORED).sum()) / total, 4),
        }


def mode_for(node: Node, config: Config) -> str:
    if node.id and node.id in config.id_modes:
        return config.id_modes[node.id]
    return config.kind_modes[node.kind]


def bounds(rect: Rect, shape: tuple[int, int]) -> tuple[int, int, int, int]:
    height, width = shape
    x0 = min(max(round(rect.x), 0), width)
    y0 = min(max(round(rect.y), 0), height)
    x1 = min(max(round(rect.x + rect.w), x0), width)
    y1 = min(max(round(rect.y + rect.h), y0), height)
    return x0, y0, x1, y1


def prepare(capture: Capture, config: Config, modes: dict[str, str] | None = None) -> Side:
    """Paint the ownership and exclusion maps of one capture.

    ``modes`` forces the mode of elements by key, so that both sides of a
    matched pair are judged the same way even when the platforms expose the
    element differently (e.g. a button with a merged label on one side and a
    separate text child on the other).
    """
    rgb, lab = load_screenshot(capture.screenshot, capture.size)
    shape = lab.shape[:2]
    owner = np.full(shape, -1, dtype=np.int32)
    reason = np.full(shape, EXCLUDED_IGNORED, dtype=np.uint8)
    elements: dict[str, Element] = {}
    seen: Counter[str] = Counter()

    def paint(target: np.ndarray, rect: Rect, value: int) -> None:
        x0, y0, x1, y1 = bounds(rect, shape)
        target[y0:y1, x0:x1] = value

    def visit(node: Node, parent: Element | None, root: bool = False) -> None:
        if root:
            key, mode = ROOT_ID, "pixel"
        else:
            key = None
            if node.id:
                seen[node.id] += 1
                key = node.id if seen[node.id] == 1 else f"{node.id}#{seen[node.id]}"
            mode = mode_for(node, config)
            if key is not None and modes and key in modes:
                mode = modes[key]
        if mode == "ignore":
            paint(reason, node.frame, EXCLUDED_IGNORED)
            return
        element = parent
        if key is not None:
            element = Element(key, node, mode, parent, len(elements))
            elements[key] = element
        if mode == "pixel":
            if key is not None:
                paint(owner, node.frame, element.index)
                paint(reason, node.frame, COMPARED)
                if node.text and not node.children and node.kind != "text":
                    # A merged label (e.g. a button title): mask only its
                    # glyphs and keep comparing the shape around them.
                    element.label = label_bounds(lab, node.frame)
                    if element.label is not None:
                        paint(reason, element.label, EXCLUDED_TEXT)
        else:
            paint(reason, node.frame, EXCLUDED_TEXT if mode == "text" else EXCLUDED_NATIVE)
            if mode == "text":
                return
        for child in node.children:
            visit(child, element)

    visit(capture.root, None, root=True)
    for rect in capture.system_rects:
        paint(reason, rect, EXCLUDED_IGNORED)
    _skip_overlap_edges(owner, reason)
    for element in elements.values():
        if element.key != ROOT_ID and element.mode != "frame" and element.node.kind != "text":
            element.visual = visual_bounds(lab, element.node.frame)
    return Side(capture, rgb, lab, owner, reason, elements)


def _skip_overlap_edges(owner: np.ndarray, reason: np.ndarray) -> None:
    """Stop comparing a region's pixels within 1dp/pt of whatever covers it.

    Children and masked areas anti-alias a little past their frames, into
    their parent's pixels. Those pixels belong to the child's edge, which the
    child's own comparison (or its mask) already covers.
    """
    padded_owner = np.pad(owner, 1, mode="edge")
    padded_reason = np.pad(reason, 1, mode="edge")
    height, width = owner.shape
    covered = np.zeros(owner.shape, dtype=bool)
    for dy in range(3):
        for dx in range(3):
            n_owner = padded_owner[dy : dy + height, dx : dx + width]
            n_reason = padded_reason[dy : dy + height, dx : dx + width]
            covered |= (n_owner > owner) | (n_reason != COMPARED)
    reason[covered & (reason == COMPARED)] = EXCLUDED_IGNORED


def label_bounds(lab: np.ndarray, rect: Rect) -> Rect | None:
    """Drawn area of a label merged into a control, grown by 1dp/pt.

    Ink is what differs from the control's dominant color. The ends are
    skipped by half the height, the largest possible corner radius, so
    rounded corners do not read as ink and stay compared.
    """
    frame = visual_bounds(lab, rect) or rect
    inset = min(frame.h / 2, frame.w / 4)
    inner = Rect(frame.x + inset, frame.y, frame.w - 2 * inset, frame.h)
    x0, y0, x1, y1 = bounds(inner, lab.shape[:2])
    if x1 <= x0 or y1 <= y0:
        return None
    region = lab[y0:y1, x0:x1]
    background = np.median(region.reshape(-1, 3), axis=0)
    ink = delta_e(region, background) > INK_DELTA_E
    # Glyphs sit inside the control; ink touching the region's border is the
    # control's own anti-aliased edge.
    h, w = ink.shape
    glyphs = [box for _, box in _clusters(ink) if box[1] > 0 and box[3] < h and box[0] > 0 and box[2] < w]
    if not glyphs:
        return None
    gx0 = min(b[0] for b in glyphs)
    gy0 = min(b[1] for b in glyphs)
    gx1 = max(b[2] for b in glyphs)
    gy1 = max(b[3] for b in glyphs)
    return Rect(float(x0 + gx0 - 1), float(y0 + gy0 - 1), float(gx1 - gx0 + 2), float(gy1 - gy0 + 2))


def visual_bounds(lab: np.ndarray, rect: Rect) -> Rect | None:
    """Bounds of what is drawn inside ``rect``, if tighter than ``rect``.

    Accessibility frames include touch-target padding (Compose expands
    clickable elements to 48dp) that is not drawn. Pixels that differ from
    the color just outside the frame are what the element actually draws.
    """
    shape = lab.shape[:2]
    x0, y0, x1, y1 = bounds(rect, shape)
    if x1 - x0 < 2 or y1 - y0 < 2:
        return None
    ring = []
    if y0 > 0:
        ring.append(lab[y0 - 1, x0:x1])
    if y1 < shape[0]:
        ring.append(lab[y1, x0:x1])
    if x0 > 0:
        ring.append(lab[y0:y1, x0 - 1])
    if x1 < shape[1]:
        ring.append(lab[y0:y1, x1])
    if not ring:
        return None
    surround = np.median(np.concatenate(ring), axis=0)
    drawn = delta_e(lab[y0:y1, x0:x1], surround) > DRAWN_DELTA_E
    if not drawn.any():
        return None
    ys, xs = np.nonzero(drawn)
    tight = (x0 + xs.min(), y0 + ys.min(), x0 + xs.max() + 1, y0 + ys.max() + 1)
    if tight == (x0, y0, x1, y1):
        return None
    return Rect(float(tight[0]), float(tight[1]), float(tight[2] - tight[0]), float(tight[3] - tight[1]))


def compare(base_capture: Capture, target_capture: Capture, config: Config) -> Result:
    base = prepare(base_capture, config)
    target = prepare(target_capture, config, {key: e.mode for key, e in base.elements.items()})
    # System areas of either side are masked on both sides.
    for side, other in ((base, target_capture), (target, base_capture)):
        for rect in other.system_rects:
            x0, y0, x1, y1 = bounds(rect, side.shape)
            side.reason[y0:y1, x0:x1] = EXCLUDED_IGNORED

    tol = config.tolerance
    findings: list[Finding] = []
    compared = np.zeros(base.shape, dtype=bool)
    diff = np.zeros(target.shape, dtype=bool)
    shifts: dict[str, tuple[int, int]] = {}
    matched = 0

    shifts[ROOT_ID] = _root_anchor(base, target)
    for key, a in base.elements.items():
        b = target.elements.get(key)
        if b is None:
            findings.append(
                Finding(key, "missing", f"{key} ({a.node.kind}) is not in the target", {"base": _describe(a)})
            )
            continue
        matched += 1
        if key != ROOT_ID:
            findings.extend(_check_geometry(a, b, shifts, tol))
        if a.mode == "pixel":
            findings.extend(_check_pixels(base, target, a, b, shifts, compared, diff, tol))
            if a.node.text or b.node.text:
                findings.extend(_check_text(base, target, a, b, tol, background=False))
        elif a.mode == "text":
            findings.extend(_check_text(base, target, a, b, tol))

    for key, b in target.elements.items():
        if key not in base.elements:
            findings.append(
                Finding(key, "extra", f"{key} ({b.node.kind}) is only in the target", {"target": _describe(b)})
            )
    return Result(base, target, findings, compared, diff, matched)


def _root_anchor(base: Side, target: Side) -> tuple[int, int]:
    """Offset between the two screens' content, from the top-level elements.

    The root spans the whole screen, but content starts below platform
    chrome whose height differs (status bar, safe area). The median offset of
    the top-level elements aligns the content; each element is then judged by
    how far it deviates from that.
    """
    offsets = []
    for key, a in base.elements.items():
        b = target.elements.get(key)
        if a.parent is not None and a.parent.key == ROOT_ID and b is not None:
            offsets.append((b.frame.x - a.frame.x, b.frame.y - a.frame.y))
    if not offsets:
        return (0, 0)
    dx, dy = np.median(np.array(offsets), axis=0)
    return (round(float(dx)), round(float(dy)))


def _describe(element: Element) -> dict:
    out = {"kind": element.node.kind, "frame": element.node.frame.to_list()}
    if element.node.text:
        out["text"] = element.node.text
    return out


def _check_geometry(a: Element, b: Element, shifts: dict[str, tuple[int, int]], tol: Tolerance) -> list[Finding]:
    findings = []
    fa, fb = a.frame, b.frame
    is_text = a.node.kind == "text"
    dw, dh = fb.w - fa.w, fb.h - fa.h
    if is_text:
        # Font metrics decide a text's box: width gets a relative tolerance
        # and height is covered by the line-count check.
        size_differs = abs(dw) > max(tol.size, tol.text_width_ratio * fa.w)
    else:
        size_differs = abs(dw) > tol.size or abs(dh) > tol.size
    if size_differs and a.mode != "frame":
        findings.append(
            Finding(
                a.key,
                "size",
                f"{a.key} is {_signed(dw)} wider and {_signed(dh)} taller than the base",
                {"base": fa.to_list(), "target": fb.to_list(), "delta": [round(dw, 2), round(dh, 2)]},
            )
        )

    # Position relative to the parent, measured on whichever edge (start,
    # center, end) agrees best, so a size difference is not reported twice.
    pa = a.parent.frame if a.parent else Rect(0, 0, 0, 0)
    pb = b.parent.frame if b.parent else Rect(0, 0, 0, 0)
    own = shifts.get(a.key, (0, 0))
    par = shifts.get(a.parent.key, (0, 0)) if a.parent else (0, 0)
    dx = _aligned_delta(fa.x - pa.x, fa.w, fb.x - pb.x + own[0] - par[0], fb.w)
    dy = _aligned_delta(fa.y - pa.y, fa.h, fb.y - pb.y + own[1] - par[1], fb.h)
    limit = tol.text_position if is_text else tol.position
    if abs(dx) > limit or abs(dy) > limit:
        parent = a.parent.key if a.parent else "screen"
        findings.append(
            Finding(
                a.key,
                "position",
                f"{a.key} is offset by ({_signed(dx)}, {_signed(dy)}) relative to {parent}",
                {"parent": parent, "delta": [round(dx, 2), round(dy, 2)]},
            )
        )
    return findings


def _aligned_delta(pos_a: float, size_a: float, pos_b: float, size_b: float) -> float:
    candidates = (
        pos_b - pos_a,
        (pos_b + size_b / 2) - (pos_a + size_a / 2),
        (pos_b + size_b) - (pos_a + size_a),
    )
    return min(candidates, key=abs)


def _signed(value: float) -> str:
    return f"{value:+.1f}"


def _region_mask(side: Side, element: Element, window: tuple[int, int, int, int]) -> np.ndarray:
    x0, y0, x1, y1 = window
    return (side.owner[y0:y1, x0:x1] == element.index) & (side.reason[y0:y1, x0:x1] == COMPARED)


def _check_pixels(
    base: Side,
    target: Side,
    a: Element,
    b: Element,
    shifts: dict[str, tuple[int, int]],
    compared: np.ndarray,
    diff: np.ndarray,
    tol: Tolerance,
) -> list[Finding]:
    ax0, ay0, ax1, ay1 = bounds(a.frame, base.shape)
    bx0, by0, bx1, by1 = bounds(b.frame, target.shape)
    width, height = min(ax1 - ax0, bx1 - bx0), min(ay1 - ay0, by1 - by0)
    if width <= 0 or height <= 0:
        return []

    size_differs = abs((ax1 - ax0) - (bx1 - bx0)) > tol.size or abs((ay1 - ay0) - (by1 - by0)) > tol.size
    if size_differs:
        # Regions of different size cannot be overlaid; compare their
        # dominant colors and let the size finding carry the rest.
        mask_a = _region_mask(base, a, (ax0, ay0, ax1, ay1))
        mask_b = _region_mask(target, b, (bx0, by0, bx1, by1))
        if not mask_a.any() or not mask_b.any():
            return []
        color_a = np.median(base.lab[ay0:ay1, ax0:ax1][mask_a], axis=0)
        color_b = np.median(target.lab[by0:by1, bx0:bx1][mask_b], axis=0)
        distance = float(delta_e(color_a, color_b))
        if distance <= tol.color_delta_e:
            return []
        return [
            Finding(
                a.key,
                "color",
                f"{a.key} dominant color is {lab_to_hex(color_b)} instead of {lab_to_hex(color_a)}",
                {"base": lab_to_hex(color_a), "target": lab_to_hex(color_b), "delta_e": round(distance, 1)},
            )
        ]

    mask_a = _region_mask(base, a, (ax0, ay0, ax0 + width, ay0 + height))
    required = mask_a.sum()
    if required == 0:
        return []
    lab_a = base.lab[ay0 : ay0 + height, ax0 : ax0 + width]

    cx, cy = shifts.get(a.key, (0, 0))
    r = tol.search_radius + max(abs(cx), abs(cy)) + 1
    pad = ((r, r), (r, r))
    owner_b = np.pad(target.owner, pad, constant_values=-1)
    reason_b = np.pad(target.reason, pad, constant_values=EXCLUDED_IGNORED)
    lab_b_full = np.pad(target.lab, (*pad, (0, 0)), mode="edge")

    best = None
    radius = tol.search_radius
    for dy in range(cy - radius, cy + radius + 1):
        for dx in range(cx - radius, cx + radius + 1):
            y0, x0 = by0 + dy + r, bx0 + dx + r
            sl = (slice(y0, y0 + height), slice(x0, x0 + width))
            valid = mask_a & (owner_b[sl] == b.index) & (reason_b[sl] == COMPARED)
            count = valid.sum()
            if count < 0.6 * required:
                continue
            distances = delta_e(lab_a, lab_b_full[sl])
            ratio = ((distances > tol.color_delta_e) & valid).sum() / count
            score = (ratio, float(distances[valid].mean()), abs(dx - cx) + abs(dy - cy))
            if best is None or score < best[0]:
                best = (score, dx, dy, valid)
    if best is None:
        return []
    (_, mean_de, _), coarse_dx, coarse_dy, _ = best

    # A pixel differs when its color lies outside the range of colors within
    # 1dp/pt on the other side, by more than the tolerance. Anti-aliased edge
    # pixels are blends of their neighbors and fall inside that range; a
    # line, corner or fill that is not on the other side does not. Checked
    # both ways, so additions and removals count alike. The coarse alignment
    # is refined by 1dp/pt with this same rule.
    lab_a_full = np.pad(base.lab, ((1, 1), (1, 1), (0, 0)), mode="edge")
    neighbors_a = lab_a_full[ay0 : ay0 + height + 2, ax0 : ax0 + width + 2]
    refined = None
    for dy in range(coarse_dy - 1, coarse_dy + 2):
        for dx in range(coarse_dx - 1, coarse_dx + 2):
            if abs(dx - cx) > radius or abs(dy - cy) > radius:
                continue
            y0, x0 = by0 + dy + r, bx0 + dx + r
            sl = (slice(y0, y0 + height), slice(x0, x0 + width))
            valid = mask_a & (owner_b[sl] == b.index) & (reason_b[sl] == COMPARED)
            if valid.sum() < 0.6 * required:
                continue
            lab_b = lab_b_full[sl]
            neighbors_b = lab_b_full[y0 - 1 : y0 + height + 1, x0 - 1 : x0 + width + 1]
            outside = np.maximum(_outside_range(lab_a, neighbors_b), _outside_range(lab_b, neighbors_a))
            bad = (outside > tol.color_delta_e) & valid
            score = (bad.sum(), abs(dx - cx) + abs(dy - cy))
            if refined is None or score < refined[0]:
                refined = (score, dx, dy, valid, bad)
    _, dx, dy, valid, bad = refined
    if a.key != ROOT_ID:
        shifts[a.key] = (dx, dy)
    compared[ay0 : ay0 + height, ax0 : ax0 + width] |= valid
    ty0, tx0 = by0 + dy, bx0 + dx
    _paste(diff, bad, tx0, ty0)

    clusters = [c for c in _clusters(bad) if c[0] >= tol.min_cluster_area]
    if not clusters:
        return []
    area, (cx0, cy0, cx1, cy1) = max(clusters)
    region = [cx0 + tx0, cy0 + ty0, cx1 - cx0, cy1 - cy0]
    return [
        Finding(
            a.key,
            "pixels",
            f"{a.key}: {len(clusters)} differing area(s), largest {area} dp² at {region} (target coordinates)",
            {
                "areas": len(clusters),
                "largest_area": area,
                "diff_region": region,
                "mean_delta_e": round(mean_de, 2),
                "alignment": [dx, dy],
            },
        )
    ]


def _outside_range(pixels: np.ndarray, neighbors: np.ndarray) -> np.ndarray:
    """ΔE from each pixel to the box of colors in its 3x3 neighborhood.

    ``neighbors`` is one pixel larger than ``pixels`` on every side.
    """
    height, width = pixels.shape[:2]
    windows = [neighbors[y : y + height, x : x + width] for y in range(3) for x in range(3)]
    low = np.minimum.reduce(windows)
    high = np.maximum.reduce(windows)
    return delta_e(pixels, np.clip(pixels, low, high))


def _clusters(mask: np.ndarray) -> list[tuple[int, tuple[int, int, int, int]]]:
    """8-connected components of ``mask`` as (area, (x0, y0, x1, y1))."""
    remaining = set(zip(*(v.tolist() for v in np.nonzero(mask))))
    out = []
    while remaining:
        stack = [remaining.pop()]
        ys, xs = [], []
        while stack:
            y, x = stack.pop()
            ys.append(y)
            xs.append(x)
            for ny in (y - 1, y, y + 1):
                for nx in (x - 1, x, x + 1):
                    if (ny, nx) in remaining:
                        remaining.remove((ny, nx))
                        stack.append((ny, nx))
        out.append((len(ys), (min(xs), min(ys), max(xs) + 1, max(ys) + 1)))
    return out


def _paste(target: np.ndarray, mask: np.ndarray, x0: int, y0: int) -> None:
    h, w = mask.shape
    ys0, xs0 = max(y0, 0), max(x0, 0)
    ys1, xs1 = min(y0 + h, target.shape[0]), min(x0 + w, target.shape[1])
    if ys1 <= ys0 or xs1 <= xs0:
        return
    target[ys0:ys1, xs0:xs1] |= mask[ys0 - y0 : ys1 - y0, xs0 - x0 : xs1 - x0]


@dataclass
class TextStyle:
    background: np.ndarray
    ink: np.ndarray | None
    lines: int


def measure_text(side: Side, rect: Rect, control: bool = False) -> TextStyle | None:
    """Estimate background color, ink color and line count of a text region.

    Works on the full-resolution screenshot so that glyph strokes contain
    solid pixels. Line count comes from runs of ink rows and is an estimate.
    For labelled controls the left and right ends are skipped by half the
    height, the largest possible corner radius, so rounded corners do not
    read as ink.
    """
    scale = side.capture.scale
    if control:
        inset = min(rect.h / 2, rect.w / 4)
        rect = Rect(rect.x + inset, rect.y, rect.w - 2 * inset, rect.h)
    full = Rect(rect.x * scale, rect.y * scale, rect.w * scale, rect.h * scale)
    x0, y0, x1, y1 = bounds(full, side.rgb.shape[:2])
    if x1 - x0 < 3 or y1 - y0 < 3:
        return None
    lab = rgb8_to_lab(side.rgb[y0:y1, x0:x1])
    ring = np.concatenate([lab[0], lab[-1], lab[:, 0], lab[:, -1]])
    background = np.median(ring, axis=0)
    distance = delta_e(lab, background)
    ink_mask = distance > INK_DELTA_E
    if not ink_mask.any():
        return TextStyle(background, None, 0)
    strongest = distance >= np.percentile(distance[ink_mask], 75)
    ink = np.median(lab[strongest & ink_mask], axis=0)

    rows = ink_mask.any(axis=1)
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
    return TextStyle(background, ink, lines)


def _normalize(text: str | None) -> str:
    return " ".join((text or "").split())


def _check_text(
    base: Side, target: Side, a: Element, b: Element, tol: Tolerance, background: bool = True
) -> list[Finding]:
    findings = []
    text_a, text_b = _normalize(a.node.text), _normalize(b.node.text)
    if text_a and text_b and text_a != text_b:
        findings.append(
            Finding(a.key, "text", f"{a.key} reads {text_b!r} instead of {text_a!r}", {"base": text_a, "target": text_b})
        )
    control = a.node.kind != "text"
    style_a, style_b = measure_text(base, a.frame, control), measure_text(target, b.frame, control)
    if style_a is None or style_b is None:
        return findings
    bg = float(delta_e(style_a.background, style_b.background))
    if background and bg > tol.color_delta_e:
        findings.append(
            Finding(
                a.key,
                "background",
                f"{a.key} background is {lab_to_hex(style_b.background)} instead of {lab_to_hex(style_a.background)}",
                {"base": lab_to_hex(style_a.background), "target": lab_to_hex(style_b.background), "delta_e": round(bg, 1)},
            )
        )
    if style_a.ink is not None and style_b.ink is not None:
        ink = float(delta_e(style_a.ink, style_b.ink))
        if ink > tol.color_delta_e:
            findings.append(
                Finding(
                    a.key,
                    "text_color",
                    f"{a.key} text color is {lab_to_hex(style_b.ink)} instead of {lab_to_hex(style_a.ink)}",
                    {"base": lab_to_hex(style_a.ink), "target": lab_to_hex(style_b.ink), "delta_e": round(ink, 1)},
                )
            )
    if style_a.lines != style_b.lines and style_a.lines and style_b.lines:
        findings.append(
            Finding(
                a.key,
                "text_lines",
                f"{a.key} wraps to {style_b.lines} line(s) instead of {style_a.lines} (estimated)",
                {"base": style_a.lines, "target": style_b.lines},
            )
        )
    return findings
