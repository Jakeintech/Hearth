"""Checks every module of the kit. Usage: python3 check_kit.py [North Star manifest.json]. Needs numpy."""
import json
import sys
from collections import Counter

import numpy as np

import track as T

old = {p['id']: p for p in json.load(open(sys.argv[1]))['parts']} if len(sys.argv) > 1 else {}
bad, zones = [], 0
print(f"{'module':15} {'m':>5} {'drop':>5} zones {'slope':>5} {'sag r':>6} {'crest r':>7} {'wall gap':>8} {'was inside':>10} {'anchor':>7}")
for name in T.MODULES:
    drop = worst = 0
    sag = crest = 9.0
    gap = 9.0
    z = length = sunk = 0
    for mirror in (1, -1):
        for sp in T.spans(name, mirror):
            v, f, n, kind = T.body(sp)
            edges = Counter()
            vol = 0.0
            for q in f:
                for a, b in zip(q, q[1:] + q[:1]):
                    edges[(a, b)] += 1
                for i in range(1, len(q) - 1):
                    vol += np.dot(v[q[0]], np.cross(v[q[i]], v[q[i + 1]])) / 6
            closed = all(c == 1 and edges.get((b, a)) == 1 for (a, b), c in edges.items())
            if not closed or vol <= 0:
                bad.append(f'{name}: body is not a closed solid')
            # The strip and its slot stay inside the acrylic, with the slot's air all round.
            for side in (1, -1):
                for a, b in sp.zones():
                    sv, sf, _ = T.strip(sp, side, a, b)
                    if a < T.END_CAP or b > sp.length - T.END_CAP:
                        bad.append(f'{name}: a strip leaves its slot')
            # Curvature up and down: the marble must fit the sags, the walls must not fold.
            dt = np.diff(sp.t, axis=0) / np.diff(sp.arc)[:, None]
            k = (dt * (sp.u[1:] + sp.u[:-1]) / 2).sum(1)
            if k.max() > 1e-6: sag = min(sag, 1 / k.max())
            if k.min() < -1e-6: crest = min(crest, -1 / k.min())
            k = np.abs((dt * (sp.l[1:] + sp.l[:-1]) / 2).sum(1)).max()
            if k > 1 / (T.OUT + 0.01): bad.append(f'{name}: the side walls fold')
            worst = max(worst, np.degrees(np.arcsin(-sp.t[:, 2])).max())
            if np.diff(sp.p[:, 2]).max() > 1e-6: bad.append(f'{name}: runs uphill')
            # How near the marble, resting in the middle, comes to any groove floor but where it rests.
            s = np.arange(0.0, sp.length, 0.01)
            c = np.stack([np.interp(s, sp.arc, sp.ball[:, i]) for i in range(3)], 1)
            near = np.sqrt(((c[:, None] - sp.p[None]) ** 2).sum(2)).min(1)
            if near.min() < T.R - 0.0006: bad.append(f'{name}: the marble sinks {1e3 * (T.R - near.min()):.1f} mm in')
            sunk = max(sunk, (T.R * (1 - np.abs(np.sqrt(1 - sp.t[:, 2] ** 2)))).max())
            if mirror == 1:
                z += len(sp.zones()); length += sp.length
    if sag < T.RIM + 0.005 or crest < -T.BASE: bad.append(f'{name}: too tight, sag {sag:.3f} crest {crest:.3f}')
    e, yaw = T.exit_frame(name)
    off = np.linalg.norm(e - np.array(old[name]['exit']['position_zup_m'])) if old else float('nan')
    if old and (off > 1e-5 or abs(yaw - old[name]['exit']['yaw_rad']) > 1e-5): bad.append(f'{name}: its exit moved {off}')
    first, last = T.spans(name)[0], T.spans(name)[-1]
    for end, t in (('entry', first.t[0]), ('exit', last.t[-1])):
        if abs(t[2]) > 2e-3: bad.append(f'{name}: its {end} is not level ({t[2]:.4f})')
    zones += z
    print(f'{name:15} {length:5.2f} {-e[2]:5.2f} {z:5d} {worst:4.0f}° {min(sag, 9):6.2f} {min(crest, 9):7.2f} {T.HALF - T.R:8.3f} {1e3 * sunk:7.0f} mm {1e3 * off:4.1f} mm')
print(zones, 'zones,', 2 * zones, 'strips')
print('\n'.join(sorted(set(bad))) or 'all 22 modules pass')
sys.exit(bool(bad))
