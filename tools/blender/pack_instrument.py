"""Packs what render_instrument.py made into the pictures the app draws.

    python3 tools/blender/pack_instrument.py RENDER_DIR app/src/main/res/drawable-nodpi

fx_tube.png     the dark tube with its soft shadow on the wall
fx_tubelit.png  a lit tube as a recipe: red is how much of the tube's colour shows, green how much white lies over it
fx_tubeglow.png the pool of light a lit tube throws on the wall (white, tinted when drawn)
fx_wall.jpg     the graphite wall
fx_marble.png   the marble's turn, FRAMES pictures in rows of 8
"""
import json
import math
import sys

import numpy as np
from PIL import Image, ImageFilter

src, out = sys.argv[1:3]
m = json.load(open(f'{src}/manifest.json'))
scale, frames = m['scale'], m['frames']


def load(name):
    return np.asarray(Image.open(f'{src}/{name}.png').convert('RGBA')).astype(np.float32) / 255


def save(a, name):
    Image.fromarray((np.clip(a, 0, 1) * 255 + 0.5).astype(np.uint8), 'RGBA').save(f'{out}/{name}.png', optimize=True)


def blur(a, px):
    im = Image.fromarray((np.clip(a, 0, 1) * 255).astype(np.uint8))
    return np.asarray(im.filter(ImageFilter.GaussianBlur(px * scale))).astype(np.float32) / 255


dark = load('tube_dark')
h, w = dark.shape[:2]
yy, xx = np.mgrid[0:h, 0:w].astype(np.float32)
# 0 at the open end, 1 where the tube meets the wall: the shadow is firm there and gone at the open end.
c, s = math.cos(math.radians(40)), math.sin(math.radians(40))
along = ((xx - w / 2) * c - (yy - h / 2) * s) / (m['length'] * scale) + 0.5
glass = dark[..., 3]                     # lets a little of the wall through
body = load('tube_colour')[..., 3]       # the whole outline
near = body * np.clip(along * 1.1, 0, 1) ** 0.8
shadow = np.roll(blur(near, 13), (int(12 * scale), int(9 * scale)), (0, 1)) * 0.62
a = glass + shadow * (1 - glass)
rgb = dark[..., :3] * (glass / np.maximum(a, 1e-4))[..., None] + np.array([0.06, 0.065, 0.075]) * (1 - glass / np.maximum(a, 1e-4))[..., None]
save(np.dstack([rgb, a]), 'fx_tube')

white, colour, pale = (load(n) for n in ('tube_white', 'tube_colour', 'tube_pale'))
opening = pale[..., 0] * pale[..., 3]
hue = colour[..., 0] * colour[..., 3] * (1 - 0.35 * opening)
over = white[..., :3].mean(-1) * white[..., 3] * 1.2 + 0.35 * opening
save(np.dstack([hue, over, np.zeros_like(hue), body]), 'fx_tubelit')

# The pool of light: the tube's own outline, spread softly past its edges. A small picture, stretched when drawn.
gw, gh, pad = 128, 112, 100
big = np.zeros((h + int(2 * pad * scale), w + int(2 * pad * scale)), np.float32)
o = int(pad * scale)
big[o:o + h, o:o + w] = body
g = blur(big, 34)
g = np.asarray(Image.fromarray((g / g.max() * 255).astype(np.uint8)).resize((gw, gh), Image.LANCZOS)).astype(np.float32) / 255
save(np.dstack([np.ones_like(g)] * 3 + [g]), 'fx_tubeglow')

# The wall: plain graphite, a little lighter above the middle, with a grain too fine to see that keeps it from banding.
H, W = 720, 1280
wy, wx = np.mgrid[0:H, 0:W].astype(np.float32)
far = np.clip(np.hypot((wx / W - 0.48) * 1.5, wy / H - 0.40) / 0.95, 0, 1)
far = far * far * (3 - 2 * far)
centre, edge = np.array([0x3C, 0x3E, 0x40]), np.array([0x25, 0x27, 0x29])
grain = np.random.default_rng(1).normal(0, 0.9, (H, W, 1))
Image.fromarray(np.clip(centre + (edge - centre) * far[..., None] + grain, 0, 255).round().astype(np.uint8)).save(f'{out}/fx_wall.jpg', quality=93)

f = load('marble_00').shape[0]
sheet = np.zeros((f * ((frames + 7) // 8), f * 8, 4), np.float32)
for i in range(frames):
    sheet[i // 8 * f:(i // 8 + 1) * f, i % 8 * f:(i % 8 + 1) * f] = load(f'marble_{i:02d}')
save(sheet, 'fx_marble')
print('tube', (w, h), 'marble cell', f, 'glow box', (w / scale + 2 * pad, h / scale + 2 * pad))
