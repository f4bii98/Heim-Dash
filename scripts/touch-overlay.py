#!/usr/bin/env python3
"""Macht aus einer Bildschirmaufnahme ein GIF und blendet die Fingerbewegungen als Punkt mit Spur ein.

    python3 scripts/touch-overlay.py aufnahme.mp4 touches.txt ausgabe.gif

touches.txt: pro Geste eine Zeile "start ende x1 y1 x2 y2" – Sekunden ab Aufnahmebeginn,
Koordinaten in Prozent der Bildschirmbreite/-höhe (wie in readme-media.sh).
"""
import glob, os, subprocess, sys, tempfile
from PIL import Image, ImageDraw

FPS, WIDTH = 12, 640
LAG = 0.5        # Ausgleich: adb-Befehl und Bildschirmaufnahme laufen leicht versetzt
LINGER = 0.25    # Punkt bleibt kurz nach dem Loslassen stehen


def ease(t):
    return t * t * (3 - 2 * t)


def position(g, t):
    s, e, x1, y1, x2, y2 = g
    p = ease(min(1.0, max(0.0, (t - s) / max(e - s, 1e-3))))
    return x1 + (x2 - x1) * p, y1 + (y2 - y1) * p


def main(video, touches, out):
    gestures = [tuple(map(float, l.split())) for l in open(touches) if l.strip()]
    tmp = tempfile.mkdtemp()
    subprocess.run(["ffmpeg", "-loglevel", "error", "-i", video, "-vf", f"fps={FPS},scale={WIDTH}:-1:flags=lanczos",
                    f"{tmp}/f%04d.png"], check=True)
    frames = sorted(glob.glob(f"{tmp}/f*.png"))
    for i, path in enumerate(frames):
        t = i / FPS + LAG
        img = Image.open(path).convert("RGBA")
        w, h = img.size
        layer = Image.new("RGBA", img.size, (0, 0, 0, 0))
        d = ImageDraw.Draw(layer)
        r = w * 0.032
        for g in gestures:
            s, e = g[0], g[1]
            if not (s - 0.05 <= t <= e + LINGER):
                continue
            # Spur: verblassende Punkte entlang des bisherigen Wegs.
            for k in range(8, 0, -1):
                tx, ty = position(g, max(s, min(t, e) - k * 0.03))
                a = int(70 * (1 - k / 9))
                rr = r * (0.55 + 0.4 * (1 - k / 9))
                d.ellipse((tx * w / 100 - rr, ty * h / 100 - rr, tx * w / 100 + rr, ty * h / 100 + rr), fill=(255, 255, 255, a))
            x, y = position(g, t)
            x, y = x * w / 100, y * h / 100
            d.ellipse((x - r, y - r, x + r, y + r), fill=(255, 255, 255, 150), outline=(255, 255, 255, 230), width=2)
        Image.alpha_composite(img, layer).convert("RGB").save(path)
    subprocess.run(["ffmpeg", "-loglevel", "error", "-y", "-framerate", str(FPS), "-i", f"{tmp}/f%04d.png", "-vf",
                    "split[a][b];[a]palettegen=max_colors=128:stats_mode=diff[p];[b][p]paletteuse=dither=sierra2_4a", out],
                   check=True)
    for f in frames:
        os.remove(f)
    os.rmdir(tmp)


if __name__ == "__main__":
    main(*sys.argv[1:4])
