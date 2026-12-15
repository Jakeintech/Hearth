"""Draws a course from above and lists where it comes too near itself. Needs numpy and Pillow."""
import math

import numpy as np

import track as T


def lines(course, origin=(0, 0, 0), heading=0.0):
    out = []
    for n, m, o, h in T.chain(course, origin, heading):
        out.append(np.concatenate([T.placed(s.p, o, h) for s in T.spans(n, m, 0.03)]))
    return out


def clashes(course, heading=0.0, wide=0.245, high=0.20):
    """Pairs of modules, not next to each other, whose bodies (and the marble on the lower one) share space."""
    p, bad = lines(course, heading=heading), []
    for i in range(len(p)):
        for j in range(i + 2, len(p)):
            d = p[i][:, None] - p[j][None]
            k = (np.hypot(d[..., 0], d[..., 1]) < wide) & (np.abs(d[..., 2]) < high)
            if k.any():
                bad.append((i, j))
    return bad


def picture(course, path, heading=0.0, marks=()):
    from PIL import Image, ImageDraw
    p = lines(course, heading=heading)
    a = np.concatenate(p)
    lo, hi = a.min(0) - 0.8, a.max(0) + 0.8
    k = 1000 / max(hi[0] - lo[0], hi[1] - lo[1])
    im = Image.new('RGB', (int((hi[0] - lo[0]) * k), int((hi[1] - lo[1]) * k)), 'white')
    d = ImageDraw.Draw(im)
    def at(q): return ((q[0] - lo[0]) * k, (hi[1] - q[1]) * k)
    for i, q in enumerate(p):
        d.line([at(x) for x in q], fill=[(220, 60, 40), (40, 90, 220), (30, 150, 70)][i % 3], width=int(0.224 * k))
        d.text(at(q[len(q) // 2]), f'{i} {course[i][0]} z{q[0][2]:.2f}', fill='black')
    for name, q in marks:
        x, y = at(q)
        d.ellipse([x - 7, y - 7, x + 7, y + 7], fill='orange')
        d.text((x + 9, y), name, fill='black')
    im.save(path)
