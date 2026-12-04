package com.steelwind.app;

import java.util.Random;

/**
 * Steelwind's duel itself, with nothing about the screen in it (so it can be played and checked off the phone):
 * the Wanderer against Ren, Warden of the Pass. Health and posture (balance) for both; deflecting at the last
 * moment breaks her posture, and a broken posture opens her to a finishing strike. She has two lives.
 *
 * The ground is y = 0 and up is +y. The pass runs a long way, from {@link #LEFT} to {@link #RIGHT} (minutes of
 * running end to end), and the fight starts in the middle of it, round x = 0.
 */
public final class Duel {

    public interface Events {
        void sound(int id, float volume, float pitch);
        void haptic(int kind);
    }

    // Sounds and vibrations
    public static final int S_SLASH = 0, S_CLANG = 1, S_BLOCK = 2, S_HIT = 3, S_HURT = 4, S_STEP = 5, S_DANGER = 6,
        S_BREAK = 7, S_FINISH = 8, S_HEAL = 9, S_JUMP = 10, S_DODGE = 11, S_WIND = 12, S_GONG = 13, S_VICTORY = 14,
        S_HEAVY = 15, S_PARRIED = 16, SOUNDS = 17;
    public static final int H_TICK = 0, H_DEFLECT = 1, H_BLOCK = 2, H_HIT = 3, H_BREAK = 4, H_FINISH = 5, H_DANGER = 6;

    public static final float LEFT = -20000, RIGHT = 20000, MIN_GAP = 118, WALL = 40;
    /** How much further every blow of hers reaches than its listed range (they fight a blade's length apart). */
    public static final float REACH = 45;
    /** Her lunges stop this far from you (blades meet near the tip; bodies never closer than MIN_GAP). */
    public static final float LUNGE_STOP = 158;

    // Kinds of strike
    public static final int NORMAL = 0, HEAVY = 1, THRUST = 2, SWEEP = 3, GRAB = 4, WAVE = 5;

    // ---------------------------------------------------------------- the Wanderer

    public static final int P_IDLE = 0, P_ATTACK = 1, P_GUARD = 2, P_STUN = 3, P_HIT = 4, P_DODGE = 5, P_AIR = 6,
        P_AIRATK = 7, P_HEAL = 8, P_BROKEN = 9, P_COUNTER = 10, P_FINISH = 11, P_DEAD = 12, P_THROWN = 13, P_RECOIL = 14,
        P_WIN = 15, P_FALLING = 16, P_REVIVE = 17;
    /** Falling the first time: down on one knee while you choose to rise again (once a fight) or give up. */
    public int revives = 1;
    /** Gave up (rather than falling a second time), for the picture. */
    public boolean gaveUp;
    public static final float REVIVE_TIME = 1.7f;
    public static final float P_HP = 100, P_POSTURE = 100;
    public static final int HEALS = 3;

    public static final class Fighter {
        public float x, y, vx, vy, face = 1;
        public float hp, hpMax, posture, postureMax;
        public int state;
        public float stateT;
        /** When posture last went up (it only recovers after a moment). */
        public float postureT = -10;
        /** Flash when hit (counts down). */
        public float hurt;
        /** Walking speed (for the legs). */
        public float walk;
    }

    public final Fighter p = new Fighter();
    /** Which strike of the three-strike combo (0..2), and whether the next one is queued. */
    public int combo;
    public boolean comboQueued;
    public int heals = HEALS;
    public boolean healed;
    public float guardPressT = -10;
    private final float[] guardPresses = new float[7];
    private int guardPressN;
    public float dodgeDir, dodgeStartT = -10;
    public float sweepJumpT = -10;
    /** Downstrike (after jumping her sweep) rather than a plain air slash. */
    public boolean downstrike;

    // Input (set by the screen every frame, and presses as they happen)
    public float moveX;
    public boolean guardHeld;
    private float bufAttack = -10, bufGuard = -10, bufDodge = -10, bufJump = -10, bufHeal = -10;
    private static final float BUFFER = 0.2f;

    // ---------------------------------------------------------------- Ren

    public static final int B_IDLE = 0, B_ATTACK = 1, B_GUARD = 2, B_FLINCH = 3, B_STAGGER = 4, B_BROKEN = 5,
        B_PHASE = 6, B_DEAD = 7, B_INTRO = 8, B_WATCH = 9;
    public static final String BOSS_NAME = "REN, WARDEN OF THE PASS";
    /** Her health in each life. */
    public static float HP1 = 320, HP2 = 360;
    /** How readily she guards your attacks (and how much more after each one), and how fast her posture recovers. */
    public static float GUARD0 = 0.55f, GUARD_STEP = 0.15f, REGEN = 25f, REGEN_DELAY = 0.5f;
    /** Your sword: damage (the third strike of a combo more), and the posture it costs her (on a hit, on her guard). */
    public static float HIT = 6, HIT3 = 9, HIT_POST = 1, GUARD_POST = 1;
    /** How much deflecting her blows (and stepping on her thrust, and the downstrike) cracks her posture. */
    public static float DEFLECT_K = 0.6f, RIPOSTE = 30, DOWNSTRIKE = 22;
    /** How hard she hits. */
    public static float DMG_K = 1.9f;

    public final Fighter b = new Fighter();
    public int lives = 2, phase = 1;
    public int move = -1;
    /** Counts every technique she starts (so the picture knows a new one began, even the same again). */
    public int moveSerial;
    public float moveT, moveSpeed = 0.94f;
    public int strikeIdx;
    private float lungeLeft1, lungeLeft2;
    public float idleFor, staggerFor;
    public int guardStreak;
    public float lastPlayerHitT = -10;
    private float lastFlinchT = -10;
    private int lastMove = -1;
    private final float[] cool = new float[MOVES];
    /** The danger warning (shows for a moment before a sweep, thrust or grab). */
    public float dangerT = -10;
    public int dangerKind = -1;
    /** A blade about to land glints (time of the coming heavy strike, or -10). */
    public float glintT = -10;
    public float brokenFor;
    public float guardFor;

    // The wind blade (her ranged slash)
    public boolean waveOn;
    public float waveX, waveDir, waveDmg, wavePost, waveDp, waveGone;

    // ---------------------------------------------------------------- moves

    public static final int M_TWIN = 0, M_FLURRY = 1, M_RISING = 2, M_THRUST = 3, M_SWEEP = 4, M_DASH = 5, M_COUNTER = 6,
        M_OVERHEAD = 7, M_BACKSTEP = 8, M_GALE = 9, M_ARC = 10, M_MOON = 11, M_FEINT = 12, M_GRAB = 13, M_TWIN3 = 14,
        MOVES = 15;

    public static final class Strike {
        public final float t, range, dmg, post, dpost;
        public final int kind;
        public final boolean stagger;

        Strike(float t, int kind, float range, float dmg, float post, float dpost, boolean stagger) {
            this.t = t; this.kind = kind; this.range = range; this.dmg = dmg; this.post = post; this.dpost = dpost; this.stagger = stagger;
        }
    }

    public static final class Move {
        public final int id;
        public final float dur, danger, track, cooldown;
        public final Strike[] strikes;
        /** Up to two lunges: from, to, distance (negative: away). */
        public final float[] lunge;

        Move(int id, float dur, float danger, float track, float cooldown, float[] lunge, Strike... strikes) {
            this.id = id; this.dur = dur; this.danger = danger; this.track = track; this.cooldown = cooldown;
            this.lunge = lunge; this.strikes = strikes;
        }
    }

    private static Strike n(float t, float range, float dmg, float post, float dp) { return new Strike(t, NORMAL, range, dmg, post, dp, false); }
    private static Strike h(float t, float range, float dmg, float post, float dp) { return new Strike(t, HEAVY, range, dmg, post, dp, true); }

    public static final Move[] MOVE = {
        new Move(M_TWIN, 1.55f, -1, 0.8f, 3f, new float[]{0.15f, 0.45f, 70, 0.7f, 0.9f, 40},
            n(0.55f, 150, 14, 16, 10), n(0.95f, 150, 14, 16, 12)),
        new Move(M_FLURRY, 2.45f, -1, 1.6f, 5f, new float[]{0.1f, 0.3f, 50, 1.55f, 1.8f, 60},
            n(0.45f, 150, 10, 11, 7), n(0.72f, 150, 10, 11, 7), n(0.99f, 150, 10, 11, 7), h(1.85f, 165, 22, 26, 18)),
        new Move(M_RISING, 1.5f, -1, 0.55f, 4f, new float[]{0.55f, 0.8f, 45, 0, 0, 0},
            h(0.82f, 165, 24, 26, 20)),
        new Move(M_THRUST, 1.6f, 0.25f, 0.6f, 5f, new float[]{0.66f, 0.9f, 210, 0, 0, 0},
            new Strike(0.92f, THRUST, 150, 26, 0, 22, true)),
        new Move(M_SWEEP, 1.5f, 0.25f, 0.6f, 5f, new float[]{0.6f, 0.85f, 90, 0, 0, 0},
            new Strike(0.88f, SWEEP, 195, 22, 0, 0, false)),
        new Move(M_DASH, 1.3f, -1, 0.45f, 4f, new float[]{0.05f, 0.5f, 420, 0, 0, 0},
            n(0.6f, 150, 16, 18, 12)),
        new Move(M_COUNTER, 0.85f, -1, 0.2f, 0f, new float[]{0.1f, 0.28f, 30, 0, 0, 0},
            n(0.34f, 150, 14, 16, 12)),
        new Move(M_OVERHEAD, 2.0f, -1, 1.0f, 5f, new float[]{1.05f, 1.22f, 60, 0, 0, 0},
            h(1.25f, 165, 26, 30, 22)),
        new Move(M_BACKSTEP, 0.7f, -1, 0.7f, 4f, new float[]{0.05f, 0.45f, -200, 0, 0, 0}),
        new Move(M_GALE, 2.3f, -1, 1.15f, 5f, new float[]{0.1f, 0.3f, 60, 1.0f, 1.18f, 70},
            n(0.38f, 150, 10, 11, 7), n(0.58f, 150, 10, 11, 7), n(0.78f, 150, 10, 11, 7), n(1.2f, 155, 12, 12, 8), h(1.42f, 165, 22, 26, 18)),
        new Move(M_ARC, 1.25f, -1, 0.55f, 4f, new float[]{0, 0, 0, 0, 0, 0},
            new Strike(0.6f, WAVE, 2000, 14, 14, 9, false)),
        new Move(M_MOON, 2.1f, -1, 0.85f, 6f, new float[]{0.45f, 0.95f, 520, 0, 0, 0},
            h(1.15f, 140, 30, 30, 26)),
        new Move(M_FEINT, 1.7f, 0.25f, 0.75f, 7f, new float[]{0.7f, 0.95f, 80, 0, 0, 0},
            new Strike(1.0f, SWEEP, 195, 22, 0, 0, false)),
        new Move(M_GRAB, 1.6f, 0.25f, 0.65f, 6f, new float[]{0.55f, 0.82f, 120, 0, 0, 0},
            new Strike(0.85f, GRAB, 125, 30, 0, 0, false)),
        new Move(M_TWIN3, 1.95f, -1, 1.2f, 4f, new float[]{0.15f, 0.45f, 70, 1.12f, 1.3f, 60},
            n(0.55f, 150, 14, 16, 10), n(0.95f, 150, 14, 16, 12), h(1.35f, 165, 20, 22, 16)),
    };

    // ---------------------------------------------------------------- the fight as a whole

    public float time;
    public boolean over, won;
    public float overT;
    /** A slow-motion moment (finishing strikes), counting down. */
    public float slowmo;
    public float shake;
    /** The screen whitens for a moment (a deflect: small, a finishing strike: big). */
    public float flash;
    /**
     * A hit-stop: for a moment after a blow lands (or a deflect rings out) everything all but stops, so the blow is
     * felt. Real seconds left.
     */
    public float hitStop;

    // Impacts, for the picture: where, which way, what kind, and how long ago (game seconds; -1 = none)
    public static final int IMP_HIT = 0, IMP_PARRY = 1, IMP_PARRY_HEAVY = 2, IMP_GUARD = 3, IMP_HURT = 4, IMP_REN_GUARD = 5,
        IMP_REN_PARRY = 6, IMP_FINISH = 7, IMP_STAMP = 8;
    public static final int IMP_CAP = 6;
    public final float[] impX = new float[IMP_CAP], impY = new float[IMP_CAP], impT = new float[IMP_CAP], impAng = new float[IMP_CAP],
        impDir = new float[IMP_CAP];
    public final int[] impKind = new int[IMP_CAP];
    /** Which impact each slot holds (its number in {@link #impSerial}'s count). */
    public final int[] impId = new int[IMP_CAP];
    /** Counts every impact (so the picture can react once to each). */
    public int impSerial;
    private int impNext;

    // What happened (for the end of the fight, and for the training)
    public int deflects, blocks, hitsTaken, hitsLanded, ripostes, sweepsJumped, grabsDodged, finishers;
    /** Training: -1 for the real fight, else the lesson (see {@link #LESSONS}). */
    public int lesson = -1;
    public int lessonCount;
    public float lessonDoneT = -10;
    public boolean trainingDone;
    public static final int LESSONS = 5;
    public static final int[] LESSON_GOAL = {4, 2, 2, 2, 1};

    // Effects for the screen: sparks and ink (x, y, vx, vy, life, max life, kind)
    public static final int FX_CAP = 400;
    public final float[] fxX = new float[FX_CAP], fxY = new float[FX_CAP], fxVX = new float[FX_CAP], fxVY = new float[FX_CAP],
        fxLife = new float[FX_CAP], fxMax = new float[FX_CAP];
    public final int[] fxKind = new int[FX_CAP];
    public int fxN;
    public static final int FX_SPARK = 0, FX_INK = 1, FX_DUST = 2, FX_WIND = 3, FX_PETAL = 4, FX_EMBER = 5, FX_MOTE = 6;
    /** A ring that spreads from a deflect (x, y, age) or -1 when none. */
    public float ringX, ringY, ringT = -1, ringBig;

    private final Random rnd;
    private final Events ev;

    public Duel(Events ev, long seed) {
        this.ev = ev;
        rnd = new Random(seed);
        p.hp = p.hpMax = P_HP;
        p.postureMax = P_POSTURE;
        p.x = -170;
        p.face = 1;
        b.hpMax = HP1;
        b.hp = b.hpMax;
        b.postureMax = 100;
        b.x = 170;
        b.face = -1;
        b.state = B_INTRO;
        b.stateT = 0;
    }

    /** Training: Ren repeats one technique until you've answered it a few times; she can't hurt you. */
    public void startLesson(int l) {
        lesson = l;
        lessonCount = 0;
        lessonDoneT = -10;
        p.hp = P_HP;
        p.posture = 0;
        p.state = P_IDLE;
        b.hp = b.hpMax;
        b.posture = l == 4 ? 72 : 0;
        b.state = B_IDLE;
        idleFor = 1.2f;
        move = -1;
        waveOn = false;
        if (Math.abs(b.x - p.x) < 260) b.x = Math.min(RIGHT - WALL, p.x + 340);
    }

    // ---------------------------------------------------------------- input

    public void pressAttack() { bufAttack = time; }
    public void pressGuard() { bufGuard = time; }
    public void pressDodge() { bufDodge = time; }
    public void pressJump() { bufJump = time; }
    public void pressHeal() { bufHeal = time; }

    private boolean take(float t) { return time - t <= BUFFER; }

    // ---------------------------------------------------------------- moving on

    public void update(float dt) {
        if (dt <= 0) return;
        if (dt > 0.05f) dt = 0.05f;
        if (hitStop > 0) { hitStop -= dt; dt *= 0.04f; }
        if (slowmo > 0) { slowmo -= dt; dt *= 0.3f; }
        // (Falling: the world slows right down while you choose)
        if (p.state == P_FALLING) dt *= 0.35f;
        time += dt;
        shake = Math.max(0, shake - dt * 2.5f);
        flash = Math.max(0, flash - dt * 3f);
        if (p.hurt > 0) p.hurt -= dt;
        if (b.hurt > 0) b.hurt -= dt;
        for (int i = 0; i < cool.length; i++) if (cool[i] > 0) cool[i] -= dt;

        updatePlayer(dt);
        updateBoss(dt);
        updateWave(dt);
        separate();
        recoverPosture(dt);
        updateFx(dt);
        if (ringT >= 0) { ringT += dt; if (ringT > 0.5f) ringT = -1; }
        for (int i = 0; i < IMP_CAP; i++) if (impT[i] >= 0) { impT[i] += dt; if (impT[i] > 0.6f) impT[i] = -1; }

        if (lesson >= 0) {
            if (lessonCount >= LESSON_GOAL[lesson] && lessonDoneT < 0) lessonDoneT = time;
        }
        if ((p.state == P_DEAD || b.state == B_DEAD) && !over) {
            overT += dt;
            if (overT > (won ? 3.2f : 2.6f)) over = true;
        }
    }

    // ---------------------------------------------------------------- the Wanderer

    private void setP(int s) { p.state = s; p.stateT = 0; }

    private void impact(int kind, float x, float y, float ang, float dir, float stop) {
        int i = impNext;
        impNext = (impNext + 1) % IMP_CAP;
        impX[i] = x; impY[i] = y; impAng[i] = ang; impDir[i] = dir; impKind[i] = kind; impT[i] = 0;
        impSerial++;
        impId[i] = impSerial;
        hitStop = Math.max(hitStop, stop);
    }

    // The Wanderer's three cuts: when each lands, when it's over, and how far the body carries forward with it
    public static final float[] ATK_IMPACT = {0.25f, 0.25f, 0.34f}, ATK_END = {0.6f, 0.6f, 0.8f}, ATK_STEP = {22, 22, 30};
    /** The angle each cut travels at as it lands (for the streak it leaves): down, up, down hard. */
    private static final float[] ATK_ANGLE = {-38, 34, -62};
    public static final float DODGE_TIME = 0.42f, HIT_TIME = 0.45f, HEAL_AT = 0.6f, HEAL_TIME = 1.1f, COUNTER_TIME = 0.6f;

    private boolean playerCanAct() {
        int s = p.state;
        return s == P_IDLE || s == P_GUARD;
    }

    private void updatePlayer(float dt) {
        Fighter f = p;
        f.stateT += dt;
        float toBoss = Math.signum(b.x - f.x);
        if (toBoss == 0) toBoss = 1;
        boolean frozen = f.state == P_FINISH || f.state == P_DEAD || f.state == P_THROWN || f.state == P_WIN || f.state == P_FALLING
            || f.state == P_REVIVE || b.state == B_PHASE && b.stateT < 0.6f;

        // Always facing her (except when thrown or finishing)
        if (!frozen && f.state != P_DODGE) f.face = toBoss;

        // Her posture broken: an attack is the finishing strike
        if (b.state == B_BROKEN && take(bufAttack) && Math.abs(b.x - f.x) < 250 && f.y < 30
            && (f.state == P_IDLE || f.state == P_GUARD || f.state == P_STUN || (f.state == P_ATTACK && f.stateT > 0.2f))) {
            bufAttack = -10;
            setP(P_FINISH);
            f.face = toBoss;
            slowmo = 0.5f;
            brokenFor = 99;
            b.stateT = 0;
        }

        // Gravity
        if (f.y > 0 || f.vy > 0) {
            f.vy -= 1900 * dt;
            f.y += f.vy * dt;
            if (f.y <= 0) {
                f.y = 0;
                f.vy = 0;
                if (f.state == P_AIR || f.state == P_AIRATK) {
                    setP(P_IDLE);
                    ev.sound(S_STEP, 0.6f, 0.9f);
                    dust(f.x, 4);
                }
            }
        }

        // Knockback and the like (slowing down on the ground)
        if (f.state != P_DODGE && f.state != P_AIR && f.state != P_AIRATK) {
            f.x += f.vx * dt;
            f.vx *= (float) Math.pow(0.0008, dt);
            if (Math.abs(f.vx) < 2) f.vx = 0;
        }

        switch (f.state) {
            case P_IDLE:
            case P_GUARD: {
                // Guard: held, with the moment it went down remembered (for deflects)
                boolean guarding = guardHeld || take(bufGuard);
                if (take(bufGuard)) {
                    noteGuardPress();
                    bufGuard = -10;
                }
                if (f.state == P_IDLE && guarding) setP(P_GUARD);
                else if (f.state == P_GUARD && !guardHeld && f.stateT > 0.12f) setP(P_IDLE);

                if (take(bufAttack)) { bufAttack = -10; startAttack(0); break; }
                if (take(bufDodge)) { bufDodge = -10; startDodge(); break; }
                if (take(bufJump)) { bufJump = -10; startJump(); break; }
                if (take(bufHeal) && f.state == P_IDLE) {
                    bufHeal = -10;
                    if (heals > 0 && f.hp < f.hpMax) { setP(P_HEAL); healed = false; }
                    break;
                }
                float speed = f.state == P_GUARD ? 115 : 235;
                float want = moveX * speed;
                f.walk = want;
                f.x += want * dt;
                break;
            }
            case P_ATTACK: {
                float impact = ATK_IMPACT[combo], end = ATK_END[combo];
                if (take(bufAttack) && f.stateT > 0.12f) { comboQueued = true; bufAttack = -10; }
                // (The body carries forward with the cut, fastest just as it lands)
                float s0 = impact - 0.16f, s1 = impact + 0.04f;
                if (f.stateT > s0 && f.stateT < s1) {
                    float k = (f.stateT - s0) / (s1 - s0);
                    f.x += f.face * 2 * ATK_STEP[combo] / (s1 - s0) * (1 - Math.abs(2 * k - 1)) * dt;
                }
                if (f.stateT - dt < impact && f.stateT >= impact) playerStrike();
                // Guard or dodge cancel the end of a swing (and the heavy third cut, while it's still winding up)
                if (f.stateT > impact + 0.08f || combo == 2 && f.stateT < 0.18f) {
                    if (take(bufGuard) || guardHeld) {
                        if (take(bufGuard)) { noteGuardPress(); bufGuard = -10; }
                        setP(P_GUARD);
                        break;
                    }
                    if (take(bufDodge)) { bufDodge = -10; startDodge(); break; }
                }
                if (comboQueued && f.stateT >= impact + 0.15f && combo < 2) {
                    comboQueued = false;
                    startAttack(combo + 1);
                    break;
                }
                if (f.stateT >= end) { comboQueued = false; setP(P_IDLE); }
                break;
            }
            case P_STUN: {
                // After a block (or a deflect, which recovers almost at once)
                if (take(bufGuard)) { noteGuardPress(); bufGuard = -10; }
                if (f.stateT > 0.07f && take(bufAttack) && lastWasDeflect) { bufAttack = -10; startAttack(0); break; }
                if (f.stateT >= stunFor) setP(guardHeld ? P_GUARD : P_IDLE);
                break;
            }
            case P_HIT:
                if (f.stateT >= HIT_TIME) setP(P_IDLE);
                break;
            case P_RECOIL:
                // (Short: her answer can always be deflected; a guard pressed now counts when it ends)
                if (f.stateT >= 0.22f) setP(guardHeld ? P_GUARD : P_IDLE);
                break;
            case P_DODGE: {
                float dur = DODGE_TIME;
                float k = f.stateT / dur;
                float speed = 230 / dur * 2 * (1 - k);
                f.x += dodgeDir * speed * dt;
                if (f.stateT >= dur) setP(P_IDLE);
                break;
            }
            case P_AIR: {
                f.x += moveX * 190 * dt;
                if (take(bufAttack)) {
                    bufAttack = -10;
                    downstrike = time - sweepJumpT < 0.8f && Math.abs(b.x - f.x) < 245;
                    setP(P_AIRATK);
                    ev.sound(S_SLASH, 0.7f, downstrike ? 0.8f : 1.1f);
                }
                break;
            }
            case P_AIRATK: {
                if (f.stateT - dt < 0.12f && f.stateT >= 0.12f) airStrike();
                if (f.y <= 0 && f.stateT > 0.2f) setP(P_IDLE);
                break;
            }
            case P_HEAL: {
                if (!healed && f.stateT >= HEAL_AT) {
                    healed = true;
                    heals--;
                    f.hp = Math.min(f.hpMax, f.hp + 45);
                    ev.sound(S_HEAL, 0.7f, 1f);
                    ev.haptic(H_TICK);
                    for (int i = 0; i < 14; i++) addFx(FX_MOTE, f.x + (rnd.nextFloat() - 0.5f) * 50, 20 + rnd.nextFloat() * 110,
                        (rnd.nextFloat() - 0.5f) * 30, 40 + rnd.nextFloat() * 60, 0.7f + rnd.nextFloat() * 0.6f);
                }
                if (f.stateT >= HEAL_TIME) setP(P_IDLE);
                break;
            }
            case P_BROKEN:
                if (f.stateT >= 1.3f) { f.posture = f.postureMax * 0.6f; setP(P_IDLE); }
                break;
            case P_COUNTER:
                if (f.stateT >= COUNTER_TIME) setP(P_IDLE);
                break;
            case P_FALLING:
                // (Waiting for the choice: rise again, or give up)
                break;
            case P_REVIVE: {
                // Rising: health flows back, and nothing can touch you until you're up
                float k = Math.min(1, f.stateT / 0.9f);
                f.hp = Math.max(f.hp, f.hpMax * 0.5f * k);
                if (f.stateT >= REVIVE_TIME) {
                    setP(P_IDLE);
                    if (b.state == B_WATCH) {
                        b.state = B_IDLE;
                        b.stateT = 0;
                        idleFor = 0.8f;
                        if (Math.abs(b.x - f.x) < 300) startMove(M_BACKSTEP);
                    }
                }
                break;
            }
            case P_FINISH:
                finishing(dt);
                break;
            case P_THROWN:
                if (f.stateT < 0.5f) { f.x += -f.face * 260 * dt; }
                if (f.stateT >= 1.5f) {
                    if (f.hp <= 0) die();
                    else setP(P_IDLE);
                }
                break;
            case P_DEAD:
            case P_WIN:
                break;
        }
        f.x = clamp(f.x, LEFT + WALL, RIGHT - WALL);
        if (f.state != P_IDLE && f.state != P_GUARD) f.walk = 0;
    }

    /** Whether the last stun was a deflect (or a block), for the picture. */
    public boolean lastWasDeflect;
    private float stunFor;

    private void noteGuardPress() {
        guardPressT = time;
        // (Recent presses, so tapping guard over and over doesn't deflect everything)
        System.arraycopy(guardPresses, 0, guardPresses, 1, guardPresses.length - 1);
        guardPresses[0] = time;
        guardPressN = Math.min(guardPresses.length, guardPressN + 1);
    }

    /** How long after pressing guard a blow is still deflected (shorter when guard is being tapped over and over). */
    public float deflectWindow() {
        float w = 0.21f;
        int recent = 0;
        for (int i = 0; i < guardPressN; i++) if (time - guardPresses[i] < 1.0f) recent++;
        if (recent >= 6) w *= 0.5f;
        return w;
    }

    private void startAttack(int c) {
        combo = c;
        comboQueued = false;
        setP(P_ATTACK);
        ev.sound(S_SLASH, 0.55f, 1.05f + c * 0.06f);
    }

    private void startDodge() {
        float dir = Math.abs(moveX) > 0.3f ? Math.signum(moveX) : -p.face;
        dodgeDir = dir;
        dodgeStartT = time;
        setP(P_DODGE);
        ev.sound(S_DODGE, 0.6f, 1f);
        dust(p.x, 3);
    }

    private void startJump() {
        setP(P_AIR);
        p.vy = 640;
        p.y = 0.01f;
        ev.sound(S_JUMP, 0.55f, 1f);
        dust(p.x, 4);
    }

    /** Invulnerable for a moment in the middle of a dodge. */
    public boolean dodging() { return p.state == P_DODGE && p.stateT > 0.04f && p.stateT < 0.31f; }

    private void playerStrike() {
        float reach = 174;
        float d = (b.x - p.x) * p.face;
        if (d < -10 || d > reach || b.state == B_DEAD || b.state == B_PHASE || b.state == B_INTRO) {
            return;
        }
        if (b.state == B_BROKEN) return; // (the finishing strike is its own move)
        float dmg = combo == 2 ? HIT3 : HIT, post = combo == 2 ? HIT_POST * 2 : HIT_POST;
        lastPlayerHitT = time;
        if (b.state == B_ATTACK || b.state == B_STAGGER || b.state == B_FLINCH) {
            // She doesn't stop her own attack, but it lands (and a staggered or flinching Ren can't guard)
            landHit(dmg, post, b.state == B_ATTACK);
            return;
        }
        if (b.state == B_GUARD || b.state == B_IDLE) {
            float guardChance = Math.min(0.92f, GUARD0 + GUARD_STEP * guardStreak);
            if (lesson == 4) guardChance *= 0.5f;
            if (rnd.nextFloat() < guardChance) {
                guardStreak++;
                if (guardStreak >= 3 && rnd.nextFloat() < 0.55f && lesson < 0) {
                    // She deflects it and answers at once: the bright ring of a deflect, on her side
                    guardStreak = 0;
                    setP(P_RECOIL);
                    addPosture(p, 12);
                    p.vx = -p.face * 170;
                    // (Where the blades meet: in front of her, toward you; the sparks fly back at you)
                    float cx = b.x + b.face * 38;
                    spark(cx, 112, 1.3f, b.face);
                    impact(IMP_REN_PARRY, cx, 112, 70, b.face, 0.075f);
                    // Her deflect rings out: a hard, bright clash, with the weight of steel under it
                    ev.sound(S_PARRIED, 1f, 0.84f);
                    ev.sound(S_CLANG, 0.45f, 0.86f);
                    ev.haptic(H_DEFLECT);
                    startMove(M_COUNTER);
                } else {
                    // She parries it: a crisp clash of steel and a spray of sparks back at you (a little different
                    // every time, so cut after cut parried doesn't sound the same)
                    b.state = B_GUARD;
                    b.stateT = 0;
                    guardFor = 0.32f;
                    addPosture(b, GUARD_POST);
                    float cx = b.x + b.face * 38;
                    spark(cx, 110, 0.75f, b.face);
                    impact(IMP_REN_GUARD, cx, 110, ATK_ANGLE[combo], p.face, 0.04f);
                    ev.sound(S_PARRIED, 0.85f, 0.93f + rnd.nextFloat() * 0.16f);
                    ev.haptic(H_TICK);
                }
                return;
            }
            landHit(dmg, post, false);
            guardStreak++;
        }
    }

    private void landHit(float dmg, float post, boolean armored) {
        b.hp -= dmg;
        addPosture(b, post);
        b.hurt = 0.15f;
        hitsLanded++;
        boolean air = p.state == P_AIRATK;
        boolean heavy = !air && combo == 2;
        ink(b.x - b.face * 12, 105, heavy ? 14 : 8);
        impact(IMP_HIT, b.x - b.face * 8, air ? 120 : 112, air ? -70 : ATK_ANGLE[combo], p.face, heavy ? 0.085f : 0.055f);
        // (Knocked back a little, unless she's in the middle of her own attack)
        if (!armored) b.vx = p.face * (heavy ? 200 : 120);
        ev.sound(S_HIT, heavy ? 0.9f : 0.75f, (heavy ? 0.85f : 0.95f) + rnd.nextFloat() * 0.1f);
        ev.haptic(H_TICK);
        // (Only the first blow in a while makes her flinch; after that she just takes it, or guards)
        if (!armored && b.state != B_STAGGER && b.state != B_BROKEN && time - lastFlinchT > 1.5f) {
            b.state = B_FLINCH;
            b.stateT = 0;
            lastFlinchT = time;
        }
        if (b.hp <= 0) { b.hp = 0; breakBoss(); }
    }

    private void airStrike() {
        float d = Math.abs(b.x - p.x);
        if (b.state == B_DEAD || b.state == B_PHASE || b.state == B_BROKEN || b.state == B_INTRO) return;
        if (downstrike && d < 245) {
            b.hp -= 5;
            addPosture(b, DOWNSTRIKE);
            hitsLanded++;
            b.state = B_STAGGER;
            b.stateT = 0;
            staggerFor = 0.6f;
            move = -1;
            spark(b.x, 150, 1f, 0);
            impact(IMP_STAMP, b.x, 150, -90, p.face, 0.1f);
            ev.sound(S_HEAVY, 0.9f, 1f);
            ev.haptic(H_DEFLECT);
            shake = Math.max(shake, 0.4f);
            if (b.hp <= 0) { b.hp = 0; breakBoss(); }
        } else if (d < 176) {
            landHit(5, 5, b.state == B_ATTACK);
        }
    }

    private void finishing(float dt) {
        // The finishing strike: a step in, a moment of stillness, then the cut
        if (p.stateT - dt < 0.55f && p.stateT >= 0.55f) {
            ev.sound(S_FINISH, 1f, 1f);
            ev.haptic(H_FINISH);
            flash = 1f;
            shake = 1f;
            ink(b.x, 110, 40);
            impact(IMP_FINISH, b.x - b.face * 4, 118, -58, p.face, 0.16f);
            lives--;
            finishers++;
            if (lesson >= 0 && lesson == 4) lessonCount++;
        }
        if (p.stateT >= 1.4f) {
            if (lesson >= 0) {
                setP(P_IDLE);
                b.hp = b.hpMax;
                b.posture = 72;
                b.state = B_IDLE;
                idleFor = 1.2f;
                lives = 2;
                return;
            }
            if (lives <= 0) {
                setP(P_WIN);
                b.state = B_DEAD;
                b.stateT = 0;
                won = true;
                ev.sound(S_VICTORY, 1f, 1f);
            } else {
                setP(P_IDLE);
                startPhase2();
            }
        }
    }

    private void die() {
        p.hp = 0;
        p.vx = 0;
        b.state = B_WATCH;
        b.stateT = 0;
        move = -1;
        waveOn = false;
        ev.haptic(H_FINISH);
        if (revives > 0 && lesson < 0) {
            // Down on one knee, propped on the sword: rise again, or give up
            setP(P_FALLING);
            ev.sound(S_GONG, 0.8f, 0.7f);
            return;
        }
        setP(P_DEAD);
        ev.sound(S_GONG, 1f, 0.8f);
    }

    /** From the choice after falling: rise again with half your health (once a fight). */
    public void chooseRevive() {
        if (p.state != P_FALLING || revives <= 0) return;
        revives--;
        setP(P_REVIVE);
        p.posture = 0;
        p.hurt = 0;
        bufAttack = bufGuard = bufDodge = bufJump = bufHeal = -10;
        ev.sound(S_GONG, 1f, 1.25f);
        ev.sound(S_WIND, 0.9f, 1.1f);
        ev.haptic(H_BREAK);
        flash = Math.max(flash, 0.6f);
        ringX = p.x; ringY = 80; ringT = 0; ringBig = 1;
        for (int i = 0; i < 40; i++) {
            double a = rnd.nextDouble() * Math.PI * 2;
            float r = 60 + rnd.nextFloat() * 160;
            addFx(FX_PETAL, p.x + (float) Math.cos(a) * r, 70 + (float) Math.sin(a) * r * 0.6f,
                -(float) Math.cos(a) * r * 1.6f, -(float) Math.sin(a) * r * 0.9f, 0.6f + rnd.nextFloat() * 0.5f);
        }
    }

    /** From the choice after falling: give up the fight. */
    public void chooseGiveUp() {
        if (p.state != P_FALLING) return;
        gaveUp = true;
        setP(P_DEAD);
        ev.sound(S_GONG, 1f, 0.8f);
    }

    // ---------------------------------------------------------------- Ren

    private void updateBoss(float dt) {
        Fighter f = b;
        f.stateT += dt;
        float toP = Math.signum(p.x - f.x);
        if (toP == 0) toP = 1;
        f.walk = 0;
        if (f.y > 0 && move != M_MOON) { f.vy -= 1900 * dt; f.y = Math.max(0, f.y + f.vy * dt); if (f.y == 0) f.vy = 0; }
        if (f.state != B_ATTACK) { f.x += f.vx * dt; f.vx *= (float) Math.pow(0.001, dt); }

        switch (f.state) {
            case B_INTRO:
                f.face = toP;
                if (f.stateT > 1.6f) { f.state = B_IDLE; f.stateT = 0; idleFor = 0.6f; }
                break;
            case B_IDLE: {
                f.face = toP;
                if (p.state == P_DEAD || p.state == P_FINISH || p.state == P_FALLING || p.state == P_REVIVE) break;
                float d = Math.abs(p.x - f.x);
                // Keep a striking distance while she waits
                float want = 195;
                // (Far behind, she runs to close the distance: you can't leave her behind on the long pass)
                float walk = d > 620 ? 300 : phase == 2 ? 175 : 150;
                if (d > want + 40) { f.x += toP * walk * dt; f.walk = toP * walk; }
                else if (d < want - 50 && f.x - toP * 40 > LEFT + WALL && f.x - toP * 40 < RIGHT - WALL) { f.x -= toP * walk * 0.6f * dt; f.walk = -toP * walk * 0.6f; }
                idleFor -= dt;
                // Punish a heal in reach
                if (p.state == P_HEAL && p.stateT < 0.3f && d < 465 && lesson < 0 && idleFor > 0.1f) idleFor = 0.1f;
                if (idleFor <= 0) chooseMove(d);
                break;
            }
            case B_ATTACK:
                attackStep(dt);
                break;
            case B_GUARD:
                f.face = toP;
                if (f.stateT >= guardFor) { f.state = B_IDLE; f.stateT = 0; idleFor = Math.min(idleFor, 0.25f); }
                break;
            case B_FLINCH:
                if (f.stateT >= 0.28f) {
                    f.state = B_IDLE;
                    f.stateT = 0;
                    // A flinch often turns into a quick answer
                    idleFor = rnd.nextFloat() < 0.5f && lesson < 0 ? 0.05f : 0.35f;
                }
                break;
            case B_STAGGER:
                if (f.stateT >= staggerFor) { f.state = B_IDLE; f.stateT = 0; idleFor = 0.25f; }
                break;
            case B_BROKEN:
                if (f.stateT >= brokenFor) {
                    // Not finished in time: she recovers (and her posture with her, partly)
                    f.state = B_IDLE;
                    f.stateT = 0;
                    f.posture = f.postureMax * 0.5f;
                    if (f.hp <= 0) f.hp = f.hpMax * 0.15f;
                    idleFor = 0.2f;
                }
                break;
            case B_PHASE:
                if (f.stateT > 1.2f && f.stateT - dt <= 1.2f) {
                    ev.sound(S_WIND, 1f, 1f);
                    ev.sound(S_GONG, 0.8f, 1.2f);
                    shake = 0.8f;
                    for (int i = 0; i < 40; i++) addFx(FX_WIND, f.x + (rnd.nextFloat() - 0.5f) * 300, 20 + rnd.nextFloat() * 200,
                        (rnd.nextFloat() - 0.5f) * 600, 40 + rnd.nextFloat() * 120, 0.6f + rnd.nextFloat() * 0.5f);
                }
                if (f.stateT >= 2.8f) { f.state = B_IDLE; f.stateT = 0; idleFor = 0.5f; }
                break;
            case B_DEAD:
            case B_WATCH:
                break;
        }
        f.x = clamp(f.x, LEFT + WALL, RIGHT - WALL);
    }

    private void chooseMove(float d) {
        if (lesson >= 0) {
            int[] byLesson = {M_TWIN, M_SWEEP, M_THRUST, M_GRAB, M_FLURRY};
            if (lessonDoneT >= 0) { idleFor = 1f; return; }
            if (d > 275 && lesson != 2) { idleFor = 0.1f; return; } // (walks in first)
            startMove(byLesson[lesson]);
            return;
        }
        // Weighted choice by distance; moves cool down after use, and she never repeats one straight away
        float[] w = new float[MOVES];
        boolean p2 = phase == 2;
        if (d <= 235) {
            w[p2 ? M_TWIN3 : M_TWIN] = 3; w[M_FLURRY] = 2.5f; w[M_RISING] = 2; w[M_OVERHEAD] = 1.6f; w[M_SWEEP] = 1.8f;
            w[M_THRUST] = 1.2f; w[M_BACKSTEP] = d < 120 ? 1.2f : 0.4f;
            if (p2) { w[M_GALE] = 3; w[M_FEINT] = 1.5f; w[M_GRAB] = 1.6f; }
        } else if (d <= 375) {
            w[M_THRUST] = 3; w[M_DASH] = 2.5f; w[M_SWEEP] = 1.2f;
            if (p2) { w[M_ARC] = 2; w[M_MOON] = 2; w[M_FEINT] = 1.5f; w[M_GRAB] = 0.8f; }
        } else {
            w[M_DASH] = 3; w[M_THRUST] = d < 465 ? 1.2f : 0;
            if (p2) { w[M_ARC] = 3; w[M_MOON] = 2.5f; }
            else { idleFor = 0.15f; if (rnd.nextFloat() < 0.6f) return; } // (mostly walks in)
        }
        // A player who only guards gets swept or grabbed
        if (p.state == P_GUARD && p.stateT > 2.5f) { w[M_SWEEP] *= 2.5f; w[M_GRAB] *= 2.5f; w[M_THRUST] *= 2f; }
        // A healing player gets rushed
        if (p.state == P_HEAL) { w[M_DASH] += 4; w[M_THRUST] += 3; }
        float total = 0;
        for (int i = 0; i < MOVES; i++) {
            if (i == lastMove) w[i] = 0;
            if (cool[i] > 0) w[i] *= 0.25f;
            total += w[i];
        }
        if (total <= 0) { idleFor = 0.2f; return; }
        float r = rnd.nextFloat() * total;
        for (int i = 0; i < MOVES; i++) {
            r -= w[i];
            if (r <= 0 && w[i] > 0) { startMove(i); return; }
        }
    }

    private void startMove(int m) {
        move = m;
        moveSerial++;
        moveT = 0;
        strikeIdx = 0;
        lastMove = m;
        cool[m] = MOVE[m].cooldown;
        lungeLeft1 = Math.abs(MOVE[m].lunge[2]);
        lungeLeft2 = Math.abs(MOVE[m].lunge[5]);
        b.state = B_ATTACK;
        b.stateT = 0;
        b.face = Math.signum(p.x - b.x) == 0 ? b.face : Math.signum(p.x - b.x);
        glintT = -10;
        // The glint before a heavy blow
        for (Strike s : MOVE[m].strikes) if (s.kind == HEAVY) { glintT = s.t - 0.28f; break; }
    }

    private void attackStep(float dt) {
        Move m = MOVE[move];
        float t0 = moveT;
        moveT += dt * moveSpeed;
        float t1 = moveT;
        // Facing and following the player until the blade is committed
        if (t1 < m.track) b.face = Math.signum(p.x - b.x) == 0 ? b.face : Math.signum(p.x - b.x);
        // Lunges
        lungeLeft1 = lunge(m.lunge[0], m.lunge[1], m.lunge[2], lungeLeft1, t0, t1);
        lungeLeft2 = lunge(m.lunge[3], m.lunge[4], m.lunge[5], lungeLeft2, t0, t1);
        // The leap (Falling Moon)
        if (move == M_MOON) {
            if (t1 >= 0.45f && t1 < 1.15f) {
                float k = (t1 - 0.45f) / 0.7f;
                b.y = (float) (4 * 170 * k * (1 - k));
            } else b.y = 0;
            if (t0 < 1.15f && t1 >= 1.15f) { dust(b.x, 10); shake = Math.max(shake, 0.5f); }
        }
        // The danger warning
        if (m.danger >= 0 && t0 < m.danger && t1 >= m.danger) {
            dangerT = time;
            dangerKind = m.strikes[0].kind;
            // (Each kind its own pitch, so the ear can tell them apart too: a sweep low, a thrust high)
            int k = m.strikes[0].kind;
            ev.sound(S_DANGER, 0.9f, k == SWEEP ? 0.8f : k == THRUST ? 1.2f : 1f);
            ev.haptic(H_DANGER);
        }
        // Strikes
        while (strikeIdx < m.strikes.length && t1 >= m.strikes[strikeIdx].t) {
            Strike s = m.strikes[strikeIdx++];
            resolve(s);
            if (b.state != B_ATTACK) return; // (staggered by a deflect or a counter)
        }
        if (t1 >= m.dur) {
            b.state = B_IDLE;
            b.stateT = 0;
            move = -1;
            idleFor = phase == 2 ? 0.2f + rnd.nextFloat() * 0.35f : 0.35f + rnd.nextFloat() * 0.5f;
            if (lesson >= 0) idleFor = 1.1f;
        }
    }

    /** Moves Ren toward (or away from) the player over [from..to], up to [dist], never closer than MIN_GAP. */
    private float lunge(float from, float to, float dist, float left, float t0, float t1) {
        if (dist == 0 || left <= 0 || t1 <= from || t0 >= to) return left;
        float a = Math.max(t0, from), c = Math.min(t1, to);
        float step = Math.abs(dist) * (c - a) / (to - from);
        step = Math.min(step, left);
        float dir = Math.signum(dist) * b.face;
        if (dist > 0) {
            float gap = Math.abs(p.x - b.x) - (move == M_MOON || move == M_GRAB ? MIN_GAP : LUNGE_STOP);
            step = Math.min(step, Math.max(0, gap));
        }
        b.x = clamp(b.x + dir * step, LEFT + WALL, RIGHT - WALL);
        if (step > 4 && rnd.nextFloat() < 0.3f) dust(b.x, 1);
        return left - step;
    }

    private void resolve(Strike s) {
        if (s.kind == WAVE) {
            waveOn = true;
            waveGone = 0;
            waveX = b.x + b.face * 50;
            waveDir = b.face;
            waveDmg = s.dmg; wavePost = s.post; waveDp = s.dpost;
            ev.sound(S_WIND, 0.8f, 1.3f);
            return;
        }
        ev.sound(s.kind == HEAVY ? S_HEAVY : S_SLASH, s.kind == HEAVY ? 0.9f : 0.75f, s.kind == HEAVY ? 0.85f : 0.95f + rnd.nextFloat() * 0.1f);
        if (p.state == P_DEAD || p.state == P_FINISH || p.state == P_THROWN || p.state == P_FALLING || p.state == P_REVIVE) return;
        float d = (p.x - b.x) * b.face;
        if (d < -30 || d > s.range + REACH) {
            // (Missed; a grab dodged clean out of her reach still counts as dodged)
            if (s.kind == GRAB && time - dodgeStartT < 0.6f) { grabsDodged++; if (lesson == 3) lessonCount++; }
            return;
        }
        hitPlayer(s.kind, s.dmg, s.post, s.dpost, s.stagger || strikeIdx == MOVE[move].strikes.length, b.x + b.face * 40);
    }

    /** A blow reaching the player: dodged, jumped, deflected, blocked, countered, or taken. */
    private void hitPlayer(int kind, float dmg, float post, float dpost, boolean staggerOnDeflect, float atX) {
        float lessonMul = 1;
        if (p.state == P_FALLING || p.state == P_REVIVE || p.state == P_DEAD) return;
        // The red-warning blows can't be guarded or deflected: each has its own answer
        if (kind == SWEEP) {
            // A low sweep: only a jump clears it (it goes under a guard, through a deflect, and catches a dodge along the ground)
            if (p.y > 28) { sweepsJumped++; sweepJumpT = time; if (lesson == 1) lessonCount++; return; }
            takeHit(dmg * lessonMul, 0.5f);
            return;
        }
        if (kind == GRAB) {
            if (dodging() || p.y > 40) { grabsDodged++; if (lesson == 3) lessonCount++; return; }
            // Thrown
            setP(P_THROWN);
            p.vy = 0;
            p.hurt = 0.3f;
            hitsTaken++;
            if (lesson < 0) p.hp -= dmg * DMG_K;
            addPosture(p, 20);
            ink(p.x, 100, 14);
            ev.sound(S_HURT, 1f, 0.85f);
            ev.haptic(H_HIT);
            shake = Math.max(shake, 0.7f);
            return;
        }
        if (kind == THRUST) {
            // Stepping into it (a dodge toward her, just before it lands) treads the blade down
            if ((p.state == P_DODGE || p.state == P_COUNTER || p.state == P_IDLE) && dodgeDir == Math.signum(b.x - p.x) && time - dodgeStartT < 0.5f) {
                setP(P_COUNTER);
                ripostes++;
                if (lesson == 2) lessonCount++;
                addPosture(b, RIPOSTE);
                b.hp -= 4;
                b.state = B_STAGGER;
                b.stateT = 0;
                staggerFor = 1.0f;
                move = -1;
                spark(b.x + b.face * 50, 60, 1.4f, 0);
                dust(p.x + p.face * 30, 8);
                impact(IMP_STAMP, b.x + b.face * 50, 40, -90, p.face, 0.1f);
                ev.sound(S_HEAVY, 1f, 1.1f);
                ev.sound(S_CLANG, 0.8f, 0.8f);
                ev.haptic(H_DEFLECT);
                shake = Math.max(shake, 0.5f);
                if (b.hp <= 0) { b.hp = 0; breakBoss(); }
                return;
            }
            // Only stepping into it answers a thrust: it goes straight through a guard or a deflect, and a dodge's
            // moment of safety doesn't slip it (only being out of its reach does)
            takeHit(dmg, 0.35f);
            return;
        }
        if (dodging()) return;
        if (kind == WAVE && p.y > 70) return;

        boolean facing = Math.signum(b.x - p.x) == p.face || Math.abs(b.x - p.x) < 1;
        boolean canGuard = facing && (p.state == P_GUARD || p.state == P_STUN || p.state == P_IDLE);
        boolean holding = p.state == P_GUARD || (p.state == P_STUN && guardHeld);
        if (canGuard && time - guardPressT <= deflectWindow()) {
            // Deflected
            deflects++;
            if (lesson == 0) lessonCount++;
            addPosture(b, dpost * DEFLECT_K);
            addPosture(p, post * 0.2f);
            p.vx = -p.face * 70;
            stun(0.14f, true);
            boolean big = kind == HEAVY;
            float cx = p.x + p.face * 40;
            spark(cx, 114, big ? 2.2f : 1.6f, p.face);
            ringX = cx; ringY = 114; ringT = 0; ringBig = big ? 1 : 0;
            impact(big ? IMP_PARRY_HEAVY : IMP_PARRY, cx, 114, 62, p.face, big ? 0.11f : 0.075f);
            flash = Math.max(flash, big ? 0.45f : 0.3f);
            ev.sound(S_CLANG, big ? 1f : 0.9f, big ? 0.88f : 1f + rnd.nextFloat() * 0.08f);
            ev.haptic(H_DEFLECT);
            shake = Math.max(shake, big ? 0.45f : 0.22f);
            if (b.state == B_ATTACK && staggerOnDeflect && b.state != B_BROKEN && lesson != 0) {
                b.state = B_STAGGER;
                b.stateT = 0;
                staggerFor = kind == HEAVY ? 0.75f : 0.5f;
                move = -1;
            }
            return;
        }
        if (canGuard && holding && kind != THRUST) {
            // Blocked
            blocks++;
            addPosture(p, post);
            p.vx = -p.face * 190;
            float cx = p.x + p.face * 36;
            ember(cx, 108, kind == HEAVY ? 1.2f : 0.8f, p.face);
            dust(p.x - p.face * 10, kind == HEAVY ? 6 : 4);
            impact(IMP_GUARD, cx, 108, 95, p.face, 0.04f);
            ev.sound(S_BLOCK, kind == HEAVY ? 1f : 0.85f, kind == HEAVY ? 0.88f : 1f);
            ev.haptic(H_BLOCK);
            shake = Math.max(shake, kind == HEAVY ? 0.3f : 0.15f);
            if (p.posture >= p.postureMax) {
                setP(P_BROKEN);
                if (lesson < 0) p.hp -= dmg * 0.3f;
                ev.sound(S_BREAK, 1f, 1.2f);
                ev.haptic(H_BREAK);
                shake = Math.max(shake, 0.6f);
                if (p.hp <= 0) die();
            } else stun(0.2f, false);
            return;
        }
        takeHit(dmg, 0.35f);
    }

    private void stun(float t, boolean deflect) {
        setP(P_STUN);
        stunFor = t;
        lastWasDeflect = deflect;
    }

    private void takeHit(float dmg, float postK) {
        hitsTaken++;
        p.hurt = 0.3f;
        if (lesson < 0) p.hp -= dmg * DMG_K;
        addPosture(p, dmg * postK);
        p.vx = -p.face * 220;
        ink(p.x + p.face * 10, 100, 10);
        impact(IMP_HURT, p.x + p.face * 6, 108, -40, -p.face, 0.08f);
        ev.sound(S_HURT, 0.9f, 1f);
        ev.haptic(H_HIT);
        shake = Math.max(shake, 0.45f);
        if (p.hp <= 0) { die(); return; }
        if (p.y > 0) { p.vy = Math.min(p.vy, 0); }
        setP(P_HIT);
    }

    private void updateWave(float dt) {
        if (!waveOn) return;
        float speed = 560 * moveSpeed;
        float before = waveX;
        waveX += waveDir * speed * dt;
        if (rnd.nextFloat() < 0.6f) addFx(FX_WIND, waveX, 40 + rnd.nextFloat() * 120, -waveDir * 80, 20, 0.35f);
        if ((before - p.x) * (waveX - p.x) <= 0 && p.state != P_DEAD && p.state != P_FINISH && p.state != P_FALLING && p.state != P_REVIVE) {
            waveOn = false;
            hitPlayer(WAVE, waveDmg, wavePost, waveDp, false, waveX);
            return;
        }
        waveGone += speed * dt;
        if (waveX < LEFT || waveX > RIGHT || waveGone > 2600) waveOn = false;
    }

    private void breakBoss() {
        if (b.state == B_BROKEN || b.state == B_DEAD || b.state == B_PHASE) return;
        b.state = B_BROKEN;
        b.stateT = 0;
        b.posture = b.postureMax;
        brokenFor = 3.0f;
        move = -1;
        waveOn = false;
        ev.sound(S_BREAK, 1f, 1f);
        ev.haptic(H_BREAK);
        shake = Math.max(shake, 0.6f);
        spark(b.x, 120, 1.6f, 0);
        hitStop = Math.max(hitStop, 0.12f);
    }

    private void startPhase2() {
        phase = 2;
        moveSpeed = 1.04f;
        b.hpMax = HP2;
        b.hp = b.hpMax;
        b.posture = 0;
        b.state = B_PHASE;
        b.stateT = 0;
        move = -1;
        guardStreak = 0;
        lastMove = -1;
        for (int i = 0; i < cool.length; i++) cool[i] = 0;
    }

    private void addPosture(Fighter f, float v) {
        if (v <= 0) return;
        f.posture = Math.min(f.postureMax, f.posture + v);
        f.postureT = time;
        if (f == b && f.posture >= f.postureMax) breakBoss();
        else if (f == p && f.posture >= f.postureMax && p.state != P_BROKEN && p.state != P_DEAD) {
            setP(P_BROKEN);
            ev.sound(S_BREAK, 1f, 1.2f);
            ev.haptic(H_BREAK);
        }
    }

    private void recoverPosture(float dt) {
        if (time - p.postureT > 0.9f && p.state != P_BROKEN) {
            float r = 12 * (p.state == P_GUARD ? 1.7f : 1f);
            p.posture = Math.max(0, p.posture - r * dt);
        }
        if (time - b.postureT > REGEN_DELAY && b.state != B_BROKEN && b.state != B_PHASE && lesson != 4) {
            float r = REGEN * (0.3f + 0.7f * Math.max(0, b.hp) / b.hpMax) * (phase == 2 ? 1.15f : 1f);
            b.posture = Math.max(0, b.posture - r * dt);
        }
        if (time - lastPlayerHitT > 1.3f) guardStreak = 0;
    }

    private void separate() {
        float d = b.x - p.x;
        if (Math.abs(d) < MIN_GAP && b.y < 60) {
            float push = (MIN_GAP - Math.abs(d)) * (d >= 0 ? 1 : -1);
            // The player gives way, unless against a wall
            float px = clamp(p.x - push, LEFT + WALL, RIGHT - WALL);
            float moved = px - p.x;
            p.x = px;
            float rest = -push - moved;
            if (Math.abs(rest) > 0.01f) b.x = clamp(b.x - rest, LEFT + WALL, RIGHT - WALL);
        }
    }

    // ---------------------------------------------------------------- effects

    private void addFx(int kind, float x, float y, float vx, float vy, float life) {
        if (fxN >= FX_CAP) return;
        fxX[fxN] = x; fxY[fxN] = y; fxVX[fxN] = vx; fxVY[fxN] = vy; fxLife[fxN] = life; fxMax[fxN] = life; fxKind[fxN] = kind;
        fxN++;
    }

    /** Bright sparks: a burst, thrown mostly toward [dir] (1 right, -1 left, 0 all round). */
    private void spark(float x, float y, float k, float dir) {
        int n = (int) (16 * k);
        for (int i = 0; i < n; i++) {
            double a = rnd.nextDouble() * Math.PI * 2;
            float s = (220 + rnd.nextFloat() * 620) * (0.7f + 0.3f * k);
            float vx = (float) Math.cos(a) * s, vy = (float) Math.sin(a) * s + 140;
            if (dir != 0 && vx * dir < 0 && rnd.nextFloat() < 0.75f) vx = -vx;
            addFx(FX_SPARK, x, y, vx, vy, 0.2f + rnd.nextFloat() * 0.3f);
        }
    }

    /** Dull embers: a few slow, dim sparks that drop (a blow taken on the guard). */
    private void ember(float x, float y, float k, float dir) {
        int n = (int) (11 * k);
        for (int i = 0; i < n; i++) {
            float vx = (60 + rnd.nextFloat() * 160) * (rnd.nextFloat() < 0.7f ? dir : -dir), vy = 40 + rnd.nextFloat() * 160;
            addFx(FX_EMBER, x + (rnd.nextFloat() - 0.5f) * 10, y + (rnd.nextFloat() - 0.5f) * 14, vx, vy, 0.25f + rnd.nextFloat() * 0.25f);
        }
    }

    private void ink(float x, float y, int n) {
        for (int i = 0; i < n; i++) {
            double a = rnd.nextDouble() * Math.PI * 2;
            float s = 60 + rnd.nextFloat() * 260;
            addFx(FX_INK, x, y, (float) Math.cos(a) * s, (float) Math.sin(a) * s + 100, 0.4f + rnd.nextFloat() * 0.5f);
        }
    }

    private void dust(float x, int n) {
        for (int i = 0; i < n; i++)
            addFx(FX_DUST, x + (rnd.nextFloat() - 0.5f) * 40, 4, (rnd.nextFloat() - 0.5f) * 140, 20 + rnd.nextFloat() * 50, 0.4f + rnd.nextFloat() * 0.4f);
    }

    private void updateFx(float dt) {
        for (int i = fxN - 1; i >= 0; i--) {
            fxLife[i] -= dt;
            if (fxLife[i] <= 0) {
                fxN--;
                fxX[i] = fxX[fxN]; fxY[i] = fxY[fxN]; fxVX[i] = fxVX[fxN]; fxVY[i] = fxVY[fxN];
                fxLife[i] = fxLife[fxN]; fxMax[i] = fxMax[fxN]; fxKind[i] = fxKind[fxN];
                continue;
            }
            int k = fxKind[i];
            float g = k == FX_SPARK ? 900 : k == FX_INK ? 700 : k == FX_DUST ? -20 : k == FX_EMBER ? 1100 : k == FX_MOTE ? -30 : 0;
            fxVY[i] -= g * dt;
            float drag = k == FX_DUST ? 0.05f : k == FX_WIND || k == FX_MOTE ? 0.4f : k == FX_PETAL ? 0.15f : 0.6f;
            float m = (float) Math.pow(drag, dt);
            fxVX[i] *= m;
            fxVY[i] *= k == FX_DUST || k == FX_WIND || k == FX_MOTE || k == FX_PETAL ? m : 1;
            fxX[i] += fxVX[i] * dt;
            fxY[i] += fxVY[i] * dt;
            if (fxY[i] < 0 && k != FX_WIND) { fxY[i] = 0; fxVY[i] = 0; fxVX[i] *= 0.5f; }
        }
    }

    /** The time Ren's current move has run (0 when not attacking). */
    public float moveTime() { return move >= 0 ? moveT : 0; }

    private static float clamp(float v, float lo, float hi) { return v < lo ? lo : (v > hi ? hi : v); }
}
