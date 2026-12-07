# -*- coding: utf-8 -*-
"""The drones' models in every colour of propeller and motor (DVD 28.11.2026: independent, 7 x 7).

    python tools/looks.py      writes mod/42/media/scripts/VFPVDrone_looks.txt

A model in the game is one mesh and one texture, so a colour is a model of its own: each of the
drone models below, and each model of a drone on a backpack, again with the modeller's atlas for
that pair, fpv_drone_p<prop>_m<motor>.png (fpv_back_... on a bag). Named <model>_p<prop>_m<motor>,
which is what VFPVDrone.dress and VFPV_Wear ask for.
"""
import io, os, re

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..')
SCRIPTS = os.path.join(ROOT, 'mod/42/media/scripts')
COLORS = ['black', 'grey', 'white', 'blue', 'green', 'red', 'orange']
# The drone models VFPVDrone.look names, on the floor and in the hand.
LOOKS = ['VFPVBleatley', 'VFPVBleatleyKamikaze', 'VFPVBleatleyBare', 'VFPVTablas', 'VFPVTablasBare',
         'VFPVPillBody', 'VFPVPillBodyBare', 'VFPVDelivery7', 'VFPVDelivery7Bare',
         'VFPVDelivery7Charged']
WANTED = set(l + s for l in LOOKS for s in ('Parked', 'Held'))
# The Delivery's lunchbox in the game's other two colours (DVD 06.12.2026): the modeller's
# <mesh>_<body> has the lid's UV on that colour's square of the same atlas. <model>_b<body>, then
# the propeller and motor colours after it, as VFPVDrone.colorTail names them.
BODIES = ['blue', 'pink']


def blocks():
    text = ''
    for f in sorted(os.listdir(SCRIPTS)):
        if f.endswith('.txt') and f != 'VFPVDrone_looks.txt':
            text += io.open(os.path.join(SCRIPTS, f), encoding='utf-8').read()
    for m in re.finditer(r'(?ms)^    model (\w+)\s*\{(.*?)^    \}', text):
        yield m.group(1), m.group(2)


def main():
    out = ['/* Written by tools/looks.py - the drones in every propeller and motor colour. Do not edit. */',
           'module Base', '{']
    made = 0
    for name, body in blocks():
        back = name.startswith('VFPVBack_')
        if not back and name not in WANTED:
            continue
        atlas = 'fpv/fpv_back' if back else 'fpv/fpv_drone'
        if ('texture = %s,' % atlas) not in body:
            continue
        shapes = [(name, body)]
        if name.startswith('VFPVDelivery7'):
            for c in BODIES:
                own, n = re.subn(r'(mesh = fpv/variants/\w+),', r'\1_%s,' % c, body)
                assert n == 1, name
                out.append('    model %s_b%s\n    {%s    }' % (name, c, own))
                made += 1
                shapes.append(('%s_b%s' % (name, c), own))
        for shape, b0 in shapes:
            for p in COLORS:
                for m in COLORS:
                    b = b0.replace('texture = %s,' % atlas, 'texture = %s_p%s_m%s,' % (atlas, p, m))
                    out.append('    model %s_p%s_m%s\n    {%s    }' % (shape, p, m, b))
                    made += 1
    out.append('}')
    io.open(os.path.join(SCRIPTS, 'VFPVDrone_looks.txt'), 'w', encoding='utf-8', newline='\n').write('\n'.join(out) + '\n')
    print('wrote', made, 'models')


main()
