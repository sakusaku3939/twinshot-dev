"""Screen patterns that box segmentation has to survive.

Each pattern is drawn twice with the same design: once as-is and once with a
small rendering perturbation standing in for a platform rendering difference
(a 1/3dp offset, a different shadow blur, image resampling, gradient noise).
Every pattern should pass in both directions.

Patterns the current comparison cannot handle are marked ``xfail(strict=True)``
with the reason, so they stay visible and the marker has to be removed as
soon as one starts passing.
"""

from __future__ import annotations

from pathlib import Path

import numpy as np
import pytest
from PIL import Image, ImageDraw, ImageFilter

from twinshot.compare import compare
from twinshot.config import Tolerance
from twinshot.model import Capture

S, W, H = 3, 300, 420
BG = "#F2F3F7"


def canvas(color: str = BG) -> Image.Image:
    return Image.new("RGB", (W * S, H * S), color)


def rounded(draw, x, y, w, h, r, fill, off=0, outline=None, width=0):
    draw.rounded_rectangle(
        [x * S + off, y * S + off, (x + w) * S + off, (y + h) * S + off],
        radius=r * S,
        fill=fill,
        outline=outline,
        width=width,
    )


def photo(w: int, h: int) -> Image.Image:
    small = np.random.default_rng(1).random((h // 12 + 2, w // 12 + 2, 3))
    return Image.fromarray((small * 255).astype(np.uint8)).resize((w * S, h * S), Image.Resampling.BICUBIC)


def cards(off=0):
    image = canvas()
    draw = ImageDraw.Draw(image)
    for i in range(3):
        rounded(draw, 16, 20 + i * 110, 268, 90, 14, "#FFFFFF", off)
    return image


def list_dividers(off=0):
    image = canvas("#FFFFFF")
    draw = ImageDraw.Draw(image)
    for i in range(5):
        draw.ellipse([16 * S + off, (20 + i * 64) * S + off, 56 * S + off, (60 + i * 64) * S + off], fill="#5B6CFF")
        draw.rectangle([16 * S, (72 + i * 64) * S + off, 284 * S, (73 + i * 64) * S + off - 1], fill="#D0D3DA")
    return image


def icon_grid(off=0):
    image = canvas()
    draw = ImageDraw.Draw(image)
    colors = ["#FF6B6B", "#FFD166", "#06D6A0", "#118AB2"]
    for row in range(4):
        for col in range(4):
            rounded(draw, 20 + col * 68, 20 + row * 68, 52, 52, 12, colors[(row + col) % 4], off)
    return image


def badge_overlap(off=0):
    image = canvas()
    draw = ImageDraw.Draw(image)
    draw.ellipse([40 * S + off, 40 * S + off, 120 * S + off, 120 * S + off], fill="#5B6CFF")
    draw.ellipse([104 * S + off, 36 * S + off, 128 * S + off, 60 * S + off], fill="#E53935")
    return image


def touching(off=0):
    image = canvas()
    draw = ImageDraw.Draw(image)
    draw.rectangle([16 * S + off, 40 * S + off, 150 * S + off - 1, 88 * S + off], fill="#5B6CFF")
    draw.rectangle([150 * S + off, 40 * S + off, 284 * S + off, 88 * S + off], fill="#5B6CFF")
    return image


def outlined(off=0):
    image = canvas()
    draw = ImageDraw.Draw(image)
    for i in range(2):
        rounded(draw, 16, 20 + i * 110, 268, 90, 14, BG, off, outline="#B8BCC8", width=S)
    return image


def nested_same_color(off=0):
    image = canvas()
    draw = ImageDraw.Draw(image)
    rounded(draw, 12, 16, 276, 220, 16, "#FFFFFF", off)
    rounded(draw, 24, 28, 252, 80, 12, "#FFFFFF", off)
    rounded(draw, 24, 120, 252, 80, 12, "#EEF0FF", off)
    return image


def progress(off=0):
    image = canvas()
    draw = ImageDraw.Draw(image)
    rounded(draw, 16, 40, 268, 12, 6, "#D0D3DA", off)
    rounded(draw, 16, 40, 160, 12, 6, "#5B6CFF", off)
    return image


def scrim_dialog(off=0):
    image = Image.blend(cards(off), Image.new("RGB", (W * S, H * S), "#000000"), 0.5)
    rounded(ImageDraw.Draw(image), 30, 130, 240, 150, 20, "#FFFFFF", off)
    return image


def shadow(off=0, blur=8, dy=4):
    image = canvas()
    mask = Image.new("L", image.size, 0)
    draw = ImageDraw.Draw(mask)
    for i in range(2):
        draw.rounded_rectangle([16 * S, (24 + i * 130 + dy) * S, 284 * S, (124 + i * 130 + dy) * S], radius=14 * S, fill=70)
    mask = mask.filter(ImageFilter.GaussianBlur(blur * S))
    image = Image.composite(Image.new("RGB", image.size, "#000000"), image, mask)
    draw = ImageDraw.Draw(image)
    for i in range(2):
        rounded(draw, 16, 24 + i * 130, 268, 100, 14, "#FFFFFF", off)
    return image


def gradient(off=0, noise=0.0):
    image = canvas()
    ramp = np.linspace(0, 1, 268 * S)[None, :, None]
    start, end = np.array([91, 108, 255]), np.array([6, 214, 160])
    pixels = np.repeat(start + (end - start) * ramp, 100 * S, axis=0)
    if noise:
        pixels = pixels + np.random.default_rng(0).normal(0, noise, pixels.shape)
    card = Image.fromarray(np.clip(pixels, 0, 255).astype(np.uint8))
    mask = Image.new("L", card.size, 0)
    ImageDraw.Draw(mask).rounded_rectangle([0, 0, card.width - 1, card.height - 1], radius=14 * S, fill=255)
    image.paste(card, (16 * S + off, 30 * S + off), mask)
    return image


def photo_card(off=0, resample=False):
    image = canvas()
    picture = photo(268, 160)
    if resample:
        smaller = picture.resize((picture.width * 2 // 3, picture.height * 2 // 3), Image.Resampling.BILINEAR)
        picture = smaller.resize(picture.size, Image.Resampling.BICUBIC)
    mask = Image.new("L", picture.size, 0)
    ImageDraw.Draw(mask).rounded_rectangle([0, 0, picture.width - 1, picture.height - 1], radius=14 * S, fill=255)
    image.paste(picture, (16 * S + off, 30 * S + off), mask)
    rounded(ImageDraw.Draw(image), 16, 210, 268, 60, 14, "#FFFFFF", off)
    return image


def known_failure(reason: str):
    return pytest.mark.xfail(strict=True, raises=AssertionError, reason=reason)


PATTERNS = [
    pytest.param(cards, {"off": 1}, id="cards-on-background"),
    pytest.param(
        list_dividers,
        {"off": 1},
        id="list-with-1dp-dividers",
        marks=known_failure("a 1dp line shifted by 1/3dp is diluted at 1px per dp and reads as a color change"),
    ),
    pytest.param(icon_grid, {"off": 1}, id="icon-grid-no-text"),
    pytest.param(badge_overlap, {"off": 1}, id="badge-over-avatar"),
    pytest.param(touching, {"off": 1}, id="touching-same-color-parts"),
    pytest.param(
        outlined,
        {"off": 1},
        id="outlined-cards",
        marks=known_failure("a 1dp border splits into different boxes on each side"),
    ),
    pytest.param(nested_same_color, {"off": 1}, id="nested-same-color-cards"),
    pytest.param(progress, {"off": 1}, id="progress-track-and-fill"),
    pytest.param(
        scrim_dialog,
        {"off": 1},
        id="dialog-over-dimmed-screen",
        marks=known_failure("the dialog and the dimmed cards under it are segmented with different outlines"),
    ),
    pytest.param(shadow, {"off": 1}, id="shadow-same"),
    pytest.param(
        shadow,
        {"blur": 5, "dy": 2},
        id="shadow-different-blur",
        marks=known_failure("a different shadow blur changes how many boxes the shadow splits into"),
    ),
    pytest.param(
        gradient,
        {"off": 1},
        id="gradient-card",
        marks=known_failure("a gradient has no single background color and splits into unstable boxes"),
    ),
    pytest.param(
        gradient,
        {"noise": 1.5},
        id="gradient-card-with-noise",
        marks=known_failure("a gradient has no single background color and splits into unstable boxes"),
    ),
    pytest.param(
        photo_card,
        {"off": 1},
        id="photo-card",
        marks=known_failure("a photo's dominant color shifts with a 1/3dp offset and is reported as a fill change"),
    ),
    pytest.param(
        photo_card,
        {"resample": True},
        id="photo-card-resampled",
        marks=known_failure("a photo's dominant color shifts with resampling and is reported as a fill change"),
    ),
]


def save(image: Image.Image, directory: Path) -> Capture:
    directory.mkdir(parents=True)
    path = directory / "screenshot.png"
    image.save(path)
    Capture("pattern", "synthetic", S, (W, H), path).save(directory)
    return Capture.load(directory)


@pytest.mark.parametrize(("draw", "perturbation"), PATTERNS)
def test_same_design_passes_both_ways(tmp_path, draw, perturbation):
    a = save(draw(), tmp_path / "a" / "pattern")
    b = save(draw(**perturbation), tmp_path / "b" / "pattern")
    forward, backward = compare(a, b, Tolerance()), compare(b, a, Tolerance())
    assert forward.passed and backward.passed, [f.message for f in forward.findings + backward.findings]
