"""Reproduce the six-glyph monochrome font used by the Android renderer."""

import hashlib
from pathlib import Path
import sys

from fontTools import subset
from fontTools.ttLib import TTFont

SOURCE_SHA256 = "630846d528dbe4c4981370a4d0a9475a1fd1491a129bb411f8e157cdb5de13c6"
ROOT = Path(__file__).resolve().parent.parent


def main():
    source = Path(sys.argv[1])
    if hashlib.sha256(source.read_bytes()).hexdigest() != SOURCE_SHA256:
        raise ValueError("Unexpected Noto Sans Symbols 2 source font")
    font = TTFont(source)
    codes = set(range(0x265A, 0x2660))
    if not codes.issubset(font.getBestCmap()):
        raise ValueError("Source font is missing chess glyphs")
    if set(font.keys()) & {"COLR", "CPAL", "CBDT", "CBLC", "sbix", "SVG "}:
        raise ValueError("Chess font must be monochrome")
    options = subset.Options()
    options.name_IDs = [0, 1, 2, 3, 4, 5, 6, 13, 14]
    options.name_legacy = True
    options.name_languages = ["*"]
    subsetter = subset.Subsetter(options=options)
    subsetter.populate(unicodes=codes)
    subsetter.subset(font)
    for record in font["name"].names:
        names = {
            1: "Midnight Chess Symbols",
            3: "MidnightChessSymbols-Regular",
            4: "Midnight Chess Symbols Regular",
            6: "MidnightChessSymbols-Regular",
        }
        if record.nameID in names:
            record.string = names[record.nameID].encode(record.getEncoding())
    output = ROOT / "app/src/main/res/font/chess_symbols.ttf"
    output.parent.mkdir(parents=True, exist_ok=True)
    font.save(output)
    check = TTFont(output)
    if set(check.getBestCmap()) != codes:
        raise ValueError("Subset must contain exactly the six chess glyphs")
    print(f"{output.relative_to(ROOT)}: {output.stat().st_size} bytes")


if __name__ == "__main__":
    main()
