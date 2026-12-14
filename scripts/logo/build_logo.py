#!/usr/bin/env python3
"""Build the full PDFReader logo (open book + PDF / READER) with the lettering as paths.

Source design: design/pdfcraft-libre/13-logo-propio.html, symbol "b-full" (viewBox 0 0 450 156).
The lettering is set in Montserrat (SIL Open Font License 1.1) and converted to outlines,
so no font file ships with the app.

Usage:
    uv run --with fonttools scripts/logo/build_logo.py /path/to/Montserrat[wght].ttf

Montserrat[wght].ttf: https://github.com/google/fonts/tree/main/ofl/montserrat

Outputs (overwritten):
    docs/assets/logo-full.svg                                   black, for docs and store graphics
    docs/assets/logo-full-dark.svg                              light ink, for GitHub dark mode
    docs/play-store/graphics/feature-graphic.svg                1024x500 store feature graphic
    android/app/src/main/res/drawable/logo_full.xml             full lockup, ink = @color/logo_ink
    android/app/src/main/res/drawable/logo_wordmark.xml         PDF / READER only (splash branding, 200x80 dp)
    android/app/src/main/res/drawable/logo_mark.xml             open-book mark only (Home title), ink = @color/logo_ink
"""
import re
import sys
from pathlib import Path

from fontTools.pens.svgPathPen import SVGPathPen
from fontTools.pens.transformPen import TransformPen
from fontTools.ttLib import TTFont
from fontTools.varLib.instancer import instantiateVariableFont

ROOT = Path(__file__).resolve().parents[2]

# Book mark, copied from symbol b-full (strokes, butt caps, miter joins).
BOOK_FRAME = ["M92 26L14 12V70", "M14 88V130L92 144", "M108 26L186 12V130L156 135.4", "M138 138.6L108 144"]
BOOK_LINES = "M34 52L76 59M34 78L76 85M126 59L166 52M126 85L166 78M126 111L150 107"

# Lettering, as in symbol b-full: text-anchor middle at x=327, textLength 186 (lengthAdjust spacing).
CENTER_X = 327.0
TEXT_LENGTH = 186.0
LINES = [
    # (baseline y, font size, [(text, weight)])
    (96.0, 80.0, [("PD", 500), ("F", 800)]),
    (126.0, 18.0, [("READER", 400)]),
]


def instance(font_path: str, weight: int) -> TTFont:
    return instantiateVariableFont(TTFont(font_path), {"wght": weight}, inplace=False)


def line_path(fonts: dict, baseline: float, size: float, runs: list) -> str:
    """Lay out one line: natural advances, extra space spread over the gaps so the line spans TEXT_LENGTH."""
    glyphs = []  # (font, glyph name, advance in px)
    for text, weight in runs:
        font = fonts[weight]
        scale = size / font["head"].unitsPerEm
        cmap = font.getBestCmap()
        for ch in text:
            name = cmap[ord(ch)]
            glyphs.append((font, name, font["hmtx"][name][0] * scale, scale))
    natural = sum(g[2] for g in glyphs)
    gap = (TEXT_LENGTH - natural) / (len(glyphs) - 1)
    x = CENTER_X - TEXT_LENGTH / 2
    parts = []
    for font, name, advance, scale in glyphs:
        pen = SVGPathPen(font.getGlyphSet())
        font.getGlyphSet()[name].draw(TransformPen(pen, (scale, 0, 0, -scale, x, baseline)))
        parts.append(pen.getCommands())
        x += advance + gap
    return "".join(parts)


def fmt(path: str) -> str:
    """Round coordinates to 2 decimals to keep the files small."""
    return re.sub(r"-?\d+(?:\.\d+)?(?:e-?\d+)?", lambda m: "%g" % round(float(m.group()), 2), path)


def main() -> None:
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    weights = {w for _, _, runs in LINES for _, w in runs}
    fonts = {w: instance(sys.argv[1], w) for w in weights}
    letters = [fmt(line_path(fonts, b, s, r)) for b, s, r in LINES]

    svg = [
        '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 450 156" width="450" height="156">',
        '<!-- PDFReader full logo. Lettering: Montserrat (OFL) converted to paths by scripts/logo/build_logo.py. -->',
        '<g fill="none" stroke="#000" stroke-width="12" stroke-linejoin="miter" stroke-linecap="butt">',
        *[f'<path d="{d}"/>' for d in BOOK_FRAME],
        "</g>",
        f'<path d="{BOOK_LINES}" stroke="#000" stroke-width="9"/>',
        *[f'<path d="{d}" fill="#000"/>' for d in letters],
        "</svg>",
    ]
    (ROOT / "docs/assets/logo-full.svg").write_text("\n".join(svg) + "\n")
    # Light ink for GitHub's dark mode (README <picture>), Arena dark text colour.
    (ROOT / "docs/assets/logo-full-dark.svg").write_text("\n".join(svg).replace("#000", "#EDE7E0") + "\n")

    # Play Store feature graphic (1024x500): lockup centred, tagline below. Render the PNG with
    # rsvg-convert and Montserrat available to fontconfig (see docs/DEVELOPMENT.md, "Logo").
    lockup = "\n".join(svg[2:-1])
    feature = [
        '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 1024 500" width="1024" height="500">',
        '<rect width="1024" height="500" fill="#F8F6F3"/>',
        f'<g transform="translate(152 60) scale(1.6)">\n{lockup}\n</g>',
        '<text x="512" y="382" text-anchor="middle" font-family="Montserrat, Inter, DejaVu Sans, sans-serif" '
        'font-weight="500" font-size="36" fill="#3a3a3a">Read, edit and organize PDFs</text>',
        '<text x="512" y="432" text-anchor="middle" font-family="Montserrat, Inter, DejaVu Sans, sans-serif" '
        'font-size="28" fill="#6b6b6b">No ads · works offline</text>',
        "</svg>",
    ]
    (ROOT / "docs/play-store/graphics/feature-graphic.svg").write_text("\n".join(feature) + "\n")

    def vector(width_dp, height_dp, viewport, items):
        x, y, w, h = viewport
        head = (
            '<?xml version="1.0" encoding="utf-8"?>\n'
            "<!-- Generated by scripts/logo/build_logo.py: do not edit by hand. -->\n"
            '<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
            '    xmlns:tools="http://schemas.android.com/tools" tools:ignore="VectorPath"\n'
            f'    android:width="{width_dp}dp" android:height="{height_dp}dp"\n'
            f'    android:viewportWidth="{w:g}" android:viewportHeight="{h:g}">\n'
            f'    <group android:translateX="{-x:g}" android:translateY="{-y:g}">\n'
        )
        return head + "".join(items) + "    </group>\n</vector>\n"

    def stroke(d, width):
        return (
            f'        <path android:pathData="{d}" android:strokeColor="@color/logo_ink"\n'
            f'            android:strokeWidth="{width}" android:strokeLineCap="butt" android:strokeLineJoin="miter" />\n'
        )

    def fill(d):
        return f'        <path android:pathData="{d}" android:fillColor="@color/logo_ink" />\n'

    drawable = ROOT / "android/app/src/main/res/drawable"
    book = [stroke(d, 12) for d in BOOK_FRAME] + [stroke(BOOK_LINES, 9)]
    (drawable / "logo_full.xml").write_text(vector(225, 78, (0, 0, 450, 156), book + [fill(d) for d in letters]))
    # Splash branding image: Android 12+ shows it at 200x80 dp; the lettering is centred in a 2.5:1 box.
    (drawable / "logo_wordmark.xml").write_text(vector(200, 80, (CENTER_X - 125, 32, 250, 100), [fill(d) for d in letters]))
    # Book mark alone (Home title): viewport x 8..192, y 6..150 keeps the 12-wide strokes unclipped.
    (drawable / "logo_mark.xml").write_text(vector(46, 36, (8, 6, 184, 144), book))
    print("wrote docs/assets/logo-full{,-dark}.svg, feature-graphic.svg, drawable/logo_full.xml, logo_wordmark.xml, logo_mark.xml")


if __name__ == "__main__":
    main()
