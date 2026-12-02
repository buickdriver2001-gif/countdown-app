package com.steelwind.app;

/**
 * Where the on-screen controls are (the screen is sideways): a stick on the left for walking (it appears where your
 * thumb lands), and on the right GUARD and ATTACK (the big two), DODGE and JUMP. HEAL sits above the stick, and
 * PAUSE in the top right corner. Shared by the drawing and the touch handling, so they always agree.
 */
public final class Controls {
    public static final int ATTACK = 0, GUARD = 1, DODGE = 2, JUMP = 3, HEAL = 4, COUNT = 5;
    public static final String[] LABEL = {"ATTACK", "GUARD", "DODGE", "JUMP", "HEAL"};

    public float w, h, d;
    public final float[] x = new float[COUNT], y = new float[COUNT], r = new float[COUNT];
    public final boolean[] down = new boolean[COUNT];
    /** When each was last pressed (for the little press animation). */
    public final float[] pressT = new float[COUNT];
    public float pauseX, pauseY, pauseR;

    // The stick: its resting place, and while a thumb is on it, where it started and where the thumb is
    public float stickX, stickY, stickR;
    public boolean stickOn;
    public float stickBaseX, stickBaseY, stickKnobX, stickKnobY;

    public void layout(float w, float h, float d) {
        this.w = w; this.h = h; this.d = d;
        set(GUARD, w - 80 * d, h - 78 * d, 46 * d);
        set(ATTACK, w - 186 * d, h - 60 * d, 40 * d);
        set(DODGE, w - 64 * d, h - 186 * d, 32 * d);
        set(JUMP, w - 162 * d, h - 160 * d, 30 * d);
        set(HEAL, 52 * d, h - 196 * d, 25 * d);
        pauseX = w - 32 * d;
        pauseY = 30 * d;
        pauseR = 19 * d;
        stickX = 112 * d;
        stickY = h - 92 * d;
        stickR = 52 * d;
    }

    private void set(int i, float cx, float cy, float rad) { x[i] = cx; y[i] = cy; r[i] = rad; }

    /** The button under ([px], [py]), or -1. A little more generous than drawn, and the nearest wins. */
    public int hit(float px, float py) {
        int best = -1;
        float bestD = Float.MAX_VALUE;
        for (int i = 0; i < COUNT; i++) {
            float dx = px - x[i], dy = py - y[i];
            float dist = (float) Math.sqrt(dx * dx + dy * dy);
            if (dist < r[i] * 1.22f && dist / r[i] < bestD) { bestD = dist / r[i]; best = i; }
        }
        return best;
    }

    public boolean onPause(float px, float py) {
        float dx = px - pauseX, dy = py - pauseY;
        return dx * dx + dy * dy < (pauseR * 1.6f) * (pauseR * 1.6f);
    }

    /** Whether a touch at ([px], [py]) belongs to the stick (the lower left of the screen, away from HEAL). */
    public boolean inStickZone(float px, float py) {
        return px < w * 0.42f && py > h * 0.3f && hit(px, py) != HEAL;
    }

    /** The stick's push left (-1) to right (1). */
    public float stickValue() {
        if (!stickOn) return 0;
        float v = (stickKnobX - stickBaseX) / (stickR * 0.75f);
        if (Math.abs(v) < 0.18f) return 0;
        return Math.max(-1, Math.min(1, v));
    }
}
