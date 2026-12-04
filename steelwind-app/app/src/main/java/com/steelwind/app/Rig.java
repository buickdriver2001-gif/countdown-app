package com.steelwind.app;

/**
 * A fighter's body: from a pose (a handful of numbers) to where every joint is, with knees and elbows worked out
 * so the feet stay on the ground and the hands on the sword. Everything is worked out facing right, then turned
 * round for a fighter facing left. Up is +y.
 */
public final class Rig {
    // A pose: hip position (from the point between the feet), lean of the body, tilt of the head, the sword hand
    // (from the shoulder), the sword's angle, how much the other hand holds the hilt (1) or is free (0) and where,
    // and the two feet. Angles in degrees: 0 points forward, 90 straight up. Sword angles aren't wrapped round, so a
    // swing from 175 to -5 goes over the top, and from -150 to 70 comes up from below.
    public static final int HIP_X = 0, HIP_Y = 1, TORSO = 2, HEAD = 3, HAND_X = 4, HAND_Y = 5, SWORD = 6, TWO = 7,
        FREE_X = 8, FREE_Y = 9, FF_X = 10, FF_Y = 11, FB_X = 12, FB_Y = 13, N = 14;

    public static final float TORSO_LEN = 54, UPPER = 30, FORE = 28, THIGH = 46, SHIN = 46, HEAD_R = 11;

    // Where everything is (world units)
    public float hipX, hipY, chestX, chestY, headX, headY, shoulderX, shoulderY;
    public float elbowX, elbowY, handX, handY, elbow2X, elbow2Y, hand2X, hand2Y;
    public float kneeFX, kneeFY, footFX, footFY, kneeBX, kneeBY, footBX, footBY;
    public float swordA, hiltX, hiltY, tipX, tipY;
    public float torsoA, face;
    /** How big this fighter is (Ren is a little taller) and how long the sword is. */
    public float size = 1, swordLen = 104;

    private final float[] ik = new float[2];

    /** Places the body for [pose] at ground position [x] (and [y] off the ground), facing [face] (1 right, -1 left). */
    public void set(float[] pose, float x, float y, float face) {
        this.face = face;
        float s = size;
        float hx = pose[HIP_X] * s, hy = pose[HIP_Y] * s + y;
        torsoA = pose[TORSO];
        double ta = Math.toRadians(torsoA);
        float cx = hx + (float) Math.cos(ta) * TORSO_LEN * s, cy = hy + (float) Math.sin(ta) * TORSO_LEN * s;
        double ha = Math.toRadians(torsoA + pose[HEAD]);
        float headX0 = cx + (float) Math.cos(ha) * (HEAD_R + 5) * s, headY0 = cy + (float) Math.sin(ha) * (HEAD_R + 5) * s;
        float shX = hx + (float) Math.cos(ta) * (TORSO_LEN - 6) * s, shY = hy + (float) Math.sin(ta) * (TORSO_LEN - 6) * s;

        // Sword hand, reach limited to the arm's length; the elbow bends down and out
        float hdx = pose[HAND_X] * s, hdy = pose[HAND_Y] * s;
        float reach = (UPPER + FORE) * s * 0.985f;
        float hl = (float) Math.hypot(hdx, hdy);
        if (hl > reach) { hdx *= reach / hl; hdy *= reach / hl; }
        float h1x = shX + hdx, h1y = shY + hdy;
        limb(shX, shY, h1x, h1y, UPPER * s, FORE * s, -1);
        float e1x = ik[0], e1y = ik[1];

        // The sword: the hilt runs back from the hand, the blade forward
        swordA = pose[SWORD];
        double sa = Math.toRadians(swordA);
        float dx = (float) Math.cos(sa), dy = (float) Math.sin(sa);
        float hiltX0 = h1x - dx * 18 * s, hiltY0 = h1y - dy * 18 * s;
        float tipX0 = h1x + dx * swordLen * s, tipY0 = h1y + dy * swordLen * s;

        // The other hand: on the hilt (two-handed) or free
        float two = pose[TWO];
        float gx = h1x - dx * 13 * s, gy = h1y - dy * 13 * s;
        float fx = shX + pose[FREE_X] * s, fy = shY + pose[FREE_Y] * s;
        float h2x = fx + (gx - fx) * two, h2y = fy + (gy - fy) * two;
        float d2x = h2x - shX, d2y = h2y - shY, d2 = (float) Math.hypot(d2x, d2y);
        if (d2 > reach) { h2x = shX + d2x * reach / d2; h2y = shY + d2y * reach / d2; }
        limb(shX, shY, h2x, h2y, UPPER * s, FORE * s, -1);
        float e2x = ik[0], e2y = ik[1];

        // Legs: knees bend forward
        float ffx = pose[FF_X] * s, ffy = pose[FF_Y] * s + y, fbx = pose[FB_X] * s, fby = pose[FB_Y] * s + y;
        clampFoot(hx, hy, ffx, ffy, (THIGH + SHIN) * s * 0.995f);
        ffx = fc[0]; ffy = fc[1];
        limb(hx, hy, ffx, ffy, THIGH * s, SHIN * s, 1);
        float k1x = ik[0], k1y = ik[1];
        clampFoot(hx, hy, fbx, fby, (THIGH + SHIN) * s * 0.995f);
        fbx = fc[0]; fby = fc[1];
        limb(hx, hy, fbx, fby, THIGH * s, SHIN * s, 1);
        float k2x = ik[0], k2y = ik[1];

        // Facing left: everything mirrored about the fighter's position
        hipX = x + face * hx; hipY = hy;
        chestX = x + face * cx; chestY = cy;
        headX = x + face * headX0; headY = headY0;
        shoulderX = x + face * shX; shoulderY = shY;
        elbowX = x + face * e1x; elbowY = e1y;
        handX = x + face * h1x; handY = h1y;
        elbow2X = x + face * e2x; elbow2Y = e2y;
        hand2X = x + face * h2x; hand2Y = h2y;
        kneeFX = x + face * k1x; kneeFY = k1y;
        footFX = x + face * ffx; footFY = ffy;
        kneeBX = x + face * k2x; kneeBY = k2y;
        footBX = x + face * fbx; footBY = fby;
        hiltX = x + face * hiltX0; hiltY = hiltY0;
        tipX = x + face * tipX0; tipY = tipY0;
    }

    private final float[] fc = new float[2];

    /** A foot no further from the hip than the leg reaches (into fc). */
    private void clampFoot(float hx, float hy, float fx, float fy, float max) {
        float dx = fx - hx, dy = fy - hy, l = (float) Math.hypot(dx, dy);
        if (l > max) { fx = hx + dx * max / l; fy = hy + dy * max / l; }
        fc[0] = fx; fc[1] = fy;
    }

    /**
     * Two-bone reach from (ax, ay) to (bx, by): the middle joint (knee or elbow) into ik[]. [bend] 1: the joint
     * goes forward (+x side of the line), -1: backward/down.
     */
    private void limb(float ax, float ay, float bx, float by, float l1, float l2, int bend) {
        float dx = bx - ax, dy = by - ay;
        float d = (float) Math.hypot(dx, dy);
        d = Math.max(1e-3f, Math.min(d, l1 + l2 - 1e-3f));
        float a = (l1 * l1 - l2 * l2 + d * d) / (2 * d);
        float h = (float) Math.sqrt(Math.max(0, l1 * l1 - a * a));
        float ux = dx / d, uy = dy / d;
        float mx = ax + ux * a, my = ay + uy * a;
        // Perpendicular: (-uy, ux) is to the left of the direction of travel
        float px = -uy, py = ux;
        // Knees: forward (+x); elbows: down and out (toward -y)
        float side = bend > 0 ? (px > 0 ? 1 : -1) : (py < 0 ? 1 : -1);
        if (bend > 0 && Math.abs(px) < 1e-4f) side = 1;
        ik[0] = mx + px * h * side;
        ik[1] = my + py * h * side;
    }

    /** Takes every joint's place from [o] (a snapshot, for afterimages). */
    public void copyFrom(Rig o) {
        hipX = o.hipX; hipY = o.hipY; chestX = o.chestX; chestY = o.chestY; headX = o.headX; headY = o.headY;
        shoulderX = o.shoulderX; shoulderY = o.shoulderY; elbowX = o.elbowX; elbowY = o.elbowY; handX = o.handX; handY = o.handY;
        elbow2X = o.elbow2X; elbow2Y = o.elbow2Y; hand2X = o.hand2X; hand2Y = o.hand2Y;
        kneeFX = o.kneeFX; kneeFY = o.kneeFY; footFX = o.footFX; footFY = o.footFY; kneeBX = o.kneeBX; kneeBY = o.kneeBY;
        footBX = o.footBX; footBY = o.footBY; swordA = o.swordA; hiltX = o.hiltX; hiltY = o.hiltY; tipX = o.tipX; tipY = o.tipY;
        torsoA = o.torsoA; face = o.face; size = o.size; swordLen = o.swordLen;
    }

    /** Blends two poses into [out]: [k] 0 = a, 1 = b. */
    public static void mix(float[] a, float[] b, float k, float[] out) {
        for (int i = 0; i < N; i++) out[i] = a[i] + (b[i] - a[i]) * k;
    }
}
