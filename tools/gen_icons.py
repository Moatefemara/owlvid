#!/usr/bin/env python3
"""Draws the OWLVID owl (launcher icons + SVG logo) from one geometry.

Geometry is in a 100x100 unit box. The same shapes are drawn in the app by
OwlView.java, so the icon and the in-app owl match.
Usage: python3 tools/gen_icons.py   (run from the project root)
"""
import os
from PIL import Image, ImageDraw

BG = (18, 19, 21, 255)        # أسود فحمي
BODY = (85, 90, 98, 255)      # رصاصي
WING = (62, 66, 72, 255)      # رصاصي غامق
FACE = (110, 115, 123, 255)   # رمادي
EYE = (233, 235, 238, 255)    # فضي فاتح
PUPIL = (14, 15, 17, 255)
BEAK = (154, 160, 166, 255)   # رمادي فاتح

RES = os.path.join(os.path.dirname(__file__), "..", "app", "src", "main", "res")
DESIGN = os.path.join(os.path.dirname(__file__), "..", "design")


def draw_owl(d, ox, oy, s, mono=False):
    """Draw the owl. (ox, oy) is the top-left of the 100-unit box, s = px per unit."""
    def P(x, y):
        return (ox + x * s, oy + y * s)

    def circle(cx, cy, r, fill):
        d.ellipse([P(cx - r, cy - r), P(cx + r, cy + r)], fill=fill)

    def col(c):
        return (255, 255, 255, 255) if mono else c

    def hole(c):
        return (0, 0, 0, 0) if mono else c

    # ear tufts
    d.polygon([P(22, 34), P(27, 10), P(42, 26)], fill=col(BODY))
    d.polygon([P(78, 34), P(73, 10), P(58, 26)], fill=col(BODY))
    # wings (behind the body)
    if not mono:
        d.ellipse([P(12, 48), P(34, 88)], fill=WING)
        d.ellipse([P(66, 48), P(88, 88)], fill=WING)
    # body
    d.ellipse([P(18, 20), P(82, 94)], fill=col(BODY))
    # face discs
    circle(37, 46, 17, hole(FACE))
    circle(63, 46, 17, hole(FACE))
    # eyes
    circle(37, 46, 11.5, col(EYE))
    circle(63, 46, 11.5, col(EYE))
    circle(38, 47, 6.2, hole(PUPIL))
    circle(62, 47, 6.2, hole(PUPIL))
    if not mono:
        circle(40.3, 44.2, 2.1, EYE)
        circle(64.3, 44.2, 2.1, EYE)
    # beak
    d.polygon([P(45, 58), P(55, 58), P(50, 67)], fill=col(BEAK))
    # play mark on the chest
    d.polygon([P(44, 71), P(44, 86), P(57.5, 78.5)], fill=hole(BEAK) if mono else BEAK)


def render(size, kind):
    ss = 4
    S = size * ss
    img = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    if kind == "legacy":
        r = S * 0.18
        d.rounded_rectangle([S * 0.06, S * 0.06, S * 0.94, S * 0.94], radius=r, fill=BG)
        draw_owl(d, S * 0.17, S * 0.15, S * 0.66 / 100)
    elif kind == "round":
        d.ellipse([S * 0.04, S * 0.04, S * 0.96, S * 0.96], fill=BG)
        draw_owl(d, S * 0.19, S * 0.17, S * 0.62 / 100)
    elif kind in ("foreground", "monochrome"):
        # 108dp canvas, keep the owl inside the central 66dp safe zone
        unit = S * 0.60 / 100
        draw_owl(d, S * 0.20, S * 0.185, unit, mono=(kind == "monochrome"))
    elif kind == "store":
        d.rectangle([0, 0, S, S], fill=BG)
        draw_owl(d, S * 0.15, S * 0.13, S * 0.70 / 100)
    return img.resize((size, size), Image.LANCZOS)


DENSITIES = {"mdpi": 1.0, "hdpi": 1.5, "xhdpi": 2.0, "xxhdpi": 3.0, "xxxhdpi": 4.0}


def main():
    for name, f in DENSITIES.items():
        out = os.path.join(RES, "mipmap-" + name)
        os.makedirs(out, exist_ok=True)
        render(int(48 * f), "legacy").save(os.path.join(out, "ic_launcher.png"), optimize=True)
        render(int(48 * f), "round").save(os.path.join(out, "ic_launcher_round.png"), optimize=True)
        render(int(108 * f), "foreground").save(os.path.join(out, "ic_launcher_foreground.png"), optimize=True)
        render(int(108 * f), "monochrome").save(os.path.join(out, "ic_launcher_monochrome.png"), optimize=True)
    os.makedirs(DESIGN, exist_ok=True)
    render(512, "store").save(os.path.join(DESIGN, "owlvid_icon_512.png"), optimize=True)
    with open(os.path.join(DESIGN, "owlvid_logo.svg"), "w") as fh:
        fh.write(SVG)


SVG = """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 100 100" width="512" height="512">
  <rect width="100" height="100" rx="18" fill="#121315"/>
  <g transform="translate(15 13) scale(0.7)">
    <polygon points="22,34 27,10 42,26" fill="#555A62"/>
    <polygon points="78,34 73,10 58,26" fill="#555A62"/>
    <ellipse cx="23" cy="68" rx="11" ry="20" fill="#3E4248"/>
    <ellipse cx="77" cy="68" rx="11" ry="20" fill="#3E4248"/>
    <ellipse cx="50" cy="57" rx="32" ry="37" fill="#555A62"/>
    <circle cx="37" cy="46" r="17" fill="#6E737B"/>
    <circle cx="63" cy="46" r="17" fill="#6E737B"/>
    <circle cx="37" cy="46" r="11.5" fill="#E9EBEE"/>
    <circle cx="63" cy="46" r="11.5" fill="#E9EBEE"/>
    <circle cx="38" cy="47" r="6.2" fill="#0E0F11"/>
    <circle cx="62" cy="47" r="6.2" fill="#0E0F11"/>
    <circle cx="40.3" cy="44.2" r="2.1" fill="#E9EBEE"/>
    <circle cx="64.3" cy="44.2" r="2.1" fill="#E9EBEE"/>
    <polygon points="45,58 55,58 50,67" fill="#9AA0A6"/>
    <polygon points="44,71 44,86 57.5,78.5" fill="#9AA0A6"/>
  </g>
</svg>
"""

if __name__ == "__main__":
    main()
