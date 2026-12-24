# -*- coding: utf-8 -*-
"""The transmitter in the hands while crouched: Bip01_Prop1 of the _sneak clips put where the hands are.

    python tools/sneak_props.py          rewrites the clips, prints the hand-to-radio gap before and after
    python tools/sneak_props.py --check  changes nothing, fails if a clip is off

Crouched, the radio is drawn on Bip01_Prop1 (VFPV_Wear.lua#crouch). In the standing clips the modeller
moved that bone with the radio: on the strap at the chest, then in the hands. In the _sneak ones it was
left at the strap, 20 cm under the hands (DVD 08.12.2026: "the transmitter is not in the hand, who knows where").
So for every key of Prop1 in a _sneak clip, the standing clip of the same name at the same share of its
length says where the radio is: as near the right hand as there (held), or as near the chest (Spine1).
Between the two it is blended by how far from the held place it is. Only Prop1's keys change.

Row vectors as .x has them; a quaternion key (w, x, y, z) read as the usual matrix, used as it stands.
"""
import os, re, sys
import numpy as np

HERE = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'mod', '42', 'media', 'anims_X', 'Bob', 'FPV')
CLIPS = ['PilotActive', 'PilotIdle', 'Start', 'Stop', 'RadioTake', 'RadioPut', 'GogglesDown', 'GogglesUp']
HELD, LOOSE = 0.03, 0.08     # bone units from the held place: in the hands below the first, on the strap past the second
OFF = 0.04                   # --check: a held frame further than this from the hands is off


def load(text):
    head, anim = text.split('AnimationSet', 1)
    parent, rest, stack, depth = {}, {}, [], 0
    for m in re.finditer(r'Frame (\w+) \{|FrameTransformMatrix \{([^}]*)\}|\{|\}', head):
        if m.group(1):
            depth += 1
            parent[m.group(1)] = stack[-1][0] if stack else None
            stack.append((m.group(1), depth))
        elif m.group(2):
            rest[stack[-1][0]] = np.array([float(x) for x in re.findall(r'-?[\d.]+(?:e-?\d+)?', m.group(2))]).reshape(4, 4)
        elif m.group(0) == '{':
            depth += 1
        else:
            if stack and stack[-1][1] == depth:
                stack.pop()
            depth -= 1
    keys = {}
    for blk in anim.split('Animation {')[1:]:
        bone, d = re.search(r'\{\s*(\w+)\s*\}', blk).group(1), {}
        for k in re.finditer(r'AnimationKey \{\s*(\d);\s*\d+;(.*?);;;', blk, re.S):
            d[int(k.group(1))] = [(int(a), [float(x) for x in v.split(',')])
                                  for a, v in re.findall(r'(\d+);\d+;([^;]*);;', k.group(2) + ';;')]
        keys[bone] = d
    return dict(parent=parent, rest=rest, keys=keys)


def at(keys, t):
    best = keys[0]
    for k in keys:
        if k[0] <= t:
            best = k
    return best[1]


def rot(q):
    w, x, y, z = q
    return np.array([[1 - 2 * (y * y + z * z), 2 * (x * y - w * z), 2 * (x * z + w * y)],
                     [2 * (x * y + w * z), 1 - 2 * (x * x + z * z), 2 * (y * z - w * x)],
                     [2 * (x * z - w * y), 2 * (y * z + w * x), 1 - 2 * (x * x + y * y)]])


def quat(r):
    """The inverse of rot()."""
    w = np.sqrt(max(0.0, 1 + r[0, 0] + r[1, 1] + r[2, 2])) / 2
    x = np.copysign(np.sqrt(max(0.0, 1 + r[0, 0] - r[1, 1] - r[2, 2])) / 2, r[2, 1] - r[1, 2])
    y = np.copysign(np.sqrt(max(0.0, 1 - r[0, 0] + r[1, 1] - r[2, 2])) / 2, r[0, 2] - r[2, 0])
    z = np.copysign(np.sqrt(max(0.0, 1 - r[0, 0] - r[1, 1] + r[2, 2])) / 2, r[1, 0] - r[0, 1])
    q = np.array([w, x, y, z])
    return q / np.linalg.norm(q)


def local(a, bone, t):
    d = a['keys'].get(bone, {})
    if 0 not in d:
        return a['rest'][bone]
    m = np.eye(4)
    m[:3, :3] = np.diag(at(d[1], t) if 1 in d else [1, 1, 1]) @ rot(at(d[0], t))
    m[3, :3] = at(d[2], t) if 2 in d else a['rest'][bone][3, :3]
    return m


def world(a, bone, t):
    m, p = local(a, bone, t), a['parent'][bone]
    while p:
        m = m @ local(a, p, t)
        p = a['parent'][p]
    return m


def end(a):
    return max(k[0] for d in a['keys'].values() for l in d.values() for k in l)


def held_place():
    """Prop1 in the right hand's space while flying, standing: the radio held."""
    a = load(open(os.path.join(HERE, 'FPV_PilotActive.x')).read())
    return world(a, 'Bip01_Prop1', 0) @ np.linalg.inv(world(a, 'Bip01_R_Hand', 0))


def gap(a, t, held):
    rel = world(a, 'Bip01_Prop1', t) @ np.linalg.inv(world(a, 'Bip01_R_Hand', t))
    return float(np.linalg.norm(rel[3, :3] - held[3, :3]))


def orthonormal(m):
    u, _, vt = np.linalg.svd(m)
    return u @ vt


def fix(name, held):
    path = os.path.join(HERE, 'FPV_%s_sneak.x' % name)
    text = open(path).read()
    low, up = load(text), load(open(os.path.join(HERE, 'FPV_%s.x' % name)).read())
    span = end(up) / float(end(low) or 1)
    times = [k[0] for k in low['keys']['Bip01_Prop1'][0]]
    new = {}
    for t in times:
        tu = int(round(t * span))
        prop = world(up, 'Bip01_Prop1', tu)
        in_hand = prop @ np.linalg.inv(world(up, 'Bip01_R_Hand', tu))
        on_chest = prop @ np.linalg.inv(world(up, 'Bip01_Spine1', tu))
        d = np.linalg.norm(in_hand[3, :3] - held[3, :3])
        w = np.clip((LOOSE - d) / (LOOSE - HELD), 0, 1)
        w = w * w * (3 - 2 * w)
        a = in_hand @ world(low, 'Bip01_R_Hand', t)
        b = on_chest @ world(low, 'Bip01_Spine1', t)
        m = w * a + (1 - w) * b
        m[:3, :3] = orthonormal(m[:3, :3])
        m = m @ np.linalg.inv(world(low, low['parent']['Bip01_Prop1'], t))
        new[t] = (quat(m[:3, :3]), m[3, :3])

    head, anim = text.split('AnimationSet', 1)
    blocks = anim.split('Animation {')
    i = next(n for n, b in enumerate(blocks) if re.search(r'\{\s*Bip01_Prop1\s*\}', b))

    def key(kind, values):
        def sub(m):
            t = int(m.group(1))
            v = values(new[t]) if t in new else m.group(3)
            return '%d;%s;%s;;' % (t, m.group(2), v)
        # the last key ends in the block's ';;;': given its ';;' to be found, and that taken off again
        return lambda blk: blk.group(1) + re.sub(r'(\d+);(\d+);([^;]*);;', sub, blk.group(2) + ';;')[:-2] + blk.group(3)

    blk = blocks[i]
    blk = re.sub(r'(AnimationKey \{\s*0;\s*\d+;)(.*?)(;;;)', key(0, lambda v: ','.join('%f' % x for x in v[0])), blk, flags=re.S)
    blk = re.sub(r'(AnimationKey \{\s*2;\s*\d+;)(.*?)(;;;)', key(2, lambda v: ','.join('%f' % x for x in v[1])), blk, flags=re.S)
    blocks[i] = blk
    return path, text, head + 'AnimationSet' + 'Animation {'.join(blocks)


def report(a, up, held):
    """The largest gap to the hands over the frames the standing clip has the radio in them."""
    span = end(up) / float(end(a) or 1)
    worst = 0.0
    for t, _ in a['keys']['Bip01_Prop1'][0]:
        if gap(up, int(round(t * span)), held) < HELD:
            worst = max(worst, gap(a, t, held))
    return worst


def main():
    check = '--check' in sys.argv
    held = held_place()
    bad = 0
    for name in CLIPS:
        path, before, after = fix(name, held)
        up = load(open(os.path.join(HERE, 'FPV_%s.x' % name)).read())
        was, now = report(load(before), up, held), report(load(after), up, held)
        if check:
            print('%-12s held frames off the hands by %.3f' % (name, was))
            bad += was > OFF
        else:
            if after != before:
                open(path, 'w', newline='\n').write(after)
            print('%-12s held frames off the hands by %.3f, now %.3f' % (name, was, now))
    sys.exit(1 if bad else 0)


if __name__ == '__main__':
    main()
