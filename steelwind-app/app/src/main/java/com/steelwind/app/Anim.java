package com.steelwind.app;

/**
 * Every pose, and the timelines that string them together: Ren's techniques (timed to the very moment each blow
 * lands in {@link Duel}) and everything the Wanderer does. Each cut has a wind-up (the body coils, the weight goes
 * back), a moment of stillness at the top, a swing that speeds up into the blow, and a follow-through that carries
 * past it before the body settles. Hands travel in arcs round the shoulder, and a foot that moves is lifted.
 */
public final class Anim {
    private Anim() {}

    // Poses: hipX, hipY, torso, head, handX, handY, sword, two-handed, freeX, freeY, front foot x, y, back foot x, y
    public static final float[][] POSE = new float[160][];
    private static int count;

    private static int pose(float... v) { POSE[count] = v; return count++; }

    // ----- the Wanderer
    public static final int STANCE = pose(0, 84, 84, -4, 24, -28, 28, 1, 8, -40, 24, 0, -26, 0);
    public static final int GUARD = pose(-2, 80, 88, -2, 18, -6, 104, 1, 8, -40, 20, 0, -28, 0);
    public static final int DEFLECT = pose(-4, 79, 94, 4, 16, 0, 112, 1, 8, -40, 18, 0, -30, 0);
    public static final int DEFLECT_REC = pose(-8, 80, 99, 8, 10, 8, 128, 1, 8, -40, 16, 0, -33, 0);
    public static final int BLOCK_HIT = pose(-10, 74, 102, 10, 8, -4, 122, 1, 8, -40, 14, 0, -36, 0);
    public static final int BLOCK_HOLD = pose(-7, 77, 97, 6, 12, -6, 114, 1, 8, -40, 16, 0, -34, 0);

    // The three cuts: wind-up, the top of it, the blow, the follow-through, settling
    public static final int A1_ANT = pose(-6, 80, 100, 4, -6, 16, 150, 1, 8, -40, 24, 0, -30, 0);
    public static final int A1_LOAD = pose(-8, 79, 103, 6, -10, 19, 164, 1, 8, -40, 24, 0, -31, 0);
    public static final int A1_HIT = pose(6, 78, 80, -6, 34, 2, 8, 1, 8, -40, 34, 0, -27, 0);
    public static final int A1_FOL = pose(10, 76, 74, -8, 34, -22, -50, 1, 8, -40, 38, 0, -25, 0);
    public static final int A1_SET = pose(6, 78, 78, -6, 30, -18, -32, 1, 8, -40, 36, 0, -25, 0);
    public static final int A2_ANT = pose(2, 77, 82, -4, 16, -30, -148, 1, 8, -40, 34, 0, -28, 0);
    public static final int A2_LOAD = pose(0, 76, 84, -4, 10, -33, -162, 1, 8, -40, 34, 0, -29, 0);
    public static final int A2_HIT = pose(8, 80, 87, -2, 36, -2, -4, 1, 8, -40, 40, 0, -26, 0);
    public static final int A2_FOL = pose(8, 84, 93, 4, 28, 30, 72, 1, 8, -40, 40, 0, -22, 0);
    public static final int A2_SET = pose(6, 83, 90, 2, 24, 18, 56, 1, 8, -40, 38, 0, -23, 0);
    public static final int A3_ANT = pose(-10, 77, 104, 6, -8, 24, 176, 1, 8, -40, 24, 0, -36, 0);
    public static final int A3_LOAD = pose(-11, 79, 107, 8, -6, 27, 190, 1, 8, -40, 24, 0, -37, 0);
    public static final int A3_HIT = pose(14, 74, 74, -8, 38, 8, 2, 1, 8, -40, 46, 0, -32, 0);
    public static final int A3_FOL = pose(18, 66, 66, -10, 36, -26, -62, 1, 8, -40, 58, 0, -30, 0);
    public static final int A3_SET = pose(14, 70, 72, -8, 32, -22, -46, 1, 8, -40, 56, 0, -29, 0);

    public static final int HIT_SNAP = pose(-10, 78, 110, 20, 6, -30, -36, 1, 8, -40, 18, 0, -32, 0);
    public static final int HIT_STAG = pose(-12, 76, 102, 12, 10, -32, -20, 1, 8, -40, 14, 0, -42, 0);
    public static final int DODGE_B_IN = pose(-6, 74, 96, 4, 16, -24, 40, 1, 8, -40, 14, 0, -34, 0);
    public static final int DODGE_B = pose(-10, 68, 104, 6, 16, -24, 35, 1, 8, -40, 8, 8, -44, 0);
    public static final int DODGE_B_OUT = pose(-6, 76, 94, 2, 20, -26, 34, 1, 8, -40, 18, 0, -32, 0);
    public static final int DODGE_F_IN = pose(6, 72, 74, -6, 20, -28, 18, 1, 8, -40, 34, 0, -28, 0);
    public static final int DODGE_F = pose(10, 64, 64, -10, 22, -30, 12, 1, 8, -40, 44, 0, -32, 12);
    public static final int DODGE_F_OUT = pose(6, 76, 78, -6, 22, -28, 22, 1, 8, -40, 34, 0, -28, 0);
    public static final int AIR_UP = pose(0, 84, 88, -2, 18, -10, 60, 1, 8, -40, 18, 40, -14, 30);
    public static final int AIR_DOWN = pose(0, 86, 84, -4, 22, -20, 36, 1, 8, -40, 20, 14, -18, 8);
    public static final int AIRATK_W = pose(2, 84, 98, 4, -4, 22, 158, 1, 8, -40, 20, 34, -16, 30);
    public static final int AIRATK_C = pose(4, 84, 74, -10, 32, -24, -40, 1, 8, -40, 24, 22, -14, 30);
    public static final int AIRATK_F = pose(4, 84, 70, -12, 30, -36, -80, 1, 8, -40, 26, 12, -12, 22);
    public static final int HEAL_LIFT = pose(0, 82, 86, -10, 14, -30, -50, 0, 12, -6, 22, 0, -26, 0);
    public static final int HEAL = pose(0, 82, 88, 10, 12, -40, -62, 0, 14, 10, 22, 0, -26, 0);
    public static final int HEAL_DRINK = pose(0, 83, 90, 16, 12, -40, -62, 0, 12, 14, 22, 0, -26, 0);
    public static final int HEAL_DONE = pose(0, 80, 82, -8, 18, -36, -40, 0, 10, -30, 22, 0, -26, 0);
    public static final int BROKEN = pose(-4, 66, 64, -24, 22, -44, -42, 1, 8, -40, 26, 0, -24, 0);
    public static final int STEP = pose(4, 86, 84, -6, 20, -30, 20, 1, 8, -40, 40, 36, -22, 0);
    public static final int STOMP = pose(10, 76, 74, -10, 26, -36, -10, 1, 8, -40, 54, 0, -24, 0);
    public static final int FIN_STEP = pose(6, 80, 84, -6, 18, -30, 10, 1, 8, -40, 40, 0, -26, 0);
    public static final int FIN_WIND = pose(-4, 82, 94, -2, 2, 16, 156, 1, 8, -40, 28, 0, -32, 0);
    public static final int FIN_LOAD = pose(-6, 83, 97, 0, -2, 20, 168, 1, 8, -40, 28, 0, -33, 0);
    public static final int FIN_HIT = pose(12, 74, 72, -8, 38, 4, -2, 1, 8, -40, 50, 0, -28, 0);
    public static final int FIN_STRIKE = pose(18, 62, 62, -12, 38, -30, -64, 1, 8, -40, 60, 0, -30, 0);
    public static final int FIN_FLICK = pose(8, 80, 82, -4, 34, -14, -10, 0, 6, -40, 40, 0, -26, 0);
    public static final int FIN_END = pose(4, 84, 86, -4, 20, -34, -40, 0, 8, -40, 30, 0, -24, 0);
    public static final int KNEEL = pose(0, 52, 80, -20, 22, -40, -62, 1, 8, -40, 26, 0, -34, 0);
    public static final int KNEEL_DROP = pose(-6, 64, 88, -10, 16, -14, -60, 1, 8, -40, 22, 0, -40, 6);
    /** Down on one knee, leaning on the sword planted in the ground (the moment to choose). */
    public static final int KNEEL_PROP = pose(-4, 46, 64, -24, 18, 11, -90, 1, 8, -40, 26, 0, -48, 2);
    public static final int KNEEL_SLUMP = pose(-4, 40, 50, -30, 22, -10, -60, 0, -6, -30, 30, 0, -48, 2);
    public static final int KNEEL_RISE = pose(-4, 60, 82, -6, 18, 0, -88, 1, 8, -40, 26, 0, -40, 4);
    public static final int RISE = pose(0, 84, 92, 6, 22, 10, 60, 1, 8, -40, 26, 0, -28, 0);
    public static final int RISE_FLOURISH = pose(2, 82, 86, -2, 30, -20, -24, 1, 8, -40, 26, 0, -28, 0);
    public static final int DEAD = pose(-26, 14, 172, 18, 10, -8, 196, 0, -10, 0, 42, 0, 24, 0);
    public static final int WIN = pose(0, 86, 90, -6, 10, -40, -62, 0, 6, -40, 18, 0, -18, 0);
    public static final int DOWN = pose(-14, 14, 176, 10, 10, 10, 162, 0, -10, 10, 34, 0, 14, 0);
    public static final int RECOIL = pose(-10, 80, 102, 10, 6, 2, 135, 1, 8, -40, 14, 0, -34, 0);
    public static final int RECOIL_SNAP = pose(-10, 80, 104, 12, 4, 6, 140, 1, 8, -40, 14, 0, -34, 0);

    // The opening scene: walking up the pass with the blade low in one hand, then looking up from under the hat
    public static final int WANDER = pose(0, 86, 87, -8, 8, -40, -66, 0, 8, -40, 22, 0, -24, 0);
    public static final int WANDER_LOOK = pose(-1, 86, 89, 12, 8, -40, -64, 0, 8, -40, 22, 0, -24, 0);

    // ----- Ren (a little taller, with a long blade)
    public static final int R_STANCE = pose(0, 86, 86, -3, 22, -24, 24, 1, 8, -40, 28, 0, -30, 0);
    public static final int R_REST = pose(0, 88, 90, 0, 6, -40, -44, 0, 8, -40, 16, 0, -16, 0);
    public static final int R_DRAW = pose(0, 86, 88, -3, 30, 10, 100, 1, 8, -40, 28, 0, -30, 0);
    public static final int R_WATCH = pose(0, 88, 90, -10, 10, -40, -44, 0, 8, -40, 18, 0, -18, 0);
    public static final int R_GUARD = pose(-2, 82, 88, -2, 18, -4, 106, 1, 8, -40, 24, 0, -30, 0);
    public static final int R_HIGH = pose(-4, 84, 96, 2, 4, 24, 128, 1, 8, -40, 30, 0, -30, 0);
    public static final int R_HIGH_DEEP = pose(-8, 82, 100, 4, -2, 26, 150, 1, 8, -40, 32, 0, -32, 0);
    public static final int R_HIGH_DEEP_A = pose(-10, 82, 103, 6, -4, 27, 160, 1, 8, -40, 32, 0, -33, 0);
    public static final int R_BACK = pose(-4, 84, 100, 0, -12, -10, 172, 1, 8, -40, 30, 0, -30, 0);
    public static final int R_BACK_A = pose(-6, 83, 104, 2, -16, -8, 180, 1, 8, -40, 30, 0, -32, 0);
    public static final int R_FLAT = pose(8, 82, 76, -6, 38, -14, -8, 1, 8, -40, 44, 0, -26, 0);
    public static final int R_FLAT_F = pose(12, 80, 70, -8, 40, -28, -42, 1, 8, -40, 46, 0, -26, 0);
    public static final int R_LOW = pose(10, 78, 72, -8, 36, -30, -40, 1, 8, -40, 46, 0, -26, 0);
    public static final int R_LOW_F = pose(12, 76, 68, -10, 34, -36, -72, 1, 8, -40, 48, 0, -26, 0);
    public static final int R_LOW_H = pose(14, 74, 68, -10, 38, -34, -46, 1, 8, -40, 52, 0, -28, 0);
    public static final int R_LOW_H_F = pose(16, 70, 64, -12, 36, -38, -80, 1, 8, -40, 54, 0, -28, 0);
    public static final int R_RISE_W = pose(-4, 66, 80, -6, 8, -40, -150, 1, 8, -40, 34, 0, -34, 0);
    public static final int R_RISE_W_A = pose(-6, 63, 78, -8, 6, -40, -160, 1, 8, -40, 36, 0, -36, 0);
    public static final int R_RISE_E = pose(10, 86, 88, 0, 30, 16, 72, 1, 8, -40, 40, 0, -24, 0);
    public static final int R_RISE_F = pose(10, 88, 94, 4, 24, 28, 104, 1, 8, -40, 40, 0, -22, 0);
    public static final int R_THRUST_W = pose(-12, 74, 98, 0, -16, -14, 2, 1, 8, -40, 30, 0, -36, 0);
    public static final int R_THRUST_WA = pose(-15, 73, 100, 0, -22, -14, 2, 1, 8, -40, 30, 0, -38, 0);
    public static final int R_THRUST_X = pose(22, 76, 68, -6, 44, -12, 0, 1, 8, -40, 64, 0, -30, 0);
    public static final int R_THRUST_F = pose(24, 75, 66, -6, 46, -12, 0, 1, 8, -40, 66, 0, -29, 0);
    public static final int R_SWEEP_W = pose(-6, 56, 76, -4, -14, -30, 195, 1, 8, -40, 38, 0, -36, 0);
    public static final int R_SWEEP_WA = pose(-8, 54, 74, -4, -18, -30, 200, 1, 8, -40, 38, 0, -38, 0);
    public static final int R_SWEEP_E = pose(8, 52, 64, -8, 42, -40, -8, 1, 8, -40, 48, 0, -34, 0);
    public static final int R_SWEEP_F = pose(12, 50, 62, -8, 44, -36, -26, 1, 8, -40, 50, 0, -35, 0);
    public static final int R_GRAB_W = pose(-6, 80, 94, 0, -8, -36, -100, 0, 20, -6, 30, 0, -32, 0);
    public static final int R_GRAB_X = pose(22, 76, 66, -6, -2, -38, -110, 0, 52, -2, 62, 0, -30, 0);
    public static final int R_DASH = pose(14, 74, 64, -10, -10, -18, 170, 1, 8, -40, 50, 10, -40, 6);
    public static final int R_BACKSTEP = pose(-12, 76, 100, 6, 20, -22, 30, 1, 8, -40, 12, 8, -46, 0);
    public static final int R_ARC_W = pose(-8, 80, 104, 4, -18, -6, 178, 1, 8, -40, 32, 0, -34, 0);
    public static final int R_ARC_WA = pose(-10, 80, 106, 6, -20, -4, 186, 1, 8, -40, 32, 0, -35, 0);
    public static final int R_ARC_X = pose(10, 80, 74, -6, 44, -6, -4, 0, -10, -30, 46, 0, -28, 0);
    public static final int R_ARC_F = pose(12, 80, 72, -6, 44, -12, -20, 0, -10, -30, 46, 0, -28, 0);
    public static final int R_CROUCH = pose(0, 58, 78, -6, 10, 10, 120, 1, 8, -40, 26, 0, -28, 0);
    public static final int R_AIR = pose(0, 86, 92, 0, 4, 24, 140, 1, 8, -40, 18, 30, -18, 34);
    public static final int R_AIR_A = pose(0, 86, 98, 4, -2, 28, 162, 1, 8, -40, 16, 36, -18, 38);
    public static final int R_FLINCH = pose(-6, 82, 100, 12, 14, -30, 12, 1, 8, -40, 24, 0, -34, 0);
    public static final int R_STAGGER = pose(-10, 76, 106, 16, 6, -36, -22, 1, 8, -40, 18, 0, -38, 0);
    public static final int R_BROKEN = pose(0, 50, 70, -26, 20, -46, -82, 1, 8, -40, 26, 0, -36, 0);
    public static final int R_RISEN = pose(0, 88, 92, -6, 32, 14, 90, 0, -10, -36, 26, 0, -26, 0);
    public static final int R_FALLEN = pose(4, 34, 52, -34, 18, -40, -84, 1, 8, -40, 28, 0, -38, 0);
    // The opening scene: head bowed, then up; the blade drawn, spun once round in one hand
    public static final int R_BOWED = pose(0, 88, 92, -18, 6, -40, -44, 0, 8, -40, 16, 0, -16, 0);
    public static final int R_LOOK = pose(0, 88, 90, 6, 6, -40, -44, 0, 8, -40, 16, 0, -16, 0);
    public static final int R_TWIRL_A = pose(2, 86, 88, -2, 30, 8, 280, 0, 8, -40, 28, 0, -30, 0);
    public static final int R_TWIRL_B = pose(2, 86, 88, -2, 28, 6, 460, 0, 8, -40, 28, 0, -30, 0);
    // The quick draw: crouched with the blade low and back at the hip, then the cut flashing out, then flicked up
    public static final int R_IAI = pose(-6, 72, 82, -10, 4, -36, -160, 0, 20, -10, 34, 0, -34, 0);
    public static final int R_IAI_X = pose(20, 72, 66, -6, 50, -6, -2, 0, -20, -20, 62, 0, -32, 0);
    public static final int R_IAI_F = pose(16, 76, 72, -6, 40, 20, 40, 0, -10, -30, 56, 0, -30, 0);
    // The low thrust: drawn back crouching, then lunging at the legs
    public static final int R_TLOW_W = pose(-14, 62, 96, 0, -18, -24, -6, 1, 8, -40, 32, 0, -38, 0);
    public static final int R_TLOW_WA = pose(-16, 60, 98, 0, -22, -24, -6, 1, 8, -40, 32, 0, -40, 0);
    public static final int R_TLOW_X = pose(24, 58, 62, -8, 46, -24, -8, 1, 8, -40, 66, 0, -34, 0);
    public static final int R_TLOW_F = pose(26, 58, 60, -8, 48, -24, -8, 1, 8, -40, 68, 0, -33, 0);
    // In the air, the blade pointing down at you
    public static final int R_DIVE_T = pose(6, 86, 72, -8, 36, -24, -38, 1, 8, -40, 24, 26, -16, 34);
    // Stormfall: hanging in the air, the blade raised, then straight up as the lightning gathers
    public static final int R_HOVER = pose(0, 86, 96, 6, 0, 26, 100, 1, 8, -40, 14, 30, -16, 36);
    public static final int R_CHARGE = pose(0, 88, 92, 12, 4, 30, 90, 1, 8, -40, 12, 34, -14, 40);

    // ----- timelines: {time, pose, how it gets there} ...
    /** SMOOTH: eases in and out. OUT: fast then settling. LINEAR. IN: slow then fast (a blade speeding into the blow). */
    public static final int SMOOTH = 0, OUT = 1, LINEAR = 2, IN = 3, RAW = 8;

    /** A timeline: times, poses, and how each pose is reached (an ease, plus RAW for a swing the long way round). */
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

    private static final int S = SMOOTH, O = OUT, I = IN, IR = IN | RAW, R = OUT | RAW;

    /** Ren's techniques, by Duel.M_*. (Each blow lands exactly when Duel says it does.) */
    public static final Line[] MOVE = new Line[Duel.MOVES];
    static {
        MOVE[Duel.M_TWIN] = new Line(0, R_STANCE, S, 0.3f, R_BACK, S, 0.46f, R_BACK_A, O, 0.55f, R_FLAT, IR, 0.64f, R_FLAT_F, O,
            0.78f, R_HIGH, S, 0.95f, R_LOW, I, 1.06f, R_LOW_F, O, 1.25f, R_LOW_F, S, 1.55f, R_STANCE, S);
        MOVE[Duel.M_TWIN3] = new Line(0, R_STANCE, S, 0.3f, R_BACK, S, 0.46f, R_BACK_A, O, 0.55f, R_FLAT, IR, 0.64f, R_FLAT_F, O,
            0.78f, R_HIGH, S, 0.95f, R_LOW, I, 1.06f, R_LOW_F, O, 1.17f, R_HIGH_DEEP, S, 1.28f, R_HIGH_DEEP_A, O, 1.35f, R_LOW_H, IR,
            1.46f, R_LOW_H_F, O, 1.6f, R_LOW_H_F, S, 1.95f, R_STANCE, S);
        MOVE[Duel.M_FLURRY] = new Line(0, R_STANCE, S, 0.27f, R_BACK, S, 0.38f, R_BACK_A, O, 0.45f, R_FLAT, IR, 0.53f, R_FLAT_F, O,
            0.64f, R_HIGH, S, 0.72f, R_LOW, I, 0.8f, R_LOW_F, O, 0.9f, R_BACK_A, S, 0.99f, R_FLAT, IR, 1.08f, R_FLAT_F, O,
            1.3f, R_HIGH, S, 1.62f, R_HIGH_DEEP, S, 1.76f, R_HIGH_DEEP_A, O, 1.85f, R_LOW_H, IR, 1.96f, R_LOW_H_F, O,
            2.1f, R_LOW_H_F, S, 2.45f, R_STANCE, S);
        MOVE[Duel.M_RISING] = new Line(0, R_STANCE, S, 0.5f, R_RISE_W, S, 0.72f, R_RISE_W_A, O, 0.82f, R_RISE_E, IR, 0.94f, R_RISE_F, O,
            1.15f, R_RISE_F, S, 1.5f, R_STANCE, S);
        MOVE[Duel.M_OVERHEAD] = new Line(0, R_STANCE, S, 0.5f, R_HIGH, S, 0.95f, R_HIGH_DEEP, S, 1.15f, R_HIGH_DEEP_A, O, 1.25f, R_LOW_H, IR,
            1.37f, R_LOW_H_F, O, 1.6f, R_LOW_H_F, S, 2.0f, R_STANCE, S);
        MOVE[Duel.M_THRUST] = new Line(0, R_STANCE, S, 0.55f, R_THRUST_W, S, 0.8f, R_THRUST_WA, O, 0.92f, R_THRUST_X, I, 1.05f, R_THRUST_F, O,
            1.2f, R_THRUST_F, S, 1.6f, R_STANCE, S);
        MOVE[Duel.M_SWEEP] = new Line(0, R_STANCE, S, 0.6f, R_SWEEP_W, S, 0.8f, R_SWEEP_WA, O, 0.88f, R_SWEEP_E, I, 0.98f, R_SWEEP_F, O,
            1.15f, R_SWEEP_F, S, 1.5f, R_STANCE, S);
        MOVE[Duel.M_DASH] = new Line(0, R_STANCE, S, 0.3f, R_DASH, S, 0.5f, R_BACK_A, S, 0.6f, R_FLAT, IR, 0.7f, R_FLAT_F, O,
            0.9f, R_FLAT_F, S, 1.3f, R_STANCE, S);
        MOVE[Duel.M_COUNTER] = new Line(0, R_GUARD, S, 0.2f, R_BACK, S, 0.28f, R_BACK_A, O, 0.34f, R_FLAT, IR, 0.44f, R_FLAT_F, O,
            0.6f, R_FLAT_F, S, 0.85f, R_STANCE, S);
        MOVE[Duel.M_BACKSTEP] = new Line(0, R_STANCE, S, 0.25f, R_BACKSTEP, S, 0.5f, R_BACKSTEP, S, 0.7f, R_STANCE, S);
        MOVE[Duel.M_GALE] = new Line(0, R_STANCE, S, 0.24f, R_BACK, S, 0.32f, R_BACK_A, O, 0.38f, R_FLAT, IR, 0.44f, R_FLAT_F, O,
            0.52f, R_HIGH, S, 0.58f, R_LOW, I, 0.64f, R_LOW_F, O, 0.72f, R_BACK_A, S, 0.78f, R_FLAT, IR, 0.86f, R_FLAT_F, O,
            1.06f, R_RISE_W_A, S, 1.2f, R_RISE_E, IR, 1.3f, R_HIGH_DEEP, S, 1.36f, R_HIGH_DEEP_A, O, 1.42f, R_LOW_H, IR,
            1.52f, R_LOW_H_F, O, 1.7f, R_LOW_H_F, S, 2.3f, R_STANCE, S);
        MOVE[Duel.M_ARC] = new Line(0, R_STANCE, S, 0.4f, R_ARC_W, S, 0.52f, R_ARC_WA, O, 0.6f, R_ARC_X, IR, 0.7f, R_ARC_F, O,
            0.9f, R_ARC_F, S, 1.25f, R_STANCE, S);
        MOVE[Duel.M_MOON] = new Line(0, R_STANCE, S, 0.42f, R_CROUCH, S, 0.6f, R_AIR, O, 0.95f, R_AIR_A, S, 1.15f, R_LOW_H, IR,
            1.26f, R_LOW_H_F, O, 1.5f, R_LOW_H_F, S, 2.1f, R_STANCE, S);
        MOVE[Duel.M_FEINT] = new Line(0, R_STANCE, S, 0.5f, R_THRUST_W, S, 0.7f, R_THRUST_WA, O, 0.84f, R_SWEEP_W, S, 0.94f, R_SWEEP_WA, O,
            1.0f, R_SWEEP_E, I, 1.1f, R_SWEEP_F, O, 1.3f, R_SWEEP_F, S, 1.7f, R_STANCE, S);
        MOVE[Duel.M_GRAB] = new Line(0, R_STANCE, S, 0.5f, R_GRAB_W, S, 0.85f, R_GRAB_X, I, 1.15f, R_GRAB_X, S, 1.6f, R_STANCE, S);
    }

    public static final Line R_INTRO = new Line(0, R_REST, S, 0.9f, R_REST, S, 1.2f, R_DRAW, O, 1.5f, R_STANCE, S);
    /** The opening scene (by its own clock): bowed, she looks up, draws, spins the blade once and takes her stance. */
    public static final Line R_INTRO_SCENE = new Line(0, R_BOWED, S, 5.0f, R_BOWED, S, 5.35f, R_LOOK, O, 5.6f, R_DRAW, O,
        5.85f, R_TWIRL_A, LINEAR | RAW, 6.1f, R_TWIRL_B, LINEAR | RAW, 6.55f, R_STANCE, O);
    /** The Wanderer in the opening scene: walks in, looks up, then (facing her) raises his sword. */
    public static final Line P_INTRO = new Line(0, WANDER, S, 3.3f, WANDER, S, 3.75f, WANDER_LOOK, O, 4.6f, WANDER_LOOK, S,
        7.3f, WANDER, S, 7.6f, RISE, O, 8.05f, STANCE, S);
    public static final Line R_PHASE = new Line(0, R_BROKEN, S, 0.9f, R_BROKEN, S, 1.3f, R_RISEN, S, 2.1f, R_RISEN, S, 2.8f, R_STANCE, S);
    public static final Line R_DEAD = new Line(0, R_BROKEN, S, 0.9f, R_BROKEN, S, 1.8f, R_FALLEN, S);
    public static final Line R_WATCHING = new Line(0, R_STANCE, S, 0.8f, R_WATCH, S);
    public static final Line R_FLINCHING = new Line(0, R_FLINCH, O, 0.12f, R_FLINCH, S, 0.28f, R_STANCE, S);
    public static final Line R_STAGGERING = new Line(0, R_STAGGER, O, 0.6f, R_STAGGER, S, 1.0f, R_STANCE, S);

    // The Wanderer's moves (each blow lands at Duel.ATK_IMPACT)
    public static final Line[] ATTACK = {
        new Line(0, STANCE, S, 0.13f, A1_ANT, S, 0.19f, A1_LOAD, O, 0.25f, A1_HIT, IR, 0.33f, A1_FOL, O, 0.45f, A1_SET, S, 0.6f, STANCE, S),
        new Line(0, A1_SET, S, 0.13f, A2_ANT, S, 0.19f, A2_LOAD, O, 0.25f, A2_HIT, I, 0.33f, A2_FOL, O, 0.45f, A2_SET, S, 0.6f, STANCE, S),
        new Line(0, A2_SET, S, 0.16f, A3_ANT, S, 0.27f, A3_LOAD, O, 0.34f, A3_HIT, IR, 0.44f, A3_FOL, O, 0.62f, A3_SET, S, 0.8f, STANCE, S),
    };
    public static final Line P_DEFLECTING = new Line(0, DEFLECT, O, 0.04f, DEFLECT, S, 0.13f, DEFLECT_REC, O, 0.3f, GUARD, S);
    public static final Line P_BLOCKING = new Line(0, BLOCK_HIT, O, 0.05f, BLOCK_HIT, S, 0.22f, BLOCK_HOLD, S);
    public static final Line P_HURTING = new Line(0, HIT_SNAP, O, 0.05f, HIT_SNAP, S, 0.22f, HIT_STAG, S, 0.45f, STANCE, S);
    public static final Line P_RECOILING = new Line(0, RECOIL_SNAP, O, 0.06f, RECOIL_SNAP, S, 0.22f, RECOIL, S);
    public static final Line P_DODGE_BACK = new Line(0, DODGE_B_IN, O, 0.06f, DODGE_B_IN, S, 0.15f, DODGE_B, S, 0.3f, DODGE_B, S, 0.42f, DODGE_B_OUT, S);
    public static final Line P_DODGE_FWD = new Line(0, DODGE_F_IN, O, 0.06f, DODGE_F_IN, S, 0.15f, DODGE_F, S, 0.3f, DODGE_F, S, 0.42f, DODGE_F_OUT, S);
    public static final Line P_BREAKING = new Line(0, HIT_SNAP, O, 0.1f, HIT_SNAP, S, 0.4f, BROKEN, S);
    public static final Line P_FINISHING = new Line(0, STANCE, S, 0.22f, FIN_STEP, S, 0.4f, FIN_WIND, S, 0.5f, FIN_LOAD, O, 0.55f, FIN_HIT, IR,
        0.68f, FIN_STRIKE, O, 1.0f, FIN_STRIKE, S, 1.12f, FIN_FLICK, O, 1.4f, FIN_END, S);
    public static final Line P_DYING = new Line(0, HIT_SNAP, O, 0.15f, HIT_STAG, S, 0.5f, KNEEL, S, 1.3f, DEAD, S);
    public static final Line P_FALLING = new Line(0, HIT_SNAP, O, 0.12f, HIT_STAG, S, 0.45f, KNEEL_DROP, S, 0.75f, KNEEL_PROP, O);
    public static final Line P_GIVING_UP = new Line(0, KNEEL_PROP, S, 0.5f, KNEEL_SLUMP, S, 1.3f, DEAD, S);
    public static final Line P_REVIVING = new Line(0, KNEEL_PROP, S, 0.35f, KNEEL_PROP, S, 0.7f, KNEEL_RISE, S, 1.1f, RISE, O,
        1.4f, RISE_FLOURISH, S, 1.7f, STANCE, S);
    public static final Line P_THROWN = new Line(0, HIT_SNAP, O, 0.5f, DOWN, S, 1.2f, DOWN, S, 1.5f, STANCE, S);
    public static final Line P_COUNTERING = new Line(0, STEP, O, 0.1f, STEP, S, 0.16f, STOMP, I, 0.36f, STOMP, S, 0.6f, STANCE, S);
    public static final Line P_WINNING = new Line(0, STANCE, S, 1.0f, WIN, S);
    public static final Line P_HEALING = new Line(0, STANCE, S, 0.22f, HEAL_LIFT, S, 0.42f, HEAL, S, 0.6f, HEAL_DRINK, S, 0.78f, HEAL, S,
        0.92f, HEAL_DONE, S, 1.1f, STANCE, S);
    public static final Line P_AIRSTRIKE = new Line(0, AIR_UP, S, 0.06f, AIRATK_W, O, 0.12f, AIRATK_C, IR, 0.22f, AIRATK_F, O);

    /** The pose at time [t] along [line], into [out]. */
    public static void eval(Line line, float t, float[] out) {
        int n = line.t.length;
        if (t <= line.t[0]) { copy(POSE[line.pose[0]], out); return; }
        if (t >= line.t[n - 1]) { copy(POSE[line.pose[n - 1]], out); return; }
        int i = 1;
        while (i < n - 1 && t > line.t[i]) i++;
        float span = line.t[i] - line.t[i - 1];
        float k = span <= 0 ? 1 : (t - line.t[i - 1]) / span;
        blend(POSE[line.pose[i - 1]], POSE[line.pose[i]], ease(line.ease[i], k), (line.ease[i] & RAW) != 0, k, out);
    }

    public static float ease(int e, float k) {
        switch (e & 3) {
            case OUT: return 1 - (1 - k) * (1 - k) * (1 - k);
            case LINEAR: return k;
            case IN: return k * k * (0.35f + 0.65f * k);
            default: return k * k * (3 - 2 * k);
        }
    }

    /** Between two poses (state changes): angles the short way round, hands in an arc, a moving foot lifted. */
    public static void blend(float[] a, float[] b, float k, boolean raw, float[] out) { blend(a, b, k, raw, k, out); }

    /**
     * Between two poses at [k] (eased); [lin] is how far along in time (for the lift of a stepping foot). Angles go
     * the short way round unless [raw] (the long swings). The sword hand travels in an arc round the shoulder when
     * it starts and ends well away from it.
     */
    public static void blend(float[] a, float[] b, float k, boolean raw, float lin, float[] out) {
        for (int j = 0; j < Rig.N; j++) {
            float va = a[j], vb = b[j];
            if (!raw && (j == Rig.TORSO || j == Rig.HEAD || j == Rig.SWORD)) {
                float d = vb - va;
                while (d > 180) d -= 360;
                while (d < -180) d += 360;
                out[j] = va + d * k;
            } else out[j] = va + (vb - va) * k;
        }
        // The hand: an arc round the shoulder (blended with the straight line when either end is near the shoulder)
        float ax = a[Rig.HAND_X], ay = a[Rig.HAND_Y], bx = b[Rig.HAND_X], by = b[Rig.HAND_Y];
        float ra = (float) Math.hypot(ax, ay), rb = (float) Math.hypot(bx, by);
        float w = Math.max(0, Math.min(1, (Math.min(ra, rb) - 14) / 14));
        if (w > 0) {
            double ta = Math.atan2(ay, ax), tb = Math.atan2(by, bx);
            double d = tb - ta;
            while (d > Math.PI) d -= 2 * Math.PI;
            while (d < -Math.PI) d += 2 * Math.PI;
            if (Math.abs(d) > 0.35) {
                double th = ta + d * k;
                float rr = ra + (rb - ra) * k;
                float px = (float) Math.cos(th) * rr, py = (float) Math.sin(th) * rr;
                out[Rig.HAND_X] += (px - out[Rig.HAND_X]) * w;
                out[Rig.HAND_Y] += (py - out[Rig.HAND_Y]) * w;
            }
        }
        // A foot that moves along the ground is lifted on the way
        lift(a, b, Rig.FF_X, Rig.FF_Y, lin, out);
        lift(a, b, Rig.FB_X, Rig.FB_Y, lin, out);
    }

    private static void lift(float[] a, float[] b, int ix, int iy, float lin, float[] out) {
        float dx = Math.abs(b[ix] - a[ix]);
        if (dx < 7 || a[iy] > 3 || b[iy] > 3) return;
        out[iy] += (float) Math.sin(Math.PI * Math.max(0, Math.min(1, lin))) * Math.min(15, dx * 0.4f);
    }

    public static void copy(float[] a, float[] out) { System.arraycopy(a, 0, out, 0, Rig.N); }

    /** The pose by itself. */
    public static float[] get(int pose) { return POSE[pose]; }
}
