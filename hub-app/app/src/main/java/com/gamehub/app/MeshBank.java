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

    public static final String[] SHAPE_IDS = {
        "crystal", "gem", "diamond", "shard", "pyramid",
        "orb", "rune", "potion", "star", "moon", "heart", "egg", "hourglass",
        "ring", "coin", "crown", "key", "chalice",
        "sword", "shield", "bolt",
        "cube", "d8", "d12", "d20", "king", "top",
        "mushroom", "planet",
        "custom", "cutout"};
    public static final String[] SHAPE_NAMES = {
        "Crystal", "Gem", "Diamond", "Shard", "Pyramid",
        "Orb", "Rune stone", "Potion", "Star", "Moon", "Heart", "Dragon egg", "Hourglass",
        "Ring", "Coin", "Crown", "Key", "Chalice",
        "Sword", "Shield", "Lightning",
        "Cube", "D8 die", "D12 die", "D20 die", "Chess king", "Spinning top",
        "Mushroom", "Planet",
        "Your own (round)", "Your own (cut-out)"};
    /** Each shape's group in Object Studio (parallel to [SHAPE_IDS]). */
    public static final String[] SHAPE_GROUPS = {
        "crystals", "crystals", "crystals", "crystals", "crystals",
        "magic", "magic", "magic", "magic", "magic", "magic", "magic", "magic",
        "treasure", "treasure", "treasure", "treasure", "treasure",
        "battle", "battle", "battle",
        "games", "games", "games", "games", "games", "games",
        "nature", "nature",
        "own", "own"};
    public static final String[] GROUP_IDS = {"crystals", "magic", "treasure", "battle", "games", "nature", "own"};
    public static final String[] GROUP_NAMES = {"Crystals", "Magic", "Treasure", "Battle", "Games", "Nature & space", "Your own"};

    /** Is [id] one of the person's own drawn shapes? */
    public static boolean own(String id) { return "custom".equals(id) || "cutout".equals(id); }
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
    public static Mesh build(String id, float[] profile, int sides) { return build(id, profile, sides, 0, 1); }

    /**
     * The shape [id], twisted [twistDeg] degrees from its bottom to its top and stretched [stretch] times as tall
     * (1: as it comes). The person's own: [profile] radii from top to bottom, turned [sides] times round
     * ("custom"), or cut out flat ("cutout").
     */
    public static Mesh build(String id, float[] profile, int sides, float twistDeg, float stretch) {
        if (Math.abs(twistDeg) < 0.5f && Math.abs(stretch - 1f) < 0.01f) return shape(id, profile, sides, null);
        return shape(id, profile, sides, new float[]{twistDeg, stretch});
    }

    private static Mesh shape(String id, float[] profile, int sides, float[] form) {
        Object[] r = parts(id, profile, sides);
        B b = (B) r[0];
        if (form != null) twistStretch(b, form[0], form[1]);
        double[] f = (double[]) r[1];
        return finish(b, f[0] == 0 && form != null ? 2.1 : f[0], f[1], f[2] != 0);
    }

    /** The shape's parts, and how to finish it: {reach, crease, smooth (1/0)}. */
    private static Object[] parts(String id, float[] profile, int sides) {
        float[] p = profile != null && profile.length >= 3 ? profile : VASE;
        switch (id) {
            case "gem": return new Object[]{gem(), new double[]{1.6, 25, 0}};
            case "diamond": return new Object[]{diamond(), new double[]{1.55, 20, 0}};
            case "shard": return new Object[]{shard(), new double[]{1.75, 25, 0}};
            case "pyramid": return new Object[]{pyramid(), new double[]{1.5, 25, 0}};
            case "orb": return new Object[]{orb(), new double[]{1.3, 50, 1}};
            case "cube": return new Object[]{cube(), new double[]{1.45, 25, 0}};
            case "star": return new Object[]{star(), new double[]{1.6, 25, 0}};
            case "rune": return new Object[]{rune(), new double[]{1.6, 25, 0}};
            case "potion": return new Object[]{lathe(POTION, 16, 1.0), new double[]{1.6, 40, 1}};
            case "moon": return new Object[]{moon(), new double[]{1.5, 40, 1}};
            case "heart": return new Object[]{heart(), new double[]{1.45, 40, 1}};
            case "egg": return new Object[]{lathe(EGG, 18, 1.2), new double[]{1.5, 50, 1}};
            case "hourglass": return new Object[]{hourglass(), new double[]{1.65, 40, 1}};
            case "ring": return new Object[]{ring(), new double[]{1.5, 55, 1}};
            case "coin": return new Object[]{coin(), new double[]{1.4, 40, 1}};
            case "crown": return new Object[]{crown(), new double[]{1.5, 25, 0}};
            case "key": return new Object[]{key(), new double[]{1.75, 40, 1}};
            case "chalice": return new Object[]{lathe(GOBLET, 20, 1.0), new double[]{1.6, 40, 1}};
            case "sword": return new Object[]{sword(), new double[]{1.85, 25, 0}};
            case "shield": return new Object[]{shield(), new double[]{1.55, 40, 1}};
            case "bolt": return new Object[]{bolt(), new double[]{1.7, 25, 0}};
            case "d8": return new Object[]{d8(), new double[]{1.5, 20, 0}};
            case "d12": return new Object[]{d12(), new double[]{1.4, 20, 0}};
            case "d20": return new Object[]{d20(), new double[]{1.4, 20, 0}};
            case "king": return new Object[]{king(), new double[]{1.8, 40, 1}};
            case "top": return new Object[]{lathe(TOP, 18, 1.0), new double[]{1.55, 40, 1}};
            case "mushroom": return new Object[]{mushroom(), new double[]{1.55, 45, 1}};
            case "planet": return new Object[]{planet(), new double[]{1.85, 50, 1}};
            case "custom": {
                int s = Math.max(3, Math.min(24, sides));
                return new Object[]{lathe(p, s, 1.15), new double[]{1.6, s >= 10 ? 40 : 25, s >= 10 ? 1 : 0}};
            }
            case "cutout": return new Object[]{cutout(p), new double[]{1.6, 40, 1}};
            default: return new Object[]{crystal(), new double[]{0, 25, 0}};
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

    // ------------------------------------------------------------------ more shapes (Object Studio)

    /** A brilliant-cut diamond: an eight-sided table, a sloping crown, a thin girdle and a deep pavilion to a point. */
    private static B diamond() {
        ArrayList<double[]> p = new ArrayList<>();
        for (int i = 0; i < 8; i++) { double a = i * Math.PI / 4; p.add(new double[]{Math.cos(a) * 0.52, 0.36, Math.sin(a) * 0.52}); }
        for (int i = 0; i < 16; i++) { double a = (i + 0.5) * Math.PI / 8; p.add(new double[]{Math.cos(a), 0.1, Math.sin(a)}); p.add(new double[]{Math.cos(a), 0.02, Math.sin(a)}); }
        p.add(new double[]{0, -0.95, 0});
        B b = new B(); hull(b, p.toArray(new double[0][])); return b;
    }

    /** A square pyramid. */
    private static B pyramid() {
        B b = new B();
        hull(b, new double[][]{{-0.85, -0.6, -0.85}, {0.85, -0.6, -0.85}, {0.85, -0.6, 0.85}, {-0.85, -0.6, 0.85}, {0, 1.0, 0}});
        return b;
    }

    /** An eight-sided die (two pyramids base to base). */
    private static B d8() {
        B b = new B();
        hull(b, new double[][]{{1, 0, 0}, {-1, 0, 0}, {0, 1.15, 0}, {0, -1.15, 0}, {0, 0, 1}, {0, 0, -1}});
        return b;
    }

    private static final double PHI = (1 + Math.sqrt(5)) / 2;

    /** A twelve-sided die (a dodecahedron: twelve pentagons). */
    private static B d12() {
        ArrayList<double[]> p = new ArrayList<>();
        for (int i = 0; i < 8; i++) p.add(new double[]{(i & 1) == 0 ? -1 : 1, (i & 2) == 0 ? -1 : 1, (i & 4) == 0 ? -1 : 1});
        double a = 1 / PHI, c = PHI;
        for (int s1 = -1; s1 <= 1; s1 += 2) for (int s2 = -1; s2 <= 1; s2 += 2) {
            p.add(new double[]{0, s1 * a, s2 * c});
            p.add(new double[]{s1 * a, s2 * c, 0});
            p.add(new double[]{s1 * c, 0, s2 * a});
        }
        B b = new B(); hull(b, p.toArray(new double[0][])); return b;
    }

    /** A twenty-sided die (an icosahedron: twenty triangles). */
    private static B d20() {
        ArrayList<double[]> p = new ArrayList<>();
        for (int s1 = -1; s1 <= 1; s1 += 2) for (int s2 = -1; s2 <= 1; s2 += 2) {
            p.add(new double[]{0, s1, s2 * PHI});
            p.add(new double[]{s1, s2 * PHI, 0});
            p.add(new double[]{s1 * PHI, 0, s2});
        }
        B b = new B(); hull(b, p.toArray(new double[0][])); return b;
    }

    /** A heart, thick, with rounded edges. */
    private static B heart() {
        int n = 44;
        double[][] o = new double[n][];
        for (int i = 0; i < n; i++) {
            double t = i * 2 * Math.PI / n;
            double x = 16 * Math.pow(Math.sin(t), 3), y = 13 * Math.cos(t) - 5 * Math.cos(2 * t) - 2 * Math.cos(3 * t) - Math.cos(4 * t);
            o[i] = new double[]{x / 17, y / 17 + 0.1};
        }
        B b = new B(); extrude(b, o, 0.5, 0.08); return b;
    }

    /** A crescent moon, thick, with rounded edges. */
    private static B moon() {
        double r1 = 1.0, cx2 = 0.52, cy2 = 0.16, r2 = 0.78;
        double d = Math.hypot(cx2, cy2), a = (r1 * r1 - r2 * r2 + d * d) / (2 * d), h = Math.sqrt(Math.max(0, r1 * r1 - a * a));
        double px = a * cx2 / d, py = a * cy2 / d;
        double p1x = px - h * cy2 / d, p1y = py + h * cx2 / d; // upper
        double p2x = px + h * cy2 / d, p2y = py - h * cx2 / d; // lower
        ArrayList<double[]> o = new ArrayList<>();
        double a1 = Math.atan2(p1y, p1x), a2 = Math.atan2(p2y, p2x);
        if (a2 < a1) a2 += 2 * Math.PI;
        int n = 30;
        for (int i = 0; i <= n; i++) { double t = a1 + (a2 - a1) * i / n; o.add(new double[]{Math.cos(t) * r1, Math.sin(t) * r1}); }
        double b1 = Math.atan2(p1y - cy2, p1x - cx2), b2 = Math.atan2(p2y - cy2, p2x - cx2);
        // Back along the inner circle, round its left side (through π)
        if (b1 < 0) b1 += 2 * Math.PI;
        if (b2 < 0) b2 += 2 * Math.PI;
        if (b2 < b1) { double s = b1; b1 = b2; b2 = s; }
        for (int i = n - 1; i >= 1; i--) { double t = b1 + (b2 - b1) * i / n; o.add(new double[]{cx2 + Math.cos(t) * r2, cy2 + Math.sin(t) * r2}); }
        B b = new B(); extrude(b, o.toArray(new double[0][]), 0.42, 0.06); return b;
    }

    /** A lightning bolt. */
    private static B bolt() {
        double[][] o = {{-0.05, 1.0}, {0.45, 1.0}, {0.12, 0.2}, {0.5, 0.2}, {-0.28, -1.08}, {0.0, -0.12}, {-0.42, -0.12}};
        B b = new B(); extrude(b, o, 0.3, 0.06); return b;
    }

    /** A knight's shield (a heater shield): flat top, straight sides curving to a point. */
    private static B shield() {
        ArrayList<double[]> o = new ArrayList<>();
        int n = 10;
        for (int i = 0; i <= n; i++) { double x = -0.8 + 1.6 * i / n; o.add(new double[]{x, 1.0 + 0.07 * (1 - (x / 0.8) * (x / 0.8))}); }
        o.add(new double[]{0.82, 0.2});
        for (int i = 1; i < 14; i++) {
            double t = i / 14.0, u = 1 - t;
            o.add(new double[]{u * u * 0.82 + 2 * u * t * 0.8 + t * t * 0.0, u * u * 0.2 + 2 * u * t * (-0.7) + t * t * (-1.15)});
        }
        o.add(new double[]{0, -1.15});
        for (int i = 13; i >= 1; i--) {
            double t = i / 14.0, u = 1 - t;
            o.add(new double[]{-(u * u * 0.82 + 2 * u * t * 0.8), u * u * 0.2 + 2 * u * t * (-0.7) + t * t * (-1.15)});
        }
        o.add(new double[]{-0.82, 0.2});
        // (the top edge was added left to right; the rest goes right, down, round and up the left: reverse the top)
        ArrayList<double[]> ordered = new ArrayList<>();
        for (int i = 0; i <= n; i++) ordered.add(o.get(n - i));
        for (int i = o.size() - 1; i > n; i--) ordered.add(o.get(i));
        B b = new B(); extrude(b, ordered.toArray(new double[0][]), 0.26, 0.08); return b;
    }

    /** An old key: a ring to hold, a collar, a long shaft and two teeth. */
    private static B key() {
        B b = new B();
        torusXY(b, 0, 0.78, 0.36, 0.1, 20, 8);
        box(b, 0, 0.36, 0, 0.13, 0.05, 0.11, 0.02);
        box(b, 0, -0.2, 0, 0.065, 0.62, 0.065, 0.015);
        box(b, 0.15, -0.72, 0, 0.11, 0.06, 0.055, 0.015);
        box(b, 0.12, -0.5, 0, 0.08, 0.045, 0.055, 0.015);
        return b;
    }

    /** A crown: a band with five points, a little jewel on each and three set into the band. */
    private static B crown() {
        B b = new B();
        B band = lathe(new float[]{0.86f, 0.86f, 0.86f}, 24, 0.25);
        merge(b, band, 0, -0.2, 0);
        for (int i = 0; i < 5; i++) {
            double a = i * 2 * Math.PI / 5 + Math.PI / 2;
            double[][] spike = new double[5][];
            for (int q = 0; q < 2; q++) {
                double aa = a + (q == 0 ? -0.3 : 0.3);
                spike[q * 2] = new double[]{Math.cos(aa) * 0.86, 0.03, Math.sin(aa) * 0.86};
                spike[q * 2 + 1] = new double[]{Math.cos(aa) * 0.7, 0.03, Math.sin(aa) * 0.7};
            }
            spike[4] = new double[]{Math.cos(a) * 0.8, 0.72, Math.sin(a) * 0.8};
            hull(b, spike);
            jewel(b, Math.cos(a) * 0.8, 0.8, Math.sin(a) * 0.8, 0.09);
        }
        for (int i = 0; i < 3; i++) { double a = Math.PI / 2 + (i - 1) * 0.75; jewel(b, Math.cos(a) * 0.88, -0.2, Math.sin(a) * 0.88, 0.1); }
        return b;
    }

    /** A small eight-sided jewel at (x, y, z). */
    private static void jewel(B b, double x, double y, double z, double r) {
        hull(b, new double[][]{{x + r, y, z}, {x - r, y, z}, {x, y + r * 1.3, z}, {x, y - r * 1.3, z}, {x, y, z + r}, {x, y, z - r}});
    }

    /** An hourglass: two glass bulbs between round wooden ends, with three posts. */
    private static B hourglass() {
        B b = new B();
        merge(b, lathe(new float[]{0.42f, 0.55f, 0.56f, 0.46f, 0.26f, 0.09f, 0.26f, 0.46f, 0.56f, 0.55f, 0.42f}, 18, 0.82), 0, 0, 0);
        merge(b, lathe(new float[]{0.78f, 0.8f, 0.78f}, 20, 0.07), 0, 0.9, 0);
        merge(b, lathe(new float[]{0.78f, 0.8f, 0.78f}, 20, 0.07), 0, -0.9, 0);
        for (int i = 0; i < 3; i++) { double a = i * 2 * Math.PI / 3 + 0.5; box(b, Math.cos(a) * 0.66, 0, Math.sin(a) * 0.66, 0.045, 0.84, 0.045, 0.012); }
        return b;
    }

    /** A chess king: a turned body with a cross on top. */
    private static B king() {
        B b = new B();
        merge(b, lathe(KING, 18, 0.95), 0, -0.2, 0);
        box(b, 0, 0.97, 0, 0.055, 0.2, 0.055, 0.012);
        box(b, 0, 1.02, 0, 0.17, 0.05, 0.055, 0.012);
        return b;
    }

    /** A mushroom: a stem under a round cap. */
    private static B mushroom() {
        B b = new B();
        merge(b, lathe(new float[]{0.2f, 0.21f, 0.23f, 0.27f, 0.33f}, 16, 0.5), 0, -0.5, 0);
        merge(b, lathe(new float[]{0.12f, 0.5f, 0.72f, 0.86f, 0.95f, 1.0f, 0.96f, 0.6f}, 22, 0.36), 0, 0.3, 0);
        return b;
    }

    /** A planet with a flat ring round it, tilted. */
    private static B planet() {
        B b = orb();
        int from = b.v.size();
        B ringPart = new B();
        washer(ringPart, 1.3, 1.9, 0.035, 36);
        merge(b, ringPart, 0, 0, 0);
        double c = Math.cos(0.42), s = Math.sin(0.42);
        for (int i = from; i < b.v.size(); i++) {
            float[] v = b.v.get(i);
            double y = v[1] * c - v[2] * s, z = v[1] * s + v[2] * c;
            v[1] = (float) y; v[2] = (float) z;
        }
        return b;
    }

    /** The person's own cut-out: their outline ([radii], top to bottom), mirrored into a flat shape, thick, with rounded edges. */
    private static B cutout(float[] radii) {
        int rows = radii.length;
        double half = 1.15;
        double[][] o = new double[rows * 2][];
        for (int r = 0; r < rows; r++) {
            double y = half - 2 * half * r / (rows - 1);
            double w = Math.max(0.05, Math.min(1.0, radii[r]));
            o[r] = new double[]{w, y};
            o[rows * 2 - 1 - r] = new double[]{-w, y};
        }
        B b = new B(); extrude(b, o, 0.42, 0.09); return b;
    }

    public static final float[] EGG = eggProfile();
    private static float[] eggProfile() {
        int rows = 16;
        float[] p = new float[rows];
        for (int i = 0; i < rows; i++) {
            double y = 1 - 2.0 * i / (rows - 1);
            double th = Math.acos(Math.max(-1, Math.min(1, y)));
            p[i] = (float) Math.max(0.03, Math.sin(th) * (0.8 - 0.13 * Math.cos(th)));
        }
        return p;
    }
    public static final float[] KING = {0.16f, 0.3f, 0.26f, 0.2f, 0.19f, 0.2f, 0.23f, 0.26f, 0.3f, 0.36f, 0.5f, 0.58f, 0.6f};
    public static final float[] TOP = {0.05f, 0.07f, 0.07f, 0.09f, 0.5f, 0.82f, 0.95f, 0.88f, 0.66f, 0.4f, 0.18f, 0.03f};

    // ------------------------------------------------------------------ building helpers (Object Studio's shapes)

    /** Adds [part]'s corners and triangles to [b], moved by (dx, dy, dz), each part kept facing outwards. */
    private static void merge(B b, B part, double dx, double dy, double dz) {
        int off = b.v.size();
        for (float[] v : part.v) b.add(v[0] + dx, v[1] + dy, v[2] + dz);
        for (int[] t : part.t) b.tri(t[0] + off, t[1] + off, t[2] + off);
        for (int[] q : part.deco) b.deco.add(new int[]{q[0] + off, q[1] + off, q[2] + b.t.size() - part.t.size()});
    }

    /** The convex hull of [pts] (x, y, z each): the smallest convex solid round them, its triangles facing outwards. */
    private static void hull(B b, double[][] pts) {
        int n = pts.length;
        int base = b.v.size();
        for (double[] q : pts) b.add(q[0], q[1], q[2]);
        double scale = 1e-12;
        for (double[] q : pts) scale = Math.max(scale, Math.abs(q[0]) + Math.abs(q[1]) + Math.abs(q[2]));
        double eps = 1e-9 * scale;
        int i0 = 0, i1 = -1, i2 = -1, i3 = -1;
        for (int i = 1; i < n && i1 < 0; i++) if (dist(pts[i], pts[i0]) > eps) i1 = i;
        for (int i = 0; i < n && i2 < 0; i++) if (i != i0 && i != i1 && len(crossD(sub(pts[i1], pts[i0]), sub(pts[i], pts[i0]))) > eps) i2 = i;
        if (i1 < 0 || i2 < 0) return;
        double[] n0 = crossD(sub(pts[i1], pts[i0]), sub(pts[i2], pts[i0]));
        for (int i = 0; i < n && i3 < 0; i++) if (i != i0 && i != i1 && i != i2 && Math.abs(dotD(n0, sub(pts[i], pts[i0]))) > eps * len(n0)) i3 = i;
        if (i3 < 0) return;
        double[] c = {(pts[i0][0] + pts[i1][0] + pts[i2][0] + pts[i3][0]) / 4, (pts[i0][1] + pts[i1][1] + pts[i2][1] + pts[i3][1]) / 4, (pts[i0][2] + pts[i1][2] + pts[i2][2] + pts[i3][2]) / 4};
        ArrayList<int[]> faces = new ArrayList<>();
        int[][] start = {{i0, i1, i2}, {i0, i3, i1}, {i1, i3, i2}, {i2, i3, i0}};
        for (int[] f : start) {
            double[] nn = crossD(sub(pts[f[1]], pts[f[0]]), sub(pts[f[2]], pts[f[0]]));
            if (dotD(nn, sub(c, pts[f[0]])) > 0) { int t = f[1]; f[1] = f[2]; f[2] = t; }
            faces.add(f);
        }
        for (int p = 0; p < n; p++) {
            if (p == i0 || p == i1 || p == i2 || p == i3) continue;
            boolean[] vis = new boolean[faces.size()];
            boolean any = false;
            for (int k = 0; k < faces.size(); k++) {
                int[] f = faces.get(k);
                double[] nn = crossD(sub(pts[f[1]], pts[f[0]]), sub(pts[f[2]], pts[f[0]]));
                double l = len(nn);
                if (l < 1e-15) continue;
                if (dotD(nn, sub(pts[p], pts[f[0]])) / l > eps) { vis[k] = true; any = true; }
            }
            if (!any) continue;
            java.util.HashSet<Long> visEdges = new java.util.HashSet<>();
            for (int k = 0; k < faces.size(); k++) if (vis[k]) { int[] f = faces.get(k); for (int q = 0; q < 3; q++) visEdges.add(edgeKey(f[q], f[(q + 1) % 3])); }
            ArrayList<int[]> next = new ArrayList<>();
            for (int k = 0; k < faces.size(); k++) {
                int[] f = faces.get(k);
                if (!vis[k]) { next.add(f); continue; }
                for (int q = 0; q < 3; q++) {
                    int a = f[q], cc = f[(q + 1) % 3];
                    if (!visEdges.contains(edgeKey(cc, a))) next.add(new int[]{a, cc, p});
                }
            }
            faces = next;
        }
        for (int[] f : faces) b.tri(base + f[0], base + f[1], base + f[2]);
    }

    private static long edgeKey(int a, int b) { return ((long) a << 32) | (b & 0xffffffffL); }
    private static double[] sub(double[] a, double[] b) { return new double[]{a[0] - b[0], a[1] - b[1], a[2] - b[2]}; }
    private static double[] crossD(double[] a, double[] b) { return new double[]{a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]}; }
    private static double dotD(double[] a, double[] b) { return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]; }
    private static double len(double[] a) { return Math.sqrt(dotD(a, a)); }
    private static double dist(double[] a, double[] b) { return len(sub(a, b)); }

    /**
     * A flat shape: [outline] (x, y points of a simple polygon, either way round), [thick] deep, its edges rounded
     * off by [bev]. The front and back have corners of their own, so they shade flat while the sides shade round.
     */
    private static void extrude(B b, double[][] outline, double thick, double bev) {
        int n = outline.length;
        double area = 0;
        for (int i = 0; i < n; i++) { double[] p = outline[i], q = outline[(i + 1) % n]; area += p[0] * q[1] - q[0] * p[1]; }
        double[][] o = new double[n][];
        for (int i = 0; i < n; i++) o[i] = area >= 0 ? outline[i] : outline[n - 1 - i];
        double[][] in = bev > 0 ? inset(o, bev) : o;
        // (Where moving the edges in would fold the outline over itself, at a very sharp point, the edges stay square)
        if (bev > 0 && !simple(in)) { bev = 0; in = o; }
        double h = thick / 2;
        int[] fi = new int[n], fo = new int[n], bo = new int[n], bi = new int[n], fc = new int[n], bc = new int[n];
        for (int i = 0; i < n; i++) {
            fi[i] = b.add(in[i][0], in[i][1], h);
            if (bev > 0) { fo[i] = b.add(o[i][0], o[i][1], h - bev); bo[i] = b.add(o[i][0], o[i][1], -h + bev); }
            bi[i] = b.add(in[i][0], in[i][1], -h);
            fc[i] = b.add(in[i][0], in[i][1], h);
            bc[i] = b.add(in[i][0], in[i][1], -h);
        }
        int from = b.t.size();
        for (int[] t : earClip(in)) { b.tri(fc[t[0]], fc[t[1]], fc[t[2]]); b.tri(bc[t[0]], bc[t[2]], bc[t[1]]); }
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            if (bev > 0) {
                b.quad(fi[j], fi[i], fo[i], fo[j]);
                b.quad(fo[j], fo[i], bo[i], bo[j]);
                b.quad(bo[j], bo[i], bi[i], bi[j]);
            } else b.quad(fi[j], fi[i], bi[i], bi[j]);
        }
        orientFrom(b, from);
    }

    /** True if no two edges of [poly] cross (it doesn't fold over itself). */
    private static boolean simple(double[][] poly) {
        int n = poly.length;
        for (int i = 0; i < n; i++) {
            double[] a = poly[i], b = poly[(i + 1) % n];
            for (int j = i + 2; j < n; j++) {
                if (i == 0 && j == n - 1) continue;
                double[] c = poly[j], d = poly[(j + 1) % n];
                double d1 = cross2(c, d, a), d2 = cross2(c, d, b), d3 = cross2(a, b, c), d4 = cross2(a, b, d);
                if (((d1 > 0 && d2 < 0) || (d1 < 0 && d2 > 0)) && ((d3 > 0 && d4 < 0) || (d3 < 0 && d4 > 0))) return false;
            }
        }
        // ...and it still goes round the same way (a fold can also turn it inside out)
        double area = 0;
        for (int i = 0; i < n; i++) { double[] p = poly[i], q = poly[(i + 1) % n]; area += p[0] * q[1] - q[0] * p[1]; }
        return area > 0;
    }

    /** [poly] (anticlockwise) moved in by [d] all round (corners along their bisectors, never more than 3 × [d]). */
    private static double[][] inset(double[][] poly, double d) {
        int n = poly.length;
        double[][] out = new double[n][];
        for (int i = 0; i < n; i++) {
            double[] a = poly[(i + n - 1) % n], p = poly[i], c = poly[(i + 1) % n];
            double e1x = p[0] - a[0], e1y = p[1] - a[1], l1 = Math.hypot(e1x, e1y) + 1e-12;
            double e2x = c[0] - p[0], e2y = c[1] - p[1], l2 = Math.hypot(e2x, e2y) + 1e-12;
            // inward normals of an anticlockwise polygon: the edge turned left
            double n1x = -e1y / l1, n1y = e1x / l1, n2x = -e2y / l2, n2y = e2x / l2;
            double bx = n1x + n2x, by = n1y + n2y, bl = Math.hypot(bx, by);
            if (bl < 1e-9) { bx = n1x; by = n1y; bl = 1; }
            bx /= bl; by /= bl;
            double cosHalf = Math.max(0.34, bx * n1x + by * n1y);
            double k = Math.min(3 * d, d / cosHalf);
            out[i] = new double[]{p[0] + bx * k, p[1] + by * k};
        }
        return out;
    }

    /** Cuts a simple polygon (anticlockwise) into triangles, by snipping off its "ears" one at a time. */
    private static ArrayList<int[]> earClip(double[][] poly) {
        ArrayList<int[]> out = new ArrayList<>();
        ArrayList<Integer> idx = new ArrayList<>();
        for (int i = 0; i < poly.length; i++) idx.add(i);
        int guard = 0;
        while (idx.size() > 3 && guard++ < 10000) {
            int m = idx.size();
            boolean cut = false;
            for (int k = 0; k < m; k++) {
                int a = idx.get((k + m - 1) % m), p = idx.get(k), c = idx.get((k + 1) % m);
                if (cross2(poly[a], poly[p], poly[c]) <= 1e-12) continue; // not a convex corner
                boolean inside = false;
                for (int q = 0; q < m && !inside; q++) {
                    int v = idx.get(q);
                    if (v == a || v == p || v == c) continue;
                    if (inTri(poly[v], poly[a], poly[p], poly[c])) inside = true;
                }
                if (inside) continue;
                out.add(new int[]{a, p, c});
                idx.remove(k);
                cut = true;
                break;
            }
            if (!cut) { out.add(new int[]{idx.get(m - 1), idx.get(0), idx.get(1)}); idx.remove(0); }
        }
        if (idx.size() == 3) out.add(new int[]{idx.get(0), idx.get(1), idx.get(2)});
        return out;
    }

    private static double cross2(double[] a, double[] b, double[] c) { return (b[0] - a[0]) * (c[1] - a[1]) - (b[1] - a[1]) * (c[0] - a[0]); }
    private static boolean inTri(double[] p, double[] a, double[] b, double[] c) {
        return cross2(a, b, p) >= 0 && cross2(b, c, p) >= 0 && cross2(c, a, p) >= 0;
    }

    /** A ring standing up (in the x–y plane) round (cx, cy): [big] across the middle of its tube, the tube [small] thick. */
    private static void torusXY(B b, double cx, double cy, double big, double small, int nu, int nv) {
        int from = b.t.size();
        int[][] g = new int[nu][nv];
        for (int u = 0; u < nu; u++) for (int v = 0; v < nv; v++) {
            double a = u * 2 * Math.PI / nu, c = v * 2 * Math.PI / nv;
            double rr = big + small * Math.cos(c);
            g[u][v] = b.add(cx + Math.cos(a) * rr, cy + Math.sin(a) * rr, small * Math.sin(c));
        }
        for (int u = 0; u < nu; u++) for (int v = 0; v < nv; v++) {
            int u1 = (u + 1) % nu, v1 = (v + 1) % nv;
            b.quad(g[u][v], g[u1][v], g[u1][v1], g[u][v1]);
        }
        orientFrom(b, from);
    }

    /** A flat ring lying down (a washer): from [rIn] to [rOut] round the upright, [half] each side of the middle. */
    private static void washer(B b, double rIn, double rOut, double half, int sides) {
        int from = b.t.size();
        // (each side has corners of its own, so the flat faces shade flat)
        double[][] sec = {{rIn, half}, {rOut, half}, {rOut, -half}, {rIn, -half}};
        for (int e = 0; e < 4; e++) {
            double[] p = sec[e], q = sec[(e + 1) % 4];
            int[] a = new int[sides], c = new int[sides];
            for (int s = 0; s < sides; s++) {
                double ang = s * 2 * Math.PI / sides;
                a[s] = b.add(Math.cos(ang) * p[0], p[1], Math.sin(ang) * p[0]);
                c[s] = b.add(Math.cos(ang) * q[0], q[1], Math.sin(ang) * q[0]);
            }
            for (int s = 0; s < sides; s++) { int s1 = (s + 1) % sides; b.quad(a[s], a[s1], c[s1], c[s]); }
        }
        orientFrom(b, from);
    }

    /** Turns the triangles added since [from] (one closed part) round if they face inwards. */
    private static void orientFrom(B b, int from) {
        double vol = 0;
        for (int i = from; i < b.t.size(); i++) {
            int[] f = b.t.get(i);
            float[] a = b.v.get(f[0]), bb = b.v.get(f[1]), c = b.v.get(f[2]);
            double[] n = cross(a, bb, c);
            vol += a[0] * n[0] + a[1] * n[1] + a[2] * n[2];
        }
        if (vol < 0) for (int i = from; i < b.t.size(); i++) { int[] f = b.t.get(i); int s = f[1]; f[1] = f[2]; f[2] = s; }
    }

    /** Stretches the shape [stretch] times as tall, then twists it [twistDeg] degrees from its bottom to its top. */
    private static void twistStretch(B b, float twistDeg, float stretch) {
        double miny = 1e9, maxy = -1e9;
        for (float[] v : b.v) { miny = Math.min(miny, v[1]); maxy = Math.max(maxy, v[1]); }
        double span = Math.max(1e-6, maxy - miny), tw = Math.toRadians(twistDeg);
        for (float[] v : b.v) {
            double t = (v[1] - miny) / span - 0.5;
            double a = tw * t, ca = Math.cos(a), sa = Math.sin(a);
            double x = v[0] * ca - v[2] * sa, z = v[0] * sa + v[2] * ca;
            v[0] = (float) x; v[1] = (float) (v[1] * stretch); v[2] = (float) z;
        }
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
        // (Where a part has corners of its own along an edge, like a flat face's outline beside a round side, the
        // same edge turns up twice: it's drawn once)
        java.util.HashSet<String> seen = new java.util.HashSet<>();
        for (int[] e : edges.values()) {
            boolean worth = e[3] < 0;
            if (!worth) { double[] p = fn[e[2]], q = fn[e[3]]; worth = p[0] * q[0] + p[1] * q[1] + p[2] * q[2] < cosC; }
            if (!worth) continue;
            String ka = Math.round(m.x[e[0]] * 2e4) + "," + Math.round(m.y[e[0]] * 2e4) + "," + Math.round(m.z[e[0]] * 2e4);
            String kb = Math.round(m.x[e[1]] * 2e4) + "," + Math.round(m.y[e[1]] * 2e4) + "," + Math.round(m.z[e[1]] * 2e4);
            if (seen.add(ka.compareTo(kb) < 0 ? ka + "|" + kb : kb + "|" + ka)) keep.add(e);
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
