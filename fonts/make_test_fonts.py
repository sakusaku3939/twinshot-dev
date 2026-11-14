"""Make the test fonts: the source font with whole-pixel line metrics, and its blank twin.

    uv run --with fonttools python fonts/make_test_fonts.py fonts/source/NotoSans-*.ttf
    uv run --with fonttools python fonts/make_test_fonts.py --japanese

For each input this writes, next to this script:

``NotoSansTwinshot-<Style>.ttf``
    The source font with its line metrics replaced. One line is 7999/6000 em
    tall, so at 3x every whole font size gives a line a hair under a whole
    number of pixels (13pt: 51.99px). Android rounds each line to whole
    pixels and iOS rounds the sum of a paragraph up; with whole-pixel lines
    both get the same height, so stacked paragraphs do not drift apart.
    Exactly whole lines do not work: iOS's sum lands a rounding error above
    the whole pixel and rounds up one pixel too many.

``NotoSansTwinshotBlank-<Style>.ttf``
    The same font without outlines. Rendering a screen once with each and
    taking the difference gives exactly the glyph pixels.

``--japanese`` downloads Noto Sans JP and writes ``NotoSansTwinshotJP-*`` the
same way (about 6MB per weight, not committed).

The OFL allows modified versions under a different name, which this sets.
"""

import argparse
import io
import urllib.request
from pathlib import Path

from fontTools.pens.ttGlyphPen import TTGlyphPen
from fontTools.ttLib import TTFont
from fontTools.ttLib.scaleUpem import scale_upem
from fontTools.varLib.instancer import instantiateVariableFont

HERE = Path(__file__).parent
UNITS = 6000
ASCENT, DESCENT = 6000, 1999
JAPANESE_URL = "https://github.com/google/fonts/raw/main/ofl/notosansjp/NotoSansJP%5Bwght%5D.ttf"
STYLES = {"Regular": 400, "SemiBold": 600, "Bold": 700}


def rename(font: TTFont, family: str, style: str) -> None:
    postscript = family.replace(" ", "") + "-" + style
    for record in font["name"].names:
        if record.nameID in (1, 16):
            record.string = family
        elif record.nameID in (2, 17):
            record.string = style
        elif record.nameID in (3, 4):
            record.string = f"{family} {style}"
        elif record.nameID == 6:
            record.string = postscript


HINTING_TABLES = ("fpgm", "prep", "cvt ", "hdmx", "LTSH", "VDMX")


def unhint(font: TTFont) -> None:
    """Drop TrueType hinting: its programs are written for the original
    units per em and draw garbage once the font is rescaled."""
    for table in HINTING_TABLES:
        if table in font:
            del font[table]
    if "glyf" in font:
        for name in font["glyf"].keys():
            font["glyf"][name].removeHinting()


def whole_pixel_lines(font: TTFont) -> None:
    unhint(font)
    scale_upem(font, UNITS)
    hhea, os2 = font["hhea"], font["OS/2"]
    hhea.ascent, hhea.descent, hhea.lineGap = ASCENT, -DESCENT, 0
    os2.sTypoAscender, os2.sTypoDescender, os2.sTypoLineGap = ASCENT, -DESCENT, 0
    os2.usWinAscent, os2.usWinDescent = ASCENT, DESCENT


def blank(font: TTFont) -> None:
    font.recalcBBoxes = False  # keep the font bounding box of the drawn twin
    empty = TTGlyphPen(None).glyph()
    for name in font["glyf"].keys():
        font["glyf"][name] = empty


def write(source: TTFont, family: str, style: str) -> None:
    whole_pixel_lines(source)
    rename(source, family, style)
    path = HERE / f"{family.replace(' ', '')}-{style}.ttf"
    source.save(path)
    print(path)
    twin = TTFont(path)
    blank(twin)
    blank_family = family + " Blank" if "JP" not in family else family.replace(" JP", " Blank JP")
    rename(twin, blank_family, style)
    path = HERE / f"{blank_family.replace(' ', '')}-{style}.ttf"
    twin.save(path)
    print(path)


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    parser.add_argument("sources", nargs="*", type=Path, help="static TTFs named <Family>-<Style>.ttf")
    parser.add_argument("--japanese", action="store_true", help="download and convert Noto Sans JP")
    args = parser.parse_args()
    for source in args.sources:
        style = source.stem.split("-")[-1]
        write(TTFont(source), "Noto Sans Twinshot", style)
    if args.japanese:
        data = urllib.request.urlopen(JAPANESE_URL).read()
        for style, weight in STYLES.items():
            instance = instantiateVariableFont(TTFont(io.BytesIO(data)), {"wght": weight}, updateFontNames=True)
            write(instance, "Noto Sans Twinshot JP", style)


if __name__ == "__main__":
    main()
