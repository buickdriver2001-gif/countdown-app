#!/usr/bin/env python3
"""Builds Wanderstar's station (exterior) out of Kenney's CC0 Space Kit pieces, and its hangar (interior) out of
Quaternius's CC0 Ultimate Modular Sci-Fi pieces, into .wsm meshes (see convert_obj.py) coloured per vertex from the
pieces' materials, with a plain white texture.

usage: compose_kit.py spacekit_2.0.zip modular_scifi.zip out_dir
       compose_kit.py --stations spacekit_2.0.zip out_dir     (only the other station designs)
       compose_kit.py --nature spacekit_2.0.zip out_dir       (only the crystal deposits, asteroids and the fuel cab)
       compose_kit.py --comet spacekit_2.0.zip out_dir        (only the Comet, the racer)
       compose_kit.py --battleship spacekit_2.0.zip out_dir   (only the battleship's turrets, reactor and the missile)
       compose_kit.py --places spacekit_2.0.zip out_dir       (only the places to find on worlds)
"""
import sys, struct, zipfile, math
import numpy as np
from PIL import Image

def load_obj(z, path, group=None):
    """(triangles as [(pos, normal, material)...] per corner, material colours) from an OBJ (and its MTL) in a zip
    (only the faces of [group], if given)."""
    txt = z.read(path).decode('utf-8', 'replace').split('\n')
    mtl_name = None
    for l in txt:
        if l.startswith('mtllib'): mtl_name = l.split(None, 1)[1].strip()
    mats = {}
    if mtl_name:
        base = path.rsplit('/', 1)[0] + '/' + mtl_name
        try:
            cur = None
            for l in z.read(base).decode().split('\n'):
                p = l.split()
                if not p: continue
                if p[0] == 'newmtl': cur = p[1]; mats[cur] = {'kd': (1, 1, 1), 'ke': (0, 0, 0)}
                elif p[0] == 'Kd' and cur: mats[cur]['kd'] = tuple(map(float, p[1:4]))
                elif p[0] == 'Ke' and cur: mats[cur]['ke'] = tuple(map(float, p[1:4]))
        except KeyError: pass
    V, N, tris, mat, grp = [], [], [], None, None
    for l in txt:
        p = l.split()
        if not p: continue
        if p[0] == 'v': V.append(tuple(map(float, p[1:4])))
        elif p[0] == 'vn': N.append(tuple(map(float, p[1:4])))
        elif p[0] == 'usemtl': mat = p[1]
        elif p[0] in ('g', 'o'): grp = p[1] if len(p) > 1 else None
        elif p[0] == 'f' and (group is None or grp == group):
            c = []
            for t in p[1:]:
                ix = t.split('/')
                vi = int(ix[0]); ni = int(ix[2]) if len(ix) > 2 and ix[2] else 0
                c.append((V[vi - 1 if vi > 0 else len(V) + vi], N[ni - 1 if ni > 0 else len(N) + ni] if ni else None))
            for k in range(1, len(c) - 1): tris.append((c[0], c[k], c[k + 1], mat))
    return tris, mats

class Mesh:
    def __init__(self): self.v = []
    def add(self, z, path, M, style=lambda mat, kd, ke: (kd, 0.35, 0.5, 0.0), group=None):
        """Adds a piece (or one group of it), through 4x4 matrix M (any scale), coloured by style(material, Kd, Ke) ->
        (rgb, metal, rough, glow)."""
        tris, mats = load_obj(z, path, group)
        if not tris: raise SystemExit('%s: nothing in group %s' % (path, group))
        A = M[:3, :3]; t = M[:3, 3]; Ninv = np.linalg.inv(A).T
        flip = np.linalg.det(A) < 0
        for (a, b, c, m) in tris:
            pts = [A @ np.array(p) + t for p, _ in (a, b, c)]
            fn = np.cross(pts[1] - pts[0], pts[2] - pts[0])
            if np.linalg.norm(fn) < 1e-12: continue
            if flip: pts = [pts[0], pts[2], pts[1]]; corners = [a, c, b]; fn = -fn
            else: corners = [a, b, c]
            mm = mats.get(m, {'kd': (1, 1, 1), 'ke': (0, 0, 0)})
            rgb, metal, rough, glow = style(m or '', mm['kd'], mm['ke'])
            lin = tuple(x ** 2.2 for x in rgb) if glow <= 0 else rgb
            for p, (_, n) in zip(pts, corners):
                nn = Ninv @ np.array(n) if n is not None else fn
                l = np.linalg.norm(nn) or 1
                self.v.append((*p, *(nn / l), *lin, metal, rough, glow, 0.0, 0.0))
    def write(self, out):
        # share identical vertices
        idx, uniq, keymap = [], [], {}
        for v in self.v:
            k = tuple(round(x, 4) for x in v)
            if k not in keymap:
                if len(uniq) >= 65535: raise SystemExit('%s: too many vertices' % out)
                keymap[k] = len(uniq); uniq.append(v)
            idx.append(keymap[k])
        bmin = [min(v[i] for v in uniq) for i in range(3)]; bmax = [max(v[i] for v in uniq) for i in range(3)]
        with open(out + '.wsm', 'wb') as f:
            f.write(b'WSM1'); f.write(struct.pack('<ii', len(uniq), len(idx))); f.write(struct.pack('<6f', *bmin, *bmax))
            for v in uniq: f.write(struct.pack('<14f', *v))
            f.write(struct.pack('<%dH' % len(idx), *idx))
            if len(idx) % 2: f.write(b'\0\0')
        Image.new('RGB', (4, 4), (255, 255, 255)).save(out + '.jpg', quality=95)
        print('%s: %d vertices, %d triangles, bounds %s %s' % (out, len(uniq), len(idx) // 3, [round(x, 1) for x in bmin], [round(x, 1) for x in bmax]))

def T(x, y, z):
    M = np.eye(4); M[:3, 3] = (x, y, z); return M
def S(sx, sy=None, sz=None):
    M = np.eye(4); M[0, 0] = sx; M[1, 1] = sy if sy is not None else sx; M[2, 2] = sz if sz is not None else sx; return M
def Rx(a):
    c, s = math.cos(a), math.sin(a); M = np.eye(4); M[1, 1] = c; M[1, 2] = -s; M[2, 1] = s; M[2, 2] = c; return M
def Ry(a):
    c, s = math.cos(a), math.sin(a); M = np.eye(4); M[0, 0] = c; M[0, 2] = s; M[2, 0] = -s; M[2, 2] = c; return M
def Rz(a):
    c, s = math.cos(a), math.sin(a); M = np.eye(4); M[0, 0] = c; M[0, 1] = -s; M[1, 0] = s; M[1, 1] = c; return M

def frame(X, Y, Z, c):
    """4x4 with columns X, Y, Z (the piece's own axes, in the result) and origin c."""
    M = np.eye(4); M[:3, 0] = X; M[:3, 1] = Y; M[:3, 2] = Z; M[:3, 3] = c; return M

def station(kit, out):
    """The trade station, ~160 m across: a long hexagonal hub (its docking bay a glowing gateway at the front, +z), a
    habitat ring round it on four spokes, dishes on the ring, a glass dome at the back. x is port, y up."""
    P = lambda n: 'Models/OBJ format/%s.obj' % n
    m = Mesh()
    hull = lambda mat, kd, ke: ({'metal': (0.86, 0.88, 0.92), 'metalDark': (0.55, 0.58, 0.64), 'metalRed': (0.98, 0.55, 0.12),
                                 'dark': (0.2, 0.22, 0.26)}.get(mat, kd), 0.45 if mat != 'dark' else 0.6, 0.4, 0.0)
    # The hub: two hexagonal drums back to back along z
    m.add(kit, P('hangar_roundB'), Rx(math.pi / 2) @ S(22), hull)
    m.add(kit, P('hangar_roundB'), Rx(-math.pi / 2) @ S(22), hull)
    # The docking bay: two gateways (one turned over) making a ring at the front, lit blue
    bay = lambda mat, kd, ke: ((0.35, 0.8, 1.0), 0.0, 0.4, 0.6) if mat == 'dark' else hull(mat, kd, ke)
    m.add(kit, P('gate_complex'), T(0, 0, 44) @ S(26), bay)
    m.add(kit, P('gate_complex'), T(0, 0, 44) @ Rz(math.pi) @ S(26), bay)
    # The habitat ring: pipe sections round a circle (its dark windows lit warm), with collars at every other joint
    R, n = 70.0, 20
    win = lambda mat, kd, ke: ((1.0, 0.72, 0.38), 0.0, 0.4, 0.28) if mat == 'dark' else hull(mat, kd, ke)
    for i in range(n):
        th = 2 * math.pi * i / n
        c = np.array([R * math.cos(th), R * math.sin(th), -5.0])
        Z = np.array([-math.sin(th), math.cos(th), 0.0]); Y = np.array([math.cos(th), math.sin(th), 0.0]); X = np.cross(Y, Z)
        L = 2 * math.pi * R / n * 1.04
        m.add(kit, P('pipe_straight'), frame(X, Y, Z, c) @ S(24, 24, L) @ T(0, -0.3, 0), win)
        if i % 2 == 0:
            th2 = th + math.pi / n
            c2 = np.array([R * math.cos(th2), R * math.sin(th2), -5.0])
            Z2 = np.array([-math.sin(th2), math.cos(th2), 0.0]); Y2 = np.array([math.cos(th2), math.sin(th2), 0.0]); X2 = np.cross(Y2, Z2)
            m.add(kit, P('pipe_ring'), frame(X2, Y2, Z2, c2) @ S(27, 27, 9) @ T(0, -0.3, 0), hull)
    # Four spokes out to the ring
    for k in range(4):
        th = math.pi / 4 + k * math.pi / 2
        Zs = np.array([math.cos(th), math.sin(th), 0.0]); Ys = np.array([0.0, 0.0, 1.0]); Xs = np.cross(Ys, Zs)
        m.add(kit, P('pipe_straight'), frame(Xs, Ys, Zs, Zs * 47 + np.array([0, 0, -5.0])) @ S(9, 9, 36) @ T(0, -0.3, 0), hull)
    # Dishes on the ring, facing out
    for th in (math.pi / 2, 3 * math.pi / 2, 0.0, math.pi):
        Y = np.array([math.cos(th), math.sin(th), 0.0]); Z = np.array([0.0, 0.0, 1.0]); X = np.cross(Y, Z)
        m.add(kit, P('satelliteDish_large'), frame(X, Y, Z, Y * (R + 7) + np.array([0, 0, -5.0])) @ S(11), hull)
    # The glass dome at the back
    dome = lambda mat, kd, ke: ((0.35, 0.75, 1.0), 0.0, 0.3, 0.55) if mat in ('dark', '_defaultMat') else hull(mat, kd, ke)
    m.add(kit, P('hangar_roundGlass'), T(0, 0, -39.6) @ Rx(-math.pi / 2) @ S(16), dome)
    m.write(out)

def hangar(mod, out):
    """The station's hangar, where a docked ship sits: 40 m by 30 m, 11 m high, a lit landing pad in the middle, windowed
    walls, vents and lights overhead, crates, consoles and pods round the edges. Floor at y = 0, open toward +z."""
    P = lambda n: 'Ultimate Modular Sci-Fi - Feb 2021/OBJ/%s.obj' % n
    m = Mesh()
    K = 2.5
    def style(mat, kd, ke):
        lin = tuple(min(1.0, c * 1.6) for c in kd)            # (the kit's colours are linear)
        rgb = tuple(c ** (1 / 2.2) for c in lin)
        if mat == 'Light': return ((0.75, 0.9, 1.0), 0.0, 0.4, 1.0)
        if mat == 'Glass': return ((0.25, 0.5, 0.8), 0.0, 0.2, 0.35)
        if mat in ('Accent', 'DarkAccent'): return (tuple(c ** (1 / 2.2) for c in (min(1, kd[0] * 2.2), min(1, kd[1] * 2.2), min(1, kd[2] * 2.2))), 0.3, 0.45, 0.0)
        return (rgb, 0.55 if mat in ('Main', 'DarkGrey') else 0.2, 0.5, 0.0)
    pad = lambda mat, kd, ke: ((1.0, 0.5, 0.12), 0.0, 0.4, 0.3) if mat in ('Accent', 'Light') else style(mat, kd, ke)
    # Floor: 4 by 3 tiles of 10 m, the middle two a landing pad
    for i in range(4):
        for j in range(3):
            x = -15 + i * 10; zc = -10 + j * 10
            centre = i in (1, 2) and j == 1
            m.add(mod, P('FloorTile_Basic2' if centre else 'FloorTile_Basic'), T(x, 0, zc) @ S(2 * K, K, 2 * K), pad if centre else style)
            # Roof overhead, facing down
            roof = ['RoofTile_Plate', 'RoofTile_OrangeVent', 'RoofTile_Details'][(i + j) % 3]
            m.add(mod, P(roof), T(x, 4.43 * K, zc) @ Rx(math.pi) @ S(2 * K, K, 2 * K), style)
    # Walls: the back (4 of 10 m), the two sides (3 each)
    back = ['Wall_1', 'LongWindow_Wall_SideA', 'LongWindow_Wall_SideA', 'Wall_3']
    for i, w in enumerate(back):
        m.add(mod, P(w), T(-15 + i * 10, 0, -15) @ S(K), style)
    for side in (-1, 1):
        for j, w in enumerate(['Wall_1', 'Window_Wall_SideA', 'Wall_3']):
            m.add(mod, P(w), T(side * 20, 0, -10 + j * 10) @ Ry(-side * math.pi / 2) @ S(K), style)
    # Columns at the joints
    for x in (-20, -10, 0, 10, 20):
        m.add(mod, P('Column_1'), T(x, 0, -15) @ S(K), style)
    for side in (-1, 1):
        for zc in (-5, 5, 15):
            m.add(mod, P('Column_2'), T(side * 20, 0, zc) @ S(K), style)
    # Things about the edges
    # (the kit's crates are very detailed, so only one)
    props = [('Props_Crate', -15.5, -12.2, 0.3), ('Props_Shelf_Tall', 7, -13.6, 0.0), ('Props_Shelf_Tall', 13, -13.6, 0.0),
             ('Props_Shelf', -10, -13.6, 0.0), ('Props_Computer', -4, -13.4, 0.0), ('Props_Computer', -1.8, -13.4, 0.0),
             ('Props_ComputerSmall', 2, -13.4, 0.0), ('Props_Pod', 16.5, 8, -math.pi / 2), ('Props_Capsule', -17.5, 8, 0.0),
             ('Props_Capsule', -17.5, 11, 0.0), ('Props_Vessel_Tall', -17.6, 1, 0.0), ('Props_Vessel_Tall', -17.6, -1.5, 0.0)]
    for n, x, zc, a in props:
        m.add(mod, P(n), T(x, 0.2, zc) @ Ry(a) @ S(K * 0.9), style)
    # The open front, where ships come in: posts at the corners, and a glowing guide strip across the floor
    for side in (-1, 1):
        m.add(mod, P('Column_2'), T(side * 20, 0, 15) @ S(K), style)
    edge = lambda mat, kd, ke: ((0.3, 0.75, 1.0), 0.0, 0.4, 0.5)
    for x in range(-15, 20, 10):
        m.add(mod, P('Details_Plate_Long'), T(x, 0.25, 14.2) @ Rx(-math.pi / 2) @ S(9, 4, 4), edge)
    m.write(out)

def station_variants(kit, out_dir):
    """More trade stations (a system picks one of these or the ring station above), each the same hub and glowing bay at
    the front (+z) as the ring station, about the same size (within ~90 m of its middle), x is port, y up:
    station_spoke: four arms out to hangar modules (two with dishes), a lattice mast and antennae at the back;
    station_twin: two habitat rings on spokes, dishes on the front ring, cargo craft moored to the back one;
    station_wheel: a broad deck round the hub like a wheel, buildings and parked craft on its face, a dome behind."""
    P = lambda n: 'Models/OBJ format/%s.obj' % n
    hull = lambda mat, kd, ke: ({'metal': (0.86, 0.88, 0.92), 'metalDark': (0.55, 0.58, 0.64), 'metalRed': (0.98, 0.55, 0.12),
                                 'dark': (0.2, 0.22, 0.26)}.get(mat, kd), 0.45 if mat != 'dark' else 0.6, 0.4, 0.0)
    bay = lambda mat, kd, ke: ((0.35, 0.8, 1.0), 0.0, 0.4, 0.6) if mat == 'dark' else hull(mat, kd, ke)
    win = lambda mat, kd, ke: ((1.0, 0.72, 0.38), 0.0, 0.4, 0.28) if mat == 'dark' else hull(mat, kd, ke)
    dome = lambda mat, kd, ke: ((0.35, 0.75, 1.0), 0.0, 0.3, 0.55) if mat in ('dark', '_defaultMat') else hull(mat, kd, ke)
    def core(m, back=True):
        # The hub (two hexagonal drums back to back along z) and the docking bay ring at the front, as on the ring station
        m.add(kit, P('hangar_roundB'), Rx(math.pi / 2) @ S(22), hull)
        m.add(kit, P('hangar_roundB'), Rx(-math.pi / 2) @ S(22), hull)
        m.add(kit, P('gate_complex'), T(0, 0, 44) @ S(26), bay)
        m.add(kit, P('gate_complex'), T(0, 0, 44) @ Rz(math.pi) @ S(26), bay)
        if back: m.add(kit, P('hangar_roundGlass'), T(0, 0, -39.6) @ Rx(-math.pi / 2) @ S(16), dome)
    def radial(th):
        Y = np.array([math.cos(th), math.sin(th), 0.0]); Z = np.array([0.0, 0.0, 1.0]); return np.cross(Y, Z), Y, Z
    def ring(m, R, n, zc):
        # A habitat ring of pipe sections round the hub at z = zc (its windows lit), collars at every other joint
        for i in range(n):
            th = 2 * math.pi * i / n
            c = np.array([R * math.cos(th), R * math.sin(th), zc])
            Z = np.array([-math.sin(th), math.cos(th), 0.0]); Y = np.array([math.cos(th), math.sin(th), 0.0]); X = np.cross(Y, Z)
            m.add(kit, P('pipe_straight'), frame(X, Y, Z, c) @ S(18, 18, 2 * math.pi * R / n * 1.04) @ T(0, -0.3, 0), win)
            if i % 2 == 0:
                th2 = th + math.pi / n
                c2 = np.array([R * math.cos(th2), R * math.sin(th2), zc])
                Z2 = np.array([-math.sin(th2), math.cos(th2), 0.0]); Y2 = np.array([math.cos(th2), math.sin(th2), 0.0]); X2 = np.cross(Y2, Z2)
                m.add(kit, P('pipe_ring'), frame(X2, Y2, Z2, c2) @ S(21, 21, 7) @ T(0, -0.3, 0), hull)
    def spoke(m, th, r0, r1, zc, w):
        Zs = np.array([math.cos(th), math.sin(th), 0.0]); Ys = np.array([0.0, 0.0, 1.0]); Xs = np.cross(Ys, Zs)
        m.add(kit, P('pipe_straight'), frame(Xs, Ys, Zs, Zs * (r0 + r1) / 2 + np.array([0, 0, zc])) @ S(w, w, r1 - r0) @ T(0, -0.3, 0), hull)

    # The spoke station
    m = Mesh(); core(m, back=False)
    for k in range(4):
        th = math.pi / 4 + k * math.pi / 2
        spoke(m, th, 18, 60, -5, 8)
        X, Y, Z = radial(th)
        # a hangar module at the end, its roof facing out, lit windows down its sides
        m.add(kit, P('hangar_largeA' if k % 2 == 0 else 'hangar_largeB'), frame(X, Y, Z, Y * 58 + np.array([0, 0, -5])) @ S(13), win)
        if k % 2 == 0: m.add(kit, P('satelliteDish_detailed'), frame(X, Y, Z, Y * 71 + np.array([0, 0, -5])) @ S(16), hull)
        else: m.add(kit, P('machine_wireless'), frame(X, Y, Z, Y * 71 + np.array([0, 0, -5])) @ S(15), hull)
    # a lattice mast out the back, antennae at its end
    for j in range(3):
        m.add(kit, P('structure_detailed'), T(0, 0, -36 - j * 14) @ Rx(-math.pi / 2) @ S(14), hull)
    m.add(kit, P('machine_wireless'), T(0, 0, -78) @ Rx(-math.pi / 2) @ S(14), hull)
    m.write(out_dir + '/station_spoke')

    # The twin-ring station
    m = Mesh(); core(m)
    ring(m, 52.0, 14, 10.0); ring(m, 52.0, 14, -22.0)
    for k in range(4):
        spoke(m, k * math.pi / 2, 16, 46, 10.0, 7)
        spoke(m, math.pi / 4 + k * math.pi / 2, 16, 46, -22.0, 7)
    for k in range(4):
        th = math.pi / 4 + k * math.pi / 2
        X, Y, Z = radial(th)
        m.add(kit, P('satelliteDish_large' if k % 2 == 0 else 'satelliteDish_detailed'), frame(X, Y, Z, Y * 60 + np.array([0, 0, 10.0])) @ S(10 if k % 2 == 0 else 13), hull)
    # cargo craft moored to the back ring, nose to tail along it
    for th, craft in ((math.pi / 2, 'craft_cargoA'), (3 * math.pi / 2, 'craft_cargoB'), (0.0, 'craft_miner')):
        X, Y, Z = radial(th)
        m.add(kit, P(craft), frame(-Z, Y, X, Y * 60 + np.array([0, 0, -22.0])) @ S(11), hull)
    m.write(out_dir + '/station_twin')

    # The wheel station: a deck of platform tiles round the hub, its face toward the bay
    m = Mesh(); core(m)
    n = 12
    for i in range(n):
        th = 2 * math.pi * (i + 0.5) / n
        Rr = np.array([math.cos(th), math.sin(th), 0.0]); Tt = np.array([-math.sin(th), math.cos(th), 0.0]); N = np.array([0.0, 0.0, 1.0])
        for rr, sz in ((34.0, 13.0), (60.0, 14.0)):
            # (each tile as wide as its share of the way round, a little more so they meet)
            m.add(kit, P('platform_large'), frame(Tt, N, Rr, Rr * rr + np.array([0, 0, -6.0])) @ S(math.pi * rr / n * 1.04, 4, sz), hull)
    # buildings and craft on its face, and dishes round its rim
    for k in range(4):
        th = k * math.pi / 2 + math.pi / 4
        Rr = np.array([math.cos(th), math.sin(th), 0.0]); Tt = np.array([-math.sin(th), math.cos(th), 0.0]); N = np.array([0.0, 0.0, 1.0])
        m.add(kit, P('hangar_smallA' if k % 2 == 0 else 'corridor_window'), frame(Tt, N, Rr, Rr * 52 + np.array([0, 0, -5.0])) @ S(12), win)
        th2 = k * math.pi / 2
        R2 = np.array([math.cos(th2), math.sin(th2), 0.0]); T2 = np.array([-math.sin(th2), math.cos(th2), 0.0])
        m.add(kit, P('craft_miner' if k % 2 == 0 else 'craft_cargoA'), frame(T2, N, R2, R2 * 54 + np.array([0, 0, -5.0])) @ S(9), hull)
        m.add(kit, P('satelliteDish'), frame(np.cross(R2, N), R2, N, R2 * 74 + np.array([0, 0, -6.0])) @ S(12), hull)
    m.write(out_dir + '/station_wheel')

def nature_parts(kit, out_dir):
    """Mineral deposits (crystals_a/b/c: Kenney's rock_crystals, rock_crystalsLargeA and B, about 1.3 m across and 1.4 m
    high, standing on +y from the ground: the crystal white and glowing, coloured for each mineral in the game, the rock
    dark), and asteroids (asteroid_a/b/c: Kenney's meteor_detailed, meteor, and rock_largeA with rock_largeB turned
    under it: lumpy rocks about 2 across, centred on the origin, in rock greys)."""
    P = lambda n: 'Models/OBJ format/%s.obj' % n
    crystal = lambda mat, kd, ke: ((1.0, 1.0, 1.0), 0.05, 0.12, 0.5) if mat == 'crystal' else ((0.25, 0.24, 0.23), 0.0, 0.8, 0.0)
    for name, piece, k in (('crystals_a', 'rock_crystals', S(1.5, 4.0, 1.5)), ('crystals_b', 'rock_crystalsLargeA', S(1.5, 2.6, 1.5)),
                           ('crystals_c', 'rock_crystalsLargeB', S(1.45, 2.5, 1.45))):
        m = Mesh(); m.add(kit, P(piece), T(0, -0.05, 0) @ k, crystal); m.write(out_dir + '/' + name)
    stone = lambda mat, kd, ke: ((0.26, 0.24, 0.22) if mat == 'rockTrack' else (0.2, 0.19, 0.18), 0.05, 0.9, 0.0)
    m = Mesh(); m.add(kit, P('meteor_detailed'), S(2.4) @ T(0, -0.37, 0), stone); m.write(out_dir + '/asteroid_a')
    m = Mesh(); m.add(kit, P('meteor'), Ry(1.1) @ S(2.4, 2.1, 2.4) @ T(0, -0.37, 0), stone); m.write(out_dir + '/asteroid_b')
    m = Mesh()
    m.add(kit, P('rock_largeA'), S(2.1), stone)
    m.add(kit, P('rock_largeB'), Ry(0.9) @ Rx(math.pi) @ S(2.0, 1.7, 2.0), stone)
    m.write(out_dir + '/asteroid_c')

def fuel_cab(kit, out_dir):
    """The fuel cab (cab.wsm + cab.jpg): Kenney's craft_cargoB (CC0), its two long side hulls the tanks, 20 m long,
    nose +z, x port, in a taxi's livery: cab yellow, black trim, a black-and-white checker band along both sides and a
    lit roof sign. The openings at the front of its side hulls are lit as headlamps, those at the back as its engines
    (FuelCab.ENGINES). Its middle about the origin (y from -3.2). The texture (cab.jpg) carries the livery: its top
    half is plain yellow, its bottom half the side band, laid on each side face along the cab's length."""
    P = lambda n: 'Models/OBJ format/%s.obj' % n
    dark = (0.08, 0.08, 0.09)
    body = (1.0, 1.0, 1.0)     # (the texture gives the yellow)
    paint = lambda mat, kd, ke: {'metalDark': (body, 0.15, 0.4, 0.0), 'metal': (body, 0.15, 0.4, 0.0),
                                 'metalRed': (body, 0.15, 0.4, 0.0)}.get(mat, (dark, 0.5, 0.5, 0.0))
    m = Mesh(); m.add(kit, P('craft_cargoB'), T(0, -3.2, 0) @ S(8.0), paint)
    dk = tuple(c ** 2.2 for c in dark)
    for i, v in enumerate(m.v):
        if max(abs(v[6] - dk[0]), abs(v[7] - dk[1]), abs(v[8] - dk[2])) > 1e-6: continue
        if abs(v[0]) > 2.5 and v[2] > 7.5:
            m.v[i] = (*v[:6], 1.0, 0.85, 0.55, 0.0, 0.4, 0.5, v[12], v[13])     # headlamps
        elif abs(v[0]) > 2.5 and v[2] < -7.5:
            m.v[i] = (*v[:6], 1.0, 0.45, 0.15, 0.0, 0.4, 0.45, v[12], v[13])    # engines
    # The livery: body faces looking out to either side get the checker band, the rest plain yellow
    zs = [v[2] for v in m.v]; z0, z1 = min(zs), max(zs)
    side = [k for k in range(0, len(m.v), 3) if m.v[k][6] > 0.99 and m.v[k][11] <= 0 and all(abs(m.v[k + q][3]) > 0.8 for q in range(3))]
    ys = [m.v[k + q][1] for k in side for q in range(3)]; y0, y1 = min(ys), max(ys)
    sides = set(side)
    for k in range(0, len(m.v), 3):
        for q in range(3):
            v = m.v[k + q]
            if k in sides:
                u = (v[2] - z0) / (z1 - z0); vv = 0.5 + 0.5 * (v[1] - y0) / max(1e-6, y1 - y0)
                m.v[k + q] = (*v[:12], u, vv * 0.999)
            else:
                m.v[k + q] = (*v[:12], 0.5, 0.25)
    # The roof sign: a small box on top, lit warm white
    top = max(v[1] for v in m.v)
    def box(cx, cy, cz, sx, sy, sz, rgb, glow):
        lin = tuple(c ** 2.2 for c in rgb) if glow <= 0 else rgb
        for ax in range(3):
            for sg in (-1, 1):
                n = [0, 0, 0]; n[ax] = sg
                a1, a2 = [a for a in range(3) if a != ax]
                corners = []
                for (p1, p2) in ((-1, -1), (1, -1), (1, 1), (-1, 1)):
                    c = [0, 0, 0]; c[ax] = sg; c[a1] = p1; c[a2] = p2
                    corners.append((cx + c[0] * sx, cy + c[1] * sy, cz + c[2] * sz))
                # wind so the face looks outward
                e1 = np.subtract(corners[1], corners[0]); e2 = np.subtract(corners[2], corners[0])
                if np.dot(np.cross(e1, e2), n) < 0: corners = corners[::-1]
                for tri in ((0, 1, 2), (0, 2, 3)):
                    for t in tri: m.v.append((*corners[t], *n, *lin, 0.0, 0.5, glow, 0.5, 0.25))
    box(0.0, top + 0.45, 1.2, 1.1, 0.45, 0.55, (1.0, 0.86, 0.45), 1.2)
    box(0.0, top + 0.04, 1.2, 1.25, 0.06, 0.7, (0.05, 0.05, 0.055), 0.0)
    m.write(out_dir + '/cab')
    tex = cab_livery()
    tex.save(out_dir + '/cab.jpg', quality=92)
    print('cab livery: %d side triangles, side band y %.2f..%.2f, length z %.1f..%.1f' % (len(side), y0, y1, z0, z1))

def cab_livery(W=512):
    """The cab's texture: top half plain cab yellow; bottom half the side band (yellow, a black line, two rows of
    black and white checks, a black line, yellow)."""
    Y = (247, 193, 27); K = (18, 18, 20); Wt = (240, 240, 235)
    im = Image.new('RGB', (W, W), Y)
    from PIL import ImageDraw
    d = ImageDraw.Draw(im)
    h0 = W // 2
    band_top = h0 + int(W * 0.5 * 0.40); band_bot = h0 + int(W * 0.5 * 0.62)
    line = max(2, W // 128)
    d.rectangle((0, band_top - line, W, band_top), fill=K)
    d.rectangle((0, band_bot, W, band_bot + line), fill=K)
    rows = 2; n = 22
    sh = (band_bot - band_top) / rows; sw = W / n
    for r in range(rows):
        for c in range(n):
            col = K if (r + c) % 2 == 0 else Wt
            d.rectangle((int(c * sw), int(band_top + r * sh), int((c + 1) * sw) - 1, int(band_top + (r + 1) * sh) - 1), fill=col)
    return im

def comet(kit, out_dir):
    """The Comet (comet.wsm), the racer you can buy: Kenney's craft_speederD, 11 m long, nose +z, x port, belly at
    y -0.9 like the other ships, in white with racing-blue trim; the backs of its two engines glow blue (brighter with
    the throttle: they're more than 4 m aft, so the ship shader treats them as engines)."""
    P = lambda n: 'Models/OBJ format/%s.obj' % n
    dark = (0.06, 0.06, 0.07)
    # (fairly matt: its big flat panels would otherwise catch the sun like mirrors)
    paint = lambda mat, kd, ke: {'metal': ((0.93, 0.94, 0.96), 0.2, 0.55, 0.0), 'metalDark': ((0.3, 0.32, 0.36), 0.6, 0.5, 0.0),
                                 'metalRed': ((0.1, 0.42, 1.0), 0.2, 0.5, 0.0)}.get(mat, (dark, 0.5, 0.35, 0.0))
    m = Mesh(); m.add(kit, P('craft_speederD'), T(0, -0.9, 0) @ S(5.0), paint)
    dk = tuple(c ** 2.2 for c in dark)
    for i, v in enumerate(m.v):
        if max(abs(v[6] - dk[0]), abs(v[7] - dk[1]), abs(v[8] - dk[2])) > 1e-6: continue
        if v[2] < -4.5:
            m.v[i] = (*v[:6], 0.45, 0.78, 1.0, 0.0, 0.4, 0.3, v[12], v[13])      # the engines' glow
    m.write(out_dir + '/comet')

# The pirate battleship's parts, in its own units (1 = 100 m; its hull is 100 long), painted to go with its red hull
BS_PAINT = {'metal': ((0.52, 0.47, 0.42), 0.55, 0.42, 0.0), 'metalDark': ((0.22, 0.2, 0.2), 0.6, 0.45, 0.0),
            'metalRed': ((0.62, 0.1, 0.07), 0.3, 0.45, 0.0), 'dark': ((0.07, 0.07, 0.08), 0.35, 0.6, 0.0)}
TURRET_FOOT = 1.8   # (how far below where a turret's head turns its foot stands on the hull: 180 m)

def battleship_parts(kit, out_dir):
    """The battleship's turrets: Kenney's turret_double (bs_turret_base, bs_turret_head) and turret_single
    (bs_turret1_base, bs_turret1_head), each base and head about the point the head turns on (the origin), barrels toward
    +z, up +y, the base's foot TURRET_FOOT below it. The reactor (bs_reactor): Kenney's glass dome (hangar_roundGlass)
    set into the stern, facing aft (-z), its glass glowing (brightened in the game as the reactor pulses), centred on the
    reactor's middle."""
    P = lambda n: 'Models/OBJ format/%s.obj' % n
    paint = lambda mat, kd, ke: BS_PAINT.get(mat, (kd, 0.4, 0.5, 0.0))
    # (piece, its head's middle in the piece's own height, the name)
    for piece, pivot, name in (('turret_double', 0.5, 'bs_turret'), ('turret_single', 0.6, 'bs_turret1')):
        k = TURRET_FOOT / pivot
        at = T(0, -TURRET_FOOT, 0) @ S(k)
        base = Mesh(); base.add(kit, P(piece), at, paint, group=piece); base.write(out_dir + '/' + name + '_base')
        head = Mesh(); head.add(kit, P(piece), at, paint, group='turret'); head.write(out_dir + '/' + name + '_head')
    # The dome's foot on the stern's face (47.3 aft of the middle; the reactor's middle is 48.5 aft), 2 across the glass
    glass = lambda mat, kd, ke: ((1.0, 0.42, 0.14), 0.0, 0.3, 0.75) if mat in ('_defaultMat', 'dark') else paint(mat, kd, ke)
    reactor = Mesh(); reactor.add(kit, P('hangar_roundGlass'), T(0, 0, 1.2) @ Rx(-math.pi / 2) @ S(2.0), glass)
    reactor.write(out_dir + '/bs_reactor')
    # A missile: Kenney's rocket pieces stacked (fins, two fuel tanks, the nose), 2.5 m long and 0.4 m across, nose +z,
    # its middle at the origin
    rocket = {'metal': ((0.86, 0.87, 0.9), 0.5, 0.35, 0.0), 'metalDark': ((0.24, 0.25, 0.28), 0.6, 0.4, 0.0),
              'metalRed': ((0.9, 0.2, 0.08), 0.3, 0.4, 0.0), 'dark': ((0.07, 0.07, 0.08), 0.4, 0.5, 0.0),
              '_defaultMat': ((0.3, 0.7, 1.0), 0.0, 0.3, 0.0)}
    rk = lambda mat, kd, ke: rocket.get(mat, (kd, 0.4, 0.5, 0.0))
    missile = Mesh(); h = 0.0
    for piece, height in (('rocket_finsA', 0.7), ('rocket_fuelA', 0.5), ('rocket_fuelA', 0.5), ('rocket_topA', 0.8)):
        missile.add(kit, P(piece), Rx(math.pi / 2) @ T(0, h - 1.25, 0) @ S(0.4, 1.0, 0.4), rk)
        h += height
    missile.write(out_dir + '/missile')


def add_box(m, M, c, h, rgb, metal=0.0, rough=0.6, glow=0.0):
    """A box centred at c with half sizes h (its own axes), put through 4x4 matrix M, into Mesh m."""
    A = M[:3, :3]; t = M[:3, 3]; Ninv = np.linalg.inv(A).T
    lin = tuple(x ** 2.2 for x in rgb) if glow <= 0 else tuple(rgb)
    for ax in range(3):
        for sg in (-1, 1):
            n = [0.0, 0.0, 0.0]; n[ax] = sg
            a1, a2 = [a for a in range(3) if a != ax]
            corners = []
            for (p1, p2) in ((-1, -1), (1, -1), (1, 1), (-1, 1)):
                q = [0.0, 0.0, 0.0]; q[ax] = sg; q[a1] = p1; q[a2] = p2
                corners.append(A @ np.array([c[k] + q[k] * h[k] for k in range(3)]) + t)
            nn = Ninv @ np.array(n); nn = nn / np.linalg.norm(nn)
            if np.dot(np.cross(corners[1] - corners[0], corners[2] - corners[0]), nn) < 0: corners = corners[::-1]
            for tri in ((0, 1, 2), (0, 2, 3)):
                for k in tri: m.v.append((*corners[k], *nn, *lin, metal, rough, glow, 0.0, 0.0))

def places(kit, out_dir):
    """The places to find on worlds, each standing on +y with its front (where you use it) toward +z and the ground at
    y = 0. Their feet reach well below the ground, so they never float where it dips:
      pod      a supply pod (Kenney's rocket base, fuel tank and nose), white and teal, a lamp on top and a lit hatch
      crater   the scorched ring a pod or a wreck sits in (Kenney's craterLarge, plain grey: tinted to each world's rock)
      outpost  an abandoned outpost: Kenney's round hangar on a pad, a dish, a generator, barrels and a lit terminal
      wreck    a crashed ship: Kenney's speeder nose down and burnt, a broken frame, a fin and barrels thrown clear
      monolith an ancient monolith: a tall dark stone on a stepped plinth, its glyphs glowing, a ring of standing stones
    Rock and stone take glow -1 (no panel lines in the game's shader)."""
    P = lambda n: 'Models/OBJ format/%s.obj' % n
    # The supply pod: 4 m across its legs, 4.9 m high, a little askew where it came down
    pod_paint = {'metal': ((0.9, 0.91, 0.93), 0.35, 0.4, 0.0), 'metalDark': ((0.5, 0.53, 0.57), 0.5, 0.45, 0.0),
                 'metalRed': ((0.1, 0.62, 0.6), 0.25, 0.45, 0.0), 'dark': ((0.08, 0.08, 0.09), 0.4, 0.5, 0.0),
                 '_defaultMat': ((0.4, 0.95, 0.9), 0.0, 0.3, 0.8)}
    pp = lambda mat, kd, ke: pod_paint.get(mat, (kd, 0.4, 0.5, 0.0))
    k = 2.2
    tilt = T(0, -0.5, 0) @ Rz(0.09) @ Rx(-0.07)
    pod = Mesh()
    pod.add(kit, P('rocket_baseA'), tilt @ S(k), pp)
    pod.add(kit, P('rocket_fuelA'), tilt @ S(k) @ T(0, 0.95, 0), pp)
    pod.add(kit, P('rocket_topA'), tilt @ S(k) @ T(0, 1.45, 0), pp)
    add_box(pod, tilt, (0, 2.25 * k + 0.12, 0), (0.16, 0.14, 0.16), (0.55, 1.0, 0.95), 0.0, 0.3, 1.0)           # the lamp
    add_box(pod, tilt, (0, 1.2 * k, 0.5 * k + 0.02), (0.34, 0.55, 0.03), (0.3, 0.9, 0.85), 0.0, 0.3, 0.75)      # the hatch
    pod.write(out_dir + '/pod')
    # The crater: 9 m across, its rim 0.45 m high, its foot 0.85 m down
    rock = lambda mat, kd, ke: ((0.78, 0.78, 0.78) if mat == 'rock' else (0.55, 0.55, 0.55), 0.0, 0.95, -1.0)
    cr = Mesh(); cr.add(kit, P('craterLarge'), T(0, -0.85, 0) @ S(10.0, 11.0, 10.0), rock); cr.write(out_dir + '/crater')
    # The outpost: a round hangar on a pad, about 14 by 12 m, 6 m high
    worn = {'metal': ((0.74, 0.74, 0.72), 0.35, 0.55, 0.0), 'metalDark': ((0.42, 0.43, 0.45), 0.5, 0.55, 0.0),
            'metalRed': ((0.78, 0.42, 0.12), 0.25, 0.55, 0.0), 'dark': ((0.12, 0.12, 0.13), 0.4, 0.6, 0.0),
            '_defaultMat': ((1.0, 0.75, 0.4), 0.0, 0.4, 0.7)}
    wp = lambda mat, kd, ke: worn.get(mat, (kd, 0.4, 0.55, 0.0))
    out = Mesh()
    add_box(out, np.eye(4), (0, -1.6, -0.5), (7.2, 1.85, 6.2), (0.34, 0.35, 0.37), 0.4, 0.7, 0.0)               # the pad
    out.add(kit, P('hangar_roundB'), T(0, 0.25, -1.6) @ S(3.2), wp)
    out.add(kit, P('satelliteDish'), T(-5.4, 0.25, 2.6) @ Ry(0.6) @ S(5.0), wp)
    out.add(kit, P('machine_generator'), T(5.3, 0.25, -3.4) @ Ry(-1.57) @ S(3.4), wp)
    out.add(kit, P('barrels'), T(5.0, 0.25, 2.2) @ Ry(0.3) @ S(3.2), wp)
    out.add(kit, P('machine_wireless'), T(0.0, 0.25, 4.1) @ S(2.6), wp)                                      # the terminal
    add_box(out, np.eye(4), (0.0, 1.35, 4.55), (0.62, 0.36, 0.03), (0.35, 0.85, 1.0), 0.0, 0.3, 0.85)          # its screen
    add_box(out, np.eye(4), (-6.3, 2.0, -5.6), (0.09, 1.8, 0.09), (0.3, 0.3, 0.32), 0.6, 0.5, 0.0)            # a lamp post
    add_box(out, np.eye(4), (-6.3, 3.95, -5.6), (0.22, 0.16, 0.22), (1.0, 0.8, 0.5), 0.0, 0.4, 1.0)
    out.write(out_dir + '/outpost')
    # The wreck: a 10 m ship nose down in the ground, rolled over, scorched; pieces thrown clear
    burnt = {'metal': ((0.36, 0.35, 0.34), 0.45, 0.7, 0.0), 'metalDark': ((0.2, 0.2, 0.2), 0.5, 0.75, 0.0),
             'metalRed': ((0.42, 0.2, 0.09), 0.3, 0.75, 0.0), 'dark': ((0.05, 0.05, 0.05), 0.3, 0.8, 0.0),
             '_defaultMat': ((1.0, 0.45, 0.12), 0.0, 0.5, 0.6)}
    bp = lambda mat, kd, ke: burnt.get(mat, (kd, 0.4, 0.7, 0.0))
    wr = Mesh()
    wr.add(kit, P('craft_speederA'), T(0, -0.9, 0.4) @ Rz(0.32) @ Rx(0.36) @ S(5.0), bp)
    wr.add(kit, P('structure_detailed'), T(-5.6, -0.7, -2.5) @ Rz(0.5) @ Ry(0.4) @ S(2.2), bp)
    wr.add(kit, P('rocket_finsA'), T(5.8, -0.35, 3.6) @ Rx(1.2) @ Ry(0.8) @ S(1.8), bp)
    wr.add(kit, P('barrels'), T(4.6, -0.2, -4.4) @ Rz(1.45) @ S(2.6), bp)
    for (x, y, z, sx) in ((1.2, 1.5, 4.4, 0.35), (-1.4, 0.9, 3.1, 0.28), (0.4, 2.6, 1.0, 0.22)):              # embers
        add_box(wr, np.eye(4), (x, y, z), (sx, sx * 0.6, sx), (1.0, 0.42, 0.12), 0.0, 0.5, 0.9)
    wr.write(out_dir + '/wreck')
    # The monolith: a dark stone 7.5 m high on a stepped plinth, glyphs glowing up both faces, a ring of standing stones
    mono = Mesh(); I = np.eye(4)
    grey = (0.42, 0.4, 0.37); basalt = (0.17, 0.16, 0.18); glyph = (0.22, 0.55, 1.0)
    add_box(mono, I, (0, -1.0, 0), (2.7, 1.3, 2.7), grey, 0.0, 0.9, -1.0)
    add_box(mono, I, (0, 0.55, 0), (1.95, 0.25, 1.95), grey, 0.0, 0.9, -1.0)
    add_box(mono, I, (0, 1.0, 0), (1.35, 0.2, 1.35), grey, 0.0, 0.9, -1.0)
    add_box(mono, I, (0, 4.6, 0), (0.78, 3.4, 0.36), basalt, 0.1, 0.55, -1.0)
    add_box(mono, I, (0, 8.15, 0), (0.58, 0.15, 0.28), basalt, 0.1, 0.55, -1.0)
    import random
    rnd = random.Random(7)
    for side in (1, -1):
        y = 2.0
        while y < 7.4:
            # each glyph: two or three short bars, a different pattern each time
            for b in range(rnd.choice((2, 3))):
                w = rnd.choice((0.12, 0.2, 0.3)); hgt = rnd.choice((0.05, 0.12, 0.2))
                x = rnd.uniform(-0.42, 0.42); dy = rnd.uniform(-0.15, 0.15)
                add_box(mono, I, (x, y + dy, side * 0.375), (w, hgt, 0.02), glyph, 0.0, 0.3, 0.9)
            y += 0.75
    for i in range(6):
        a = i * math.pi / 3 + 0.3
        r = 4.6 + rnd.uniform(-0.3, 0.3)
        h = rnd.uniform(0.9, 1.5)
        M = T(r * math.cos(a), 0, r * math.sin(a)) @ Ry(-a) @ Rz(rnd.uniform(-0.18, 0.18)) @ Rx(rnd.uniform(-0.12, 0.12))
        add_box(mono, M, (0, h - 0.8, 0), (0.32, h + 0.8, 0.26), grey, 0.0, 0.92, -1.0)
    mono.write(out_dir + '/monolith')

if __name__ == '__main__':
    if sys.argv[1] == '--comet':
        comet(zipfile.ZipFile(sys.argv[2]), sys.argv[3])
        sys.exit(0)
    if sys.argv[1] == '--nature':
        nature_parts(zipfile.ZipFile(sys.argv[2]), sys.argv[3])
        fuel_cab(zipfile.ZipFile(sys.argv[2]), sys.argv[3])
        sys.exit(0)
    if sys.argv[1] == '--stations':
        station_variants(zipfile.ZipFile(sys.argv[2]), sys.argv[3])
        sys.exit(0)
    if sys.argv[1] == '--places':
        places(zipfile.ZipFile(sys.argv[2]), sys.argv[3])
        sys.exit(0)
    if sys.argv[1] == '--battleship':
        battleship_parts(zipfile.ZipFile(sys.argv[2]), sys.argv[3])
        sys.exit(0)
    kit = zipfile.ZipFile(sys.argv[1])
    station(kit, sys.argv[3] + '/station')
    hangar(zipfile.ZipFile(sys.argv[2]), sys.argv[3] + '/hangar')
