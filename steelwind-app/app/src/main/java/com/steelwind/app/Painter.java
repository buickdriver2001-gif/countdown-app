package com.steelwind.app;

import java.util.Random;

/**
 * Draws Steelwind: a mountain pass at dusk, the two fighters as dark figures lit at the edges by the low sun, their
 * blades, sparks and ink, and the bars and buttons over it all. Keeps what only the picture needs (the camera,
 * flowing cloth and hair, blade trails, drifting petals) and nothing the game depends on.
 */
public final class Painter {
    // Colours
    private static final int SKY_TOP = 0xFF1B1830, SKY_MID = 0xFF6B4A6E, SKY_LOW = 0xFFE59A6A, SUN = 0xFFFFE6C4;
    private static final int[] HILLS = {0xFF9A7E92, 0xFF68506A, 0xFF3A2C44};
    private static final int GROUND = 0xFF241C2A, GROUND_LOW = 0xFF120D16, EDGE = 0xFF8E6E78;
    private static final int RIM = 0xFFF3B47E;
    private static final int P_BODY = 0xFF1A1C26, P_DARK = 0xFF12131B, P_CLOTH = 0xFF2C3346, P_SCARF = 0xFFD6E0E6, HAT = 0xFF3B3328;
    private static final int B_BODY = 0xFF24141A, B_DARK = 0xFF180C11, B_HAKAMA = 0xFF5A1622, B_SASH = 0xFFEDE4DA, HAIR = 0xFF120A0E;
    private static final int BLADE = 0xFFDCE3EA, HILT = 0xFF2A2026, GUARD_C = 0xFF9C8550;

    private final Rig pr = new Rig(), br = new Rig();
    private final float[] pPose = new float[Rig.N], bPose = new float[Rig.N], pFrom = new float[Rig.N], bFrom = new float[Rig.N],
        pWant = new float[Rig.N], bWant = new float[Rig.N];
    private int pKey = -1, bKey = -1;
    private float pBlend = 1, bBlend = 1, pWalk, bWalk;
    private boolean started;

    private float camX, camW, t;
    private float sc, groundY, W, H, dp;

    // Cloth and hair (a few linked points that swing), and blade trails
    private static final int CH = 9;
    private final float[] scarfX = new float[CH], scarfY = new float[CH], scarfPX = new float[CH], scarfPY = new float[CH];
    private final float[] hairX = new float[CH], hairY = new float[CH], hairPX = new float[CH], hairPY = new float[CH];
    private static final int TR = 7;
    private final float[] ptTip = new float[TR * 2], ptMid = new float[TR * 2], ptAge = new float[TR];
    private final float[] btTip = new float[TR * 2], btMid = new float[TR * 2], btAge = new float[TR];

    // Petals drifting on the wind (world units)
    private static final int PETALS = 46;
    private final float[] petX = new float[PETALS], petY = new float[PETALS], petV = new float[PETALS], petPh = new float[PETALS];

    // Ridge lines of three ranges of mountains
    private static final int RIDGE = 90;
    private final float[][] ridge = new float[3][RIDGE];
    private final float[] poly = new float[256];
    private final Random rnd = new Random(3);

    /** Draws the hints under the danger warning (what to do). */
    public boolean hints = true;
    /** Screen shake and flashes. */
    public boolean effects = true;
    /** The bars and buttons (off behind the title screen). */
    public boolean showHud = true;
    /** Moves the view sideways (a fraction of its width; the title screen keeps the fighters clear of its buttons). */
    public float camShift = 0;
    /** Leaves out the petals, mist, wind and the sun's wide glow (for a phone that can't keep up). */
    public boolean lowQuality;

    // The mountains, built once for the screen's size and only moved after that
    private Gfx shapesFor;
    private float shapesW, shapesH, shapesDp;
    private final int[] mShape = new int[3];
    private final float[] mSpan = new float[3];
    /** Training titles and what to do in each. */
    public static final String[] LESSON_TITLE = {"Deflect", "Jump the sweep", "Step into the thrust", "Dodge the grab", "Break and finish"};
    public static final String[] LESSON_TEXT = {
        "Tap GUARD just as her blade lands. Holding guard only blocks, and blocking wears down your posture.",
        "A red warning, then a low sweep: JUMP over it. Then tap ATTACK in the air to stamp down on her.",
        "A red warning, then a thrust: DODGE toward her (push the stick at her) just before it lands.",
        "A red warning, then she reaches for you: DODGE away, or jump.",
        "Her posture is nearly broken. Deflect to break it, then ATTACK for the finishing strike.",
    };

    public Painter() {
        Random r = new Random(11);
        for (int l = 0; l < 3; l++) {
            double a1 = r.nextDouble() * 6, a2 = r.nextDouble() * 6, a3 = r.nextDouble() * 6;
            for (int i = 0; i < RIDGE; i++) {
                double x = i / (double) (RIDGE - 1);
                double h = 0.55 + 0.25 * Math.sin(x * (5 + l * 2) + a1) + 0.15 * Math.sin(x * (13 + l * 3) + a2) + 0.07 * Math.sin(x * (31 + l * 5) + a3);
                // A few sharp peaks
                h += 0.18 * Math.max(0, Math.sin(x * (9 + l) + a3 * 2)) * Math.max(0, Math.sin(x * 17 + a1));
                ridge[l][i] = (float) h;
            }
        }
        for (int i = 0; i < PETALS; i++) {
            petX[i] = r.nextFloat() * 1600 - 50;
            petY[i] = 20 + r.nextFloat() * 380;
            petV[i] = 0.6f + r.nextFloat() * 0.8f;
            petPh[i] = r.nextFloat() * 6.28f;
        }
    }

    // ------------------------------------------------------------------ the frame

    /** Draws everything; [dt] is real time since the last frame (0 while paused). */
    public void draw(Gfx g, Duel d, Controls c, float dt, float density) {
        W = g.width();
        H = g.height();
        dp = density;
        t += dt;
        camera(d, dt);
        poses(d, dt);
        pr.size = 1f;
        pr.swordLen = 100;
        br.size = 1.1f;
        br.swordLen = 124;
        pr.set(pPose, d.p.x, d.p.y, d.p.face);
        br.set(bPose, d.b.x, d.b.y, d.b.face);
        cloth(d, dt);
        trail(pr, ptTip, ptMid, ptAge, dt);
        trail(br, btTip, btMid, btAge, dt);

        // Shake (in pixels)
        float shake = effects ? d.shake * 7 * dp : 0;
        float ox = shake > 0 ? (rnd.nextFloat() - 0.5f) * 2 * shake : 0, oy = shake > 0 ? (rnd.nextFloat() - 0.5f) * 2 * shake : 0;

        sky(g);
        mountains(g, ox);
        petals(g, d, dt, true);
        ground(g, ox, oy);
        fighterShadow(g, br, ox, oy);
        fighterShadow(g, pr, ox, oy);
        if (d.phase == 2 && d.b.state != Duel.B_DEAD && !lowQuality) aura(g, d, ox, oy);
        drawBoss(g, d, ox, oy);
        drawPlayer(g, d, ox, oy);
        // Blades and sword arms over both bodies, so the blows (and where they meet) are always in sight
        drawTrail(g, btTip, btMid, btAge, 0x00FFE0C0, ox, oy);
        arm(g, br, d.b.hurt > 0 ? 0xFF6A2A32 : B_BODY, 11.5f, 10, ox, oy, true);
        drawTrail(g, ptTip, ptMid, ptAge, 0x00E8F4FF, ox, oy);
        arm(g, pr, d.p.hurt > 0 ? 0xFF4A1F28 : P_BODY, 11, 9.5f, ox, oy, false);
        brokenMark(g, d, ox, oy);
        effects(g, d, ox, oy);
        petals(g, d, 0, false);
        glint(g, d, ox, oy);
        danger(g, d, ox, oy);
        if (d.flash > 0 && effects) {
            g.color(argb((int) (Math.min(1f, d.flash) * 110), 255, 250, 240));
            g.fillRect(0, 0, W, H);
        }
        if (showHud) {
            hud(g, d, c);
            banners(g, d);
        }
    }

    // ------------------------------------------------------------------ camera and poses

    private void camera(Duel d, float dt) {
        float mid = (d.p.x + d.b.x) / 2 + camShift * camW;
        float want = Math.max(900, Math.min(1250, Math.abs(d.p.x - d.b.x) + 600));
        // (Sideways screens are wide; a tall one would see less across)
        if (!started) { camX = mid; camW = want; started = true; }
        float k = Math.min(1, dt * 3f);
        camX += (mid - camX) * k;
        camW += (want - camW) * Math.min(1, dt * 1.5f);
        float half = camW / 2;
        camX = Math.max(Duel.LEFT - 120 + half, Math.min(Duel.RIGHT + 120 - half, camX));
        sc = W / camW;
        groundY = H * 0.8f;
        // A short screen: zoom so the fighters (and a little sky over them) still fit
        float tallest = 250 * sc;
        if (tallest > groundY * 0.95f) sc = groundY * 0.95f / 250;
    }

    private float sx(float x) { return W / 2 + (x - camX) * sc; }

    private float sy(float y) { return groundY - y * sc; }

    private void poses(Duel d, float dt) {
        // The Wanderer
        int key;
        Anim.Line line = null;
        float lt = 0;
        int fixed = -1;
        Duel.Fighter p = d.p;
        switch (p.state) {
            case Duel.P_GUARD: fixed = Anim.GUARD; key = 1; break;
            case Duel.P_STUN: fixed = d.lastWasDeflect ? Anim.DEFLECT : Anim.BLOCKED; key = 2; break;
            case Duel.P_ATTACK: line = Anim.ATTACK[Math.max(0, Math.min(2, d.combo))]; lt = p.stateT; key = 10 + d.combo; break;
            case Duel.P_HIT: fixed = Anim.HIT; key = 3; break;
            case Duel.P_DODGE: fixed = d.dodgeDir == p.face ? Anim.DODGE_F : Anim.DODGE_B; key = 4; break;
            case Duel.P_AIR: fixed = Anim.AIR; key = 5; break;
            case Duel.P_AIRATK: line = Anim.P_AIRSTRIKE; lt = p.stateT; key = 6; break;
            case Duel.P_HEAL: line = Anim.P_HEALING; lt = p.stateT; key = 7; break;
            case Duel.P_BROKEN: fixed = Anim.BROKEN; key = 8; break;
            case Duel.P_COUNTER: line = Anim.P_COUNTERING; lt = p.stateT; key = 9; break;
            case Duel.P_FINISH: line = Anim.P_FINISHING; lt = p.stateT; key = 13; break;
            case Duel.P_DEAD: line = Anim.P_DYING; lt = p.stateT; key = 14; break;
            case Duel.P_THROWN: line = Anim.P_THROWN; lt = p.stateT; key = 15; break;
            case Duel.P_RECOIL: fixed = Anim.RECOIL; key = 16; break;
            case Duel.P_WIN: line = Anim.P_WINNING; lt = p.stateT; key = 17; break;
            default: fixed = Anim.STANCE; key = 0;
        }
        if (line != null) Anim.eval(line, lt, pWant); else Anim.copy(Anim.get(fixed), pWant);
        if (key == 0 || key == 1) pWalk = walk(pWant, p.walk, p.face, pWalk, dt);
        if (key != pKey) { System.arraycopy(pPose, 0, pFrom, 0, Rig.N); pBlend = pKey < 0 ? 1 : 0; pKey = key; }
        pBlend = Math.min(1, pBlend + dt / (key >= 10 && key <= 12 ? 0.05f : 0.09f));
        Anim.blend(pFrom, pWant, smooth(pBlend), false, pPose);

        // Ren
        Duel.Fighter b = d.b;
        line = null;
        fixed = -1;
        lt = b.stateT;
        switch (b.state) {
            case Duel.B_INTRO: line = Anim.R_INTRO; key = 100; break;
            case Duel.B_ATTACK: line = d.move >= 0 ? Anim.MOVE[d.move] : null; lt = d.moveT; key = 200 + d.moveSerial % 1000; if (line == null) fixed = Anim.R_STANCE; break;
            case Duel.B_GUARD: fixed = Anim.R_GUARD; key = 101; break;
            case Duel.B_FLINCH: line = Anim.R_FLINCHING; key = 102; break;
            case Duel.B_STAGGER: line = Anim.R_STAGGERING; key = 103; break;
            case Duel.B_BROKEN: fixed = Anim.R_BROKEN; key = 104; break;
            case Duel.B_PHASE: line = Anim.R_PHASE; key = 105; break;
            case Duel.B_DEAD: line = Anim.R_DEAD; key = 106; break;
            case Duel.B_WATCH: line = Anim.R_WATCHING; key = 107; break;
            default: fixed = Anim.R_STANCE; key = 108;
        }
        if (line != null) Anim.eval(line, lt, bWant); else Anim.copy(Anim.get(fixed), bWant);
        if (key == 108) bWalk = walk(bWant, b.walk, b.face, bWalk, dt);
        if (key != bKey) { System.arraycopy(bPose, 0, bFrom, 0, Rig.N); bBlend = bKey < 0 ? 1 : 0; bKey = key; }
        bBlend = Math.min(1, bBlend + dt / 0.1f);
        Anim.blend(bFrom, bWant, smooth(bBlend), false, bPose);
    }

    /** Walking: the feet take turns stepping (backward steps run the other way). */
    private float walk(float[] pose, float speed, float face, float phase, float dt) {
        float s = Math.abs(speed);
        if (s < 8) return phase;
        float dir = Math.signum(speed) * face;
        phase += dir * s * dt / 30f;
        float a = (float) Math.sin(phase), b = (float) Math.cos(phase);
        float amp = Math.min(1, s / 150);
        pose[Rig.FF_X] += a * 15 * amp;
        pose[Rig.FF_Y] += Math.max(0, b) * 9 * amp;
        pose[Rig.FB_X] -= a * 15 * amp;
        pose[Rig.FB_Y] += Math.max(0, -b) * 9 * amp;
        pose[Rig.HIP_Y] -= Math.abs(a) * 2.5f * amp;
        return phase;
    }

    private static float smooth(float k) { return k * k * (3 - 2 * k); }

    // ------------------------------------------------------------------ cloth, hair, trails

    private void cloth(Duel d, float dt) {
        float wind = -120 + 45 * (float) Math.sin(t * 0.7f) + (d.phase == 2 ? -80 : 0);
        // The Wanderer's scarf, from the back of the neck
        chain(scarfX, scarfY, scarfPX, scarfPY, pr.chestX - pr.face * 3, pr.chestY - 2, 8.5f, wind, dt);
        // Ren's long hair, from the back of her head, streaming out behind her
        chain(hairX, hairY, hairPX, hairPY, br.headX - br.face * 7 * br.size, br.headY + 6, 9.5f, -br.face * (150 + (d.phase == 2 ? 120 : 0)) + 40 * (float) Math.sin(t * 0.9f), dt);
    }

    private void chain(float[] x, float[] y, float[] px, float[] py, float ax, float ay, float seg, float wind, float dt) {
        if (x[0] == 0 && y[0] == 0) {
            for (int i = 0; i < CH; i++) { x[i] = px[i] = ax; y[i] = py[i] = ay - i * seg; }
        }
        x[0] = ax; y[0] = ay; px[0] = ax; py[0] = ay;
        if (dt > 0) {
            float step = Math.min(dt, 1 / 30f);
            for (int i = 1; i < CH; i++) {
                float vx = (x[i] - px[i]) * 0.9f, vy = (y[i] - py[i]) * 0.9f;
                px[i] = x[i]; py[i] = y[i];
                float flutter = (float) Math.sin(t * 9 + i * 0.8f) * 120;
                x[i] += vx + (wind + flutter * 0.5f) * step * step * (0.4f + i * 0.12f);
                y[i] += vy + (-950 + flutter) * step * step;
            }
            for (int it = 0; it < 4; it++) {
                for (int i = 1; i < CH; i++) {
                    float dx = x[i] - x[i - 1], dy = y[i] - y[i - 1];
                    float l = (float) Math.sqrt(dx * dx + dy * dy);
                    if (l < 1e-3f) continue;
                    float k = (l - seg) / l;
                    if (i == 1) { x[i] -= dx * k; y[i] -= dy * k; }
                    else { x[i] -= dx * k * 0.5f; y[i] -= dy * k * 0.5f; x[i - 1] += dx * k * 0.5f; y[i - 1] += dy * k * 0.5f; }
                }
                x[0] = ax; y[0] = ay;
            }
            // (Never through the ground)
            for (int i = 1; i < CH; i++) if (y[i] < 2) y[i] = 2;
        }
    }

    /** Remembers where the blade was over the last few frames (the trail behind a fast swing). */
    private void trail(Rig r, float[] tip, float[] mid, float[] age, float dt) {
        if (dt <= 0) return;
        for (int i = TR - 1; i > 0; i--) {
            tip[i * 2] = tip[(i - 1) * 2]; tip[i * 2 + 1] = tip[(i - 1) * 2 + 1];
            mid[i * 2] = mid[(i - 1) * 2]; mid[i * 2 + 1] = mid[(i - 1) * 2 + 1];
            age[i] = age[i - 1] + dt;
        }
        tip[0] = r.tipX; tip[1] = r.tipY;
        mid[0] = r.handX + (r.tipX - r.handX) * 0.45f; mid[1] = r.handY + (r.tipY - r.handY) * 0.45f;
        age[0] = 0;
    }

    private void drawTrail(Gfx g, float[] tip, float[] mid, float[] age, int rgb, float ox, float oy) {
        for (int i = 0; i < TR - 1; i++) {
            if (age[i + 1] > 0.1f) break;
            float dx = tip[i * 2] - tip[i * 2 + 2], dy = tip[i * 2 + 1] - tip[i * 2 + 3];
            if (dx * dx + dy * dy < 14 * 14) continue; // (only a fast swing leaves a trail)
            poly[0] = sx(tip[i * 2]) + ox; poly[1] = sy(tip[i * 2 + 1]) + oy;
            poly[2] = sx(tip[i * 2 + 2]) + ox; poly[3] = sy(tip[i * 2 + 3]) + oy;
            poly[4] = sx(mid[i * 2 + 2]) + ox; poly[5] = sy(mid[i * 2 + 3]) + oy;
            poly[6] = sx(mid[i * 2]) + ox; poly[7] = sy(mid[i * 2 + 1]) + oy;
            int a = (int) (150 * (1 - age[i + 1] / 0.1f));
            g.color((a << 24) | rgb);
            g.poly(poly, 4);
        }
    }

    // ------------------------------------------------------------------ the scene

    /** The horizon (fixed on the screen, so the sky and mountains can be built once). */
    private float horizon() { return groundY - H * 0.045f; }

    private void sky(Gfx g) {
        float hz = horizon();
        g.vGradient(0, 0, W, hz * 0.55f, SKY_TOP, SKY_MID);
        g.vGradient(0, hz * 0.55f - 1, W, hz + 2, SKY_MID, SKY_LOW);
        g.color(SKY_LOW);
        g.fillRect(0, hz + 1, W, groundY + 2);
        // The low sun, almost still (far away)
        float sunX = W * 0.66f - (camX - 750) * sc * 0.03f, sunY = hz * 0.62f;
        if (!lowQuality) g.glow(sunX, sunY, H * 0.55f, 0x55FFD9A8);
        g.glow(sunX, sunY, H * 0.2f, 0x88FFE9C9);
        g.color(SUN);
        g.fillCircle(sunX, sunY, H * 0.075f);
    }

    private static final float[] PAR = {0.08f, 0.2f, 0.38f}, HEIGHT = {0.34f, 0.26f, 0.2f};

    private void mountains(Gfx g, float ox) {
        float hz = horizon();
        if (g != shapesFor || W != shapesW || H != shapesH || dp != shapesDp) {
            // Each range as one shape, from its ridge down to just under the horizon (the ground covers the rest)
            g.forgetShapes();
            for (int l = 0; l < 3; l++) {
                float span = W * (1.6f + l * 0.5f);
                mSpan[l] = span;
                int n = 0;
                for (int i = 0; i < RIDGE; i++) {
                    poly[n++] = span * i / (RIDGE - 1);
                    poly[n++] = hz - ridge[l][i] * H * HEIGHT[l] + l * 6 * dp;
                }
                poly[n++] = span; poly[n++] = groundY + 4 * dp;
                poly[n++] = 0; poly[n++] = groundY + 4 * dp;
                mShape[l] = g.keepShape(poly, n / 2);
            }
            shapesFor = g; shapesW = W; shapesH = H; shapesDp = dp;
        }
        for (int l = 0; l < 3; l++) {
            float span = mSpan[l];
            float left = W / 2 - span / 2 - (camX - 750) * sc * PAR[l] + ox * PAR[l];
            g.color(HILLS[l]);
            g.drawShape(mShape[l], left, 0);
            // Mist settling in front of each range
            if (!lowQuality) {
                int mist = l == 0 ? 0x66E8B89A : l == 1 ? 0x55C98F86 : 0x44A0707A;
                g.vGradient(0, hz - H * 0.12f + l * 10 * dp, W, hz + 4 * dp, mist & 0x00FFFFFF, mist);
            }
        }
    }

    private void ground(Gfx g, float ox, float oy) {
        float gy = groundY + oy;
        g.vGradient(0, gy, W, H, GROUND, GROUND_LOW);
        // The edge of the stone floor, catching the light
        g.color(EDGE);
        g.fillRect(0, gy - 1.2f * dp, W, gy + 0.8f * dp);
        // Seams between the paving stones
        g.color(0x1EFFFFFF);
        float step = 140;
        float first = (float) Math.floor((camX - camW) / step) * step;
        for (float x = first; x < camX + camW; x += step) {
            float a = sx(x) + ox;
            g.line(a, gy + 2 * dp, a - (a - W / 2) * 0.25f, H, 1.2f * dp);
        }
        // The ends of the pass: old pines leaning in the wind
        pine(g, Duel.LEFT - 40, 1.0f, ox, oy);
        pine(g, Duel.LEFT - 150, 0.8f, ox, oy);
        pine(g, Duel.RIGHT + 50, 1.05f, ox, oy);
        pine(g, Duel.RIGHT + 170, 0.85f, ox, oy);
    }

    private void pine(Gfx g, float x, float k, float ox, float oy) {
        float bx = sx(x) + ox, by = groundY + oy;
        if (bx < -300 * sc || bx > W + 300 * sc) return;
        float hgt = 360 * k * sc, lean = -40 * k * sc;
        g.color(0xFF140E16);
        g.line(bx, by, bx + lean * 0.6f, by - hgt * 0.75f, 12 * k * sc);
        for (int i = 0; i < 4; i++) {
            float y = by - hgt * (0.35f + i * 0.17f), w = (150 - i * 26) * k * sc, cx = bx + lean * (0.3f + i * 0.2f);
            poly[0] = cx - w * 0.6f; poly[1] = y + 18 * k * sc;
            poly[2] = cx + w * 0.4f; poly[3] = y + 22 * k * sc;
            poly[4] = cx + w * 0.15f; poly[5] = y - 30 * k * sc;
            poly[6] = cx - w * 0.35f; poly[7] = y - 22 * k * sc;
            g.poly(poly, 4);
        }
    }

    private void fighterShadow(Gfx g, Rig r, float ox, float oy) {
        float x = sx((r.footFX + r.footBX) / 2) + ox, y = groundY + oy + 2 * dp;
        float w = (Math.abs(r.footFX - r.footBX) + 50) * sc * 0.5f;
        g.color(0x55000000);
        poly[0] = x - w; poly[1] = y; poly[2] = x - w * 0.6f; poly[3] = y + 5 * dp; poly[4] = x + w * 0.6f; poly[5] = y + 5 * dp; poly[6] = x + w; poly[7] = y;
        g.poly(poly, 4);
    }

    private void petals(Gfx g, Duel d, float dt, boolean back) {
        if (lowQuality) return;
        float wind = -150 + 50 * (float) Math.sin(t * 0.7f) + (d.phase == 2 ? -120 : 0);
        for (int i = back ? 0 : PETALS / 2; i < (back ? PETALS / 2 : PETALS); i++) {
            if (dt > 0) {
                petX[i] += (wind * petV[i] + (float) Math.sin(t * 2 + petPh[i]) * 20) * dt;
                petY[i] += (-28 * petV[i] + (float) Math.cos(t * 1.7f + petPh[i]) * 14) * dt;
                if (petX[i] < camX - camW * 0.6f) petX[i] += camW * 1.2f;
                if (petX[i] > camX + camW * 0.6f) petX[i] -= camW * 1.2f;
                if (petY[i] < -5) { petY[i] = 380 + rnd.nextFloat() * 80; petX[i] = camX - camW * 0.5f + rnd.nextFloat() * camW * 1.1f; }
            }
            float x = sx(petX[i]), y = sy(petY[i]);
            float s = (back ? 1.6f : 2.6f) * dp * petV[i];
            float flip = (float) Math.sin(t * 5 * petV[i] + petPh[i]);
            // A petal turning in the wind: a short stroke that tips as it spins
            g.color(back ? 0x99F0B8A6 : 0xDDF6C4B2);
            g.line(x - s, y - s * 0.6f * flip, x + s, y + s * 0.6f * flip, s * 0.9f);
        }
    }

    // ------------------------------------------------------------------ the fighters

    private void drawPlayer(Gfx g, Duel d, float ox, float oy) {
        Rig r = pr;
        boolean hurt = d.p.hurt > 0;
        float rim = 1.6f * dp;
        // Scarf behind everything
        scarf(g, ox, oy);
        for (int pass = 0; pass < 2; pass++) {
            float dx = ox + (pass == 0 ? rim : 0), dy = oy + (pass == 0 ? -rim : 0);
            int body = pass == 0 ? RIM : hurt ? 0xFF4A1F28 : P_BODY;
            int dark = pass == 0 ? RIM : hurt ? 0xFF3A1820 : P_DARK;
            int cloth = pass == 0 ? RIM : hurt ? 0xFF51303A : P_CLOTH;
            // Far arm and leg
            limb(g, r.shoulderX, r.shoulderY, r.elbow2X, r.elbow2Y, r.hand2X, r.hand2Y, 10, 8.5f, dark, dx, dy);
            leg(g, r.hipX, r.hipY, r.kneeBX, r.kneeBY, r.footBX, r.footBY, r.face, dark, dx, dy);
            // Near leg, the tunic and body
            leg(g, r.hipX, r.hipY, r.kneeFX, r.kneeFY, r.footFX, r.footFY, r.face, body, dx, dy);
            tunic(g, r, cloth, dx, dy, false);
            torso(g, r, body, dx, dy);
            head(g, r, body, dx, dy);
            hat(g, r, pass == 0 ? RIM : HAT, dx, dy);
        }
    }

    /** The sword arm and the sword, with their sunlit edge. */
    private void arm(Gfx g, Rig r, int body, float w1, float w2, float ox, float oy, boolean boss) {
        float rim = 1.6f * dp;
        limb(g, r.shoulderX, r.shoulderY, r.elbowX, r.elbowY, r.handX, r.handY, w1, w2, RIM, ox + rim, oy - rim);
        sword(g, r, ox, oy, boss);
        limb(g, r.shoulderX, r.shoulderY, r.elbowX, r.elbowY, r.handX, r.handY, w1, w2, body, ox, oy);
    }

    private void drawBoss(Gfx g, Duel d, float ox, float oy) {
        Rig r = br;
        boolean hurt = d.b.hurt > 0;
        float rim = 1.6f * dp;
        hair(g, ox, oy);
        for (int pass = 0; pass < 2; pass++) {
            float dx = ox + (pass == 0 ? rim : 0), dy = oy + (pass == 0 ? -rim : 0);
            int body = pass == 0 ? RIM : hurt ? 0xFF6A2A32 : B_BODY;
            int dark = pass == 0 ? RIM : B_DARK;
            int cloth = pass == 0 ? RIM : hurt ? 0xFF8A2E3A : B_HAKAMA;
            limb(g, r.shoulderX, r.shoulderY, r.elbow2X, r.elbow2Y, r.hand2X, r.hand2Y, 10.5f, 9, dark, dx, dy);
            leg(g, r.hipX, r.hipY, r.kneeBX, r.kneeBY, r.footBX, r.footBY, r.face, dark, dx, dy);
            leg(g, r.hipX, r.hipY, r.kneeFX, r.kneeFY, r.footFX, r.footFY, r.face, body, dx, dy);
            tunic(g, r, cloth, dx, dy, true);
            torso(g, r, body, dx, dy);
            if (pass == 1) sash(g, r, dx, dy);
            head(g, r, body, dx, dy);
        }
    }

    /** Her mark when her posture breaks (the moment for the finishing strike). */
    private void brokenMark(Gfx g, Duel d, float ox, float oy) {
        Rig r = br;
        if (d.b.state == Duel.B_BROKEN && d.p.state != Duel.P_FINISH) {
            float pulse = 0.6f + 0.4f * (float) Math.sin(t * 8);
            float x = sx(r.chestX) + ox, y = sy(r.chestY - 8) + oy;
            g.glow(x, y, 46 * dp, argb((int) (150 * pulse), 255, 40, 50));
            g.color(argb((int) (230 * pulse), 255, 60, 70));
            g.strokeCircle(x, y, 15 * dp, 2.5f * dp);
            g.fillCircle(x, y, 5 * dp);
        }
    }

    private void limb(Gfx g, float ax, float ay, float bx, float by, float cx, float cy, float w1, float w2, int col, float ox, float oy) {
        g.color(col);
        g.line(sx(ax) + ox, sy(ay) + oy, sx(bx) + ox, sy(by) + oy, w1 * sc);
        g.line(sx(bx) + ox, sy(by) + oy, sx(cx) + ox, sy(cy) + oy, w2 * sc);
        g.fillCircle(sx(cx) + ox, sy(cy) + oy, w2 * 0.62f * sc);
    }

    private void leg(Gfx g, float hx, float hy, float kx, float ky, float fx, float fy, float face, int col, float ox, float oy) {
        g.color(col);
        g.line(sx(hx) + ox, sy(hy) + oy, sx(kx) + ox, sy(ky) + oy, 15 * sc);
        g.line(sx(kx) + ox, sy(ky) + oy, sx(fx) + ox, sy(fy) + oy, 12 * sc);
        // The foot, pointing the way they face
        g.line(sx(fx - face * 4) + ox, sy(fy + 3) + oy, sx(fx + face * 13) + ox, sy(fy + 2) + oy, 7 * sc);
    }

    /** The body: wider at the shoulders than the waist. */
    private void torso(Gfx g, Rig r, int col, float ox, float oy) {
        float dx = r.chestX - r.hipX, dy = r.chestY - r.hipY;
        float l = (float) Math.sqrt(dx * dx + dy * dy);
        if (l < 1e-3f) return;
        float nx = -dy / l, ny = dx / l;
        float wh = 13 * r.size, wc = 17 * r.size;
        poly[0] = sx(r.hipX + nx * wh) + ox; poly[1] = sy(r.hipY + ny * wh) + oy;
        poly[2] = sx(r.chestX + nx * wc) + ox; poly[3] = sy(r.chestY + ny * wc) + oy;
        poly[4] = sx(r.chestX + dx / l * 4 - nx * wc * 0.6f) + ox; poly[5] = sy(r.chestY + dy / l * 4 - ny * wc * 0.6f) + oy;
        poly[6] = sx(r.chestX - nx * wc) + ox; poly[7] = sy(r.chestY - ny * wc) + oy;
        poly[8] = sx(r.hipX - nx * wh) + ox; poly[9] = sy(r.hipY - ny * wh) + oy;
        g.color(col);
        g.poly(poly, 5);
        // Neck
        g.line(sx(r.chestX) + ox, sy(r.chestY) + oy, sx(r.headX) + ox, sy(r.headY) + oy, 8 * sc * r.size);
    }

    /** The lower garment: a wide, long hakama for Ren, a short tunic over the Wanderer's legs. */
    private void tunic(Gfx g, Rig r, int col, float ox, float oy, boolean long_) {
        float f = r.face;
        float wx = 15 * r.size;
        if (long_) {
            float hemF = Math.max(r.footFY + 12, 10), hemB = Math.max(r.footBY + 12, 10);
            poly[0] = sx(r.hipX + f * wx) + ox; poly[1] = sy(r.hipY + 6) + oy;
            poly[2] = sx(r.kneeFX + f * 12) + ox; poly[3] = sy(r.kneeFY - 4) + oy;
            poly[4] = sx(r.footFX + f * 14) + ox; poly[5] = sy(hemF) + oy;
            poly[6] = sx(r.footFX - f * 6) + ox; poly[7] = sy(hemF + 4) + oy;
            poly[8] = sx((r.kneeFX + r.kneeBX) / 2) + ox; poly[9] = sy(Math.min(r.kneeFY, r.kneeBY) - 6) + oy;
            poly[10] = sx(r.footBX + f * 6) + ox; poly[11] = sy(hemB + 4) + oy;
            poly[12] = sx(r.footBX - f * 14) + ox; poly[13] = sy(hemB) + oy;
            poly[14] = sx(r.kneeBX - f * 12) + ox; poly[15] = sy(r.kneeBY - 2) + oy;
            poly[16] = sx(r.hipX - f * wx) + ox; poly[17] = sy(r.hipY + 6) + oy;
            g.color(col);
            g.poly(poly, 9);
        } else {
            float mfx = (r.hipX + r.kneeFX) / 2, mfy = (r.hipY + r.kneeFY) / 2, mbx = (r.hipX + r.kneeBX) / 2, mby = (r.hipY + r.kneeBY) / 2;
            poly[0] = sx(r.hipX + f * wx) + ox; poly[1] = sy(r.hipY + 8) + oy;
            poly[2] = sx(mfx + f * 12) + ox; poly[3] = sy(mfy - 8) + oy;
            poly[4] = sx((mfx + mbx) / 2) + ox; poly[5] = sy(Math.min(mfy, mby) - 12) + oy;
            poly[6] = sx(mbx - f * 12) + ox; poly[7] = sy(mby - 6) + oy;
            poly[8] = sx(r.hipX - f * wx) + ox; poly[9] = sy(r.hipY + 8) + oy;
            g.color(col);
            g.poly(poly, 5);
        }
    }

    private void sash(Gfx g, Rig r, float ox, float oy) {
        g.color(B_SASH);
        g.line(sx(r.hipX - r.face * 14) + ox, sy(r.hipY + 9) + oy, sx(r.hipX + r.face * 15) + ox, sy(r.hipY + 7) + oy, 5 * sc);
    }

    private void head(Gfx g, Rig r, int col, float ox, float oy) {
        g.color(col);
        g.fillCircle(sx(r.headX) + ox, sy(r.headY) + oy, Rig.HEAD_R * r.size * sc);
    }

    /** The Wanderer's wide straw hat, tilted with the head. */
    private void hat(Gfx g, Rig r, int col, float ox, float oy) {
        float a = (float) Math.atan2(r.headY - r.chestY, (r.headX - r.chestX));
        float ux = (float) Math.cos(a), uy = (float) Math.sin(a);
        float nx = uy * r.face, ny = -ux * r.face;
        float cx = r.headX + ux * 6, cy = r.headY + uy * 6;
        // A low cone: wide brim, short peak
        poly[0] = sx(cx + nx * 27 - ux * 2) + ox; poly[1] = sy(cy + ny * 27 - uy * 2) + oy;
        poly[2] = sx(cx + ux * 13) + ox; poly[3] = sy(cy + uy * 13) + oy;
        poly[4] = sx(cx - nx * 27 - ux * 2) + ox; poly[5] = sy(cy - ny * 27 - uy * 2) + oy;
        poly[6] = sx(cx - ux * 3) + ox; poly[7] = sy(cy - uy * 3) + oy;
        g.color(col);
        g.poly(poly, 4);
    }

    private void sword(Gfx g, Rig r, float ox, float oy, boolean boss) {
        double a = Math.toRadians(r.swordA);
        float dx = (float) Math.cos(a) * r.face, dy = (float) Math.sin(a);
        float nx = -dy, ny = dx;
        float gx = r.handX + dx * 4, gy = r.handY + dy * 4;
        float len = r.swordLen * r.size;
        // A gently curved blade: wider at the guard, a point at the tip, the back bowed
        float w0 = (boss ? 2.6f : 2.3f), bow = 3.5f;
        poly[0] = sx(gx + nx * w0) + ox; poly[1] = sy(gy + ny * w0) + oy;
        poly[2] = sx(gx + dx * len * 0.5f + nx * (w0 + bow * 0.6f)) + ox; poly[3] = sy(gy + dy * len * 0.5f + ny * (w0 + bow * 0.6f)) + oy;
        poly[4] = sx(gx + dx * len + nx * bow * 0.3f) + ox; poly[5] = sy(gy + dy * len + ny * bow * 0.3f) + oy;
        poly[6] = sx(gx + dx * len * 0.5f - nx * (w0 - bow * 0.6f)) + ox; poly[7] = sy(gy + dy * len * 0.5f - ny * (w0 - bow * 0.6f)) + oy;
        poly[8] = sx(gx - nx * w0) + ox; poly[9] = sy(gy - ny * w0) + oy;
        g.color(BLADE);
        g.poly(poly, 5);
        // The edge catching the light
        g.color(0xCCFFFFFF);
        g.line(poly[0], poly[1], poly[2], poly[3], 0.9f * dp);
        g.line(poly[2], poly[3], poly[4], poly[5], 0.9f * dp);
        // Guard and hilt
        g.color(HILT);
        g.line(sx(r.hiltX) + ox, sy(r.hiltY) + oy, sx(gx) + ox, sy(gy) + oy, 4.5f * sc);
        g.color(GUARD_C);
        g.line(sx(gx + nx * 5) + ox, sy(gy + ny * 5) + oy, sx(gx - nx * 5) + ox, sy(gy - ny * 5) + oy, 3 * sc);
    }

    private void scarf(Gfx g, float ox, float oy) {
        for (int i = 0; i < CH - 1; i++) {
            float w = (7.5f - i * 0.6f) * sc;
            g.color(P_SCARF);
            g.line(sx(scarfX[i]) + ox, sy(scarfY[i]) + oy, sx(scarfX[i + 1]) + ox, sy(scarfY[i + 1]) + oy, Math.max(1.5f * dp, w));
        }
    }

    private void hair(Gfx g, float ox, float oy) {
        for (int i = 0; i < CH - 1; i++) {
            float w = (9f - i * 0.8f) * sc;
            g.color(HAIR);
            g.line(sx(hairX[i]) + ox, sy(hairY[i]) + oy, sx(hairX[i + 1]) + ox, sy(hairY[i + 1]) + oy, Math.max(1.5f * dp, w));
        }
        // A white ribbon where it's tied
        g.color(B_SASH);
        g.line(sx(hairX[0]) + ox, sy(hairY[0]) + oy, sx(hairX[1]) + ox, sy(hairY[1]) + oy, 4 * sc);
    }

    /** Phase two: wind curling round Ren. */
    private void aura(Gfx g, Duel d, float ox, float oy) {
        float cx = sx(br.hipX) + ox, cy = sy(br.hipY + 20) + oy;
        for (int i = 0; i < 5; i++) {
            float ph = t * (2.2f + i * 0.3f) + i * 1.3f;
            float rx = (60 + i * 12) * sc, ry = (90 + i * 10) * sc;
            int n = 0;
            for (int k = 0; k < 10; k++) {
                float a = ph + k * 0.16f;
                poly[n++] = cx + (float) Math.cos(a) * rx;
                poly[n++] = cy + (float) Math.sin(a) * ry * 0.5f - k * 3 * sc;
            }
            g.color(argb(40 + i * 8, 200, 236, 245));
            g.polyline(poly, 10, 1.6f * dp);
        }
    }

    // ------------------------------------------------------------------ effects

    private void effects(Gfx g, Duel d, float ox, float oy) {
        for (int i = 0; i < d.fxN; i++) {
            float k = d.fxLife[i] / d.fxMax[i];
            float x = sx(d.fxX[i]) + ox, y = sy(d.fxY[i]) + oy;
            switch (d.fxKind[i]) {
                case Duel.FX_SPARK:
                    g.color(argb((int) (255 * k), 255, 220 + (int) (35 * k), 150 + (int) (100 * k)));
                    g.line(x, y, x - d.fxVX[i] * 0.025f * sc, y + d.fxVY[i] * 0.025f * sc, 2.2f * dp * (0.5f + k));
                    break;
                case Duel.FX_INK:
                    g.color(argb((int) (220 * k), 106, 14, 26));
                    g.fillCircle(x, y, (2.5f + 4 * (1 - k)) * sc);
                    break;
                case Duel.FX_DUST:
                    g.color(argb((int) (70 * k), 150, 130, 135));
                    g.fillCircle(x, y, (6 + 12 * (1 - k)) * sc);
                    break;
                case Duel.FX_WIND:
                    g.color(argb((int) (150 * k), 210, 240, 248));
                    g.line(x, y, x - d.fxVX[i] * 0.06f * sc, y + d.fxVY[i] * 0.06f * sc, 1.6f * dp);
                    break;
            }
        }
        if (d.ringT >= 0) {
            float k = d.ringT / 0.5f;
            float rad = (12 + (d.ringBig > 0 ? 110 : 70) * (1 - (1 - k) * (1 - k))) * sc;
            g.color(argb((int) (200 * (1 - k)), 255, 236, 200));
            g.strokeCircle(sx(d.ringX) + ox, sy(d.ringY) + oy, rad, 2.5f * dp * (1 - k) + 0.5f);
            g.glow(sx(d.ringX) + ox, sy(d.ringY) + oy, rad * 0.9f, argb((int) (120 * (1 - k)), 255, 210, 150));
        }
        if (d.waveOn) {
            float x = sx(d.waveX) + ox;
            for (int i = 0; i < 3; i++) {
                float y0 = sy(60 + i * 40) + oy, y1 = sy(100 + i * 40) + oy;
                g.color(argb(170 - i * 30, 210, 240, 250));
                g.line(x - d.waveDir * 10 * sc, y0, x + d.waveDir * 14 * sc, (y0 + y1) / 2, 3 * dp);
                g.line(x + d.waveDir * 14 * sc, (y0 + y1) / 2, x - d.waveDir * 10 * sc, y1, 3 * dp);
            }
            g.glow(x, sy(110) + oy, 70 * sc, 0x55C8F0FF);
        }
    }

    /** A glint on her blade just before a heavy blow lands. */
    private void glint(Gfx g, Duel d, float ox, float oy) {
        if (d.b.state != Duel.B_ATTACK || d.glintT < 0) return;
        float k = (d.moveT - d.glintT) / 0.22f;
        if (k < 0 || k > 1) return;
        float a = (float) Math.sin(k * Math.PI);
        float x = sx(br.tipX - (br.tipX - br.handX) * 0.1f) + ox, y = sy(br.tipY - (br.tipY - br.handY) * 0.1f) + oy;
        float s = 16 * dp * a;
        g.glow(x, y, s * 2.2f, argb((int) (200 * a), 255, 240, 210));
        g.color(argb((int) (255 * a), 255, 255, 255));
        g.line(x - s, y, x + s, y, 1.6f * dp);
        g.line(x, y - s, x, y + s, 1.6f * dp);
    }

    /** The red warning over Ren before a sweep, thrust or grab. */
    private void danger(Gfx g, Duel d, float ox, float oy) {
        float age = d.time - d.dangerT;
        if (age < 0 || age > 0.75f || d.b.state != Duel.B_ATTACK) return;
        float pop = age < 0.1f ? age / 0.1f : 1;
        float fade = age > 0.55f ? 1 - (age - 0.55f) / 0.2f : 1;
        float x = sx(br.headX) + ox, y = sy(br.headY + 38) + oy;
        float s = 17 * dp * (0.6f + 0.4f * pop) * (age < 0.1f ? 1.2f - 0.2f * pop : 1);
        g.glow(x, y, s * 3, argb((int) (150 * fade), 255, 30, 40));
        g.color(argb((int) (255 * fade), 225, 30, 45));
        poly[0] = x; poly[1] = y - s; poly[2] = x + s; poly[3] = y; poly[4] = x; poly[5] = y + s; poly[6] = x - s; poly[7] = y;
        g.poly(poly, 4);
        g.color(argb((int) (255 * fade), 255, 230, 220));
        g.line(x, y - s * 0.5f, x, y + s * 0.15f, 2.6f * dp);
        g.fillCircle(x, y + s * 0.45f, 1.6f * dp);
        if (hints && d.dangerKind >= 0) {
            String h = d.dangerKind == Duel.SWEEP ? "JUMP" : d.dangerKind == Duel.THRUST ? "STEP IN" : d.dangerKind == Duel.GRAB ? "DODGE" : "";
            g.color(argb((int) (240 * fade), 255, 220, 210));
            g.text(h, x, y - s - 8 * dp, 12 * dp, 0, false, 0.2f);
        }
    }

    // ------------------------------------------------------------------ bars, buttons and words

    private void hud(Gfx g, Duel d, Controls c) {
        float pad = 18 * dp;
        boolean training = d.lesson >= 0;
        // Ren: name, lives, health, posture (top middle)
        if (!training) {
            float bw = W * 0.4f, bx = W / 2 - bw / 2, by = 34 * dp;
            g.color(0xE6EADDD0);
            g.text(Duel.BOSS_NAME, W / 2, 24 * dp, 11 * dp, 0, true, 0.22f);
            g.color(0x66000000);
            g.roundRect(bx, by, bx + bw, by + 6 * dp, 3 * dp);
            g.color(0xFFB4262F);
            float f = Math.max(0, d.b.hp) / d.b.hpMax;
            if (f > 0) g.roundRect(bx, by, bx + bw * f, by + 6 * dp, 3 * dp);
            for (int i = 0; i < 2; i++) {
                float lx = bx - 14 * dp - i * 14 * dp, ly = by + 3 * dp;
                g.color(i < d.lives ? 0xFFE0283A : 0x55E0283A);
                g.fillCircle(lx, ly, 4.5f * dp);
            }
            posture(g, d.b.posture / d.b.postureMax, W / 2, by + 16 * dp, W * 0.17f);
        } else if (d.lessonDoneT < 0) lesson(g, d); // (the "well done" banner takes its place)

        // The Wanderer: health (top left), posture (bottom middle)
        float hw = W * 0.24f, hx = pad, hy = 22 * dp;
        g.color(0x66000000);
        g.roundRect(hx, hy, hx + hw, hy + 7 * dp, 3.5f * dp);
        float pf = Math.max(0, d.p.hp) / d.p.hpMax;
        g.color(pf < 0.3f ? 0xFFE2655A : 0xFFA6DBC0);
        if (pf > 0) g.roundRect(hx, hy, hx + hw * pf, hy + 7 * dp, 3.5f * dp);
        posture(g, d.p.posture / d.p.postureMax, W / 2, H - 22 * dp, W * 0.15f);

        // Pause
        g.color(0x44000000);
        g.fillCircle(c.pauseX, c.pauseY, c.pauseR);
        g.color(0xDDFFFFFF);
        g.roundRect(c.pauseX - 6 * dp, c.pauseY - 7 * dp, c.pauseX - 2 * dp, c.pauseY + 7 * dp, 1.5f * dp);
        g.roundRect(c.pauseX + 2 * dp, c.pauseY - 7 * dp, c.pauseX + 6 * dp, c.pauseY + 7 * dp, 1.5f * dp);

        controls(g, d, c);
    }

    /** A posture bar: grows from the middle outwards, orange to red, glowing when nearly broken. */
    private void posture(Gfx g, float f, float cx, float cy, float half) {
        f = Math.max(0, Math.min(1, f));
        g.color(0x44000000);
        g.roundRect(cx - half, cy - 2.5f * dp, cx + half, cy + 2.5f * dp, 2.5f * dp);
        if (f <= 0.01f) return;
        int r = 240, gg = (int) (190 - 150 * f), b = (int) (80 - 60 * f);
        if (f > 0.8f) g.glow(cx, cy, half * f * 1.1f, argb((int) (120 * (f - 0.8f) / 0.2f), 255, 80, 40));
        g.color(argb(255, r, gg, b));
        g.roundRect(cx - half * f, cy - 2.5f * dp, cx + half * f, cy + 2.5f * dp, 2.5f * dp);
        g.color(0xCCFFFFFF);
        g.fillRect(cx - 0.8f * dp, cy - 4 * dp, cx + 0.8f * dp, cy + 4 * dp);
    }

    private void controls(Gfx g, Duel d, Controls c) {
        boolean finish = d.b.state == Duel.B_BROKEN && d.p.state != Duel.P_FINISH && d.lives > 0;
        for (int i = 0; i < Controls.COUNT; i++) {
            float x = c.x[i], y = c.y[i], r = c.r[i] * (c.down[i] ? 0.93f : 1);
            boolean off = i == Controls.HEAL && d.heals <= 0;
            g.color(c.down[i] ? 0x66FFFFFF : 0x33000000);
            g.fillCircle(x, y, r);
            int ring = i == Controls.ATTACK && finish ? argb((int) (180 + 75 * Math.sin(t * 10)), 255, 60, 60) : off ? 0x33FFFFFF : 0x88FFFFFF;
            g.color(ring);
            g.strokeCircle(x, y, r, (i == Controls.ATTACK && finish ? 3 : 1.5f) * dp);
            g.color(off ? 0x55FFFFFF : 0xEEFFFFFF);
            icon(g, i, x, y, r);
            g.color(off ? 0x44FFFFFF : 0x99FFFFFF);
            g.text(Controls.LABEL[i], x, y + r + 12 * dp, 9 * dp, 0, false, 0.15f);
            if (i == Controls.HEAL) {
                g.color(off ? 0xFF3A3540 : 0xFF6FB596);
                g.fillCircle(x + r * 0.72f, y - r * 0.72f, 8 * dp);
                g.color(0xFFFFFFFF);
                g.text(String.valueOf(d.heals), x + r * 0.72f, y - r * 0.72f + 3.5f * dp, 10 * dp, 0, false, 0);
            }
        }
        // The stick
        float bx = c.stickOn ? c.stickBaseX : c.stickX, by = c.stickOn ? c.stickBaseY : c.stickY;
        g.color(c.stickOn ? 0x33FFFFFF : 0x1FFFFFFF);
        g.strokeCircle(bx, by, c.stickR, 1.5f * dp);
        float kx = c.stickOn ? Math.max(bx - c.stickR, Math.min(bx + c.stickR, c.stickKnobX)) : bx;
        g.color(c.stickOn ? 0x88FFFFFF : 0x33FFFFFF);
        g.fillCircle(kx, by, c.stickR * 0.42f);
        g.color(0x55FFFFFF);
        g.text("‹   MOVE   ›", bx, by + c.stickR + 14 * dp, 9 * dp, 0, false, 0.15f);
    }

    private void icon(Gfx g, int i, float x, float y, float r) {
        float s = r * 0.42f, w = 2.6f * dp;
        switch (i) {
            case Controls.ATTACK: // a blade, slashing
                g.line(x - s, y + s, x + s, y - s, w);
                g.line(x - s * 0.55f, y + s * 0.15f, x - s * 0.15f, y + s * 0.55f, w);
                break;
            case Controls.GUARD: // a blade held up, with its guard
                g.line(x, y - s * 1.1f, x, y + s * 0.9f, w);
                g.line(x - s * 0.55f, y + s * 0.35f, x + s * 0.55f, y + s * 0.35f, w);
                break;
            case Controls.DODGE: // two quick arrows
                g.line(x - s * 0.9f, y - s * 0.6f, x - s * 0.3f, y, w); g.line(x - s * 0.3f, y, x - s * 0.9f, y + s * 0.6f, w);
                g.line(x + s * 0.1f, y - s * 0.6f, x + s * 0.7f, y, w); g.line(x + s * 0.7f, y, x + s * 0.1f, y + s * 0.6f, w);
                break;
            case Controls.JUMP:
                g.line(x - s * 0.8f, y + s * 0.4f, x, y - s * 0.5f, w); g.line(x, y - s * 0.5f, x + s * 0.8f, y + s * 0.4f, w);
                break;
            default: // a gourd
                g.fillCircle(x, y + s * 0.35f, s * 0.6f);
                g.fillCircle(x, y - s * 0.4f, s * 0.38f);
                g.line(x, y - s * 0.75f, x, y - s * 1.05f, w);
        }
    }

    private void lesson(Gfx g, Duel d) {
        int l = Math.max(0, Math.min(Duel.LESSONS - 1, d.lesson));
        // (Between your health bar on the left and the pause button on the right)
        float bw = Math.min(W - 2 * (W * 0.24f + 34 * dp), 520 * dp), bx = W / 2 - bw / 2, by = 10 * dp;
        g.color(0x99000000);
        g.roundRect(bx, by, bx + bw, by + 74 * dp, 10 * dp);
        g.color(0xFFF2E6DA);
        g.text((l + 1) + " / " + Duel.LESSONS + "   " + LESSON_TITLE[l].toUpperCase(), W / 2, by + 20 * dp, 13 * dp, 0, true, 0.15f);
        g.color(0xFFCFC2B8);
        wrap(g, LESSON_TEXT[l], W / 2, by + 38 * dp, 10.5f * dp, bw - 24 * dp);
        // Progress
        int goal = Duel.LESSON_GOAL[l];
        for (int i = 0; i < goal; i++) {
            float x = W / 2 + (i - (goal - 1) / 2f) * 16 * dp;
            g.color(i < d.lessonCount ? 0xFFF2C66A : 0x44FFFFFF);
            g.fillCircle(x, by + 66 * dp, 4 * dp);
        }
    }

    /** Centred text over up to two lines. */
    private void wrap(Gfx g, String s, float cx, float y, float size, float maxW) {
        if (g.textWidth(s, size, false, 0) <= maxW) { g.text(s, cx, y, size, 0, false, 0); return; }
        int cut = s.length() / 2;
        while (cut < s.length() && s.charAt(cut) != ' ') cut++;
        g.text(s.substring(0, cut), cx, y, size, 0, false, 0);
        if (cut < s.length()) g.text(s.substring(cut + 1), cx, y + size * 1.25f, size, 0, false, 0);
    }

    private void banners(Gfx g, Duel d) {
        if (d.b.state == Duel.B_PHASE && d.b.stateT > 1.1f && d.b.stateT < 2.8f) {
            float k = d.b.stateT - 1.1f;
            float a = Math.min(1, k / 0.3f) * Math.min(1, (1.7f - k) / 0.4f);
            big(g, "STORM STANCE", "Ren rises with the wind", a, 0xF2E6DA);
        }
        if (d.won && d.b.stateT > 1.0f) {
            float a = Math.min(1, (d.b.stateT - 1.0f) / 0.6f);
            big(g, "WARDEN FELLED", null, a, 0xF2C66A);
        }
        if (d.p.state == Duel.P_DEAD && d.p.stateT > 0.9f) {
            float a = Math.min(1, (d.p.stateT - 0.9f) / 0.6f);
            g.color(argb((int) (120 * a), 10, 0, 4));
            g.fillRect(0, 0, W, H);
            big(g, "DEFEATED", null, a, 0xE0283A);
        }
        if (d.lesson >= 0 && d.lessonDoneT >= 0) {
            float a = Math.min(1, (d.time - d.lessonDoneT) / 0.3f);
            big(g, "WELL DONE", d.lesson + 1 < Duel.LESSONS ? "Next: " + LESSON_TITLE[d.lesson + 1] : "Training complete", a, 0xF2C66A);
        }
        if (d.b.state == Duel.B_INTRO && d.lesson < 0) {
            float k = d.b.stateT;
            float a = Math.min(1, k / 0.4f) * Math.min(1, (1.6f - k) / 0.4f);
            if (a > 0) big(g, "REN", "Warden of the Pass", a, 0xF2E6DA);
        }
    }

    private void big(Gfx g, String title, String sub, float a, int rgb) {
        a = Math.max(0, Math.min(1, a));
        float y = H * 0.3f;
        g.color(argb((int) (110 * a), 0, 0, 0));
        g.fillRect(0, y - 46 * dp, W, y + (sub != null ? 34 : 22) * dp);
        g.color(((int) (255 * a) << 24) | rgb);
        g.text(title, W / 2, y, 36 * dp, 0, true, 0.3f);
        if (sub != null) {
            g.color(argb((int) (220 * a), 220, 205, 195));
            g.text(sub, W / 2, y + 24 * dp, 13 * dp, 0, true, 0.15f);
        }
    }

    private static int argb(int a, int r, int g, int b) {
        a = Math.max(0, Math.min(255, a));
        return (a << 24) | (Math.max(0, Math.min(255, r)) << 16) | (Math.max(0, Math.min(255, g)) << 8) | Math.max(0, Math.min(255, b));
    }
}
