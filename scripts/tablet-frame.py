#!/usr/bin/env python3
"""Setzt einen Screenshot in einen gezeichneten Tablet-Rahmen (angelehnt an das Honor Pad X9a).

    python3 scripts/tablet-frame.py eingabe.png ausgabe.png

Gerahmt wird komplett per Code – keine fremden Gerätebilder im Repo.
"""
import sys
from PIL import Image, ImageDraw, ImageFilter

SS = 2  # Supersampling für glatte Rundungen


def rounded(size, radius, fill):
    img = Image.new("RGBA", size, (0, 0, 0, 0))
    ImageDraw.Draw(img).rounded_rectangle((0, 0, size[0] - 1, size[1] - 1), radius, fill=fill)
    return img


def frame(src, dst):
    shot = Image.open(src).convert("RGBA")
    w, h = shot.size
    bezel = round(w * 0.028)          # schmaler, gleichmäßiger Rand
    body_r = round(w * 0.045)          # Gehäuseecken
    screen_r = round(w * 0.026)        # Display-Ecken
    pad = round(w * 0.05)              # Platz für den Schatten
    bw, bh = w + 2 * bezel, h + 2 * bezel

    # Gehäuse: dünner Metallrand außen, schwarzes Glas innen.
    body = rounded((bw * SS, bh * SS), body_r * SS, (150, 154, 160, 255))
    glass = rounded(((bw - 6) * SS, (bh - 6) * SS), (body_r - 3) * SS, (12, 12, 14, 255))
    body.alpha_composite(glass, (3 * SS, 3 * SS))
    body = body.resize((bw, bh), Image.LANCZOS)

    # Display mit runden Ecken.
    mask = rounded((w * SS, h * SS), screen_r * SS, (255, 255, 255, 255)).resize((w, h), Image.LANCZOS).getchannel("A")
    body.paste(shot, (bezel, bezel), mask)

    # Frontkamera mittig auf der langen Seite (Querformat oben).
    d = ImageDraw.Draw(body)
    cx, cy, r = bw // 2, bezel // 2, max(3, round(bezel * 0.16))
    d.ellipse((cx - r, cy - r, cx + r, cy + r), fill=(32, 34, 40, 255))
    d.ellipse((cx - r // 2, cy - r // 2, cx + r // 2 - 1, cy + r // 2 - 1), fill=(48, 56, 72, 255))

    # Weicher Schatten, transparenter Hintergrund.
    out = Image.new("RGBA", (bw + 2 * pad, bh + 2 * pad), (0, 0, 0, 0))
    shadow = rounded((bw, bh), body_r, (0, 0, 0, 90)).filter(ImageFilter.GaussianBlur(pad / 3))
    out.alpha_composite(shadow, (pad, pad + pad // 4))
    out.alpha_composite(body, (pad, pad))
    out.save(dst, optimize=True)


if __name__ == "__main__":
    frame(sys.argv[1], sys.argv[2])
