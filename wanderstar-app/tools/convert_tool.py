#!/usr/bin/env python3
"""Converts the handheld mining tool: Quaternius's CC0 Sci-Fi Essentials Kit pistol (Gun_Pistol, textured) into
Wanderstar's .wsm (see convert_obj.py) plus a 512 px JPG of its painted texture.

It's turned so its barrel points along +z (up +y, x the left), sized like the tool it replaces, and placed so the
muzzle is where the beam comes out (0, 0.004, 0.272); the glowing parts of its emissive map glow (per vertex: the
map's colour where it's lit, read at each corner's texture point).

usage: convert_tool.py sci-fi_essentials_kit_models.zip sci-fi_essentials_kit_textures.zip out_base
"""
import sys, struct, zipfile, io
import numpy as np
from PIL import Image

MODEL = "OBJ/Gun_Pistol.obj"
BASE_COLOUR = "Textures/T_Guns_Batch1_BaseColor.png"
EMISSIVE = "Textures/T_Guns_Batch1_Emissive.png"
LENGTH = 0.447                 # (nose to tail, like the tool it replaces)
MUZZLE = (0.0, 0.004, 0.272)


def main():
    mz, tz, out = zipfile.ZipFile(sys.argv[1]), zipfile.ZipFile(sys.argv[2]), sys.argv[3]
    V, T, N, faces = [], [], [], []
    for line in mz.read(MODEL).decode("utf-8", "replace").split("\n"):
        p = line.split()
        if not p: continue
        if p[0] == "v": V.append([float(x) for x in p[1:4]])
        elif p[0] == "vt": T.append([float(x) for x in p[1:3]])
        elif p[0] == "vn": N.append([float(x) for x in p[1:4]])
        elif p[0] == "f":
            c = []
            for t in p[1:]:
                ix = t.split("/")
                vi = int(ix[0]); ti = int(ix[1]) if len(ix) > 1 and ix[1] else 0; ni = int(ix[2]) if len(ix) > 2 and ix[2] else 0
                c.append((vi - 1 if vi > 0 else len(V) + vi, (ti - 1 if ti > 0 else len(T) + ti) if ti else -1,
                          (ni - 1 if ni > 0 else len(N) + ni) if ni else -1))
            for k in range(1, len(c) - 1): faces.append((c[0], c[k], c[k + 1]))
    V = np.array(V); N = np.array(N) if N else np.zeros((0, 3))
    # Barrel along -x in the kit: turn it a quarter round y so it points along +z (x' = z, z' = -x)
    def turn(a): return np.stack([a[:, 2], a[:, 1], -a[:, 0]], axis=1)
    P = turn(V); NN = turn(N) if len(N) else N
    s = LENGTH / (P[:, 2].max() - P[:, 2].min())
    P *= s
    tip = P[:, 2].max()
    # (the muzzle: the middle of what's within 6 mm of the front)
    near_tip = P[P[:, 2] > tip - 0.006]
    my = (near_tip[:, 1].min() + near_tip[:, 1].max()) / 2
    P += np.array([MUZZLE[0] - (P[:, 0].min() + P[:, 0].max()) / 2, MUZZLE[1] - my, MUZZLE[2] - tip])
    # Textures: the painted one shrunk to 512 px; the emissive one read for the glowing corners
    base = Image.open(io.BytesIO(tz.read(BASE_COLOUR))).convert("RGB")
    base.resize((512, 512), Image.LANCZOS).save(out + ".jpg", quality=90)
    emis = np.asarray(Image.open(io.BytesIO(tz.read(EMISSIVE))).convert("RGB")).astype(np.float64) / 255.0
    eh, ew = emis.shape[:2]
    verts, idx, key = [], [], {}
    for tri in faces:
        p0, p1, p2 = (P[c[0]] for c in tri)
        fn = np.cross(p1 - p0, p2 - p0); l = np.linalg.norm(fn)
        if l < 1e-12: continue
        fn /= l
        for (vi, ti, ni) in tri:
            n = NN[ni] if ni >= 0 else fn
            n = n / (np.linalg.norm(n) or 1.0)
            u, v = T[ti] if ti >= 0 else (0.0, 0.0)
            e = emis[int(np.clip((1.0 - (v % 1.0)) * (eh - 1), 0, eh - 1)), int(np.clip((u % 1.0) * (ew - 1), 0, ew - 1))]
            glow = float(max(e))
            if glow > 0.25:
                # (a lit part: glows in the emissive map's colour)
                col = tuple(float(c / max(e)) ** 2.2 for c in e); g = min(1.0, glow)
            else:
                col = (1.0, 1.0, 1.0); g = 0.0
            row = (*P[vi], *n, *col, 0.45, 0.4, g, u, 1.0 - v)
            k = tuple(round(x, 5) for x in row)
            if k not in key:
                if len(verts) >= 65535: raise SystemExit("too many vertices")
                key[k] = len(verts); verts.append(row)
            idx.append(key[k])
    bmin = [min(v[i] for v in verts) for i in range(3)]; bmax = [max(v[i] for v in verts) for i in range(3)]
    with open(out + ".wsm", "wb") as f:
        f.write(b"WSM1"); f.write(struct.pack("<ii", len(verts), len(idx))); f.write(struct.pack("<6f", *bmin, *bmax))
        for v in verts: f.write(struct.pack("<14f", *v))
        f.write(struct.pack("<%dH" % len(idx), *idx))
        if len(idx) % 2: f.write(b"\0\0")
    glowing = sum(1 for v in verts if v[11] > 0)
    print("%s: %d vertices (%d glowing), %d triangles, bounds %s %s" % (out, len(verts), glowing, len(idx) // 3,
          [round(x, 3) for x in bmin], [round(x, 3) for x in bmax]))


if __name__ == "__main__":
    main()
