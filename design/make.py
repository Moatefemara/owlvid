#!/usr/bin/env python3
"""Draws every picture of the OWLVID identity from the one mark in design/mark.

Usage: python3 design/make.py      (needs rsvg-convert, Pillow)
"""
import io, os, subprocess, sys, struct
HERE = os.path.dirname(os.path.abspath(__file__)); ROOT = os.path.dirname(HERE)
sys.path.insert(0, os.path.join(HERE, 'mark'))
from two import mark, mono, part, place, icon, wordv
from PIL import Image

RES = os.path.join(ROOT, 'app/src/main/res')
MW, MH = 417.03, 402

def png(body, w, h, px, box=None):
    x, y, bw, bh = box or (0, 0, w, h)
    svg = f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="{x} {y} {bw} {bh}">{body}</svg>'
    out = subprocess.run(['rsvg-convert', '-w', str(px)], input=svg.encode(), stdout=subprocess.PIPE, check=True).stdout
    return Image.open(io.BytesIO(out)).convert('RGBA')

def save(im, path, **k):
    path = os.path.join(ROOT, path); os.makedirs(os.path.dirname(path), exist_ok=True); im.save(path, **k)

def centred(svg, q, w, dx=0):
    return place(svg, (q - w) / 2 + dx, (q - w * MH / MW) / 2, w)

BACK = '<defs><linearGradient id="tile" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#1F2225"/><stop offset="1" stop-color="#0B0C0D"/></linearGradient></defs>'
LEVEL = lambda px: 0 if px > 190 else 1 if px > 66 else 2 if px > 26 else 3

def android():
    for d, k in dict(mdpi=1, hdpi=1.5, xhdpi=2, xxhdpi=3, xxxhdpi=4).items():
        m = f'app/src/main/res/mipmap-{d}/'
        a = round(108 * k)
        save(png(centred(mark(1 if k > 1.5 else 2), 108, 50, 2.6), 108, 108, a), m + 'ic_launcher_foreground.png')
        save(png(BACK + '<rect width="108" height="108" fill="url(#tile)"/>', 108, 108, a).convert('RGB'), m + 'ic_launcher_background.png')
        save(png(centred(mono('#fff'), 108, 46, 2.6), 108, 108, a), m + 'ic_launcher_monochrome.png')
        l = round(48 * k); z = LEVEL(l * .7)
        save(png(BACK + '<rect x="2" y="2" width="44" height="44" rx="10.5" fill="url(#tile)" stroke="#33373C" stroke-width=".4"/>' + centred(mark(z), 48, 33), 48, 48, l), m + 'ic_launcher.png')
        save(png(BACK + '<circle cx="24" cy="24" r="22" fill="url(#tile)" stroke="#33373C" stroke-width=".4"/>' + centred(mark(z), 48, 30, 1.5), 48, 48, l), m + 'ic_launcher_round.png')
        save(png(centred(mono('#fff'), 24, 20), 24, 24, round(24 * k)), f'app/src/main/res/drawable-{d}/ic_note.png')
    n = 'app/src/main/res/drawable-nodpi/'
    for p in ('up', 'down', 'post', 'steel', 'rim', 'pupil'):
        save(png(part(p).inner(), 417, 402, 720), n + f'eye_{p}.png', optimize=True)
    save(png(wordv(0, 0, 429), 429, 88.4, 900), n + 'wordmark.png', optimize=True)
    save(png(centred(mark(0), 288, 132, 6), 288, 288, 864), n + 'splash_icon.png', optimize=True)
    by = Image.open(os.path.join(HERE, 'by_owlemar.png')); save(by.crop(by.getbbox()), n + 'by_owlemar.png', optimize=True)
    save(png(BACK + '<rect width="512" height="512" fill="url(#tile)"/>' + centred(mark(0), 512, 350), 512, 512, 512).convert('RGB'), n + 'cover.png', optimize=True)

def general():
    open(os.path.join(HERE, 'owlvid_logo.svg'), 'w').write(f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="-20 -20 457 442">{mark(0).inner()}</svg>')
    open(os.path.join(HERE, 'owlvid_mono.svg'), 'w').write(f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 420 402">{mono("#0E0F10").inner()}</svg>')
    save(png(BACK + '<rect width="512" height="512" rx="112" fill="url(#tile)"/>' + centred(mark(0), 512, 364), 512, 512, 512), 'design/owlvid_icon_512.png', optimize=True)

if __name__ == '__main__':
    what = sys.argv[1:] or ['android', 'general']
    for w in what: globals()[w]()
