package com.steelwind.app;

import java.util.Random;

/**
 * Draws Steelwind: a mountain pass at dusk (a gate, a shrine, banners and lanterns, old pines, paving stones), the
 * two fighters lit at the edges by the low sun, their blades, sparks and ink, and the bars and buttons over it all.
 * The sky and the far mountains are drawn once into kept pictures and only moved after that, so the detail costs
 * almost nothing per frame.
 *
 * Bodies move through springs on top of the poses: a cut carries past where it was aimed and settles, a blow taken
 * knocks the head and body back, a deflect snaps the blade up, and a moment of stillness (hit-stop) holds each
 * blow. None of it touches the fight itself, which lives in {@link Duel}.
 */
public final class Painter {
    // Colours
    private static final int SKY_TOP = 0xFF120F24, SKY_HIGH = 0xFF2A2140, SKY_MID = 0xFF6B4A6E, SKY_ROSE = 0xFFC2747A,
        SKY_LOW = 0xFFF0AA74, SUN = 0xFFFFE6C4;
    private static final int[] HILLS = {0xFF9A7E92, 0xFF68506A, 0xFF3A2C44};
    private static final int[] HILLS_LIT = {0xFFD9A8A0, 0xFFA07282, 0xFF6A4A5C};
    private static final int[] MIST = {0x66E8B89A, 0x55C98F86, 0x44A0707A};
    private static final int GROUND = 0xFF2A2030, GROUND_LOW = 0xFF120D16, EDGE = 0xFFB08478, PLAIN_TOP = 0xFFD9946E,
        PLAIN_LOW = 0xFF7A5468;
    private static final int RIM = 0xFFF3B47E;
    private static final int P_BODY = 0xFF1A1C26, P_DARK = 0xFF12131B, P_CLOTH = 0xFF2C3346, P_COAT = 0xFF23293A, P_SCARF = 0xFFD6E0E6,
        P_SCARF_STRIPE = 0xFF8FA4B4, HAT = 0xFF3B3328, HAT_LINE = 0xFF5A4C38, BELT = 0xFF8C6A4A, WRAP = 0xFF4A5468, GOURD = 0xFFB4783C;
    private static final int B_BODY = 0xFF24141A, B_DARK = 0xFF180C11, B_HAKAMA = 0xFF5A1622, B_PLEAT = 0xFF3E0E18, B_SASH = 0xFFEDE4DA,
        HAIR = 0xFF120A0E, B_ARMOR = 0xFF3A1A22, B_LACE = 0xFFB08A5A;
    private static final int BLADE = 0xFFDCE3EA, BLADE_BACK = 0xFF8E98A4, HILT = 0xFF2A2026, HILT_R = 0xFF5A1822, GUARD_C = 0xFFB89A58,
        SAYA = 0xFF161018;

    private final Rig pr = new Rig(), br = new Rig();
    private final float[] pPose = new float[Rig.N], bPose = new float[Rig.N], pFrom = new float[Rig.N], bFrom = new float[Rig.N],
        pWant = new float[Rig.N], bWant = new float[Rig.N], tmp = new float[Rig.N];
    // What's drawn: the poses through springs (follow-through and recoil), with their speeds
    private final float[] pShow = new float[Rig.N], pVel = new float[Rig.N], bShow = new float[Rig.N], bVel = new float[Rig.N];
    private int pKey = -1, bKey = -1;
    private float pBlend = 1, bBlend = 1, pBlendTime = 0.1f, pWalk, bWalk;
    private float pFlourishAt = -10, pFlourishNext = 6, bFlourishAt = -10, bFlourishNext = 4;
    private boolean started, springsOn;
    private Duel lastDuel;
    private float lastDuelTime;
    private int seenImp;
    private float lastPY;

    // Springs: how stiff (radians a second) and how damped each part of the body is. 0 = no spring.
    private static final float[] P_W = new float[Rig.N], P_Z = new float[Rig.N], B_W = new float[Rig.N], B_Z = new float[Rig.N];
    static {
        spring(P_W, P_Z, Rig.HIP_X, 30, 0.8f); spring(P_W, P_Z, Rig.HIP_Y, 30, 0.75f);
        spring(P_W, P_Z, Rig.TORSO, 24, 0.55f); spring(P_W, P_Z, Rig.HEAD, 18, 0.45f);
        spring(P_W, P_Z, Rig.HAND_X, 44, 0.62f); spring(P_W, P_Z, Rig.HAND_Y, 44, 0.62f);
        spring(P_W, P_Z, Rig.SWORD, 42, 0.56f);
        spring(P_W, P_Z, Rig.FREE_X, 24, 0.6f); spring(P_W, P_Z, Rig.FREE_Y, 24, 0.6f);
        spring(B_W, B_Z, Rig.HIP_X, 34, 0.85f); spring(B_W, B_Z, Rig.HIP_Y, 34, 0.8f);
        spring(B_W, B_Z, Rig.TORSO, 34, 0.7f); spring(B_W, B_Z, Rig.HEAD, 22, 0.5f);
        spring(B_W, B_Z, Rig.FREE_X, 24, 0.6f); spring(B_W, B_Z, Rig.FREE_Y, 24, 0.6f);
    }

    private static void spring(float[] w, float[] z, int j, float omega, float zeta) { w[j] = omega; z[j] = zeta; }

    private float camX, camW, camX0, camW0, t;
    /** How far the whole scene is moved down (pixels): a close shot in the opening frames the upper body. */
    private float lift;
    /** Ren's height in the air as the view follows it (eased), so it can pull back to keep her in sight. */
    private float airY;
    /** The opening scene's letterbox bars (0 gone, 1 in). */
    private float barsK;
    private float sc, groundY, W, H, dp;
    /** A push of the view (pixels, real seconds) and a quick zoom when a blow lands. */
    private float kickX, kickV, punch;
    /** Falling: how far the slow push-in on the Wanderer has gone (0..1), and for how long (real seconds). */
    private float deathK, deathT, promptA, focus, cine;
    private float stormK, lightT = 6, boltAge = -1, boltX, hurtPulse;
    private int boltSeed;

    // Cloth and hair (a few linked points that swing), and blade trails
    private static final int CH = 9, CT = 6;
    private final float[] scarfX = new float[CH], scarfY = new float[CH], scarfPX = new float[CH], scarfPY = new float[CH];
    private final float[] hairX = new float[CH], hairY = new float[CH], hairPX = new float[CH], hairPY = new float[CH];
    private final float[] hair2X = new float[CT], hair2Y = new float[CT], hair2PX = new float[CT], hair2PY = new float[CT];
    private final float[] coatX = new float[CT], coatY = new float[CT], coatPX = new float[CT], coatPY = new float[CT];
    private final float[] sashX = new float[CT], sashY = new float[CT], sashPX = new float[CT], sashPY = new float[CT];
    private static final int TR = 16;
    private final float[] ptTip = new float[TR * 2], ptMid = new float[TR * 2], ptAge = new float[TR];
    private final float[] btTip = new float[TR * 2], btMid = new float[TR * 2], btAge = new float[TR];

    // Petals drifting on the wind (world units)
    private static final int PETALS = 46;
    private final float[] petX = new float[PETALS], petY = new float[PETALS], petV = new float[PETALS], petPh = new float[PETALS];

    // Ridge lines of three ranges of mountains
    private static final int RIDGE = 110;
    private final float[][] ridge = new float[3][RIDGE];
    private final float[] poly = new float[256];
    private final Random rnd = new Random(3);

    /** Draws the hints under the danger warning (what to do). */
    public boolean hints = true;
    /** Screen shake, flashes and the view's push when blows land. */
    public boolean effects = true;
    /** The bars and buttons (off behind the title screen). */
    public boolean showHud = true;
    /** Moves the view sideways (a fraction of its width; the title screen keeps the fighters clear of its buttons). */
    public float camShift = 0;
    /** Leaves out the petals, mist, rays, birds, grass and the sun's wide glow (for a phone that can't keep up). */
    public boolean lowQuality;

    /** "Watch it done": the master playing, whose words are shown at the top (null otherwise). */
    public Master demo;

    /** The painter's own clock (real seconds while not paused), for the buttons' press animation. */
    public float clock() { return t; }

    /** The choice after falling: where its two buttons are (screen pixels), and whether it takes a tap yet. */
    public float reviveL, reviveT, reviveR, reviveB, giveL, giveT, giveR, giveB;
    public boolean promptArmed;
    /** The choice's button a finger is on (1 revive, 2 give up, 0 none): it counts when the finger lifts there. */
    public int promptPressed;

    // The far scenery, drawn once for the screen's size into kept pictures
    private Gfx layersFor;
    private float layersW, layersH, layersDp;
    private int skyLayer = -1;
    private final int[] mLayer = {-1, -1, -1};
    private final float[] mLayerS = new float[3], mLayerTop = new float[3];
    private static final float[] PAR = {0.08f, 0.2f, 0.38f}, HEIGHT = {0.34f, 0.26f, 0.2f};
    private static final float SKY_S = 0.5f;
    private static final float[] M_S = {0.5f, 0.6f, 0.7f};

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
                // (Whole waves across the width, so the last point meets the first and the range tiles)
                double x = Math.PI * 2 * i / (RIDGE - 1);
                double h = 0.55 + 0.25 * Math.sin(x * (1 + (l == 2 ? 1 : 0)) + a1) + 0.15 * Math.sin(x * (3 + l) + a2)
                    + 0.07 * Math.sin(x * (7 + 2 * l) + a3);
                // A few sharp peaks
                h += 0.18 * Math.max(0, Math.sin(x * (2 + l) + a3 * 2)) * Math.max(0, Math.sin(x * 5 + a1));
                h += 0.025 * Math.sin(x * 31 + l);
                ridge[l][i] = (float) h;
            }
        }
        for (int i = 0; i < PETALS; i++) {
            petX[i] = r.nextFloat() * 1600 - 800;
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
        // Game time since the last frame (almost nothing during a hit-stop, slow in slow motion)
        if (d != lastDuel) { lastDuel = d; lastDuelTime = d.time; springsOn = false; seenImp = d.impSerial; deathK = 0; deathT = 0; stormK = 0; }
        float gdt = d.time - lastDuelTime;
        if (gdt < 0 || gdt > 0.1f) gdt = 0;
        lastDuelTime = d.time;

        camera(d, dt);
        // (Behind the title the fight stands still, but they still breathe and their clothes still move)
        float sdt = gdt > 0 ? gdt : !showHud ? dt : 0;
        poses(d, dt, sdt);
        reactions(d, dt);
        pr.size = 1f;
        pr.swordLen = 100;
        br.size = 1.1f;
        br.swordLen = 124;
        pr.set(pShow, d.p.x, d.p.y, d.p.face);
        br.set(bShow, d.b.x, d.b.y, spinning(d) ? -d.b.face : d.b.face);
        cloth(d, d.hitStop > 0 ? dt * 0.08f : d.slowmo > 0 || d.p.state == Duel.P_FALLING ? dt * 0.4f : dt);
        trail(pr, ptTip, ptMid, ptAge, gdt);
        trail(br, btTip, btMid, btAge, gdt);
        ghosts(d);

        // Shake (in pixels), and the push of the view
        float shake = effects ? d.shake * 7 * dp : 0;
        float ox = shake > 0 ? (rnd.nextFloat() - 0.5f) * 2 * shake : 0, oy = shake > 0 ? (rnd.nextFloat() - 0.5f) * 2 * shake : 0;
        if (effects) ox += kickX;

        scenery(g, d, dt, ox, oy);
        fighterShadow(g, br, ox, oy);
        fighterShadow(g, pr, ox, oy);
        if (d.phase == 2 && d.b.state != Duel.B_DEAD && !lowQuality) aura(g, d, ox, oy);
        drawGhosts(g, d, bGhost, bGhostAt, 0x00FF6A70, true, ox, oy);
        drawGhosts(g, d, pGhost, pGhostAt, 0x00A8DCFF, false, ox, oy);
        drawBoss(g, d, ox, oy);
        drawPlayer(g, d, ox, oy);
        // Blades and sword arms over both bodies, so the blows (and where they meet) are always in sight
        drawTrail(g, btTip, btMid, btAge, 0x00FFE0C0, ox, oy);
        arm(g, br, d.b.hurt > 0 ? 0xFF6A2A32 : B_BODY, 11.5f, 10, ox, oy, true);
        stormBlade(g, d, ox, oy);
        drawTrail(g, ptTip, ptMid, ptAge, 0x00E8F4FF, ox, oy);
        arm(g, pr, d.p.hurt > 0 ? 0xFF4A1F28 : P_BODY, 11, 9.5f, ox, oy, false);
        brokenMark(g, d, ox, oy);
        effects(g, d, ox, oy);
        impacts(g, d, ox, oy);
        bolts(g, d, ox, oy);
        petals(g, d, 0, false);
        foreground(g, d, ox);
        glint(g, d, ox, oy);
        danger(g, d, ox, oy);
        if (impactFrame > 0 && effects) drawImpactFrame(g, ox, oy);
        if (d.flash > 0 && effects) {
            g.color(argb((int) (Math.min(1f, d.flash) * 110), 255, 250, 240));
            g.fillRect(0, 0, W, H);
        }
        vignette(g, d);
        introOverlay(g, d);
        if (showHud) {
            hud(g, d, c);
            banners(g, d);
            prompt(g, d, c, dt);
        } else promptArmed = false;
    }

    // ------------------------------------------------------------------ camera and poses

    private void camera(Duel d, float dt) {
        barsK += ((d.introT >= 0 && d.introT < Duel.INTRO_LEN - 0.55f ? 1 : 0) - barsK) * Math.min(1, dt * 5);
        if (d.introT >= 0) { introCamera(d, dt); return; }
        lift = 0;
        float dx = d.b.x - d.p.x;
        float want = Math.max(900, Math.min(1450, Math.abs(dx) + 600));
        float keep = want / 2 - 260;
        float mid = d.p.x + Math.max(-keep, Math.min(keep, dx / 2)) + camShift * camW0;
        if (!started) { camX0 = mid; camW0 = want; started = true; }
        float k = Math.min(1, dt * 3f);
        camX0 += (mid - camX0) * k;
        camW0 += (want - camW0) * Math.min(1, dt * 1.5f);

        // The big moments: the view closes in on the two of them (or on her as the storm rises)
        boolean broken = d.b.state == Duel.B_BROKEN && d.b.stateT < 1.4f || d.p.state == Duel.P_FINISH;
        boolean storm = d.b.state == Duel.B_PHASE && d.b.stateT < 2.6f;
        float cineWant = broken || storm ? 1 : 0;
        cine += (cineWant - cine) * Math.min(1, dt * (cineWant > cine ? 2.6f : 1.6f));
        if (cine > 0.001f) {
            float ce = cine * cine * (3 - 2 * cine);
            float cfocus = storm ? d.b.x : (d.p.x + d.b.x) / 2;
            camX0 += (cfocus - camX0) * Math.min(1, dt * 4) * ce;
            camW0 += (Math.min(camW0, 820) - camW0) * Math.min(1, dt * 3) * ce;
        }

        // Falling: a slow push-in on the Wanderer (the choice sits to his right); rising: back out again
        int ps = d.p.state;
        boolean down = ps == Duel.P_FALLING || ps == Duel.P_DEAD;
        if (down) {
            deathT += dt;
            float u = Math.min(1, deathT / 6.5f);
            deathK = Math.max(deathK, u * u * u * (u * (u * 6 - 15) + 10));
        } else {
            deathT = 0;
            deathK = Math.max(0, deathK - dt * (ps == Duel.P_REVIVE ? 0.8f : 2f));
        }
        float e = deathK * deathK * (3 - 2 * deathK);
        float zoomW = 540;
        // (Falling with the choice to make: the Wanderer sits left of middle, the choice to his right)
        float focusWant = d.p.x + (ps == Duel.P_FALLING ? 0.2f * zoomW : 0);
        if (deathK <= 0) focus = focusWant;
        else if (ps != Duel.P_REVIVE) focus += (focusWant - focus) * Math.min(1, dt * 1.5f);
        camX = camX0 + (focus - camX0) * e;
        camW = camW0 + (zoomW - camW0) * e;
        float half = camW / 2;
        // (At either end of the pass the view goes on past the edge, so the drop and the broken bridge are in sight)
        camX = Math.max(Duel.LEFT - 480 + half, Math.min(Duel.RIGHT + 480 - half, camX));
        sc = W / camW;
        groundY = H * 0.8f;
        // A short screen: zoom so the fighters (and a little sky over them) still fit (not while closing in on a fall)
        float tallest = 250 * sc;
        if (tallest > groundY * 0.95f) sc += (groundY * 0.95f / 250 - sc) * (1 - e);
        // Ren high in the air (Stormfall above all): the view tilts up and pulls back to keep her in it
        airY += (Math.max(0, d.b.y) - airY) * Math.min(1, dt * 4);
        if (airY > 40) {
            float ak = Math.min(1, (airY - 40) / 200) * (1 - e);
            lift = H * 0.1f * ak;
            groundY += lift;
            float need = airY + 290, room = groundY - H * 0.19f;
            if (need * sc > room) sc += (room / need - sc) * ak;
        }
        if (effects && punch > 0) sc *= 1 + punch;
        // The push and the zoom from a blow settle quickly (in real time, so they play through a hit-stop)
        kickV += (-kickX * 260 - kickV * 26) * Math.min(dt, 0.05f);
        kickX += kickV * Math.min(dt, 0.05f);
        punch *= (float) Math.exp(-dt * 9);
        if (punch < 0.0005f) punch = 0;
        hurtPulse = Math.max(0, hurtPulse - dt * 3);
        impactFrame = Math.max(0, impactFrame - dt);
    }

    /**
     * The opening scene's shots: wide across the pass as the Wanderer walks up it; close on him as he stops and looks
     * up; close on Ren as she turns and draws; then the two of them, the view slowly closing in.
     */
    private void introCamera(Duel d, float dt) {
        float it = d.introT, cw, cx, focusY = -1;
        if (it < Duel.SHOT_WANDERER) {
            float u = ease(it / Duel.SHOT_WANDERER);
            cw = 1650; cx = -1380 + 860 * u;
        } else if (it < Duel.SHOT_REN) {
            float u = (it - Duel.SHOT_WANDERER) / (Duel.SHOT_REN - Duel.SHOT_WANDERER);
            cw = 640 - 100 * u; cx = d.p.x - 105 + 20 * u; focusY = 106;
        } else if (it < Duel.SHOT_BOTH) {
            float u = ease((it - Duel.SHOT_REN) / (Duel.SHOT_BOTH - Duel.SHOT_REN));
            cw = 700 - 140 * u; cx = d.b.x + 100 - 20 * u; focusY = 140;
        } else {
            float u = ease(Math.min(1, (it - Duel.SHOT_BOTH) / (Duel.INTRO_LEN - Duel.SHOT_BOTH)));
            cw = 1180 - 250 * u; cx = (d.p.x + d.b.x) / 2;
        }
        camX = cx; camW = cw;
        sc = W / camW;
        float g0 = baseGround();
        lift = focusY >= 0 ? Math.max(0, H * 0.53f + focusY * sc - g0) : 0;
        groundY = g0 + lift;
        // (When the fight starts, the usual view carries on from the last shot)
        camX0 = camX; camW0 = camW;
        kickX = 0; kickV = 0;
    }

    private static float ease(float u) { u = Math.max(0, Math.min(1, u)); return u * u * (3 - 2 * u); }

    private float sx(float x) { return W / 2 + (x - camX) * sc; }

    private float sy(float y) { return groundY - y * sc; }

    private void poses(Duel d, float dt, float gdt) {
        // The Wanderer
        int key;
        Anim.Line line = null;
        float lt = 0;
        int fixed = -1;
        Duel.Fighter p = d.p;
        float blend = 0.12f;
        switch (p.state) {
            case Duel.P_GUARD: fixed = Anim.GUARD; key = 1; blend = 0.09f; break;
            case Duel.P_STUN:
                line = d.lastWasDeflect ? Anim.P_DEFLECTING : Anim.P_BLOCKING; lt = p.stateT; key = d.lastWasDeflect ? 2 : 18; blend = 0.035f;
                break;
            case Duel.P_ATTACK: line = Anim.ATTACK[Math.max(0, Math.min(2, d.combo))]; lt = p.stateT; key = 10 + d.combo; blend = 0.06f; break;
            case Duel.P_HIT: line = Anim.P_HURTING; lt = p.stateT; key = 3; blend = 0.035f; break;
            case Duel.P_DODGE: line = d.dodgeDir == p.face ? Anim.P_DODGE_FWD : Anim.P_DODGE_BACK; lt = p.stateT; key = 4; blend = 0.06f; break;
            case Duel.P_AIR: {
                float k = Math.max(0, Math.min(1, (p.vy + 300) / 800));
                Anim.blend(Anim.get(Anim.AIR_DOWN), Anim.get(Anim.AIR_UP), k * k * (3 - 2 * k), false, tmp);
                key = 5;
                break;
            }
            case Duel.P_AIRATK: line = Anim.P_AIRSTRIKE; lt = p.stateT; key = 6; blend = 0.05f; break;
            case Duel.P_HEAL: line = Anim.P_HEALING; lt = p.stateT; key = 7; break;
            case Duel.P_BROKEN: line = Anim.P_BREAKING; lt = p.stateT; key = 8; blend = 0.04f; break;
            case Duel.P_COUNTER: line = Anim.P_COUNTERING; lt = p.stateT; key = 9; blend = 0.05f; break;
            case Duel.P_FINISH: line = Anim.P_FINISHING; lt = p.stateT; key = 13; break;
            case Duel.P_DEAD: line = d.gaveUp ? Anim.P_GIVING_UP : Anim.P_DYING; lt = p.stateT; key = 14; blend = 0.06f; break;
            case Duel.P_THROWN: line = Anim.P_THROWN; lt = p.stateT; key = 15; blend = 0.04f; break;
            case Duel.P_RECOIL: line = Anim.P_RECOILING; lt = p.stateT; key = 16; blend = 0.035f; break;
            case Duel.P_WIN: line = Anim.P_WINNING; lt = p.stateT; key = 17; break;
            case Duel.P_FALLING: line = Anim.P_FALLING; lt = p.stateT; key = 19; blend = 0.04f; break;
            case Duel.P_REVIVE: line = Anim.P_REVIVING; lt = p.stateT; key = 20; blend = 0.1f; break;
            case Duel.P_INTRO: line = Anim.P_INTRO; lt = Math.max(0, d.introT); key = 21; blend = 0.2f; break;
            default: fixed = Anim.STANCE; key = 0; blend = 0.14f;
        }
        if (line != null) Anim.eval(line, lt, pWant);
        else if (fixed >= 0) Anim.copy(Anim.get(fixed), pWant);
        else Anim.copy(tmp, pWant);
        if (key != pKey) { System.arraycopy(pPose, 0, pFrom, 0, Rig.N); pBlend = pKey < 0 ? 1 : 0; pKey = key; pBlendTime = blend; }
        pBlend = Math.min(1, pBlend + gdt / pBlendTime);
        Anim.blend(pFrom, pWant, smooth(pBlend), false, pBlend, pPose);
        System.arraycopy(pPose, 0, tmp, 0, Rig.N);
        // Alive between moves: breathing, the weight of each step, a blade that shakes as posture runs out
        float breath = (float) Math.sin(t * 2.6f), breath2 = (float) Math.sin(t * 2.6f + 0.7f);
        if (key == 21) pWalk = walk(tmp, p.walk, p.face, pWalk, gdt);
        if (key == 0 || key == 1) {
            float k = key == 0 ? 1 : 0.6f;
            tmp[Rig.HIP_Y] += breath * 1.1f * k;
            tmp[Rig.TORSO] += breath2 * 1.3f * k;
            tmp[Rig.HEAD] -= breath2 * 1.2f * k;
            tmp[Rig.SWORD] += breath2 * 2.2f * k;
            tmp[Rig.HAND_Y] += breath * 0.8f * k;
            pWalk = walk(tmp, p.walk, p.face, pWalk, gdt);
            if (key == 0 && Math.abs(p.walk) < 8) {
                float u = (t - pFlourishAt) / 0.9f;
                if (u > 1 && t > pFlourishNext) { pFlourishAt = t; pFlourishNext = t + 5 + rnd.nextFloat() * 4; }
                if (u >= 0 && u <= 1) {
                    float bump = (float) Math.sin(Math.PI * u);
                    tmp[Rig.SWORD] += 42 * bump * (u < 0.5f ? 1 : 0.6f);
                    tmp[Rig.HAND_Y] += 6 * bump;
                    tmp[Rig.HAND_X] -= 4 * bump;
                    tmp[Rig.TORSO] += 3 * bump;
                    tmp[Rig.HEAD] -= 4 * bump;
                }
            } else pFlourishNext = Math.max(pFlourishNext, t + 3);
            float strain = p.posture / p.postureMax;
            if (key == 1 && strain > 0.55f) {
                float s = (strain - 0.55f) / 0.45f;
                tmp[Rig.SWORD] += (float) Math.sin(t * 47) * 2.6f * s;
                tmp[Rig.HAND_Y] += (float) Math.sin(t * 39 + 1) * 0.9f * s;
                tmp[Rig.HIP_Y] -= 3 * s;
            }
        } else if (key == 8 || key == 19) {
            // Heaving breaths (posture broken, or down on one knee)
            float b = (float) Math.sin(t * 5.2f);
            tmp[Rig.TORSO] += b * 3f;
            tmp[Rig.HEAD] += b * 2.5f;
            tmp[Rig.HIP_Y] += b * 1.2f;
        }
        springs(tmp, pShow, pVel, P_W, P_Z, gdt);

        // Ren
        Duel.Fighter b = d.b;
        line = null;
        fixed = -1;
        lt = b.stateT;
        switch (b.state) {
            case Duel.B_INTRO:
                if (d.introT >= 0) { line = Anim.R_INTRO_SCENE; lt = d.introT; } else line = Anim.R_INTRO;
                key = 100;
                break;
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
        if (key != bKey) { System.arraycopy(bPose, 0, bFrom, 0, Rig.N); bBlend = bKey < 0 ? 1 : 0; bKey = key; }
        bBlend = Math.min(1, bBlend + gdt / (key >= 200 ? 0.1f : 0.14f));
        Anim.blend(bFrom, bWant, smooth(bBlend), false, bBlend, bPose);
        System.arraycopy(bPose, 0, tmp, 0, Rig.N);
        if (key == 108 || key == 107 || key == 101) {
            float k = key == 101 ? 0.5f : 1;
            float br1 = (float) Math.sin(t * 2.1f + 2), br2 = (float) Math.sin(t * 2.1f + 2.7f);
            tmp[Rig.HIP_Y] += br1 * 0.9f * k;
            tmp[Rig.TORSO] += br2 * 1.1f * k;
            tmp[Rig.HEAD] -= br2 * 0.9f * k;
            tmp[Rig.SWORD] += br2 * 1.6f * k;
            if (key == 108) bWalk = walk(tmp, b.walk, b.face, bWalk, gdt, true);
            if (key == 108 && Math.abs(b.walk) < 8) {
                float u = (t - bFlourishAt) / 0.75f;
                if (u > 1 && t > bFlourishNext) { bFlourishAt = t; bFlourishNext = t + 6 + rnd.nextFloat() * 4; }
                if (u >= 0 && u <= 1) {
                    // One full turn of the long blade in her hand, and back into her stance
                    float e = u * u * (3 - 2 * u);
                    tmp[Rig.SWORD] += 360 * e;
                    tmp[Rig.TWO] = Math.min(tmp[Rig.TWO], 1 - (float) Math.sin(Math.PI * u));
                    tmp[Rig.HAND_X] += 6 * (float) Math.sin(Math.PI * u);
                    tmp[Rig.TORSO] -= 3 * (float) Math.sin(Math.PI * u);
                }
            } else if (key != 108) bFlourishNext = Math.max(bFlourishNext, t + 3);
        } else if (key == 104) {
            float h = (float) Math.sin(t * 4.6f);
            tmp[Rig.TORSO] += h * 3f;
            tmp[Rig.HEAD] += h * 2f;
        }
        springs(tmp, bShow, bVel, B_W, B_Z, gdt);
        springsOn = true;
    }

    /** Moves [show] toward [want] through springs (parts without a spring follow exactly). */
    private void springs(float[] want, float[] show, float[] vel, float[] w, float[] z, float dt) {
        if (!springsOn) {
            System.arraycopy(want, 0, show, 0, Rig.N);
            for (int j = 0; j < Rig.N; j++) vel[j] = 0;
            return;
        }
        int steps = Math.max(1, (int) Math.ceil(dt / (1 / 240f)));
        float h = dt / steps;
        for (int j = 0; j < Rig.N; j++) {
            if (w[j] <= 0 || dt <= 0) {
                if (w[j] <= 0) { show[j] = want[j]; vel[j] = 0; }
                continue;
            }
            boolean angle = j == Rig.TORSO || j == Rig.HEAD || j == Rig.SWORD;
            float om = w[j], ze = z[j];
            for (int s = 0; s < steps; s++) {
                float err = want[j] - show[j];
                if (angle) { while (err > 180) err -= 360; while (err < -180) err += 360; }
                vel[j] += (om * om * err - 2 * ze * om * vel[j]) * h;
                show[j] += vel[j] * h;
            }
            if (angle) {
                // (Kept close to the wanted angle's own number, so the body's sums never drift by whole turns)
                float err = want[j] - show[j];
                while (err > 180) { show[j] += 360; err -= 360; }
                while (err < -180) { show[j] -= 360; err += 360; }
            }
        }
    }

    /** Each new impact knocks the bodies (through their springs) and the view. */
    private void reactions(Duel d, float dt) {
        if (d.impSerial == seenImp) {
            // (Landing from a jump: the knees take it)
            if (lastPY > 1 && d.p.y <= 0) pVel[Rig.HIP_Y] -= 260;
            lastPY = d.p.y;
            return;
        }
        lastPY = d.p.y;
        for (int i = 0; i < Duel.IMP_CAP; i++) {
            if (d.impT[i] < 0 || d.impId[i] <= seenImp) continue;
            float dir = d.impDir[i];
            switch (d.impKind[i]) {
                case Duel.IMP_PARRY:
                case Duel.IMP_PARRY_HEAVY: {
                    boolean big = d.impKind[i] == Duel.IMP_PARRY_HEAVY;
                    pVel[Rig.SWORD] += big ? 720 : 520;
                    if (big) startImpactFrame(d, i, 0.055f);
                    pVel[Rig.TORSO] += big ? 110 : 70;
                    pVel[Rig.HEAD] += 140;
                    pVel[Rig.HIP_X] -= 40;
                    bVel[Rig.TORSO] += big ? 120 : 70;
                    bVel[Rig.HEAD] += 90;
                    punch += big ? 0.04f : 0.025f;
                    break;
                }
                case Duel.IMP_GUARD:
                    pVel[Rig.TORSO] += 150;
                    pVel[Rig.HIP_Y] -= 140;
                    pVel[Rig.SWORD] += 380;
                    pVel[Rig.HAND_Y] -= 120;
                    pVel[Rig.HEAD] += 120;
                    kickV -= d.p.face * 90 * dp;
                    break;
                case Duel.IMP_HURT:
                    pVel[Rig.TORSO] += 260;
                    pVel[Rig.HEAD] += 420;
                    pVel[Rig.HIP_X] -= 90;
                    pVel[Rig.SWORD] -= 300;
                    kickV += dir * 160 * dp;
                    punch += 0.015f;
                    hurtPulse = 1;
                    break;
                case Duel.IMP_HIT:
                    bVel[Rig.TORSO] += 200;
                    bVel[Rig.HEAD] += 320;
                    bVel[Rig.HIP_X] -= 70;
                    pVel[Rig.SWORD] += 60;
                    kickV += dir * 110 * dp;
                    punch += 0.014f;
                    break;
                case Duel.IMP_REN_GUARD:
                    pVel[Rig.SWORD] += 420;
                    pVel[Rig.HAND_X] -= 60;
                    pVel[Rig.TORSO] += 40;
                    bVel[Rig.TORSO] += 60;
                    break;
                case Duel.IMP_REN_PARRY:
                    pVel[Rig.SWORD] += 700;
                    pVel[Rig.TORSO] += 180;
                    pVel[Rig.HEAD] += 200;
                    punch += 0.02f;
                    break;
                case Duel.IMP_FINISH:
                    bVel[Rig.TORSO] += 300;
                    bVel[Rig.HEAD] += 420;
                    punch += 0.06f;
                    startImpactFrame(d, i, 0.1f);
                    break;
                case Duel.IMP_BREAK:
                    bVel[Rig.TORSO] -= 260;
                    bVel[Rig.HEAD] -= 300;
                    bVel[Rig.HIP_Y] -= 200;
                    punch += 0.05f;
                    startImpactFrame(d, i, 0.085f);
                    break;
                case Duel.IMP_PHASE:
                    punch += 0.04f;
                    startImpactFrame(d, i, 0.07f);
                    break;
                case Duel.IMP_STORM_HELD:
                    pVel[Rig.TORSO] += 220;
                    pVel[Rig.HIP_Y] -= 260;
                    pVel[Rig.SWORD] += 300;
                    punch += 0.05f;
                    startImpactFrame(d, i, 0.09f);
                    break;
                case Duel.IMP_STORM_HIT:
                    pVel[Rig.TORSO] += 300;
                    pVel[Rig.HEAD] += 420;
                    punch += 0.06f;
                    hurtPulse = 1;
                    startImpactFrame(d, i, 0.11f);
                    break;
                case Duel.IMP_STAMP:
                    bVel[Rig.TORSO] += 200;
                    bVel[Rig.HIP_Y] -= 150;
                    punch += 0.02f;
                    break;
            }
        }
        seenImp = d.impSerial;
    }

    private void startImpactFrame(Duel d, int i, float time) {
        impactFrame = Math.max(impactFrame, time);
        impactX = d.impX[i]; impactY = d.impY[i]; impactDir = d.impDir[i];
        impactAng = d.impKind[i] == Duel.IMP_BREAK || d.impKind[i] == Duel.IMP_PHASE ? 12 : d.impAng[i];
    }

    /** Walking: the feet take turns stepping, the body leans into it (backward steps run the other way). */
    private float walk(float[] pose, float speed, float face, float phase, float dt) { return walk(pose, speed, face, phase, dt, false); }

    private float walk(float[] pose, float speed, float face, float phase, float dt, boolean canRun) {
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
        pose[Rig.HIP_Y] -= Math.abs(a) * 3.5f * amp;
        pose[Rig.HIP_X] += dir * 3 * amp;
        pose[Rig.TORSO] -= dir * 5 * amp;
        pose[Rig.SWORD] += a * 2.5f * amp;
        pose[Rig.FREE_X] += a * 6 * amp;
        // Running (Ren closing in from far off): longer strides, the body low and leaning hard, the blade trailed back
        float run = canRun ? Math.max(0, Math.min(1, (s - 200) / 90)) : 0;
        if (run > 0 && dir > 0) {
            pose[Rig.FF_X] += a * 12 * run;
            pose[Rig.FB_X] -= a * 12 * run;
            pose[Rig.FF_Y] += Math.max(0, b) * 8 * run;
            pose[Rig.FB_Y] += Math.max(0, -b) * 8 * run;
            pose[Rig.HIP_Y] -= (6 + Math.abs(a) * 4) * run;
            pose[Rig.TORSO] -= 14 * run;
            pose[Rig.HEAD] += 8 * run;
            pose[Rig.SWORD] = pose[Rig.SWORD] + (-150 - pose[Rig.SWORD]) * run * 0.8f;
            pose[Rig.HAND_X] -= 10 * run;
            pose[Rig.TWO] *= 1 - run;
        }
        return phase;
    }

    private static float smooth(float k) { return k * k * (3 - 2 * k); }

    // ------------------------------------------------------------------ cloth, hair, trails

    private void cloth(Duel d, float dt) {
        float wind = -120 + 45 * (float) Math.sin(t * 0.7f) + (d.phase == 2 ? -80 : 0);
        // The Wanderer's scarf, from the back of the neck, and the tail of his coat
        chain(scarfX, scarfY, scarfPX, scarfPY, CH, pr.chestX - pr.face * 3, pr.chestY - 2, 8.5f, wind, dt);
        chain(coatX, coatY, coatPX, coatPY, CT, pr.hipX - pr.face * 11, pr.hipY + 8, 8f, wind * 0.6f - pr.face * 40, dt);
        // Ren's long hair, from the back of her head, streaming out behind her, and the ends of her sash
        float hw = -br.face * (150 + (d.phase == 2 ? 120 : 0)) + 40 * (float) Math.sin(t * 0.9f);
        chain(hairX, hairY, hairPX, hairPY, CH, br.headX - br.face * 7 * br.size, br.headY + 6, 9.5f, hw, dt);
        chain(hair2X, hair2Y, hair2PX, hair2PY, CT, br.headX - br.face * 9 * br.size, br.headY + 1, 8.5f, hw * 1.1f, dt);
        chain(sashX, sashY, sashPX, sashPY, CT, br.hipX - br.face * 14 * br.size, br.hipY + 8, 7.5f, hw * 0.7f, dt);
    }

    private void chain(float[] x, float[] y, float[] px, float[] py, int n, float ax, float ay, float seg, float wind, float dt) {
        if (x[0] == 0 && y[0] == 0) {
            for (int i = 0; i < n; i++) { x[i] = px[i] = ax; y[i] = py[i] = ay - i * seg; }
        }
        x[0] = ax; y[0] = ay; px[0] = ax; py[0] = ay;
        if (dt > 0) {
            float step = Math.min(dt, 1 / 30f);
            for (int i = 1; i < n; i++) {
                float vx = (x[i] - px[i]) * 0.9f, vy = (y[i] - py[i]) * 0.9f;
                px[i] = x[i]; py[i] = y[i];
                float flutter = (float) Math.sin(t * 9 + i * 0.8f) * 120;
                x[i] += vx + (wind + flutter * 0.5f) * step * step * (0.4f + i * 0.12f);
                y[i] += vy + (-950 + flutter) * step * step;
            }
            for (int it = 0; it < 4; it++) {
                for (int i = 1; i < n; i++) {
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
            for (int i = 1; i < n; i++) if (y[i] < 2) y[i] = 2;
        }
    }

    /** Remembers where the blade was over the last moments (the arc a fast swing leaves behind). */
    private void trail(Rig r, float[] tip, float[] mid, float[] age, float dt) {
        if (dt <= 0) return;
        for (int i = TR - 1; i > 0; i--) {
            tip[i * 2] = tip[(i - 1) * 2]; tip[i * 2 + 1] = tip[(i - 1) * 2 + 1];
            mid[i * 2] = mid[(i - 1) * 2]; mid[i * 2 + 1] = mid[(i - 1) * 2 + 1];
            age[i] = age[i - 1] + dt;
        }
        tip[0] = r.tipX; tip[1] = r.tipY;
        mid[0] = r.handX + (r.tipX - r.handX) * 0.4f; mid[1] = r.handY + (r.tipY - r.handY) * 0.4f;
        age[0] = 0;
    }

    /**
     * The arc a cut leaves: a crescent along the path of the blade's tip, widest where the blade is now and tapering
     * to nothing behind, with a white-hot cutting edge. Only fast swings leave one.
     */
    private void drawTrail(Gfx g, float[] tip, float[] mid, float[] age, int rgb, float ox, float oy) {
        final float life = 0.11f;
        // The run of fast-moving samples, newest first
        int s0 = -1, s1 = -1;
        for (int i = 0; i < TR - 1; i++) {
            if (age[i + 1] > life) break;
            float dx = tip[i * 2] - tip[i * 2 + 2], dy = tip[i * 2 + 1] - tip[i * 2 + 3];
            float speed = (float) Math.sqrt(dx * dx + dy * dy) / Math.max(1e-3f, age[i + 1] - age[i]);
            boolean fast = speed > 2100;
            if (fast && s0 < 0) s0 = i;
            if (fast) s1 = i + 1;
            else if (s0 >= 0) break;
        }
        if (s0 < 0 || s1 - s0 < 2) return;
        int n = s1 - s0 + 1;
        float fadeNew = 1 - age[s0] / life;
        // The crescent: out along the tips, back along a line that closes in on them toward the tail
        for (int band = 0; band < 2; band++) {
            float widest = band == 0 ? 0.62f : 0.2f;
            int k = 0;
            for (int j = 0; j < n; j++) {
                int i = s0 + j;
                poly[k++] = sx(tip[i * 2]) + ox; poly[k++] = sy(tip[i * 2 + 1]) + oy;
            }
            for (int j = n - 1; j >= 0; j--) {
                int i = s0 + j;
                float u = j / (float) (n - 1), w = widest * (float) Math.pow(1 - u, 0.9f) + 0.015f;
                float ix = tip[i * 2] + (mid[i * 2] - tip[i * 2]) * w / 0.6f, iy = tip[i * 2 + 1] + (mid[i * 2 + 1] - tip[i * 2 + 1]) * w / 0.6f;
                poly[k++] = sx(ix) + ox; poly[k++] = sy(iy) + oy;
            }
            if (band == 0) g.color(((int) (115 * fadeNew) << 24) | rgb);
            else g.color(argb((int) (185 * fadeNew), 255, 255, 255));
            g.poly(poly, n * 2);
        }
        // The cutting edge: a white line along the tips, thick at the blade, thinning behind
        for (int j = 0; j < n - 1; j++) {
            int i = s0 + j;
            float u = j / (float) (n - 1);
            g.color(argb((int) (255 * fadeNew * (1 - u * 0.7f)), 255, 255, 255));
            g.line(sx(tip[i * 2]) + ox, sy(tip[i * 2 + 1]) + oy, sx(tip[i * 2 + 2]) + ox, sy(tip[i * 2 + 3]) + oy, (2.6f * (1 - u) + 0.4f) * dp);
        }
    }

    // ------------------------------------------------------------------ afterimages and impact frames

    private static final int GH = 4;
    private final Rig[] pGhost = new Rig[GH], bGhost = new Rig[GH];
    private final float[] pGhostAt = new float[GH], bGhostAt = new float[GH];
    private int pGhostNext, bGhostNext;
    private float pGhostClock = -10, bGhostClock = -10;
    /** The impact frame: for a moment after the biggest blows the picture turns to stark silhouettes. */
    private float impactFrame, impactX, impactY, impactAng, impactDir;

    /** Whether the Wanderer leaves afterimages now (fast, committed moves). */
    private static boolean pGhosting(Duel d) {
        Duel.Fighter p = d.p;
        switch (p.state) {
            case Duel.P_DODGE: case Duel.P_AIRATK: return true;
            case Duel.P_ATTACK: return d.combo == 2 && p.stateT > 0.26f && p.stateT < 0.46f;
            case Duel.P_FINISH: return p.stateT > 0.48f && p.stateT < 0.72f;
            case Duel.P_COUNTER: return p.stateT < 0.22f;
            default: return false;
        }
    }

    /** Whether Ren leaves afterimages now (her dashes, leaps, lunges and grabs: each move says when). */
    private static boolean bGhosting(Duel d) {
        if (d.b.state != Duel.B_ATTACK || d.move < 0) return false;
        Duel.Move m = Duel.MOVE[d.move];
        return m.blurFrom >= 0 && d.moveT > m.blurFrom && d.moveT < m.blurTo;
    }

    /** Whether she's turned round mid-spin (her back to you for a moment). */
    private static boolean spinning(Duel d) {
        if (d.b.state != Duel.B_ATTACK || d.move < 0) return false;
        Duel.Move m = Duel.MOVE[d.move];
        return m.spinFrom >= 0 && d.moveT > m.spinFrom && d.moveT < m.spinTo;
    }

    private void ghosts(Duel d) {
        float now = d.time;
        if (pGhosting(d) && now - pGhostClock > 0.03f) {
            if (pGhost[pGhostNext] == null) pGhost[pGhostNext] = new Rig();
            pGhost[pGhostNext].copyFrom(pr); pGhostAt[pGhostNext] = now; pGhostNext = (pGhostNext + 1) % GH; pGhostClock = now;
        }
        if (bGhosting(d) && now - bGhostClock > 0.03f) {
            if (bGhost[bGhostNext] == null) bGhost[bGhostNext] = new Rig();
            bGhost[bGhostNext].copyFrom(br); bGhostAt[bGhostNext] = now; bGhostNext = (bGhostNext + 1) % GH; bGhostClock = now;
        }
    }

    private void drawGhosts(Gfx g, Duel d, Rig[] gh, float[] at, int rgb, boolean boss, float ox, float oy) {
        for (int i = 0; i < GH; i++) {
            if (gh[i] == null) continue;
            float age = d.time - at[i];
            if (age < 0 || age > 0.16f) continue;
            int a = (int) (95 * (1 - age / 0.16f));
            silhouette(g, gh[i], (a << 24) | rgb, boss, ox, oy);
        }
    }

    /** A whole fighter in one flat colour (an afterimage, or the stark white of an impact frame). */
    private void silhouette(Gfx g, Rig r, int col, boolean boss, float ox, float oy) {
        limb(g, r.shoulderX, r.shoulderY, r.elbow2X, r.elbow2Y, r.hand2X, r.hand2Y, 10, 8.5f, col, ox, oy);
        leg(g, r.hipX, r.hipY, r.kneeBX, r.kneeBY, r.footBX, r.footBY, r.face, col, ox, oy);
        leg(g, r.hipX, r.hipY, r.kneeFX, r.kneeFY, r.footFX, r.footFY, r.face, col, ox, oy);
        tunic(g, r, col, ox, oy, boss);
        torso(g, r, col, ox, oy);
        head(g, r, col, ox, oy);
        if (!boss) hat(g, r, col, ox, oy);
        limb(g, r.shoulderX, r.shoulderY, r.elbowX, r.elbowY, r.handX, r.handY, 11, 9.5f, col, ox, oy);
        g.color(col);
        g.line(sx(r.handX) + ox, sy(r.handY) + oy, sx(r.tipX) + ox, sy(r.tipY) + oy, 3.4f * sc);
    }

    /** The impact frame itself: near-black, the two of them in white, and the blow's red stroke across. */
    private void drawImpactFrame(Gfx g, float ox, float oy) {
        g.color(0xF2080609);
        g.fillRect(0, 0, W, H);
        silhouette(g, br, 0xFFF6F0EA, true, ox, oy);
        silhouette(g, pr, 0xFFFFFFFF, false, ox, oy);
        double ang = Math.toRadians(impactAng);
        float ux = (float) Math.cos(ang) * impactDir, uy = -(float) Math.sin(ang);
        float x = sx(impactX) + ox, y = sy(impactY) + oy, len = W * 0.45f;
        poly[0] = x - ux * len; poly[1] = y - uy * len;
        poly[2] = x - uy * 7 * dp; poly[3] = y + ux * 7 * dp;
        poly[4] = x + ux * len; poly[5] = y + uy * len;
        poly[6] = x + uy * 7 * dp; poly[7] = y - ux * 7 * dp;
        g.color(0xFFE0202E);
        g.poly(poly, 4);
    }

    // ------------------------------------------------------------------ the scene

    /** The horizon (fixed on the screen, so the sky and mountains can be built once). */
    private float horizon() { return groundY - H * 0.045f; }

    /** The ground line and horizon as the kept pictures of the far scenery were drawn (before any shift). */
    private float baseGround() { return H * 0.8f; }

    private float baseHz() { return baseGround() - H * 0.045f; }

    /** How far the far scenery slides as the view moves (a fixed measure, so a close view doesn't swing it). */
    private float bgShift(float par) { return -camX * (W / 1000f) * par; }

    private void scenery(Gfx g, Duel d, float dt, float ox, float oy) {
        if (g != layersFor || W != layersW || H != layersH || dp != layersDp) buildLayers(g);
        float hz = horizon();
        // The sky (with the sun, clouds and the first stars)
        float skyX = -0.05f * W;
        if (lift > 0) {
            g.color(SKY_TOP);
            g.fillRect(0, 0, W, lift + 1);
        }
        if (skyLayer >= 0) g.drawLayer(skyLayer, skyX, lift, 1 / SKY_S, 255);
        else skyContent(g, 1, skyX + 0.05f * W, lift);
        // Phase two: the sky darkens and lightning walks the far peaks
        float stormWant = d.phase == 2 && d.b.state != Duel.B_DEAD ? 1 : 0;
        stormK += (stormWant - stormK) * Math.min(1, dt * 0.8f);
        if (stormK > 0.01f) {
            g.color(argb((int) (95 * stormK), 22, 18, 46));
            g.fillRect(0, 0, W, hz + 2);
        }
        float sk = stormCharge(d);
        if (sk > 0) {
            g.color(argb((int) (120 * sk), 14, 16, 40));
            g.fillRect(0, 0, W, H);
        }
        if (!lowQuality) birds(g, ox);
        float span = 1.5f * W;
        for (int l = 0; l < 3; l++) {
            // (Each range is one picture, repeated side by side as far as the view goes)
            float left = -0.25f * W + bgShift(PAR[l]) + ox * PAR[l];
            float start = left - (float) Math.ceil(left / span) * span;
            for (float x = start; x < W; x += span) {
                if (mLayer[l] >= 0) g.drawLayer(mLayer[l], x, mLayerTop[l] + lift, 1 / mLayerS[l], 255);
                else mountainContent(g, l, 1, x, lift);
            }
            if (l == 0) lightning(g, d, dt);
            if (l == 1 && !lowQuality) rays(g);
        }
        if (stormK > 0.01f) {
            g.color(argb((int) (50 * stormK), 22, 18, 46));
            g.fillRect(0, hz - H * 0.3f, W, groundY);
        }
        // The plain beyond the pass, in the haze
        g.vGradient(0, hz, W, groundY + 2, PLAIN_TOP, PLAIN_LOW);
        if (!lowQuality) g.vGradient(0, hz - H * 0.05f, W, hz + H * 0.03f, 0x00F4C09A, 0x66F4C09A);
        // Things standing along the pass, nearer and nearer
        landmarks(g, ox, oy);
        fence(g, ox, oy);
        lanterns(g, d, ox, oy);
        if (!lowQuality) farGrass(g, ox, oy);
        ground(g, ox, oy);
        worldEnd(g, Duel.RIGHT, 1, ox, oy);
        worldEnd(g, Duel.LEFT, -1, ox, oy);
        petals(g, d, dt, true);
        bannersAndPines(g, ox, oy);
    }

    /** Whether a thing at [x] stands on the pass (not out past either end of it). */
    private static boolean onPass(float x, float margin) { return x > Duel.LEFT + margin && x < Duel.RIGHT - margin; }

    /** Gates, shrines, bell frames and watchtowers, one now and then along the pass (and open ground between). */
    private void landmarks(Gfx g, float ox, float oy) {
        float par = 0.82f, slot = 1100;
        float reach = W * 0.7f / (sc * par) + 300;
        int n0 = (int) Math.floor((camX - reach) / slot), n1 = (int) Math.floor((camX + reach) / slot);
        for (int n = n0; n <= n1; n++) {
            float x;
            int kind;
            if (n == 0) { x = -420; kind = 0; }
            else if (n == 1) { x = 480; kind = 1; }
            else {
                x = n * slot + (hash(n * 3.17f + 0.5f) - 0.5f) * slot * 0.5f;
                kind = (int) (hash(n * 7.31f + 2.2f) * 6);
            }
            if (!onPass(x, 500)) continue;
            switch (kind) {
                case 0: gate(g, x, ox, oy); break;
                case 1: shrine(g, x, ox, oy); break;
                case 2: bellFrame(g, x, ox, oy); break;
                case 3: watchtower(g, x, ox, oy); break;
                default: break; // (open ground)
            }
        }
    }

    private void lanterns(Gfx g, Duel d, float ox, float oy) {
        float slot = 570;
        float reach = W * 0.7f / (sc * 0.96f) + 100;
        int n0 = (int) Math.floor((camX - reach - 290) / slot), n1 = (int) Math.floor((camX + reach - 290) / slot);
        for (int n = n0; n <= n1; n++) {
            float x = n * slot + 290;
            if (n != 0 && n != -1 && hash(n * 5.7f + 1) < 0.35f) continue;
            if (!onPass(x, 300)) continue;
            lantern(g, x, d, ox, oy);
        }
    }

    /** Banners on tall poles and old pines, every so often along the pass. */
    private void bannersAndPines(Gfx g, float ox, float oy) {
        float reach = camW * 0.8f + 300;
        int n0 = (int) Math.floor((camX - reach) / 1700), n1 = (int) Math.floor((camX + reach) / 1700);
        for (int n = n0; n <= n1; n++) {
            float x = n * 1700 + 850;
            if (!onPass(x, 400)) continue;
            boolean blue = (n & 1) == 0;
            banner(g, x, blue ? 0xFF2C3A5E : 0xFF6A1A26, blue ? 0 : 1, ox, oy);
        }
        n0 = (int) Math.floor((camX - reach) / 1300); n1 = (int) Math.floor((camX + reach) / 1300);
        for (int n = n0; n <= n1; n++) {
            float h = hash(n * 9.13f + 4);
            if (h < 0.3f) continue;
            float x = n * 1300 + 650 + (h - 0.5f) * 300;
            if (!onPass(x, 400)) continue;
            pine(g, x, 0.85f + 0.25f * h, ox, oy);
            if (h > 0.65f) pine(g, x - 120, 0.7f + 0.15f * h, ox, oy);
        }
    }

    /**
     * Where the pass ends: the stone floor stops at a drop into the mist, and an old rope bridge that once crossed
     * it hangs broken. [dir] 1 for the right end, -1 for the left.
     */
    private void worldEnd(Gfx g, float end, float dir, float ox, float oy) {
        float e = end + dir * 25;
        float ex = sx(e) + ox;
        if (dir > 0 ? ex > W + 40 * dp : ex < -40 * dp) return;
        float gy = groundY + oy, hz = horizon();
        float l = dir > 0 ? ex : 0, r = dir > 0 ? W : ex;
        // The drop: mist below, the far plain dimly beyond
        g.vGradient(l, hz, r, H, 0xFF9A7088, 0xFF2A1A30);
        if (!lowQuality) {
            for (int i = 0; i < 4; i++) {
                float mx = ex + dir * (120 + i * 140) * sc + (float) Math.sin(t * 0.3f + i) * 30 * sc;
                g.glow(mx, gy + (40 + i * 25) * sc, 160 * sc, 0x40E8C0C8);
            }
        }
        // The cut end of the stone floor
        g.color(0xFF1A1220);
        g.fillRect(Math.min(ex, ex - dir * 6 * dp), gy - 1 * dp, Math.max(ex, ex - dir * 6 * dp), H);
        g.color(EDGE);
        g.line(ex - dir * 6 * dp, gy - 1 * dp, ex, gy - 1 * dp, 2 * dp);
        // Two posts, and the bridge: its ropes sag out over the drop, the planks give out, and the rest hangs
        float postX = e - dir * 12;
        for (int k = 0; k < 2; k++) {
            float pxw = postX - dir * k * 14, top = 70 + k * 6;
            g.color(0xFF22141C);
            g.line(sx(pxw) + ox, gy, sx(pxw) + ox, sy(top) + oy, 7 * sc);
            g.fillCircle(sx(pxw) + ox, sy(top) + oy, 5 * sc);
        }
        float sway = (float) Math.sin(t * 0.9f) * 6;
        int n = 0;
        for (int i = 0; i <= 10; i++) {
            float u = i / 10f, x = postX + dir * u * 260, y = 62 - (float) Math.sin(u * Math.PI * 0.8f) * 46 - u * 20;
            poly[n++] = sx(x) + ox; poly[n++] = sy(y) + oy;
        }
        // (Then it drops away: the end of the rope hanging down into the mist)
        poly[n++] = sx(postX + dir * 268 + sway) + ox; poly[n++] = sy(-60) + oy;
        poly[n++] = sx(postX + dir * 262 + sway * 1.6f) + ox; poly[n++] = sy(-170) + oy;
        g.color(0xFFB49870);
        g.polyline(poly, 13, 2.2f * sc);
        // Planks along the first stretch
        g.color(0xFF3A2A26);
        for (int i = 1; i <= 6; i++) {
            float u = i / 10f, x = postX + dir * u * 260, y = 62 - (float) Math.sin(u * Math.PI * 0.8f) * 46 - u * 20;
            g.line(sx(x - dir * 8) + ox, sy(y - 3) + oy, sx(x + dir * 8) + ox, sy(y - 3) + oy, 4 * sc);
        }
        // A last plank dangling from the broken end
        g.line(sx(postX + dir * 230) + ox, sy(18) + oy, sx(postX + dir * 236 + sway) + ox, sy(-20) + oy, 4 * sc);
    }

    /** A wooden frame with a bronze bell hanging in it. */
    private void bellFrame(Gfx g, float x, float ox, float oy) {
        float par = 0.82f, k = sc * 0.78f;
        float cx = farX(x, par, ox), base = groundY - H * 0.018f + oy * 0.5f;
        if (cx < -160 * k || cx > W + 160 * k) return;
        int wood = 0xFF2E1A22, lit = 0xFFB87462;
        g.color(wood);
        g.line(cx - 60 * k, base, cx - 54 * k, base - 170 * k, 9 * k);
        g.line(cx + 60 * k, base, cx + 54 * k, base - 170 * k, 9 * k);
        // The roof over it
        poly[0] = cx - 96 * k; poly[1] = base - 166 * k;
        poly[2] = cx; poly[3] = base - 204 * k;
        poly[4] = cx + 96 * k; poly[5] = base - 166 * k;
        poly[6] = cx + 70 * k; poly[7] = base - 172 * k;
        poly[8] = cx - 70 * k; poly[9] = base - 172 * k;
        g.color(0xFF1C1018);
        g.poly(poly, 5);
        g.color(lit);
        g.line(poly[0], poly[1], poly[2], poly[3], 1.5f * dp);
        g.line(poly[2], poly[3], poly[4], poly[5], 1.5f * dp);
        // The bell, swaying a little
        float sw = (float) Math.sin(t * 0.8f + x) * 3 * k;
        g.color(0xFF3A2A1A);
        g.line(cx, base - 166 * k, cx + sw * 0.5f, base - 150 * k, 2.5f * k);
        poly[0] = cx - 20 * k + sw; poly[1] = base - 150 * k;
        poly[2] = cx + 20 * k + sw; poly[3] = base - 150 * k;
        poly[4] = cx + 26 * k + sw; poly[5] = base - 92 * k;
        poly[6] = cx - 26 * k + sw; poly[7] = base - 92 * k;
        g.color(0xFF5A4A2E);
        g.poly(poly, 4);
        g.color(0x99E0B070);
        g.line(cx + 18 * k + sw, base - 146 * k, cx + 24 * k + sw, base - 96 * k, 2 * k);
        g.color(0xFF3A2A1A);
        g.line(cx - 22 * k + sw, base - 112 * k, cx + 22 * k + sw, base - 112 * k, 2 * k);
    }

    /** A watchtower on stilts, a lamp lit at the top. */
    private void watchtower(Gfx g, float x, float ox, float oy) {
        float par = 0.82f, k = sc * 0.78f;
        float cx = farX(x, par, ox), base = groundY - H * 0.018f + oy * 0.5f;
        if (cx < -160 * k || cx > W + 160 * k) return;
        int wood = 0xFF2A1820, lit = 0xFFB87462;
        g.color(wood);
        g.line(cx - 44 * k, base, cx - 34 * k, base - 230 * k, 7 * k);
        g.line(cx + 44 * k, base, cx + 34 * k, base - 230 * k, 7 * k);
        // Cross bracing
        g.line(cx - 42 * k, base - 20 * k, cx + 38 * k, base - 120 * k, 3.5f * k);
        g.line(cx + 42 * k, base - 20 * k, cx - 38 * k, base - 120 * k, 3.5f * k);
        g.line(cx - 38 * k, base - 120 * k, cx + 38 * k, base - 220 * k, 3.5f * k);
        g.line(cx + 38 * k, base - 120 * k, cx - 38 * k, base - 220 * k, 3.5f * k);
        // The lookout and its roof
        g.color(0xFF1C1018);
        g.fillRect(cx - 50 * k, base - 262 * k, cx + 50 * k, base - 228 * k);
        g.glow(cx, base - 246 * k, 50 * k, 0x55FFB060);
        g.color(0xFFE8A04E);
        g.fillRect(cx - 14 * k, base - 256 * k, cx + 14 * k, base - 236 * k);
        poly[0] = cx - 70 * k; poly[1] = base - 258 * k;
        poly[2] = cx; poly[3] = base - 300 * k;
        poly[4] = cx + 70 * k; poly[5] = base - 258 * k;
        g.color(0xFF1C1018);
        g.poly(poly, 3);
        g.color(lit);
        g.line(poly[0], poly[1], poly[2], poly[3], 1.5f * dp);
        g.line(poly[2], poly[3], poly[4], poly[5], 1.5f * dp);
    }

    private void buildLayers(Gfx g) {
        g.forgetLayers();
        layersFor = g; layersW = W; layersH = H; layersDp = dp;
        // The sky
        float sw = 1.1f * W, sh = baseGround() + 6 * dp;
        skyLayer = g.beginLayer((int) Math.ceil(sw * SKY_S), (int) Math.ceil(sh * SKY_S));
        if (skyLayer >= 0) {
            skyContent(g, SKY_S, 0.05f * W, 0);
            g.endLayer();
        }
        // The mountains, far to near
        float hz = baseHz();
        for (int l = 0; l < 3; l++) {
            float top = hz - 1.25f * H * HEIGHT[l] - 0.04f * H;
            float lw = 1.5f * W, lh = baseGround() + 6 * dp - top;
            float s = Math.min(M_S[l], 4000 / lw);
            mLayerS[l] = s;
            mLayerTop[l] = top;
            mLayer[l] = g.beginLayer((int) Math.ceil(lw * s), (int) Math.ceil(lh * s));
            if (mLayer[l] >= 0) {
                mountainContent(g, l, s, 0, -top);
                g.endLayer();
            }
        }
    }

    // (Drawing into a kept picture: x and y are screen pixels moved by (mx, my), then scaled by s)
    private float lx(float x, float s, float mx) { return (x + mx) * s; }

    private void skyContent(Gfx g, float s, float mx, float my) {
        float hz = baseHz();
        float x0 = lx(-0.05f * W, s, mx), x1 = lx(1.05f * W, s, mx);
        float y = my * s;
        g.vGradient(x0, y, x1, (hz * 0.24f + my) * s, SKY_TOP, SKY_HIGH);
        g.vGradient(x0, (hz * 0.24f + my) * s - 1, x1, (hz * 0.52f + my) * s, SKY_HIGH, SKY_MID);
        g.vGradient(x0, (hz * 0.52f + my) * s - 1, x1, (hz * 0.8f + my) * s, SKY_MID, SKY_ROSE);
        g.vGradient(x0, (hz * 0.8f + my) * s - 1, x1, (hz + my) * s + 1, SKY_ROSE, SKY_LOW);
        g.color(SKY_LOW);
        g.fillRect(x0, (hz + my) * s, x1, (baseGround() + 6 * dp + my) * s);
        Random r = new Random(21);
        // The first stars, high up
        for (int i = 0; i < 70; i++) {
            float sx = -0.05f * W + r.nextFloat() * 1.1f * W, sy = (float) Math.pow(r.nextFloat(), 1.6) * hz * 0.42f;
            int a = (int) (200 * (1 - sy / (hz * 0.42f)) * (0.4f + 0.6f * r.nextFloat()));
            g.color(argb(a, 255, 240, 230));
            g.fillCircle(lx(sx, s, mx), (sy + my) * s, (0.5f + r.nextFloat() * 0.9f) * dp * s);
        }
        // The low sun, its glow, and a haze lying along the horizon
        float sunX = W * 0.66f, sunY = hz * 0.62f;
        g.glow(lx(sunX, s, mx), (sunY + my) * s, H * 0.7f * s, 0x40FFD0A0);
        g.glow(lx(sunX, s, mx), (sunY + my) * s, H * 0.32f * s, 0x70FFDDB0);
        g.glow(lx(sunX, s, mx), (sunY + my) * s, H * 0.13f * s, 0xA0FFEFD4);
        g.color(SUN);
        g.fillCircle(lx(sunX, s, mx), (sunY + my) * s, H * 0.075f * s);
        g.color(0xFFFFF6E8);
        g.fillCircle(lx(sunX, s, mx), (sunY + my) * s, H * 0.062f * s);
        // Thin high cloud, lit from below
        for (int i = 0; i < 16; i++) {
            float cx = -0.05f * W + r.nextFloat() * 1.1f * W, cy = hz * (0.12f + r.nextFloat() * 0.38f);
            float len = W * (0.08f + r.nextFloat() * 0.18f), bend = (r.nextFloat() - 0.5f) * H * 0.02f;
            for (int k = 0; k < 6; k++) {
                float u = k / 5f;
                poly[k * 2] = lx(cx + len * (u - 0.5f), s, mx);
                poly[k * 2 + 1] = (cy + (float) Math.sin(u * Math.PI) * bend + my) * s;
            }
            float near = 1 - Math.min(1, Math.abs(cx - sunX) / W);
            g.color(argb((int) (40 + 70 * near), 255, 200 + (int) (40 * near), 190));
            g.polyline(poly, 6, (1.2f + r.nextFloat() * 2.5f) * dp * s);
        }
        // Long, low streaks of cloud lying over the horizon: dusky bodies with tops lit by the sun
        for (int i = 0; i < 11; i++) {
            float cx = -0.05f * W + r.nextFloat() * 1.1f * W, cy = hz * (0.58f + r.nextFloat() * 0.26f);
            float len = W * (0.1f + r.nextFloat() * 0.22f), th = H * (0.006f + r.nextFloat() * 0.012f);
            float near = 1 - Math.min(1, Math.abs(cx - sunX) / (W * 0.6f));
            int n = 0;
            for (int k = 0; k <= 8; k++) {
                float u = k / 8f, bulge = (float) Math.sin(u * Math.PI) * (0.7f + 0.3f * (float) Math.sin(u * 9 + i));
                poly[n++] = lx(cx + len * (u - 0.5f), s, mx); poly[n++] = (cy - th * bulge * 1.6f + my) * s;
            }
            for (int k = 8; k >= 0; k--) {
                float u = k / 8f, bulge = (float) Math.sin(u * Math.PI);
                poly[n++] = lx(cx + len * (u - 0.5f) * 0.94f, s, mx); poly[n++] = (cy + th * bulge * 0.5f + my) * s;
            }
            g.color(argb(150 + (int) (60 * near), 150 + (int) (40 * near), 92 + (int) (30 * near), 120));
            g.poly(poly, 18);
            // The lit top edge
            g.color(argb((int) (90 + 140 * near), 255, 214, 170));
            g.polyline(poly, 9, (0.9f + 1.4f * near) * dp * s);
        }
    }

    private void mountainContent(Gfx g, int l, float s, float mx, float my) {
        float hz = baseHz();
        float span = 1.5f * W, x0 = -0.25f * W;
        float[] ry = new float[RIDGE];
        for (int i = 0; i < RIDGE; i++) ry[i] = hz - ridge[l][i] * H * HEIGHT[l] + l * 6 * dp;
        float step = span / (RIDGE - 1);
        // (Coordinates here are relative to the layer's left edge, so the picture is placed by the caller)
        int n = 0;
        for (int i = 0; i < RIDGE; i++) { poly[n++] = (i * step + mx) * s; poly[n++] = (ry[i] + my) * s; }
        poly[n++] = (span + mx) * s; poly[n++] = (baseGround() + 6 * dp + my) * s;
        poly[n++] = mx * s; poly[n++] = (baseGround() + 6 * dp + my) * s;
        g.color(HILLS[l]);
        g.poly(poly, n / 2);
        // Faces turned to the sun catch its light
        float sunX = W * 0.66f - x0;
        int lit = HILLS_LIT[l];
        for (int i = 0; i < RIDGE - 1; i++) {
            float xa = i * step, xb = xa + step, slope = ry[i + 1] - ry[i];
            boolean facing = (xa + step / 2 < sunX) ? slope > 0 : slope < 0;
            if (!facing) continue;
            float k = Math.min(1, Math.abs(slope) / step * 1.4f);
            float depth = H * (0.07f - l * 0.015f);
            poly[0] = (xa + mx) * s; poly[1] = (ry[i] + my) * s;
            poly[2] = (xb + mx) * s; poly[3] = (ry[i + 1] + my) * s;
            poly[4] = (xb + mx) * s; poly[5] = (ry[i + 1] + depth * (0.6f + 0.4f * k) + my) * s;
            poly[6] = (xa + mx) * s; poly[7] = (ry[i] + depth * (0.6f + 0.4f * k) + my) * s;
            g.color((lit & 0x00FFFFFF) | ((int) (40 + 90 * k) << 24));
            g.poly(poly, 4);
        }
        Random r = new Random(40 + l);
        if (l == 0) {
            // Snow on the highest peaks
            for (int i = 0; i < RIDGE - 1; i++) {
                float h0 = ridge[l][i], h1 = ridge[l][i + 1];
                if (h0 < 0.86f && h1 < 0.86f) continue;
                float d0 = Math.max(0, h0 - 0.86f) * H * HEIGHT[l] * 1.4f, d1 = Math.max(0, h1 - 0.86f) * H * HEIGHT[l] * 1.4f;
                poly[0] = (i * step + mx) * s; poly[1] = (ry[i] + my) * s;
                poly[2] = ((i + 1) * step + mx) * s; poly[3] = (ry[i + 1] + my) * s;
                poly[4] = ((i + 1) * step + mx) * s; poly[5] = (ry[i + 1] + d1 + my) * s;
                poly[6] = (i * step + mx) * s; poly[7] = (ry[i] + d0 + my) * s;
                g.color(0xD8F6E2E2);
                g.poly(poly, 4);
            }
        }
        if (l >= 1) {
            // Pines along the ridge
            int trees = l == 2 ? 150 : 90;
            float th = H * (l == 2 ? 0.032f : 0.02f);
            int dark = l == 2 ? 0xFF261A2E : 0xFF4A3550;
            g.color(dark);
            for (int k = 0; k < trees; k++) {
                float fx = span * (0.02f + 0.96f * r.nextFloat());
                int i = Math.min(RIDGE - 2, (int) (fx / step));
                float u = fx / step - i;
                float y = ry[i] + (ry[i + 1] - ry[i]) * u + r.nextFloat() * th * 0.6f;
                float h = th * (0.6f + r.nextFloat() * 0.6f), w = h * 0.36f;
                for (int tier = 0; tier < 3; tier++) {
                    float ty = y - h * tier * 0.3f, tw = w * (1 - tier * 0.25f);
                    poly[0] = (fx - tw + mx) * s; poly[1] = (ty + my) * s;
                    poly[2] = (fx + tw + mx) * s; poly[3] = (ty + my) * s;
                    poly[4] = (fx + mx) * s; poly[5] = (ty - h * 0.5f + my) * s;
                    g.poly(poly, 3);
                }
            }
        }
        if (l == 1) {
            // A pagoda on the highest peak in the middle of the range
            int best = RIDGE / 3;
            for (int i = RIDGE / 3; i < RIDGE * 2 / 3; i++) if (ry[i] < ry[best]) best = i;
            pagoda(g, best * step, ry[best] + H * 0.004f, H * 0.075f, s, mx, my);
        }
        // Mist settling at the foot of the range
        g.vGradient(mx * s, (hz - H * (0.1f - l * 0.02f) + my) * s, (span + mx) * s, (baseGround() + 6 * dp + my) * s, MIST[l] & 0x00FFFFFF, MIST[l]);
    }

    private void pagoda(Gfx g, float x, float base, float h, float s, float mx, float my) {
        int col = 0xFF3C2A44;
        float tierH = h / 6, w = h * 0.42f;
        for (int k = 0; k < 5; k++) {
            float y0 = base - k * tierH, bw = w * (1 - k * 0.14f);
            // The walls
            g.color(col);
            g.fillRect((x - bw * 0.36f + mx) * s, (y0 - tierH * 0.75f + my) * s, (x + bw * 0.36f + mx) * s, (y0 + my) * s);
            // A lit window
            g.color(0xFFFFC27A);
            g.fillRect((x - bw * 0.06f + mx) * s, (y0 - tierH * 0.55f + my) * s, (x + bw * 0.06f + mx) * s, (y0 - tierH * 0.25f + my) * s);
            // The roof, its eaves turned up
            float ry = y0 - tierH * 0.75f;
            poly[0] = (x - bw * 0.62f + mx) * s; poly[1] = (ry - tierH * 0.12f + my) * s;
            poly[2] = (x - bw * 0.5f + mx) * s; poly[3] = (ry + my) * s;
            poly[4] = (x + bw * 0.5f + mx) * s; poly[5] = (ry + my) * s;
            poly[6] = (x + bw * 0.62f + mx) * s; poly[7] = (ry - tierH * 0.12f + my) * s;
            poly[8] = (x + bw * 0.3f + mx) * s; poly[9] = (ry - tierH * 0.32f + my) * s;
            poly[10] = (x - bw * 0.3f + mx) * s; poly[11] = (ry - tierH * 0.32f + my) * s;
            g.color(col);
            g.poly(poly, 6);
        }
        g.color(col);
        g.line((x + mx) * s, (base - 5 * tierH + my) * s, (x + mx) * s, (base - 6.3f * tierH + my) * s, Math.max(1, h * 0.025f * s));
    }

    /** Light falling from the low sun through the haze. */
    private void rays(Gfx g) {
        float hz = horizon();
        float sx0 = W * 0.66f, sy0 = (hz - lift) * 0.62f + lift;
        for (int i = 0; i < 6; i++) {
            float a = (float) Math.toRadians(100 + i * 13 + 4 * Math.sin(t * 0.13f + i));
            float spread = (float) Math.toRadians(3.2f + (i % 3));
            float len = H * 1.1f;
            poly[0] = sx0; poly[1] = sy0;
            poly[2] = sx0 + (float) Math.cos(a - spread) * len; poly[3] = sy0 + (float) Math.sin(a - spread) * len;
            poly[4] = sx0 + (float) Math.cos(a + spread) * len; poly[5] = sy0 + (float) Math.sin(a + spread) * len;
            int alpha = (int) (14 + 9 * Math.sin(t * 0.5f + i * 1.7f));
            g.color(argb(alpha, 255, 214, 170));
            g.poly(poly, 3);
        }
    }

    /** Now and then a few birds cross the sky. */
    private void birds(Gfx g, float ox) {
        float cycle = 30, u = (t % cycle) / 16f;
        if (u > 1) return;
        float hz = horizon();
        for (int i = 0; i < 6; i++) {
            float bx = W * (1.15f - u * 1.35f) + i * 26 * dp + (i % 2) * 10 * dp + ox * 0.1f;
            float by = hz * (0.38f + 0.03f * i) + (float) Math.sin(t * 0.8f + i) * 6 * dp;
            float flap = (float) Math.sin(t * 9 + i * 1.3f);
            float s = (5.5f - i * 0.3f) * dp;
            poly[0] = bx - s; poly[1] = by - s * 0.5f * flap;
            poly[2] = bx; poly[3] = by + s * 0.2f;
            poly[4] = bx + s; poly[5] = by - s * 0.5f * flap;
            g.color(0xAA2A1E2E);
            g.polyline(poly, 3, 1.4f * dp);
        }
    }

    private void lightning(Gfx g, Duel d, float dt) {
        if (stormK < 0.5f || lowQuality) { boltAge = -1; return; }
        lightT -= dt;
        if (lightT <= 0) {
            lightT = 5 + rnd.nextFloat() * 7;
            boltAge = 0;
            boltSeed = rnd.nextInt(1000);
            boltX = W * (0.1f + rnd.nextFloat() * 0.8f);
        }
        if (boltAge < 0) return;
        boltAge += dt;
        if (boltAge > 0.35f) { boltAge = -1; return; }
        // On, off for a blink, on again and fading
        float a = boltAge < 0.05f ? 1 : boltAge < 0.09f ? 0.1f : Math.max(0, 1 - (boltAge - 0.09f) / 0.26f);
        float hz = horizon();
        g.color(argb((int) (55 * a), 225, 220, 255));
        g.fillRect(0, 0, W, hz);
        Random r = new Random(boltSeed);
        float x = boltX, y = 0, end = hz - H * 0.12f;
        int n = 0;
        poly[n++] = x; poly[n++] = y;
        for (int i = 1; i <= 9; i++) {
            y = end * i / 9f;
            x += (r.nextFloat() - 0.5f) * W * 0.04f;
            poly[n++] = x; poly[n++] = y;
        }
        g.glow(boltX, end * 0.5f, H * 0.3f, argb((int) (60 * a), 200, 200, 255));
        g.color(argb((int) (230 * a), 240, 238, 255));
        g.polyline(poly, 10, 1.8f * dp);
    }

    // The far things are drawn smaller and move a little slower than the floor (they stand further back)
    private float farX(float x, float par, float ox) { return W / 2 + (x - camX) * sc * par + ox * par; }

    /** An old wooden gate over the way through the pass. */
    private void gate(Gfx g, float x, float ox, float oy) {
        float par = 0.82f, k = sc * 0.78f;
        float cx = farX(x, par, ox), base = groundY - H * 0.018f + oy * 0.5f;
        if (cx < -260 * k || cx > W + 260 * k) return;
        float postH = 240 * k, half = 105 * k;
        int wood = 0xFF3A1E22, dark = 0xFF24121A, lit = 0xFFC07A5E;
        // Posts, leaning in very slightly
        for (int side = -1; side <= 1; side += 2) {
            float px = cx + side * half;
            g.color(lit);
            g.line(px + 1.5f * dp, base, px + side * -4 * k + 1.5f * dp, base - postH, 15 * k);
            g.color(wood);
            g.line(px, base, px + side * -4 * k, base - postH, 14 * k);
            // Its foot, in a stone collar
            g.color(dark);
            g.fillRect(px - 11 * k, base - 12 * k, px + 11 * k, base);
        }
        // The tie beam, and the top beam with its ends turned up
        g.color(wood);
        g.line(cx - half - 22 * k, base - postH * 0.72f, cx + half + 22 * k, base - postH * 0.72f, 10 * k);
        float ty = base - postH - 6 * k;
        poly[0] = cx - half - 44 * k; poly[1] = ty - 16 * k;
        poly[2] = cx - half * 0.5f; poly[3] = ty - 3 * k;
        poly[4] = cx + half * 0.5f; poly[5] = ty - 3 * k;
        poly[6] = cx + half + 44 * k; poly[7] = ty - 16 * k;
        poly[8] = cx + half + 40 * k; poly[9] = ty + 6 * k;
        poly[10] = cx - half - 40 * k; poly[11] = ty + 6 * k;
        g.color(dark);
        g.poly(poly, 6);
        g.color(lit);
        g.line(poly[0], poly[1], poly[2], poly[3], 1.6f * dp);
        g.line(poly[2], poly[3], poly[4], poly[5], 1.6f * dp);
        g.line(poly[4], poly[5], poly[6], poly[7], 1.6f * dp);
        g.color(wood);
        g.fillRect(cx - half - 30 * k, ty + 6 * k, cx + half + 30 * k, ty + 16 * k);
        // The name board in the middle
        g.color(dark);
        g.fillRect(cx - 14 * k, ty + 14 * k, cx + 14 * k, base - postH * 0.72f - 5 * k);
        g.color(0xFFB89A58);
        g.line(cx, ty + 22 * k, cx, base - postH * 0.72f - 14 * k, 2.2f * k);
        // Paper streamers hanging from the tie beam
        for (int i = -2; i <= 2; i++) {
            float sxp = cx + i * 32 * k, sway = (float) Math.sin(t * 2.2f + i) * 3 * k;
            g.color(0xCCF2E8DA);
            g.line(sxp, base - postH * 0.72f + 4 * k, sxp + sway, base - postH * 0.72f + 26 * k, 3 * k);
        }
    }

    /** A small wooden shrine at the far end, a light inside. */
    private void shrine(Gfx g, float x, float ox, float oy) {
        float par = 0.82f, k = sc * 0.78f;
        float cx = farX(x, par, ox), base = groundY - H * 0.018f + oy * 0.5f;
        if (cx < -200 * k || cx > W + 200 * k) return;
        int wood = 0xFF2E1A22, dark = 0xFF1C1018, lit = 0xFFB87462;
        // Platform and walls
        g.color(dark);
        g.fillRect(cx - 70 * k, base - 16 * k, cx + 70 * k, base);
        g.color(wood);
        g.fillRect(cx - 52 * k, base - 92 * k, cx + 52 * k, base - 16 * k);
        // A warm light in the doorway
        g.glow(cx, base - 54 * k, 70 * k, 0x66FFB060);
        g.color(0xFFE8A04E);
        g.fillRect(cx - 18 * k, base - 80 * k, cx + 18 * k, base - 18 * k);
        g.color(dark);
        g.line(cx, base - 80 * k, cx, base - 18 * k, 2.5f * k);
        // The roof
        poly[0] = cx - 92 * k; poly[1] = base - 88 * k;
        poly[2] = cx - 60 * k; poly[3] = base - 100 * k;
        poly[4] = cx; poly[5] = base - 142 * k;
        poly[6] = cx + 60 * k; poly[7] = base - 100 * k;
        poly[8] = cx + 92 * k; poly[9] = base - 88 * k;
        poly[10] = cx + 50 * k; poly[11] = base - 96 * k;
        poly[12] = cx - 50 * k; poly[13] = base - 96 * k;
        g.color(dark);
        g.poly(poly, 7);
        g.color(lit);
        g.line(poly[0], poly[1], poly[2], poly[3], 1.5f * dp);
        g.line(poly[2], poly[3], poly[4], poly[5], 1.5f * dp);
        g.line(poly[4], poly[5], poly[6], poly[7], 1.5f * dp);
        g.line(poly[6], poly[7], poly[8], poly[9], 1.5f * dp);
        // A bell rope
        g.color(0xFFD8C4A0);
        g.line(cx + 34 * k, base - 96 * k, cx + 34 * k + (float) Math.sin(t * 1.7f) * 2 * k, base - 40 * k, 2.4f * k);
    }

    /** A low fence of posts and rope along the far edge of the stones. */
    private void fence(Gfx g, float ox, float oy) {
        float par = 0.93f, k = sc * 0.9f;
        float base = groundY - H * 0.008f + oy * 0.7f, h = 34 * k;
        float first = (float) Math.floor((camX - camW) / 90) * 90;
        float prevX = Float.NaN;
        for (float x = first; x < camX + camW; x += 90) {
            if (!onPass(x, 60) || hash((float) Math.floor(x / 720) * 1.37f + 9) < 0.22f) { prevX = Float.NaN; continue; }
            float px = farX(x, par, ox);
            if (!Float.isNaN(prevX)) {
                // The rope sagging between two posts, a paper streamer in the middle
                float mx = (prevX + px) / 2;
                poly[0] = prevX; poly[1] = base - h * 0.85f;
                poly[2] = mx; poly[3] = base - h * 0.62f;
                poly[4] = px; poly[5] = base - h * 0.85f;
                g.color(0xFFB49870);
                g.polyline(poly, 3, 2 * k);
                g.color(0xDDF2E8DA);
                float sway = (float) Math.sin(t * 2.4f + x) * 2 * k;
                g.line(mx, base - h * 0.62f, mx + sway, base - h * 0.32f, 3.2f * k);
            }
            g.color(0xFF2A1A22);
            g.line(px, base, px, base - h, 5.5f * k);
            g.color(0x88E0A080);
            g.line(px + 1.2f * dp, base - h * 0.2f, px + 1.2f * dp, base - h, 1.2f * dp);
            prevX = px;
        }
    }

    /** A paper lantern on a wooden post, glowing (brighter as the light goes). */
    private void lantern(Gfx g, float x, Duel d, float ox, float oy) {
        float par = 0.96f, k = sc * 0.94f;
        float px = farX(x, par, ox), base = groundY - H * 0.004f + oy * 0.8f;
        if (px < -60 * k || px > W + 60 * k) return;
        float h = 120 * k;
        g.color(0xFF22141C);
        g.line(px, base, px, base - h, 6 * k);
        g.line(px, base - h, px + 26 * k, base - h, 4 * k);
        float flick = 0.85f + 0.15f * (float) Math.sin(t * 13 + x) * (float) Math.sin(t * 7.3f + x * 0.3f);
        float lx = px + 26 * k + (float) Math.sin(t * 1.6f + x) * 1.5f * k, ly = base - h + 26 * k;
        if (!lowQuality) g.glow(lx, ly, 70 * k * flick, argb((int) (110 * flick), 255, 170, 80));
        g.color(0xFFF0B060);
        poly[0] = lx - 10 * k; poly[1] = ly - 14 * k;
        poly[2] = lx + 10 * k; poly[3] = ly - 14 * k;
        poly[4] = lx + 12 * k; poly[5] = ly;
        poly[6] = lx + 10 * k; poly[7] = ly + 14 * k;
        poly[8] = lx - 10 * k; poly[9] = ly + 14 * k;
        poly[10] = lx - 12 * k; poly[11] = ly;
        g.poly(poly, 6);
        g.color(0x66A0502A);
        g.line(lx - 11 * k, ly - 5 * k, lx + 11 * k, ly - 5 * k, 1.2f * k);
        g.line(lx - 11 * k, ly + 5 * k, lx + 11 * k, ly + 5 * k, 1.2f * k);
        g.color(0xFF22141C);
        g.line(lx, ly - 14 * k, lx, ly - 26 * k, 1.5f * k);
        g.fillRect(lx - 8 * k, ly + 14 * k, lx + 8 * k, ly + 17 * k);
    }

    /** Tufts of grass along the far edge, bending with the wind. */
    private void farGrass(Gfx g, float ox, float oy) {
        float par = 0.97f, k = sc * 0.95f;
        float base = groundY + oy * 0.8f;
        float first = (float) Math.floor((camX - camW * 0.7f) / 37) * 37;
        for (float x = first; x < camX + camW * 0.7f; x += 37) {
            if (!onPass(x, 0)) continue;
            float px = farX(x, par, ox);
            float hsh = hash(x * 0.37f);
            if (hsh < 0.35f) continue;
            float bend = (float) Math.sin(t * 1.9f + x * 0.05f) * 5 * k - 5 * k;
            g.color(0xFF3A2A30);
            for (int b = -1; b <= 1; b++) {
                float bh = (12 + 12 * hsh) * k * (b == 0 ? 1 : 0.7f);
                g.line(px + b * 3 * k, base, px + b * 5 * k + bend, base - bh, 1.6f * k);
            }
            g.color(0x88E8A27A);
            g.line(px + 1, base - 2 * k, px + 1 + bend, base - (12 + 12 * hsh) * k, 0.8f * k);
        }
    }

    private void ground(Gfx g, float ox, float oy) {
        float gy = groundY + oy;
        g.vGradient(0, gy, W, H, GROUND, GROUND_LOW);
        // A warm sheen on the stones from the low sun
        if (!lowQuality) g.glow(W * 0.66f, gy + (H - gy) * 0.15f, W * 0.35f, 0x30FFB088);
        // Paving stones in rows, each a slightly different shade, their seams and a few cracks
        float[] rows = {0, 0.14f, 0.36f, 0.66f, 1.05f};
        float step = 140;
        for (int rIdx = 0; rIdx < rows.length - 1; rIdx++) {
            float y0 = gy + (H - gy) * rows[rIdx], y1 = gy + (H - gy) * rows[rIdx + 1];
            float spread0 = 1 + rows[rIdx] * 0.35f, spread1 = 1 + rows[rIdx + 1] * 0.35f;
            float off = (rIdx % 2) * step * 0.5f;
            float first = (float) Math.floor((camX - camW) / step) * step - off;
            for (float x = first; x < camX + camW; x += step) {
                float a0 = W / 2 + (sx(x) + ox - W / 2) * spread0, a1 = W / 2 + (sx(x) + ox - W / 2) * spread1;
                float b0 = W / 2 + (sx(x + step) + ox - W / 2) * spread0, b1 = W / 2 + (sx(x + step) + ox - W / 2) * spread1;
                if (Math.max(b0, b1) < 0 || Math.min(a0, a1) > W) continue;
                float hsh = hash(x * 0.13f + rIdx * 7.1f);
                // The stone itself
                poly[0] = a0 + 2 * dp; poly[1] = y0 + 1.5f * dp;
                poly[2] = b0 - 2 * dp; poly[3] = y0 + 1.5f * dp;
                poly[4] = b1 - 2 * dp; poly[5] = y1 - 1.5f * dp;
                poly[6] = a1 + 2 * dp; poly[7] = y1 - 1.5f * dp;
                g.color(hsh < 0.5f ? argb((int) (20 + 40 * hsh), 255, 220, 200) : argb((int) (30 + 40 * (hsh - 0.5f)), 0, 0, 0));
                g.poly(poly, 4);
                // Its sunlit top edge
                g.color(0x30FFD2B4);
                g.line(poly[0], poly[1], poly[2], poly[3], 1.1f * dp);
                // Moss in the seam, and here and there a crack
                if (hsh > 0.72f) {
                    g.color(0x44607A4E);
                    g.line(a0 + 1 * dp, y0 + (y1 - y0) * 0.3f, a1 + 1 * dp, y1 - 2 * dp, 2.2f * dp);
                }
                if (hsh > 0.55f && hsh < 0.68f) {
                    float cx0 = a0 + (b0 - a0) * 0.3f, cy0 = y0 + (y1 - y0) * 0.2f;
                    poly[8] = cx0; poly[9] = cy0;
                    poly[10] = cx0 + (b0 - a0) * 0.12f; poly[11] = cy0 + (y1 - y0) * 0.3f;
                    poly[12] = cx0 + (b0 - a0) * 0.06f; poly[13] = cy0 + (y1 - y0) * 0.55f;
                    poly[14] = cx0 + (b0 - a0) * 0.2f; poly[15] = cy0 + (y1 - y0) * 0.7f;
                    g.color(0x66000000);
                    float[] cr = poly;
                    g.line(cr[8], cr[9], cr[10], cr[11], 1.1f * dp);
                    g.line(cr[10], cr[11], cr[12], cr[13], 1.1f * dp);
                    g.line(cr[12], cr[13], cr[14], cr[15], 1.1f * dp);
                }
                // A fallen petal or two
                if (hsh > 0.3f && hsh < 0.45f && rIdx < 3) {
                    g.color(0xAAF0B8A8);
                    float pxp = a0 + (b0 - a0) * (0.2f + hsh), pyp = y0 + (y1 - y0) * 0.5f;
                    g.line(pxp - 2 * dp, pyp, pxp + 2 * dp, pyp + 1 * dp, 2.2f * dp);
                }
            }
        }
        // The edge of the stone floor, catching the light
        g.color(EDGE);
        g.fillRect(0, gy - 1.2f * dp, W, gy + 0.9f * dp);
        g.color(0x40000000);
        g.fillRect(0, gy + 0.9f * dp, W, gy + 4 * dp);
    }

    /** A tall banner on a pole at each end of the pass, its cloth flapping in the wind. */
    private void banner(Gfx g, float x, int col, int crest, float ox, float oy) {
        float px = sx(x) + ox, base = groundY + oy;
        if (px < -120 * sc || px > W + 120 * sc) return;
        float h = 300 * sc, top = base - h;
        g.color(0xFF1A1016);
        g.line(px, base, px, top, 5 * sc);
        g.line(px - 3 * sc, top + 10 * sc, px + 60 * sc, top + 10 * sc, 3.5f * sc);
        // The cloth: tied to the pole, its free edge rippling downwind
        int n = 7;
        float cw = 56 * sc, ch = 190 * sc;
        int k = 0;
        for (int i = 0; i < n; i++) {
            float u = i / (float) (n - 1);
            float wave = (float) Math.sin(t * 3.4f - u * 4 + x) * 7 * sc * u;
            poly[k++] = px + cw + wave + 4 * sc * u;
            poly[k++] = top + 10 * sc + ch * u;
        }
        for (int i = n - 1; i >= 0; i--) {
            float u = i / (float) (n - 1);
            poly[k++] = px + 2 * sc;
            poly[k++] = top + 10 * sc + ch * u;
        }
        g.color(col);
        g.poly(poly, n * 2);
        // A border along the top and a sunlit edge
        g.color(0x55FFD2B4);
        g.line(poly[0], poly[1], poly[2], poly[3], 1.4f * dp);
        // The crest: a ring with a sweep of wind through it, or three stacked strokes
        float cx = px + cw * 0.52f + (float) Math.sin(t * 3.4f - 1.6f + x) * 3 * sc, cy = top + 10 * sc + ch * 0.3f;
        g.color(0xDDEDE4DA);
        if (crest == 0) {
            g.strokeCircle(cx, cy, 15 * sc, 3 * sc);
            g.line(cx - 12 * sc, cy + 5 * sc, cx + 12 * sc, cy - 5 * sc, 3 * sc);
        } else {
            for (int i = 0; i < 3; i++) g.line(cx - 12 * sc, cy - 10 * sc + i * 10 * sc, cx + 12 * sc, cy - 10 * sc + i * 10 * sc, 3.2f * sc);
        }
        // Writing down the cloth (simple marks)
        g.color(0x99EDE4DA);
        for (int i = 0; i < 4; i++) {
            float yy = cy + 34 * sc + i * 22 * sc;
            g.line(cx - 4 * sc, yy, cx + 4 * sc, yy + 6 * sc, 2.6f * sc);
            g.line(cx + 3 * sc, yy - 2 * sc, cx - 2 * sc, yy + 10 * sc, 2.2f * sc);
        }
    }

    private void pine(Gfx g, float x, float k, float ox, float oy) {
        float bx = sx(x) + ox, by = groundY + oy;
        if (bx < -300 * sc || bx > W + 300 * sc) return;
        float hgt = 360 * k * sc, lean = -40 * k * sc;
        // The trunk, twisting, with bark and its lit side
        g.color(0xFF140E16);
        poly[0] = bx - 9 * k * sc; poly[1] = by;
        poly[2] = bx + 9 * k * sc; poly[3] = by;
        poly[4] = bx + lean * 0.3f + 6 * k * sc; poly[5] = by - hgt * 0.4f;
        poly[6] = bx + lean * 0.6f + 3 * k * sc; poly[7] = by - hgt * 0.78f;
        poly[8] = bx + lean * 0.6f - 3 * k * sc; poly[9] = by - hgt * 0.78f;
        poly[10] = bx + lean * 0.3f - 6 * k * sc; poly[11] = by - hgt * 0.4f;
        g.poly(poly, 6);
        g.color(0x66C07A5E);
        g.line(bx + 7 * k * sc, by - 4 * sc, bx + lean * 0.3f + 5 * k * sc, by - hgt * 0.4f, 1.4f * dp);
        g.color(0x55000000);
        for (int i = 0; i < 5; i++) {
            float yy = by - hgt * (0.08f + i * 0.13f), xx = bx + lean * (0.08f + i * 0.1f);
            g.line(xx - 5 * k * sc, yy, xx + 4 * k * sc, yy - 6 * k * sc, 1.2f * dp);
        }
        // Branches and their clouds of needles, lit on top
        for (int i = 0; i < 5; i++) {
            float y = by - hgt * (0.32f + i * 0.14f), w = (160 - i * 24) * k * sc, cx = bx + lean * (0.3f + i * 0.17f);
            g.color(0xFF140E16);
            g.line(cx, y + 14 * k * sc, cx - w * 0.45f, y + 6 * k * sc, 4 * k * sc);
            poly[0] = cx - w * 0.62f; poly[1] = y + 16 * k * sc;
            poly[2] = cx - w * 0.2f; poly[3] = y + 24 * k * sc;
            poly[4] = cx + w * 0.42f; poly[5] = y + 20 * k * sc;
            poly[6] = cx + w * 0.3f; poly[7] = y - 18 * k * sc;
            poly[8] = cx - w * 0.05f; poly[9] = y - 30 * k * sc;
            poly[10] = cx - w * 0.4f; poly[11] = y - 20 * k * sc;
            g.color(0xFF181220);
            g.poly(poly, 6);
            g.color(0x55B07060);
            g.line(poly[8], poly[9], poly[6], poly[7], 2 * k * sc);
            g.line(poly[10], poly[11], poly[8], poly[9], 1.4f * k * sc);
        }
    }

    private void fighterShadow(Gfx g, Rig r, float ox, float oy) {
        float x = sx((r.footFX + r.footBX) / 2) + ox, y = groundY + oy + 2 * dp;
        float w = (Math.abs(r.footFX - r.footBX) + 50) * sc * 0.5f;
        float lift = Math.max(0, Math.min(1, (r.hipY - 60) / 200));
        w *= 1 - lift * 0.5f;
        g.color(argb((int) (110 * (1 - lift * 0.6f)), 0, 0, 0));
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

    /** Dark blades of grass right in front, out of focus, swaying. */
    private void foreground(Gfx g, Duel d, float ox) {
        if (lowQuality) return;
        float par = 1.3f;
        float base = H + 2 * dp;
        float first = (float) Math.floor((camX - camW) / 23) * 23;
        for (float x = first; x < camX + camW; x += 23) {
            float px = W / 2 + (x - camX) * sc * par + ox * par;
            if (px < -20 * dp || px > W + 20 * dp) continue;
            float hsh = hash(x * 0.71f + 3);
            if (hsh < 0.45f) continue;
            float h = H * (0.03f + 0.05f * hsh);
            float bend = (float) Math.sin(t * 1.7f + x * 0.03f) * 8 * dp - 6 * dp;
            g.color(0xEE0C080E);
            g.line(px, base, px + bend * 0.5f, base - h * 0.55f, 3.2f * dp);
            g.line(px + bend * 0.5f, base - h * 0.55f, px + bend, base - h, 2 * dp);
        }
    }

    /** The edges of the picture darkened, and reddened for a moment when you're hurt. */
    private void vignette(Gfx g, Duel d) {
        if (!lowQuality) {
            float e = W * 0.14f, v = H * 0.16f;
            g.hGradient(0, 0, e, H, 0x66000000, 0x00000000);
            g.hGradient(W - e, 0, W, H, 0x00000000, 0x66000000);
            g.vGradient(0, 0, W, v, 0x55000000, 0x00000000);
            g.vGradient(0, H - v, W, H, 0x00000000, 0x77000000);
        }
        if (hurtPulse > 0 && effects) {
            float a = hurtPulse;
            float e = W * 0.2f;
            g.hGradient(0, 0, e, H, argb((int) (120 * a), 160, 10, 20), 0x00A00A14);
            g.hGradient(W - e, 0, W, H, 0x00A00A14, argb((int) (120 * a), 160, 10, 20));
        }
        // Falling: the world drains of colour around you
        if (deathK > 0) {
            float e = deathK * deathK * (3 - 2 * deathK);
            g.color(argb((int) (110 * e), 18, 6, 12));
            g.fillRect(0, 0, W, H);
            float v = W * 0.3f;
            g.hGradient(0, 0, v, H, argb((int) (150 * e), 0, 0, 0), 0x00000000);
            g.hGradient(W - v, 0, W, H, 0x00000000, argb((int) (170 * e), 0, 0, 0));
        }
    }

    private static final float[] CUTS = {Duel.SHOT_WANDERER, Duel.SHOT_REN, Duel.SHOT_BOTH};

    private void introOverlay(Gfx g, Duel d) {
        float it = d.introT;
        if (it >= 0) {
            // A moment of black at each cut
            float dip = it < 0.35f ? 1 - it / 0.35f : 0;
            for (float cut : CUTS) dip = Math.max(dip, 1 - Math.abs(it - cut) / 0.12f);
            if (dip > 0) {
                g.color(argb((int) (255 * dip), 0, 0, 0));
                g.fillRect(0, 0, W, H);
            }
            // The Wanderer's name, low on the left, as he looks up
            float a1 = window(it, 3.15f, 4.35f, 0.35f);
            if (a1 > 0) {
                float x = W * 0.08f, y = H * 0.66f, slide = (1 - a1) * -18 * dp;
                g.hGradient(0, y - 46 * dp, W * 0.5f, y + 32 * dp, argb((int) (120 * a1), 0, 0, 0), 0);
                g.color(argb((int) (235 * a1), 200, 30, 44));
                g.fillRect(x + slide, y - 30 * dp, x + slide + 3 * dp, y + 22 * dp);
                g.color(argb((int) (250 * a1), 242, 232, 222));
                g.text("THE WANDERER", x + 14 * dp + slide, y, 26 * dp, -1, true, 0.24f);
                g.color(argb((int) (215 * a1), 210, 198, 188));
                g.text("Sworn to cross the pass", x + 16 * dp + slide, y + 18 * dp, 12.5f * dp, -1, true, 0.12f);
            }
            // Ren's, on the right, once her blade is drawn
            float a2 = window(it, 6.05f, 7.0f, 0.3f);
            if (a2 > 0) {
                float x = W * 0.93f, y = H * 0.6f, slide = (1 - a2) * 18 * dp;
                g.hGradient(W * 0.52f, y - 58 * dp, W, y + 42 * dp, 0, argb((int) (130 * a2), 0, 0, 0));
                g.color(argb((int) (250 * a2), 242, 232, 222));
                g.text("REN", x + slide, y, 52 * dp, 1, true, 0.35f);
                g.color(argb((int) (225 * a2), 214, 200, 190));
                g.text("WARDEN OF THE PASS", x + slide, y + 22 * dp, 13 * dp, 1, true, 0.35f);
                float w = 150 * dp * Math.min(1, (it - 6.05f) / 0.3f);
                g.color(argb((int) (235 * a2), 200, 30, 44));
                g.fillRect(x + slide - w, y + 30 * dp, x + slide, y + 33 * dp);
            }
        }
        // The letterbox bars (they slide away as the fight begins)
        if (barsK > 0.005f) {
            float bh = H * 0.085f * barsK;
            g.color(0xFF000000);
            g.fillRect(0, 0, W, bh);
            g.fillRect(0, H - bh, W, H);
            if (it > 0.6f) {
                g.color(argb((int) (150 * barsK), 230, 220, 210));
                g.text("TAP TO SKIP", W - 70 * dp, H - bh / 2 + 4 * dp, 10 * dp, 0, false, 0.25f);
            }
        }
    }

    /** 0..1: fully shown from [a] to [b], fading in and out over [f] seconds. */
    private static float window(float t, float a, float b, float f) {
        if (t < a || t > b) return 0;
        return Math.min(1, Math.min((t - a) / f, (b - t) / f));
    }

    // ------------------------------------------------------------------ the fighters

    private void drawPlayer(Gfx g, Duel d, float ox, float oy) {
        Rig r = pr;
        boolean hurt = d.p.hurt > 0;
        float rim = 1.6f * dp;
        // Scarf and the tail of the coat behind everything
        scarf(g, ox, oy);
        coatTail(g, hurt ? 0xFF51303A : P_COAT, ox, oy);
        // The scabbard on the far hip
        scabbard(g, r, 74, ox, oy);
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
        // The details, over the dark shapes
        legWraps(g, r, r.kneeBX, r.kneeBY, r.footBX, r.footBY, 0xFF2E3444, ox, oy);
        legWraps(g, r, r.kneeFX, r.kneeFY, r.footFX, r.footFY, WRAP, ox, oy);
        sandal(g, r.footBX, r.footBY, r.face, 0xFF6A5236, ox, oy);
        sandal(g, r.footFX, r.footFY, r.face, 0xFF8C6E48, ox, oy);
        coatFront(g, r, ox, oy);
        belt(g, r, ox, oy);
        boolean drinking = d.p.state == Duel.P_HEAL && d.p.stateT > 0.18f && d.p.stateT < 0.95f;
        if (d.heals > 0 && !drinking) gourd(g, r.hipX - r.face * 15, r.hipY - 4, r.face, ox, oy);
        if (drinking) gourd(g, r.hand2X + r.face * 3, r.hand2Y + 6, r.face, ox, oy);
        neckScarf(g, r, ox, oy);
        hatDetail(g, r, ox, oy);
    }

    /** The sword arm and the sword, with their sunlit edge. */
    private void arm(Gfx g, Rig r, int body, float w1, float w2, float ox, float oy, boolean boss) {
        float rim = 1.6f * dp;
        limb(g, r.shoulderX, r.shoulderY, r.elbowX, r.elbowY, r.handX, r.handY, w1, w2, RIM, ox + rim, oy - rim);
        sword(g, r, ox, oy, boss);
        limb(g, r.shoulderX, r.shoulderY, r.elbowX, r.elbowY, r.handX, r.handY, w1, w2, body, ox, oy);
        if (boss) shoulderGuard(g, r, ox, oy);
        else forearmWraps(g, r, ox, oy);
        // The hand on the hilt
        g.color(boss ? 0xFF3A2026 : 0xFF2C2A30);
        g.fillCircle(sx(r.handX) + ox, sy(r.handY) + oy, w2 * 0.7f * sc);
    }

    private void drawBoss(Gfx g, Duel d, float ox, float oy) {
        Rig r = br;
        boolean hurt = d.b.hurt > 0;
        float rim = 1.6f * dp;
        hair(g, ox, oy);
        sashTails(g, ox, oy);
        scabbard(g, r, 88, ox, oy);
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
            head(g, r, body, dx, dy);
        }
        // The details: the wide sleeve of her free arm, pleats, collar, sash, headband, and in the storm her eyes
        sleeve(g, r, ox, oy);
        pleats(g, r, ox, oy);
        collar(g, r, ox, oy);
        sash(g, r, ox, oy);
        headband(g, r, d, ox, oy);
        sandal(g, r.footBX, r.footBY, r.face, 0xFF5A3A2A, ox, oy);
        sandal(g, r.footFX, r.footFY, r.face, 0xFF7A5038, ox, oy);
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

    /** The weave of the hat, its lit brim and the cord under the chin. */
    private void hatDetail(Gfx g, Rig r, float ox, float oy) {
        float a = (float) Math.atan2(r.headY - r.chestY, (r.headX - r.chestX));
        float ux = (float) Math.cos(a), uy = (float) Math.sin(a);
        float nx = uy * r.face, ny = -ux * r.face;
        float cx = r.headX + ux * 6, cy = r.headY + uy * 6;
        g.color(HAT_LINE);
        for (int i = 1; i <= 2; i++) {
            float k = i / 3f, w = 27 * (1 - k), lift = 13 * k - 2 * (1 - k);
            g.line(sx(cx + nx * w + ux * lift) + ox, sy(cy + ny * w + uy * lift) + oy,
                sx(cx - nx * w + ux * lift) + ox, sy(cy - ny * w + uy * lift) + oy, 1.1f * dp);
        }
        g.color(0xCCF3C090);
        g.line(sx(cx + nx * 27 * r.face * r.face - ux * 2) + ox, sy(cy + ny * 27 - uy * 2) + oy, sx(cx + ux * 13) + ox, sy(cy + uy * 13) + oy, 1.2f * dp);
        g.color(0xFF8C7A5A);
        g.line(sx(r.headX - ux * 2 + nx * 6) + ox, sy(r.headY - uy * 2 + ny * 6) + oy, sx(r.headX - ux * 10 + nx * 2) + ox, sy(r.headY - uy * 10 + ny * 2) + oy, 1 * dp);
    }

    private void neckScarf(Gfx g, Rig r, float ox, float oy) {
        g.color(P_SCARF);
        g.line(sx(r.chestX - r.face * 4) + ox, sy(r.chestY + 1) + oy, sx(r.chestX + r.face * 6) + ox, sy(r.chestY + 4) + oy, 6 * sc);
    }

    /** The coat's front edge and the fold down it. */
    private void coatFront(Gfx g, Rig r, float ox, float oy) {
        float f = r.face;
        g.color(0xFF39425A);
        g.line(sx(r.chestX + f * 6) + ox, sy(r.chestY - 2) + oy, sx(r.hipX + f * 9) + ox, sy(r.hipY + 4) + oy, 2.6f * sc);
        g.color(0x55F3B47E);
        g.line(sx(r.chestX + f * 8) + ox, sy(r.chestY - 4) + oy, sx(r.hipX + f * 11) + ox, sy(r.hipY + 6) + oy, 1 * dp);
    }

    private void belt(Gfx g, Rig r, float ox, float oy) {
        float f = r.face;
        g.color(BELT);
        g.line(sx(r.hipX - f * 13) + ox, sy(r.hipY + 11) + oy, sx(r.hipX + f * 14) + ox, sy(r.hipY + 9) + oy, 5 * sc);
        g.color(0xFF6A4A32);
        g.fillCircle(sx(r.hipX + f * 9) + ox, sy(r.hipY + 9) + oy, 3.2f * sc);
        g.line(sx(r.hipX + f * 9) + ox, sy(r.hipY + 8) + oy, sx(r.hipX + f * 6) + ox, sy(r.hipY - 2) + oy, 2.2f * sc);
    }

    /** The healing gourd: on the belt, or at the lips. */
    private void gourd(Gfx g, float x, float y, float face, float ox, float oy) {
        g.color(0xFFC03030);
        g.line(sx(x) + ox, sy(y + 12) + oy, sx(x) + ox, sy(y + 6) + oy, 1.4f * sc);
        g.color(GOURD);
        g.fillCircle(sx(x) + ox, sy(y) + oy, 6.5f * sc);
        g.fillCircle(sx(x) + ox, sy(y + 7.5f) + oy, 4.2f * sc);
        g.color(0x88FFE0A8);
        g.fillCircle(sx(x + face * 2) + ox, sy(y + 2) + oy, 2 * sc);
    }

    private void scabbard(Gfx g, Rig r, float len, float ox, float oy) {
        double a = Math.toRadians(-138 + (r.torsoA - 84) * 0.4f);
        float dx = (float) Math.cos(a) * r.face, dy = (float) Math.sin(a);
        float x0 = r.hipX + r.face * 8, y0 = r.hipY + 10;
        g.color(SAYA);
        g.line(sx(x0) + ox, sy(y0) + oy, sx(x0 + dx * len) + ox, sy(y0 + dy * len) + oy, 4.6f * sc);
        g.color(GUARD_C);
        g.line(sx(x0 + dx * 2) + ox, sy(y0 + dy * 2) + oy, sx(x0 + dx * 6) + ox, sy(y0 + dy * 6) + oy, 6.5f * sc);
        g.fillCircle(sx(x0 + dx * len) + ox, sy(y0 + dy * len) + oy, 2.8f * sc);
        g.color(0x44F3B47E);
        g.line(sx(x0 + dx * 8) + ox, sy(y0 + dy * 8 + 2) + oy, sx(x0 + dx * len * 0.9f) + ox, sy(y0 + dy * len * 0.9f + 2) + oy, 1 * dp);
    }

    private void legWraps(Gfx g, Rig r, float kx, float ky, float fx, float fy, int col, float ox, float oy) {
        g.color(col);
        for (int i = 0; i < 3; i++) {
            float u = 0.3f + i * 0.2f;
            float x = kx + (fx - kx) * u, y = ky + (fy - ky) * u;
            float dx = fx - kx, dy = fy - ky, l = (float) Math.sqrt(dx * dx + dy * dy);
            if (l < 1) return;
            float nx = -dy / l * 6, ny = dx / l * 6;
            g.line(sx(x - nx) + ox, sy(y - ny + 1.5f) + oy, sx(x + nx) + ox, sy(y + ny - 1.5f) + oy, 1.6f * sc);
        }
    }

    private void sandal(Gfx g, float fx, float fy, float face, int col, float ox, float oy) {
        g.color(col);
        g.line(sx(fx - face * 6) + ox, sy(fy) + oy, sx(fx + face * 14) + ox, sy(fy) + oy, 2.2f * sc);
        g.line(sx(fx + face * 2) + ox, sy(fy + 1) + oy, sx(fx + face * 5) + ox, sy(fy + 6) + oy, 1.4f * sc);
    }

    private void forearmWraps(Gfx g, Rig r, float ox, float oy) {
        g.color(WRAP);
        float dx = r.handX - r.elbowX, dy = r.handY - r.elbowY, l = (float) Math.sqrt(dx * dx + dy * dy);
        if (l < 1) return;
        float nx = -dy / l * 4.5f, ny = dx / l * 4.5f;
        for (int i = 0; i < 3; i++) {
            float u = 0.35f + i * 0.17f;
            float x = r.elbowX + dx * u, y = r.elbowY + dy * u;
            g.line(sx(x - nx) + ox, sy(y - ny) + oy, sx(x + nx + dx / l * 2) + ox, sy(y + ny + dy / l * 2) + oy, 1.5f * sc);
        }
    }

    /** Lacquered plates over her sword shoulder, laced together. */
    private void shoulderGuard(Gfx g, Rig r, float ox, float oy) {
        float dx = r.elbowX - r.shoulderX, dy = r.elbowY - r.shoulderY, l = (float) Math.sqrt(dx * dx + dy * dy);
        if (l < 1) return;
        float ux = dx / l, uy = dy / l, nx = -uy, ny = ux;
        // (Out from the arm, on the side away from the body)
        float side = (nx * r.face > 0) ? 1 : -1;
        float w = 9 * r.size, len = l * 0.62f;
        float bx = r.shoulderX - ux * 3, by = r.shoulderY - uy * 3;
        poly[0] = sx(bx - nx * w * side * 0.3f) + ox; poly[1] = sy(by - ny * w * side * 0.3f) + oy;
        poly[2] = sx(bx + nx * w * side) + ox; poly[3] = sy(by + ny * w * side) + oy;
        poly[4] = sx(bx + ux * len + nx * w * side * 1.1f) + ox; poly[5] = sy(by + uy * len + ny * w * side * 1.1f) + oy;
        poly[6] = sx(bx + ux * len - nx * w * side * 0.4f) + ox; poly[7] = sy(by + uy * len - ny * w * side * 0.4f) + oy;
        g.color(B_ARMOR);
        g.poly(poly, 4);
        g.color(B_LACE);
        for (int i = 1; i <= 3; i++) {
            float u = i / 4f;
            g.line(sx(bx + ux * len * u - nx * w * side * 0.3f) + ox, sy(by + uy * len * u - ny * w * side * 0.3f) + oy,
                sx(bx + ux * len * u + nx * w * side) + ox, sy(by + uy * len * u + ny * w * side) + oy, 1.1f * dp);
        }
        g.color(0x66F3B47E);
        g.line(poly[2], poly[3], poly[4], poly[5], 1.2f * dp);
    }

    /** The wide sleeve hanging from her free arm. */
    private void sleeve(Gfx g, Rig r, float ox, float oy) {
        float mx = (r.shoulderX + r.elbow2X) / 2, my = (r.shoulderY + r.elbow2Y) / 2;
        float sway = (float) Math.sin(t * 2.3f) * 2;
        poly[0] = sx(r.shoulderX) + ox; poly[1] = sy(r.shoulderY) + oy;
        poly[2] = sx(r.elbow2X) + ox; poly[3] = sy(r.elbow2Y) + oy;
        poly[4] = sx(r.elbow2X - r.face * 4 + sway) + ox; poly[5] = sy(r.elbow2Y - 16) + oy;
        poly[6] = sx(mx - r.face * 6 + sway) + ox; poly[7] = sy(my - 18) + oy;
        g.color(0xFF2C161E);
        g.poly(poly, 4);
        g.color(0x55F3B47E);
        g.line(poly[4], poly[5], poly[6], poly[7], 1 * dp);
    }

    private void pleats(Gfx g, Rig r, float ox, float oy) {
        float f = r.face;
        g.color(B_PLEAT);
        float hemF = Math.max(r.footFY + 12, 10), hemB = Math.max(r.footBY + 12, 10);
        g.line(sx(r.hipX + f * 8) + ox, sy(r.hipY + 4) + oy, sx(r.footFX + f * 4) + ox, sy(hemF + 2) + oy, 1.6f * sc);
        g.line(sx(r.hipX + f * 2) + ox, sy(r.hipY + 4) + oy, sx((r.footFX + r.kneeFX) / 2 - f * 3) + ox, sy(hemF + 8) + oy, 1.4f * sc);
        g.line(sx(r.hipX - f * 6) + ox, sy(r.hipY + 4) + oy, sx(r.footBX + f * 2) + ox, sy(hemB + 2) + oy, 1.6f * sc);
        // The hem, catching the light
        g.color(0x66F3B47E);
        g.line(sx(r.footFX - f * 6) + ox, sy(hemF + 4) + oy, sx(r.footFX + f * 14) + ox, sy(hemF) + oy, 1.2f * dp);
    }

    /** The white collar of her kimono, crossing at the chest. */
    private void collar(Gfx g, Rig r, float ox, float oy) {
        float f = r.face;
        g.color(B_SASH);
        float vx = r.hipX + f * 9 * r.size + (r.chestX - r.hipX) * 0.45f, vy = r.hipY + (r.chestY - r.hipY) * 0.45f;
        g.line(sx(r.chestX + f * 2) + ox, sy(r.chestY + 1) + oy, sx(vx) + ox, sy(vy) + oy, 2.4f * sc);
        g.line(sx(r.chestX - f * 5) + ox, sy(r.chestY + 3) + oy, sx(vx + f * 2) + ox, sy(vy) + oy, 2 * sc);
    }

    private void sash(Gfx g, Rig r, float ox, float oy) {
        g.color(B_SASH);
        g.line(sx(r.hipX - r.face * 14) + ox, sy(r.hipY + 9) + oy, sx(r.hipX + r.face * 15) + ox, sy(r.hipY + 7) + oy, 5 * sc);
        g.color(0xFFBFB2A6);
        g.fillCircle(sx(r.hipX - r.face * 12) + ox, sy(r.hipY + 9) + oy, 3.4f * sc);
    }

    private void sashTails(Gfx g, float ox, float oy) {
        for (int i = 0; i < CT - 1; i++) {
            g.color(B_SASH);
            g.line(sx(sashX[i]) + ox, sy(sashY[i]) + oy, sx(sashX[i + 1]) + ox, sy(sashY[i + 1]) + oy, Math.max(1.2f * dp, (3.6f - i * 0.4f) * sc));
        }
    }

    private void headband(Gfx g, Rig r, Duel d, float ox, float oy) {
        float a = (float) Math.atan2(r.headY - r.chestY, (r.headX - r.chestX));
        float ux = (float) Math.cos(a), uy = (float) Math.sin(a);
        float nx = uy * r.face, ny = -ux * r.face;
        float s = r.size;
        g.color(B_SASH);
        g.line(sx(r.headX - nx * 10 * s + ux * 4) + ox, sy(r.headY - ny * 10 * s + uy * 4) + oy,
            sx(r.headX + nx * 10 * s + ux * 5) + ox, sy(r.headY + ny * 10 * s + uy * 5) + oy, 2.6f * sc);
        // Its knotted ends, blowing back with her hair
        g.line(sx(r.headX - nx * 10 * s + ux * 4) + ox, sy(r.headY - ny * 10 * s + uy * 4) + oy, sx(hair2X[2]) + ox, sy(hair2Y[2] + 3) + oy, 1.8f * sc);
        if (d.phase == 2 && d.b.state != Duel.B_DEAD) {
            float ex = r.headX + nx * 6 * s + ux * 1, ey = r.headY + ny * 6 * s + uy * 1;
            float p = 0.7f + 0.3f * (float) Math.sin(t * 6);
            g.glow(sx(ex) + ox, sy(ey) + oy, 12 * sc, argb((int) (170 * p), 255, 60, 60));
            g.color(0xFFFF6A5A);
            g.fillCircle(sx(ex) + ox, sy(ey) + oy, 1.7f * sc);
        }
    }

    /** A curved blade: its back, the temper line along the edge, the guard and the wrapped hilt. */
    private void sword(Gfx g, Rig r, float ox, float oy, boolean boss) {
        double a = Math.toRadians(r.swordA);
        float dx = (float) Math.cos(a) * r.face, dy = (float) Math.sin(a);
        float nx = -dy, ny = dx;
        float gx = r.handX + dx * 4, gy = r.handY + dy * 4;
        float len = r.swordLen * r.size;
        float w0 = (boss ? 2.8f : 2.4f), bow = 3.5f;
        poly[0] = sx(gx + nx * w0) + ox; poly[1] = sy(gy + ny * w0) + oy;
        poly[2] = sx(gx + dx * len * 0.5f + nx * (w0 + bow * 0.6f)) + ox; poly[3] = sy(gy + dy * len * 0.5f + ny * (w0 + bow * 0.6f)) + oy;
        poly[4] = sx(gx + dx * len + nx * bow * 0.3f) + ox; poly[5] = sy(gy + dy * len + ny * bow * 0.3f) + oy;
        poly[6] = sx(gx + dx * len * 0.5f - nx * (w0 - bow * 0.6f)) + ox; poly[7] = sy(gy + dy * len * 0.5f - ny * (w0 - bow * 0.6f)) + oy;
        poly[8] = sx(gx - nx * w0) + ox; poly[9] = sy(gy - ny * w0) + oy;
        g.color(BLADE);
        g.poly(poly, 5);
        // The back of the blade, darker
        g.color(BLADE_BACK);
        g.line(poly[8], poly[9], poly[6], poly[7], 1.1f * dp);
        g.line(poly[6], poly[7], poly[4], poly[5], 0.9f * dp);
        // The temper line: a soft wave just inside the edge
        int n = 0;
        for (int i = 0; i <= 7; i++) {
            float u = 0.08f + i * 0.11f;
            float edge = w0 + bow * 0.6f * (float) Math.sin(Math.PI * u) - 1.2f - 0.6f * (float) Math.sin(u * 40);
            tmpLine[n++] = sx(gx + dx * len * u + nx * edge * 0.55f) + ox;
            tmpLine[n++] = sy(gy + dy * len * u + ny * edge * 0.55f) + oy;
        }
        g.color(0x99FFFFFF);
        g.polyline(tmpLine, 8, 0.8f * dp);
        // The edge catching the light
        g.color(0xDDFFFFFF);
        g.line(poly[0], poly[1], poly[2], poly[3], 0.9f * dp);
        g.line(poly[2], poly[3], poly[4], poly[5], 0.9f * dp);
        // The hilt, wrapped (and Ren's in red), its cap
        g.color(boss ? HILT_R : HILT);
        g.line(sx(r.hiltX) + ox, sy(r.hiltY) + oy, sx(gx) + ox, sy(gy) + oy, 4.8f * sc);
        g.color(boss ? 0xAAE0A0A0 : 0xAAB0A890);
        float hx = gx - r.hiltX, hy = gy - r.hiltY;
        for (int i = 1; i <= 3; i++) {
            float u = i / 4.5f;
            g.fillCircle(sx(r.hiltX + hx * u) + ox, sy(r.hiltY + hy * u) + oy, 0.9f * sc);
        }
        g.color(GUARD_C);
        g.fillCircle(sx(r.hiltX) + ox, sy(r.hiltY) + oy, 2.6f * sc);
        // The guard: a dark disc seen edge on, with a gilt rim
        g.color(0xFF1A1418);
        g.line(sx(gx + nx * 6.5f) + ox, sy(gy + ny * 6.5f) + oy, sx(gx - nx * 6.5f) + ox, sy(gy - ny * 6.5f) + oy, 4.2f * sc);
        g.color(GUARD_C);
        g.line(sx(gx + nx * 6) + ox, sy(gy + ny * 6) + oy, sx(gx - nx * 6) + ox, sy(gy - ny * 6) + oy, 1.6f * sc);
    }

    private final float[] tmpLine = new float[32];

    private void scarf(Gfx g, float ox, float oy) {
        for (int i = 0; i < CH - 1; i++) {
            float w = (7.5f - i * 0.6f) * sc;
            g.color(i == 2 || i == 5 ? P_SCARF_STRIPE : P_SCARF);
            g.line(sx(scarfX[i]) + ox, sy(scarfY[i]) + oy, sx(scarfX[i + 1]) + ox, sy(scarfY[i + 1]) + oy, Math.max(1.5f * dp, w));
        }
        // Frayed threads at the end
        int e = CH - 1;
        float dx = scarfX[e] - scarfX[e - 1], dy = scarfY[e] - scarfY[e - 1];
        g.color(P_SCARF);
        g.line(sx(scarfX[e]) + ox, sy(scarfY[e]) + oy, sx(scarfX[e] + dx * 0.6f + 1.5f) + ox, sy(scarfY[e] + dy * 0.6f + 1.5f) + oy, 1.1f * dp);
        g.line(sx(scarfX[e]) + ox, sy(scarfY[e]) + oy, sx(scarfX[e] + dx * 0.5f - 1.5f) + ox, sy(scarfY[e] + dy * 0.5f - 1.5f) + oy, 1.1f * dp);
    }

    private void coatTail(Gfx g, int col, float ox, float oy) {
        int n = 0;
        for (int i = 0; i < CT; i++) { poly[n++] = sx(coatX[i]) + ox; poly[n++] = sy(coatY[i] + 5 - i * 0.5f) + oy; }
        for (int i = CT - 1; i >= 0; i--) { poly[n++] = sx(coatX[i]) + ox; poly[n++] = sy(coatY[i] - 5 + i * 0.3f) + oy; }
        g.color(col);
        g.poly(poly, CT * 2);
        g.color(0x44F3B47E);
        g.polyline(poly, CT, 1 * dp);
    }

    private void hair(Gfx g, float ox, float oy) {
        for (int i = 0; i < CT - 1; i++) {
            g.color(0xFF1E1018);
            g.line(sx(hair2X[i]) + ox, sy(hair2Y[i]) + oy, sx(hair2X[i + 1]) + ox, sy(hair2Y[i + 1]) + oy, Math.max(1.2f * dp, (5f - i * 0.7f) * sc));
        }
        for (int i = 0; i < CH - 1; i++) {
            float w = (9f - i * 0.8f) * sc;
            g.color(HAIR);
            g.line(sx(hairX[i]) + ox, sy(hairY[i]) + oy, sx(hairX[i + 1]) + ox, sy(hairY[i + 1]) + oy, Math.max(1.5f * dp, w));
        }
        // A sheen along the top of it, and the white ribbon where it's tied
        g.color(0x553A2A40);
        for (int i = 1; i < CH - 2; i++) g.line(sx(hairX[i]) + ox, sy(hairY[i] + 2) + oy, sx(hairX[i + 1]) + ox, sy(hairY[i + 1] + 2) + oy, 1.2f * dp);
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

    /** How far Stormfall's charge has gathered (0 none, 1 about to fall), or -1 when she isn't doing it. */
    private static float stormCharge(Duel d) {
        if (d.b.state != Duel.B_ATTACK || d.move != Duel.M_STORM) return -1;
        Duel.Move m = Duel.MOVE[Duel.M_STORM];
        if (d.moveT < m.riseTo) return 0;
        return Math.min(1, (d.moveT - m.riseTo) / (m.diveAt - m.riseTo));
    }

    /** Lightning gathering on her blade as she hangs in the air: glow, and arcs crawling along it. */
    private void stormBlade(Gfx g, Duel d, float ox, float oy) {
        float k = stormCharge(d);
        if (k < 0) return;
        float hx = sx(br.handX) + ox, hy = sy(br.handY) + oy, tx = sx(br.tipX) + ox, ty = sy(br.tipY) + oy;
        float pulse = 0.75f + 0.25f * (float) Math.sin(t * 30);
        g.glow((hx + tx) / 2, (hy + ty) / 2, (60 + 120 * k) * sc * pulse, argb((int) (90 + 120 * k), 160, 210, 255));
        g.glow(tx, ty, (30 + 60 * k) * sc, argb((int) (160 + 80 * k), 230, 245, 255));
        // The blade itself, white-hot
        g.color(argb((int) (120 + 135 * k), 235, 248, 255));
        g.line(hx, hy, tx, ty, (2.5f + 2.5f * k) * dp);
        // Arcs: jagged lines from the hilt to the tip, new every few frames
        Random r = new Random((long) (t * 22) * 31 + 7);
        int arcs = 2 + (int) (k * 3);
        for (int a = 0; a < arcs; a++) {
            int n = 0;
            for (int i = 0; i <= 7; i++) {
                float u = i / 7f, jx = (r.nextFloat() - 0.5f) * (10 + 18 * k) * sc, jy = (r.nextFloat() - 0.5f) * (10 + 18 * k) * sc;
                if (i == 0 || i == 7) { jx = 0; jy = 0; }
                tmpLine[n++] = hx + (tx - hx) * u + jx;
                tmpLine[n++] = hy + (ty - hy) * u + jy;
            }
            g.color(argb((int) (200 + 55 * k), 200, 230, 255));
            g.polyline(tmpLine, 8, 1.6f * dp);
        }
        // And now and then a crack of it to the sky
        if (k > 0.4f && r.nextFloat() < 0.35f + 0.4f * k) {
            int n = 0;
            float x = tx, y = ty;
            tmpLine[n++] = x; tmpLine[n++] = y;
            for (int i = 0; i < 6; i++) {
                x += (r.nextFloat() - 0.5f) * 40 * sc; y -= (H * 0.12f);
                tmpLine[n++] = x; tmpLine[n++] = y;
            }
            g.color(argb((int) (230 * k), 225, 240, 255));
            g.polyline(tmpLine, 7, 1.8f * dp);
        }
    }

    /** Where Stormfall lands: a bolt of lightning from the sky to the spot. */
    private void bolts(Gfx g, Duel d, float ox, float oy) {
        for (int i = 0; i < Duel.IMP_CAP; i++) {
            if (d.impT[i] < 0 || d.impT[i] > 0.3f) continue;
            int kind = d.impKind[i];
            if (kind != Duel.IMP_STORM_HELD && kind != Duel.IMP_STORM_HIT) continue;
            float a = 1 - d.impT[i] / 0.3f;
            float x = sx(d.impX[i]) + ox, y = sy(0) + oy;
            Random r = new Random(d.impId[i] * 97L);
            int n = 0;
            float bx = x + (r.nextFloat() - 0.5f) * 60 * sc;
            for (int k = 0; k <= 9; k++) {
                float u = k / 9f;
                tmpLine[n++] = bx + (x - bx) * u + (k == 9 ? 0 : (r.nextFloat() - 0.5f) * 50 * sc);
                tmpLine[n++] = u * y;
            }
            g.glow(x, y, 160 * sc, argb((int) (180 * a), 170, 210, 255));
            g.color(argb((int) (120 * a), 140, 190, 255));
            g.polyline(tmpLine, 10, 9 * dp * a + 1);
            g.color(argb((int) (255 * a), 240, 248, 255));
            g.polyline(tmpLine, 10, 3 * dp * a + 1);
            if (kind == Duel.IMP_STORM_HIT) {
                g.color(argb((int) (140 * a), 200, 20, 30));
                g.fillRect(0, 0, W, H);
            }
        }
    }

    // ------------------------------------------------------------------ effects

    private void effects(Gfx g, Duel d, float ox, float oy) {
        for (int i = 0; i < d.fxN; i++) {
            float k = d.fxLife[i] / d.fxMax[i];
            float x = sx(d.fxX[i]) + ox, y = sy(d.fxY[i]) + oy;
            switch (d.fxKind[i]) {
                case Duel.FX_SPARK:
                    // Bright: white-hot streaks
                    g.color(argb((int) (255 * Math.min(1, k * 1.4f)), 255, 236 + (int) (19 * k), 170 + (int) (85 * k)));
                    g.line(x, y, x - d.fxVX[i] * 0.03f * sc, y + d.fxVY[i] * 0.03f * sc, 2.3f * dp * (0.5f + k));
                    break;
                case Duel.FX_EMBER:
                    // Dull: small, dim orange, dropping
                    g.color(argb((int) (190 * k), 220, 120, 50));
                    g.fillCircle(x, y, (1.1f + 1.3f * k) * dp);
                    break;
                case Duel.FX_INK: {
                    float vx = d.fxVX[i], vy = d.fxVY[i], v = (float) Math.sqrt(vx * vx + vy * vy);
                    g.color(argb((int) (230 * k), 112, 12, 26));
                    if (v > 160) {
                        // Still flying: a streak along its path, thick at the head
                        float l = Math.min(0.05f, 9 / v);
                        g.line(x, y, x - vx * l * sc, y + vy * l * sc, (2.2f + 2.4f * k) * sc);
                    } else g.fillCircle(x, y, (2.2f + 3.6f * (1 - k)) * sc);
                    break;
                }
                case Duel.FX_DUST:
                    g.color(argb((int) (70 * k), 150, 130, 135));
                    g.fillCircle(x, y, (6 + 12 * (1 - k)) * sc);
                    break;
                case Duel.FX_WIND:
                    g.color(argb((int) (150 * k), 210, 240, 248));
                    g.line(x, y, x - d.fxVX[i] * 0.06f * sc, y + d.fxVY[i] * 0.06f * sc, 1.6f * dp);
                    break;
                case Duel.FX_ZAP: {
                    // A crackle of lightning: a short jagged line, blue-white
                    float vx = d.fxVX[i] * 0.03f * sc, vy = d.fxVY[i] * 0.03f * sc;
                    float mx = x - vx * 0.5f + vy * 0.3f, my = y + vy * 0.5f + vx * 0.3f;
                    g.color(argb((int) (255 * k), 210, 236, 255));
                    g.line(x, y, mx, my, 1.8f * dp);
                    g.line(mx, my, x - vx, y + vy, 1.4f * dp);
                    break;
                }
                case Duel.FX_MOTE:
                    g.glow(x, y, 7 * dp, argb((int) (160 * k), 170, 255, 200));
                    g.color(argb((int) (230 * k), 230, 255, 235));
                    g.fillCircle(x, y, 1.4f * dp);
                    break;
                case Duel.FX_PETAL: {
                    float flip = (float) Math.sin(t * 9 + i);
                    float s = 3 * dp;
                    g.color(argb((int) (240 * k), 248, 200, 190));
                    g.line(x - s, y - s * 0.6f * flip, x + s, y + s * 0.6f * flip, s * 0.9f);
                    break;
                }
            }
        }
        if (d.ringT >= 0) {
            float k = d.ringT / 0.5f;
            float rad = (12 + (d.ringBig > 0 ? 120 : 76) * (1 - (1 - k) * (1 - k))) * sc;
            g.color(argb((int) (220 * (1 - k)), 255, 240, 210));
            g.strokeCircle(sx(d.ringX) + ox, sy(d.ringY) + oy, rad, 3 * dp * (1 - k) + 0.5f);
            g.glow(sx(d.ringX) + ox, sy(d.ringY) + oy, rad * 0.9f, argb((int) (120 * (1 - k)), 255, 210, 150));
        }
        for (int w = 0; w < Duel.WAVES; w++) {
            if (!d.waveOn[w]) continue;
            float x = sx(d.waveX[w]) + ox, dir = d.waveDir[w];
            for (int i = 0; i < 3; i++) {
                float y0 = sy(60 + i * 40) + oy, y1 = sy(100 + i * 40) + oy;
                g.color(argb(170 - i * 30, 210, 240, 250));
                g.line(x - dir * 10 * sc, y0, x + dir * 14 * sc, (y0 + y1) / 2, 3 * dp);
                g.line(x + dir * 14 * sc, (y0 + y1) / 2, x - dir * 10 * sc, y1, 3 * dp);
            }
            g.glow(x, sy(110) + oy, 70 * sc, 0x55C8F0FF);
        }
    }

    /** What each blow leaves for a moment where it landed. */
    private void impacts(Gfx g, Duel d, float ox, float oy) {
        for (int i = 0; i < Duel.IMP_CAP; i++) {
            float a = d.impT[i];
            if (a < 0) continue;
            float x = sx(d.impX[i]) + ox, y = sy(d.impY[i]) + oy, dir = d.impDir[i];
            switch (d.impKind[i]) {
                case Duel.IMP_PARRY:
                case Duel.IMP_PARRY_HEAVY:
                case Duel.IMP_REN_PARRY:
                case Duel.IMP_REN_GUARD: {
                    // A deflect: a white-hot star, a flare across, and light (hers smaller, and her parry of a
                    // single cut smaller still)
                    boolean big = d.impKind[i] == Duel.IMP_PARRY_HEAVY, small = d.impKind[i] == Duel.IMP_REN_GUARD;
                    boolean hers = d.impKind[i] == Duel.IMP_REN_PARRY || small;
                    float life = big ? 0.24f : small ? 0.14f : 0.18f;
                    if (a > life) break;
                    float k = a / life, grow = Math.min(1, a / 0.04f), fade = 1 - k;
                    float size = (big ? 1.5f : small ? 0.55f : hers ? 0.85f : 1f) * sc;
                    g.glow(x, y, (60 + 40 * grow) * size, argb((int) (230 * fade), 255, 244, 214));
                    int rays = big ? 10 : 7;
                    for (int j = 0; j < rays; j++) {
                        double ang = j * Math.PI * 2 / rays + i * 0.7f;
                        float len = (big ? 120 : 82) * size * grow * (j % 2 == 0 ? 1 : 0.55f);
                        g.color(argb((int) (255 * fade), 255, 250, 230));
                        g.line(x, y, x + (float) Math.cos(ang) * len, y + (float) Math.sin(ang) * len, (2.4f - 1.2f * k) * dp);
                    }
                    if (!hers) {
                        float fl = (big ? 260 : 190) * size * grow;
                        g.color(argb((int) (230 * fade), 255, 255, 255));
                        g.line(x - fl, y, x + fl, y, 2.2f * dp * fade + 0.4f);
                        g.color(argb((int) (120 * fade), 255, 220, 160));
                        g.line(x - fl * 0.6f, y, x + fl * 0.6f, y, 6 * dp * fade);
                    }
                    g.color(argb((int) (255 * fade), 255, 255, 255));
                    g.fillCircle(x, y, (6 + 6 * (1 - grow)) * size * fade + 1);
                    break;
                }
                case Duel.IMP_GUARD: {
                    // A guard: no star, no white flash; a dull, heavy knock, the blow's weight pressing in, and the
                    // feet skidding back across the stones
                    boolean mine = true;
                    float life = 0.3f;
                    if (a > life) break;
                    float k = a / life, fade = 1 - k;
                    float size = (mine ? 1f : 0.7f) * sc;
                    if (k < 0.5f) {
                        float kk = k / 0.5f;
                        g.glow(x, y, (30 + 14 * kk) * size, argb((int) (150 * (1 - kk)), 190, 105, 50));
                        g.color(argb((int) (200 * (1 - kk)), 120, 70, 40));
                        g.fillCircle(x, y, 7 * size * (1 - kk * 0.6f));
                        // Two arcs in front of the blade, squashed toward the one guarding
                        for (int ring = 0; ring < 2; ring++) {
                            float rad = (16 + 12 * kk + ring * 11) * size;
                            int n = 0;
                            for (int j = 0; j <= 6; j++) {
                                double ang = Math.toRadians(-62 + j * 20.6);
                                tmpLine[n++] = x + dir * (float) Math.cos(ang) * rad * 0.55f;
                                tmpLine[n++] = y + (float) Math.sin(ang) * rad;
                            }
                            g.color(argb((int) ((ring == 0 ? 200 : 120) * (1 - kk)), 175, 125, 90));
                            g.polyline(tmpLine, 7, (ring == 0 ? 4.5f : 2.5f) * dp * (1 - kk) + 0.5f);
                        }
                    }
                    if (mine) {
                        // Skid marks behind the feet
                        float fx = sx(d.impX[i] - dir * 36) + ox, gy0 = sy(0) + oy + 3 * dp;
                        float len = (26 + 60 * Math.min(1, a / 0.12f)) * sc;
                        g.color(argb((int) (110 * fade), 210, 170, 140));
                        g.line(fx - dir * 8 * sc, gy0, fx - dir * (8 * sc + len), gy0, 2.2f * dp);
                        g.line(fx + dir * 14 * sc, gy0 + 2 * dp, fx + dir * 14 * sc - dir * len * 0.7f, gy0 + 2 * dp, 1.6f * dp);
                    }
                    break;
                }
                case Duel.IMP_HIT:
                case Duel.IMP_HURT:
                case Duel.IMP_FINISH: {
                    // A cut: a streak across the body along the blade's path
                    boolean fin = d.impKind[i] == Duel.IMP_FINISH, hurt = d.impKind[i] == Duel.IMP_HURT;
                    float life = fin ? 0.5f : 0.2f;
                    if (a > life) break;
                    float k = a / life, grow = Math.min(1, a / (fin ? 0.06f : 0.035f)), fade = 1 - k * k;
                    double ang = Math.toRadians(d.impAng[i]);
                    float ux = (float) Math.cos(ang) * dir, uy = -(float) Math.sin(ang);
                    float len = (fin ? 230 : 70) * sc * grow, wid = (fin ? 9 : 5.5f) * sc * (1 - k * 0.6f);
                    poly[0] = x - ux * len; poly[1] = y - uy * len;
                    poly[2] = x - uy * wid; poly[3] = y + ux * wid;
                    poly[4] = x + ux * len; poly[5] = y + uy * len;
                    poly[6] = x + uy * wid; poly[7] = y - ux * wid;
                    g.color(hurt ? argb((int) (220 * fade), 220, 40, 50) : argb((int) (200 * fade), 160, 20, 36));
                    g.poly(poly, 4);
                    g.color(argb((int) (255 * fade), 255, hurt ? 220 : 245, hurt ? 220 : 240));
                    g.line(x - ux * len * 0.85f, y - uy * len * 0.85f, x + ux * len * 0.85f, y + uy * len * 0.85f, wid * 0.35f + 0.5f);
                    break;
                }
                case Duel.IMP_STAMP: {
                    float life = 0.3f;
                    if (a > life) break;
                    float k = a / life;
                    float gy0 = sy(0) + oy;
                    g.color(argb((int) (160 * (1 - k)), 230, 200, 170));
                    float rx = (30 + 120 * k) * sc;
                    for (int j = 0; j < 2; j++) {
                        g.line(x - rx * (1 - j * 0.3f), gy0 - 2 * dp, x - rx * 0.3f, gy0 - 2 * dp, (3 - j) * dp * (1 - k));
                        g.line(x + rx * 0.3f, gy0 - 2 * dp, x + rx * (1 - j * 0.3f), gy0 - 2 * dp, (3 - j) * dp * (1 - k));
                    }
                    break;
                }
            }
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

    /**
     * How strongly the red warning shows now (0 none, 1 full): from the moment it's given until her blow lands, then
     * fading quickly.
     */
    private float dangerShown(Duel d) {
        float age = d.time - d.dangerT;
        if (age < 0 || d.b.state != Duel.B_ATTACK || d.move < 0 || d.dangerKind < 0 || d.dangerSerial != d.moveSerial) return 0;
        float after = d.moveT - d.dangerStrikeT;
        return after <= 0 ? 1 : Math.max(0, 1 - after / 0.15f);
    }

    /**
     * The red warning over Ren before a sweep, thrust or grab. Each has its own shape and carries the icon of the
     * button that answers it: JUMP's arrow in a circle for a sweep; DODGE's arrows in a diamond for a thrust,
     * pointing at her (step in); DODGE's arrows in a square for a grab, pointing away (get out).
     */
    private void danger(Gfx g, Duel d, float ox, float oy) {
        float shown = dangerShown(d);
        if (shown <= 0) return;
        float age = d.time - d.dangerT;
        float pop = Math.min(1, age / 0.1f);
        float fade = shown;
        int kind = d.dangerKind;
        float toHer = Math.signum(d.b.x - d.p.x);
        if (toHer == 0) toHer = 1;
        // (Over her head, but kept below the bars at the top when she's in the air)
        float x = sx(br.headX) + ox, y = Math.max(sy(br.headY + 44) + oy, 104 * dp);
        float s = 21 * dp * (0.6f + 0.4f * pop) * (age < 0.1f ? 1.25f - 0.25f * pop : 1);
        float beat = 0.85f + 0.15f * (float) Math.sin(t * 16);
        if (kind == Duel.HOLD) g.glow(x, y, s * 3, argb((int) (150 * fade * beat), 255, 200, 90));
        else g.glow(x, y, s * 3, argb((int) (160 * fade * beat), 255, 30, 40));
        int red = argb((int) (255 * fade), 222, 28, 44), white = argb((int) (255 * fade), 255, 236, 228);
        float w = 3.2f * dp;
        if (kind == Duel.HOLD) {
            Duel.Move m = Duel.MOVE[d.move];
            float left = Math.max(0, (d.dangerStrikeT - d.moveT) / (d.dangerStrikeT - m.strikes[0].warnAt));
            boolean held = d.guardHeld;
            // (Off to the side: she hangs in the air above the middle)
            float bx = W * 0.7f, by = H * 0.24f, rr = 30 * dp;
            int gold = held ? argb((int) (255 * fade), 140, 235, 160) : argb((int) (255 * fade), 242, 198, 106);
            g.glow(bx, by, rr * 2.6f, held ? argb((int) (120 * fade), 120, 255, 160) : argb((int) (150 * fade * beat), 255, 200, 90));
            g.color(argb((int) (200 * fade), 16, 12, 20));
            g.fillCircle(bx, by, rr);
            // The ring: what's left of the charge
            int segs = 40, lit = (int) Math.ceil(segs * left);
            for (int i = 0; i < lit; i++) {
                double a0 = -Math.PI / 2 + i * Math.PI * 2 / segs, a1 = a0 + Math.PI * 2 / segs * 0.8;
                g.color(gold);
                g.line(bx + (float) Math.cos(a0) * rr * 1.18f, by + (float) Math.sin(a0) * rr * 1.18f,
                    bx + (float) Math.cos(a1) * rr * 1.18f, by + (float) Math.sin(a1) * rr * 1.18f, 3.2f * dp);
            }
            // GUARD's icon: a blade held up, with its guard
            g.color(gold);
            g.line(bx, by - rr * 0.55f, bx, by + rr * 0.45f, 3.4f * dp);
            g.line(bx - rr * 0.32f, by + rr * 0.18f, bx + rr * 0.32f, by + rr * 0.18f, 3.4f * dp);
            g.color(argb((int) (250 * fade), 255, 240, 220));
            g.text(held ? "HOLDING" : "HOLD GUARD", bx, by + rr * 1.18f + 22 * dp, 18 * dp, 0, true, 0.25f);
            return;
        }
        switch (kind) {
            case Duel.SWEEP: {
                // A circle with JUMP's arrow, over a low line (her blade along the ground)
                g.color(red);
                g.fillCircle(x, y, s);
                g.color(white);
                g.line(x - s * 0.45f, y + s * 0.02f, x, y - s * 0.42f, w);
                g.line(x, y - s * 0.42f, x + s * 0.45f, y + s * 0.02f, w);
                g.line(x - s * 0.5f, y + s * 0.45f, x + s * 0.5f, y + s * 0.45f, w * 0.8f);
                break;
            }
            case Duel.THRUST: {
                // A diamond with DODGE's arrows pointing at her: step in
                g.color(red);
                poly[0] = x; poly[1] = y - s * 1.18f; poly[2] = x + s * 1.18f; poly[3] = y;
                poly[4] = x; poly[5] = y + s * 1.18f; poly[6] = x - s * 1.18f; poly[7] = y;
                g.poly(poly, 4);
                g.color(white);
                chevrons(g, x, y, s * 0.42f, toHer, w);
                break;
            }
            default: {
                // A square with DODGE's arrows pointing away from her: get out of her reach
                g.color(red);
                g.roundRect(x - s * 0.95f, y - s * 0.95f, x + s * 0.95f, y + s * 0.95f, s * 0.22f);
                g.color(white);
                chevrons(g, x, y, s * 0.42f, -toHer, w);
                break;
            }
        }
        if (hints) {
            String h = kind == Duel.SWEEP ? "JUMP" : kind == Duel.THRUST ? "STEP IN" : "DODGE AWAY";
            g.color(argb((int) (245 * fade), 255, 222, 212));
            g.text(h, x, y - s * 1.25f - 8 * dp, 13 * dp, 0, false, 0.2f);
        }
    }

    /** DODGE's two arrows (as on its button), pointing [dir] (1 right, -1 left). */
    private void chevrons(Gfx g, float x, float y, float s, float dir, float w) {
        for (int k = 0; k < 2; k++) {
            float cx = x + dir * (k == 0 ? -s * 0.45f : s * 0.55f);
            g.line(cx - dir * s * 0.5f, y - s * 0.75f, cx + dir * s * 0.35f, y, w);
            g.line(cx + dir * s * 0.35f, y, cx - dir * s * 0.5f, y + s * 0.75f, w);
        }
    }

    // ------------------------------------------------------------------ bars, buttons and words

    private void hud(Gfx g, Duel d, Controls c) {
        float pad = 18 * dp;
        boolean training = d.lesson >= 0;
        // (Falling: the bars fade, the buttons go)
        float hudA = 1 - Math.min(1, deathK * 3);
        if (d.introT >= 0) hudA *= Math.max(0, (d.introT - (Duel.INTRO_LEN - 0.6f)) / 0.6f);
        int ps = d.p.state;
        boolean down = ps == Duel.P_FALLING || ps == Duel.P_DEAD || ps == Duel.P_REVIVE;
        if (hudA > 0.02f) {
            // Ren: name, lives, health, posture (top middle)
            if (d.practice >= 0) practicePanel(g, d, hudA);
            else if (!training) {
                float bw = W * 0.4f, bx = W / 2 - bw / 2, by = 34 * dp;
                g.color(fade(0xE6EADDD0, hudA));
                g.text(Duel.BOSS_NAME, W / 2, 24 * dp, 11 * dp, 0, true, 0.22f);
                g.color(fade(0x66000000, hudA));
                g.roundRect(bx, by, bx + bw, by + 6 * dp, 3 * dp);
                g.color(fade(0xFFB4262F, hudA));
                float f = Math.max(0, d.b.hp) / d.b.hpMax;
                if (f > 0) g.roundRect(bx, by, bx + bw * f, by + 6 * dp, 3 * dp);
                for (int i = 0; i < 2; i++) {
                    float lx = bx - 14 * dp - i * 14 * dp, ly = by + 3 * dp;
                    g.color(fade(i < d.lives ? 0xFFE0283A : 0x55E0283A, hudA));
                    g.fillCircle(lx, ly, 4.5f * dp);
                }
                posture(g, d.b.posture / d.b.postureMax, W / 2, by + 16 * dp, W * 0.17f, hudA);
            } else if (d.lessonDoneT < 0) lesson(g, d); // (the "well done" banner takes its place)
            if (demo != null) demoCaption(g, d, hudA);

            // The Wanderer: health (top left) and the bead for rising again, posture (bottom middle)
            float hw = W * 0.24f, hx = pad, hy = 22 * dp;
            g.color(fade(0x66000000, hudA));
            g.roundRect(hx, hy, hx + hw, hy + 7 * dp, 3.5f * dp);
            float pf = Math.max(0, d.p.hp) / d.p.hpMax;
            g.color(fade(pf < 0.3f ? 0xFFE2655A : 0xFFA6DBC0, hudA));
            if (pf > 0) g.roundRect(hx, hy, hx + hw * pf, hy + 7 * dp, 3.5f * dp);
            if (!training) {
                float bx = hx + 6 * dp, by = hy + 19 * dp, s = 5 * dp;
                boolean have = d.revives > 0;
                if (have) g.glow(bx, by, s * 2.6f, fade(0x66F2C66A, hudA));
                poly[0] = bx; poly[1] = by - s; poly[2] = bx + s; poly[3] = by; poly[4] = bx; poly[5] = by + s; poly[6] = bx - s; poly[7] = by;
                g.color(fade(have ? 0xFFF2C66A : 0x44FFFFFF, hudA));
                g.poly(poly, 4);
                g.color(fade(have ? 0xCCF2E6DA : 0x55F2E6DA, hudA));
                g.text(have ? "RISE AGAIN" : "", bx + 10 * dp, by + 3.5f * dp, 8.5f * dp, -1, false, 0.15f);
            }
            posture(g, d.p.posture / d.p.postureMax, W / 2, H - 22 * dp, W * 0.15f, hudA);
        }

        // Ren beyond the edge of the view: a mark pointing to her
        float bxs = sx(d.b.x);
        if (hudA > 0.02f && d.b.state != Duel.B_DEAD && (bxs < -12 * dp || bxs > W + 12 * dp)) {
            float side = bxs < 0 ? -1 : 1, mx = side < 0 ? 20 * dp : W - 20 * dp, my = H * 0.3f;
            float pulse = 0.7f + 0.3f * (float) Math.sin(t * 5);
            g.glow(mx, my, 26 * dp, argb((int) (120 * pulse * hudA), 255, 50, 60));
            poly[0] = mx + side * 9 * dp; poly[1] = my;
            poly[2] = mx - side * 5 * dp; poly[3] = my - 10 * dp;
            poly[4] = mx - side * 1 * dp; poly[5] = my;
            poly[6] = mx - side * 5 * dp; poly[7] = my + 10 * dp;
            g.color(argb((int) (240 * hudA), 230, 50, 60));
            g.poly(poly, 4);
            g.color(argb((int) (200 * hudA), 240, 220, 210));
            g.text("REN", mx - side * 2 * dp, my + 24 * dp, 9 * dp, 0, false, 0.15f);
        }

        // Pause (kept out of the opening scene, which a tap anywhere skips)
        float pa = d.introT >= 0 ? hudA : 1;
        g.color(argb((int) (0x44 * pa), 0, 0, 0));
        g.fillCircle(c.pauseX, c.pauseY, c.pauseR);
        g.color(argb((int) (0xDD * pa), 255, 255, 255));
        g.roundRect(c.pauseX - 6 * dp, c.pauseY - 7 * dp, c.pauseX - 2 * dp, c.pauseY + 7 * dp, 1.5f * dp);
        g.roundRect(c.pauseX + 2 * dp, c.pauseY - 7 * dp, c.pauseX + 6 * dp, c.pauseY + 7 * dp, 1.5f * dp);

        if (!down && d.introT < 0) controls(g, d, c);
    }

    /** Practice: which of her techniques, and what answers it. */
    private void practicePanel(Gfx g, Duel d, float a) {
        Duel.Move m = Duel.MOVE[Math.max(0, Math.min(Duel.MOVES - 1, d.practice))];
        float bw = Math.min(W - 2 * (W * 0.24f + 34 * dp), 520 * dp), bx = W / 2 - bw / 2, by = 10 * dp;
        g.color(argb((int) (160 * a), 0, 0, 0));
        g.roundRect(bx, by, bx + bw, by + 54 * dp, 10 * dp);
        g.color(argb((int) (230 * a), 242, 198, 106));
        g.text("PRACTICE", bx + 12 * dp, by + 17 * dp, 9 * dp, -1, false, 0.2f);
        g.color(argb((int) (250 * a), 242, 232, 222));
        g.text(m.name.replace("Red warning: ", "").toUpperCase(), W / 2, by + 21 * dp, 14 * dp, 0, true, 0.12f);
        g.color(argb((int) (225 * a), 214, 202, 192));
        g.text(m.tip, W / 2, by + 41 * dp, 11 * dp, 0, false, 0.02f);
    }

    /** What the master is doing and why, under Ren's bars (not while a big banner says it already). */
    private void demoCaption(Gfx g, Duel d, float a) {
        Master m = demo;
        if (m.title.isEmpty() || d.introT >= 0 || d.b.state == Duel.B_INTRO || d.b.state == Duel.B_PHASE || d.won || d.p.state == Duel.P_DEAD) return;
        float age = d.time - m.saidAt;
        float pop = Math.min(1, Math.max(0, age) / 0.18f);
        a *= 0.4f + 0.6f * pop;
        float bw = Math.min(W * 0.5f, 430 * dp), bx = W / 2 - bw / 2, by = 60 * dp, bh = 46 * dp;
        g.color(argb((int) (165 * a), 0, 0, 0));
        g.roundRect(bx, by, bx + bw, by + bh, 10 * dp);
        // A small tag, then the title and the line
        g.color(argb((int) (230 * a), 242, 198, 106));
        g.text("WATCH", bx + 12 * dp, by + 17 * dp, 9 * dp, -1, false, 0.2f);
        g.color(argb((int) (250 * a), 242, 232, 222));
        g.text(m.title.toUpperCase(), W / 2, by + 19 * dp, 13.5f * dp, 0, true, 0.12f);
        g.color(argb((int) (230 * a), 214, 202, 192));
        g.text(m.line, W / 2, by + 37 * dp, 11.5f * dp, 0, false, 0.02f);
    }

    private static int fade(int argb, float a) {
        int al = (int) (((argb >>> 24) & 0xFF) * Math.max(0, Math.min(1, a)));
        return (al << 24) | (argb & 0x00FFFFFF);
    }

    /** A posture bar: grows from the middle outwards, orange to red, glowing when nearly broken. */
    private void posture(Gfx g, float f, float cx, float cy, float half, float a) {
        f = Math.max(0, Math.min(1, f));
        g.color(fade(0x44000000, a));
        g.roundRect(cx - half, cy - 2.5f * dp, cx + half, cy + 2.5f * dp, 2.5f * dp);
        if (f <= 0.01f) return;
        int r = 240, gg = (int) (190 - 150 * f), b = (int) (80 - 60 * f);
        if (f > 0.8f) g.glow(cx, cy, half * f * 1.1f, argb((int) (120 * a * (f - 0.8f) / 0.2f), 255, 80, 40));
        g.color(argb((int) (255 * a), r, gg, b));
        g.roundRect(cx - half * f, cy - 2.5f * dp, cx + half * f, cy + 2.5f * dp, 2.5f * dp);
        g.color(fade(0xCCFFFFFF, a));
        g.fillRect(cx - 0.8f * dp, cy - 4 * dp, cx + 0.8f * dp, cy + 4 * dp);
    }

    private void controls(Gfx g, Duel d, Controls c) {
        boolean finish = d.b.state == Duel.B_BROKEN && d.p.state != Duel.P_FINISH && d.lives > 0;
        // A red warning up: the button that answers it glows red and beats with it
        float warn = dangerShown(d);
        int warnButton = warn > 0 ? (d.dangerKind == Duel.SWEEP ? Controls.JUMP : d.dangerKind == Duel.HOLD ? Controls.GUARD : Controls.DODGE) : -1;
        boolean holdWarn = warn > 0 && d.dangerKind == Duel.HOLD;
        for (int i = 0; i < Controls.COUNT; i++) {
            float x = c.x[i], y = c.y[i], r = c.r[i] * (c.down[i] ? 0.93f : 1);
            boolean off = i == Controls.HEAL && d.heals <= 0;
            if (i == warnButton) {
                float beat = 0.75f + 0.25f * (float) Math.sin(t * 16);
                if (holdWarn) {
                    // (Stormfall: gold, and steady green once it's held)
                    boolean held = d.guardHeld;
                    g.glow(x, y, r * 2.3f, held ? argb((int) (150 * warn), 120, 255, 160) : argb((int) (170 * warn * beat), 255, 200, 90));
                    g.color(held ? argb((int) (150 * warn), 40, 140, 70) : argb((int) (150 * warn), 170, 120, 30));
                    g.fillCircle(x, y, r);
                    g.color(held ? argb((int) (255 * warn), 140, 235, 160) : argb((int) (255 * warn), 242, 198, 106));
                    g.strokeCircle(x, y, r * (1.06f + (held ? 0.04f : 0.06f * beat)), 3 * dp);
                } else {
                    g.glow(x, y, r * 2.1f, argb((int) (170 * warn * beat), 255, 30, 40));
                    g.color(argb((int) (150 * warn), 200, 20, 36));
                    g.fillCircle(x, y, r);
                    g.color(argb((int) (255 * warn), 255, 70, 80));
                    g.strokeCircle(x, y, r * (1.06f + 0.06f * beat), 3 * dp);
                }
            }
            g.color(c.down[i] ? 0x66FFFFFF : 0x33000000);
            g.fillCircle(x, y, r);
            float since = t - c.pressT[i];
            if (since >= 0 && since < 0.35f && c.pressT[i] > 0) {
                float k = since / 0.35f;
                g.color(argb((int) (200 * (1 - k)), 255, 236, 200));
                g.strokeCircle(x, y, c.r[i] * (1 + 0.45f * k), 2.5f * dp * (1 - k) + 0.5f);
            }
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
        if (warnButton == Controls.DODGE) {
            // Which way to push it with the dodge: at her for a thrust, away from her for a grab
            float toHer = Math.signum(d.b.x - d.p.x);
            if (toHer == 0) toHer = 1;
            float dir = d.dangerKind == Duel.THRUST ? toHer : -toHer;
            float ax = bx + dir * c.stickR * 1.25f, beat = 0.75f + 0.25f * (float) Math.sin(t * 16);
            g.glow(ax, by, c.stickR * 0.9f, argb((int) (150 * warn * beat), 255, 30, 40));
            g.color(argb((int) (255 * warn), 236, 40, 56));
            poly[0] = ax + dir * 14 * dp; poly[1] = by;
            poly[2] = ax - dir * 6 * dp; poly[3] = by - 13 * dp;
            poly[4] = ax - dir * 6 * dp; poly[5] = by + 13 * dp;
            g.poly(poly, 3);
        }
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
        if (d.b.state == Duel.B_INTRO && d.lesson < 0 && d.introT < 0) {
            float k = d.b.stateT;
            float a = Math.min(1, k / 0.4f) * Math.min(1, (1.6f - k) / 0.4f);
            if (a > 0) big(g, "REN", "Warden of the Pass", a, 0xF2E6DA);
        }
    }

    /**
     * Falling for the first time: the choice, there from the first moments of the fall and staying while the view
     * closes in. It only takes a tap once it's been up a moment (a thumb still pressing ATTACK from the fight can't
     * choose by accident).
     */
    private void prompt(Gfx g, Duel d, Controls c, float dt) {
        boolean on = d.p.state == Duel.P_FALLING;
        float want = on && deathT > 0.2f ? 1 : 0;
        promptA += (want - promptA) * Math.min(1, dt * (on ? 5 : 9));
        if (!on && promptA < 0.01f) { promptA = 0; promptArmed = false; promptPressed = 0; return; }
        promptArmed = on && deathT > 1.0f;
        float a = promptA;
        // The right side darkens behind it
        g.hGradient(W * 0.4f, 0, W, H, 0x00000000, argb((int) (170 * a), 6, 2, 6));
        // A column right of the Wanderer, kept clear of every fight button beside it (so a thumb reaching for JUMP
        // or DODGE as you fall can't land on a choice)
        float bw = Math.min(220 * dp, W * 0.34f), bh = 46 * dp, gap = 14 * dp;
        float titleY = H * 0.2f + 10 * dp, ry = titleY + 30 * dp + bh / 2 + 6 * dp, gyy = ry + bh + gap;
        float colTop = titleY - 26 * dp, colBottom = gyy + bh / 2 + 10 * dp;
        float right = W * 0.73f + bw / 2;
        for (int i = 0; i < Controls.COUNT; i++) {
            if (c.x[i] < W * 0.5f) continue;
            float rr = c.r[i] * 1.22f;
            if (c.y[i] + rr < colTop || c.y[i] - rr > colBottom) continue;
            right = Math.min(right, c.x[i] - rr - 14 * dp);
        }
        float cx = Math.max(W * 0.42f + bw / 2, right - bw / 2);
        g.color(argb((int) (240 * a), 242, 230, 218));
        g.text("RISE AGAIN?", cx, titleY, 24 * dp, 0, true, 0.22f);
        g.color(argb((int) (190 * a), 210, 196, 186));
        g.text("Once a fight", cx, titleY + 20 * dp, 11 * dp, 0, false, 0.12f);
        reviveL = cx - bw / 2; reviveR = cx + bw / 2; reviveT = ry - bh / 2; reviveB = ry + bh / 2;
        float gy = gyy;
        giveL = cx - bw / 2; giveR = cx + bw / 2; giveT = gy - bh / 2; giveB = gy + bh / 2;
        float ready = promptArmed ? 1 : 0.55f;
        // Revive: gold, glowing softly when it's ready
        if (promptArmed) g.glow(cx, ry, bw * 0.75f, argb((int) ((70 + 40 * Math.sin(t * 3)) * a), 242, 198, 106));
        g.color(promptPressed == 1 ? argb((int) (235 * a), 70, 52, 30) : argb((int) (220 * a), 26, 18, 22));
        g.roundRect(reviveL, reviveT, reviveR, reviveB, 12 * dp);
        g.color(argb((int) (255 * a * ready), 242, 198, 106));
        strokeRound(g, reviveL, reviveT, reviveR, reviveB, 2 * dp);
        g.text("REVIVE", cx, ry + 6 * dp, 17 * dp, 0, true, 0.2f);
        // Give up: quiet
        g.color(promptPressed == 2 ? argb((int) (200 * a), 60, 56, 60) : argb((int) (170 * a), 0, 0, 0));
        g.roundRect(giveL, giveT, giveR, giveB, 12 * dp);
        g.color(argb((int) (130 * a * ready), 255, 255, 255));
        strokeRound(g, giveL, giveT, giveR, giveB, 1.4f * dp);
        g.color(argb((int) (215 * a * ready), 232, 222, 214));
        g.text("GIVE UP", cx, gy + 5.5f * dp, 15 * dp, 0, true, 0.2f);
    }

    /** A rounded outline (as lines and corner arcs). */
    private void strokeRound(Gfx g, float l, float tp, float r, float b, float w) {
        float rad = 12 * dp;
        g.line(l + rad, tp, r - rad, tp, w);
        g.line(l + rad, b, r - rad, b, w);
        g.line(l, tp + rad, l, b - rad, w);
        g.line(r, tp + rad, r, b - rad, w);
        for (int c = 0; c < 4; c++) {
            float cx = c == 0 || c == 3 ? l + rad : r - rad, cy = c < 2 ? tp + rad : b - rad, start = c == 0 ? 180 : c == 1 ? 270 : c == 2 ? 0 : 90;
            int n = 0;
            for (int i = 0; i <= 4; i++) {
                double ang = Math.toRadians(start + i * 22.5);
                tmpLine[n++] = cx + (float) Math.cos(ang) * rad;
                tmpLine[n++] = cy + (float) Math.sin(ang) * rad;
            }
            g.polyline(tmpLine, 5, w);
        }
    }

    /** Which button of the choice after falling is under ([x], [y]): 1 revive, 2 give up, 0 neither (or not ready). */
    public int promptHit(float x, float y) {
        if (!promptArmed) return 0;
        float slop = 8 * dp;
        if (x >= reviveL - slop && x <= reviveR + slop && y >= reviveT - slop && y <= reviveB + slop) return 1;
        if (x >= giveL - slop && x <= giveR + slop && y >= giveT - slop && y <= giveB + slop) return 2;
        return 0;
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

    private static float hash(float x) {
        float v = (float) Math.sin(x * 12.9898f + 78.233f) * 43758.5453f;
        return v - (float) Math.floor(v);
    }

    private static int argb(int a, int r, int g, int b) {
        a = Math.max(0, Math.min(255, a));
        return (a << 24) | (Math.max(0, Math.min(255, r)) << 16) | (Math.max(0, Math.min(255, g)) << 8) | Math.max(0, Math.min(255, b));
    }
}
