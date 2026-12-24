# -*- coding: utf-8 -*-
"""
Recompute every derived number in docs/physics.md from the formulas, so a reader can check them
and play with them instead of taking them on trust.

    python tools/physics_numbers.py              print the tables
    python tools/physics_numbers.py --svg DIR    also draw the charts into DIR (docs/img)

Standard library only. The formulas here are the ones in src/fpv/Quad.java and src/fpv/Rates.java;
if you change one there, change it here, and the asserts at the bottom say whether the document's
numbers still hold.
"""
import math
import os
import sys

G, RHO = 9.81, 1.225
RIM_UP = 0.016              # Quad.RIM_UP: how far over the centre the discs stand


def rotor_r(mass):
    """Quad.rotorR: 63.5 mm on a 650 g five inch, growing as the cube root of the weight."""
    return 0.0635 * (max(0.01, mass) / 0.65) ** (1 / 3)


def induced_v(thrust, r):
    """Quad.inducedV: momentum theory, four discs. v_h = sqrt(T / (2 rho A)), A = 4 pi R^2."""
    return math.sqrt(max(0.0, thrust) / (8 * RHO * math.pi * r * r))


def glauert(v_side, vh):
    """Induced speed in edgewise flight (Glauert), as the wake puffs are born with."""
    return math.sqrt(max(0.0, (-v_side ** 2 + math.sqrt(v_side ** 4 + 4 * vh ** 4)) / 2))


def smooth(a, b, v):
    t = max(0.0, min(1.0, (v - a) / (b - a)))
    return t * t * (3 - 2 * t)


def vrs(axial, side, vi):
    """Quad.sub: how deep in the vortex ring, 0..1 (Johnson's boundaries in shares of v)."""
    x = axial / vi
    return smooth(0.2, 0.45, x) * (1 - smooth(1.5, 2.0, x)) * max(0.0, 1 - side ** 2 / (0.95 * vi) ** 2)


def ground_ours(h, r, effect=0.18):
    reach = 2.4 * r
    return 1 + effect * (1 - h / reach) if 0 <= h < reach else 1.0


def ground_cheeseman(z, r):
    """Cheeseman and Bennett (1955), one rotor: T/T0 = 1 / (1 - (R / 4z)^2)."""
    k = (r / (4 * z)) ** 2
    return 1 / (1 - k) if k < 1 else float('inf')


def ceiling(overhead, r):
    """Sanchez-Cuevas' fit, as Quad.sub has it: z is from the discs to the ceiling."""
    z = max(0.005, overhead - RIM_UP)
    return 1 / max(0.6, 1 - (r / (z + 0.0378)) ** 2 / 6.924)


def wake_tau(r, vh, wind=0.0, turbulence=0.7, life=1.0):
    """Quad.wake: how long a puff takes to slow by e."""
    return life * 68 * r / max(0.5, vh) / (1 + turbulence * min(1, wind / 4.0))


def vortex_sink(thrust, speed, span=0.25):
    """Classic wing-wake estimate of how fast the trailing pair sinks: w = T / (2 pi rho V b^2)."""
    return thrust / (2 * math.pi * RHO * speed * span ** 2)


def throttle(x, mid=0.5, expo=0.0, limit=100.0):
    """Rates.Profile.throttle: Betaflight's throttle curve."""
    x = max(0.0, min(1.0, x))
    t = x - mid
    span = 1 - mid if t > 0 else mid
    out = x if span <= 1e-9 else mid + t * (1 - expo + expo * t * t / (span * span))
    return max(0.0, min(1.0, out)) * limit / 100


def table(title, head, rows):
    print('\n' + title)
    w = [max(len(str(c)) for c in col) for col in zip(head, *rows)]
    for r in [head] + rows:
        print('  ' + '  '.join(str(c).rjust(n) for c, n in zip(r, w)))


def main():
    five, whoop = 0.65, 0.03
    craft = [('5" 650 g', five), ('whoop 30 g', whoop), ('7" 1.2 kg', 1.2)]

    table('Propeller and induced speed hanging still', ['craft', 'R mm', 'v_h m/s', 'wake tau s'],
          [[n, '%.1f' % (rotor_r(m) * 1000), '%.2f' % induced_v(m * G, rotor_r(m)),
            '%.2f' % wake_tau(rotor_r(m), induced_v(m * G, rotor_r(m)))] for n, m in craft])

    r5 = rotor_r(five)
    vh5 = induced_v(five * G, r5)
    table('Vortex ring on a 5" hanging still (Johnson, shares of v_h)', ['share', 'm/s', 'what'],
          [['0.20', '%.1f' % (0.2 * vh5), 'starts to be felt'],
           ['0.45', '%.1f' % (0.45 * vh5), 'the whole of it'],
           ['1.50', '%.1f' % (1.5 * vh5), 'starts to leave'],
           ['2.00', '%.1f' % (2.0 * vh5), 'windmill state, clean'],
           ['0.95 sideways', '%.1f' % (0.95 * vh5), 'blown away by flying out']])

    table('How deep in the ring, 5" at hover thrust', ['sink m/s'] + ['side %d' % s for s in (0, 3, 6, 9)],
          [['%d' % d] + ['%.2f' % vrs(d, s, vh5) for s in (0, 3, 6, 9)] for d in (1, 2, 3, 5, 8, 11, 13, 15)])

    table('Ground: ours against Cheeseman-Bennett, 5"', ['height cm', 'ours', 'C-B'],
          [['%d' % (h * 100), '%.3f' % ground_ours(h, r5), '%.3f' % ground_cheeseman(h + RIM_UP, r5)]
           for h in (0.04, 0.06, 0.08, 0.10, 0.15, 0.20)])
    table('Ground reach, 2.4 R', ['craft', 'reach cm'],
          [[n, '%.1f' % (2.4 * rotor_r(m) * 100)] for n, m in craft])

    table('Ceiling (Sanchez-Cuevas fit), 5"', ['discs to ceiling cm', 'thrust x'],
          [['%d' % (z * 100), '%.3f' % ceiling(z + RIM_UP, r5)] for z in (0.02, 0.05, 0.10, 0.20)])

    table('Induced speed flying edgewise (Glauert), 5" at hover thrust', ['speed m/s', 'v_i m/s'],
          [['%d' % v, '%.2f' % glauert(v, vh5)] for v in (0, 5, 10, 20, 30)])
    table('How fast the wake sinks in flight, 5" (w = T / 2 pi rho V b^2, b = 0.25 m)', ['speed m/s', 'w m/s'],
          [['%d' % v, '%.2f' % vortex_sink(five * G, v)] for v in (5, 10, 20, 30)])
    table('Lift lost to air coming down through the discs, 5" at hover', ['down m/s', 'lift lost %'],
          [['%d' % d, '%.1f' % (100 * min(0.5, d / (3.7 * vh5)))] for d in (1, 2, 3, 5)])

    table('Throttle curve', ['stick', 'plain', 'expo 1', 'mid 0.3 expo 0.5', 'limit 80'],
          [['%.2f' % x, '%.3f' % throttle(x), '%.3f' % throttle(x, expo=1), '%.3f' % throttle(x, 0.3, 0.5),
            '%.3f' % throttle(x, limit=80)] for x in (0, 0.25, 0.5, 0.75, 1)])

    # The document's numbers. If a formula changes and one of these breaks, fix the document too.
    assert abs(vh5 - 7.2) < 0.1, vh5
    assert abs(rotor_r(whoop) * 1000 - 23) < 0.5
    assert abs(wake_tau(r5, vh5) - 0.6) < 0.05
    assert abs(ground_ours(0, rotor_r(whoop)) - 1.18) < 1e-9 and ground_ours(0.10, rotor_r(whoop)) == 1
    assert abs(ceiling(0.10 + RIM_UP, r5) - 1.03) < 0.01 and abs(ceiling(0.05 + RIM_UP, r5) - 1.08) < 0.01
    assert abs(vortex_sink(five * G, 10) - 1.3) < 0.05 and abs(vortex_sink(five * G, 20) - 0.66) < 0.05
    assert abs(throttle(0.75, expo=1) - 0.5625) < 1e-9 and throttle(1, limit=80) == 0.8

    if '--svg' in sys.argv:
        out = sys.argv[sys.argv.index('--svg') + 1]
        os.makedirs(out, exist_ok=True)
        xs = [i / 100 for i in range(0, 41)]
        chart(os.path.join(out, 'ground-ceiling.svg'), 'Ground and ceiling effect, 5"', 'distance, cm', 'thrust ×',
              [('ground, ours', [(x * 100, ground_ours(x, r5)) for x in xs]),
               ('ground, Cheeseman-Bennett', [(x * 100, min(1.5, ground_cheeseman(x + RIM_UP, r5))) for x in xs]),
               ('ceiling, Sanchez-Cuevas', [(x * 100, ceiling(x + RIM_UP, r5)) for x in xs])],
              (0, 40), (0.95, 1.35))
        sinks = [i / 10 for i in range(0, 181)]
        chart(os.path.join(out, 'vortex-ring.svg'), 'Vortex ring state, hovering 5"', 'descent along the thrust axis, m/s',
              'depth 0..1', [('%d m/s sideways' % s, [(d, vrs(d, s, vh5)) for d in sinks]) for s in (0, 3, 5, 6)],
              (0, 18), (0, 1.05))
        ts = [i / 50 for i in range(0, 151)]
        chart(os.path.join(out, 'wake-puff.svg'), 'Wake puff: flow velocity', 'age, s', 'm/s',
              [(n, [(t, induced_v(m * G, rotor_r(m)) * math.exp(-t / wake_tau(rotor_r(m), induced_v(m * G, rotor_r(m)))))
                    for t in ts]) for n, m in craft[:2]] +
              [('5" in a 4 m/s wind', [(t, vh5 * math.exp(-t / wake_tau(r5, vh5, wind=4))) for t in ts])],
              (0, 3), (0, 8))
        print('\ncharts in ' + out)


COLOURS = ['#2a6fdb', '#d9480f', '#2b8a3e', '#862e9c']


def chart(path, title, xlabel, ylabel, series, xr, yr):
    """A plain line chart as SVG, no libraries: what GitHub shows inline in the document."""
    W, H, L, B, T, R = 640, 380, 60, 50, 36, 20
    px = lambda x: L + (x - xr[0]) / (xr[1] - xr[0]) * (W - L - R)
    py = lambda y: H - B - (min(max(y, yr[0]), yr[1]) - yr[0]) / (yr[1] - yr[0]) * (H - B - T)
    s = ['<svg xmlns="http://www.w3.org/2000/svg" width="%d" height="%d" font-family="sans-serif" font-size="12">' % (W, H),
         '<rect width="100%" height="100%" fill="white"/>',
         '<text x="%d" y="22" font-size="15" font-weight="bold">%s</text>' % (L, title)]
    for i in range(6):
        x = xr[0] + (xr[1] - xr[0]) * i / 5
        y = yr[0] + (yr[1] - yr[0]) * i / 5
        s.append('<line x1="%.1f" y1="%d" x2="%.1f" y2="%d" stroke="#eee"/>' % (px(x), T, px(x), H - B))
        s.append('<line x1="%d" y1="%.1f" x2="%d" y2="%.1f" stroke="#eee"/>' % (L, py(y), W - R, py(y)))
        s.append('<text x="%.1f" y="%d" text-anchor="middle">%g</text>' % (px(x), H - B + 16, round(x, 2)))
        s.append('<text x="%d" y="%.1f" text-anchor="end">%g</text>' % (L - 6, py(y) + 4, round(y, 2)))
    s.append('<rect x="%d" y="%d" width="%d" height="%d" fill="none" stroke="#999"/>' % (L, T, W - L - R, H - B - T))
    s.append('<text x="%d" y="%d" text-anchor="middle">%s</text>' % ((L + W - R) // 2, H - 12, xlabel))
    s.append('<text x="14" y="%d" text-anchor="middle" transform="rotate(-90 14 %d)">%s</text>' % ((T + H - B) // 2, (T + H - B) // 2, ylabel))
    for i, (name, pts) in enumerate(series):
        c = COLOURS[i % len(COLOURS)]
        s.append('<polyline fill="none" stroke="%s" stroke-width="2" points="%s"/>'
                 % (c, ' '.join('%.1f,%.1f' % (px(x), py(y)) for x, y in pts)))
        s.append('<rect x="%d" y="%d" width="14" height="3" fill="%s"/>' % (W - R - 210, T + 12 + 18 * i, c))
        s.append('<text x="%d" y="%d">%s</text>' % (W - R - 190, T + 17 + 18 * i, name))
    s.append('</svg>')
    with open(path, 'w', encoding='utf-8') as f:
        f.write('\n'.join(s) + '\n')


if __name__ == '__main__':
    main()
