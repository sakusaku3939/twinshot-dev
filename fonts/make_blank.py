"""Make the "blank" twin of a test font: same metrics and kerning, no outlines.

Rendering a screen once with the test font and once with its blank twin
changes only the pixels of glyphs, so the difference between the two images
is exactly where text is drawn. Layout is identical because advance widths,
line metrics and kerning are kept.

    uv run --with fonttools python fonts/make_blank.py fonts/NotoSans-*.ttf

Writes NotoSansBlank-*.ttf next to each input. The OFL allows modified
versions under a different name, which this sets.
"""

import sys
from pathlib import Path

from fontTools.pens.ttGlyphPen import TTGlyphPen
from fontTools.ttLib import TTFont

SUFFIX = "Blank"


def blank(path: Path) -> Path:
    font = TTFont(path)
    font.recalcBBoxes = False  # keep the original font bounding box
    empty = TTGlyphPen(None).glyph()
    glyf = font["glyf"]
    for name in glyf.keys():
        glyf[name] = empty
    for table in ("fpgm", "prep", "cvt "):
        if table in font:
            del font[table]
    names = font["name"]
    for record in names.names:
        text = record.toUnicode()
        if record.nameID in (1, 3, 4, 16, 18, 21):
            record.string = text.replace("Noto Sans", f"Noto Sans {SUFFIX}")
        elif record.nameID == 6:
            record.string = text.replace("NotoSans", f"NotoSans{SUFFIX}")
    out = path.with_name(path.name.replace("NotoSans", f"NotoSans{SUFFIX}"))
    font.save(out)
    return out


if __name__ == "__main__":
    for argument in sys.argv[1:]:
        print(blank(Path(argument)))
