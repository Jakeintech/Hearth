"""Draws the hero's scene with the app's own shaders, to set the live look beside the Blender one.

python3 live.py OUT.png [hero.png]. Needs numpy, Pillow and moderngl.
"""
import ast
import math
import os
import re
import sys

import moderngl
import numpy as np
from PIL import Image

import track as T

HERE = os.path.dirname(os.path.abspath(__file__))
SHADERS = os.path.join(HERE, '../../app/src/main/assets/lumen')
W, H = 1920, 1080
RGB = {'red': (1, .012, .01), 'orange': (1, .19, .008), 'amber': (1, .26, .004), 'green': (.03, 1, .10), 'cyan': (.01, .62, 1), 'teal': (0, .80, .72),
       'blue': (.02, .09, 1), 'violet': (.24, .03, 1), 'magenta': (1, .02, .62), 'white': (1, .9, .78)}


def light_profile():
    """The section again, with as few corners as it looks right with: (y, z) and the way each faces."""
    h, e = math.pi / 2, 0.0022
    yc = T.HALF - T.CORNER
    zc = T.FLOOR - math.sqrt((T.FLOOR - T.CORNER) ** 2 - yc ** 2)
    phi = math.asin(yc / (T.FLOOR - T.CORNER))
    p, n = [], []

    def arc(cy, cz, r, a0, a1, k, s=1):
        for a in np.linspace(a0, a1, k):
            p.append((cy + r * math.cos(a), cz + r * math.sin(a)))
            n.append((s * math.cos(a), s * math.sin(a)))
    arc(T.OUT - e, T.BASE + e, e, -h, 0, 3)
    arc(T.OUT - e, T.RIM - e, e, 0, h, 3)
    arc(T.HALF + e, T.RIM - e, e, h, 2 * h, 3)
    arc(yc, zc, T.CORNER, 0, -(h - phi), 5, -1)
    arc(0, T.FLOOR, T.FLOOR, -h + phi * .6, -h - phi * .6, 4, -1)
    arc(-yc, zc, T.CORNER, -h - phi, -2 * h, 5, -1)
    arc(-T.HALF - e, T.RIM - e, e, 0, h, 3)
    arc(-T.OUT + e, T.RIM - e, e, h, 2 * h, 3)
    arc(-T.OUT + e, T.BASE + e, e, 2 * h, 3 * h, 3)
    return np.array(p), np.array(n)


def mesh(name, mirror):
    """Corners (pos 3, tangent 3, left 3, q 2, n 3, zone 1) and triangles of a module, and how many zones it has."""
    prof, pn = light_profile()
    m = len(prof)
    vs, ix, zone = [], [], 0
    for sp in T.spans(name, mirror):
        zs = sp.zones()
        k = max(6, int(sp.length / 0.03))
        bev = 0.0016
        s = np.r_[0, bev, np.linspace(bev, sp.length - bev, k)[1:-1], sp.length - bev, sp.length]
        p, t, l, u = sp.at(s)
        base = sum(len(v) for v in vs)
        z = zone + np.interp(s, [0, sp.length], [0, len(zs)])
        for i in range(len(s)):
            tilt = -1.0 if i == 0 else 1.0 if i == len(s) - 1 else 0.0
            q = prof - (pn * bev if tilt else 0)
            nn = np.c_[np.full(m, tilt), pn]
            v = p[i] + q[:, :1] * l[i] + q[:, 1:] * u[i]
            vs.append(np.c_[v, np.tile(t[i], (m, 1)), np.tile(l[i], (m, 1)), q, nn, np.full(m, z[i])])
        for i in range(len(s) - 1):
            for j in range(m):
                a, b = base + i * m + j, base + i * m + (j + 1) % m
                ix += [a, b, a + m, b, b + m, a + m]
        zone += len(zs)
    return np.concatenate(vs).astype('f4'), np.array(ix, 'i4'), zone


def look_at(eye, at, lens, w=W, h=H):
    f = np.array(at) - eye
    f /= np.linalg.norm(f)
    r = np.cross(f, [0, 0, 1.0])
    r /= np.linalg.norm(r)
    u = np.cross(r, f)
    v = np.eye(4)
    v[0, :3], v[1, :3], v[2, :3] = r, u, -f
    v[:3, 3] = -v[:3, :3] @ eye
    near, far, fx = 0.03, 40.0, lens / 18.0
    p = np.zeros((4, 4))
    p[0, 0], p[1, 1], p[2, 2], p[2, 3], p[3, 2] = fx, fx * w / h, -(far + near) / (far - near), -2 * far * near / (far - near), -1
    return p @ v


def source(name):
    head = '#version 330\n'
    return head + (re.sub('precision .*;', '', open(f'{SHADERS}/light.glsl').read()) if name.endswith('.frag') else '') + re.sub('precision .*;', '', open(f'{SHADERS}/{name}').read())


def hero():
    src = open(os.path.join(HERE, 'hero.py')).read()
    def got(n, end): return ast.literal_eval(re.search(n + r' = (\[.*?' + end + ')', src, re.S)[1])
    return got('COURSE', r'\)\]'), got('HUES', r'\]\]'), got('LEVEL', r'\]')


def main():
    course, hues, level = hero()
    on = 11
    drop = -sum(T.exit_frame(n, m)[0][2] for n, m in course)
    laid = T.chain(course, (0, 0, drop + .10), math.radians(-90))
    ctx = moderngl.create_standalone_context(require=330)
    body = ctx.program(vertex_shader=source('body.vert'), fragment_shader=source('body.frag'))
    ball = ctx.program(vertex_shader=source('marble.vert'), fragment_shader=source('marble.frag'))
    zones, first, meshes = [], [], {}
    for i, (n, m, o, h) in enumerate(laid):
        if (n, m) not in meshes:
            v, ix, k = mesh(n, m)
            vao = ctx.vertex_array(body, [(ctx.buffer(v.tobytes()), '3f 3f 3f 2f 3f 1f', 'aPos', 'aTan', 'aLeft', 'aQ', 'aN', 'aZone')], ctx.buffer(ix.tobytes()))
            meshes[n, m] = vao, k
        first.append(len(zones))
        for z in range(meshes[n, m][1]):
            zones.append(np.array(RGB[hues[i][min(z, len(hues[i]) - 1)]]) * level[i] / 20)
    ring = np.zeros((512, 4), 'f4')
    ring[:len(zones), :3] = zones
    tex = ctx.texture((512, 1), 4, ring.tobytes(), dtype='f4')
    tex.filter = moderngl.LINEAR, moderngl.LINEAR
    n, m, o, h = laid[on]
    sp = T.spans(n, m)[0]
    k = int(len(sp.p) * .45)
    c = T.placed(sp.ball[k:k + 1], o, h)[0]
    a = h - math.radians(22)
    f, l = np.array([math.cos(a), math.sin(a), 0]), np.array([-math.sin(a), math.cos(a), 0])
    eye = c + f * .54 - l * .64 + [0, 0, .175]
    view = look_at(eye, c - f * .08 + l * .12 + [0, 0, .135], 32)
    fbo = ctx.framebuffer(ctx.renderbuffer((W, H), 4, samples=4), ctx.depth_renderbuffer((W, H), samples=4))
    out = ctx.simple_framebuffer((W, H))
    fbo.use()
    ctx.clear(0.012, 0.010, 0.012, 1)
    tex.use(0)
    ctx.enable(moderngl.DEPTH_TEST | moderngl.BLEND)
    ctx.blend_func = moderngl.SRC_ALPHA, moderngl.ONE_MINUS_SRC_ALPHA
    body['uSolid'].value = .46
    for prog in (body, ball):
        prog['uView'].write(view.T.astype('f4').tobytes())
        prog['uEye'].value = tuple(eye)
        if 'uZones' in prog:
            prog['uZones'].value = 0
    ball['uBall'].value, ball['uRadius'].value = tuple(c), T.R
    t, lf = T.placed(sp.t[k:k + 1], np.zeros(3), h)[0], T.placed(sp.l[k:k + 1], np.zeros(3), h)[0]
    ball['uTan'].value, ball['uLeft'].value = tuple(t), tuple(lf)
    ball['uHere'].value = first[on] + .9
    key = f * .5 - l * .9 + [0, 0, .9]
    ball['uKey'].value = tuple(key / np.linalg.norm(key))
    cx, sx, cy, sy, cz, sz = (g(x) for x in (.4, 1.2, .2) for g in (math.cos, math.sin))
    rot = np.array([[cz, -sz, 0], [sz, cz, 0], [0, 0, 1]]) @ np.array([[cy, 0, sy], [0, 1, 0], [-sy, 0, cy]]) @ np.array([[1, 0, 0], [0, cx, -sx], [0, sx, cx]])
    ball['uTurn'].write(rot.astype('f4').tobytes())      # column order of the transpose: world to marble
    quad = ctx.vertex_array(ball, [(ctx.buffer(np.array([-1, -1, 1, -1, -1, 1, 1, 1], 'f4').tobytes()), '2f', 'aCorner')])
    quad.render(moderngl.TRIANGLE_STRIP)
    ctx.blend_func = moderngl.ONE, moderngl.ONE_MINUS_SRC_ALPHA
    fbo.depth_mask = False
    ctx.enable(moderngl.CULL_FACE)
    order = sorted(range(len(laid)), key=lambda i: -np.linalg.norm(laid[i][2] - eye))
    for i in order:
        n, m, o, h = laid[i]
        pl = np.eye(4)
        pl[:2, :2] = [[math.cos(h), -math.sin(h)], [math.sin(h), math.cos(h)]]
        pl[:3, 3] = o
        body['uPlace'].write(pl.T.astype('f4').tobytes())
        body['uZone'].value = float(first[i])
        meshes[n, m][0].render()
    ctx.copy_framebuffer(out, fbo)
    im = Image.frombytes('RGB', (W, H), out.read(components=3)).transpose(Image.FLIP_TOP_BOTTOM)
    im.save(sys.argv[1])
    if len(sys.argv) > 2:
        two = Image.new('RGB', (W, 2 * H))
        two.paste(Image.open(sys.argv[2]).convert('RGB'), (0, 0))
        two.paste(im, (0, H))
        two.resize((W * 2 // 3, 2 * H * 2 // 3)).save(sys.argv[1].replace('.png', '_beside.jpg'), quality=90)
    print(sum(len(mesh(n, m)[1]) for n, m in meshes) // 3, 'triangles in', len(meshes), 'kinds')


if __name__ == '__main__':
    main()
