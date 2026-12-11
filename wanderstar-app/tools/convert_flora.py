#!/usr/bin/env python3
"""Converts Quaternius's CC0 Ultimate Nature Pack plants and rocks into Wanderstar's plant meshes
(assets/models/flora_<kind>.wsf), drawn many times over by the Foliage system.

Format (little-endian): 'WSF1', int32 vertex count, int32 index count, then 12 float32 per vertex (position, normal,
linear colour, then the plant numbers: how much the world's tint applies, how much it sways, how much it glows), then
uint16 indices padded to 4 bytes. Plants stand on +y, base at 0 (a little sunk into the ground).

Leaves and cactus skin take the world's tint (their colour kept as a shade of grey, so a darker green stays darker);
wood and flowers keep their own colours. The far versions are the near ones simplified (vertices merged on a grid),
so a plant keeps its shape as it moves into the distance.

Also (with the extra zips): fungus (toxic worlds' giant mushrooms) from Aredon's CC0 "LowPoly Mushroom"
(OpenGameArt). Exotic worlds' "spire" trees are the nature pack's palms, their fronds glowing a little.

usage: convert_flora.py nature_pack.zip out_dir [mushroom.zip]
"""
import sys, struct, zipfile, os
import numpy as np

BASE = "Ultimate Nature Pack - Jun 2019/OBJ/"
# kind: (model, height (m), sink below ground (m), far version's grid cell (m) or 0 for none, squash (x/z, y))
KINDS = {
    "tree": ("CommonTree_2", 7.4, 0.3, 0.0, (1.0, 1.0)),
    "tree_far": ("CommonTree_2", 7.4, 0.3, 1.05, (1.0, 1.0)),
    "pine": ("PineTree_2", 9.4, 0.3, 0.0, (1.0, 1.0)),
    "pine_far": ("PineTree_2", 9.4, 0.3, 1.15, (1.0, 1.0)),
    "bush": ("Bush_1", 1.35, 0.1, 0.0, (1.0, 1.0)),
    "rock": ("Rock_2", 1.4, 0.35, 0.0, (1.6, 1.0)),
    "cactus": ("Cactus_2", 3.6, 0.25, 0.0, (1.0, 1.0)),
}
# kind: (source, model's path in its zip, height (m), sink (m), squash (x/z, y)): from the other two zips
EXTRA = {
    "fungus": ("mushroom", "mushroom.obj", 5.0, 0.2, (1.0, 1.0)),
}
KINDS["spire"] = ("PalmTree_2", 6.2, 0.3, 0.0, (1.0, 1.0))
# More variety: birches, snowy pines (with far versions), palms, dead trees, flowers and berry bushes
KINDS["birch"] = ("BirchTree_1", 8.0, 0.3, 0.0, (1.0, 1.0))
KINDS["birch_far"] = ("BirchTree_1", 8.0, 0.3, 1.05, (1.0, 1.0))
KINDS["snowpine"] = ("PineTree_Snow_2", 9.4, 0.3, 0.0, (1.0, 1.0))
KINDS["snowpine_far"] = ("PineTree_Snow_2", 9.4, 0.3, 1.15, (1.0, 1.0))
KINDS["palm"] = ("PalmTree_3", 7.2, 0.3, 0.0, (1.0, 1.0))
KINDS["dead"] = ("CommonTree_Dead_3", 6.0, 0.3, 0.0, (1.0, 1.0))
KINDS["flowers"] = ("Flowers", 0.7, 0.05, 0.04, (1.0, 1.0))
KINDS["berries"] = ("BushBerries_1", 1.3, 0.1, 0.1, (1.0, 1.0))
# (grass is from the nature pack, like the rest)
KINDS["grass"] = ("Grass", 0.75, 0.03, 0.08, (1.8, 1.0))   # (simplified: there are many of them)
LEAF = {"Green", "DarkGreen"}
TINTED_KINDS = {"rock"}     # every part takes the world's tint (rock colour)


def lum(c):
    return 0.2126 * c[0] + 0.7152 * c[1] + 0.0722 * c[2]


def load(z, name, path=None):
    """The model [name] from the nature pack, or the OBJ at [path] in zip [z] (its MTL beside it)."""
    obj = path if path else BASE + name + ".obj"
    folder = obj.rsplit("/", 1)[0] + "/" if "/" in obj else ""
    txt = z.read(obj).decode("utf-8", "replace").split("\n")
    mats = {}
    mtl = None
    for l in txt:
        if l.startswith("mtllib"): mtl = l.split(None, 1)[1].strip()
    if mtl:
        cur = None
        for l in z.read(folder + mtl).decode("utf-8", "replace").split("\n"):
            p = l.split()
            if not p: continue
            if p[0] == "newmtl": cur = p[1]
            elif p[0] == "Kd" and cur: mats[cur] = tuple(float(v) for v in p[1:4])
    V, N, tris, m = [], [], [], None
    for l in txt:
        p = l.split()
        if not p: continue
        if p[0] == "v": V.append([float(v) for v in p[1:4]])
        elif p[0] == "vn": N.append([float(v) for v in p[1:4]])
        elif p[0] == "usemtl": m = p[1]
        elif p[0] == "f":
            c = []
            for t in p[1:]:
                ix = t.split("/")
                vi = int(ix[0]); ni = int(ix[2]) if len(ix) > 2 and ix[2] else 0
                c.append((vi - 1 if vi > 0 else len(V) + vi, (ni - 1 if ni > 0 else len(N) + ni) if ni else -1))
            for k in range(1, len(c) - 1): tris.append((c[0], c[k], c[k + 1], m))
    return np.array(V), np.array(N) if N else np.zeros((0, 3)), tris, mats


def plant_numbers(kind, mat, kd, ref_leaf):
    """(linear colour, tint, sway, glow) for a material."""
    lin = tuple(c ** 2.2 for c in kd)
    if kind == "fungus":
        # its cap takes the world's colour (swaying a touch); its stem stays pale
        if mat == "Material": return (0.9, 0.9, 0.9), 1.0, 0.15, 0.0
        return (0.62, 0.58, 0.5), 0.0, 0.05, 0.0
    if kind == "spire" and mat in LEAF:
        # alien fronds: the world's colour, swaying, glowing a little
        g = min(1.0, 0.95 * lum(lin) / max(lum(ref_leaf), 1e-6))
        return (g, g, g), 1.0, 0.8, 0.12
    if kind in TINTED_KINDS:
        g = 0.9
        return (g, g, g), 1.0, 0.0, 0.0
    if mat in LEAF:
        g = min(1.0, 0.95 * lum(lin) / max(lum(ref_leaf), 1e-6))
        sway = 0.0 if kind == "cactus" else 1.0
        return (g, g, g), 1.0, sway, 0.0
    return lin, 0.0, 0.0, 0.0


def build(z, kind, path=None):
    if path:
        name, cell = path, 0.0
        _, _, height, sink, (sq_xz, sq_y) = EXTRA[kind]
    else:
        name, height, sink, cell, (sq_xz, sq_y) = KINDS[kind]
    V, N, tris, mats = load(z, name, path)
    lo = V.min(0); hi = V.max(0)
    s = height / (hi[1] - lo[1])
    P = V.copy()
    P[:, 0] -= (lo[0] + hi[0]) / 2; P[:, 2] -= (lo[2] + hi[2]) / 2
    P[:, 1] -= lo[1]
    P *= s
    P[:, 0] *= sq_xz; P[:, 2] *= sq_xz; P[:, 1] *= sq_y
    P[:, 1] -= sink
    ref = tuple(c ** 2.2 for c in mats.get("Green", (0.3, 0.6, 0.2)))
    verts, idx, key = [], [], {}
    for (a, b, c, m) in tris:
        pts = [P[a[0]], P[b[0]], P[c[0]]]
        fn = np.cross(pts[1] - pts[0], pts[2] - pts[0])
        if np.linalg.norm(fn) < 1e-12: continue
        fn = fn / np.linalg.norm(fn)
        col, tint, sway, glow = plant_numbers(kind, m, mats.get(m, (0.7, 0.7, 0.7)), ref)
        for (vi, ni) in (a, b, c):
            n = N[ni] if ni >= 0 else fn
            n = n / (np.linalg.norm(n) or 1)
            # (squashing changes the normals: put them through the inverse scale)
            n = np.array([n[0] / sq_xz, n[1] / sq_y, n[2] / sq_xz]); n /= np.linalg.norm(n)
            v = (*P[vi], *n, *col, tint, sway, glow)
            k = tuple(round(x, 4) for x in v)
            if k not in key:
                key[k] = len(verts); verts.append(v)
            idx.append(key[k])
    verts = np.array(verts, dtype=np.float64)
    idx = np.array(idx, dtype=np.int64).reshape(-1, 3)
    if cell > 0:
        verts, idx = simplify(verts, idx, cell)
    return verts, idx


def simplify(verts, idx, cell):
    """Merges vertices in the same grid cell (and the same material), keeps the triangles that still have three corners."""
    P = verts[:, :3]
    mat = np.round(verts[:, 6:12], 3)
    cells = {}
    rep = np.zeros(len(verts), dtype=np.int64)
    out = []
    for i in range(len(verts)):
        k = (*np.floor(P[i] / cell).astype(int), *mat[i])
        if k not in cells:
            cells[k] = len(out); out.append([verts[i].copy(), 1])
        else:
            o = out[cells[k]]; o[0][:3] += verts[i][:3]; o[1] += 1
        rep[i] = cells[k]
    nv = np.array([o[0] for o in out])
    cnt = np.array([o[1] for o in out], dtype=np.float64)
    nv[:, :3] = np.array([o[0][:3] for o in out]) / cnt[:, None]
    t = rep[idx]
    keep = (t[:, 0] != t[:, 1]) & (t[:, 1] != t[:, 2]) & (t[:, 0] != t[:, 2])
    t = t[keep]
    # flat normals from the merged triangles (unshared corners so faces stay crisp)
    verts2, idx2 = [], []
    for tri in t:
        p = nv[tri, :3]
        fn = np.cross(p[1] - p[0], p[2] - p[0]); l = np.linalg.norm(fn)
        if l < 1e-9: continue
        fn /= l
        for v in tri:
            row = nv[v].copy(); row[3:6] = fn
            idx2.append(len(verts2)); verts2.append(row)
    return np.array(verts2), np.array(idx2, dtype=np.int64).reshape(-1, 3)


def write(path, verts, idx):
    assert len(verts) < 32768, path
    flat = idx.reshape(-1)
    with open(path, "wb") as f:
        f.write(b"WSF1"); f.write(struct.pack("<ii", len(verts), len(flat)))
        f.write(verts.astype("<f4").tobytes())
        f.write(flat.astype("<u2").tobytes())
        if len(flat) % 2: f.write(b"\0\0")


if __name__ == "__main__":
    z = zipfile.ZipFile(sys.argv[1]); out = sys.argv[2]
    os.makedirs(out, exist_ok=True)
    for kind in KINDS:
        v, i = build(z, kind)
        write(os.path.join(out, "flora_%s.wsf" % kind), v, i)
        print("%-9s %-13s %5d vertices %5d triangles  y %.2f..%.2f  width %.2f" % (kind, KINDS[kind][0], len(v), len(i), v[:, 1].min(), v[:, 1].max(), v[:, 0].max() - v[:, 0].min()))
    if len(sys.argv) > 3:
        zips = {"mushroom": zipfile.ZipFile(sys.argv[3])}
        for kind, (src, path, *_rest) in EXTRA.items():
            v, i = build(zips[src], kind, path)
            write(os.path.join(out, "flora_%s.wsf" % kind), v, i)
            print("%-9s %-13s %5d vertices %5d triangles  y %.2f..%.2f  width %.2f" % (kind, src, len(v), len(i), v[:, 1].min(), v[:, 1].max(), v[:, 0].max() - v[:, 0].min()))
