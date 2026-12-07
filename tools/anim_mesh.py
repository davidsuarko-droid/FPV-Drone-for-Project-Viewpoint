# -*- coding: utf-8 -*-
"""A mesh for the modeller's animations, which are a skeleton and nothing else.

    python tools/anim_mesh.py

The game loads an animation through Assimp with REMOVE_REDUNDANT_MATERIALS, which refuses a file
without a material ("No materials remaining"), and then takes the skeleton from the first mesh with
bones. Every animation of the game's own carries a whole body for that. Ours get one triangle of a
millimetre, weighted to every bone. Run again after the modeller exports: a file that has one is left.
"""
import glob, io, os, re
import numpy as np

HERE = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'mod', '42', 'media', 'anims_X', 'Bob', 'FPV')


def bones(text):
    """name -> world matrix (row vectors, as .x has it), in the order of the file."""
    out, stack, depth = [], [], 0
    for m in re.finditer(r'Frame (\w+) \{|FrameTransformMatrix \{([^}]*)\}|AnimationSet|\{|\}', text):
        t = m.group(0)
        if t == 'AnimationSet':
            break
        if m.group(1):
            depth += 1
            stack.append([m.group(1), np.eye(4), depth])
        elif m.group(2):
            local = np.array([float(x) for x in re.findall(r'-?[\d.]+(?:e-?\d+)?', m.group(2))]).reshape(4, 4)
            parent = stack[-2][1] if len(stack) > 1 else np.eye(4)
            stack[-1][1] = local.dot(parent)
            out.append((stack[-1][0], stack[-1][1]))
        elif t == '{':
            depth += 1
        else:
            if stack and stack[-1][2] == depth:
                stack.pop()
            depth -= 1
    return out


def mesh(text):
    b = bones(text)
    skin = ''.join('  SkinWeights {\n   "%s";\n   3;\n   0,1,2;\n   %.6f,%.6f,%.6f;\n   %s;;\n  }\n' % (
        n, 1. / len(b), 1. / len(b), 1. / len(b), ','.join('%.6f' % x for x in np.linalg.inv(w).ravel())) for n, w in b)
    return ('Frame FPV_Body {\n FrameTransformMatrix {\n  1.0,0.0,0.0,0.0,0.0,1.0,0.0,0.0,0.0,0.0,1.0,0.0,0.0,0.0,0.0,1.0;;\n }\n'
            ' Mesh FPV_Body {\n  3;\n  0.0;0.0;0.0;,\n  0.001;0.0;0.0;,\n  0.0;0.001;0.0;;\n  1;\n  3;0,1,2;;\n'
            '  MeshMaterialList {\n   1;\n   1;\n   0;;\n   Material VFPV_None {\n    1.0;1.0;1.0;1.0;;\n    0.0;\n    0.0;0.0;0.0;;\n    0.0;0.0;0.0;;\n   }\n  }\n'
            '  XSkinMeshHeader {\n   %d;\n   %d;\n   %d;\n  }\n%s }\n}\n\n' % (len(b), len(b), len(b), skin))


if __name__ == '__main__':
    n = 0
    for p in sorted(glob.glob(os.path.join(HERE, '*.x'))):
        s = io.open(p, encoding='utf-8', newline='').read()
        if 'MeshMaterialList' in s:
            continue
        assert s.count('AnimationSet ') == 1, p
        s = s.replace('AnimationSet ', mesh(s) + 'AnimationSet ')
        io.open(p, 'w', encoding='utf-8', newline='').write(s)
        n += 1
    print('mesh added to', n)
