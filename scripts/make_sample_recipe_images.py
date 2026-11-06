"""Erzeugt die Bilder der drei Beispielrezepte (android/app/src/main/assets/recipes/*.webp).

Eigene Illustrationen in Draufsicht, flacher Stil mit weichen Schatten; kein Foto, keine fremden Vorlagen.
Ablauf: SVG erzeugen, mit Chrome headless auf 1024 × 768 rendern, mit Pillow als WebP (Qualität 86) speichern:

    python3 scripts/make_sample_recipe_images.py /tmp/art
    for n in sample_lachs sample_aglio sample_curry; do
      "/Applications/Google Chrome.app/Contents/MacOS/Google Chrome" --headless=new --hide-scrollbars \
        --force-device-scale-factor=1 --window-size=1024,768 --screenshot=/tmp/art/$n.png file:///tmp/art/$n.svg
    done
    python3 -c "from PIL import Image; [Image.open(f'/tmp/art/{n}.png').convert('RGB').save(
      f'android/app/src/main/assets/recipes/{n}.webp', 'WEBP', quality=86, method=6)
      for n in ('sample_lachs', 'sample_aglio', 'sample_curry')]"
"""
import math, random, sys, os

W, H = 1024, 768
OUT = sys.argv[1]


def head(bg_a, bg_b):
    return f'''<svg xmlns="http://www.w3.org/2000/svg" width="{W}" height="{H}" viewBox="0 0 {W} {H}">
<defs>
  <linearGradient id="bg" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="{bg_a}"/><stop offset="1" stop-color="{bg_b}"/></linearGradient>
  <radialGradient id="light" cx="0.28" cy="0.18" r="0.9"><stop offset="0" stop-color="#fff" stop-opacity="0.16"/><stop offset="0.6" stop-color="#fff" stop-opacity="0"/></radialGradient>
  <radialGradient id="vign" cx="0.5" cy="0.5" r="0.75"><stop offset="0.55" stop-color="#000" stop-opacity="0"/><stop offset="1" stop-color="#000" stop-opacity="0.38"/></radialGradient>
  <filter id="grain" x="0" y="0" width="100%" height="100%">
    <feTurbulence type="fractalNoise" baseFrequency="0.9" numOctaves="2" seed="4"/>
    <feColorMatrix values="0 0 0 0 0  0 0 0 0 0  0 0 0 0 0  0 0 0 0.10 0"/>
  </filter>
  <filter id="cloth" x="0" y="0" width="100%" height="100%">
    <feTurbulence type="fractalNoise" baseFrequency="0.012 0.05" numOctaves="3" seed="9"/>
    <feColorMatrix values="0 0 0 0 1  0 0 0 0 0.95  0 0 0 0 0.9  0 0 0 0.10 0"/>
  </filter>
  <filter id="shadow" x="-60%" y="-60%" width="220%" height="220%"><feDropShadow dx="16" dy="22" stdDeviation="20" flood-color="#000" flood-opacity="0.45"/></filter>
  <filter id="soft" x="-60%" y="-60%" width="220%" height="220%"><feDropShadow dx="4" dy="6" stdDeviation="5" flood-color="#000" flood-opacity="0.35"/></filter>
  <filter id="tiny" x="-80%" y="-80%" width="260%" height="260%"><feDropShadow dx="1.5" dy="2.5" stdDeviation="1.8" flood-color="#000" flood-opacity="0.35"/></filter>
  <filter id="blur6" x="-50%" y="-50%" width="200%" height="200%"><feGaussianBlur stdDeviation="6"/></filter>
  <filter id="blur2"><feGaussianBlur stdDeviation="2"/></filter>
'''


def tail():
    return f'''<rect width="{W}" height="{H}" fill="url(#light)"/>
<rect width="{W}" height="{H}" fill="url(#vign)"/>
<rect width="{W}" height="{H}" filter="url(#grain)"/>
</svg>'''


def table():
    return f'<rect width="{W}" height="{H}" fill="url(#bg)"/><rect width="{W}" height="{H}" filter="url(#cloth)"/>'


def leaf(x, y, size, angle, color, vein="#00000033"):
    """Kleines Blatt (Petersilie/Koriander/Rosmarinnadel)."""
    s = size
    return (f'<g transform="translate({x:.1f},{y:.1f}) rotate({angle:.1f})" filter="url(#tiny)">'
            f'<path d="M0,0 C{s*0.35:.1f},{-s*0.45:.1f} {s*0.85:.1f},{-s*0.35:.1f} {s:.1f},0 C{s*0.85:.1f},{s*0.35:.1f} {s*0.35:.1f},{s*0.45:.1f} 0,0Z" fill="{color}"/>'
            f'<path d="M{s*0.1:.1f},0 L{s*0.85:.1f},0" stroke="{vein}" stroke-width="{max(1, s*0.06):.1f}"/></g>')


def parsley(x, y, size, angle, color):
    """Krauses Blatt aus drei Lappen."""
    r = size
    parts = []
    for k in range(3):
        a = math.radians(angle + (k - 1) * 55)
        cx, cy = x + math.cos(a) * r * 0.55, y + math.sin(a) * r * 0.55
        parts.append(f'<circle cx="{cx:.1f}" cy="{cy:.1f}" r="{r*0.52:.1f}"/>')
    return f'<g fill="{color}" filter="url(#tiny)">{"".join(parts)}<circle cx="{x:.1f}" cy="{y:.1f}" r="{r*0.4:.1f}"/></g>'


# ------------------------------------------------------------------ Ofen-Lachs
def salmon():
    rnd = random.Random(3)
    o = [head("#3a2c26", "#1f1916")]
    o.append('''<linearGradient id="tray" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#b9bec4"/><stop offset="1" stop-color="#7d838a"/></linearGradient>
<linearGradient id="paper" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#efe6d6"/><stop offset="1" stop-color="#d9cbb3"/></linearGradient>
<linearGradient id="fish" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#ff9a6b"/><stop offset="1" stop-color="#e8663f"/></linearGradient>
<linearGradient id="wedge" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#f7c96a"/><stop offset="1" stop-color="#d38f2e"/></linearGradient>
<radialGradient id="tom" cx="0.35" cy="0.3" r="0.8"><stop offset="0" stop-color="#ff7a63"/><stop offset="0.6" stop-color="#e0352b"/><stop offset="1" stop-color="#a51d17"/></radialGradient>
</defs>''')
    o.append(table())
    # Backblech
    tx, ty, tw, th = 132, 104, 760, 560
    o.append(f'<g filter="url(#shadow)"><rect x="{tx}" y="{ty}" width="{tw}" height="{th}" rx="14" fill="url(#tray)"/></g>')
    o.append(f'<rect x="{tx+14}" y="{ty+14}" width="{tw-28}" height="{th-28}" rx="8" fill="#8f959c" stroke="#d6dade" stroke-width="3"/>')
    # Backpapier, leicht schief
    o.append(f'<g transform="rotate(-1.5 512 384)"><path d="M{tx+34},{ty+36} L{tx+tw-30},{ty+30} L{tx+tw-38},{ty+th-32} L{tx+28},{ty+th-38}Z" fill="url(#paper)"/>'
             f'<path d="M{tx+34},{ty+36} L{tx+tw-30},{ty+30} L{tx+tw-38},{ty+th-32} L{tx+28},{ty+th-38}Z" fill="none" stroke="#b9a685" stroke-opacity="0.5" stroke-width="2"/></g>')
    # Bratspuren auf dem Papier
    for _ in range(26):
        x, y = rnd.uniform(tx + 60, tx + tw - 60), rnd.uniform(ty + 60, ty + th - 60)
        o.append(f'<ellipse cx="{x:.0f}" cy="{y:.0f}" rx="{rnd.uniform(14,40):.0f}" ry="{rnd.uniform(8,22):.0f}" fill="#c99a52" opacity="{rnd.uniform(0.12,0.28):.2f}" filter="url(#blur6)"/>')

    # Kartoffelspalten
    def wedge(x, y, a, L):
        w = L * 0.42
        d = f'M{-L/2:.1f},0 Q0,{-w*1.25:.1f} {L/2:.1f},0 Z'
        return (f'<g transform="translate({x:.1f},{y:.1f}) rotate({a:.1f})" filter="url(#soft)">'
                f'<path d="{d}" fill="url(#wedge)"/>'
                f'<path d="M{-L/2+6:.1f},-2 L{L/2-6:.1f},-2" stroke="#b46a1e" stroke-width="7" stroke-linecap="round" opacity="0.55"/>'
                f'<path d="M{-L/2+8:.1f},{-w*0.35:.1f} Q0,{-w*0.95:.1f} {L/2-12:.1f},{-w*0.3:.1f}" stroke="#fff3c8" stroke-width="4" fill="none" stroke-linecap="round" opacity="0.5"/>'
                f'<circle cx="{-L*0.1:.1f}" cy="{-w*0.4:.1f}" r="5" fill="#8d4f17" opacity="0.45"/>'
                f'<circle cx="{L*0.18:.1f}" cy="{-w*0.25:.1f}" r="3.5" fill="#8d4f17" opacity="0.45"/></g>')

    spots = []
    for _ in range(400):
        x, y = rnd.uniform(tx + 80, tx + tw - 80), rnd.uniform(ty + 90, ty + th - 70)
        if 330 < x < 720 and 230 < y < 540:  # Platz für den Lachs
            continue
        if all((x - a) ** 2 + (y - b) ** 2 > 78 ** 2 for a, b in spots):
            spots.append((x, y))
    for x, y in spots:
        o.append(wedge(x, y, rnd.uniform(0, 180), rnd.uniform(96, 124)))

    # Lachsfilets
    def fillet(x, y, a):
        p = 'M-120,-58 C-60,-82 70,-80 128,-50 C150,-20 150,30 120,58 C60,82 -70,80 -124,52 C-146,20 -146,-30 -120,-58Z'
        g = [f'<g transform="translate({x},{y}) rotate({a})"><g filter="url(#shadow)"><path d="{p}" fill="url(#fish)"/></g>']
        for k in range(-4, 5):
            g.append(f'<path d="M{k*26-10},-70 Q{k*26+18},0 {k*26-10},70" stroke="#ffe0cf" stroke-width="5" fill="none" opacity="0.55"/>')
        g.append(f'<path d="{p}" fill="none" stroke="#b5452a" stroke-width="5" opacity="0.6"/>')
        g.append('<path d="M-100,-44 C-40,-64 60,-62 110,-38" stroke="#c8532c" stroke-width="16" fill="none" stroke-linecap="round" opacity="0.45"/>')
        # Zitronenscheiben auf dem Fisch
        for lx, ly in ((-50, 0), (40, -6)):
            g.append(lemon(lx, ly, 34))
        # Knoblauch und Pfeffer
        for _ in range(14):
            g.append(f'<circle cx="{rnd.uniform(-100,100):.0f}" cy="{rnd.uniform(-45,45):.0f}" r="{rnd.uniform(2,3.5):.1f}" fill="#2a1d18" opacity="0.8"/>')
        for _ in range(8):
            g.append(f'<rect x="{rnd.uniform(-95,95):.0f}" y="{rnd.uniform(-45,45):.0f}" width="9" height="6" rx="2" fill="#fbf0d0" transform="rotate({rnd.uniform(0,90):.0f})" opacity="0.9"/>')
        g.append('</g>')
        return ''.join(g)

    o.append(fillet(430, 320, -8))
    o.append(fillet(610, 455, 6))

    # Kirschtomaten
    for x, y in ((360, 470), (395, 515), (720, 300), (756, 345), (300, 270), (690, 560), (520, 560)):
        o.append(f'<g filter="url(#soft)"><circle cx="{x}" cy="{y}" r="26" fill="url(#tom)"/></g>'
                 f'<ellipse cx="{x-8}" cy="{y-10}" rx="8" ry="5" fill="#fff" opacity="0.55"/>'
                 f'<path d="M{x-6},{y-24} l6,6 l6,-6 M{x},{y-18} l0,-8" stroke="#3f7a2c" stroke-width="3.5" stroke-linecap="round" fill="none"/>')
    # Rosmarin
    for (x, y, a) in ((250, 400, -30), (800, 470, 40), (560, 200, 10)):
        o.append(rosemary(x, y, a, rnd))
    # Zitronenhälfte neben dem Blech
    o.append(f'<g filter="url(#shadow)">{lemon(930, 640, 62, half=True)}</g>')
    o.append(tail())
    return ''.join(o)


def lemon(x, y, r, half=False):
    seg = []
    for k in range(10):
        a = math.radians(k * 36)
        seg.append(f'<line x1="{x}" y1="{y}" x2="{x+math.cos(a)*r*0.78:.1f}" y2="{y+math.sin(a)*r*0.78:.1f}" stroke="#fff6c6" stroke-width="{r*0.06:.1f}"/>')
    return (f'<circle cx="{x}" cy="{y}" r="{r}" fill="#f2c518"/>'
            f'<circle cx="{x}" cy="{y}" r="{r*0.86:.1f}" fill="#fff4b8"/>'
            f'<circle cx="{x}" cy="{y}" r="{r*0.8:.1f}" fill="#ffe26a"/>' + ''.join(seg) +
            f'<circle cx="{x}" cy="{y}" r="{r*0.1:.1f}" fill="#fff6c6"/>')


def rosemary(x, y, a, rnd):
    g = [f'<g transform="translate({x},{y}) rotate({a})"><path d="M-80,0 Q0,-10 80,0" stroke="#5a4630" stroke-width="4" fill="none" filter="url(#tiny)"/>']
    for k in range(22):
        t = -72 + k * 7
        for side in (-1, 1):
            L = 16 - abs(t) * 0.06
            g.append(f'<path d="M{t:.0f},{-1*side:.0f} l{7:.0f},{-L*side:.0f}" stroke="{rnd.choice(["#3d6b45","#4c7d52","#33603c"])}" stroke-width="5" stroke-linecap="round" fill="none"/>')
            g.append(f'<path d="M{t+1:.0f},{-3*side:.0f} l{5:.0f},{-(L-5)*side:.0f}" stroke="#9fc0a0" stroke-width="1.5" stroke-linecap="round" fill="none" opacity="0.5"/>')
    g.append('</g>')
    return ''.join(g)


# ------------------------------------------------------------------ Aglio e Olio
def aglio():
    rnd = random.Random(7)
    o = [head("#2d3a3f", "#151d21")]
    o.append('''<radialGradient id="plate" cx="0.42" cy="0.38" r="0.7"><stop offset="0" stop-color="#ffffff"/><stop offset="0.85" stop-color="#e9ebec"/><stop offset="1" stop-color="#cfd3d6"/></radialGradient>
<radialGradient id="well" cx="0.5" cy="0.5" r="0.5"><stop offset="0.7" stop-color="#f3f4f4"/><stop offset="1" stop-color="#d9dcde"/></radialGradient>
<radialGradient id="oil" cx="0.5" cy="0.5" r="0.5"><stop offset="0" stop-color="#e8b84a" stop-opacity="0.55"/><stop offset="1" stop-color="#e8b84a" stop-opacity="0"/></radialGradient>
<linearGradient id="napkin" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#d9644a"/><stop offset="1" stop-color="#a8402c"/></linearGradient>
</defs>''')
    o.append(table())
    cx, cy = 500, 390
    # Serviette mit Gabel
    o.append('<g transform="rotate(-12 840 400)" filter="url(#shadow)"><rect x="770" y="140" width="190" height="520" rx="14" fill="url(#napkin)"/></g>')
    o.append('<g transform="rotate(-12 840 400)"><path d="M790,170 L940,170" stroke="#fff" stroke-opacity="0.25" stroke-width="3" stroke-dasharray="10 8"/>'
             '<path d="M790,630 L940,630" stroke="#fff" stroke-opacity="0.25" stroke-width="3" stroke-dasharray="10 8"/></g>')
    o.append('<g transform="rotate(-12 865 400)" filter="url(#soft)" fill="#c9ced3">'
             '<rect x="857" y="300" width="16" height="330" rx="8"/>'
             '<path d="M835,180 L835,270 Q835,305 865,312 Q895,305 895,270 L895,180 L887,180 L887,262 L879,262 L879,180 L869,180 L869,262 L861,262 L861,180 L851,180 L851,262 L843,262 L843,180 Z"/>'
             '<rect x="861" y="320" width="5" height="290" rx="2.5" fill="#fff" opacity="0.5"/></g>')
    # Teller
    o.append(f'<g filter="url(#shadow)"><circle cx="{cx}" cy="{cy}" r="300" fill="url(#plate)"/></g>')
    o.append(f'<circle cx="{cx}" cy="{cy}" r="212" fill="url(#well)"/>')
    o.append(f'<circle cx="{cx}" cy="{cy}" r="290" fill="none" stroke="#fff" stroke-width="3" opacity="0.7"/>')
    o.append(f'<circle cx="{cx}" cy="{cy}" r="200" fill="url(#oil)"/>')
    # Spaghetti-Nest: viele Bögen um einen Strudel
    shades = ["#f3d68a", "#ecc66c", "#f7e0a0", "#e3b85a", "#f0cd78"]
    o.append('<g filter="url(#soft)" fill="none" stroke-linecap="round">')
    o.append(f'<circle cx="{cx}" cy="{cy}" r="150" fill="#e8c46c" stroke="none"/>')
    o.append('</g><g fill="none" stroke-linecap="round">')
    for i in range(240):
        r0 = rnd.uniform(10, 160)
        a0 = rnd.uniform(0, 2 * math.pi)
        span = rnd.uniform(1.4, 3.6)
        steps = 14
        pts = []
        for k in range(steps + 1):
            t = k / steps
            a = a0 + span * t
            r = r0 + 18 * math.sin(t * 3 + i) + rnd.uniform(-2, 2)
            r = min(r, 165)
            pts.append((cx + math.cos(a) * r * 1.05, cy + math.sin(a) * r * 0.97))
        d = 'M' + ' L'.join(f'{x:.1f},{y:.1f}' for x, y in pts)
        col = rnd.choice(shades)
        o.append(f'<path d="{d}" stroke="#b98a2e" stroke-width="7.5" opacity="0.35"/>')
        o.append(f'<path d="{d}" stroke="{col}" stroke-width="5.2"/>')
        if i % 3 == 0:
            o.append(f'<path d="{d}" stroke="#fff8dc" stroke-width="1.6" opacity="0.6" transform="translate(-1,-1.5)"/>')
    o.append('</g>')
    # Knoblauchscheiben, goldbraun
    for _ in range(16):
        a, r = rnd.uniform(0, 2 * math.pi), rnd.uniform(0, 140)
        x, y = cx + math.cos(a) * r, cy + math.sin(a) * r
        o.append(f'<g transform="translate({x:.0f},{y:.0f}) rotate({rnd.uniform(0,180):.0f})" filter="url(#tiny)">'
                 f'<path d="M-13,-6 C-8,-11 8,-11 13,-5 C15,2 9,9 0,9 C-9,9 -15,2 -13,-6Z" fill="#f6e7bf" stroke="#d9a650" stroke-width="2"/>'
                 f'<path d="M-6,-2 C-2,-5 3,-5 6,-1" stroke="#fffaf0" stroke-width="2" fill="none" opacity="0.8"/></g>')
    # Parmesan
    for _ in range(10):
        a, r = rnd.uniform(0, 2 * math.pi), rnd.uniform(0, 120)
        x, y = cx + math.cos(a) * r, cy + math.sin(a) * r
        o.append(f'<path d="M{x:.0f},{y:.0f} l{rnd.uniform(18,28):.0f},{rnd.uniform(-6,6):.0f} l{rnd.uniform(-6,4):.0f},{rnd.uniform(10,16):.0f} z" fill="#fff6dc" opacity="0.95" filter="url(#tiny)"/>')
    # Chili
    for _ in range(70):
        a, r = rnd.uniform(0, 2 * math.pi), rnd.uniform(0, 165)
        x, y = cx + math.cos(a) * r, cy + math.sin(a) * r
        o.append(f'<rect x="{x:.0f}" y="{y:.0f}" width="{rnd.uniform(4,8):.0f}" height="{rnd.uniform(3,5):.0f}" fill="{rnd.choice(["#d7261e","#b8160f","#ef4a2a"])}" transform="rotate({rnd.uniform(0,90):.0f} {x:.0f} {y:.0f})"/>')
    # Petersilie
    for _ in range(46):
        a, r = rnd.uniform(0, 2 * math.pi), rnd.uniform(0, 160)
        x, y = cx + math.cos(a) * r, cy + math.sin(a) * r
        o.append(parsley(x, y, rnd.uniform(6, 10), rnd.uniform(0, 360), rnd.choice(["#3f8f3a", "#2f7a30", "#56a548"])))
    # Knoblauchknolle und Zehen auf dem Tisch
    o.append('<g filter="url(#shadow)"><path d="M150,600 C100,600 80,540 110,505 C120,470 160,455 175,470 C190,455 230,470 240,505 C270,540 250,600 200,600 Z" fill="#f4eadb"/></g>'
             '<path d="M175,470 C160,520 165,570 175,600 M175,470 C200,520 205,560 200,600 M175,470 C140,520 130,560 140,595" stroke="#d6c4a8" stroke-width="3" fill="none"/>'
             '<path d="M170,470 C172,450 178,440 186,432" stroke="#c9b28c" stroke-width="5" fill="none" stroke-linecap="round"/>')
    o.append('<g filter="url(#soft)"><path d="M275,640 C262,612 290,592 310,600 C330,612 320,650 300,655 C290,657 280,650 275,640Z" fill="#f2e6d2"/></g>')
    # Chilischote
    o.append('<g filter="url(#soft)"><path d="M120,170 C180,140 260,150 300,190 C270,180 200,185 140,205 C120,210 108,182 120,170Z" fill="#d8241c"/></g>'
             '<path d="M150,172 C200,160 250,165 285,185" stroke="#ff8a6e" stroke-width="4" fill="none" opacity="0.6" stroke-linecap="round"/>'
             '<path d="M120,170 C108,175 100,170 92,160" stroke="#3f7a2c" stroke-width="8" fill="none" stroke-linecap="round"/>')
    o.append(tail())
    return ''.join(o)


# ------------------------------------------------------------------ Curry
def curry():
    rnd = random.Random(11)
    o = [head("#3b2a3a", "#1b1420")]
    o.append('''<radialGradient id="bowl" cx="0.4" cy="0.35" r="0.75"><stop offset="0" stop-color="#3e5c6e"/><stop offset="1" stop-color="#1e3240"/></radialGradient>
<radialGradient id="sauce" cx="0.45" cy="0.4" r="0.65"><stop offset="0" stop-color="#ff8c3a"/><stop offset="0.7" stop-color="#e5602a"/><stop offset="1" stop-color="#b8411d"/></radialGradient>
<radialGradient id="rbowl" cx="0.4" cy="0.35" r="0.75"><stop offset="0" stop-color="#f6f1e8"/><stop offset="1" stop-color="#d6cdbd"/></radialGradient>
<radialGradient id="rice" cx="0.45" cy="0.4" r="0.6"><stop offset="0" stop-color="#ffffff"/><stop offset="1" stop-color="#ece6d8"/></radialGradient>
</defs>''')
    o.append(table())
    # Leinentuch
    o.append('<g transform="rotate(8 300 600)" filter="url(#shadow)"><rect x="-40" y="470" width="560" height="360" rx="10" fill="#c9b79a"/></g>')
    o.append('<g transform="rotate(8 300 600)" opacity="0.35" stroke="#8c7656" stroke-width="2">' +
             ''.join(f'<line x1="-40" y1="{480+k*14}" x2="520" y2="{480+k*14}"/>' for k in range(25)) + '</g>')
    # Reisschale (hinten rechts)
    rx, ry = 790, 250
    o.append(f'<g filter="url(#shadow)"><circle cx="{rx}" cy="{ry}" r="165" fill="url(#rbowl)"/></g>')
    o.append(f'<circle cx="{rx}" cy="{ry}" r="140" fill="url(#rice)"/>')
    for _ in range(420):
        a, r = rnd.uniform(0, 2 * math.pi), 138 * math.sqrt(rnd.random())
        x, y = rx + math.cos(a) * r, ry + math.sin(a) * r
        o.append(f'<ellipse cx="{x:.1f}" cy="{y:.1f}" rx="7" ry="2.6" fill="#fffdf6" stroke="#d9d0bd" stroke-width="0.9" transform="rotate({rnd.uniform(0,180):.0f} {x:.1f} {y:.1f})"/>')
    # Curryschale
    cx, cy = 470, 420
    o.append(f'<g filter="url(#shadow)"><circle cx="{cx}" cy="{cy}" r="262" fill="url(#bowl)"/></g>')
    o.append(f'<circle cx="{cx}" cy="{cy}" r="252" fill="none" stroke="#6f93a6" stroke-width="4" opacity="0.6"/>')
    o.append(f'<circle cx="{cx}" cy="{cy}" r="226" fill="url(#sauce)"/>')
    # Ölaugen
    for _ in range(40):
        a, r = rnd.uniform(0, 2 * math.pi), 215 * math.sqrt(rnd.random())
        o.append(f'<circle cx="{cx+math.cos(a)*r:.0f}" cy="{cy+math.sin(a)*r:.0f}" r="{rnd.uniform(3,9):.1f}" fill="#ffb36b" opacity="0.5"/>')
    # Kokosmilch-Spirale
    pts = []
    for k in range(90):
        t = k / 89
        a = t * 4.2 * math.pi
        r = 20 + 150 * t
        pts.append((cx + 30 + math.cos(a) * r * 0.9, cy - 10 + math.sin(a) * r * 0.75))
    d = 'M' + ' L'.join(f'{x:.1f},{y:.1f}' for x, y in pts)
    o.append(f'<path d="{d}" stroke="#fff4e6" stroke-width="9" fill="none" stroke-linecap="round" opacity="0.65" filter="url(#blur2)"/>')

    placed = []

    def free(x, y, d):
        return all((x - a) ** 2 + (y - b) ** 2 > d * d for a, b in placed)

    def pos(rmax, d):
        for _ in range(200):
            a, r = rnd.uniform(0, 2 * math.pi), rmax * math.sqrt(rnd.random())
            x, y = cx + math.cos(a) * r, cy + math.sin(a) * r
            if free(x, y, d):
                placed.append((x, y))
                return x, y
        return None

    # Süßkartoffelwürfel
    for _ in range(14):
        p = pos(185, 46)
        if not p: continue
        x, y = p
        s = rnd.uniform(34, 42)
        o.append(f'<g transform="translate({x:.0f},{y:.0f}) rotate({rnd.uniform(0,90):.0f})" filter="url(#soft)">'
                 f'<rect x="{-s/2:.0f}" y="{-s/2:.0f}" width="{s:.0f}" height="{s:.0f}" rx="7" fill="#f28a2b"/>'
                 f'<rect x="{-s/2:.0f}" y="{-s/2:.0f}" width="{s:.0f}" height="{s*0.35:.0f}" rx="6" fill="#ffb05a" opacity="0.8"/></g>')
    # Paprikastreifen
    for _ in range(10):
        p = pos(185, 40)
        if not p: continue
        x, y = p
        o.append(f'<g transform="translate({x:.0f},{y:.0f}) rotate({rnd.uniform(0,180):.0f})" filter="url(#soft)">'
                 f'<path d="M-32,-6 Q0,-16 32,-6 L30,6 Q0,-3 -30,6Z" fill="#d61f1f"/>'
                 f'<path d="M-26,-7 Q0,-14 26,-7" stroke="#ff8a7a" stroke-width="3" fill="none" stroke-linecap="round"/></g>')
    # Zucchini-Halbmonde
    for _ in range(11):
        p = pos(185, 44)
        if not p: continue
        x, y = p
        o.append(f'<g transform="translate({x:.0f},{y:.0f}) rotate({rnd.uniform(0,360):.0f})" filter="url(#soft)">'
                 f'<path d="M-24,0 A24,24 0 0 1 24,0 Z" fill="#e9efc6"/>'
                 f'<path d="M-24,0 A24,24 0 0 1 24,0" stroke="#3f6b2a" stroke-width="6" fill="none"/>'
                 f'<circle cx="-7" cy="-9" r="2" fill="#c7cf96"/><circle cx="7" cy="-9" r="2" fill="#c7cf96"/><circle cx="0" cy="-5" r="2" fill="#c7cf96"/></g>')
    # Koriander
    for _ in range(26):
        a, r = rnd.uniform(0, 2 * math.pi), 200 * math.sqrt(rnd.random())
        x, y = cx + math.cos(a) * r, cy + math.sin(a) * r
        o.append(parsley(x, y, rnd.uniform(9, 14), rnd.uniform(0, 360), rnd.choice(["#4a9a3c", "#3a8a33", "#5fb04a"])))
    # Chili-Ringe
    for _ in range(4):
        a, r = rnd.uniform(0, 2 * math.pi), 190 * math.sqrt(rnd.random())
        x, y = cx + math.cos(a) * r, cy + math.sin(a) * r
        o.append(f'<circle cx="{x:.0f}" cy="{y:.0f}" r="8" fill="none" stroke="#b5120c" stroke-width="4" filter="url(#tiny)"/>')
    # Limettenspalten
    for (x, y, a) in ((860, 560, 20), (930, 470, -40)):
        o.append(f'<g transform="translate({x},{y}) rotate({a})" filter="url(#shadow)">'
                 f'<path d="M-60,0 A60,60 0 0 1 60,0 Z" fill="#5c9e2a"/>'
                 f'<path d="M-52,0 A52,52 0 0 1 52,0 Z" fill="#d8ef9a"/>'
                 f'<path d="M-46,0 A46,46 0 0 1 46,0 Z" fill="#b7de5c"/>' +
                 ''.join(f'<line x1="0" y1="0" x2="{math.cos(math.radians(180+k*30))*44:.1f}" y2="{math.sin(math.radians(180+k*30))*44:.1f}" stroke="#e6f6b8" stroke-width="3"/>' for k in range(1, 6)) +
                 '</g>')
    # Löffel
    o.append('<g transform="rotate(-35 170 210)" filter="url(#soft)">'
             '<ellipse cx="170" cy="120" rx="42" ry="58" fill="#c9ced3"/><ellipse cx="160" cy="108" rx="18" ry="28" fill="#fff" opacity="0.4"/>'
             '<rect x="162" y="172" width="16" height="230" rx="8" fill="#c9ced3"/></g>')
    o.append(tail())
    return ''.join(o)


os.makedirs(OUT, exist_ok=True)
for name, fn in (("sample_lachs", salmon), ("sample_aglio", aglio), ("sample_curry", curry)):
    with open(os.path.join(OUT, name + ".svg"), "w") as f:
        f.write(fn())
print("ok")
