#!/usr/bin/env python3
"""The app-menu tile pictures for the HMG-API mod (hmgapi/mod/icons), in the stock style HMG-API's
tools/mkicon.sh makes (99x99, the shape filled with the launcher's gradient, the greyed-out pair), from
EQ Engine's own picture: five sliders. Drawn here with Pillow, as mkicon.sh needs ImageMagick.
  python3 hmgapi/tools/mkicons.py hmgapi/mod/icons"""
import os
import sys
from PIL import Image, ImageDraw

out = sys.argv[1]
os.makedirs(out, exist_ok=True)
S = 4  # drawn 4x, then scaled down (smooth edges)
mask = Image.new("L", (99 * S, 99 * S), 0)
d = ImageDraw.Draw(mask)
# five sliders across 58 px (as mkicon.sh's default glyph size), centred
x0, y0, w, h = 20.5, 20.5, 58, 58
knobs = [0.18, 0.55, 0.70, 0.45, 0.08]
for i, k in enumerate(knobs):
    cx = x0 + w * (i + 0.5) / 5
    d.rounded_rectangle([(cx - 2.6) * S, y0 * S, (cx + 2.6) * S, (y0 + h) * S], radius=2.6 * S, fill=110)
    ky = y0 + 4 + (h - 8) * k
    d.rectangle([(cx - 2.6) * S, ky * S, (cx + 2.6) * S, (y0 + h) * S], fill=255)
    d.rounded_rectangle([(cx - 5.5) * S, (ky - 3) * S, (cx + 5.5) * S, (ky + 3) * S], radius=2 * S, fill=255)
mask = mask.resize((99, 99), Image.LANCZOS)


def hexc(c):
    return tuple(int(c[i:i + 2], 16) for i in (1, 3, 5))


def tile(name, tl, tr, bl, br):
    tl, tr, bl, br = map(hexc, (tl, tr, bl, br))
    img = Image.new("RGBA", (99, 99))
    px = img.load()
    for y in range(99):
        fy = min(max((y - y0) / h, 0), 1)
        for x in range(99):
            fx = min(max((x - x0) / w, 0), 1)
            c = [round((1 - fy) * ((1 - fx) * a + fx * b) + fy * ((1 - fx) * cc + fx * dd))
                 for a, b, cc, dd in zip(tl, tr, bl, br)]
            px[x, y] = (*c, mask.getpixel((x, y)))
    img.save(os.path.join(out, name), optimize=True)


def flat(name, opacity):
    img = Image.new("RGBA", (99, 99), hexc("#62797f") + (0,))
    img.putalpha(mask.point(lambda v: round(v * opacity)))
    img.save(os.path.join(out, name), optimize=True)


tile("icon.png", "#23e4c5", "#32b6ba", "#758cd7", "#8763cc")
tile("icon_night.png", "#2ab8aa", "#2d9aa3", "#4c61b4", "#4d3fae")
flat("icon_disabled.png", 0.2)
flat("icon_disabled_night.png", 0.4)
print(out + ": icon.png icon_night.png icon_disabled.png icon_disabled_night.png")
