# -*- coding: utf-8 -*-
"""The drone's FBX files into the one flat file the flying model is drawn from.

    python tools/mesh.py            writes src/fpv/airframe.mesh
    python tools/mesh.py --check    prints what it found and writes nothing

Drone space out: x right, y nose, z up, metres, centre of the frame at 0,0,0 (Bleatley_parts.json).
File: "FPV2", int32 block count, then for each block: int32 name length, the name in UTF-8,
int32 float count, the floats, all little endian. A mesh block is triangles, eight floats a
vertex (position 3, normal 3, uv 2), no index. For each flying frame - bleatley, tablas,
pillbody, delivery7 - there are <frame>.body, .prop0..3 and .disc0..3 in the order front right,
rear right, rear left, front left, plus .hubs (4 x 3 floats, where those props stand) and
.scale (1 float, how big it is drawn from outside) and .camera (3 floats, where the lens is; the
Delivery 7" has the 5"'s). delivery7 also has .open, its jaws apart, and .lid, the lunchbox sticker over the body;
.body_<c> and .open_<c> for a blue or pink lunchbox, and .lid_box, the sticker for those two.
harness.<Charge> is the tape and fuse on a Kamikaze, kamikaze.<Charge> and delivery7.<Charge>
are where the game's own charge goes (12 floats, a 3 x 4 matrix by rows on its raw vertices).
"""
import json, math, os, struct, sys, zlib

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..')
DIR = os.path.join(ROOT, 'mod/42/media/models_X/fpv')


def node(b, pos, ver):
    if ver >= 7500:
        end, n, _ = struct.unpack_from('<QQQ', b, pos); pos += 24
    else:
        end, n, _ = struct.unpack_from('<III', b, pos); pos += 12
    ln = b[pos]; pos += 1
    if end == 0:
        return None, pos
    name = b[pos:pos + ln].decode('latin1'); pos += ln
    props = []
    for _ in range(n):
        k = chr(b[pos]); pos += 1
        if k in 'CBYIFDL':
            f = {'C': '<?', 'B': '<?', 'Y': '<h', 'I': '<i', 'F': '<f', 'D': '<d', 'L': '<q'}[k]
            props.append(struct.unpack_from(f, b, pos)[0]); pos += struct.calcsize(f)
        elif k in 'SR':
            ln = struct.unpack_from('<I', b, pos)[0]; pos += 4
            props.append(b[pos:pos + ln]); pos += ln
        else:
            cnt, enc, cl = struct.unpack_from('<III', b, pos); pos += 12
            raw = zlib.decompress(b[pos:pos + cl]) if enc else b[pos:pos + cl]; pos += cl
            t = {'f': 'f', 'd': 'd', 'l': 'q', 'i': 'i', 'b': '?', 'c': '?'}[k]
            props.append(struct.unpack('<%d%s' % (cnt, t), raw[:cnt * struct.calcsize(t)]))
    kids = []
    while pos < end:
        kid, pos = node(b, pos, ver)
        if kid is None:
            break
        kids.append(kid)
    return (name, props, kids), end


def load(path):
    b = open(path, 'rb').read()
    ver = struct.unpack_from('<I', b, 23)[0]
    pos, top = 27, []
    while pos < len(b) - 160:
        k, pos = node(b, pos, ver)
        if k is None:
            break
        top.append(k)
    return top


def kid(n, name):
    return next((k for k in n[2] if k[0] == name), None)


def geometry(path):
    """Triangles of the one mesh, as it is stored, with the model node's rotation and scale."""
    top = load(path)
    objs = next(t for t in top if t[0] == 'Objects')
    geos = [o for o in objs[2] if o[0] == 'Geometry']
    models = [o for o in objs[2] if o[0] == 'Model']
    tris, infos = [], []
    for g in geos:
        v = kid(g, 'Vertices')[1][0]
        idx = kid(g, 'PolygonVertexIndex')[1][0]
        ln = kid(g, 'LayerElementNormal')
        normals = kid(ln, 'Normals')[1][0]
        nidx = kid(ln, 'NormalsIndex')
        assert kid(ln, 'MappingInformationType')[1][0] == b'ByPolygonVertex', path
        lu = kid(g, 'LayerElementUV')
        uv, uidx = kid(lu, 'UV')[1][0], kid(lu, 'UVIndex')[1][0]
        corner, poly = 0, []
        for i in idx:
            last = i < 0
            vi = -i - 1 if last else i
            ni = nidx[1][0][corner] if nidx else corner
            poly.append((v[vi * 3:vi * 3 + 3], normals[ni * 3:ni * 3 + 3],
                         uv[uidx[corner] * 2:uidx[corner] * 2 + 2]))
            corner += 1
            if last:
                for k in range(1, len(poly) - 1):
                    tris += [poly[0], poly[k], poly[k + 1]]
                poly = []
    for m in models:
        p = {}
        for q in (kid(m, 'Properties70') or (0, 0, []))[2]:
            if q[1][0] in (b'Lcl Rotation', b'Lcl Scaling', b'Lcl Translation', b'PreRotation'):
                p[q[1][0].decode()] = [round(x, 4) for x in q[1][4:7]]
        infos.append(p)
    return tris, infos


def rot(deg, v):
    for axis, a in zip((0, 1, 2), deg):
        c, s = math.cos(math.radians(a)), math.sin(math.radians(a))
        x, y, z = v
        v = [(x, c * y - s * z, s * y + c * z), (c * x + s * z, y, -s * x + c * z),
             (c * x - s * y, s * x + c * y, z)][axis]
    return v


def part(path):
    tris, infos = geometry(path)
    info = infos[0] if infos else {}
    r, s = info.get('Lcl Rotation', [0, 0, 0]), info.get('Lcl Scaling', [1, 1, 1])
    out = []
    for p, n, uv in tris:
        p = rot(r, [a * b for a, b in zip(p, s)])
        n = rot(r, n)
        # FBX here is Y up with forward -Z: drone x = x, y (nose) = -z, z (up) = y
        out.append(((p[0], -p[2], p[1]), (n[0], -n[2], n[1]), uv))
    return out, infos


def bounds(t):
    return [[round(f(v[0][i] for v in t), 4) for i in range(3)] for f in (min, max)]


ORDER = ('FR', 'RR', 'RL', 'FL')
# Drawn from outside as big as the item on the floor: the floor model's scale over an honest 0.564.
FRAMES = (
    ('bleatley', 'Bleatley_parts.json', 'variants/Bleatley_top_strong_2row_noprops.fbx', None, 0.9),
    ('tablas', 'Tablas_parts.json', 'variants/Tablas_noprops.fbx', None, 0.385),     # 9 cm, tools/gear.py WHOOP
    ('pillbody', 'PillBody_parts.json', 'variants/PillBody_noprops.fbx', None, 0.454),
    ('delivery7', 'Delivery7_parts.json', 'variants/Delivery7_noprops.fbx',
     'variants/Delivery7_noprops_open.fbx', 0.9),
)


def entry(parts, kind, m):
    return parts.get('%s_%s' % (kind, m)) or parts['%s_%s' % (kind, m.lower())]


def main():
    check, blocks = '--check' in sys.argv, []

    def mesh(name, f):
        t, infos = part(os.path.join(DIR, f))
        print('%-22s %5d tris bounds %s  node %s' % (name, len(t) // 3, bounds(t), infos[:1]))
        fl = []
        for p, n, uv in t:
            fl += list(p) + list(n) + [uv[0], 1 - uv[1]]
        blocks.append((name, fl))

    for frame, spec, body, opened, scale in FRAMES:
        js = json.load(open(os.path.join(DIR, spec), encoding='utf-8'))
        mesh(frame + '.body', body)
        if opened:
            mesh(frame + '.open', opened)
        hubs = []
        for i, m in enumerate(ORDER):
            mesh('%s.prop%d' % (frame, i), entry(js['parts'], 'prop', m)['file'])
            mesh('%s.disc%d' % (frame, i), entry(js['parts'], 'disc', m)['file'])
            hubs += entry(js['parts'], 'prop', m)['position_m']
        blocks.append((frame + '.hubs', hubs))
        blocks.append((frame + '.scale', [scale]))
        cam = js['parts'].get('camera') or json.load(open(os.path.join(DIR, 'Bleatley_parts.json'),
                                                         encoding='utf-8'))['parts']['camera']
        blocks.append((frame + '.camera', cam['position_m']))
        if frame == 'bleatley':
            for c, e in js['kamikaze']['charges'].items():
                mesh('harness.' + c, e['harness']['file'])
                blocks.append(('kamikaze.' + c, [x for row in e['matrix_3x4'] for x in row]))
        if frame == 'delivery7':
            # The lunchbox's own sticker over the body, in flight only: UV onto the game's
            # PlasticLunchBox_Medic.png, which fpv.Airframe reads out of the player's install.
            mesh('delivery7.lid', 'parts/Delivery7_lid_medic.fbx')
            # Blue and pink (DVD 06.12.2026): the body with its lid on that colour's square of
            # the atlas, and a sticker cut for PlasticLunchBox_01 and _02, which share one layout.
            mesh('delivery7.lid_box', 'parts/Delivery7_lid.fbx')
            for c in ('blue', 'pink'):
                mesh('delivery7.body_' + c, 'variants/Delivery7_noprops_%s.fbx' % c)
                mesh('delivery7.open_' + c, 'variants/Delivery7_noprops_open_%s.fbx' % c)
            for c, e in js['payload']['charges'].items():
                blocks.append(('delivery7.' + c, [x for row in e['matrix_3x4'] for x in row]))

    blob = b'FPV2' + struct.pack('<i', len(blocks))
    for name, fl in blocks:
        nb = name.encode('utf-8')
        blob += struct.pack('<i', len(nb)) + nb + struct.pack('<i', len(fl)) + struct.pack('<%df' % len(fl), *fl)
    if not check:
        open(os.path.join(ROOT, 'src/fpv/airframe.mesh'), 'wb').write(blob)
        print('wrote', len(blob), 'bytes,', len(blocks), 'blocks')


main()
