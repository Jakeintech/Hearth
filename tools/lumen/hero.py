"""The hero still: a marble on a real, connected course. blender -b -P hero.py -- OUT.png [samples] [scale %]"""
import math
import os
import sys

import bpy
import numpy as np

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import studio as L  # noqa: E402
import track as T  # noqa: E402

# The marble has come down the spiral at the back, crosses behind, drops down the steep piece, rounds the hairpin and passes the
# camera; the course then runs back behind it all, lower down.
COURSE = [('spiral270', 1), ('rest_coast', 1), ('sustain_bridge', 1), ('rest_coast', 1), ('rest_coast', 1), ('turn90', -1), ('rest_coast', 1), ('turn90', -1), ('steep_descent', 1), ('straight_short', 1),
          ('hairpin180', 1), ('turn45', -1), ('rest_coast', 1), ('turn45', 1), ('turn90', 1), ('rest_coast', 1), ('rest_coast', 1),
          ('rest_coast', 1), ('rest_coast', 1), ('turn90', 1), ('rest_coast', 1), ('rest_coast', 1), ('rest_coast', 1), ('hairpin180', 1), ('rest_coast', 1)]
BALL_ON = 11
FLOOR_GAP = 0.10
HUES = [['cyan', 'cyan', 'violet', 'magenta', 'magenta', 'magenta', 'violet', 'magenta', 'amber', 'amber', 'magenta', 'magenta', 'amber'], ['amber', 'amber', 'cyan', 'violet'],
        ['violet', 'violet', 'magenta', 'magenta', 'amber', 'amber'], ['amber', 'cyan', 'cyan', 'amber'], ['amber', 'violet', 'violet', 'magenta'],
        ['violet'], ['violet', 'blue', 'teal'], ['teal'], ['teal'], ['teal', 'amber'],
        ['amber', 'amber', 'amber', 'amber', 'magenta', 'magenta', 'violet', 'magenta'],
        ['amber'], ['amber', 'amber', 'magenta', 'violet'], ['blue'], ['blue'], ['violet'], ['violet', 'teal'], ['teal'], ['teal', 'violet'], ['violet'],
        ['violet', 'magenta', 'amber', 'amber'], ['amber', 'cyan', 'cyan', 'amber'], ['amber', 'magenta', 'magenta', 'violet'],
        ['magenta', 'magenta', 'violet', 'magenta', 'magenta', 'amber', 'amber', 'cyan'], ['cyan', 'magenta', 'amber', 'amber']]
LEVEL = [30, 26, 24, 22, 20, 18, 18, 24, 34, 28, 34, 34, 30, 12, 8, 10, 14, 16, 16, 16, 22, 24, 24, 24, 22]


def build(at=0.45, on=BALL_ON, turn=(0.4, 1.2, 0.2)):
    s = L.fresh()
    drop = -sum(T.exit_frame(n, m)[0][2] for n, m in COURSE)
    L.room(0)
    col = L.collection('LUMEN course')
    laid = T.chain(COURSE, (0, 0, drop + FLOOR_GAP), math.radians(-90))
    for i, (n, m, o, h) in enumerate(laid):
        zones = L.put(col, n, m, o, h, f'{i:02d} {n}')
        for k, strips in zones.items():
            hue = HUES[i][min(k, len(HUES[i]) - 1)]
            L.light(strips, hue, LEVEL[i])
        for sp in T.spans(n, m):
            for f in ((0.5,) if sp.length < 0.7 else (0.2, 0.8)):
                k = int(len(sp.p) * f)
                L.support(col, T.placed(sp.p[k:k + 1], o, h)[0], 0)
    n, m, o, h = laid[on]
    sp = T.spans(n, m)[0]
    k = int(len(sp.p) * at)
    p = T.placed(sp.ball[k:k + 1], o, h)[0]
    ball = L.marble(col)
    ball.location = p
    ball.rotation_mode = 'XYZ'
    ball.rotation_euler = turn
    return s, laid, p


def main():
    a = L.args()
    s, laid, p = build()
    room = bpy.data.collections['LUMEN studio']
    c = np.array(p)
    # Forward and left of the marble's own heading.
    h = laid[BALL_ON][3] - math.radians(22)
    f, l = np.array([math.cos(h), math.sin(h), 0]), np.array([-math.sin(h), math.cos(h), 0])
    cam = c + f * 0.54 - l * 0.64 + np.array([0, 0, 0.175])
    look = c - f * 0.08 + l * 0.12 + np.array([0, 0, 0.135])
    L.camera(cam, look, 32, p, 8)
    L.lamp(room, 'Rim, back', c + l * 3 - f * 1.5 + [0, 0, 2.2], c, (3, 0.4), 0.8, (0.8, 0.88, 1))
    key = L.lamp(room, 'Key on the marble', c + f * 0.5 - l * 0.9 + [0, 0, 0.9], c, (0.5, 0.3), 16, seen=True)
    L.only(key, *[o for o in bpy.data.objects if o.name.startswith('Marble ')])
    L.bloom(0.2, 1.4, 0.5)
    L.render(a[0], int(a[1]) if len(a) > 1 else 64, int(a[2]) if len(a) > 2 else 50)


if __name__ == '__main__':
    main()
