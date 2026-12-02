package com.steelwind.app;

/**
 * Every pose, and the timelines that string them together: Ren's techniques (timed to the very moment each blow
 * lands in {@link Duel}) and everything the Wanderer does.
 */
public final class Anim {
    private Anim() {}

    // Poses: hipX, hipY, torso, head, handX, handY, sword, two-handed, freeX, freeY, front foot x, y, back foot x, y
    public static final float[][] POSE = new float[64][];
    private static int count;

    private static int pose(float... v) { POSE[count] = v; return count++; }

    // ----- the Wanderer
    public static final int STANCE = pose(0, 84, 84, -4, 24, -28, 28, 1, 8, -40, 24, 0, -26, 0);
    public static final int GUARD = pose(-2, 80, 88, -2, 18, -6, 104, 1, 8, -40, 20, 0, -28, 0);
    public static final int DEFLECT = pose(-6, 79, 95, 6, 12, -2, 120, 1, 8, -40, 16, 0, -32, 0);
    public static final int BLOCKED = pose(-9, 77, 98, 9, 12, -10, 112, 1, 8, -40, 14, 0, -34, 0);
    public static final int A1_WIND = pose(-2, 82, 96, 0, -4, -4, 165, 1, 8, -40, 22, 0, -28, 0);
    public static final int A1_END = pose(6, 80, 76, -6, 36, -20, -20, 1, 8, -40, 36, 0, -24, 0);
    public static final int A2_WIND = pose(4, 80, 80, -4, 22, -38, -150, 1, 8, -40, 32, 0, -26, 0);
    public static final int A2_END = pose(6, 82, 84, -4, 30, 6, 62, 1, 8, -40, 34, 0, -24, 0);
    public static final int A3_WIND = pose(-4, 82, 98, 2, 2, 22, 122, 1, 8, -40, 26, 0, -30, 0);
    public static final int A3_END = pose(12, 76, 72, -8, 38, -24, -36, 1, 8, -40, 48, 0, -26, 0);
    public static final int HIT = pose(-8, 80, 104, 14, 10, -32, -30, 1, 8, -40, 18, 0, -30, 0);
    public static final int DODGE_B = pose(-10, 70, 102, 6, 16, -24, 35, 1, 8, -40, 8, 6, -42, 0);
    public static final int DODGE_F = pose(10, 66, 66, -10, 22, -30, 12, 1, 8, -40, 42, 0, -30, 10);
    public static final int AIR = pose(0, 84, 86, -4, 20, -16, 48, 1, 8, -40, 16, 36, -16, 28);
    public static final int AIRATK = pose(4, 84, 76, -10, 30, -36, -76, 1, 8, -40, 22, 26, -14, 32);
    public static final int HEAL = pose(0, 82, 88, 10, 12, -40, -62, 0, 14, 10, 22, 0, -26, 0);
    public static final int BROKEN = pose(-4, 66, 64, -24, 22, -44, -42, 1, 8, -40, 26, 0, -24, 0);
    public static final int STEP = pose(4, 86, 84, -6, 20, -30, 20, 1, 8, -40, 40, 36, -22, 0);
    public static final int STOMP = pose(10, 76, 74, -10, 26, -36, -10, 1, 8, -40, 54, 0, -24, 0);
    public static final int FIN_WIND = pose(-4, 82, 92, -2, 4, 12, 150, 1, 8, -40, 24, 0, -30, 0);
    public static final int FIN_STRIKE = pose(16, 72, 66, -10, 40, -24, -26, 1, 8, -40, 56, 0, -26, 0);
    public static final int KNEEL = pose(0, 52, 80, -20, 22, -40, -62, 1, 8, -40, 26, 0, -34, 0);
    public static final int DEAD = pose(-26, 14, 172, 18, 10, -8, 196, 0, -10, 0, 42, 0, 24, 0);
    public static final int WIN = pose(0, 86, 90, -6, 10, -40, -62, 0, 6, -40, 18, 0, -18, 0);
    public static final int DOWN = pose(-14, 14, 176, 10, 10, 10, 162, 0, -10, 10, 34, 0, 14, 0);
    public static final int RECOIL = pose(-10, 80, 102, 10, 6, 2, 135, 1, 8, -40, 14, 0, -34, 0);

    // ----- Ren (a little taller, with a long blade)
    public static final int R_STANCE = pose(0, 86, 86, -3, 22, -24, 24, 1, 8, -40, 28, 0, -30, 0);
    public static final int R_REST = pose(0, 88, 90, 0, 6, -40, -44, 0, 8, -40, 16, 0, -16, 0);
    public static final int R_WATCH = pose(0, 88, 90, -10, 10, -40, -44, 0, 8, -40, 18, 0, -18, 0);
    public static final int R_GUARD = pose(-2, 82, 88, -2, 18, -4, 106, 1, 8, -40, 24, 0, -30, 0);
    public static final int R_HIGH = pose(-4, 84, 96, 2, 4, 24, 128, 1, 8, -40, 30, 0, -30, 0);
    public static final int R_HIGH_DEEP = pose(-8, 82, 100, 4, -2, 26, 150, 1, 8, -40, 32, 0, -32, 0);
    public static final int R_BACK = pose(-4, 84, 100, 0, -12, -10, 172, 1, 8, -40, 30, 0, -30, 0);
    public static final int R_FLAT = pose(8, 82, 76, -6, 38, -14, -8, 1, 8, -40, 44, 0, -26, 0);
    public static final int R_LOW = pose(10, 78, 72, -8, 36, -30, -40, 1, 8, -40, 46, 0, -26, 0);
    public static final int R_LOW_H = pose(14, 74, 68, -10, 38, -34, -46, 1, 8, -40, 52, 0, -28, 0);
    public static final int R_RISE_W = pose(-4, 66, 80, -6, 8, -40, -150, 1, 8, -40, 34, 0, -34, 0);
    public static final int R_RISE_E = pose(10, 86, 88, 0, 30, 16, 72, 1, 8, -40, 40, 0, -24, 0);
    public static final int R_THRUST_W = pose(-12, 74, 98, 0, -16, -14, 2, 1, 8, -40, 30, 0, -36, 0);
    public static final int R_THRUST_X = pose(22, 76, 68, -6, 44, -12, 0, 1, 8, -40, 64, 0, -30, 0);
    public static final int R_SWEEP_W = pose(-6, 56, 76, -4, -14, -30, 195, 1, 8, -40, 38, 0, -36, 0);
    public static final int R_SWEEP_E = pose(8, 52, 64, -8, 42, -40, -8, 1, 8, -40, 48, 0, -34, 0);
    public static final int R_GRAB_W = pose(-6, 80, 94, 0, -8, -36, -100, 0, 20, -6, 30, 0, -32, 0);
    public static final int R_GRAB_X = pose(22, 76, 66, -6, -2, -38, -110, 0, 52, -2, 62, 0, -30, 0);
    public static final int R_DASH = pose(14, 74, 64, -10, -10, -18, 170, 1, 8, -40, 50, 10, -40, 6);
    public static final int R_BACKSTEP = pose(-12, 76, 100, 6, 20, -22, 30, 1, 8, -40, 12, 8, -46, 0);
    public static final int R_ARC_W = pose(-8, 80, 104, 4, -18, -6, 178, 1, 8, -40, 32, 0, -34, 0);
    public static final int R_ARC_X = pose(10, 80, 74, -6, 44, -6, -4, 0, -10, -30, 46, 0, -28, 0);
    public static final int R_CROUCH = pose(0, 58, 78, -6, 10, 10, 120, 1, 8, -40, 26, 0, -28, 0);
    public static final int R_AIR = pose(0, 86, 92, 0, 4, 24, 140, 1, 8, -40, 18, 30, -18, 34);
    public static final int R_FLINCH = pose(-6, 82, 100, 12, 14, -30, 12, 1, 8, -40, 24, 0, -34, 0);
    public static final int R_STAGGER = pose(-10, 76, 106, 16, 6, -36, -22, 1, 8, -40, 18, 0, -38, 0);
    public static final int R_BROKEN = pose(0, 50, 70, -26, 20, -46, -82, 1, 8, -40, 26, 0, -36, 0);
    public static final int R_RISEN = pose(0, 88, 92, -6, 32, 14, 90, 0, -10, -36, 26, 0, -26, 0);
    public static final int R_FALLEN = pose(4, 34, 52, -34, 18, -40, -84, 1, 8, -40, 28, 0, -38, 0);

    // ----- timelines: {time, pose, how it gets there} ...
    public static final int SMOOTH = 0, OUT = 1, LINEAR = 2, RAW = 8;

    /** A timeline: times, poses, and how each pose is reached (SMOOTH / OUT, plus RAW for a swing the long way round). */
    public static final class Line {
        public final float[] t;
        public final int[] pose, ease;

        Line(float... v) {
            int n = v.length / 3;
            t = new float[n];
            pose = new int[n];
            ease = new int[n];
            for (int i = 0; i < n; i++) { t[i] = v[i * 3]; pose[i] = (int) v[i * 3 + 1]; ease[i] = (int) v[i * 3 + 2]; }
        }
    }

    private static final int S = SMOOTH, O = OUT, R = OUT | RAW;

    /** Ren's techniques, by Duel.M_*. */
    public static final Line[] MOVE = new Line[Duel.MOVES];
    static {
        MOVE[Duel.M_TWIN] = new Line(0, R_STANCE, S, 0.38f, R_BACK, S, 0.55f, R_FLAT, R, 0.66f, R_FLAT, S, 0.84f, R_HIGH, S,
            0.95f, R_LOW, O, 1.2f, R_LOW, S, 1.55f, R_STANCE, S);
        MOVE[Duel.M_TWIN3] = new Line(0, R_STANCE, S, 0.38f, R_BACK, S, 0.55f, R_FLAT, R, 0.66f, R_FLAT, S, 0.84f, R_HIGH, S,
            0.95f, R_LOW, O, 1.15f, R_HIGH_DEEP, S, 1.35f, R_LOW_H, O, 1.6f, R_LOW_H, S, 1.95f, R_STANCE, S);
        MOVE[Duel.M_FLURRY] = new Line(0, R_STANCE, S, 0.33f, R_BACK, S, 0.45f, R_FLAT, R, 0.6f, R_HIGH, S, 0.72f, R_LOW, O,
            0.87f, R_BACK, S, 0.99f, R_FLAT, R, 1.3f, R_HIGH, S, 1.7f, R_HIGH_DEEP, S, 1.85f, R_LOW_H, O, 2.1f, R_LOW_H, S, 2.45f, R_STANCE, S);
        MOVE[Duel.M_RISING] = new Line(0, R_STANCE, S, 0.6f, R_RISE_W, S, 0.82f, R_RISE_E, R, 1.1f, R_RISE_E, S, 1.5f, R_STANCE, S);
        MOVE[Duel.M_OVERHEAD] = new Line(0, R_STANCE, S, 0.5f, R_HIGH, S, 1.05f, R_HIGH_DEEP, S, 1.25f, R_LOW_H, O, 1.55f, R_LOW_H, S, 2.0f, R_STANCE, S);
        MOVE[Duel.M_THRUST] = new Line(0, R_STANCE, S, 0.55f, R_THRUST_W, S, 0.92f, R_THRUST_X, O, 1.2f, R_THRUST_X, S, 1.6f, R_STANCE, S);
        MOVE[Duel.M_SWEEP] = new Line(0, R_STANCE, S, 0.6f, R_SWEEP_W, S, 0.88f, R_SWEEP_E, O, 1.15f, R_SWEEP_E, S, 1.5f, R_STANCE, S);
        MOVE[Duel.M_DASH] = new Line(0, R_STANCE, S, 0.3f, R_DASH, S, 0.48f, R_BACK, S, 0.6f, R_FLAT, R, 0.9f, R_FLAT, S, 1.3f, R_STANCE, S);
        MOVE[Duel.M_COUNTER] = new Line(0, R_GUARD, S, 0.2f, R_BACK, S, 0.34f, R_FLAT, R, 0.55f, R_FLAT, S, 0.85f, R_STANCE, S);
        MOVE[Duel.M_BACKSTEP] = new Line(0, R_STANCE, S, 0.25f, R_BACKSTEP, S, 0.7f, R_STANCE, S);
        MOVE[Duel.M_GALE] = new Line(0, R_STANCE, S, 0.28f, R_BACK, S, 0.38f, R_FLAT, R, 0.48f, R_HIGH, S, 0.58f, R_LOW, O,
            0.68f, R_BACK, S, 0.78f, R_FLAT, R, 1.0f, R_RISE_W, S, 1.2f, R_RISE_E, R, 1.3f, R_HIGH_DEEP, S, 1.42f, R_LOW_H, O,
            1.7f, R_LOW_H, S, 2.3f, R_STANCE, S);
        MOVE[Duel.M_ARC] = new Line(0, R_STANCE, S, 0.45f, R_ARC_W, S, 0.6f, R_ARC_X, R, 0.9f, R_ARC_X, S, 1.25f, R_STANCE, S);
        MOVE[Duel.M_MOON] = new Line(0, R_STANCE, S, 0.45f, R_CROUCH, S, 0.6f, R_AIR, S, 0.95f, R_AIR, S, 1.15f, R_LOW_H, O,
            1.5f, R_LOW_H, S, 2.1f, R_STANCE, S);
        MOVE[Duel.M_FEINT] = new Line(0, R_STANCE, S, 0.5f, R_THRUST_W, S, 0.72f, R_THRUST_W, S, 0.84f, R_SWEEP_W, S,
            1.0f, R_SWEEP_E, O, 1.3f, R_SWEEP_E, S, 1.7f, R_STANCE, S);
        MOVE[Duel.M_GRAB] = new Line(0, R_STANCE, S, 0.5f, R_GRAB_W, S, 0.85f, R_GRAB_X, O, 1.15f, R_GRAB_X, S, 1.6f, R_STANCE, S);
    }

    public static final Line R_INTRO = new Line(0, R_REST, S, 1.0f, R_REST, S, 1.5f, R_STANCE, S);
    public static final Line R_PHASE = new Line(0, R_BROKEN, S, 0.9f, R_BROKEN, S, 1.3f, R_RISEN, S, 2.1f, R_RISEN, S, 2.8f, R_STANCE, S);
    public static final Line R_DEAD = new Line(0, R_BROKEN, S, 0.9f, R_BROKEN, S, 1.8f, R_FALLEN, S);
    public static final Line R_WATCHING = new Line(0, R_STANCE, S, 0.8f, R_WATCH, S);
    public static final Line R_FLINCHING = new Line(0, R_FLINCH, O, 0.28f, R_STANCE, S);
    public static final Line R_STAGGERING = new Line(0, R_STAGGER, O, 0.6f, R_STAGGER, S, 1.0f, R_STANCE, S);

    // The Wanderer's moves
    public static final Line[] ATTACK = {
        new Line(0, STANCE, S, 0.1f, A1_WIND, S, 0.15f, A1_END, R, 0.3f, A1_END, S, 0.42f, STANCE, S),
        new Line(0, A1_END, S, 0.1f, A2_WIND, S, 0.15f, A2_END, R, 0.3f, A2_END, S, 0.42f, STANCE, S),
        new Line(0, A2_END, S, 0.16f, A3_WIND, S, 0.22f, A3_END, O, 0.4f, A3_END, S, 0.55f, STANCE, S),
    };
    public static final Line P_FINISHING = new Line(0, STANCE, S, 0.35f, FIN_WIND, S, 0.55f, FIN_STRIKE, O, 1.4f, FIN_STRIKE, S);
    public static final Line P_DYING = new Line(0, HIT, O, 0.5f, KNEEL, S, 1.3f, DEAD, S);
    public static final Line P_THROWN = new Line(0, HIT, O, 0.5f, DOWN, S, 1.2f, DOWN, S, 1.5f, STANCE, S);
    public static final Line P_COUNTERING = new Line(0, STEP, O, 0.15f, STOMP, O, 0.55f, STANCE, S);
    public static final Line P_WINNING = new Line(0, STANCE, S, 1.0f, WIN, S);
    public static final Line P_HEALING = new Line(0, STANCE, S, 0.3f, HEAL, S, 0.8f, HEAL, S, 1.0f, STANCE, S);
    public static final Line P_AIRSTRIKE = new Line(0, AIR, S, 0.12f, AIRATK, O);

    /** The pose at time [t] along [line], into [out]. */
    public static void eval(Line line, float t, float[] out) {
        int n = line.t.length;
        if (t <= line.t[0]) { copy(POSE[line.pose[0]], out); return; }
        if (t >= line.t[n - 1]) { copy(POSE[line.pose[n - 1]], out); return; }
        int i = 1;
        while (i < n - 1 && t > line.t[i]) i++;
        float span = line.t[i] - line.t[i - 1];
        float k = span <= 0 ? 1 : (t - line.t[i - 1]) / span;
        int e = line.ease[i];
        k = (e & 3) == OUT ? 1 - (1 - k) * (1 - k) * (1 - k) : (e & 3) == LINEAR ? k : k * k * (3 - 2 * k);
        blend(POSE[line.pose[i - 1]], POSE[line.pose[i]], k, (e & RAW) != 0, out);
    }

    /** Between two poses; angles the short way round unless [raw] (the long swings). */
    public static void blend(float[] a, float[] b, float k, boolean raw, float[] out) {
        for (int j = 0; j < Rig.N; j++) {
            float va = a[j], vb = b[j];
            if (!raw && (j == Rig.TORSO || j == Rig.HEAD || j == Rig.SWORD)) {
                float d = vb - va;
                while (d > 180) d -= 360;
                while (d < -180) d += 360;
                out[j] = va + d * k;
            } else out[j] = va + (vb - va) * k;
        }
    }

    public static void copy(float[] a, float[] out) { System.arraycopy(a, 0, out, 0, Rig.N); }

    /** The pose by itself. */
    public static float[] get(int pose) { return POSE[pose]; }
}
