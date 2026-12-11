#!/usr/bin/env python3
"""Converts a textured OBJ (Quaternius style: one material, one texture) to Wanderstar's .wsm mesh + a 512px JPG.

.wsm (little endian): b'WSM1', int32 vertex count, int32 index count, 6 float32 bounds (min xyz, max xyz),
then per vertex 14 float32 (pos xyz, normal xyz, colour rgb (linear, multiplies the texture), metal, rough, glow, u, v),
then uint16 indices (padded to 4 bytes).
Model space: nose +z, up +y, x = the ship's left (port). Scaled so its length (z extent) is `length` metres, centred
in x and z, with its belly (lowest point) at y = `belly`.

usage: convert_obj.py in.obj texture.png out_base length belly [r g b] [metal rough]
"""
import sys, struct
from PIL import Image

def main():
    a = sys.argv[1:]
    obj, tex, out, length, belly = a[0], a[1], a[2], float(a[3]), float(a[4])
    tint = tuple(map(float, a[5:8])) if len(a) >= 8 else (1.0, 1.0, 1.0)
    metal, rough = (float(a[8]), float(a[9])) if len(a) >= 10 else (0.35, 0.5)
    V, T, N, faces = [], [], [], []
    for line in open(obj, encoding='utf-8', errors='replace'):
        p = line.split()
        if not p: continue
        if p[0] == 'v': V.append(tuple(map(float, p[1:4])))
        elif p[0] == 'vt': T.append(tuple(map(float, p[1:3])))
        elif p[0] == 'vn': N.append(tuple(map(float, p[1:4])))
        elif p[0] == 'f':
            corners = []
            for c in p[1:]:
                ix = c.split('/')
                vi = int(ix[0]); ti = int(ix[1]) if len(ix) > 1 and ix[1] else 0; ni = int(ix[2]) if len(ix) > 2 and ix[2] else 0
                corners.append((vi - 1 if vi > 0 else len(V) + vi, ti - 1 if ti > 0 else (len(T) + ti if ti < 0 else -1),
                                ni - 1 if ni > 0 else (len(N) + ni if ni < 0 else -1)))
            for k in range(1, len(corners) - 1):   # fan into triangles
                faces.append((corners[0], corners[k], corners[k + 1]))
    mn = [min(v[i] for v in V) for i in range(3)]; mx = [max(v[i] for v in V) for i in range(3)]
    s = length / (mx[2] - mn[2])
    cx = (mn[0] + mx[0]) / 2; cz = (mn[2] + mx[2]) / 2
    def xf(v): return ((v[0] - cx) * s, (v[1] - mn[1]) * s + belly, (v[2] - cz) * s)
    verts = {}; out_v = []; idx = []
    for tri in faces:
        # a face normal for corners without one
        p0, p1, p2 = (V[c[0]] for c in tri)
        ux, uy, uz = p1[0] - p0[0], p1[1] - p0[1], p1[2] - p0[2]
        vx, vy, vz = p2[0] - p0[0], p2[1] - p0[1], p2[2] - p0[2]
        fn = (uy * vz - uz * vy, uz * vx - ux * vz, ux * vy - uy * vx)
        for c in tri:
            key = c
            if key not in verts:
                if len(out_v) >= 65535: raise SystemExit('too many vertices for 16-bit indices')
                px, py, pz = xf(V[c[0]])
                n = N[c[2]] if c[2] >= 0 else fn
                l = (n[0] ** 2 + n[1] ** 2 + n[2] ** 2) ** 0.5 or 1.0
                u, v = T[c[1]] if c[1] >= 0 else (0.0, 0.0)
                verts[key] = len(out_v)
                out_v.append((px, py, pz, n[0] / l, n[1] / l, n[2] / l, tint[0], tint[1], tint[2], metal, rough, 0.0, u, 1.0 - v))
            idx.append(verts[key])
    bmin = [min(v[i] for v in out_v) for i in range(3)]; bmax = [max(v[i] for v in out_v) for i in range(3)]
    with open(out + '.wsm', 'wb') as f:
        f.write(b'WSM1'); f.write(struct.pack('<ii', len(out_v), len(idx)))
        f.write(struct.pack('<6f', *bmin, *bmax))
        for v in out_v: f.write(struct.pack('<14f', *v))
        f.write(struct.pack('<%dH' % len(idx), *idx))
        if len(idx) % 2: f.write(b'\0\0')
    Image.open(tex).convert('RGB').resize((512, 512), Image.LANCZOS).save(out + '.jpg', quality=88)
    print('%s: %d vertices, %d triangles, bounds %s %s' % (out, len(out_v), len(idx) // 3,
          [round(x, 2) for x in bmin], [round(x, 2) for x in bmax]))

main()
