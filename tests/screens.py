"""Synthetic screens for tests.

A screen is drawn at 3x from a small spec so that a test can vary one aspect
(color, position, corner, text, native control look) and check what twinshot
reports. Both sides use the same font, as the recommended setup does.
"""

from __future__ import annotations

from dataclasses import dataclass, field, replace
from pathlib import Path
from typing import Callable

from PIL import Image, ImageDraw, ImageFont

from twinshot.model import Capture, Element, Rect

SCALE = 3
SIZE = (200, 320)


@dataclass
class Screen:
    platform: str = "android"
    size: tuple[int, int] = SIZE
    background: str = "#F4F5FA"
    card_color: str = "#1A73E8"
    card: tuple[int, int, int, int] = (16, 16, 168, 80)
    card_radius: int = 12
    title: str = "Hello"
    title_color: str = "#202124"
    title_size: int = 18
    title_at: tuple[int, int] = (16, 110)
    icon_color: str = "#E8710A"
    icon: tuple[int, int, int, int] | None = (16, 160, 40, 40)
    switch_style: str = "material"
    switch_at: tuple[int, int] = (140, 168)
    button_label: str | None = None
    """When set, the card is a button with this title drawn on it."""
    text_as_mask: bool = False
    """Report text as a glyph mask (like the iOS capture) instead of element frames."""
    shift: tuple[int, int] = (0, 0)
    """Moves all content."""
    extra: list[Callable[[ImageDraw.ImageDraw], None]] = field(default_factory=list)

    def but(self, **changes) -> Screen:
        return replace(self, **changes)


def px(values) -> list[int]:
    return [v * SCALE for v in values]


def render(screen: Screen, out_dir: Path) -> Capture:
    out_dir.mkdir(parents=True, exist_ok=True)
    sx, sy = screen.shift
    image = Image.new("RGB", (screen.size[0] * SCALE, screen.size[1] * SCALE), screen.background)
    draw = ImageDraw.Draw(image)
    elements: list[Element] = []
    glyphs = Image.new("L", image.size, 0)
    glyph_draw = ImageDraw.Draw(glyphs)

    def text(position, string, fill, font, anchor=None):
        draw.text(position, string, fill=fill, font=font, anchor=anchor)
        glyph_draw.text(position, string, fill=255, font=font, anchor=anchor)
        left, top, right, bottom = draw.textbbox(position, string, font=font, anchor=anchor)
        if not screen.text_as_mask:
            elements.append(Element("text", Rect(left / SCALE, top / SCALE, (right - left) / SCALE, (bottom - top) / SCALE), string))

    x, y, w, h = screen.card
    x, y = x + sx, y + sy
    draw.rounded_rectangle(px([x, y, x + w, y + h]), radius=screen.card_radius * SCALE, fill=screen.card_color)
    if screen.button_label:
        font = ImageFont.load_default(size=14 * SCALE)
        text(((x + w / 2) * SCALE, (y + h / 2) * SCALE), screen.button_label, "#FFFFFF", font, anchor="mm")

    font = ImageFont.load_default(size=screen.title_size * SCALE)
    tx, ty = screen.title_at[0] + sx, screen.title_at[1] + sy
    if screen.title:
        text((tx * SCALE, ty * SCALE), screen.title, screen.title_color, font)

    if screen.icon:
        ix, iy, iw, ih = screen.icon
        ix, iy = ix + sx, iy + sy
        draw.ellipse(px([ix, iy, ix + iw, iy + ih]), fill=screen.icon_color)

    wx, wy = screen.switch_at[0] + sx, screen.switch_at[1] + sy
    if screen.switch_style == "material":
        draw.rounded_rectangle(px([wx, wy, wx + 44, wy + 24]), radius=12 * SCALE, fill="#1A73E8")
        draw.ellipse(px([wx + 22, wy + 2, wx + 42, wy + 22]), fill="#FFFFFF")
        elements.append(Element("switch", Rect(wx, wy, 44, 24)))
    else:
        draw.rounded_rectangle(px([wx - 4, wy - 2, wx + 47, wy + 27]), radius=14 * SCALE, fill="#34C759")
        draw.ellipse(px([wx + 19, wy, wx + 46, wy + 26]), fill="#F2F2F2")
        elements.append(Element("switch", Rect(wx - 5, wy - 3, 53, 31)))

    for paint in screen.extra:
        paint(draw)

    path = out_dir / "screenshot.png"
    image.save(path)
    mask = None
    if screen.text_as_mask:
        mask = out_dir / "text-mask.png"
        glyphs.save(mask)
    capture = Capture(out_dir.name, screen.platform, SCALE, screen.size, path, elements, mask)
    capture.save(out_dir)
    return Capture.load(out_dir)
