"""Screenshot loading and perceptual color math."""

from __future__ import annotations

import io
from pathlib import Path

import numpy as np
from PIL import Image, ImageCms


def load_screenshot(path: Path, size: tuple[float, float]) -> tuple[np.ndarray, np.ndarray]:
    """Load a screenshot in sRGB at full and at logical resolution.

    Comparing at logical resolution (1px per dp/pt) averages out sub-pixel
    anti-aliasing differences between Skia and Core Graphics, and makes every
    tolerance a dp/pt value. Text colors are measured on the full-resolution
    image, where glyph strokes still contain solid pixels.

    Returns ``(full_rgb, logical_lab)``: a uint8 RGB array at screenshot
    resolution and a float CIELAB array of shape (H, W, 3) at logical size.
    """
    image = Image.open(path)
    icc = image.info.get("icc_profile")
    image = image.convert("RGB")
    if icc:
        source = ImageCms.ImageCmsProfile(io.BytesIO(icc))
        target = ImageCms.createProfile("sRGB")
        image = ImageCms.profileToProfile(image, source, target, outputMode="RGB")
    width, height = round(size[0]), round(size[1])
    logical = image.resize((width, height), Image.Resampling.BOX)
    return np.asarray(image, dtype=np.uint8), rgb8_to_lab(np.asarray(logical, dtype=np.uint8))


def rgb8_to_lab(rgb: np.ndarray) -> np.ndarray:
    """CIELAB of 8-bit sRGB. Each distinct color is converted once: rendered
    screens have few colors, and this is the costliest step otherwise."""
    flat = rgb.reshape(-1, 3).astype(np.uint32)
    packed = (flat[:, 0] << 16) | (flat[:, 1] << 8) | flat[:, 2]
    colors, index = np.unique(packed, return_inverse=True)
    channels = np.stack([(colors >> 16) & 255, (colors >> 8) & 255, colors & 255], axis=1)
    lab = srgb_to_lab(channels.astype(np.float64) / 255.0)
    return lab[index.reshape(-1)].reshape(*rgb.shape[:-1], 3)


def srgb_to_lab(rgb: np.ndarray) -> np.ndarray:
    linear = np.where(rgb <= 0.04045, rgb / 12.92, ((rgb + 0.055) / 1.055) ** 2.4)
    matrix = np.array(
        [
            [0.4124564, 0.3575761, 0.1804375],
            [0.2126729, 0.7151522, 0.0721750],
            [0.0193339, 0.1191920, 0.9503041],
        ]
    )
    xyz = linear @ matrix.T
    xyz /= np.array([0.95047, 1.0, 1.08883])
    f = np.where(xyz > (6 / 29) ** 3, np.cbrt(xyz), xyz / (3 * (6 / 29) ** 2) + 4 / 29)
    lab = np.empty_like(f)
    lab[..., 0] = 116 * f[..., 1] - 16
    lab[..., 1] = 500 * (f[..., 0] - f[..., 1])
    lab[..., 2] = 200 * (f[..., 1] - f[..., 2])
    return lab


def lab_to_hex(lab: np.ndarray) -> str:
    """Convert one CIELAB color back to an sRGB hex string for reports."""
    l, a, b = (float(v) for v in lab)
    fy = (l + 16) / 116
    fx = fy + a / 500
    fz = fy - b / 200

    def finv(t: float) -> float:
        return t**3 if t > 6 / 29 else 3 * (6 / 29) ** 2 * (t - 4 / 29)

    xyz = np.array([finv(fx) * 0.95047, finv(fy), finv(fz) * 1.08883])
    matrix = np.array(
        [
            [3.2404542, -1.5371385, -0.4985314],
            [-0.9692660, 1.8760108, 0.0415560],
            [0.0556434, -0.2040259, 1.0572252],
        ]
    )
    linear = np.clip(matrix @ xyz, 0, 1)
    rgb = np.where(linear <= 0.0031308, linear * 12.92, 1.055 * linear ** (1 / 2.4) - 0.055)
    r, g, b2 = (round(float(c) * 255) for c in rgb)
    return f"#{r:02X}{g:02X}{b2:02X}"


def delta_e(a: np.ndarray, b: np.ndarray) -> np.ndarray:
    """CIE76 color difference."""
    return np.sqrt(((a - b) ** 2).sum(axis=-1))
