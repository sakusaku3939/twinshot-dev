"""Vertical alignment by rows.

Text heights can differ by a fraction of a pixel between platforms (e.g. a
fractional font size), and the difference adds up down a long screen. The
target is aligned to the base row by row: a row may be skipped, on either
side, only when it repeats the row above it. Such rows are plain space (a
background, the inside of a card), so absorbing one more or one less of them
never hides content; rows with content always have to match.

The banded dynamic program finds, for each base row, the target row it
corresponds to. Rows are compared with their text (the same test font draws
it on both sides) so text anchors the alignment; only platform controls are
left out. Both sides start aligned at the top, the offset changes by at most
one pixel per row, and each change costs more than the mismatch of a row
that is a fraction off, so the alignment does not bend around real
differences. Columns that differ in height independently (two columns side
by side) cannot be aligned this way.
"""

from __future__ import annotations

import numpy as np

from .imaging import delta_e

BAND = 20
"""Largest vertical offset absorbed, in dp/pt."""
SKIP_COST = 1.0
"""Cost of absorbing one row of space, in mean ΔE."""
REPEAT_DELTA_E = 2.0
"""A row repeats the row above when no pixel differs by more than this ΔE."""
CAP = 20.0
"""Per-pixel ΔE cap, so one very different pixel does not dominate a row."""


def _row_distance(a: np.ndarray, b: np.ndarray, valid: np.ndarray) -> np.ndarray:
    difference = a - b
    distance = difference[..., 0] ** 2
    distance += difference[..., 1] ** 2
    distance += difference[..., 2] ** 2
    np.sqrt(distance, out=distance)
    np.minimum(distance, CAP, out=distance)
    distance *= valid
    count = valid.sum(axis=1)
    return np.where(count > 0, distance.sum(axis=1) / np.maximum(count, 1), 0.0)


def _repeats(lab: np.ndarray, masked: np.ndarray) -> np.ndarray:
    """Rows that repeat the row above in every pixel (masked pixels ignored).

    Every pixel, not the average: the rows of a small circle differ from each
    other only at its edge, and must not count as space.
    """
    out = np.zeros(lab.shape[0], dtype=bool)
    distance = np.sqrt(((lab[1:] - lab[:-1]) ** 2).sum(axis=2))
    distance[masked[1:] | masked[:-1]] = 0
    out[1:] = distance.max(axis=1) <= REPEAT_DELTA_E
    return out


def _narrow(lab: np.ndarray, masked: np.ndarray, scale: int) -> tuple[np.ndarray, np.ndarray]:
    """Average columns down to 1px per dp/pt; a column is masked if any part is."""
    height, width = lab.shape[0], lab.shape[1] // scale * scale
    narrow = lab[:, :width].astype(np.float32).reshape(height, width // scale, scale, 3).mean(axis=2)
    return narrow, masked[:, :width].reshape(height, width // scale, scale).any(axis=2)


def align_rows(base: np.ndarray, target: np.ndarray, base_masked: np.ndarray, target_masked: np.ndarray, scale: int) -> np.ndarray:
    """For each base row, the index of the matching target row.

    ``base`` and ``target`` are CIELAB images of the same size; masked pixels
    (text, controls) are ignored when rows are compared.
    """
    # Rows need full vertical resolution; across, 1px per dp/pt is enough.
    base, base_masked = _narrow(base, base_masked, scale)
    target, target_masked = _narrow(target, target_masked, scale)
    height = base.shape[0]
    band = BAND * scale
    offsets = np.arange(-band, band + 1)

    # distance[n, i]: base row i against target row i + offsets[n]
    distance = np.full((len(offsets), height), np.float32(CAP))
    for n, k in enumerate(offsets):
        i0, i1 = max(0, -k), min(height, height - k)
        valid = ~(base_masked[i0:i1] | target_masked[i0 + k : i1 + k])
        distance[n, i0:i1] = _row_distance(base[i0:i1], target[i0 + k : i1 + k], valid)
    base_repeats = _repeats(base, base_masked)
    target_repeats = _repeats(target, target_masked)

    cost = np.empty((height, len(offsets)), dtype=np.float32)
    step = np.zeros((height, len(offsets)), dtype=np.int8)
    cost[0] = np.where(offsets == 0, distance[:, 0], np.inf)
    target_index = np.arange(height)[None, :] + offsets[:, None]
    target_repeat = np.zeros((len(offsets), height), dtype=bool)
    inside = (target_index >= 0) & (target_index < height)
    target_repeat[inside] = target_repeats[target_index[inside]]
    for i in range(1, height):
        previous = cost[i - 1]
        row = previous.copy()
        moves = np.zeros(len(offsets), dtype=np.int8)
        # Absorb a repeated target row: the offset grows by one.
        grow = np.full(len(offsets), np.inf, dtype=np.float32)
        grow[1:] = np.where(target_repeat[1:, i], previous[:-1] + SKIP_COST, np.inf)
        better = grow < row
        row[better], moves[better] = grow[better], 1
        # Absorb a repeated base row: the offset shrinks by one.
        if base_repeats[i]:
            shrink = np.full(len(offsets), np.inf, dtype=np.float32)
            shrink[:-1] = previous[1:] + SKIP_COST
            better = shrink < row
            row[better], moves[better] = shrink[better], -1
        cost[i] = row + distance[:, i]
        step[i] = moves

    n = int(np.argmin(cost[height - 1]))
    rows = np.empty(height, dtype=np.int64)
    for i in range(height - 1, -1, -1):
        rows[i] = i + offsets[n]
        n -= int(step[i, n])
    return np.clip(rows, 0, height - 1)


def _groups(rows: np.ndarray, scale: int) -> tuple[np.ndarray, list[tuple[int, int]]]:
    """Per-row offset increments (dp) and the groups of rows where the offset
    changes, changes closer than 4dp counting as one group."""
    offset = (rows - np.arange(len(rows))) / scale
    increments = np.diff(offset, prepend=0.0)
    changes = np.nonzero(increments)[0]
    if len(changes) == 0:
        return increments, []
    split = np.split(changes, np.nonzero(np.diff(changes) > 4 * scale)[0] + 1)
    return increments, [(int(group[0]), int(group[-1])) for group in split]


def stretches(rows: np.ndarray, base: np.ndarray, base_masked: np.ndarray, scale: int, limit: float) -> list[tuple[float, float]]:
    """Places where the target's content shifts by more than ``limit`` dp
    relative to the base, as (y in base dp, shift in dp).

    Shifts closer than 4dp to each other count as one. Smaller shifts far
    apart are left to ``gradual``. Shifts below the base's last content row
    are left out: there alignment only decides how trailing space lines up.
    """
    increments, groups = _groups(rows, scale)
    last = _last_content(base, base_masked)
    found = []
    for start, end in groups:
        shift = float(increments[start : end + 1].sum())
        if start < last and abs(shift) > limit:
            found.append((round(start / scale, 1), round(shift, 2)))
    return found


def _last_content(base: np.ndarray, base_masked: np.ndarray) -> int:
    content = np.nonzero(~_repeats(base, base_masked))[0]
    return int(content.max()) if len(content) else 0


def gradual(rows: np.ndarray, base: np.ndarray, base_masked: np.ndarray, scale: int, limit: float) -> tuple[float, float, float] | None:
    """Drift built up from shifts too small to report one by one (e.g. every
    list row 1dp taller), as (first y, y of the largest drift, drift) in dp,
    when it exceeds ``limit``. Shifts that ``stretches`` reports are left out.
    """
    increments, groups = _groups(rows, scale)
    last = _last_content(base, base_masked)
    for start, end in groups:
        if start < last and abs(increments[start : end + 1].sum()) > limit:
            increments[start : end + 1] = 0
    residual = np.cumsum(increments)[: last + 1]
    if len(residual) == 0:
        return None
    worst = int(np.argmax(np.abs(residual)))
    if abs(residual[worst]) <= limit:
        return None
    first = int(np.argmax(residual != 0))
    return round(first / scale, 1), round(worst / scale, 1), round(float(residual[worst]), 2)
