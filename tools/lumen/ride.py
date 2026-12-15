"""The marble's run down a course, worked out from gravity alone.

A solid ball that rolls without slipping: along the path gravity pulls it with 5/7 of its strength on the slope, and rolling
resistance takes a little back. Sideways it swings in the curved floor of the groove and leans on a wall when a turn asks
for more than the bank gives. Over a gap it flies: from the speed it really has, to where it really comes down. Nothing is
timed or placed by hand. If the marble does not reach the far side, the run fails.
"""
import math

import numpy as np

import track as T

ROLL = 0.065           # rolling resistance. Glass on acrylic has nearer 0.01; this is as if the groove were lined with something soft, and it
                       # is what lets a run go on for a whole song without racing away
SWAY = 5.0             # how fast the sideways swing dies down, 1/s
SIDE = T.HALF - T.R    # room to each side
G = T.G


class Fails(Exception):
    pass


def lay(course, origin=(0, 0, 0), heading=0.0):
    """The spans of a course in the world: a list of dicts with the points, the frame and where each came from."""
    out = []
    for i, (n, m, o, h) in enumerate(T.chain(course, origin, heading)):
        for j, sp in enumerate(T.spans(n, m)):
            turn = lambda a: T.placed(a, np.zeros(3), h)  # noqa: E731
            out.append(dict(module=i, name=n, mirror=m, span=j, origin=o, heading=h, sp=sp, p=T.placed(sp.p, o, h), t=turn(sp.t), l=turn(sp.l), u=turn(sp.u), arc=sp.arc))
    return out


def _look(a, s):
    """Point and frame of span [a] at arc length [s]."""
    arc = a['arc']
    step = arc[1]
    j = min(max(int(s / step), 0), len(arc) - 2)
    f = s / step - j
    return (a[q][j] * (1 - f) + a[q][j + 1] * f for q in 'ptlu'), (a['t'][j + 1] - a['t'][j]) / step


def run(spans, v0, dt=1 / 2000):
    """Rolls the marble over [spans] from speed [v0].

    Returns samples as a dict of arrays, and the list of flights: the jumps, and the hops where a crest falls away faster
    than the marble does.
    """
    k = {q: [] for q in ('t', 'pos', 'vel', 'module', 'span', 's', 'spin', 'air', 'press', 'side')}
    t, v, y, vy = 0.0, v0, 0.0, 0.0
    flights, spin = [], np.zeros(3)
    i, s = 0, 0.0

    def keep(pos, vel, air, press):
        for q, x in zip(k, (t, pos, vel, spans[i]['module'], i, s, spin.copy(), air, press, y)):
            k[q].append(x)

    def fly(pos, vel):
        """From [pos] until the marble is back on the track. Returns its speed along it."""
        nonlocal t, i, s, y, vy
        start, launch, high, gap = t, float(np.linalg.norm(vel)), 0.0, False
        frm = spans[i]['name']
        while True:
            vel = vel + np.array([0, 0, -G]) * dt
            pos = pos + vel * dt
            t += dt
            a = spans[i]
            if not gap:
                (p, tan, left, up), _ = _look(a, s)
                s += float((pos - p) @ tan)
                if s >= a['arc'][-1]:
                    if i + 1 == len(spans):
                        raise Fails('it flies off the end')
                    if spans[i + 1]['span'] == 0:
                        s -= a['arc'][-1]
                        i += 1
                    else:
                        gap = True
            if gap:
                b = spans[i + 1]
                on = float((pos - b['p'][0]) @ b['t'][0])
                if on < 0:
                    if pos[2] < b['p'][0][2] + 0.5 * T.R:
                        raise Fails(f'{frm}: falls short of the far side ({launch:.2f} m/s)')
                    keep(pos, vel, True, 0.0)
                    continue
                if (pos - b['p'][0]) @ b['u'][0] < T.R - 0.004:
                    raise Fails(f'{frm}: hits the edge of the far side ({launch:.2f} m/s)')
                i, s, gap = i + 1, on, False
            (p, tan, left, up), _ = _look(spans[i], s)
            clear = float((pos - p) @ up) - T.R
            side = float((pos - p) @ left)
            high = max(high, clear)
            if high > 0.10 and t - start > 0.6:
                raise Fails(f'{frm}: flies too far')
            if clear <= 0 and vel @ up < 0:
                hit = float(-vel @ up)
                if hit > 0.9:
                    raise Fails(f'{frm}: lands too hard ({hit:.2f} m/s)')
                y = float(np.clip(side, -SIDE, SIDE))
                vy = float(vel @ left) * 0.3
                flights.append(dict(module=spans[i]['module'], start=start, end=t, launch=launch, hit=hit, high=high))
                return float(vel @ tan)
            y = side
            keep(pos, vel, True, 0.0)

    while True:
        a = spans[i]
        if s >= a['arc'][-1]:
            if i + 1 == len(spans):
                break
            if spans[i + 1]['span'] > 0:
                v = fly(k['pos'][-1].copy(), a['t'][-1] * v)
                continue
            s -= a['arc'][-1]
            i += 1
            continue
        (p, tan, left, up), bend = _look(a, s)
        press = G * up[2] + v * v * float(bend @ up)                 # what holds it to the floor
        aside = -G * left[2] - v * v * float(bend @ left)            # what pushes it sideways
        if press <= 0:
            v = fly(p + up * T.R + left * y, tan * v + left * vy)
            continue
        v += dt * 5 / 7 * (-G * tan[2] - ROLL * press)
        if v < 0.25:
            raise Fails(f"{a['name']}: stops")
        vy += dt * (5 / 7 * aside - 5 / 7 * press * y / (T.FLOOR - T.R) - SWAY * vy)
        y += dt * vy
        if abs(y) > SIDE:
            y, vy = math.copysign(SIDE, y), -0.2 * vy
        lift = (T.FLOOR - T.R) - math.sqrt((T.FLOOR - T.R) ** 2 - y * y)
        spin = np.cross(up, tan) * v / T.R
        keep(p + up * (T.R + lift) + left * y, tan * v, False, press)
        s += v * dt
        t += dt
    return {q: np.array(x) for q, x in k.items()}, flights


if __name__ == '__main__':
    # What speeds each module takes, followed by a level piece to land on.
    for name in T.MODULES:
        ok, why = [], {}
        for v in np.arange(0.4, 4.01, 0.1):
            try:
                r, fl = run(lay([(name, 1), ('rest_coast', 1)]), v, 1 / 1000)
                end = np.linalg.norm(r['vel'][np.argmax(r['module'] == 1)])
                ok.append((v, end, fl))
            except Fails as e:
                why[round(v, 1)] = str(e)
        if not ok:
            print(f'{name:15} no speed works: {why[1.5]}')
            continue
        hops = [v for v, _, fl in ok if any(f['high'] > 0.002 for f in fl)]
        worst = max((f['hit'] for _, _, fl in ok for f in fl), default=0)
        print(f'{name:15} {ok[0][0]:.1f} to {ok[-1][0]:.1f} m/s; 1.5 in, {min(ok, key=lambda q: abs(q[0] - 1.5))[1]:.2f} out;'
              f" {'leaves the floor from %.1f' % hops[0] if hops else 'never leaves the floor'}; hardest landing {worst:.2f} m/s"
              + (f'; else {sorted(set(q.split(" (")[0].split(": ")[1] for q in why.values()))}' if why else ''))
