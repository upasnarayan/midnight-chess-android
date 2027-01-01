"""Generate the launcher icon from the game's bundled monochrome knight."""

from pathlib import Path

from fontTools.pens.svgPathPen import SVGPathPen
from fontTools.pens.transformPen import TransformPen
from fontTools.ttLib import TTFont

ROOT = Path(__file__).resolve().parent.parent


def path_for(font, code, transform):
    glyphs = font.getGlyphSet()
    name = font.getBestCmap()[code]
    pen = SVGPathPen(glyphs)
    glyphs[name].draw(TransformPen(pen, transform))
    return pen.getCommands()


def main():
    knight = TTFont(ROOT / "app/src/main/res/font/chess_symbols.ttf")
    paths = [
        ("#C5E99A", "M0 0H108V108H0Z"),
        ("#26312D", path_for(knight, 0x265E, (.0860625, 0, 0, -.0860625, 10.96875, 91.125))),
    ]
    xml = ('<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
           '    android:width="108dp" android:height="108dp"\n'
           '    android:viewportWidth="108" android:viewportHeight="108">\n')
    xml += "".join(f'    <path android:fillColor="{color}" android:pathData="{data}" />\n'
                   for color, data in paths)
    xml += "</vector>\n"
    (ROOT / "app/src/main/res/drawable/ic_knight.xml").write_text(xml)


if __name__ == "__main__":
    main()
