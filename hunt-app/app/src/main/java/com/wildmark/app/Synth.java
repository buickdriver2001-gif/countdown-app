package com.wildmark.app;

import java.util.Random;

/**
 * Wildmark's sounds, made from scratch: steel through hide, a wyvern's roar, wing beats, fire and explosions,
 * footfalls that shake the ground, and three pieces of music (a calm valley theme, the hunt's theme with taiko
 * and brass, and a fanfare when the quest is done). Everything is kept above about 200 Hz, where a phone's
 * speaker plays cleanly.
 */
public final class Synth {
    private Synth() {}

    public static final int RATE = 22050;
    static final double TAU = Math.PI * 2;
    /** The calm piece is 24 seconds, looped. */
    public static final int CALM_SAMPLES = RATE * 24;
    /** The hunt's theme: sixteen bars at 128 beats a minute, 30 seconds, looped. */
    public static final int HUNT_SAMPLES = RATE * 30;

    /** Sound effect for hunt event [id] (Hunt.E_*). */
    public static short[] sfx(int id) {
        Random r = new Random(100 + id);
        float[] o;
        switch (id) {
            case Hunt.E_SWING: o = whoosh(r, 0.32, 900, 3200, 0.55); break;
            case Hunt.E_HIT: o = mix(thud(r, 0.28, 210, 1400), slice(r, 0.18, 2600), 0.7f); break;
            case Hunt.E_HIT_WEAK: o = mix(mix(thud(r, 0.3, 240, 2000), slice(r, 0.22, 3400), 1f), crunch(r, 0.12), 0.6f); break;
            case Hunt.E_BLOCK: o = mix(metal(r, 0.7, new double[]{620, 985, 1530, 2210}, new double[]{1, 0.7, 0.45, 0.3}, new double[]{6, 8, 11, 14}, 0.7), thud(r, 0.3, 230, 1300), 0.9f); break;
            case Hunt.E_ROLL: o = mix(rustle(r, 0.45, 0.5), metal(r, 0.25, new double[]{2100, 3300, 4400}, new double[]{0.25, 0.18, 0.12}, new double[]{18, 24, 30}, 0.15), 0.6f); break;
            case Hunt.E_STOMP: o = mix(thud(r, 0.5, 205, 520), rustle(r, 0.3, 0.25), 0.5f); break;
            case Hunt.E_ROAR: o = roar(r, 2.3, 1.0, 1.0); break;
            case Hunt.E_BITE: o = mix(thud(r, 0.2, 320, 1800), noise(r, 0.05, 0.05), 0.6f); break;
            case Hunt.E_WING: o = whoosh(r, 0.55, 300, 900, 0.9); break;
            case Hunt.E_FIRE: o = mix(whoosh(r, 0.8, 600, 2400, 0.8), crackle(r, 0.8, 30, 0.35), 0.8f); break;
            case Hunt.E_BOOM: o = boom(r, 1.6); break;
            case Hunt.E_HURT: o = mix(thud(r, 0.25, 260, 1100), noise(r, 0.1, 0.08), 0.4f); break;
            case Hunt.E_KNOCK: o = mix(thud(r, 0.45, 220, 800), rustle(r, 0.4, 0.4), 0.6f); break;
            case Hunt.E_DRINK: o = gulp(r); break;
            case Hunt.E_BREAK: o = mix(crunch(r, 0.35), thud(r, 0.4, 240, 1600), 0.6f); break;
            case Hunt.E_TAILCUT: o = mix(mix(slice(r, 0.35, 3000), crunch(r, 0.25), 0.8f), thud(r, 0.6, 230, 900), 0.7f); break;
            case Hunt.E_TOPPLE: o = mix(thud(r, 0.9, 200, 600), rustle(r, 0.8, 0.5), 0.6f); break;
            case Hunt.E_GUARDBREAK: o = mix(mix(metal(r, 1.1, new double[]{470, 760, 1190, 1840, 2600}, new double[]{1, 0.8, 0.6, 0.4, 0.25}, new double[]{3, 4, 6, 8, 10}, 1.0), crunch(r, 0.3), 0.8f), thud(r, 0.5, 210, 900), 0.8f); break;
            case Hunt.E_COMPLETE: o = fanfare(r); break;
            case Hunt.E_FAILED: o = failed(r); break;
            case Hunt.E_DIE: o = mix(mix(thud(r, 0.8, 200, 700), metal(r, 0.6, new double[]{900, 1400, 2100}, new double[]{0.5, 0.35, 0.2}, new double[]{7, 9, 12}, 0.4), 0.7f), gong(4.0, 110), 0.9f); break;
            case Hunt.E_PHASE: o = mix(roar(r, 2.8, 1.0, 0.78), boom(r, 2.2), 0.55f); break;
            case Hunt.E_HEAVY: o = whoosh(r, 0.6, 420, 1600, 1.0); break;
            case Hunt.E_LAND: o = mix(mix(boom(r, 1.6), rustle(r, 1.2, 0.7), 0.6f), thud(r, 0.9, 200, 600), 0.8f); break;
            case Hunt.E_CRASH: o = mix(mix(crunch(r, 0.5), thud(r, 0.8, 210, 700), 0.9f), rustle(r, 1.4, 0.8), 0.7f); break;
            case Hunt.E_BREATH: o = mix(mix(whoosh(r, 2.1, 380, 1500, 1.0), crackle(r, 2.1, 55, 0.45), 0.9f), roar(r, 1.6, 0.35, 0.7), 0.5f); break;
            case Hunt.E_GROWL: o = roar(r, 0.9, 0.6, 0.85); break;
            case Hunt.E_INHALE: o = inhale(r, 0.95); break;
            case Hunt.E_STEP: o = mix(rustle(r, 0.12, 0.22), metal(r, 0.12, new double[]{2600, 3900}, new double[]{0.18, 0.12}, new double[]{40, 50}, 0.05), 0.6f); break;
            case Hunt.E_SPIN: o = whoosh(r, 0.75, 250, 1100, 1.0); break;
            default: o = new float[RATE / 20];
        }
        highPass(o, 200);
        return toShort(o, 0.72f);
    }

    // ---------------------------------------------------------------- building blocks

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

    /** A blade parting hide: a bright noise sweep, falling. */
    private static float[] slice(Random r, double len, double f0) {
        float[] o = new float[(int) (RATE * len)];
        double lp = 0, bp = 0;
        for (int i = 0; i < o.length; i++) {
            double t = (double) i / RATE, u = t / len;
            double f = f0 * (1 - 0.6 * u);
            double k = 1 - Math.exp(-TAU * f / RATE);
            lp += k * ((r.nextFloat() - 0.5) * 2 - lp);
            bp += k * (lp - bp);
            o[i] = (float) ((lp - bp) * 3.5 * env(t, 0.004, len));
        }
        return o;
    }

    private static float[] crunch(Random r, double len) {
        float[] o = new float[(int) (RATE * len)];
        for (int c = 0; c < 9; c++) {
            int s = (int) (r.nextDouble() * len * 0.6 * RATE), m = (int) (0.015 * RATE);
            double a = 0.5 + r.nextDouble() * 0.5;
            for (int i = 0; i < m && s + i < o.length; i++) o[s + i] += (float) ((r.nextFloat() - 0.5) * 2 * a * Math.exp(-i / (double) m * 4));
        }
        return o;
    }

    private static float[] rustle(Random r, double len, double loud) {
        float[] o = new float[(int) (RATE * len)];
        double lp = 0, hp = 0;
        for (int i = 0; i < o.length; i++) {
            double t = (double) i / RATE;
            double n = (r.nextFloat() - 0.5) * 2;
            lp += 0.35 * (n - lp);
            hp = n - lp;
            double gr = 0.6 + 0.4 * Math.sin(t * 90 + Math.sin(t * 37) * 3);
            o[i] = (float) (hp * gr * loud * env(t, 0.02, len));
        }
        return o;
    }

    private static float[] noise(Random r, double len, double decay) {
        float[] o = new float[(int) (RATE * len)];
        for (int i = 0; i < o.length; i++) o[i] = (float) ((r.nextFloat() - 0.5) * 2 * env((double) i / RATE, 0.002, decay));
        return o;
    }

    private static float[] crackle(Random r, double len, double rate, double loud) {
        float[] o = new float[(int) (RATE * len)];
        int n = (int) (rate * len);
        for (int c = 0; c < n; c++) {
            int s = (int) (r.nextDouble() * o.length), m = (int) ((0.002 + r.nextDouble() * 0.006) * RATE);
            for (int i = 0; i < m && s + i < o.length; i++) o[s + i] += (float) ((r.nextFloat() - 0.5) * 2 * loud * Math.exp(-i / (double) m * 3));
        }
        return o;
    }

    /** An explosion of fire: a hard crack, a rolling roar of noise, crackling as it dies. */
    private static float[] boom(Random r, double len) {
        float[] o = new float[(int) (RATE * len)];
        double lp = 0, lp2 = 0;
        for (int i = 0; i < o.length; i++) {
            double t = (double) i / RATE;
            double n = (r.nextFloat() - 0.5) * 2;
            lp += 0.18 * (n - lp); lp2 += 0.18 * (lp - lp2);
            o[i] = (float) (lp2 * 4 * Math.exp(-t * 2.4) * Math.min(1, t / 0.005) + n * Math.exp(-t * 40) * 0.9);
        }
        float[] c = crackle(r, len, 60, 0.3);
        for (int i = 0; i < o.length; i++) o[i] = (float) Math.tanh((o[i] + c[i] * Math.min(1, i / (RATE * 0.2))) * 1.4);
        return o;
    }

    /**
     * Kaelos's roar: a rough, rasping voice (rich in overtones, shaken by a fast flutter) through the shapes of a
     * huge throat, with breath behind it. Its pitch rises as it opens up, then falls away.
     */
    private static float[] roar(Random r, double len, double loud, double pitch) {
        float[] src = new float[(int) (RATE * len)];
        double ph = 0;
        for (int i = 0; i < src.length; i++) {
            double t = (double) i / RATE, u = t / len;
            double f = (150 + 70 * Math.sin(Math.PI * Math.min(1, u * 1.3)) - 30 * u) * pitch;
            f *= 1 + 0.04 * Math.sin(t * 31) + 0.03 * (r.nextFloat() - 0.5);
            ph += f / RATE;
            double saw = 0;
            for (int k = 1; k <= 24; k++) saw += Math.sin(TAU * k * ph) / k * (1 + 0.3 * Math.sin(k * 1.7 + t * 3));
            double flutter = 0.65 + 0.35 * Math.sin(t * TAU * (22 + 6 * Math.sin(t * 2)));
            double breath = (r.nextFloat() - 0.5) * 2 * 0.55;
            double e = Math.min(1, t / 0.18) * Math.pow(Math.max(0, 1 - Math.max(0, u - 0.55) / 0.45), 1.4);
            src[i] = (float) ((Math.tanh(saw * 1.6) * flutter + breath) * e);
        }
        // Throat: three resonances, mixed
        float[] a = src.clone(), b = src.clone(), c = src.clone();
        bandPass(a, 620); bandPass(b, 1150); bandPass(c, 2500);
        float[] o = new float[src.length];
        for (int i = 0; i < o.length; i++) o[i] = (float) Math.tanh((a[i] * 2.2 + b[i] * 1.8 + c[i] * 1.0 + src[i] * 0.25) * 1.8 * loud);
        return o;
    }

    private static float[] gulp(Random r) {
        float[] o = new float[(int) (RATE * 0.9)];
        for (int g = 0; g < 3; g++) {
            int s = (int) ((0.05 + g * 0.26) * RATE), m = (int) (0.12 * RATE);
            double ph = 0;
            for (int i = 0; i < m && s + i < o.length; i++) {
                double t = (double) i / RATE;
                ph += (420 + 900 * t) / RATE;
                o[s + i] += (float) (Math.sin(TAU * ph) * Math.exp(-t * 30) * 0.8);
            }
        }
        for (int b = 0; b < 8; b++) {
            int s = (int) (r.nextDouble() * 0.8 * RATE), m = (int) (0.03 * RATE);
            double f = 900 + r.nextDouble() * 1200, ph = 0;
            for (int i = 0; i < m && s + i < o.length; i++) { double t = (double) i / RATE; ph += (f + 4000 * t) / RATE; o[s + i] += (float) (Math.sin(TAU * ph) * Math.exp(-t * 90) * 0.3); }
        }
        return o;
    }

    private static float[] squelch(Random r, double len) {
        float[] o = new float[(int) (RATE * len)];
        double ph = 0, lp = 0;
        for (int i = 0; i < o.length; i++) {
            double t = (double) i / RATE;
            ph += (300 + 400 * Math.sin(t * 25)) / RATE;
            lp += 0.2 * ((r.nextFloat() - 0.5) * 2 - lp);
            o[i] = (float) ((Math.sin(TAU * ph) * 0.4 + lp * 1.5) * env(t, 0.01, len));
        }
        return o;
    }

    private static float[] scrape(Random r, double len, double f) {
        float[] o = new float[(int) (RATE * len)];
        double lp = 0, bp = 0, k = 1 - Math.exp(-TAU * f / RATE);
        for (int i = 0; i < o.length; i++) {
            double t = (double) i / RATE;
            lp += k * ((r.nextFloat() - 0.5) * 2 - lp); bp += k * (lp - bp);
            o[i] = (float) ((lp - bp) * 2.5 * Math.sin(Math.PI * t / len) * (0.7 + 0.3 * Math.sin(t * 200)));
        }
        return o;
    }

    private static float[] splash(Random r, double len) {
        float[] o = noise(r, len, len);
        lowPass(o, 2500);
        float[] d = new float[o.length];
        for (int b = 0; b < 6; b++) {
            int s = (int) (r.nextDouble() * len * 0.7 * RATE), m = (int) (0.04 * RATE);
            double f = 700 + r.nextDouble() * 900, ph = 0;
            for (int i = 0; i < m && s + i < d.length; i++) { double t = (double) i / RATE; ph += (f + 2500 * t) / RATE; d[s + i] += (float) (Math.sin(TAU * ph) * Math.exp(-t * 60) * 0.4); }
        }
        return mix(o, d, 1f);
    }

    private static float[] cough(Random r) {
        float[] o = new float[(int) (RATE * 1.1)];
        for (int c = 0; c < 3; c++) {
            float[] g = roar(r, 0.22, 0.7, 0.9);
            int s = (int) ((0.05 + c * 0.32) * RATE);
            for (int i = 0; i < g.length && s + i < o.length; i++) o[s + i] += g[i];
            float[] n = noise(r, 0.3, 0.3);
            lowPass(n, 1800);
            for (int i = 0; i < n.length && s + i < o.length; i++) o[s + i] += n[i] * 0.6f;
        }
        return o;
    }

    /** A great breath drawn in: airy noise rising in pitch and swelling, then cut off. */
    private static float[] inhale(Random r, double len) {
        float[] o = new float[(int) (RATE * len)];
        double lp = 0, lp2 = 0;
        for (int i = 0; i < o.length; i++) {
            double t = (double) i / RATE, u = t / len;
            double k = 0.04 + 0.2 * u * u;
            double w = (r.nextFloat() - 0.5) * 2;
            lp += k * (w - lp); lp2 += k * 0.6 * (lp - lp2);
            double e = Math.pow(u, 1.6) * Math.min(1, (len - t) / 0.04);
            o[i] = (float) ((lp - lp2) * 3.2 * e + Math.sin(TAU * (70 + 50 * u) * t) * 0.15 * e);
        }
        return o;
    }

    /** A crow, far off: two or three harsh caws. */
    private static void caw(float[] o, Random r, double start, double amp) {
        int n = 2 + r.nextInt(2);
        for (int c = 0; c < n; c++) {
            int s = (int) ((start + c * 0.36) * RATE), m = (int) (0.22 * RATE);
            double ph = 0;
            for (int i = 0; i < m && s + i < o.length; i++) {
                double t = (double) i / RATE;
                ph += (620 - 260 * t / 0.22) / RATE;
                double v = 0;
                for (int k = 1; k <= 6; k++) v += Math.sin(TAU * k * ph) / k;
                v = Math.tanh(v * 2.5) + (r.nextFloat() - 0.5) * 0.5;
                o[s + i] += (float) (v * Math.sin(Math.PI * t / 0.22) * amp);
            }
        }
    }

    private static float[] tone(double len, double f0, double f1, double amp) {
        float[] o = new float[(int) (RATE * len)];
        double ph = 0;
        for (int i = 0; i < o.length; i++) {
            double t = (double) i / RATE, u = t / len;
            ph += (f0 + (f1 - f0) * u) / RATE;
            o[i] = (float) ((Math.sin(TAU * ph) + 0.3 * Math.sin(TAU * 2 * ph)) * amp * env(t, 0.01, len));
        }
        return o;
    }

    private static float[] chime(double[] notes, double len) {
        float[] o = new float[(int) (RATE * len)];
        for (int k = 0; k < notes.length; k++) {
            int s = (int) (k * 0.08 * RATE);
            for (int i = s; i < o.length; i++) {
                double t = (double) (i - s) / RATE;
                o[i] += (float) ((Math.sin(TAU * notes[k] * t) + 0.3 * Math.sin(TAU * notes[k] * 2.01 * t)) * Math.exp(-t * 5) * 0.4 * Math.min(1, t / 0.003));
            }
        }
        return o;
    }

    /** A brass voice (rich, a little breathy, a slow swell), added into [o]. */
    private static void brass(float[] o, double start, double len, double f, double amp, Random r) {
        int s = (int) (start * RATE), m = (int) (len * RATE);
        double ph = 0;
        for (int i = 0; i < m && s + i < o.length; i++) {
            if (s + i < 0) continue;
            double t = (double) i / RATE;
            double vib = 1 + 0.006 * Math.sin(TAU * 5.3 * t) * Math.min(1, t / 0.3);
            ph += f * vib / RATE;
            double bright = Math.min(1, t / 0.08);
            double v = 0;
            for (int k = 1; k <= 7; k++) v += Math.sin(TAU * k * ph) / k * Math.pow(bright, k * 0.5) * (k <= 2 ? 1 : 0.8);
            double e = Math.min(1, t / 0.05) * Math.min(1, (len - t) / 0.12);
            o[s + i] += (float) ((Math.tanh(v * 1.3) + (r.nextFloat() - 0.5) * 0.05) * e * amp);
        }
    }

    private static float[] fanfare(Random r) {
        float[] o = new float[(int) (RATE * 3.4)];
        double[] f = {293.66, 369.99, 440.0, 587.33};
        for (int k = 0; k < 3; k++) brass(o, k * 0.16, 0.3, f[k], 0.35, r);
        brass(o, 0.5, 2.6, 587.33, 0.35, r);
        brass(o, 0.5, 2.6, 440.0, 0.25, r);
        brass(o, 0.5, 2.6, 369.99, 0.22, r);
        float[] g = gong(3.0, 293.66);
        for (int i = 0; i < g.length && i + RATE / 2 < o.length; i++) o[i + RATE / 2] += g[i] * 0.5f;
        return o;
    }

    private static float[] failed(Random r) {
        float[] o = new float[(int) (RATE * 3.0)];
        double[] f = {392.0, 349.23, 311.13, 293.66};
        for (int k = 0; k < 4; k++) brass(o, k * 0.45, k == 3 ? 1.8 : 0.5, f[k], 0.3, r);
        return o;
    }

    private static float[] gong(double len, double f0) {
        float[] o = new float[(int) (RATE * len)];
        double[] ratio = {1, 1.98, 2.76, 3.41, 4.13, 5.4};
        double[] amp = {1, 0.7, 0.55, 0.4, 0.3, 0.2};
        for (int i = 0; i < o.length; i++) {
            double t = (double) i / RATE, v = 0;
            for (int k = 0; k < ratio.length; k++) v += Math.sin(TAU * f0 * ratio[k] * t) * amp[k] * Math.exp(-t * (1.6 + k * 0.9) / len * 2);
            o[i] = (float) (v * 0.3 * Math.min(1, t / 0.01) * Math.min(1, (len - t) / 0.2));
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

    private static void drum(float[] o, Random r, double start, double amp, double pitch) {
        int s = (int) (start * RATE), m = (int) (0.4 * RATE);
        double ph = 0, lp = 0;
        for (int i = 0; i < m && s + i < o.length; i++) {
            if (s + i < 0) continue;
            double t = (double) i / RATE;
            double f = 230 * pitch * (1 + 0.6 * Math.exp(-t * 40));
            ph += f / RATE;
            lp += 0.25 * ((r.nextFloat() - 0.5) * 2 - lp);
            double e = Math.exp(-t * 9) * Math.min(1, t / 0.002);
            o[s + i] += (float) ((Math.sin(TAU * ph) * 0.85 + lp * 1.3 * Math.exp(-t * 35)) * e * amp * 0.5);
        }
    }

    /** A bowed string note, short and driving (the strings' running eighths), added into [o]. */
    private static void stringNote(float[] o, double start, double len, double f, double amp) {
        int s = (int) (start * RATE), m = (int) (len * RATE);
        double ph = 0;
        for (int i = 0; i < m && s + i < o.length; i++) {
            double t = (double) i / RATE;
            ph += f * (1 + 0.004 * Math.sin(TAU * 6 * t)) / RATE;
            double v = 0;
            for (int k = 1; k <= 6; k++) v += Math.sin(TAU * k * ph + k * 0.3) / k;
            double e = Math.min(1, t / 0.015) * Math.exp(-t * 3) * Math.min(1, (len - t) / 0.03);
            o[s + i] += (float) (v * e * amp);
        }
    }

    private static void pad(float[] o, double start, double len, double[] fs, double amp) {
        int s = (int) (start * RATE), m = (int) (len * RATE);
        for (double f : fs) for (double det : new double[]{0.996, 1.004}) {
            double ph = Math.random();
            for (int i = 0; i < m && s + i < o.length; i++) {
                double t = (double) i / RATE;
                ph += f * det / RATE;
                double v = Math.sin(TAU * ph) + 0.35 * Math.sin(TAU * 2 * ph) + 0.15 * Math.sin(TAU * 3 * ph);
                o[s + i] += (float) (v * amp * Math.min(1, t / 0.5) * Math.min(1, (len - t) / 0.5));
            }
        }
    }

    private static void pluck(float[] o, double start, double len, double f, double amp) {
        int s = (int) (start * RATE), m = (int) (len * RATE);
        for (int i = 0; i < m && s + i < o.length; i++) {
            double t = (double) i / RATE;
            double e = Math.exp(-t * 4) * Math.min(1, t / 0.002) * Math.min(1, (len - t) / 0.02);
            double v = Math.sin(TAU * f * t) + 0.45 * Math.sin(TAU * 2 * f * t) * Math.exp(-t * 7) + 0.25 * Math.sin(TAU * 3 * f * t) * Math.exp(-t * 12);
            o[s + i] += (float) (v * e * amp);
        }
    }

    /**
     * The duel: a tolling bell, war drums, low strings driving an ostinato, a choir holding dark chords and horns
     * crying a slow, menacing line over it all (D minor, 96 beats a minute, twelve bars, looped).
     */
    public static short[] hunt() {
        int n = HUNT_SAMPLES;
        float[] o = new float[n * 2];
        Random r = new Random(96);
        double beat = 60.0 / 96, bar = beat * 4, e8 = beat / 2;
        // Dm Dm Bb A | Dm Dm Gm A | Bb C A A
        double[][] chords = {
            {293.66, 349.23, 440.0}, {293.66, 349.23, 440.0}, {233.08, 293.66, 349.23}, {220.0, 277.18, 329.63},
            {293.66, 349.23, 440.0}, {293.66, 349.23, 440.0}, {196.0, 233.08, 293.66}, {220.0, 277.18, 329.63},
            {233.08, 293.66, 349.23}, {261.63, 329.63, 392.0}, {220.0, 277.18, 329.63}, {220.0, 277.18, 329.63}};
        // The horns' line from bar 5: (beat from the start of bar 5, beats long, frequency)
        double[][] mel = {
            {0, 3, 587.33}, {3, 1, 523.25}, {4, 2, 466.16}, {6, 2, 440.0},
            {8, 3, 392.0}, {11, 1, 440.0}, {12, 4, 554.37},
            {16, 3, 587.33}, {19, 1, 698.46}, {20, 3, 659.25}, {23, 1, 587.33},
            {24, 2, 554.37}, {26, 2, 659.25}, {28, 4, 440.0}};
        for (int rep = 0; rep < 2; rep++) {
            double base = rep * 30.0;
            for (int b = 0; b < 12; b++) {
                double t0 = base + b * bar;
                double[] ch = chords[b];
                // The choir: the chord held the whole bar, voiced low
                pad(o, t0, bar + 0.4, new double[]{ch[0], ch[1], ch[2], ch[0] * 2}, 0.016);
                // Low strings drive in eighths on the root with a turn at the end of the bar
                double root = ch[0] < 260 ? ch[0] : ch[0] / 2;
                double[] run = {root, root, root * 2, root, root, root * 1.5, root * 2, root * 1.189};
                for (int k = 0; k < 8; k++) stringNote(o, t0 + k * e8, e8 * 0.85, run[k], k == 0 ? 0.09 : 0.06);
                // Horns stab the downbeat
                for (double f : ch) brass(o, t0, beat * 0.55, f * 0.5 > 190 ? f * 0.5 : f, 0.07, r);
                // War drums: a heavy one on one, answers on the and of two and on four; a roll into each fourth bar
                drum(o, r, t0, 1.1, 0.8);
                drum(o, r, t0 + beat * 1.5, 0.55, 1.0);
                drum(o, r, t0 + beat * 2, 0.7, 0.85);
                drum(o, r, t0 + beat * 3, 0.6, 1.05);
                drum(o, r, t0 + beat * 3.5, 0.45, 1.15);
                if (b % 4 == 3) for (int k = 0; k < 8; k++) drum(o, r, t0 + beat * 2 + k * beat / 4, 0.25 + k * 0.07, 1.25);
                // A bell tolls at the head of every four bars
                if (b % 4 == 0) { float[] g = gong(3.2, 146.83); int s0 = (int) (t0 * RATE); for (int i = 0; i < g.length && s0 + i < o.length; i++) o[s0 + i] += g[i] * 0.55f; }
            }
            double mStart = base + 4 * bar;
            for (double[] m : mel) {
                double st = mStart + m[0] * beat;
                if (st >= base + 30.0) continue;
                brass(o, st, m[1] * beat * 0.97, m[2], 0.14, r);
                brass(o, st, m[1] * beat * 0.97, m[2] * 0.5 > 190 ? m[2] * 0.5 : m[2], 0.08, r);
            }
        }
        return finish(o, n, 0.13);
    }

    /** The courtyard before the fight: wind over the battlements, fires crackling, a low drone, a far bell, crows. */
    public static short[] calm() {
        int n = CALM_SAMPLES;
        float[] o = new float[n * 2];
        Random r = new Random(24);
        // Wind: noise through a slowly opening and closing filter
        double lp = 0, lp2 = 0;
        for (int i = 0; i < o.length; i++) {
            double t = (double) i / RATE;
            double gust = 0.45 + 0.35 * Math.sin(TAU * t / 12.0) + 0.2 * Math.sin(TAU * t / 4.3 + 1);
            double k = 0.02 + 0.05 * gust;
            lp += k * ((r.nextFloat() - 0.5) * 2 - lp); lp2 += k * (lp - lp2);
            o[i] += (float) ((lp - lp2 * 0.6) * 1.4 * gust);
        }
        for (int rep = 0; rep < 2; rep++) {
            double base = rep * 24.0;
            // A low drone: D and A, barely moving
            pad(o, base, 12.4, new double[]{293.66, 440.0}, 0.012);
            pad(o, base + 12.0, 12.4, new double[]{293.66, 466.16}, 0.012);
            // Fires crackling near
            float[] cr = crackle(r, 24.0, 9, 0.12);
            int s0 = (int) (base * RATE);
            for (int i = 0; i < cr.length && s0 + i < o.length; i++) o[s0 + i] += cr[i];
            // A far bell, twice
            for (double bt : new double[]{3.0, 15.0}) { float[] g = gong(5.0, 196.0); int s1 = (int) ((base + bt) * RATE); for (int i = 0; i < g.length && s1 + i < o.length; i++) o[s1 + i] += g[i] * 0.22f; }
            // Crows
            caw(o, r, base + 7.5, 0.035);
            caw(o, r, base + 19.2, 0.03);
        }
        return finish(o, n, 0.06);
    }

    private static short[] finish(float[] o, int n, double rmsWanted) {
        highPass(o, 200);
        float[] loop = new float[n];
        System.arraycopy(o, n, loop, 0, n);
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
