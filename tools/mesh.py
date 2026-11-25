# -*- coding: utf-8 -*-
"""The drone's FBX files into the one flat file the flying model is drawn from.

    python tools/mesh.py            writes src/fpv/airframe.mesh
    python tools/mesh.py --check    prints what it found and writes nothing

Drone space out: x right, y nose, z up, metres, centre of the frame at 0,0,0 (Bleatley_parts.json).
File: for each of body, prop x4, disc x4: int32 vertex count, then 8 float32 a vertex
(position 3, normal 3, uv 2), little endian. Triangles, no index.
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


def main():
    spec = json.load(open(os.path.join(DIR, 'Bleatley_parts.json'), encoding='utf-8'))['parts']
    blocks = [('body', 'variants/Bleatley_top_strong_2row_noprops.fbx', None)]
    for kind in ('prop', 'disc'):
        for m in ('FR', 'RR', 'RL', 'FL'):
            e = spec['%s_%s' % (kind, m)]
            blocks.append(('%s_%s' % (kind, m), e['file'], e['position_m']))
    check, blob = '--check' in sys.argv, b''
    for name, f, at in blocks:
        t, infos = part(os.path.join(DIR, f))
        print('%-8s %5d tris bounds %s  node %s at %s' % (name, len(t) // 3, bounds(t), infos[:1], at))
        blob += struct.pack('<i', len(t))
        for p, n, uv in t:
            blob += struct.pack('<8f', *(list(p) + list(n) + [uv[0], 1 - uv[1]]))
    if not check:
        open(os.path.join(ROOT, 'src/fpv/airframe.mesh'), 'wb').write(blob)
        print('wrote', len(blob))


main()
