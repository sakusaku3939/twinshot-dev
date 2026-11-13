"""Synthetic screens for tests.

A screen is drawn at 3x from a small spec so that a test can vary one aspect
(font, color, position, native control look) and check what twinshot reports.
"""

from __future__ import annotations

from dataclasses import dataclass, field, replace
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

from twinshot.model import Capture, Node, Rect

SCALE = 3
SIZE = (200, 320)


@dataclass
class Screen:
    platform: str = "android"
    background: str = "#FFFFFF"
    status_bar: str = "#000000"
    card_color: str = "#1A73E8"
    card: tuple[int, int, int, int] = (16, 40, 168, 80)
    title: str = "Hello"
    title_color: str = "#202124"
    title_font_size: int = 18
    title_at: tuple[int, int] = (16, 140)
    icon_color: str = "#E8710A"
    icon: tuple[int, int, int, int] = (16, 190, 40, 40)
    switch_style: str = "material"
    switch_at: tuple[int, int] = (140, 196)
    extra_nodes: list[Node] = field(default_factory=list)
    with_icon: bool = True

    def but(self, **changes) -> Screen:
        return replace(self, **changes)


def _px(values):
    return [v * SCALE for v in values]


def render(screen: Screen, out_dir: Path) -> Capture:
    out_dir.mkdir(parents=True, exist_ok=True)
    width, height = SIZE[0] * SCALE, SIZE[1] * SCALE
    image = Image.new("RGB", (width, height), screen.background)
    draw = ImageDraw.Draw(image)
    draw.rectangle(_px([0, 0, SIZE[0], 24]), fill=screen.status_bar)

    x, y, w, h = screen.card
    draw.rounded_rectangle(_px([x, y, x + w, y + h]), radius=12 * SCALE, fill=screen.card_color)

    font = ImageFont.load_default(size=screen.title_font_size * SCALE)
    tx, ty = screen.title_at
    left, top, right, bottom = draw.textbbox((tx * SCALE, ty * SCALE), screen.title, font=font)
    draw.text((tx * SCALE, ty * SCALE), screen.title, fill=screen.title_color, font=font)
    title_frame = Rect(left / SCALE, top / SCALE, (right - left) / SCALE, (bottom - top) / SCALE)

    children = [
        Node("container", Rect(*screen.card), id="card"),
        Node("text", title_frame, id="title", text=screen.title),
    ]
    if screen.with_icon:
        ix, iy, iw, ih = screen.icon
        draw.ellipse(_px([ix, iy, ix + iw, iy + ih]), fill=screen.icon_color)
        children.append(Node("image", Rect(*screen.icon), id="icon"))

    sx, sy = screen.switch_at
    if screen.switch_style == "material":
        draw.rounded_rectangle(_px([sx, sy, sx + 44, sy + 24]), radius=12 * SCALE, fill="#1A73E8")
        draw.ellipse(_px([sx + 22, sy + 2, sx + 42, sy + 22]), fill="#FFFFFF")
    else:
        draw.rounded_rectangle(_px([sx, sy, sx + 44, sy + 24]), radius=12 * SCALE, fill="#34C759")
        draw.ellipse(_px([sx + 21, sy + 1, sx + 43, sy + 23]), fill="#F2F2F2")
    children.append(Node("switch", Rect(sx, sy, 44, 24), id="toggle"))
    children.extend(screen.extra_nodes)

    path = out_dir / "screenshot.png"
    image.save(path)
    capture = Capture(
        platform=screen.platform,
        scale=SCALE,
        size=SIZE,
        screenshot=path,
        root=Node("container", Rect(0, 0, *SIZE), children=children),
        system_rects=[Rect(0, 0, SIZE[0], 24)],
    )
    capture.save(out_dir)
    return Capture.load(out_dir)
