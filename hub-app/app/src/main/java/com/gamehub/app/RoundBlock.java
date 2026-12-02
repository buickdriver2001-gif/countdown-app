package com.gamehub.app;

/**
 * The Archive style's app block as a real rounded box: flat front and back (the app's icon on both), and every edge
 * and corner rounded off smoothly. It's a fixed mesh of small triangles; {@link #project} turns it to an angle and
 * works out, for drawing, where every corner lands on screen, how lit it is (so the rounded edges shade gradually
 * as they turn away), which triangles face you, the outline, and where the front and back faces are.
 *
 * Nothing here draws (no Android code), so it can be checked off the phone.
 */
public final class RoundBlock {
    /** Half the width and height of a block of size 1, its half depth, and how round its edges are. */
    public static final float HALF = 0.5f, HALF_DEPTH = 0.16f, ROUND = 0.11f;

    private final int cols, rows, count;
    private final float[] lx, ly, lz, nx, ny, nz;
    private final short[] tris;
    private final int triCount;

    /** Screen points (x, y per corner of the mesh). */
    public final float[] verts;
    /** Each corner's colour (sized for Android's drawVertices, which wants as many as there are numbers in verts). */
    public final int[] colors;
    /** The triangles that face you, as corner numbers (three each). */
    public final short[] visible;
    public int visibleCount;
    /** The outline, as line segments (x0, y0, x1, y1 each). */
    public final float[] outline;
    public int outlineCount;
    /** The flat front and back faces on screen: top left, top right, bottom right, bottom left (as seen when facing). */
    public final float[] front = new float[8], back = new float[8];
    public boolean frontShows, backShows;
    public float minX, maxX;

    private final float[] sx, sy;
    private final int[] hull;
    /** Corners sorted left to right (kept between frames: nearly sorted already, so sorting again is quick). */
    private final int[] order;
    private static final float[] FRONT_X = {-1, 1, 1, -1}, BACK_X = {1, -1, -1, 1}, FACE_Y = {-1, -1, 1, 1};

    /** [k] steps around each rounded upright edge, [m] around each top and bottom edge. */
    public RoundBlock(int k, int m) {
        cols = 4 * (k + 1);
        rows = 2 * (m + 1);
        count = cols * rows;
        lx = new float[count]; ly = new float[count]; lz = new float[count];
        nx = new float[count]; ny = new float[count]; nz = new float[count];
        float ax = HALF - ROUND, ay = HALF - ROUND, az = HALF_DEPTH - ROUND;
        // Corner (col, row): its direction on a sphere, pushed out from the middle of its own rounded corner, so
        // the flat faces come out exactly flat (between neighbouring columns or rows that share a direction)
        for (int q = 0; q < 4; q++) {
            float sxq = (q == 0 || q == 1) ? 1 : -1;
            float szq = (q == 1 || q == 2) ? 1 : -1;
            for (int j = 0; j <= k; j++) {
                double th = Math.toRadians(q * 90.0 + j * 90.0 / k);
                int col = q * (k + 1) + j;
                for (int h = 0; h < 2; h++) {
                    float syh = h == 0 ? -1 : 1;
                    for (int i = 0; i <= m; i++) {
                        double ph = Math.toRadians(h == 0 ? -90.0 + i * 90.0 / m : i * 90.0 / m);
                        int row = h * (m + 1) + i;
                        int v = col * rows + row;
                        double cx = Math.cos(ph) * Math.sin(th), cy = Math.sin(ph), cz = -Math.cos(ph) * Math.cos(th);
                        // (Exactly 0 on a boundary, so the corner sits right on the flat face's edge)
                        if (Math.abs(cx) < 1e-9) cx = 0;
                        if (Math.abs(cz) < 1e-9) cz = 0;
                        nx[v] = (float) cx; ny[v] = (float) cy; nz[v] = (float) cz;
                        lx[v] = sxq * ax + ROUND * (float) cx;
                        ly[v] = syh * ay + ROUND * (float) cy;
                        lz[v] = szq * az + ROUND * (float) cz;
                    }
                }
            }
        }
        short[] t = new short[(cols * (rows - 1) * 2 + 4) * 3];
        int n = 0;
        for (int c = 0; c < cols; c++) {
            int c2 = (c + 1) % cols;
            for (int r = 0; r < rows - 1; r++) {
                int a = c * rows + r, b = c2 * rows + r, cc = c2 * rows + r + 1, dd = c * rows + r + 1;
                n = addTri(t, n, a, b, cc);
                n = addTri(t, n, a, cc, dd);
            }
        }
        // The flat top and bottom (between the four corners at each pole)
        int[] top = new int[4], bottom = new int[4];
        for (int q = 0; q < 4; q++) {
            top[q] = q * (k + 1) * rows;
            bottom[q] = q * (k + 1) * rows + rows - 1;
        }
        n = addTri(t, n, top[0], top[1], top[2]);
        n = addTri(t, n, top[0], top[2], top[3]);
        n = addTri(t, n, bottom[0], bottom[1], bottom[2]);
        n = addTri(t, n, bottom[0], bottom[2], bottom[3]);
        tris = t;
        triCount = n / 3;
        verts = new float[count * 2];
        colors = new int[count * 2];
        visible = new short[triCount * 3];
        outline = new float[count * 4 + 8];
        sx = new float[count];
        sy = new float[count];
        hull = new int[count * 2 + 2];
        order = new int[count];
        for (int i = 0; i < count; i++) order[i] = i;
    }

    /** Adds a triangle wound so it faces outwards; leaves out ones with no area (where corners meet at a pole). */
    private int addTri(short[] t, int n, int a, int b, int c) {
        float ux = lx[b] - lx[a], uy = ly[b] - ly[a], uz = lz[b] - lz[a];
        float vx = lx[c] - lx[a], vy = ly[c] - ly[a], vz = lz[c] - lz[a];
        float cx = uy * vz - uz * vy, cy = uz * vx - ux * vz, cz = ux * vy - uy * vx;
        float len = (float) Math.sqrt(cx * cx + cy * cy + cz * cz);
        if (len < 1e-7f) return n;
        float ox = nx[a] + nx[b] + nx[c], oy = ny[a] + ny[b] + ny[c], oz = nz[a] + nz[b] + nz[c];
        // At the poles every corner points straight up or down: that's the outward way there
        if (cx * ox + cy * oy + cz * oz < 0) { int s = b; b = c; c = s; }
        t[n] = (short) a; t[n + 1] = (short) b; t[n + 2] = (short) c;
        return n + 3;
    }

    /**
     * Where everything lands for a block of size [s] centred at ([cx], [cy]), turned [angle] degrees about the
     * upright, at opacity [alpha] (0..1).
     */
    public void project(float cx, float cy, float s, float angle, float alpha) {
        double a = Math.toRadians(angle);
        float cos = (float) Math.cos(a), sin = (float) Math.sin(a);
        // The eye: four block-widths away, level with the block's middle
        float eye = 4f * s;
        int al = Math.round(255 * Math.max(0f, Math.min(1f, alpha)));
        minX = Float.MAX_VALUE; maxX = -Float.MAX_VALUE;
        for (int v = 0; v < count; v++) {
            float x = lx[v] * cos + lz[v] * sin, z = -lx[v] * sin + lz[v] * cos;
            float k = eye / (eye + z * s);
            float px = cx + x * s * k, py = cy + ly[v] * s * k;
            sx[v] = px; sy[v] = py;
            verts[v * 2] = px; verts[v * 2 + 1] = py;
            if (px < minX) minX = px;
            if (px > maxX) maxX = px;
            // Light from the front, a little from the upper left; a soft top-to-bottom shading like the old plate
            float wx = nx[v] * cos + nz[v] * sin, wz = -nx[v] * sin + nz[v] * cos, wy = ny[v];
            float lit = -0.30f * wx - 0.26f * wy - 0.917f * wz;
            if (lit < 0) lit = 0;
            float shade = (0.58f + 0.42f * lit) * (1.0f - 0.2f * (ly[v] / (2 * HALF) + 0.5f));
            colors[v] = (al << 24) | (ch(246, shade) << 16) | (ch(247, shade) << 8) | ch(250, shade);
        }
        // The triangles that face you (on screen, they go round the other way from the ones facing away)
        int n = 0;
        for (int i = 0; i < triCount * 3; i += 3) {
            int p = tris[i], q = tris[i + 1], r = tris[i + 2];
            float area = (sx[q] - sx[p]) * (sy[r] - sy[p]) - (sy[q] - sy[p]) * (sx[r] - sx[p]);
            if (area < 0) {
                visible[n] = (short) p; visible[n + 1] = (short) q; visible[n + 2] = (short) r;
                n += 3;
            }
        }
        visibleCount = n;
        face(front, -1, cos, sin, cx, cy, s, eye);
        face(back, 1, cos, sin, cx, cy, s, eye);
        frontShows = facing(front);
        backShows = facing(back);
        outline();
    }

    private static int ch(int base, float shade) {
        int v = Math.round(base * shade);
        return v < 0 ? 0 : (v > 255 ? 255 : v);
    }

    /** A flat face's corners on screen, in the order they read when you look straight at it (so its icon isn't mirrored). */
    private void face(float[] out, int side, float cos, float sin, float cx, float cy, float s, float eye) {
        float ax = HALF - ROUND, ay = HALF - ROUND, z0 = side * HALF_DEPTH;
        // Seen from behind, left and right swap
        float[] xs = side < 0 ? FRONT_X : BACK_X;
        for (int i = 0; i < 4; i++) {
            float x = xs[i] * ax * cos + z0 * sin, z = -xs[i] * ax * sin + z0 * cos;
            float k = eye / (eye + z * s);
            out[i * 2] = cx + x * s * k;
            out[i * 2 + 1] = cy + FACE_Y[i] * ay * s * k;
        }
    }

    private static boolean facing(float[] q) {
        // Top left → top right → bottom right goes clockwise on screen when the face is towards you
        float area = (q[2] - q[0]) * (q[5] - q[1]) - (q[3] - q[1]) * (q[4] - q[0]);
        return area > 0;
    }

    /** The outline around everything (a convex shape, so the hull of its corners), as line segments. */
    private void outline() {
        for (int i = 1; i < count; i++) {
            int p = order[i];
            int j = i - 1;
            while (j >= 0 && before(p, order[j])) { order[j + 1] = order[j]; j--; }
            order[j + 1] = p;
        }
        int h = 0;
        for (int i = 0; i < count; i++) {
            int p = order[i];
            while (h >= 2 && cross(hull[h - 2], hull[h - 1], p) <= 0) h--;
            hull[h++] = p;
        }
        for (int i = count - 2, lower = h + 1; i >= 0; i--) {
            int p = order[i];
            while (h >= lower && cross(hull[h - 2], hull[h - 1], p) <= 0) h--;
            hull[h++] = p;
        }
        int n = 0;
        for (int i = 0; i + 1 < h; i++) {
            int p = hull[i], q = hull[i + 1];
            outline[n++] = sx[p]; outline[n++] = sy[p]; outline[n++] = sx[q]; outline[n++] = sy[q];
        }
        outlineCount = n;
    }

    private boolean before(int p, int q) {
        return sx[p] < sx[q] || (sx[p] == sx[q] && sy[p] < sy[q]);
    }

    private float cross(int o, int a, int b) {
        return (sx[a] - sx[o]) * (sy[b] - sy[o]) - (sy[a] - sy[o]) * (sx[b] - sx[o]);
    }

    public int vertexCount() { return count; }
}
