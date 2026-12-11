#!/usr/bin/env python3
"""Converts Quaternius's CC0 animated animals (binary FBX) into Wanderstar's creature models
(assets/models/creature_<name>.wsc): the skinned mesh and a few animations baked to bone matrices.

Format (little-endian): 'WSC1', int32 vertex count, index count, bone count, clip count; then per vertex 20 float32
(position, normal, linear colour, then metal / rough / glow, then 4 bone numbers and 4 weights); uint16 indices padded
to 4 bytes; then per clip: 16-byte name, int32 frame count, float32 frames per second, and per frame per bone a 3x4
matrix (rows, 12 float32) taking the mesh's own coordinates to the creature's: standing on y = 0, nose along +z, a body
length of 1 (wingspan 1 for flyers). Clips are named idle, walk, run, hop, fly.

How a bone moves follows the FBX rules: a bone's world matrix is its parent's times its own (translation, pre-rotation,
rotation (X, then Y, then Z), post-rotation, scale; animated curves sampled linearly); a skin cluster takes the mesh's
coordinates to the world by the bone's world matrix times the cluster's Transform (the bone's bind matrix undone, the
mesh's done).

usage: convert_creatures.py fbx_dir out_dir
"""
import sys, os, struct
import numpy as np
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import fbxread

TICKS = 46186158000.0
FPS = 12.0
# name: (file, flyer, {our clip: their clip}, tint (how much the species' colour shows))
CREATURES = {
    "cow": ("Cow.fbx", False, {"idle": "Idle", "walk": "Walk", "run": "Run"}),
    "horse": ("Horse.fbx", False, {"idle": "Idle", "walk": "Walk", "run": "Run"}),
    "zebra": ("Zebra.fbx", False, {"idle": "Idle", "walk": "Walk", "run": "Run"}),
    "wolf": ("Wolf.fbx", False, {"idle": "WolfIdle", "walk": "WolfWalking"}),
    "dog": ("Dog.fbx", False, {"idle": "DogIdle", "walk": "DogWalking"}),
    "cat": ("Cat.fbx", False, {"idle": "CatIdle", "walk": "CatWalking"}),
    "sheep": ("Sheep.fbx", False, {"idle": "Idle", "hop": "Jump"}),
    "pig": ("Pig.fbx", False, {"idle": "Idle", "hop": "Jump"}),
    "llama": ("Llama.fbx", False, {"idle": "Idle", "hop": "Jump"}),
    "bat": ("Bat.fbx", True, {"fly": "BatBat_Flying"}),
    "dragon": ("Dragon.fbx", True, {"fly": "DragonDragon_Flying"}),
}


def props70(node):
    out = {}
    p = node.find("Properties70") if node is not None else None
    if p is None: return out
    for c in p.children:
        out[c.props[0]] = c.props[4:]
    return out


def rx(a):
    c, s = np.cos(a), np.sin(a); return np.array([[1, 0, 0, 0], [0, c, -s, 0], [0, s, c, 0], [0, 0, 0, 1.0]])
def ry(a):
    c, s = np.cos(a), np.sin(a); return np.array([[c, 0, s, 0], [0, 1, 0, 0], [-s, 0, c, 0], [0, 0, 0, 1.0]])
def rz(a):
    c, s = np.cos(a), np.sin(a); return np.array([[c, -s, 0, 0], [s, c, 0, 0], [0, 0, 1, 0], [0, 0, 0, 1.0]])
def euler(d):
    a = np.radians(d); return rz(a[2]) @ ry(a[1]) @ rx(a[0])
def tr(t):
    m = np.eye(4); m[:3, 3] = t; return m
def sc(s):
    return np.diag([s[0], s[1], s[2], 1.0])


class Scene:
    def __init__(self, path):
        _, root = fbxread.read(path)
        self.objs = {o.props[0]: o for o in root.find("Objects").children}
        self.parent = {}           # object id -> parent object id (OO)
        self.children = {}
        self.prop_links = []       # (child, parent, property)
        for c in root.find("Connections").all("C"):
            kind, a, b = c.props[0], c.props[1], c.props[2]
            if kind == "OO":
                self.parent.setdefault(a, b); self.children.setdefault(b, []).append(a)
            elif kind == "OP":
                self.prop_links.append((a, b, c.props[3]))
        # animated properties: model id -> {"Lcl Translation": [curve node ids (one per clip)], ...}
        self.anim_of = {}
        for a, b, p in self.prop_links:
            o = self.objs.get(a)
            if o is not None and o.name == "AnimationCurveNode" and p.startswith("Lcl"):
                self.anim_of.setdefault(b, {}).setdefault(p, []).append(a)

    def name(self, oid):
        return self.objs[oid].props[1].split("\x00")[0]

    def stacks(self):
        return {self.name(i).replace("Armature|", "").replace(" AnimStack", "").split("|")[-1]: i
                for i, o in self.objs.items() if o.name == "AnimationStack"}

    def curve_nodes_of(self, stack):
        """The curve nodes in a stack's layers."""
        out = set()
        for layer in self.children.get(stack, []):
            if self.objs[layer].name != "AnimationLayer": continue
            for cn in self.children.get(layer, []):
                if self.objs[cn].name == "AnimationCurveNode": out.add(cn)
        return out

    def curve_value(self, cn, t, default):
        """A curve node's (x, y, z) at time t (ticks)."""
        p = props70(self.objs[cn])
        v = [p.get("d|X", [default[0]])[0], p.get("d|Y", [default[1]])[0], p.get("d|Z", [default[2]])[0]]
        for a, b, prop in self.prop_links:
            if b != cn or self.objs[a].name != "AnimationCurve": continue
            k = {"d|X": 0, "d|Y": 1, "d|Z": 2}.get(prop)
            if k is None: continue
            curve = self.objs[a]
            times = np.array(curve.find("KeyTime").props[0], dtype=np.float64)
            vals = np.array(curve.find("KeyValueFloat").props[0], dtype=np.float64)
            if len(times) == 0: continue
            v[k] = float(np.interp(t, times, vals))
        return v

    def local(self, mid, t=None, active=None):
        """A model's local matrix (at time t with the stack's curve nodes [active], else as it rests)."""
        p = props70(self.objs[mid])
        T = list(p.get("Lcl Translation", [0, 0, 0])); R = list(p.get("Lcl Rotation", [0, 0, 0])); S = list(p.get("Lcl Scaling", [1, 1, 1]))
        if t is not None and mid in self.anim_of:
            for prop, cns in self.anim_of[mid].items():
                # (the curve node this clip uses)
                cn = next((c for c in cns if active is None or c in active), None)
                if cn is None: continue
                if prop == "Lcl Translation": T = self.curve_value(cn, t, T)
                elif prop == "Lcl Rotation": R = self.curve_value(cn, t, R)
                elif prop == "Lcl Scaling": S = self.curve_value(cn, t, S)
        pre = euler(p.get("PreRotation", [0, 0, 0])); post = euler(p.get("PostRotation", [0, 0, 0]))
        order = p.get("RotationOrder", [0])[0]
        if order not in (0,): raise ValueError("unsupported rotation order %s" % order)
        for k in ("RotationPivot", "ScalingPivot", "RotationOffset", "ScalingOffset"):
            if any(abs(x) > 1e-9 for x in p.get(k, [0, 0, 0])): raise ValueError("pivots not supported (%s)" % k)
        return tr(T) @ pre @ euler(R) @ np.linalg.inv(post) @ sc(S)

    def world(self, mid, t=None, active=None):
        m = self.local(mid, t, active)
        par = self.parent.get(mid, 0)
        while par in self.objs and self.objs[par].name == "Model":
            m = self.local(par, t, active) @ m
            par = self.parent.get(par, 0)
        return m


def mesh_parts(sc_):
    """Each skinned mesh: its vertices (mesh coordinates), triangles (with normals and colours), and its clusters."""
    parts = []
    for gid, g in sc_.objs.items():
        if g.name != "Geometry": continue
        model = sc_.parent.get(gid)
        V = np.array(g.find("Vertices").props[0]).reshape(-1, 3)
        PVI = g.find("PolygonVertexIndex").props[0]
        # normals per polygon corner
        ln = g.find("LayerElementNormal")
        normals = np.array(ln.find("Normals").props[0]).reshape(-1, 3)
        nmap = ln.find("MappingInformationType").props[0]; nref = ln.find("ReferenceInformationType").props[0]
        nidx = ln.find("NormalsIndex").props[0] if ln.find("NormalsIndex") is not None else None
        # material per polygon
        lm = g.find("LayerElementMaterial")
        mats_poly = lm.find("Materials").props[0] if lm is not None else [0]
        mmap = lm.find("MappingInformationType").props[0] if lm is not None else "AllSame"
        mat_ids = [c for c in sc_.children.get(model, []) if sc_.objs[c].name == "Material"]
        cols = []
        for m in mat_ids:
            p = props70(sc_.objs[m])
            d = p.get("DiffuseColor", p.get("Diffuse", [0.8, 0.8, 0.8]))
            cols.append(tuple(float(x) for x in d[:3]))
        if not cols: cols = [(0.8, 0.8, 0.8)]
        tris = []   # (vertex index, normal, colour) x3
        poly, corner, pi = [], 0, 0
        for raw in PVI:
            vi = raw if raw >= 0 else ~raw
            if nmap == "ByPolygonVertex":
                ni = nidx[corner] if (nref == "IndexToDirect" and nidx) else corner
            elif nmap in ("ByVertice", "ByVertex"):
                ni = nidx[vi] if (nref == "IndexToDirect" and nidx) else vi
            else:
                raise ValueError("normal mapping %s" % nmap)
            poly.append((vi, normals[ni]))
            corner += 1
            if raw < 0:
                mi = mats_poly[pi] if mmap == "ByPolygon" else mats_poly[0]
                col = cols[min(mi, len(cols) - 1)]
                for k in range(1, len(poly) - 1):
                    tris.append((poly[0], poly[k], poly[k + 1], col))
                poly = []; pi += 1
        # skin clusters
        clusters = []
        for skin in sc_.children.get(gid, []):
            if sc_.objs[skin].name != "Deformer" or sc_.objs[skin].props[2] != "Skin": continue
            for cl in sc_.children.get(skin, []):
                c = sc_.objs[cl]
                if c.name != "Deformer" or c.props[2] != "Cluster": continue
                bone = next((x for x in sc_.children.get(cl, []) if sc_.objs[x].name == "Model"), None)
                idx = c.find("Indexes"); wts = c.find("Weights")
                if bone is None or idx is None: continue
                T = np.array(c.find("Transform").props[0]).reshape(4, 4).T
                clusters.append((bone, T, idx.props[0], wts.props[0]))
        parts.append((V, tris, clusters))
    return parts


def convert(path, flyer, clips):
    sc_ = Scene(path)
    parts = mesh_parts(sc_)
    # every cluster becomes one bone (matrix) of ours
    bones = []     # (bone model id, cluster Transform)
    verts, idx = [], []
    part_of = []    # which mesh each vertex came from
    for pn, (V, tris, clusters) in enumerate(parts):
        infl = [[] for _ in range(len(V))]
        for (bone, T, ix, w) in clusters:
            b = len(bones); bones.append((bone, T))
            for i, ww in zip(ix, w):
                if ww > 1e-4: infl[i].append((ww, b))
        key = {}
        for (a, b_, c, col) in tris:
            for (vi, n) in (a, b_, c):
                inf = sorted(infl[vi], reverse=True)[:4]
                tot = sum(x[0] for x in inf)
                if tot <= 0: raise ValueError("an unweighted vertex")
                inf = [(x[0] / tot, x[1]) for x in inf] + [(0.0, 0)] * (4 - len(inf))
                lin = tuple(cc ** 2.2 for cc in col)
                row = (*V[vi], *(n / (np.linalg.norm(n) or 1)), *lin, 0.0, 0.7, -1.0, *[float(x[1]) for x in inf], *[x[0] for x in inf])
                k = tuple(round(x, 5) for x in row)
                if k not in key: key[k] = len(verts); verts.append(row); part_of.append(pn)
                idx.append(key[k])
    verts = np.array(verts, dtype=np.float64)
    if len(verts) >= 32768: raise ValueError("too many vertices")
    # bind pose (no animation) in world, to set the creature's own frame
    bind = [sc_.world(b) @ T for (b, T) in bones]
    P = verts[:, :3]
    W = np.zeros((len(P), 3))
    for k in range(4):
        bi = verts[:, 12 + k].astype(int); wk = verts[:, 16 + k]
        M = np.array([bind[i] for i in bi])
        W += wk[:, None] * (np.einsum("nij,nj->ni", M[:, :3, :3], P) + M[:, :3, 3])
    # which way it faces: from the tail end to the head end along its longest flat axis
    lo, hi = W.min(0), W.max(0)
    ext = hi - lo
    head_names = ("Head", "head", "Neck", "Jaw")
    heads = [i for i, (b, _) in enumerate(bones) if any(h in sc_.name(b) for h in head_names)]
    fwd_axis = 0 if ext[0] > ext[2] else 2
    part_of = np.array(part_of)
    if flyer:
        # Flyers face across their wings (the shorter way across); which way: toward their eyes (a small mesh of their
        # own, on the front of the face), else their head
        fwd_axis = 0 if ext[0] < ext[2] else 2
        mid = (lo + hi) / 2
        small = [pn for pn in range(len(parts)) if 0 < (part_of == pn).sum() < 0.25 * len(part_of)]
        if small: hd = W[np.isin(part_of, small)].mean(0) - mid
        elif heads: hd = np.mean([sc_.world(bones[i][0])[:3, 3] for i in heads], axis=0) - mid
        else: hd = np.array([0.0, 0.0, 1.0])
        sign = 1.0 if hd[fwd_axis] >= 0 else -1.0
    elif heads:
        hp = np.mean([sc_.world(bones[i][0])[:3, 3] for i in heads], axis=0)
        mid = (lo + hi) / 2
        hd = hp - mid
        fwd_axis = 0 if abs(hd[0]) > abs(hd[2]) else 2
        sign = 1.0 if hd[fwd_axis] >= 0 else -1.0
    else:
        sign = 1.0
    # turn so the head points along +z (about y)
    yaw = {(2, 1.0): 0.0, (2, -1.0): np.pi, (0, 1.0): -np.pi / 2, (0, -1.0): np.pi / 2}[(fwd_axis, sign)]
    Rz = ry(yaw)
    W2 = (Rz[:3, :3] @ W.T).T
    lo, hi = W2.min(0), W2.max(0)
    length = max(hi[0] - lo[0], hi[2] - lo[2]) if flyer else (hi[2] - lo[2])
    s = 1.0 / length
    C = sc([s, s, s]) @ tr([-(lo[0] + hi[0]) / 2, -lo[1], -(lo[2] + hi[2]) / 2]) @ Rz
    # bake the clips
    stacks = sc_.stacks()
    baked = []
    for ours, theirs in clips.items():
        st = stacks.get(theirs)
        if st is None: raise ValueError("no clip %s (have %s)" % (theirs, list(stacks)))
        p = props70(sc_.objs[st])
        t0 = p.get("LocalStart", [0])[0]; t1 = p.get("LocalStop", [0])[0]
        if t1 <= t0: raise ValueError("empty clip %s" % theirs)
        active = sc_.curve_nodes_of(st)
        dur = (t1 - t0) / TICKS
        # (idling is slow: fewer frames will do)
        n = max(2, int(round(dur * (8.0 if ours == "idle" else FPS))))
        frames = []
        for f in range(n):
            t = t0 + (t1 - t0) * f / n
            mats = []
            for (b, T) in bones:
                M = C @ sc_.world(b, t, active) @ T
                mats.append(M[:3, :4].reshape(-1))
            frames.append(np.concatenate(mats))
        baked.append((ours, n, n / dur, np.array(frames)))
    return verts, np.array(idx, dtype=np.int64), len(bones), baked, C, W2 * s


def write(path, verts, idx, nb, clips):
    with open(path, "wb") as f:
        f.write(b"WSC1"); f.write(struct.pack("<iiii", len(verts), len(idx), nb, len(clips)))
        f.write(verts.astype("<f4").tobytes())
        f.write(idx.astype("<u2").tobytes())
        if len(idx) % 2: f.write(b"\0\0")
        for (name, n, fps, frames) in clips:
            f.write(name.encode("ascii")[:16].ljust(16, b"\0"))
            f.write(struct.pack("<if", n, fps))
            f.write(frames.astype("<f4").tobytes())


if __name__ == "__main__":
    src, out = sys.argv[1], sys.argv[2]
    os.makedirs(out, exist_ok=True)
    only = sys.argv[3:]
    for name, (f, flyer, clips) in CREATURES.items():
        if only and name not in only: continue
        verts, idx, nb, baked, C, W = convert(os.path.join(src, f), flyer, clips)
        write(os.path.join(out, "creature_%s.wsc" % name), verts, idx, nb, baked)
        e = W.max(0) - W.min(0)
        print("%-7s %5d vertices %5d triangles %2d bones  size %.2f x %.2f x %.2f  clips %s" % (
            name, len(verts), len(idx) // 3, nb, e[0], e[1], e[2], ", ".join("%s %d@%.0f" % (c[0], c[1], c[2]) for c in baked)))
