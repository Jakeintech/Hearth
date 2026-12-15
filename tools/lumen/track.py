"""The LUMEN track kit as numbers: 22 modules, their paths, and the solid bodies swept along them.

No Blender here, only numpy, so the checks can run anywhere. Metres, +X forward, +Y left, +Z up. A module starts at the
origin heading +X with its groove level, and ends level, so any end fits any start.

Paths, anchors, groove width and outer width are those of the North Star kit. Three things differ from it:
- The cross-section stands square to the path, not upright. Upright, the groove pinches on a slope and a marble resting on
  it would be up to 2 cm inside the acrylic.
- `downturn45` spreads its fall more evenly; as it was, its inner wall folded over itself.
- The floor of the groove is flatter (radius 0.16, not 0.085) with tight corners, as in the core kit picture. It touches a
  centred marble at the same point, so the paths stand; a marble pushed sideways moves further, see FLOOR.
"""
import math

import numpy as np

R = 0.06                 # marble
HALF = 0.085             # half the groove
OUT = 0.112              # half the body
BASE, RIM = -0.028, 0.085  # underside and top of the walls, from the bottom of the groove
FLOOR, CORNER = 0.16, 0.030
EDGE = 0.0016            # rounding of the long edges
JOINT = 0.0009           # bevel where two modules meet
STRIP_Y, STRIP_Z = 0.098, 0.025
STRIP_W, STRIP_H = 0.006, 0.009
SLOT = 0.0006            # air round a strip in its slot
END_CAP = 0.006          # solid acrylic between a slot and the end of the body
ZONE = 0.18              # about how long a zone is
ZONE_GAP = 0.003
G = 9.81


def smooth(t):
    return t * t * (3 - 2 * t)


_U = np.linspace(0, 1, 4001)
_BEND = np.clip(np.minimum(_U, 0.5 - _U) / 0.07, 0, 1) * (_U < 0.5) - np.clip(np.minimum(_U - 0.5, 1 - _U) / 0.07, 0, 1) * (_U > 0.5)
_SLOPE = np.cumsum(_BEND)
_EASY = np.cumsum(_SLOPE) / np.sum(_SLOPE)


def easy(t):
    """From 0 to 1, level at both ends, with the bend spread out evenly: a quarter gentler at its tightest than [smooth]."""
    return np.interp(t, _U, _EASY)


def _straight(length, drop, shape='smooth'):
    def f(t):
        if shape == 'dive':
            h = 10 * t ** 3 - 15 * t ** 4 + 6 * t ** 5
        elif shape == 'steps':
            k = np.minimum(np.floor(t * 3), 2)
            h = (k + smooth(t * 3 - k)) / 3
        else:
            h = smooth(t)
        return np.c_[length * t, 0 * t, -drop * h], 0 * t
    return f


def _turn(radius, deg, drop, bank, fall=smooth):
    def f(t):
        a = math.radians(deg) * t
        return np.c_[radius * np.sin(a), radius * (1 - np.cos(a)), -drop * fall(t)], -math.radians(bank) * np.sin(math.pi * t) ** 2
    return f


def _offset(length, aside, drop, bank=12):
    def f(t):
        return np.c_[length * t, aside * smooth(t), -drop * smooth(t)], math.radians(bank) * -np.sin(2 * math.pi * t) * np.sin(math.pi * t)
    return f


GAP, LAUNCH = 0.30, 1.8
_T = GAP / LAUNCH
_FALL = 0.5 * G * _T ** 2


def _catch(t):
    """The receiver of the jump: it starts along the marble's fall and levels out."""
    length, drop = 0.40, 0.18
    m0 = -(G * _T / LAUNCH) * length
    z0 = -0.12 - _FALL
    z = (2 * t ** 3 - 3 * t * t + 1) * z0 + (t ** 3 - 2 * t * t + t) * m0 + (-2 * t ** 3 + 3 * t * t) * (z0 - drop)
    return np.c_[0.50 + GAP + length * t, 0 * t, z], 0 * t


# id: (spans, heading at the exit in degrees, musical cue, fractions of the length where a note may land)
MODULES = {
    'straight_short': ([_straight(.36, .035)], 0, 'quick notes', [.5]),
    'straight_long': ([_straight(.86, .06)], 0, 'a held note or a quiet verse', [.5]),
    'note_single': ([_straight(.28, .018)], 0, 'one clear attack', [.5]),
    'note_triplet': ([_straight(.66, .09)], 0, 'triplets, a fill', [.18, .5, .82]),
    'bass_resonator': ([_straight(.48, .045)], 0, 'a low accent', [.35]),
    'sustain_bridge': ([_straight(1.05, .045)], 0, 'a pad or a long vocal', [.12, .4, .7, .92]),
    'steep_descent': ([_straight(.52, .32, 'dive')], 0, 'energy rising', [.8]),
    'deep_dive': ([_straight(.68, .52, 'dive')], 0, 'the drop', [.82]),
    'rhythm_stair': ([_straight(.92, .27, 'steps')], 0, 'three accents', [.22, .55, .88]),
    'rest_coast': ([_straight(.72, .015)], 0, 'a rest', []),
    'turn45': ([_turn(.43, 45, .05, 8)], 45, 'a small melodic turn', [.5]),
    'turn90': ([_turn(.43, 90, .07, 10)], 90, 'the end of a phrase', [.5]),
    'hairpin180': ([_turn(.46, 180, .13, 16)], 180, 'the course turning back', [.5]),
    'downturn45': ([_turn(.45, 45, .19, 14, easy)], 45, 'a quick falling figure', [.5]),
    'downturn90': ([_turn(.46, 90, .25, 17)], 90, 'a lively change of phrase', [.5]),
    'downturn180': ([_turn(.51, 180, .35, 18)], 180, 'a chorus turning back', [.5]),
    'spiral270': ([_turn(.48, 270, .56, 12)], 270, 'a long instrumental run', [.5]),
    'wide_banked90': ([_turn(.70, 90, .16, 18)], 90, 'a broad chorus sweep', [.5]),
    'slalom': ([_offset(.85, .29, .13)], 0, 'a syncopated vocal', [.35, .75]),
    'lane_change': ([_offset(.70, .19, .07)], 0, 'a change of chord', [.35, .75]),
    'down_slalom': ([_offset(.80, .31, .29)], 0, 'a quick falling phrase', [.35, .75]),
    'jump_transfer': ([_straight(.50, .12), _catch], 0, 'a rest, then an accent', [.85]),
}


class Span:
    """One solid body: the middle of its groove floor every few millimetres, with the frame that stands on it."""

    def __init__(self, f, mirror=1, step=0.007):
        t = np.linspace(0, 1, 2001)
        p, _ = f(t)
        arc = np.r_[0, np.cumsum(np.linalg.norm(np.diff(p, axis=0), axis=1))]
        n = max(24, int(arc[-1] / step))
        tt = np.interp(np.linspace(0, arc[-1], n + 1), arc, t)
        e = 1e-4
        p, bank = f(tt)
        d = f(np.minimum(tt + e, 1))[0] - f(np.maximum(tt - e, 0))[0]
        flip = np.array([1, mirror, 1])
        p, d, bank = p * flip, d * flip, bank * mirror
        self.p = p
        self.arc = np.linspace(0, arc[-1], n + 1)
        self.length = float(arc[-1])
        self.t = d / np.linalg.norm(d, axis=1)[:, None]
        left = np.cross([0, 0, 1.0], self.t)
        left /= np.linalg.norm(left, axis=1)[:, None]
        up = np.cross(self.t, left)
        c, s = np.cos(bank)[:, None], np.sin(bank)[:, None]
        self.l, self.u = left * c + up * s, up * c - left * s
        self.bank = bank

    def at(self, s):
        """Point and frame at arc length [s] (an array)."""
        def k(a):
            return np.stack([np.interp(s, self.arc, a[:, i]) for i in range(3)], 1)
        t, l = k(self.t), k(self.l)
        t /= np.linalg.norm(t, axis=1)[:, None]
        l -= t * (t * l).sum(1)[:, None]
        l /= np.linalg.norm(l, axis=1)[:, None]
        return k(self.p), t, l, np.cross(t, l)

    @property
    def ball(self):
        return self.p + R * self.u

    def zones(self):
        """Where each zone of the two strips starts and ends."""
        a, b = END_CAP + SLOT, self.length - END_CAP - SLOT
        n = max(1, round(self.length / ZONE))
        w = (b - a) / n
        return [(a + i * w + (ZONE_GAP / 2 if i else 0), a + (i + 1) * w - (ZONE_GAP / 2 if i < n - 1 else 0)) for i in range(n)]


def spans(name, mirror=1, step=0.007):
    return [Span(f, mirror, step) for f in MODULES[name][0]]


def exit_frame(name, mirror=1):
    """Where a module ends, and how far it has turned, in radians."""
    return spans(name, mirror)[-1].p[-1], mirror * math.radians(MODULES[name][1])


def _arc(cy, cz, r, a0, a1, n):
    a = np.linspace(a0, a1, n)
    return np.c_[cy + r * np.cos(a), cz + r * np.sin(a)], np.c_[np.cos(a), np.sin(a)]


def body_profile():
    """The section, anticlockwise seen from the front end looking back (y left, z up), and which way each point faces."""
    pts, nrm = [], []

    def add(p, n):
        pts.append(p)
        nrm.append(n)

    h = math.pi / 2
    add(*_arc(OUT - EDGE, BASE + EDGE, EDGE, -h, 0, 5))
    add(*_arc(OUT - EDGE, RIM - EDGE, EDGE, 0, h, 5))
    add(*_arc(HALF + EDGE, RIM - EDGE, EDGE, h, 2 * h, 5))
    yc = HALF - CORNER
    zc = FLOOR - math.sqrt((FLOOR - CORNER) ** 2 - yc ** 2)
    phi = math.asin(yc / (FLOOR - CORNER))
    p, n = _arc(yc, zc, CORNER, 0, -(h - phi), 12)
    add(p, -n)
    p, n = _arc(0, FLOOR, FLOOR, -h + phi, -h - phi, 25)
    add(p[1:-1], -n[1:-1])
    p, n = _arc(-yc, zc, CORNER, -h - phi, -2 * h, 12)
    add(p, -n)
    add(*_arc(-HALF - EDGE, RIM - EDGE, EDGE, 0, h, 5))
    add(*_arc(-OUT + EDGE, RIM - EDGE, EDGE, h, 2 * h, 5))
    add(*_arc(-OUT + EDGE, BASE + EDGE, EDGE, 2 * h, 3 * h, 5))
    return np.concatenate(pts), np.concatenate(nrm)


def box_profile(side, w, h, r):
    """A rounded box round the strip's centre line on one side."""
    q = math.pi / 2
    out = [_arc(side * STRIP_Y + sy * (w / 2 - r), STRIP_Z + sz * (h / 2 - r), r, a, a + q, 4)
           for sy, sz, a in ((1, -1, -q), (1, 1, 0), (-1, 1, q), (-1, -1, 2 * q))]
    return np.concatenate([o[0] for o in out]), np.concatenate([o[1] for o in out])


def sweep(span, profile, normals, a, b, inward=False, bevel=0.0, step=None):
    """A closed tube of [profile] along [span] from arc [a] to [b]: vertices, faces, and a normal for every corner of every face."""
    inner = span.arc[(span.arc > a + 1e-5) & (span.arc < b - 1e-5)]
    if bevel:
        inner = inner[(inner > a + bevel * 1.5) & (inner < b - bevel * 1.5)]
        s = np.r_[a, a + bevel, inner, b - bevel, b]
    else:
        s = np.r_[a, inner, b]
    p, t, l, u = span.at(s)
    m, n = len(profile), len(s)
    prof = np.repeat(profile[None], n, 0)
    if bevel:
        prof[[0, -1]] = profile - normals * bevel
    v = p[:, None] + l[:, None] * prof[..., :1] + u[:, None] * prof[..., 1:]
    nn = l[:, None] * normals[None, :, :1] + u[:, None] * normals[None, :, 1:]
    faces, norm = [], []
    for i in range(n - 1):
        tilt = 0 if not bevel or 0 < i < n - 2 else (-1 if i == 0 else 1)
        for j in range(m):
            k = (j + 1) % m
            q = [(i, j), (i + 1, j), (i + 1, k), (i, k)]       # facing out: the profile runs anticlockwise
            faces.append([x * m + y for x, y in q][::-1])
            c = [nn[x, y] + tilt * t[x] for x, y in q][::-1]
            norm += [w / np.linalg.norm(w) for w in c]
    faces.append(list(range(m)))
    norm += [-t[0]] * m
    faces.append([(n - 1) * m + j for j in range(m)][::-1])
    norm += [t[-1]] * m
    v, norm = v.reshape(-1, 3), np.array(norm)
    faces = _outward(v, faces, norm)
    if inward:
        faces, norm = _flip(faces, norm)
    return v, faces, norm


def _outward(v, faces, norm):
    """Orders the corners of each face so that it faces the way its normals do."""
    out, at = [], 0
    for f in faces:
        a = np.zeros(3)
        q = v[f]
        for i in range(1, len(f) - 1):
            a += np.cross(q[i] - q[0], q[i + 1] - q[0])
        n = norm[at:at + len(f)]
        if a @ n.sum(0) < 0:
            f = f[::-1]
            norm[at:at + len(f)] = n[::-1].copy()
        out.append(f)
        at += len(f)
    return out


def _flip(faces, norm):
    out, at = [], 0
    norm = norm.copy()
    for f in faces:
        norm[at:at + len(f)] = -norm[at:at + len(f)][::-1]
        out.append(f[::-1])
        at += len(f)
    return out, norm


def body(span):
    """The acrylic of one span with the two slots for its strips cut out of the inside, as one closed mesh.

    Returns vertices, faces, corner normals, and for each face whether it is slot wall (1) or underside (2) or neither (0).
    """
    prof, nrm = body_profile()
    v, f, n = sweep(span, prof, nrm, 0, span.length, bevel=JOINT)
    kind = []
    at = 0
    for q in f:
        c = n[at:at + len(q)].mean(0)
        at += len(q)
        mid = v[q].mean(0)
        i = np.argmin(((span.p - mid) ** 2).sum(1))
        kind.append(2 if c @ span.u[i] < -0.98 else 0)
    for side in (1, -1):
        p2, n2 = box_profile(side, STRIP_W + 2 * SLOT, STRIP_H + 2 * SLOT, 0.0014)
        v2, f2, m2 = sweep(span, p2, n2, END_CAP, span.length - END_CAP, inward=True)
        f += [[i + len(v) for i in q] for q in f2]
        kind += [1] * len(f2)
        v, n = np.concatenate([v, v2]), np.concatenate([n, m2])
    return v, f, n, kind


def strip(span, side, a, b):
    """One zone of one strip."""
    p, n = box_profile(side, STRIP_W, STRIP_H, 0.0010)
    return sweep(span, p, n, a, b)


def chain(course, origin=(0, 0, 0), heading=0.0):
    """Places modules end to end. [course] is (name, mirror) pairs; yields (name, mirror, origin, heading)."""
    at, yaw, out = np.array(origin, float), heading, []
    for name, mirror in course:
        out.append((name, mirror, at.copy(), yaw))
        e, turn = exit_frame(name, mirror)
        c, s = math.cos(yaw), math.sin(yaw)
        at = at + np.array([c * e[0] - s * e[1], s * e[0] + c * e[1], e[2]])
        yaw += turn
    return out


def placed(points, origin, heading):
    c, s = math.cos(heading), math.sin(heading)
    return points @ np.array([[c, s, 0], [-s, c, 0], [0, 0, 1]]) + origin
