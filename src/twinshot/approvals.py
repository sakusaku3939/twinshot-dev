"""Approved differences, kept in the repository and reviewed in pull requests.

An approval records a finding (screen, check, label, regions), the reason,
and crops of both renderings at the time of approval. It applies only while
both crops still render the same, so an approval never hides a later change
in the same area: when either side changes, the finding is reported again.
"""

from __future__ import annotations

import hashlib
import json
from dataclasses import asdict, dataclass
from pathlib import Path

import numpy as np
from PIL import Image

from .compare import Finding, Result, clusters, outside_range
from .config import Tolerance
from .imaging import rgb8_to_lab
from .model import Rect

FILE = "approvals.json"
MARGIN = 2
"""Logical pixels of context around a finding's region in the crops."""


@dataclass
class Approval:
    screen: str
    check: str
    label: str
    base: list[float] | None
    target: list[float] | None
    reason: str
    base_crop: str | None
    target_crop: str | None


def load(directory: Path) -> list[Approval]:
    path = Path(directory) / FILE
    if not path.exists():
        return []
    return [Approval(**item) for item in json.loads(path.read_text(encoding="utf-8"))]


def save(directory: Path, approvals: list[Approval]) -> None:
    directory = Path(directory)
    directory.mkdir(parents=True, exist_ok=True)
    data = [asdict(a) for a in approvals]
    (directory / FILE).write_text(json.dumps(data, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


def _crop(rgb_logical: np.ndarray, rect: Rect | None) -> np.ndarray | None:
    if rect is None:
        return None
    height, width = rgb_logical.shape[:2]
    x0 = max(int(np.floor(rect.x)) - MARGIN, 0)
    y0 = max(int(np.floor(rect.y)) - MARGIN, 0)
    x1 = min(int(np.ceil(rect.x + rect.w)) + MARGIN, width)
    y1 = min(int(np.ceil(rect.y + rect.h)) + MARGIN, height)
    return rgb_logical[y0:y1, x0:x1]


def _logical_rgb(result: Result, side: str) -> np.ndarray:
    data = getattr(result, side)
    image = Image.fromarray(data.rgb).resize((data.shape[1], data.shape[0]), Image.Resampling.BOX)
    return np.asarray(image, dtype=np.uint8)


def _same(a: np.ndarray | None, b: np.ndarray | None, tol: Tolerance) -> bool:
    if a is None or b is None:
        return a is None and b is None
    if a.shape != b.shape:
        return False
    lab_a, lab_b = rgb8_to_lab(a), rgb8_to_lab(b)
    pad_a = np.pad(lab_a, ((1, 1), (1, 1), (0, 0)), mode="edge")
    pad_b = np.pad(lab_b, ((1, 1), (1, 1), (0, 0)), mode="edge")
    outside = np.maximum(outside_range(lab_a, pad_b), outside_range(lab_b, pad_a))
    return not any(area >= tol.min_cluster_area for area, _ in clusters(outside > tol.color_delta_e))


def _near(a: list[float] | None, b: Rect | None, tol: Tolerance) -> bool:
    if a is None or b is None:
        return a is None and b is None
    return all(abs(x - y) <= tol.size for x, y in zip(a, b.to_list()))


def _read(directory: Path, name: str | None) -> np.ndarray | None:
    if name is None:
        return None
    return np.asarray(Image.open(Path(directory) / name).convert("RGB"), dtype=np.uint8)


def apply(directory: Path, results: list[Result], tol: Tolerance) -> list[Approval]:
    """Mark findings covered by a still-valid approval; return unused approvals."""
    approvals = load(directory)
    used: set[int] = set()
    for result in results:
        crops = {"base": _logical_rgb(result, "base"), "target": _logical_rgb(result, "target")}
        for finding in result.findings:
            for index, approval in enumerate(approvals):
                if (approval.screen, approval.check, approval.label) != (result.name, finding.check, finding.label):
                    continue
                if not (_near(approval.base, finding.base, tol) and _near(approval.target, finding.target, tol)):
                    continue
                if not _same(_read(directory, approval.base_crop), _crop(crops["base"], finding.base), tol):
                    continue
                if not _same(_read(directory, approval.target_crop), _crop(crops["target"], finding.target), tol):
                    continue
                finding.approved = True
                used.add(index)
                break
    return [a for i, a in enumerate(approvals) if i not in used]


def approve(directory: Path, results: list[Result], reason: str, select) -> list[tuple[str, Finding]]:
    """Record every open finding accepted by ``select(screen, finding)``."""
    directory = Path(directory)
    (directory / "crops").mkdir(parents=True, exist_ok=True)
    approvals = load(directory)
    added = []
    for result in results:
        crops = {"base": _logical_rgb(result, "base"), "target": _logical_rgb(result, "target")}
        for finding in result.open_findings:
            if not select(result.name, finding):
                continue
            names = {}
            for side, rect in (("base", finding.base), ("target", finding.target)):
                crop = _crop(crops[side], rect)
                if crop is None:
                    names[side] = None
                    continue
                digest = hashlib.sha256(crop.tobytes() + str(crop.shape).encode()).hexdigest()[:16]
                names[side] = f"crops/{digest}.png"
                Image.fromarray(crop).save(directory / names[side])
            approvals.append(
                Approval(
                    screen=result.name,
                    check=finding.check,
                    label=finding.label,
                    base=finding.base.to_list() if finding.base else None,
                    target=finding.target.to_list() if finding.target else None,
                    reason=reason,
                    base_crop=names["base"],
                    target_crop=names["target"],
                )
            )
            added.append((result.name, finding))
    save(directory, approvals)
    return added
