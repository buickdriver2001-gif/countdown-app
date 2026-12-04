package com.steelwind.app;

import java.util.Random;

/**
 * Steelwind's sounds, made from scratch: steel on steel, blades through the air, a bell and a gong, lightning and
 * thunder, and two pieces of music (a calm one for the menus, and for the fight a trap beat: hard drums, rolling
 * hi-hats, a distorted 808, koto and shakuhachi). Everything is kept above about 200 Hz, where a phone's speaker
 * plays cleanly (deeper notes only make a small speaker buzz and crackle); the 808 is felt through its overtones.
 */
public final class Synth {
    public static final int RATE = 22050;
    /** The calm piece is 16 seconds, looped. */
    public static final int MUSIC_SAMPLES = RATE * 16;
    /** The fight's piece is 32 seconds, looped: twenty bars at 150 beats a minute, four to build and sixteen after the drop. */
    public static final int BATTLE_SAMPLES = RATE * 32;
    /** Where the beat drops (6.4 s in: bar five), for starting a fight that skips the opening scene straight into it. */
    public static final int BATTLE_DROP = (int) (RATE * 6.4);
    private static final double TAU = Math.PI * 2;

    private Synth() {}

    public static short[] sfx(int id) {
        Random r = new Random(17 + id);
        float[] o;
        switch (id) {
            case Duel.S_SLASH: o = whoosh(r, 0.2, 900, 2600, 0.5); break;
            case Duel.S_HEAVY: o = whoosh(r, 0.32, 600, 1900, 0.7); break;
            case Duel.S_DODGE: o = whoosh(r, 0.22, 500, 1400, 0.45); break;
            case Duel.S_JUMP: o = whoosh(r, 0.2, 700, 1600, 0.4); break;
            case Duel.S_CLANG: {
                // A deflect: bright steel ringing on and on, with a shimmer (two tones beating) and a quick zing
                float[] ring = metal(r, 1.25, new double[]{1960, 1972, 2980, 4110, 5240, 6470, 7720},
                    new double[]{1, 0.55, 0.85, 0.7, 0.5, 0.35, 0.22}, new double[]{3.0, 3.2, 4.0, 5.5, 7, 9, 12}, 0.75);
                float[] zing = new float[(int) (RATE * 0.12)];
                double ph = 0;
                for (int i = 0; i < zing.length; i++) {
                    double t = (double) i / RATE;
                    ph += (5600 - 2200 * t / 0.12) / RATE;
                    zing[i] = (float) (Math.sin(TAU * ph) * Math.exp(-t * 28) * 0.35);
                }
                o = mix(ring, zing, 1f);
                // (Squeezed a little, so the ring carries as loud as the strike)
                for (int i = 0; i < o.length; i++) o[i] = (float) Math.tanh(o[i] * 2.2);
                break;
            }
            case Duel.S_BLOCK: {
                // A guard: a dull, heavy knock that dies at once (no ring)
                float[] knock = metal(r, 0.3, new double[]{410, 645, 985, 1420}, new double[]{1, 0.7, 0.45, 0.25},
                    new double[]{30, 38, 48, 62}, 0);
                float[] thump = noise(r, 0.09, 0.09);
                lowPass(thump, 900);
                lowPass(thump, 900);
                float[] clack = noise(r, 0.02, 0.02);
                bandPass(clack, 1500);
                o = mix(mix(knock, thump, 2.6f), clack, 1.4f);
                break;
            }
            case Duel.S_PARRIED: {
                // Ren parrying your blade: a crisp, bright "ting" of steel on steel, a short ring, and the scrape of
                // your edge glancing off hers
                float[] ring = metal(r, 0.55, new double[]{2350, 2365, 3380, 4520, 5810, 7060},
                    new double[]{1, 0.45, 0.8, 0.6, 0.4, 0.25}, new double[]{6.5, 7, 9, 12, 15, 19}, 1.0);
                float[] scrape = new float[(int) (RATE * 0.09)];
                double lp = 0, bp = 0;
                for (int i = 0; i < scrape.length; i++) {
                    double t = (double) i / RATE, f = 3400 - 1500 * t / 0.09, k = 1 - Math.exp(-TAU * f / RATE);
                    double n = (r.nextFloat() - 0.5) * 2;
                    lp += k * (n - lp);
                    bp += k * (lp - bp);
                    scrape[i] = (float) ((lp - bp) * Math.sin(Math.PI * t / 0.09) * 0.9);
                }
                float[] o2 = new float[ring.length];
                int delay = (int) (RATE * 0.006);
                for (int i = 0; i < scrape.length && i + delay < o2.length; i++) o2[i + delay] = scrape[i];
                o = mix(ring, o2, 1f);
                for (int i = 0; i < o.length; i++) o[i] = (float) Math.tanh(o[i] * 2.0);
                break;
            }
            case Duel.S_HIT: o = thud(r, 0.26, 260, 1500); break;
            case Duel.S_HURT: o = thud(r, 0.36, 230, 1100); break;
            case Duel.S_STEP: {
                o = noise(r, 0.08, 0.05);
                bandPass(o, 900);
                break;
            }
            case Duel.S_DANGER: {
                o = new float[(int) (RATE * 0.6)];
                for (int i = 0; i < o.length; i++) {
                    double t = (double) i / RATE;
                    double trem = 1 + 0.25 * Math.sin(TAU * 14 * t);
                    o[i] = (float) ((Math.sin(TAU * 2637 * t) + 0.6 * Math.sin(TAU * 3951 * t) + 0.3 * Math.sin(TAU * 5274 * t))
                        * env(t, 0.002, 0.55) * trem * 0.4);
                }
                break;
            }
            case Duel.S_BREAK: {
                float[] a = metal(r, 1.2, new double[]{660, 1320, 1990, 2770, 3540}, new double[]{1, 0.7, 0.5, 0.35, 0.25}, new double[]{2.5, 3.5, 5, 7, 9}, 0.6);
                float[] b = gong(1.2, 330);
                o = mix(a, b, 0.7f);
                break;
            }
            case Duel.S_FINISH: {
                float[] a = whoosh(r, 0.45, 500, 2200, 0.9);
                float[] b = thud(r, 0.5, 240, 900);
                float[] c = metal(r, 1.4, new double[]{990, 1980, 2970, 4150}, new double[]{1, 0.6, 0.4, 0.25}, new double[]{2, 3, 4.5, 6}, 0.3);
                o = mix(mix(a, b, 1f), c, 0.6f);
                break;
            }
            case Duel.S_HEAL: {
                o = new float[(int) (RATE * 0.7)];
                for (int i = 0; i < o.length; i++) {
                    double t = (double) i / RATE;
                    double v = Math.sin(TAU * 880 * t) * env(t, 0.004, 0.45) + (t > 0.12 ? Math.sin(TAU * 1318.5 * (t - 0.12)) * env(t - 0.12, 0.004, 0.55) : 0);
                    o[i] = (float) (v * 0.4);
                }
                break;
            }
            case Duel.S_WIND: {
                o = noise(r, 1.4, 1.3);
                for (int i = 0; i < o.length; i++) {
                    double t = (double) i / RATE;
                    o[i] *= (float) (Math.sin(Math.PI * Math.min(1, t / 1.4)) * 0.9);
                }
                lowPass(o, 2200);
                highPass(o, 350);
                break;
            }
            case Duel.S_GONG: o = gong(2.5, 247); break;
            case Duel.S_CHARGE: {
                // Stormfall gathering: an electric hum rising in pitch and fluttering faster, crackling more and more
                double len = 3.3;
                o = new float[(int) (RATE * len)];
                double ph1 = 0, ph2 = 0, ph3 = 0;
                for (int i = 0; i < o.length; i++) {
                    double t = (double) i / RATE, u = t / len;
                    double f = 230 + 430 * u * u;
                    ph1 += f / RATE; ph2 += f * 1.503 / RATE; ph3 += (18 + 34 * u) / RATE;
                    double buzz = Math.tanh(3 * Math.sin(TAU * ph1)) * 0.5 + 0.22 * Math.sin(TAU * ph2);
                    double am = 0.7 + 0.3 * Math.sin(TAU * ph3);
                    double e = Math.min(1, t / 0.25) * (0.3 + 0.7 * u) * Math.min(1, (len - t) / 0.03);
                    o[i] = (float) (buzz * am * e * 0.45);
                }
                for (int k = 0; k < 90; k++) {
                    // (More of them, and louder, as the charge builds)
                    double ts = len * Math.sqrt(r.nextDouble()) - 0.03;
                    int st = (int) (Math.max(0, ts) * RATE), m = (int) ((0.004 + r.nextDouble() * 0.018) * RATE);
                    double amp = 0.25 + 0.75 * ts / len;
                    for (int i = 0; i < m && st + i < o.length; i++) {
                        double tt = (double) i / RATE;
                        o[st + i] += (float) ((r.nextFloat() - 0.5) * 2 * Math.exp(-tt * 260) * amp * 0.9);
                    }
                }
                for (int k = 0; k < 7; k++) {
                    // Zaps: quick falling chirps
                    int st = (int) ((0.8 + r.nextDouble() * 2.4) * RATE), m = (int) (0.04 * RATE);
                    double ph = 0;
                    for (int i = 0; i < m && st + i < o.length; i++) {
                        double tt = (double) i / RATE;
                        ph += (4200 - 2600 * tt / 0.04) / RATE;
                        o[st + i] += (float) (Math.sin(TAU * ph) * Math.exp(-tt * 60) * 0.35);
                    }
                }
                break;
            }
            case Duel.S_THUNDER: {
                // Where Stormfall lands: a crack of lightning, then thunder rolling away
                double len = 2.4;
                o = new float[(int) (RATE * len)];
                double lp = 0, lp2 = 0;
                double[] rf = {2.3, 3.7, 5.1, 6.6}, rp = {r.nextDouble() * 6, r.nextDouble() * 6, r.nextDouble() * 6, r.nextDouble() * 6};
                for (int i = 0; i < o.length; i++) {
                    double t = (double) i / RATE;
                    double n = (r.nextFloat() - 0.5) * 2;
                    lp += 0.2 * (n - lp);
                    lp2 += 0.2 * (lp - lp2);
                    double roll = 0.55;
                    for (int k = 0; k < rf.length; k++) roll += 0.12 * Math.sin(TAU * rf[k] * t + rp[k]);
                    double rumble = lp2 * 4.5 * roll * Math.min(1, t / 0.04) * Math.exp(-t * 1.3);
                    double crack = n * Math.exp(-t * 55) * 0.8;
                    o[i] = (float) (rumble + crack);
                }
                for (int k = 0; k < 4; k++) {
                    // Further cracks as the bolt branches
                    int st = (int) ((0.04 + r.nextDouble() * 0.3) * RATE), m = (int) (0.05 * RATE);
                    for (int i = 0; i < m && st + i < o.length; i++) {
                        double tt = (double) i / RATE;
                        o[st + i] += (float) ((r.nextFloat() - 0.5) * 2 * Math.exp(-tt * 90) * (0.7 - k * 0.12));
                    }
                }
                double ph = 0;
                for (int i = 0; i < (int) (0.09 * RATE); i++) {
                    double tt = (double) i / RATE;
                    ph += (1800 - 1500 * tt / 0.09) / RATE;
                    o[i] += (float) (Math.sin(TAU * ph) * Math.exp(-tt * 30) * 0.5);
                }
                for (int i = 0; i < o.length; i++) o[i] = (float) Math.tanh(o[i] * 1.6);
                break;
            }
            default: { // S_VICTORY: plucked strings rising, then a held bell
                o = new float[(int) (RATE * 2.2)];
                double[] notes = {587.33, 698.46, 783.99, 880.0, 1046.5, 1174.66};
                for (int k = 0; k < notes.length; k++) pluck(o, k * 0.13, 1.2, notes[k], 0.35);
                float[] g = gong(2.2, 293.66);
                for (int i = 0; i < o.length && i < g.length; i++) o[i] += g[i] * 0.35f;
            }
        }
        highPass(o, 220);
        return toShort(o, 0.7f);
    }

    // ---------------------------------------------------------------- building blocks

    /** Air moving past a blade: noise through a band that sweeps up, quick to start, quick to end. */
    private static float[] whoosh(Random r, double len, double f0, double f1, double loud) {
        float[] o = new float[(int) (RATE * len)];
        double lp = 0, bp = 0;
        for (int i = 0; i < o.length; i++) {
            double t = (double) i / RATE, u = t / len;
            double f = f0 + (f1 - f0) * Math.sin(Math.PI * 0.5 * u);
            double k = 1 - Math.exp(-TAU * f / RATE);
            double n = (r.nextFloat() - 0.5) * 2;
            lp += k * (n - lp);
            bp += k * (lp - bp);
            double e = Math.sin(Math.PI * Math.min(1, u)) * Math.pow(1 - u, 0.6);
            o[i] = (float) ((lp - bp) * e * loud * 3);
        }
        return o;
    }

    /** Struck metal: a few ringing tones (not in a simple ratio, as with a real blade) and a bright crack. */
    private static float[] metal(Random r, double len, double[] f, double[] amp, double[] decay, double crack) {
        float[] o = new float[(int) (RATE * len)];
        for (int i = 0; i < o.length; i++) {
            double t = (double) i / RATE, v = 0;
            for (int k = 0; k < f.length; k++) v += Math.sin(TAU * f[k] * t + k) * amp[k] * Math.exp(-t * decay[k]);
            double hit = t < 0.012 ? (r.nextFloat() - 0.5) * 2 * (1 - t / 0.012) * crack : 0;
            o[i] = (float) ((v * 0.35 + hit) * Math.min(1, t / 0.001));
        }
        return o;
    }

    /** A blow landing: a short falling tone and a burst of dark noise (no deep boom: a small speaker can't play it). */
    private static float[] thud(Random r, double len, double tone, double cut) {
        float[] o = new float[(int) (RATE * len)];
        double ph = 0, lp = 0;
        double k = 1 - Math.exp(-TAU * cut / RATE);
        for (int i = 0; i < o.length; i++) {
            double t = (double) i / RATE;
            double f = tone * (1 + 0.8 * Math.exp(-t * 30));
            ph += f / RATE;
            lp += k * ((r.nextFloat() - 0.5) * 2 - lp);
            o[i] = (float) ((Math.sin(TAU * ph) * 0.6 + lp * 2.2) * env(t, 0.002, len));
        }
        return o;
    }

    /** A temple gong: slow, shimmering partials over a low (but not too low) note. */
    private static float[] gong(double len, double f0) {
        float[] o = new float[(int) (RATE * len)];
        double[] ratio = {1, 1.98, 2.76, 3.41, 4.13, 5.4};
        double[] amp = {1, 0.7, 0.55, 0.4, 0.3, 0.2};
        for (int i = 0; i < o.length; i++) {
            double t = (double) i / RATE, v = 0;
            for (int k = 0; k < ratio.length; k++) {
                double beat = 1 + 0.004 * Math.sin(TAU * (0.7 + k * 0.3) * t);
                v += Math.sin(TAU * f0 * ratio[k] * beat * t) * amp[k] * Math.exp(-t * (1.6 + k * 0.9) / len * 2);
            }
            o[i] = (float) (v * 0.3 * Math.min(1, t / 0.01) * Math.min(1, (len - t) / 0.2));
        }
        return o;
    }

    /** A plucked string (shamisen- or koto-like), added into [o]. */
    private static void pluck(float[] o, double start, double len, double f, double amp) {
        int s = (int) (start * RATE), m = (int) (len * RATE);
        for (int i = 0; i < m && s + i < o.length; i++) {
            double t = (double) i / RATE;
            double e = Math.exp(-t * 5.5) * Math.min(1, t / 0.002) * Math.min(1, (len - t) / 0.02);
            double v = Math.sin(TAU * f * t) + 0.5 * Math.sin(TAU * 2 * f * t) * Math.exp(-t * 9) + 0.3 * Math.sin(TAU * 3 * f * t) * Math.exp(-t * 14);
            o[s + i] += (float) (v * e * amp);
        }
    }

    private static float[] noise(Random r, double len, double decay) {
        float[] o = new float[(int) (RATE * len)];
        for (int i = 0; i < o.length; i++) {
            double t = (double) i / RATE;
            o[i] = (float) ((r.nextFloat() - 0.5) * 2 * env(t, 0.002, decay));
        }
        return o;
    }

    private static float[] mix(float[] a, float[] b, float kb) {
        float[] o = new float[Math.max(a.length, b.length)];
        for (int i = 0; i < a.length; i++) o[i] += a[i];
        for (int i = 0; i < b.length; i++) o[i] += b[i] * kb;
        return o;
    }

    private static double env(double t, double attack, double len) {
        if (t < 0) return 0;
        if (t < attack) return t / attack;
        double u = (t - attack) / Math.max(1e-4, len - attack);
        if (u >= 1) return 0;
        return Math.pow(1 - u, 2.2);
    }

    // ---------------------------------------------------------------- music

    /**
     * The fight: a trap beat at 150 beats a minute (32 s, looped). Four bars build (koto and a dark pad, hi-hats
     * coming in, a riser and a snare roll), then the drop: hard kick and clap, rolling hi-hats, a distorted 808
     * sliding under it, the koto line echoing, and in the second half a shakuhachi over the top. All in the
     * Japanese "in" scale on D (D, E flat, G, A, B flat).
     */
    public static short[] battle() {
        int n = BATTLE_SAMPLES;
        float[] drums = new float[n * 2], bass = new float[n * 2], keys = new float[n * 2], pad = new float[n * 2],
            lead = new float[n * 2], fx = new float[n * 2], pump = new float[n * 2];
        Random r = new Random(150);
        double beat = 60.0 / 150, bar = beat * 4, step = beat / 4;
        float[] kick = kick808(r), clap = clap(r), hat = hat(r, 0.045, 95), open = hat(r, 0.3, 11), crash = hat(r, 1.4, 2.6);
        // Two bars on each root: D, B flat, G, A (the 808 an octave up from where it would usually sit)
        double[] root = {146.83, 116.54, 98.0, 110.0};
        double[][] padNotes = {{293.66, 440.0, 587.33}, {233.08, 293.66, 466.16}, {196.0, 293.66, 392.0, 466.16}, {220.0, 311.13, 440.0}};
        // The koto: one bar over each root (step, frequency)
        double[][][] koto = {
            {{0, 587.33}, {3, 880.0}, {6, 932.33}, {8, 880.0}, {11, 783.99}, {12, 622.25}, {14, 587.33}},
            {{0, 466.16}, {3, 587.33}, {6, 622.25}, {8, 587.33}, {11, 466.16}, {12, 440.0}, {14, 392.0}},
            {{0, 392.0}, {3, 466.16}, {6, 587.33}, {8, 622.25}, {11, 587.33}, {12, 466.16}, {14, 440.0}},
            {{0, 440.0}, {3, 622.25}, {6, 587.33}, {8, 440.0}, {11, 466.16}, {12, 440.0}, {14, 622.25}}};
        for (int rep = 0; rep < 2; rep++) {
            double base = rep * 32.0;
            int bassFrom = -1;
            double bassF = 0, bassSlideTo = 0, bassStart = 0;
            for (int b = 0; b < 20; b++) {
                double t0 = base + b * bar;
                int chord = (b / 2) % 4;
                boolean build = b < 4, breakBar = b == 11;
                // --- the pad, held across each pair of bars
                if (b % 2 == 0) {
                    double len = bar * 2 + 0.3;
                    for (double f : padNotes[chord]) {
                        for (double det : new double[]{0.997, 1.003}) {
                            int s0 = (int) (t0 * RATE), m = (int) (len * RATE);
                            double ph = r.nextDouble();
                            for (int i = 0; i < m && s0 + i < pad.length; i++) {
                                double t = (double) i / RATE;
                                ph += f * det / RATE;
                                double v = Math.sin(TAU * ph) + 0.45 * Math.sin(TAU * 2 * ph) + 0.25 * Math.sin(TAU * 3 * ph);
                                double e = Math.min(1, t / 0.35) * Math.min(1, (len - t) / 0.3);
                                pad[s0 + i] += (float) (v * e * (build ? 0.03 : 0.022));
                            }
                        }
                    }
                }
                // --- the koto (sparser while it builds; the second bar of each pair answers an octave up)
                for (double[] k : koto[chord]) {
                    int st = (int) k[0];
                    if (build && b < 2 && st % 3 != 0) continue;
                    if (b % 2 == 1 && st >= 12) {
                        if (st == 12) kotoPluck(keys, t0 + st * step, 1.4, koto[chord][0][1] * 2, 0.13);
                        continue;
                    }
                    kotoPluck(keys, t0 + st * step, 1.2, k[1], st == 0 ? 0.17 : 0.13);
                }
                // --- the build: hi-hats coming in, a riser, a snare roll into the drop
                if (build) {
                    if (b == 0) {
                        place(drums, kick, t0, 0.9);
                        bassNote(bass, t0, bar * 0.9, root[chord], 0, 0.9);
                    }
                    if (b >= 1) for (int st = 0; st < 16; st += b == 1 ? 4 : 2) place(drums, hat, t0 + st * step, st % 4 == 0 ? 0.5 : 0.32);
                    if (b == 3) {
                        for (int st = 0; st < 8; st++) place(drums, clap, t0 + st * step, 0.18 + 0.03 * st);
                        for (int st = 0; st < 16; st++) place(drums, clap, t0 + beat * 2 + st * step / 2, 0.3 + 0.03 * st);
                    }
                    if (b == 2) riser(fx, r, t0, bar * 2);
                    continue;
                }
                // --- the drop
                if (b == 4) place(drums, crash, t0, 0.55);
                if (b == 12) place(drums, crash, t0, 0.45);
                int[] kicks = b % 2 == 0 ? new int[]{0, 7, 10} : new int[]{0, 10, 13};
                if (breakBar) kicks = new int[]{0, 7};
                for (int ki = 0; ki < kicks.length; ki++) {
                    double kt = t0 + kicks[ki] * step;
                    place(drums, kick, kt, 1.0);
                    duck(pump, kt);
                    // The 808 follows the kick, held until the next one; the last of each pair of bars slides
                    double next = ki + 1 < kicks.length ? t0 + kicks[ki + 1] * step : t0 + bar;
                    double f = root[chord];
                    double slide = 0;
                    if (b % 2 == 1 && ki == kicks.length - 1) slide = root[((b + 1) / 2) % 4] / f;
                    if (b % 4 == 2 && ki == 1) f *= 2;
                    bassNote(bass, kt, next - kt + (breakBar && ki == kicks.length - 1 ? bar * 0.5 : 0), f, slide, 1.0);
                }
                place(drums, clap, t0 + 8 * step, 1.0);
                if (b % 2 == 1 && !breakBar) place(drums, clap, t0 + 15 * step, 0.32);
                // Hi-hats: eighths, with rolls (32nds or triplets) as each bar ends
                int roll = b % 4;
                for (int st = 0; st < 16; st += 2) {
                    if (breakBar && st >= 8) break;
                    boolean rollHere = st >= 12 && (roll == 1 || roll == 3);
                    if (rollHere && roll == 1) {
                        for (int k = 0; k < 4; k++) place(drums, hat, t0 + (st + k * 0.5) * step, 0.28 + 0.06 * k);
                    } else if (rollHere) {
                        for (int k = 0; k < 3; k++) place(drums, hat, t0 + (st + k * 2 / 3.0) * step, 0.3 + 0.07 * k);
                    } else {
                        place(drums, hat, t0 + st * step, st % 4 == 0 ? 0.55 : 0.34);
                        if (st == 4 || st == 10) place(drums, hat, t0 + (st + 1) * step, 0.2);
                    }
                }
                if (b % 4 == 0) place(drums, open, t0 + 6 * step, 0.3);
                if (breakBar) {
                    // A stop, and triplet hats racing into the second half
                    for (int k = 0; k < 12; k++) place(drums, hat, t0 + beat * 2 + k * beat / 6, 0.25 + 0.03 * k);
                }
            }
            // --- the shakuhachi, over bars 12 to 19: (beat, beats long, frequency)
            double[][] flute = {{0, 3, 880.0}, {3, 1, 932.33}, {4, 3.5, 880.0}, {8, 2, 783.99}, {10, 2, 622.25}, {12, 3.5, 587.33},
                {16, 3, 783.99}, {19, 1, 880.0}, {20, 2, 932.33}, {22, 2, 1174.66}, {24, 2, 932.33}, {26, 2, 880.0}, {28, 3.6, 880.0}};
            double from = base + 12 * bar;
            double prev = 0;
            for (double[] fl : flute) {
                shakuhachi(lead, r, from + fl[0] * beat, fl[1] * beat, fl[2], prev, 0.13);
                prev = fl[2];
            }
        }
        // The koto echoes (a dotted eighth behind, fading)
        int dl = (int) (step * 3 * RATE);
        for (int i = dl; i < keys.length; i++) keys[i] += keys[i - dl] * 0.32f;
        // The 808's distortion: overtones up where the phone can play them
        for (int i = 0; i < bass.length; i++) {
            double v = bass[i];
            bass[i] = (float) (Math.tanh(v * 3.2) * 0.55 + Math.tanh(v * v * 2.5) * 0.18);
        }
        // (Its fundamental taken right out: only the overtones go to the speaker, and the ear fills in the rest)
        highPass(bass, 210);
        highPass(bass, 210);
        lowPass(pad, 1900);
        lowPass(lead, 3600);
        float[] o = new float[n * 2];
        for (int i = 0; i < o.length; i++) {
            float k = 1 - 0.55f * pump[i];
            o[i] = drums[i] + bass[i] * 0.85f + (keys[i] * 0.8f + pad[i]) * k + lead[i] * (1 - 0.25f * pump[i]) + fx[i];
        }
        return finish(o, n, 0.14);
    }

    private static void place(float[] o, float[] sample, double t, double gain) {
        int s0 = (int) Math.round(t * RATE);
        for (int i = 0; i < sample.length && s0 + i < o.length; i++) if (s0 + i >= 0) o[s0 + i] += (float) (sample[i] * gain);
    }

    /** The kick: a hard knock falling in pitch, with a click on top. */
    private static float[] kick808(Random r) {
        float[] o = new float[(int) (0.4 * RATE)];
        double ph = 0;
        for (int i = 0; i < o.length; i++) {
            double t = (double) i / RATE;
            ph += (95 + 300 * Math.exp(-t * 28)) / RATE;
            double click = t < 0.005 ? (r.nextFloat() - 0.5) * 2 * (1 - t / 0.005) : 0;
            o[i] = (float) (Math.tanh(Math.sin(TAU * ph) * 2.2) * Math.exp(-t * 8) * 0.6 + click * 0.5);
        }
        highPass(o, 190);
        return o;
    }

    /** The clap: three quick slaps and a short tail, around 1.2 kHz, with a snare's body under it. */
    private static float[] clap(Random r) {
        float[] o = new float[(int) (0.3 * RATE)];
        for (int i = 0; i < o.length; i++) {
            double t = (double) i / RATE, e = 0;
            for (int k = 0; k < 3; k++) { double tk = t - k * 0.011; if (tk >= 0) e = Math.max(e, Math.exp(-tk * 160)); }
            e = Math.max(e, t > 0.022 ? Math.exp(-(t - 0.022) * 16) * 0.55 : 0);
            o[i] = (float) ((r.nextFloat() - 0.5) * 2 * e);
        }
        bandPass(o, 1250);
        for (int i = 0; i < o.length; i++) {
            double t = (double) i / RATE;
            o[i] = o[i] * 2.4f + (float) (Math.sin(TAU * 230 * t) * Math.exp(-t * 30) * 0.35);
        }
        return o;
    }

    /** A hi-hat (or, held long, a cymbal): bright noise up near the top of what's heard. */
    private static float[] hat(Random r, double len, double decay) {
        float[] o = new float[(int) (len * RATE)];
        for (int i = 0; i < o.length; i++) {
            double t = (double) i / RATE;
            o[i] = (float) ((r.nextFloat() - 0.5) * 2 * Math.exp(-t * decay) * Math.min(1, (len - t) / 0.01));
        }
        highPass(o, 6500);
        for (int i = 0; i < o.length; i++) o[i] *= 0.6f;
        return o;
    }

    /** One note of the 808 (a sine, its pitch punching in and maybe sliding to [slide] times itself), added into [o]. */
    private static void bassNote(float[] o, double start, double len, double f, double slide, double amp) {
        int s0 = (int) (start * RATE), m = (int) (len * RATE);
        double ph = 0;
        for (int i = 0; i < m && s0 + i < o.length; i++) {
            double t = (double) i / RATE, u = t / len;
            double ff = f * (1 + 0.45 * Math.exp(-t * 40));
            if (slide > 0 && u > 0.55) ff *= Math.pow(slide, Math.min(1, (u - 0.55) / 0.35));
            ph += ff / RATE;
            double e = Math.min(1, t / 0.004) * Math.exp(-t * 1.4) * Math.min(1, (len - t) / 0.012);
            o[s0 + i] += (float) (Math.sin(TAU * ph) * e * amp * 0.8);
        }
    }

    /** How far the kick pushes the other parts down (the pumping of a trap mix), from [t]. */
    private static void duck(float[] pump, double t) {
        int s0 = (int) (t * RATE), m = (int) (0.35 * RATE);
        for (int i = 0; i < m && s0 + i < pump.length; i++) {
            double tt = (double) i / RATE;
            pump[s0 + i] = (float) Math.max(pump[s0 + i], Math.min(1, tt / 0.004) * Math.exp(-tt * 9));
        }
    }

    /** A koto string: plucked bright, its pitch settling just after the pluck, added into [o]. */
    private static void kotoPluck(float[] o, double start, double len, double f, double amp) {
        int s0 = (int) (start * RATE), m = (int) (len * RATE);
        double ph = 0;
        for (int i = 0; i < m && s0 + i < o.length; i++) {
            double t = (double) i / RATE;
            ph += f * (1 + 0.012 * Math.exp(-t * 30)) / RATE;
            double e = Math.exp(-t * 4.5) * Math.min(1, t / 0.0015) * Math.min(1, (len - t) / 0.03);
            double v = Math.sin(TAU * ph) + 0.6 * Math.sin(TAU * 2 * ph) * Math.exp(-t * 7) + 0.35 * Math.sin(TAU * 3 * ph) * Math.exp(-t * 12)
                + 0.2 * Math.sin(TAU * 4 * ph) * Math.exp(-t * 18);
            o[s0 + i] += (float) (v * e * amp);
        }
    }

    /** A bamboo flute: breathy, a little vibrato, gliding up or down from the note before, added into [o]. */
    private static void shakuhachi(float[] o, Random r, double start, double len, double f, double from, double amp) {
        int s0 = (int) (start * RATE), m = (int) ((len + 0.15) * RATE);
        double ph = 0, lp = 0;
        for (int i = 0; i < m && s0 + i < o.length; i++) {
            double t = (double) i / RATE;
            double glide = from > 0 ? from + (f - from) * Math.min(1, t / 0.09) : f;
            double vib = 1 + 0.008 * Math.sin(TAU * 5.2 * t) * Math.min(1, t / 0.4);
            ph += glide * vib / RATE;
            lp += 0.3 * ((r.nextFloat() - 0.5) * 2 - lp);
            double e = Math.min(1, t / 0.08) * Math.min(1, Math.max(0, len + 0.15 - t) / 0.15);
            double puff = Math.exp(-t * 18);
            double v = Math.sin(TAU * ph) + 0.22 * Math.sin(TAU * 2 * ph) + 0.08 * Math.sin(TAU * 3 * ph);
            o[s0 + i] += (float) ((v * (0.88 + 0.12 * lp) + lp * (0.07 + 0.55 * puff)) * e * amp);
        }
    }

    /** Noise sweeping up into the drop. */
    private static void riser(float[] o, Random r, double start, double len) {
        int s0 = (int) (start * RATE), m = (int) (len * RATE);
        double lp = 0, bp = 0;
        for (int i = 0; i < m && s0 + i < o.length; i++) {
            double t = (double) i / RATE, u = t / len;
            double f = 500 + 5500 * u * u;
            double k = 1 - Math.exp(-TAU * f / RATE);
            lp += k * ((r.nextFloat() - 0.5) * 2 - lp);
            bp += k * (lp - bp);
            o[s0 + i] += (float) ((lp - bp) * u * u * 0.9 * Math.min(1, (len - t) / 0.01));
        }
    }

    /** The menus: slow plucked notes over wind, unhurried (16 s, looped). */
    public static short[] calm() {
        int n = MUSIC_SAMPLES;
        float[] o = new float[n * 2];
        Random r = new Random(8);
        double[] scale = {293.6875, 349.25, 392.0, 440.0, 523.25, 587.3125, 698.4375, 784.0, 880.0};
        double[][] phrase = {{0, 4}, {0.6, 3}, {1.2, 2}, {2.4, 5}, {3.6, 4}, {4.2, 3}, {4.8, 1}, {6.0, 2},
            {8.0, 6}, {8.6, 5}, {9.2, 4}, {10.4, 3}, {11.6, 2}, {12.2, 3}, {12.8, 0}, {14.0, 2}};
        for (int rep = 0; rep < 2; rep++) {
            for (double[] p : phrase) pluck(o, rep * 16 + p[0], 2.2, scale[(int) p[1]], 0.16);
            // A soft pad underneath
            for (int i = rep * n; i < (rep + 1) * n; i++) {
                double t = (double) i / RATE;
                o[i] += (float) ((Math.sin(TAU * 293.6875 * t) + 0.6 * Math.sin(TAU * 440 * t)) * 0.025 * (0.7 + 0.3 * Math.sin(TAU * t / 8)));
            }
        }
        // Wind
        float[] w = new float[n * 2];
        double lp = 0;
        for (int i = 0; i < w.length; i++) {
            double t = (double) i / RATE;
            lp += 0.05 * ((r.nextFloat() - 0.5) * 2 - lp);
            w[i] = (float) (lp * (0.5 + 0.5 * Math.sin(TAU * t / 16 + 1)) * 0.5);
        }
        highPass(w, 400);
        for (int i = 0; i < o.length; i++) o[i] += w[i];
        return finish(o, n, 0.08);
    }

    /** A hand drum: a short, falling tone and a slap of noise. */
    private static void drum(float[] o, Random r, double start, double amp, double pitch) {
        int s = (int) (start * RATE), m = (int) (0.35 * RATE);
        double ph = 0, lp = 0;
        for (int i = 0; i < m && s + i < o.length; i++) {
            double t = (double) i / RATE;
            double f = 240 * pitch * (1 + 0.6 * Math.exp(-t * 40));
            ph += f / RATE;
            lp += 0.25 * ((r.nextFloat() - 0.5) * 2 - lp);
            double e = Math.exp(-t * 11) * Math.min(1, t / 0.002);
            o[s + i] += (float) ((Math.sin(TAU * ph) * 0.8 + lp * 1.2 * Math.exp(-t * 40)) * e * amp * 0.5);
        }
    }

    /** The second time through (filters settled, so the loop joins without a seam), levelled and kept clean. */
    private static short[] finish(float[] o, int n, double rmsWanted) {
        highPass(o, 200);
        float[] loop = new float[n];
        System.arraycopy(o, n, loop, 0, n);
        // The last moment blends into what came just before the loop's start, so the end runs straight into it
        int fade = RATE / 10;
        for (int i = 0; i < fade; i++) {
            float w = (float) i / fade;
            loop[n - fade + i] = o[2 * n - fade + i] * (1 - w) + o[n - fade + i] * w;
        }
        double sum = 0;
        for (float v : loop) sum += v * (double) v;
        double rms = Math.sqrt(sum / n), g = rmsWanted / (rms + 1e-9);
        for (int i = 0; i < n; i++) loop[i] = (float) Math.tanh(loop[i] * g * 1.2) * 0.8f;
        return toShort(loop, 1f);
    }

    // ---------------------------------------------------------------- filters

    static void highPass(float[] x, double hz) {
        for (int pass = 0; pass < 2; pass++) {
            double w = TAU * hz / RATE, c = Math.cos(w), al = Math.sin(w) / (2 * 0.7071);
            double b0 = (1 + c) / 2, b1 = -(1 + c), b2 = (1 + c) / 2, a0 = 1 + al, a1 = -2 * c, a2 = 1 - al;
            double x1 = 0, x2 = 0, y1 = 0, y2 = 0;
            for (int i = 0; i < x.length; i++) {
                double y = (b0 * x[i] + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2) / a0;
                x2 = x1; x1 = x[i]; y2 = y1; y1 = y;
                x[i] = (float) y;
            }
        }
    }

    static void lowPass(float[] x, double hz) {
        double w = TAU * hz / RATE, c = Math.cos(w), al = Math.sin(w) / (2 * 0.7071);
        double b0 = (1 - c) / 2, b1 = 1 - c, b2 = (1 - c) / 2, a0 = 1 + al, a1 = -2 * c, a2 = 1 - al;
        double x1 = 0, x2 = 0, y1 = 0, y2 = 0;
        for (int i = 0; i < x.length; i++) {
            double y = (b0 * x[i] + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2) / a0;
            x2 = x1; x1 = x[i]; y2 = y1; y1 = y;
            x[i] = (float) y;
        }
    }

    static void bandPass(float[] x, double hz) {
        double w = TAU * hz / RATE, c = Math.cos(w), al = Math.sin(w) / (2 * 1.2);
        double b0 = al, b2 = -al, a0 = 1 + al, a1 = -2 * c, a2 = 1 - al;
        double x1 = 0, x2 = 0, y1 = 0, y2 = 0;
        for (int i = 0; i < x.length; i++) {
            double y = (b0 * x[i] + b2 * x2 - a1 * y1 - a2 * y2) / a0;
            x2 = x1; x1 = x[i]; y2 = y1; y1 = y;
            x[i] = (float) y;
        }
    }

    private static short[] toShort(float[] x, float peak) {
        float max = 1e-6f;
        for (float v : x) max = Math.max(max, Math.abs(v));
        float g = peak >= 1f ? 1f : Math.min(peak / max, 8f);
        short[] o = new short[x.length];
        int fade = Math.min(x.length / 4, 64);
        for (int i = 0; i < x.length; i++) {
            float v = x[i] * g;
            if (peak < 1f) {
                if (i < fade) v *= i / (float) fade;
                if (i >= x.length - fade) v *= (x.length - 1 - i) / (float) fade;
            }
            o[i] = (short) Math.max(-32767, Math.min(32767, Math.round(v * 32767)));
        }
        return o;
    }
}
