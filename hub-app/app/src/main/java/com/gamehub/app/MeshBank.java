package com.gamehub.app;

import java.util.ArrayList;

/**
 * The shapes NEXUS's spinning objects can take (all made up in code), and the ones people draw themselves in Object
 * Studio (an outline turned round an upright, like clay on a potter's wheel). Plain Java with no Android parts, so
 * each shape can be built and checked off the phone too.
 *
 * Every shape is a closed solid: triangles wound so that (b − a) × (c − a) points outwards (the same way as the
 * original crystal), y up. Each comes with its "feature" edges (the creases and outlines worth drawing, not the
 * seams between the small faces of a smooth part) and, for smooth shapes, a normal at each corner.
 */
public final class MeshBank {
    private MeshBank() {}

    public static final String[] SHAPE_IDS = {"crystal", "gem", "shard", "orb", "cube", "star", "rune", "potion", "ring", "coin", "sword", "custom"};
    public static final String[] SHAPE_NAMES = {"Crystal", "Gem", "Shard", "Orb", "Cube", "Star", "Rune stone", "Potion", "Ring", "Coin", "Sword", "Your own"};
    /** The shapes taken in turn when the objects are mixed (Settings → Spinning objects → Mix shapes). */
    public static final String[] MIX = {"crystal", "gem", "star", "orb", "potion", "shard", "ring", "coin", "sword", "rune", "cube"};

    public static String name(String id) {
        for (int i = 0; i < SHAPE_IDS.length; i++) if (SHAPE_IDS[i].equals(id)) return SHAPE_NAMES[i];
        return SHAPE_NAMES[0];
    }

    /** A ready shape: corners, triangles, edges to draw, and (smooth shapes) corner normals. */
    public static final class Mesh {
        public float[] x, y, z;
        public int[] tri;
        /** Edges worth drawing: corners edgeA[i]–edgeB[i], between triangles edgeF1[i] and edgeF2[i] (−1: none). */
        public int[] edgeA, edgeB, edgeF1, edgeF2;
        /** Lines drawn on a face (the rune on a rune stone): corners decoA[i]–decoB[i], shown when triangle decoF[i] faces you. */
        public int[] decoA = new int[0], decoB = new int[0], decoF = new int[0];
        public boolean smooth;
        /** Corner normals (smooth shapes only). */
        public float[] nx, ny, nz;
        public int vertices() { return x.length; }
        public int faces() { return tri.length / 3; }
    }

    // ------------------------------------------------------------------ building

    /** A shape being put together. */
    private static final class B {
        final ArrayList<float[]> v = new ArrayList<>();
        final ArrayList<int[]> t = new ArrayList<>();
        final ArrayList<int[]> deco = new ArrayList<>();
        int add(double x, double y, double z) { v.add(new float[]{(float) x, (float) y, (float) z}); return v.size() - 1; }
        void tri(int a, int b, int c) { t.add(new int[]{a, b, c}); }
        void quad(int a, int b, int c, int d) { tri(a, b, c); tri(a, c, d); }
        /** Turns every triangle added since [from] to face away from the point (cx, cy, cz) (for convex parts). */
        void faceOut(int from, double cx, double cy, double cz) {
            for (int i = from; i < t.size(); i++) {
                int[] f = t.get(i);
                float[] a = v.get(f[0]), b = v.get(f[1]), c = v.get(f[2]);
                double[] n = cross(a, b, c);
                double mx = (a[0] + b[0] + c[0]) / 3 - cx, my = (a[1] + b[1] + c[1]) / 3 - cy, mz = (a[2] + b[2] + c[2]) / 3 - cz;
                if (n[0] * mx + n[1] * my + n[2] * mz < 0) { int s = f[1]; f[1] = f[2]; f[2] = s; }
            }
        }
    }

    private static double[] cross(float[] a, float[] b, float[] c) {
        double ax = b[0] - a[0], ay = b[1] - a[1], az = b[2] - a[2];
        double bx = c[0] - a[0], by = c[1] - a[1], bz = c[2] - a[2];
        return new double[]{ay * bz - az * by, az * bx - ax * bz, ax * by - ay * bx};
    }

    /** The shape [id] (the person's own outline for "custom": [profile] radii from top to bottom, [sides] round). */
    public static Mesh build(String id, float[] profile, int sides) {
        switch (id) {
            case "gem": return finish(gem(), 1.6, 25, false);
            case "shard": return finish(shard(), 1.75, 25, false);
            case "orb": return finish(orb(), 1.3, 50, true);
            case "cube": return finish(cube(), 1.45, 25, false);
            case "star": return finish(star(), 1.6, 25, false);
            case "rune": return finish(rune(), 1.6, 25, false);
            case "potion": return finish(lathe(POTION, 16, 1.0), 1.6, 40, true);
            case "ring": return finish(ring(), 1.5, 55, true);
            case "coin": return finish(coin(), 1.4, 40, true);
            case "sword": return finish(sword(), 1.85, 25, false);
            case "custom": {
                float[] p = profile != null && profile.length >= 3 ? profile : VASE;
                int s = Math.max(3, Math.min(24, sides));
                return finish(lathe(p, s, 1.15), 1.6, s >= 10 ? 40 : 25, s >= 10);
            }
            default: return finish(crystal(), 0, 25, false);
        }
    }

    // ------------------------------------------------------------------ the shapes

    /** The original crystal: a six-sided body with a long point on top and a short one underneath (kept as it was). */
    private static B crystal() {
        B b = new B();
        for (int i = 0; i < 6; i++) { double a = i * 1.0472; b.add(Math.cos(a) * 0.55, 0.75, Math.sin(a) * 0.55); }
        for (int i = 0; i < 6; i++) { double a = i * 1.0472; b.add(Math.cos(a) * 0.55, -0.55, Math.sin(a) * 0.55); }
        b.add(0, 2.1, 0); b.add(0, -1.35, 0);
        for (int i = 0; i < 6; i++) {
            int j = (i + 1) % 6;
            b.tri(12, j, i);
            b.tri(i, j, 6 + j);
            b.tri(i, 6 + j, 6 + i);
            b.tri(13, 6 + i, 6 + j);
        }
        return b;
    }

    /** A cut gem: a flat table on top, a sloping crown, a wide girdle and a deep point underneath. */
    private static B gem() {
        B b = new B();
        int n = 8;
        int top = b.add(0, 0.5, 0);
        int[] tab = new int[n], gir = new int[2 * n];
        for (int i = 0; i < n; i++) { double a = i * 2 * Math.PI / n; tab[i] = b.add(Math.cos(a) * 0.55, 0.5, Math.sin(a) * 0.55); }
        for (int i = 0; i < 2 * n; i++) { double a = (i - 0.5) * Math.PI / n; gir[i] = b.add(Math.cos(a) * 1.0, 0.12, Math.sin(a) * 1.0); }
        int bot = b.add(0, -1.05, 0);
        int from = b.t.size();
        for (int i = 0; i < n; i++) {
            int i1 = (i + 1) % n;
            b.tri(top, tab[i], tab[i1]);
            int g0 = gir[2 * i], g1 = gir[2 * i + 1], g2 = gir[(2 * i + 2) % (2 * n)];
            b.tri(tab[i], g0, g1);
            b.tri(tab[i], g1, tab[i1]);
            b.tri(tab[i1], g1, g2);
        }
        for (int i = 0; i < 2 * n; i++) b.tri(gir[i], gir[(i + 1) % (2 * n)], bot);
        b.faceOut(from, 0, 0, 0);
        return b;
    }

    /** A long, thin four-sided shard of crystal. */
    private static B shard() {
        B b = new B();
        int top = b.add(0, 1.0, 0), bot = b.add(0, -1.0, 0);
        int[] r = new int[4];
        double[][] pts = {{0.42, 0}, {0, 0.3}, {-0.36, 0}, {0, -0.3}};
        for (int i = 0; i < 4; i++) r[i] = b.add(pts[i][0], 0.18, pts[i][1]);
        int from = b.t.size();
        for (int i = 0; i < 4; i++) { int j = (i + 1) % 4; b.tri(top, r[i], r[j]); b.tri(bot, r[j], r[i]); }
        b.faceOut(from, 0, 0.1, 0);
        return b;
    }

    /** A round orb (a sphere made of small triangles, shaded smooth). */
    private static B orb() {
        B b = new B();
        double p = (1 + Math.sqrt(5)) / 2;
        double[][] iv = {{-1, p, 0}, {1, p, 0}, {-1, -p, 0}, {1, -p, 0}, {0, -1, p}, {0, 1, p}, {0, -1, -p}, {0, 1, -p}, {p, 0, -1}, {p, 0, 1}, {-p, 0, -1}, {-p, 0, 1}};
        int[][] ifc = {{0, 11, 5}, {0, 5, 1}, {0, 1, 7}, {0, 7, 10}, {0, 10, 11}, {1, 5, 9}, {5, 11, 4}, {11, 10, 2}, {10, 7, 6}, {7, 1, 8},
            {3, 9, 4}, {3, 4, 2}, {3, 2, 6}, {3, 6, 8}, {3, 8, 9}, {4, 9, 5}, {2, 4, 11}, {6, 2, 10}, {8, 6, 7}, {9, 8, 1}};
        ArrayList<double[]> vs = new ArrayList<>();
        for (double[] q : iv) vs.add(norm(q));
        ArrayList<int[]> fs = new ArrayList<>();
        for (int[] f : ifc) fs.add(f);
        for (int level = 0; level < 2; level++) {
            java.util.HashMap<Long, Integer> mid = new java.util.HashMap<>();
            ArrayList<int[]> next = new ArrayList<>();
            for (int[] f : fs) {
                int a = midpoint(vs, mid, f[0], f[1]), bb = midpoint(vs, mid, f[1], f[2]), c = midpoint(vs, mid, f[2], f[0]);
                next.add(new int[]{f[0], a, c}); next.add(new int[]{f[1], bb, a}); next.add(new int[]{f[2], c, bb}); next.add(new int[]{a, bb, c});
            }
            fs = next;
        }
        for (double[] q : vs) b.add(q[0], q[1], q[2]);
        int from = b.t.size();
        for (int[] f : fs) b.tri(f[0], f[1], f[2]);
        b.faceOut(from, 0, 0, 0);
        return b;
    }

    private static double[] norm(double[] q) { double l = Math.sqrt(q[0] * q[0] + q[1] * q[1] + q[2] * q[2]); return new double[]{q[0] / l, q[1] / l, q[2] / l}; }

    private static int midpoint(ArrayList<double[]> vs, java.util.HashMap<Long, Integer> mid, int a, int b) {
        long key = a < b ? ((long) a << 32) | b : ((long) b << 32) | a;
        Integer got = mid.get(key);
        if (got != null) return got;
        double[] p = vs.get(a), q = vs.get(b);
        vs.add(norm(new double[]{(p[0] + q[0]) / 2, (p[1] + q[1]) / 2, (p[2] + q[2]) / 2}));
        mid.put(key, vs.size() - 1);
        return vs.size() - 1;
    }

    /** A cube. */
    private static B cube() { B b = new B(); box(b, 0, 0, 0, 1, 1, 1, 0); return b; }

    /** A box (half sizes [hx], [hy], [hz]) with its edges and corners cut off by [bev], added to [b]. */
    private static void box(B b, double cx, double cy, double cz, double hx, double hy, double hz, double bev) {
        int from = b.t.size();
        if (bev <= 0) {
            int[] c = new int[8];
            for (int i = 0; i < 8; i++) c[i] = b.add(cx + ((i & 1) == 0 ? -hx : hx), cy + ((i & 2) == 0 ? -hy : hy), cz + ((i & 4) == 0 ? -hz : hz));
            b.quad(c[0], c[1], c[3], c[2]); b.quad(c[4], c[6], c[7], c[5]);
            b.quad(c[0], c[4], c[5], c[1]); b.quad(c[2], c[3], c[7], c[6]);
            b.quad(c[0], c[2], c[6], c[4]); b.quad(c[1], c[5], c[7], c[3]);
        } else {
            // Each corner has three corners of its own: on the x face, the y face and the z face
            int[][] k = new int[8][3];
            for (int i = 0; i < 8; i++) {
                double sx = (i & 1) == 0 ? -1 : 1, sy = (i & 2) == 0 ? -1 : 1, sz = (i & 4) == 0 ? -1 : 1;
                k[i][0] = b.add(cx + sx * hx, cy + sy * (hy - bev), cz + sz * (hz - bev));
                k[i][1] = b.add(cx + sx * (hx - bev), cy + sy * hy, cz + sz * (hz - bev));
                k[i][2] = b.add(cx + sx * (hx - bev), cy + sy * (hy - bev), cz + sz * hz);
            }
            // The six faces
            for (int ax = 0; ax < 3; ax++) for (int side = 0; side < 2; side++) {
                int[] q = new int[4]; int n = 0;
                for (int i = 0; i < 8; i++) if ((((i >> ax) & 1) == side)) q[n++] = k[i][ax];
                // (corners in order round the face: swap the middle two of the binary order)
                b.quad(q[0], q[1], q[3], q[2]);
            }
            // The twelve cut edges: between face ax1 and face ax2, along the third
            for (int ax1 = 0; ax1 < 3; ax1++) for (int ax2 = ax1 + 1; ax2 < 3; ax2++) {
                int along = 3 - ax1 - ax2;
                for (int s1 = 0; s1 < 2; s1++) for (int s2 = 0; s2 < 2; s2++) {
                    int i0 = (s1 << ax1) | (s2 << ax2), i1 = i0 | (1 << along);
                    b.quad(k[i0][ax1], k[i1][ax1], k[i1][ax2], k[i0][ax2]);
                }
            }
            // The eight cut corners
            for (int i = 0; i < 8; i++) b.tri(k[i][0], k[i][1], k[i][2]);
        }
        b.faceOut(from, cx, cy, cz);
    }

    /** A five-pointed star, thick in the middle and thin at its points. */
    private static B star() {
        B b = new B();
        int[] r = new int[10];
        for (int i = 0; i < 10; i++) {
            double a = Math.PI / 2 + i * Math.PI / 5, rad = i % 2 == 0 ? 1.0 : 0.42;
            r[i] = b.add(Math.cos(a) * rad, Math.sin(a) * rad, 0);
        }
        int f = b.add(0, 0, -0.36), k = b.add(0, 0, 0.36);
        int from = b.t.size();
        for (int i = 0; i < 10; i++) { int j = (i + 1) % 10; b.tri(f, r[i], r[j]); b.tri(k, r[j], r[i]); }
        b.faceOut(from, 0, 0, 0);
        return b;
    }

    /** A tall, rounded-edged standing stone with a rune cut into its face. */
    private static B rune() {
        B b = new B();
        box(b, 0, 0, 0, 0.62, 1.0, 0.24, 0.12);
        // The rune: three strokes on the front face (z = −0.24, facing you at the start), drawn glowing
        double z = -0.2405;
        int a0 = b.add(0, 0.62, z), a1 = b.add(0, -0.62, z);
        int b0 = b.add(0, 0.62, z), b1 = b.add(0.3, 0.3, z);
        int c0 = b.add(0, 0.12, z), c1 = b.add(-0.3, -0.2, z);
        // (the front face: the first triangle of the box whose corners all have z = −0.24)
        int front = -1;
        for (int i = 0; i < b.t.size() && front < 0; i++) {
            int[] t = b.t.get(i);
            if (Math.abs(b.v.get(t[0])[2] + 0.24) < 1e-6 && Math.abs(b.v.get(t[1])[2] + 0.24) < 1e-6 && Math.abs(b.v.get(t[2])[2] + 0.24) < 1e-6) front = i;
        }
        b.deco.add(new int[]{a0, a1, front}); b.deco.add(new int[]{b0, b1, front}); b.deco.add(new int[]{c0, c1, front});
        return b;
    }

    /** A potion bottle's outline (radius from the top of its cork down to its base). */
    public static final float[] POTION = {0.16f, 0.22f, 0.22f, 0.15f, 0.15f, 0.34f, 0.62f, 0.78f, 0.82f, 0.8f, 0.72f, 0.5f};
    /** Ready-made outlines for Object Studio. */
    public static final float[] VASE = {0.38f, 0.3f, 0.26f, 0.3f, 0.44f, 0.6f, 0.72f, 0.75f, 0.7f, 0.58f, 0.44f, 0.36f};
    public static final float[] GOBLET = {0.8f, 0.78f, 0.7f, 0.55f, 0.32f, 0.12f, 0.1f, 0.1f, 0.12f, 0.2f, 0.45f, 0.62f};
    public static final float[] SPINDLE = {0.05f, 0.25f, 0.45f, 0.62f, 0.75f, 0.8f, 0.75f, 0.62f, 0.45f, 0.25f, 0.12f, 0.04f};
    public static final float[] BELL = {0.1f, 0.18f, 0.3f, 0.38f, 0.42f, 0.45f, 0.5f, 0.56f, 0.64f, 0.75f, 0.88f, 0.9f};

    /**
     * An outline turned round the upright: [radii] from top to bottom (0..1, evenly spaced down a height of 2 ×
     * [half]), [sides] times round; a flat cap closes the top and the bottom.
     */
    private static B lathe(float[] radii, int sides, double half) {
        B b = new B();
        int rows = radii.length;
        int[][] ring = new int[rows][sides];
        for (int r = 0; r < rows; r++) {
            double y = half - 2 * half * r / (rows - 1);
            double rad = Math.max(0.03, Math.min(1.0, radii[r]));
            for (int s = 0; s < sides; s++) { double a = s * 2 * Math.PI / sides; ring[r][s] = b.add(Math.cos(a) * rad, y, Math.sin(a) * rad); }
        }
        int top = b.add(0, half, 0), bot = b.add(0, -half, 0);
        for (int r = 0; r + 1 < rows; r++) for (int s = 0; s < sides; s++) {
            int s1 = (s + 1) % sides;
            b.quad(ring[r][s], ring[r][s1], ring[r + 1][s1], ring[r + 1][s]);
        }
        for (int s = 0; s < sides; s++) { int s1 = (s + 1) % sides; b.tri(top, ring[0][s1], ring[0][s]); b.tri(bot, ring[rows - 1][s], ring[rows - 1][s1]); }
        orientClosed(b);
        return b;
    }

    /** A ring (a smooth torus), standing up. */
    private static B ring() {
        B b = new B();
        int nu = 22, nv = 9;
        double big = 0.74, small = 0.24;
        int[][] g = new int[nu][nv];
        for (int u = 0; u < nu; u++) for (int v = 0; v < nv; v++) {
            double a = u * 2 * Math.PI / nu, c = v * 2 * Math.PI / nv;
            double rr = big + small * Math.cos(c);
            g[u][v] = b.add(Math.cos(a) * rr, Math.sin(a) * rr, small * Math.sin(c));
        }
        for (int u = 0; u < nu; u++) for (int v = 0; v < nv; v++) {
            int u1 = (u + 1) % nu, v1 = (v + 1) % nv;
            b.quad(g[u][v], g[u1][v], g[u1][v1], g[u][v1]);
        }
        orientClosed(b);
        return b;
    }

    /** A thick coin, standing on its edge. */
    private static B coin() {
        B b = new B();
        int n = 24;
        double rad = 1.0, half = 0.13;
        int[] f = new int[n], k = new int[n];
        for (int i = 0; i < n; i++) { double a = i * 2 * Math.PI / n; f[i] = b.add(Math.cos(a) * rad, Math.sin(a) * rad, -half); k[i] = b.add(Math.cos(a) * rad, Math.sin(a) * rad, half); }
        int fc = b.add(0, 0, -half), kc = b.add(0, 0, half);
        // (The rim has corners of its own, so the flat faces shade flat and the rim shades round)
        int[] fr = new int[n], kr = new int[n];
        for (int i = 0; i < n; i++) { double a = i * 2 * Math.PI / n; fr[i] = b.add(Math.cos(a) * rad, Math.sin(a) * rad, -half); kr[i] = b.add(Math.cos(a) * rad, Math.sin(a) * rad, half); }
        int from = b.t.size();
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            b.tri(fc, f[i], f[j]); b.tri(kc, k[j], k[i]);
            b.quad(fr[i], kr[i], kr[j], fr[j]);
        }
        b.faceOut(from, 0, 0, 0);
        return b;
    }

    /** A sword standing point down: a two-edged blade, a crossguard, a grip and a pommel. */
    private static B sword() {
        B b = new B();
        // The blade: a flat diamond in cross-section, narrowing to its point
        int from = b.t.size();
        double top = 0.55, tip = -1.55, w = 0.17, th = 0.05;
        int t0 = b.add(-w, top, 0), t1 = b.add(0, top, th), t2 = b.add(w, top, 0), t3 = b.add(0, top, -th);
        int m0 = b.add(-w * 0.9, -1.15, 0), m1 = b.add(0, -1.15, th * 0.9), m2 = b.add(w * 0.9, -1.15, 0), m3 = b.add(0, -1.15, -th * 0.9);
        int p = b.add(0, tip, 0);
        int[] tt = {t0, t1, t2, t3}, mm = {m0, m1, m2, m3};
        for (int i = 0; i < 4; i++) { int j = (i + 1) % 4; b.quad(tt[i], tt[j], mm[j], mm[i]); b.tri(mm[i], mm[j], p); }
        b.quad(t0, t1, t2, t3);
        b.faceOut(from, 0, -0.5, 0);
        // The crossguard, the grip and the pommel
        box(b, 0, 0.62, 0, 0.5, 0.07, 0.09, 0.03);
        box(b, 0, 0.98, 0, 0.065, 0.3, 0.065, 0);
        int pf = b.t.size();
        double py = 1.38, pr = 0.13;
        int[] o = {b.add(0, py + pr, 0), b.add(0, py - pr, 0), b.add(pr, py, 0), b.add(-pr, py, 0), b.add(0, py, pr), b.add(0, py, -pr)};
        int[][] oc = {{0, 2, 4}, {0, 4, 3}, {0, 3, 5}, {0, 5, 2}, {1, 4, 2}, {1, 3, 4}, {1, 5, 3}, {1, 2, 5}};
        for (int[] q : oc) b.tri(o[q[0]], o[q[1]], o[q[2]]);
        b.faceOut(pf, 0, py, 0);
        return b;
    }

    /** Turns every triangle round if the shape as a whole is inside out (a closed shape built in one even winding). */
    private static void orientClosed(B b) {
        double vol = 0;
        for (int[] f : b.t) {
            float[] a = b.v.get(f[0]), bb = b.v.get(f[1]), c = b.v.get(f[2]);
            double[] n = cross(a, bb, c);
            vol += a[0] * n[0] + a[1] * n[1] + a[2] * n[2];
        }
        if (vol < 0) for (int[] f : b.t) { int s = f[1]; f[1] = f[2]; f[2] = s; }
    }

    // ------------------------------------------------------------------ finishing

    /**
     * Centres the shape and scales it so its farthest point is [reach] from the middle (0: left as it is), works out
     * its edges worth drawing (where faces meet at more than [crease] degrees, and outlines) and, smooth, its normals.
     */
    private static Mesh finish(B b, double reach, double crease, boolean smooth) {
        int nv = b.v.size();
        double minx = 1e9, maxx = -1e9, miny = 1e9, maxy = -1e9, minz = 1e9, maxz = -1e9;
        for (float[] p : b.v) { minx = Math.min(minx, p[0]); maxx = Math.max(maxx, p[0]); miny = Math.min(miny, p[1]); maxy = Math.max(maxy, p[1]); minz = Math.min(minz, p[2]); maxz = Math.max(maxz, p[2]); }
        double cx = 0, cy = 0, cz = 0, k = 1;
        if (reach > 0) {
            cx = (minx + maxx) / 2; cy = (miny + maxy) / 2; cz = (minz + maxz) / 2;
            double far = 1e-9;
            for (float[] p : b.v) far = Math.max(far, Math.sqrt(sq(p[0] - cx) + sq(p[1] - cy) + sq(p[2] - cz)));
            k = reach / far;
        }
        Mesh m = new Mesh();
        m.x = new float[nv]; m.y = new float[nv]; m.z = new float[nv];
        for (int i = 0; i < nv; i++) { float[] p = b.v.get(i); m.x[i] = (float) ((p[0] - cx) * k); m.y[i] = (float) ((p[1] - cy) * k); m.z[i] = (float) ((p[2] - cz) * k); }
        int nf = b.t.size();
        m.tri = new int[nf * 3];
        for (int i = 0; i < nf; i++) { int[] f = b.t.get(i); m.tri[i * 3] = f[0]; m.tri[i * 3 + 1] = f[1]; m.tri[i * 3 + 2] = f[2]; }
        // Face normals
        double[][] fn = new double[nf][];
        for (int i = 0; i < nf; i++) {
            float[] a = {m.x[m.tri[i * 3]], m.y[m.tri[i * 3]], m.z[m.tri[i * 3]]};
            float[] bb = {m.x[m.tri[i * 3 + 1]], m.y[m.tri[i * 3 + 1]], m.z[m.tri[i * 3 + 1]]};
            float[] c = {m.x[m.tri[i * 3 + 2]], m.y[m.tri[i * 3 + 2]], m.z[m.tri[i * 3 + 2]]};
            double[] n = cross(a, bb, c);
            double l = Math.sqrt(n[0] * n[0] + n[1] * n[1] + n[2] * n[2]) + 1e-12;
            fn[i] = new double[]{n[0] / l, n[1] / l, n[2] / l, l};
        }
        // Edges: each pair of corners, and the (up to two) faces it's on
        java.util.LinkedHashMap<Long, int[]> edges = new java.util.LinkedHashMap<>();
        for (int i = 0; i < nf; i++) for (int q = 0; q < 3; q++) {
            int a = m.tri[i * 3 + q], c = m.tri[i * 3 + (q + 1) % 3];
            long key = a < c ? ((long) a << 32) | c : ((long) c << 32) | a;
            int[] e = edges.get(key);
            if (e == null) edges.put(key, new int[]{Math.min(a, c), Math.max(a, c), i, -1});
            else if (e[3] < 0) e[3] = i;
        }
        double cosC = Math.cos(Math.toRadians(crease));
        ArrayList<int[]> keep = new ArrayList<>();
        for (int[] e : edges.values()) {
            if (e[3] < 0) { keep.add(e); continue; }
            double[] p = fn[e[2]], q = fn[e[3]];
            if (p[0] * q[0] + p[1] * q[1] + p[2] * q[2] < cosC) keep.add(e);
        }
        m.edgeA = new int[keep.size()]; m.edgeB = new int[keep.size()]; m.edgeF1 = new int[keep.size()]; m.edgeF2 = new int[keep.size()];
        for (int i = 0; i < keep.size(); i++) { int[] e = keep.get(i); m.edgeA[i] = e[0]; m.edgeB[i] = e[1]; m.edgeF1[i] = e[2]; m.edgeF2[i] = e[3]; }
        // Smooth: a corner's normal is the average of its faces' (larger faces counting more), except across sharp creases
        m.smooth = smooth;
        if (smooth) {
            m.nx = new float[nv]; m.ny = new float[nv]; m.nz = new float[nv];
            double[][] acc = new double[nv][3];
            for (int i = 0; i < nf; i++) for (int q = 0; q < 3; q++) {
                int v = m.tri[i * 3 + q];
                acc[v][0] += fn[i][0] * fn[i][3]; acc[v][1] += fn[i][1] * fn[i][3]; acc[v][2] += fn[i][2] * fn[i][3];
            }
            for (int v = 0; v < nv; v++) {
                double l = Math.sqrt(sq(acc[v][0]) + sq(acc[v][1]) + sq(acc[v][2])) + 1e-12;
                m.nx[v] = (float) (acc[v][0] / l); m.ny[v] = (float) (acc[v][1] / l); m.nz[v] = (float) (acc[v][2] / l);
            }
        }
        int nd = b.deco.size();
        m.decoA = new int[nd]; m.decoB = new int[nd]; m.decoF = new int[nd];
        for (int i = 0; i < nd; i++) { int[] q = b.deco.get(i); m.decoA[i] = q[0]; m.decoB[i] = q[1]; m.decoF[i] = q[2]; }
        return m;
    }

    private static double sq(double v) { return v * v; }

    /** An outline drawn in Object Studio, as text to keep ("0.4,0.32,..."), and back. */
    public static String profileText(float[] p) {
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < p.length; i++) { if (i > 0) s.append(','); s.append(Math.round(p[i] * 1000) / 1000f); }
        return s.toString();
    }

    public static float[] profileFrom(String s) {
        if (s == null || s.isEmpty()) return VASE;
        try {
            String[] parts = s.split(",");
            if (parts.length < 3 || parts.length > 40) return VASE;
            float[] p = new float[parts.length];
            for (int i = 0; i < parts.length; i++) p[i] = Math.max(0.03f, Math.min(1f, Float.parseFloat(parts[i].trim())));
            return p;
        } catch (Exception e) { return VASE; }
    }
}
