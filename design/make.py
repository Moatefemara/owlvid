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

def button(text, path):
    body = ('<rect x="1.5" y="1.5" width="387" height="74" rx="37" fill="#17191B" stroke="#474C52" stroke-width="2"/>' + place(mark(1), 316, 15.5, 48) +
            f'<text x="300" y="48" text-anchor="end" direction="ltr" font-family="IBM Plex Sans Arabic" font-weight="600" font-size="24" fill="#F2F3F4">{text}</text>'
            '<g fill="none" stroke="#D3D7DB" stroke-width="3" stroke-linecap="round" stroke-linejoin="round"><path d="M41 27v17M33.500 37l7.500 7.500 7.500-7.500M31 50.500h20"/></g>')
    save(png(body, 390, 77, 780), path, optimize=True)

def buttons():
    button('حمّل نسخة الموبايل', 'docs/download-android.png'); button('حمّل نسخة الكمبيوتر', 'windows/docs/download.png')

def tile(q, r=.21):
    """the mark on its dark tile, as Windows shows it: bigger and simpler the smaller it gets"""
    z = LEVEL(q * .8); w = {0: 72, 1: 74, 2: 78, 3: 74}[z]; m = 1 if q <= 48 else 2
    return png(BACK + f'<rect x="{m}" y="{m}" width="{100-2*m}" height="{100-2*m}" rx="{100*r}" fill="url(#tile)" stroke="#3A3E44" stroke-width="{1.2 if q>40 else 2.4}"/>' + centred(mark(z), 100, w, 1.5), 100, 100, q)

def windows():
    W = 'windows/res/'
    for q in (16, 20, 24, 32, 40, 48, 64, 256): save(tile(q), W + f'icon/{q}.png', optimize=True)
    big = [tile(q) for q in (256, 128, 96, 64, 48, 40, 32, 24, 20, 16)]
    big[0].save(os.path.join(ROOT, W + 'owlvid.ico'), sizes=[i.size for i in big], append_images=big[1:])
    for p in ('up', 'down', 'post', 'steel', 'rim', 'pupil'):
        save(png(part(p).inner(), 417, 402, 560), W + f'eye/{p}.png', optimize=True)
    save(png(wordv(0, 0, 429), 429, 88.4, 640), W + 'wordmark.png', optimize=True)
    by = Image.open(os.path.join(HERE, 'by_owlemar.png')); by = by.crop(by.getbbox()); save(by, W + 'by.png', optimize=True)
    # the installer's pictures, twice the size it shows them at
    save(png(BACK + '<rect width="300" height="114" fill="#0E0F10"/>' + place(mark(1), 196, 14, 90) + wordv(26, 44, 134), 300, 114, 300).convert('RGB'), 'windows/installer/head.bmp')
    side = png(BACK + '<rect width="328" height="628" fill="url(#tile)"/>' + place(mark(0), 44, 150, 252) + wordv(78, 424, 172), 328, 628, 328)
    b = by.resize((150, round(150 * by.height / by.width)), Image.LANCZOS); side.alpha_composite(b, (89, 552)); save(side.convert('RGB'), 'windows/installer/side.bmp')

if __name__ == '__main__':
    what = sys.argv[1:] or ['android', 'general', 'buttons', 'windows']
    for w in what: globals()[w]()
