"""Builds the bundled font subsets (shared/src/main/res/font) from the full fonts: Klee One for kana, Noto Serif JP for
text. Each keeps Latin with the accents of the app's languages and of rōmaji, the punctuation the texts use, and both
kana scripts, so the same fonts serve every app. Noto Serif JP then gets ő/ű from tools/add_glyphs.py.

Usage: py tools/subset_fonts.py <source dir> [<out dir>]
  The source dir holds the fonts as published on Google Fonts (https://github.com/google/fonts, ofl/kleeone and
  ofl/notoserifjp): KleeOne-Regular.ttf, KleeOne-SemiBold.ttf (1.100) and NotoSerifJP[wght].ttf (2.003).
Needs fontTools (py -m pip install fonttools). A new character in a translation goes into RANGES, then re-run this."""
import os
import subprocess
import sys

from fontTools import subset
from fontTools.ttLib import TTFont
from fontTools.varLib import instancer

RANGES = [
    (0x20, 0x7E), (0xA0, 0xFF),  # ASCII, Latin-1 (German, Hungarian á é í ó ö ú ü)
    (0x101, 0x101), (0x113, 0x113), (0x12B, 0x12B), (0x14D, 0x14D), (0x16B, 0x16B),  # rōmaji macrons ā ē ī ō ū
    (0x2013, 0x2014), (0x2018, 0x201A), (0x201C, 0x201E), (0x2026, 0x2026),  # dashes, quotes, ellipsis
    (0x2192, 0x2192), (0x2260, 0x2260), (0x25CB, 0x25CB),  # → ≠ ○
    (0x3000, 0x303F),  # CJK punctuation
    (0x3041, 0x309F),  # hiragana
    (0x30A0, 0x30FF),  # katakana, ー
]


def unicodes():
    return [c for start, end in RANGES for c in range(start, end + 1)]


def write_subset(font, out):
    options = subset.Options()
    # Horizontal text only: composition, ligatures, local forms and kerning (no vertical or width variants).
    options.layout_features = ["ccmp", "liga", "locl", "kern"]
    options.hinting = False
    sub = subset.Subsetter(options)
    sub.populate(unicodes=unicodes())
    sub.subset(font)
    font.save(out)
    print(out, len(font.getGlyphOrder()), "glyphs")


def main():
    src = sys.argv[1]
    out = sys.argv[2] if len(sys.argv) > 2 else os.path.join("shared", "src", "main", "res", "font")
    for weight, name in (("Regular", "regular"), ("SemiBold", "semibold")):
        write_subset(TTFont(os.path.join(src, f"KleeOne-{weight}.ttf")), os.path.join(out, f"klee_one_{name}.ttf"))
    for wght, name in ((400, "regular"), (600, "semibold")):
        font = instancer.instantiateVariableFont(TTFont(os.path.join(src, "NotoSerifJP[wght].ttf")), {"wght": wght})
        font["OS/2"].usWeightClass = wght
        path = os.path.join(out, f"noto_serif_jp_{name}.ttf")
        write_subset(font, path)
        subprocess.run([sys.executable, os.path.join(os.path.dirname(__file__), "add_glyphs.py"), path, path], check=True)


if __name__ == "__main__":
    main()
