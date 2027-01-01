"""Generate the launcher lockup from the bundled knight and licensed Roboto outlines."""

import hashlib
from pathlib import Path
import sys

from fontTools.pens.svgPathPen import SVGPathPen
from fontTools.pens.transformPen import TransformPen
from fontTools.ttLib import TTFont

ROOT = Path(__file__).resolve().parent.parent
SOURCES = (
    "56a45233d29f11b4dfb86d248e921939d115778f87325e7ae8cc108383d6664d",
    "61f89f8db49261c2f6106e8dccc35df7b2f7ed909020db40a3fc905e95f99334",
)


def path_for(font, code, transform):
    glyphs = font.getGlyphSet()
    name = font.getBestCmap()[code]
    pen = SVGPathPen(glyphs)
    glyphs[name].draw(TransformPen(pen, transform))
    return pen.getCommands()


def main():
    sources = [Path(arg) for arg in sys.argv[1:]]
    if len(sources) != 2:
        raise ValueError("Supply Roboto-Regular.ttf and Roboto-Bold.ttf")
    for source, digest in zip(sources, SOURCES):
        if hashlib.sha256(source.read_bytes()).hexdigest() != digest:
            raise ValueError(f"Unexpected Roboto source: {source.name}")
    regular, bold = [TTFont(source) for source in sources]
    knight = TTFont(ROOT / "app/src/main/res/font/chess_symbols.ttf")
    paths = [
        ("#1D221A", "M0 0H108V108H0Z"),
        ("#C5E99A", "M38 12H70Q79 12 79 21V53Q79 62 70 62H38Q29 62 29 53V21Q29 12 38 12Z"),
        ("#26312D", path_for(knight, 0x265E, (.045, 0, 0, -.045, 31.5, 54))),
    ]
    segments = ((bold, "midnight", "#EDF0E9"), (regular, "chess", "#ADB4AF"),
                (regular, ".", "#C5E99A"))
    widths = []
    for font, text, _ in segments:
        scale = 11 / font["head"].unitsPerEm
        widths.append(sum(font["hmtx"][font.getBestCmap()[ord(c)]][0] * scale - .3 for c in text))
    x = (108 - sum(widths)) / 2
    for font, text, color in segments:
        scale = 11 / font["head"].unitsPerEm
        for char in text:
            paths.append((color, path_for(font, ord(char), (scale, 0, 0, -scale, x, 84))))
            x += font["hmtx"][font.getBestCmap()[ord(char)]][0] * scale - .3
    xml = ('<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
           '    android:width="108dp" android:height="108dp"\n'
           '    android:viewportWidth="108" android:viewportHeight="108">\n')
    xml += "".join(f'    <path android:fillColor="{color}" android:pathData="{data}" />\n'
                   for color, data in paths)
    xml += "</vector>\n"
    (ROOT / "app/src/main/res/drawable/ic_knight.xml").write_text(xml)


if __name__ == "__main__":
    main()
