package com.starwake.app;

import java.util.ArrayList;
import java.util.Random;

/**
 * Starwake's game itself, with nothing about the screen or sound in it (so it can be run and checked off the phone):
 * the ship, the waves of enemies and the bosses, every bullet, the pickups, and the score. Space is 400 units wide
 * and [H] tall; y grows downwards. {@link #update(float)} moves everything on by a slice of time.
 */
public final class World {

    // ---------------------------------------------------------------- what happens, for sound and vibration

    public interface Events {
        void sound(int id, float volume, float rate);
        void haptic(int kind);
    }

    public static final int S_SHOT = 0, S_HIT = 1, S_POP = 2, S_BOOM = 3, S_BIGBOOM = 4, S_POWER = 5, S_HURT = 6,
        S_BOMB = 7, S_ALARM = 8, S_SHARD = 9, S_LASER = 10;
    public static final int H_TICK = 0, H_POWER = 1, H_HURT = 2, H_BOMB = 3, H_BOSS = 4, H_BIG = 5;

    // ---------------------------------------------------------------- the kinds of things

    public static final int DRONE = 0, DARTER = 1, GUNNER = 2, SPINNER = 3, SPLITTER = 4, MINI = 5, ROCK = 6, BOSS = 7;
    public static final int P_SHARD = 0, P_WEAPON = 1, P_SHIELD = 2, P_BOMB = 3, P_LASER = 4, P_MAGNET = 5;
    public static final String[] BOSS_NAMES = {"THE WARDEN", "THE HIVE", "THE PRISM"};

    public static final float W = 400f;
    /** How high the ship can fly (clear of the score and boss bar at the top). */
    public static final float TOP = 100f;
    public float H = 720f;

    public static final class Enemy {
        public boolean alive;
        public int type;
        public float x, y, vx, vy, hp, maxHp, r, t, angle, spin, flash, fireT;
        public float p1, p2, p3;
        public int stage, value, shards, seed;
    }

    /** Bullets and other small fast things, kept in plain arrays (nothing is made while playing). */
    public static final class Pool {
        public final int cap;
        public final float[] x, y, vx, vy, r, a, b;
        public final int[] kind;
        public int n;

        Pool(int cap) {
            this.cap = cap;
            x = new float[cap]; y = new float[cap]; vx = new float[cap]; vy = new float[cap];
            r = new float[cap]; a = new float[cap]; b = new float[cap]; kind = new int[cap];
        }

        boolean add(float px, float py, float pvx, float pvy, float pr, float pa, float pb, int k) {
            if (n >= cap) return false;
            x[n] = px; y[n] = py; vx[n] = pvx; vy[n] = pvy; r[n] = pr; a[n] = pa; b[n] = pb; kind[n] = k;
            n++;
            return true;
        }

        /** Takes [i] out (the last one moves into its place, so go through from the end when removing). */
        void remove(int i) {
            n--;
            if (i != n) {
                x[i] = x[n]; y[i] = y[n]; vx[i] = vx[n]; vy[i] = vy[n];
                r[i] = r[n]; a[i] = a[n]; b[i] = b[n]; kind[i] = kind[n];
            }
        }
    }

    /** A boss's laser: a warning line first, then the beam. */
    public static final class Beam {
        public float x, width, warn, live;
        public boolean on;
    }

    private static final class Spawn {
        final float at; final int type; final float x, p1, p2;
        Spawn(float at, int type, float x, float p1, float p2) { this.at = at; this.type = type; this.x = x; this.p1 = p1; this.p2 = p2; }
    }

    // ---------------------------------------------------------------- state

    public final Enemy[] enemies = new Enemy[96];
    /** The player's shots (a: damage). */
    public final Pool shots = new Pool(320);
    /** Enemy bullets (kind: colour 0 magenta, 1 orange). */
    public final Pool bullets = new Pool(700);
    /** Pickups (kind: P_*; a: shard value). */
    public final Pool pickups = new Pool(220);
    /** Sparks (a: life left, b: life; kind: colour). */
    public final Pool sparks = new Pool(900);
    public final Beam[] beams = {new Beam(), new Beam(), new Beam()};

    public float px, py, tx, ty;
    public int hull, maxHull, bombs, weapon = 1;
    public float inv, laserT, magnetT, fireT;
    public boolean dead, over, started;
    public float deadT;

    public long score;
    public int combo, wave, kills, shardsRun, bossesBeaten;
    public float comboT, waveBanner, time, clearT = -1f;
    public Enemy boss;
    public int bossKind = -1;
    public float shake, flash;
    /** Counts down after a hit (for the red edge of the screen). */
    public float hurtT;
    public float bannerT;

    private final ArrayList<Spawn> queue = new ArrayList<>();
    private float waveClock;
    private final Random rnd;
    private final Events ev;

    // Upgrades (from the Hangar)
    private final float fireRate, damage, magnet;

    public World(Events ev, long seed, int fireLvl, int dmgLvl, int hullLvl, int magnetLvl, int bombLvl) {
        this.ev = ev;
        rnd = new Random(seed);
        for (int i = 0; i < enemies.length; i++) enemies[i] = new Enemy();
        fireRate = 7f + 1.3f * fireLvl;
        damage = 1f + 0.28f * dmgLvl;
        maxHull = 3 + hullLvl;
        hull = maxHull;
        magnet = 70f + 32f * magnetLvl;
        bombs = 1 + bombLvl;
    }

    /** The screen's shape: 400 wide, [h] tall. Puts the ship in place the first time. */
    public void resize(float h) {
        H = Math.max(400f, h);
        if (!started) { px = tx = W / 2; py = ty = H * 0.8f; }
        px = clamp(px, 16, W - 16); py = clamp(py, TOP, H - 30);
        tx = clamp(tx, 16, W - 16); ty = clamp(ty, TOP, H - 30);
    }

    public void start() {
        started = true;
        startWave(1);
    }

    /** Where the finger wants the ship (it follows quickly). */
    public void steer(float x, float y) {
        tx = clamp(x, 16, W - 16);
        ty = clamp(y, TOP, H - 30);
    }

    // ---------------------------------------------------------------- moving on

    public void update(float dt) {
        if (dt <= 0) return;
        if (dt > 0.05f) dt = 0.05f;
        time += dt;
        shake = Math.max(0, shake - dt * 2.2f);
        flash = Math.max(0, flash - dt * 2.5f);
        hurtT = Math.max(0, hurtT - dt);
        if (waveBanner > 0) waveBanner -= dt;
        if (bannerT > 0) bannerT -= dt;

        if (!dead) {
            float k = Math.min(1f, dt * 22f);
            px += (tx - px) * k; py += (ty - py) * k;
            if (inv > 0) inv -= dt;
            if (laserT > 0) laserT -= dt;
            if (magnetT > 0) magnetT -= dt;
            fire(dt);
        } else {
            deadT += dt;
            if (deadT > 1.8f) over = true;
        }
        if (comboT > 0) { comboT -= dt; if (comboT <= 0) combo = 0; }

        moveShots(dt);
        if (laserT > 0 && !dead) laser(dt);
        moveEnemies(dt);
        moveBullets(dt);
        moveBeams(dt);
        movePickups(dt);
        moveSparks(dt);
        director(dt);
    }

    private void fire(float dt) {
        if (laserT > 0) { fireT = 0; return; }
        fireT -= dt;
        int guard = 0;
        while (fireT <= 0 && guard++ < 4) {
            fireT += 1f / fireRate;
            float s = -950f, d = damage;
            switch (weapon) {
                case 1: shot(px, py - 18, 0, s, d); break;
                case 2: shot(px - 7, py - 16, 0, s, d); shot(px + 7, py - 16, 0, s, d); break;
                case 3: shot(px, py - 18, 0, s, d); angled(-8, d); angled(8, d); break;
                case 4: shot(px - 7, py - 16, 0, s, d); shot(px + 7, py - 16, 0, s, d); angled(-11, d); angled(11, d); break;
                default:
                    shot(px - 9, py - 16, 0, s, d); shot(px, py - 20, 0, s, d); shot(px + 9, py - 16, 0, s, d);
                    angled(-14, d * 0.9f); angled(14, d * 0.9f); angled(-24, d * 0.8f); angled(24, d * 0.8f);
            }
            ev.sound(S_SHOT, 0.22f, 1f + (rnd.nextFloat() - 0.5f) * 0.08f);
        }
    }

    private void shot(float x, float y, float vx, float vy, float d) { shots.add(x, y, vx, vy, 4f, d, 0, 0); }

    private void angled(float deg, float d) {
        double a = Math.toRadians(deg);
        shots.add(px, py - 14, (float) (Math.sin(a) * 950), (float) (-Math.cos(a) * 950), 4f, d, 0, 0);
    }

    private void moveShots(float dt) {
        for (int i = shots.n - 1; i >= 0; i--) {
            shots.x[i] += shots.vx[i] * dt; shots.y[i] += shots.vy[i] * dt;
            float x = shots.x[i], y = shots.y[i];
            if (y < -30 || x < -30 || x > W + 30) { shots.remove(i); continue; }
            boolean hit = false;
            for (Enemy e : enemies) {
                if (!e.alive) continue;
                float dx = e.x - x, dy = e.y - y, rr = e.r + shots.r[i];
                if (dx * dx + dy * dy < rr * rr) {
                    damageEnemy(e, shots.a[i]);
                    spark(x, y, 0, 3, 1);
                    hit = true;
                    break;
                }
            }
            if (hit) shots.remove(i);
        }
    }

    /** The laser: a beam straight up from the ship, hurting whatever's in it. */
    private void laser(float dt) {
        float dps = 34f * damage;
        boolean any = false;
        for (Enemy e : enemies) {
            if (!e.alive || e.y > py) continue;
            if (Math.abs(e.x - px) < e.r + 9) { damageEnemy(e, dps * dt); any = true; if (rnd.nextFloat() < dt * 30) spark(e.x + (rnd.nextFloat() - 0.5f) * e.r, e.y + e.r * 0.5f, 0, 2, 1); }
        }
        if (any && rnd.nextFloat() < dt * 12) ev.sound(S_HIT, 0.25f, 1.2f);
    }

    private void damageEnemy(Enemy e, float d) {
        if (!e.alive) return;
        if (e.type == BOSS && e.stage == 0) d *= 0.5f; // (still arriving)
        e.hp -= d;
        e.flash = 0.06f;
        if (e.hp <= 0) kill(e);
        else ev.sound(S_HIT, 0.18f, 1f + rnd.nextFloat() * 0.2f);
    }

    // ---------------------------------------------------------------- enemies

    private float hpK() { return 1f + (wave - 1) * 0.14f; }
    private float bulletSpeed() { return Math.min(320f, 150f + wave * 7f); }

    private Enemy newEnemy(int type, float x, float y) {
        for (Enemy e : enemies) {
            if (e.alive) continue;
            e.alive = true; e.type = type; e.x = x; e.y = y; e.vx = 0; e.vy = 0; e.t = 0; e.angle = 0; e.spin = 0;
            e.flash = 0; e.stage = 0; e.p1 = e.p2 = e.p3 = 0; e.seed = rnd.nextInt(1 << 20);
            e.fireT = 1f + rnd.nextFloat() * 2f;
            float k = hpK();
            switch (type) {
                case DRONE: e.r = 13; e.hp = 2f * k; e.value = 50; e.shards = 1; break;
                case DARTER: e.r = 12; e.hp = 3f * k; e.value = 80; e.shards = 1; break;
                case GUNNER: e.r = 18; e.hp = 9f * k; e.value = 150; e.shards = 3; break;
                case SPINNER: e.r = 20; e.hp = 14f * k; e.value = 250; e.shards = 4; break;
                case SPLITTER: e.r = 24; e.hp = 11f * k; e.value = 200; e.shards = 2; break;
                case MINI: e.r = 9; e.hp = 1.2f * k; e.value = 30; e.shards = 1; break;
                case ROCK: e.r = 15 + rnd.nextFloat() * 13; e.hp = (e.r / 4f) * k; e.value = 40; e.shards = 2; e.spin = (rnd.nextFloat() - 0.5f) * 2.5f; break;
                default: e.r = 46; e.hp = 300; e.value = 5000; e.shards = 30;
            }
            e.maxHp = e.hp;
            return e;
        }
        return null;
    }

    private void moveEnemies(float dt) {
        float bs = bulletSpeed();
        for (Enemy e : enemies) {
            if (!e.alive) continue;
            e.t += dt;
            if (e.flash > 0) e.flash -= dt;
            switch (e.type) {
                case DRONE: {
                    e.y += e.vy * dt;
                    e.x = e.p1 + (float) Math.sin(e.t * e.p2) * e.p3;
                    if (wave >= 3) {
                        e.fireT -= dt;
                        if (e.fireT <= 0 && e.y > 20 && e.y < H * 0.6f) { aimed(e.x, e.y + 8, bs * 0.9f, 1, 0, 0); e.fireT = 2.6f + rnd.nextFloat() * 2.2f; }
                    }
                    break;
                }
                case DARTER: {
                    if (e.stage == 0) { e.y += 230 * dt; if (e.y >= e.p1) { e.stage = 1; e.t = 0; } }
                    else if (e.stage == 1) {
                        e.angle = (float) Math.atan2(py - e.y, px - e.x);
                        if (e.t > 0.55f) {
                            e.stage = 2;
                            float sp = 430f + wave * 6f;
                            e.vx = (float) Math.cos(e.angle) * sp; e.vy = (float) Math.sin(e.angle) * sp;
                        }
                    } else { e.x += e.vx * dt; e.y += e.vy * dt; }
                    break;
                }
                case GUNNER: {
                    if (e.stage == 0) { e.y += 150 * dt; if (e.y >= e.p1) { e.stage = 1; e.t = 0; } }
                    else if (e.stage == 1) {
                        e.x = clamp(e.x + (float) Math.sin(e.t * 1.3f + e.seed) * 60 * dt, 24, W - 24);
                        e.fireT -= dt;
                        if (e.fireT <= 0) { aimed(e.x, e.y + 14, bs, 3, 12, 1); e.fireT = Math.max(0.8f, 1.5f - wave * 0.02f); }
                        if (e.t > 8f) e.stage = 2;
                    } else e.y += 140 * dt;
                    break;
                }
                case SPINNER: {
                    e.angle += dt * 1.4f;
                    if (e.stage == 0) { e.y += 120 * dt; if (e.y >= e.p1) { e.stage = 1; e.t = 0; } }
                    else if (e.stage == 1) {
                        e.fireT -= dt;
                        if (e.fireT <= 0) {
                            ring(e.x, e.y, Math.min(18, 10 + wave / 3), bs * 0.8f, e.angle, 0);
                            e.fireT = Math.max(1.0f, 1.7f - wave * 0.02f);
                        }
                        if (e.t > 10f) e.stage = 2;
                    } else e.y += 110 * dt;
                    break;
                }
                case SPLITTER: {
                    e.y += 46 * dt;
                    e.x = e.p1 + (float) Math.sin(e.t * 0.9f) * 40;
                    e.angle += dt * 0.6f;
                    break;
                }
                case MINI: {
                    e.x += e.vx * dt; e.y += e.vy * dt; e.angle += dt * 4;
                    break;
                }
                case ROCK: {
                    e.x += e.vx * dt; e.y += e.vy * dt; e.angle += e.spin * dt;
                    break;
                }
                case BOSS: bossMove(e, dt, bs); break;
            }
            // Gone off the screen
            if (e.type != BOSS && (e.y > H + 60 || e.y < -260 || e.x < -80 || e.x > W + 80)) { e.alive = false; continue; }
            // Flown into
            if (!dead && e.alive) {
                float dx = e.x - px, dy = e.y - py, rr = e.r * 0.8f + 8;
                if (dx * dx + dy * dy < rr * rr) {
                    hurt();
                    if (e.type != BOSS) damageEnemy(e, 6f * hpK());
                }
            }
        }
    }

    private void aimed(float x, float y, float speed, int count, float spreadDeg, int colour) {
        double a = Math.atan2(py - y, px - x);
        for (int i = 0; i < count; i++) {
            double o = count == 1 ? 0 : Math.toRadians(spreadDeg) * (i - (count - 1) / 2.0);
            bullets.add(x, y, (float) (Math.cos(a + o) * speed), (float) (Math.sin(a + o) * speed), 5f, 0, 0, colour);
        }
    }

    private void ring(float x, float y, int count, float speed, float offset, int colour) {
        for (int i = 0; i < count; i++) {
            double a = offset + i * Math.PI * 2 / count;
            bullets.add(x, y, (float) (Math.cos(a) * speed), (float) (Math.sin(a) * speed), 5f, 0, 0, colour);
        }
    }

    private void moveBullets(float dt) {
        for (int i = bullets.n - 1; i >= 0; i--) {
            bullets.x[i] += bullets.vx[i] * dt; bullets.y[i] += bullets.vy[i] * dt;
            bullets.a[i] += dt;
            float x = bullets.x[i], y = bullets.y[i];
            if (y > H + 20 || y < -40 || x < -20 || x > W + 20) { bullets.remove(i); continue; }
            if (!dead && inv <= 0) {
                float dx = x - px, dy = y - py, rr = bullets.r[i] + 5;
                if (dx * dx + dy * dy < rr * rr) { bullets.remove(i); hurt(); }
            }
        }
    }

    private void moveBeams(float dt) {
        for (Beam b : beams) {
            if (!b.on) continue;
            if (b.warn > 0) { b.warn -= dt; if (b.warn <= 0) ev.sound(S_LASER, 0.6f, 1f); continue; }
            b.live -= dt;
            if (b.live <= 0) { b.on = false; continue; }
            if (!dead && inv <= 0 && Math.abs(px - b.x) < b.width / 2 + 4) hurt();
        }
    }

    // ---------------------------------------------------------------- bosses

    private void spawnBoss() {
        int index = wave / 5;
        bossKind = (index - 1) % 3;
        Enemy e = newEnemy(BOSS, W / 2, -70);
        if (e == null) return;
        e.p3 = bossKind;
        e.hp = e.maxHp = 230f * (1f + (index - 1) * 0.55f);
        e.value = 5000 * index;
        e.shards = 25 + 5 * index;
        e.p1 = 150;
        e.fireT = 1.5f;
        boss = e;
        bannerT = 2.6f;
        ev.sound(S_ALARM, 0.8f, 1f);
        ev.haptic(H_BOSS);
    }

    private void bossMove(Enemy e, float dt, float bs) {
        boolean angry = e.hp < e.maxHp * 0.5f;
        int kind = (int) e.p3;
        if (e.stage == 0) {
            e.y += 70 * dt;
            if (e.y >= e.p1) { e.y = e.p1; e.stage = 1; e.t = 0; e.p2 = e.x; }
            return;
        }
        e.angle += dt * (angry ? 1.2f : 0.7f);
        if (kind == 0) {
            // The Warden: side to side; aimed fans, rings, and drones of its own
            e.x = W / 2 + (float) Math.sin(e.t * 0.6f) * 120;
            int phase = ((int) (e.t / 5f)) % 3;
            e.fireT -= dt;
            if (e.fireT <= 0) {
                if (phase == 0) { aimed(e.x, e.y + 30, bs, angry ? 7 : 5, 11, 1); e.fireT = angry ? 0.5f : 0.72f; }
                else if (phase == 1) { ring(e.x, e.y, angry ? 22 : 16, bs * 0.75f, e.angle, 0); e.fireT = angry ? 0.7f : 1.0f; }
                else {
                    for (int s = -1; s <= 1; s += 2) {
                        Enemy d = newEnemy(DRONE, e.x + s * 50, e.y + 20);
                        if (d != null) { d.vy = 110; d.p1 = d.x; d.p2 = 2.2f; d.p3 = 30; }
                    }
                    aimed(e.x, e.y + 30, bs * 1.1f, 1, 0, 1);
                    e.fireT = angry ? 1.6f : 2.3f;
                }
            }
        } else if (kind == 1) {
            // The Hive: a turning spiral, and darters let loose now and then
            e.x = W / 2 + (float) Math.sin(e.t * 0.4f) * 90;
            e.fireT -= dt;
            if (e.fireT <= 0) {
                int arms = angry ? 3 : 2;
                for (int a = 0; a < arms; a++) {
                    double ang = e.p2 + a * Math.PI * 2 / arms;
                    bullets.add(e.x, e.y, (float) (Math.cos(ang) * bs * 0.75f), (float) (Math.sin(ang) * bs * 0.75f), 5f, 0, 0, 0);
                }
                e.p2 += 0.23f;
                e.fireT = angry ? 0.085f : 0.1f;
            }
            e.spin -= dt;
            if (e.spin <= 0) {
                for (int s = -1; s <= 1; s += 2) {
                    Enemy d = newEnemy(DARTER, e.x + s * 40, e.y + 10);
                    if (d != null) d.p1 = e.y + 40 + rnd.nextFloat() * 60;
                }
                e.spin = angry ? 3f : 4.2f;
            }
        } else {
            // The Prism: drifts from place to place; lasers where you are, and rings
            if (e.t > e.spin) {
                e.p2 = 70 + rnd.nextFloat() * (W - 140);
                e.spin = e.t + 3f;
            }
            e.x += (e.p2 - e.x) * Math.min(1f, dt * 1.5f);
            e.fireT -= dt;
            if (e.fireT <= 0) {
                beam(px, angry ? 0.7f : 0.9f);
                if (angry) { beam(clamp(px - 80, 20, W - 20), 0.7f); beam(clamp(px + 80, 20, W - 20), 0.7f); }
                ring(e.x, e.y, 12, bs * 0.7f, e.angle, 1);
                e.fireT = angry ? 2.2f : 3.2f;
            }
        }
    }

    private void beam(float x, float warn) {
        for (Beam b : beams) {
            if (b.on) continue;
            b.on = true; b.x = x; b.width = 34; b.warn = warn; b.live = 0.6f;
            return;
        }
    }

    // ---------------------------------------------------------------- hits, kills, pickups

    private void hurt() {
        if (dead || inv > 0) return;
        hull--;
        inv = 1.6f;
        hurtT = 0.35f;
        weapon = Math.max(1, weapon - 1);
        shake = Math.min(1f, shake + 0.6f);
        flash = Math.max(flash, 0.35f);
        ev.sound(S_HURT, 0.8f, 1f);
        ev.haptic(H_HURT);
        // (A moment's room to breathe: the bullets close by go)
        for (int i = bullets.n - 1; i >= 0; i--) {
            float dx = bullets.x[i] - px, dy = bullets.y[i] - py;
            if (dx * dx + dy * dy < 70 * 70) { spark(bullets.x[i], bullets.y[i], 1, 2, 2); bullets.remove(i); }
        }
        if (hull <= 0) {
            hull = 0;
            dead = true; deadT = 0;
            for (int i = 0; i < 70; i++) spark(px, py, i % 3, 1, 3);
            shake = 1f; flash = 0.8f;
            ev.sound(S_BIGBOOM, 1f, 1f);
            ev.haptic(H_BIG);
        }
    }

    private void kill(Enemy e) {
        e.alive = false;
        kills++;
        combo = Math.min(combo + 1, 99);
        comboT = 1.5f;
        score += (long) e.value * multiplier();
        int n = e.type == BOSS ? 90 : (int) (8 + e.r);
        for (int i = 0; i < n; i++) spark(e.x + (rnd.nextFloat() - 0.5f) * e.r, e.y + (rnd.nextFloat() - 0.5f) * e.r, e.type == ROCK ? 3 : (i % 2 == 0 ? 1 : 2), 1, e.type == BOSS ? 3 : 1.5f);
        for (int i = 0; i < e.shards; i++) pickups.add(e.x + (rnd.nextFloat() - 0.5f) * e.r, e.y + (rnd.nextFloat() - 0.5f) * e.r,
            (rnd.nextFloat() - 0.5f) * 120, -40 - rnd.nextFloat() * 80, 6, 1, 0, P_SHARD);
        if (e.type == SPLITTER) for (int s = -1; s <= 1; s++) {
            Enemy m = newEnemy(MINI, e.x, e.y);
            if (m != null) { m.vx = s * 95; m.vy = 150; }
        }
        if (e.type == BOSS) {
            boss = null; bossKind = -1; bossesBeaten++;
            for (Beam b : beams) b.on = false;
            // Its bullets turn to shards
            for (int i = bullets.n - 1; i >= 0; i--) { spark(bullets.x[i], bullets.y[i], 2, 1, 1); bullets.remove(i); }
            drop(e.x - 30, e.y, P_WEAPON); drop(e.x + 30, e.y, P_SHIELD); drop(e.x, e.y + 20, P_BOMB);
            shake = 1f; flash = 1f;
            ev.sound(S_BIGBOOM, 1f, 0.9f);
            ev.haptic(H_BIG);
        } else {
            ev.sound(e.r > 17 ? S_BOOM : S_POP, e.r > 17 ? 0.6f : 0.45f, 0.9f + rnd.nextFloat() * 0.2f);
            if (e.r > 17) shake = Math.min(1f, shake + 0.15f);
            float chance = e.type == GUNNER || e.type == SPINNER || e.type == SPLITTER ? 0.22f : 0.06f;
            if (rnd.nextFloat() < chance) {
                float r = rnd.nextFloat();
                int k = r < 0.4f ? P_WEAPON : r < 0.58f ? P_SHIELD : r < 0.72f ? P_BOMB : r < 0.88f ? P_LASER : P_MAGNET;
                drop(e.x, e.y, k);
            }
        }
    }

    private void drop(float x, float y, int kind) { pickups.add(x, y, 0, -60, 11, 0, 0, kind); }

    public int multiplier() { return 1 + Math.min(9, combo / 5); }

    private void movePickups(float dt) {
        float reach = magnetT > 0 ? 900f : magnet;
        for (int i = pickups.n - 1; i >= 0; i--) {
            pickups.b[i] += dt;
            float dx = px - pickups.x[i], dy = py - pickups.y[i];
            float dist = (float) Math.sqrt(dx * dx + dy * dy);
            boolean shard = pickups.kind[i] == P_SHARD;
            if (!dead && dist < (shard ? reach : reach * 0.6f) && dist > 1) {
                float pull = 900f * dt;
                pickups.vx[i] += dx / dist * pull; pickups.vy[i] += dy / dist * pull;
                pickups.vx[i] *= 0.92f; pickups.vy[i] *= 0.92f;
            } else {
                pickups.vx[i] *= 0.96f;
                pickups.vy[i] += (shard ? 160f : 90f) * dt;
                if (pickups.vy[i] > (shard ? 150f : 85f)) pickups.vy[i] = shard ? 150f : 85f;
            }
            pickups.x[i] += pickups.vx[i] * dt; pickups.y[i] += pickups.vy[i] * dt;
            if (!dead && dist < 24) { collect(pickups.kind[i], pickups.a[i]); pickups.remove(i); continue; }
            if (pickups.y[i] > H + 30) pickups.remove(i);
        }
    }

    private void collect(int kind, float value) {
        switch (kind) {
            case P_SHARD: shardsRun += Math.max(1, (int) value); ev.sound(S_SHARD, 0.25f, 1f + rnd.nextFloat() * 0.3f); return;
            case P_WEAPON: weapon = Math.min(5, weapon + 1); score += 500; break;
            case P_SHIELD: hull = Math.min(maxHull, hull + 1); break;
            case P_BOMB: bombs = Math.min(5, bombs + 1); break;
            case P_LASER: laserT = 6f; break;
            case P_MAGNET: magnetT = 10f; break;
        }
        ev.sound(S_POWER, 0.7f, 1f);
        ev.haptic(H_POWER);
        for (int i = 0; i < 14; i++) spark(px, py, 0, 1, 1.2f);
    }

    /** The bomb: every enemy bullet gone, every enemy hit hard (a boss a little). */
    public boolean bomb() {
        if (dead || bombs <= 0 || !started) return false;
        bombs--;
        for (int i = bullets.n - 1; i >= 0; i--) { spark(bullets.x[i], bullets.y[i], 2, 1, 1); bullets.remove(i); }
        for (Beam b : beams) b.on = false;
        for (Enemy e : enemies) {
            if (!e.alive) continue;
            damageEnemy(e, e.type == BOSS ? e.maxHp * 0.08f : 30f * hpK());
        }
        inv = Math.max(inv, 1f);
        shake = 1f; flash = 1f;
        ev.sound(S_BOMB, 1f, 1f);
        ev.haptic(H_BOMB);
        return true;
    }

    private void spark(float x, float y, int colour, float speed, float life) {
        float a = rnd.nextFloat() * 6.2832f, s = (40 + rnd.nextFloat() * 200) * speed;
        float l = (0.25f + rnd.nextFloat() * 0.35f) * life;
        sparks.add(x, y, (float) Math.cos(a) * s, (float) Math.sin(a) * s, 1.5f + rnd.nextFloat() * 2.5f, l, l, colour);
    }

    private void moveSparks(float dt) {
        float drag = (float) Math.pow(0.05, dt);
        for (int i = sparks.n - 1; i >= 0; i--) {
            sparks.a[i] -= dt;
            if (sparks.a[i] <= 0) { sparks.remove(i); continue; }
            sparks.vx[i] *= drag; sparks.vy[i] *= drag;
            sparks.x[i] += sparks.vx[i] * dt; sparks.y[i] += sparks.vy[i] * dt;
        }
    }

    // ---------------------------------------------------------------- waves

    private void startWave(int n) {
        wave = n;
        waveBanner = 2.2f;
        waveClock = 0;
        queue.clear();
        clearT = -1f;
        if (n % 5 == 0) { queue.add(new Spawn(1.6f, BOSS, W / 2, 0, 0)); return; }
        float t = 1.4f;
        int budget = 8 + n * 4;
        int guard = 0;
        while (budget > 0 && guard++ < 200) {
            int pick = rnd.nextInt(9);
            int cost;
            switch (pick) {
                case 0: cost = 2; line(t, DRONE, 4 + Math.min(3, n / 3)); break;
                case 1: cost = 3; vee(t); break;
                case 2: cost = 3; stream(t); break;
                case 3: if (n < 2) continue; cost = 3; for (int i = 0; i < 2 + n / 5; i++) queue.add(new Spawn(t + i * 0.35f, DARTER, 50 + rnd.nextFloat() * (W - 100), 120 + rnd.nextFloat() * 120, 0)); break;
                case 4: if (n < 2) continue; cost = 2; for (int i = 0; i < 3; i++) queue.add(new Spawn(t + i * 0.6f, ROCK, 30 + rnd.nextFloat() * (W - 60), 0, 0)); break;
                case 5: if (n < 3) continue; cost = 4; queue.add(new Spawn(t, GUNNER, 60 + rnd.nextFloat() * (W - 120), 90 + rnd.nextFloat() * 110, 0)); break;
                case 6: if (n < 4) continue; cost = 4; queue.add(new Spawn(t, SPLITTER, 70 + rnd.nextFloat() * (W - 140), 0, 0)); break;
                case 7: if (n < 6) continue; cost = 6; queue.add(new Spawn(t, SPINNER, 80 + rnd.nextFloat() * (W - 160), 110 + rnd.nextFloat() * 80, 0)); break;
                default: if (n < 7) continue; cost = 5; for (int i = 0; i < 5; i++) queue.add(new Spawn(t + i * 0.22f, DARTER, 40 + i * (W - 80) / 4f, 90 + (i % 2) * 50, 0));
            }
            budget -= cost;
            t += Math.max(0.9f, 2.2f - n * 0.04f) + rnd.nextFloat() * 0.7f;
        }
        queue.sort((a, b) -> Float.compare(a.at, b.at));
    }

    private void line(float t, int type, int count) {
        for (int i = 0; i < count; i++) {
            float x = W * (i + 1) / (count + 1);
            queue.add(new Spawn(t, type, x, 0.6f + rnd.nextFloat(), 14));
        }
    }

    private void vee(float t) {
        for (int i = 0; i < 7; i++) {
            float x = W / 2 + (i - 3) * 42;
            queue.add(new Spawn(t + Math.abs(i - 3) * 0.18f, DRONE, x, 0, 0));
        }
    }

    private void stream(float t) {
        float side = rnd.nextBoolean() ? 0.3f : 0.7f;
        for (int i = 0; i < 6; i++) queue.add(new Spawn(t + i * 0.3f, DRONE, W * side, 1.8f, 90));
    }

    private void director(float dt) {
        if (!started || dead) return;
        waveClock += dt;
        while (!queue.isEmpty() && queue.get(0).at <= waveClock) {
            Spawn s = queue.remove(0);
            if (s.type == BOSS) { spawnBoss(); continue; }
            Enemy e = newEnemy(s.type, s.x, -30);
            if (e == null) continue;
            switch (s.type) {
                case DRONE: e.vy = 80 + wave * 3 + rnd.nextFloat() * 30; e.p1 = s.x; e.p2 = s.p1; e.p3 = s.p2; break;
                case DARTER: case GUNNER: case SPINNER: e.p1 = s.p1; break;
                case SPLITTER: e.p1 = s.x; break;
                case ROCK: e.vx = (rnd.nextFloat() - 0.5f) * 60; e.vy = 60 + rnd.nextFloat() * 50 + wave * 2; break;
            }
        }
        // The wave is over once everything's been sent and nothing's left (a moment later, the next one)
        if (queue.isEmpty()) {
            boolean left = false;
            for (Enemy e : enemies) if (e.alive && e.type != ROCK) { left = true; break; }
            if (!left) {
                if (clearT < 0) { clearT = 1.3f; score += 100L * wave; }
                clearT -= dt;
                if (clearT <= 0) startWave(wave + 1);
            }
        }
    }

    private static float clamp(float v, float lo, float hi) { return v < lo ? lo : (v > hi ? hi : v); }
}
