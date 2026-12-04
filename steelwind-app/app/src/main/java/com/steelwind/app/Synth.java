package com.steelwind.app;

import java.util.Random;

/**
 * Steelwind's sounds, made from scratch: steel on steel, blades through the air, a bell and a gong, and two pieces
 * of music (a calm one for the menus, drums and plucked strings for the fight). Everything is kept above about
 * 220 Hz, where a phone's speaker plays cleanly (deeper notes only make a small speaker buzz and crackle).
 */
public final class Synth {
    public static final int RATE = 22050;
    /** Each piece of music is 16 seconds, looped. */
    public static final int MUSIC_SAMPLES = RATE * 16;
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

    /** The fight: hand drums, a pulsing drone and a plucked-string line in a minor pentatonic scale (16 s, looped). */
    public static short[] battle() {
        int n = MUSIC_SAMPLES;
        float[] o = new float[n * 2];
        Random r = new Random(5);
        // (120 beats a minute: exactly 8 bars in the 16 seconds, so the loop joins on the beat)
        double beat = 0.5;
        // D minor pentatonic, kept up where a phone speaker sings
        double[] scale = {293.6875, 349.25, 392.0, 440.0, 523.25, 587.3125, 698.4375, 784.0};
        int[] line = {0, 2, 3, 2, 4, 3, 2, 0, 1, 2, 3, 5, 4, 3, 2, 3, 0, 2, 3, 4, 5, 4, 3, 2, 1, 0, 1, 2, 3, 2, 1, 0};
        int bars = 16;
        for (int b = 0; b < bars; b++) {
            double t0 = b * beat * 4;
            // Drums: a big beat, two light ones, an off-beat
            drum(o, r, t0, 0.9, 1.0);
            drum(o, r, t0 + beat * 1.5, 0.45, 1.25);
            drum(o, r, t0 + beat * 2, 0.7, 1.0);
            drum(o, r, t0 + beat * 3, 0.4, 1.3);
            drum(o, r, t0 + beat * 3.5, 0.35, 1.3);
            // Strings: two notes a beat, gaps now and then
            for (int k = 0; k < 8; k++) {
                int idx = line[(b * 8 + k) % line.length];
                if ((b * 8 + k) % 7 == 6) continue;
                pluck(o, t0 + k * beat / 2, beat * 0.9, scale[idx], k % 2 == 0 ? 0.13 : 0.09);
            }
            // Drone: the root and fifth, swelling with each bar
            for (int i = (int) (t0 * RATE); i < (int) ((t0 + beat * 4) * RATE) && i < o.length; i++) {
                double t = (double) i / RATE, u = (t - t0) / (beat * 4);
                double v = Math.sin(TAU * 293.6875 * t) * 0.5 + Math.sin(TAU * 440 * t) * 0.35 + Math.sin(TAU * 587.3125 * t) * 0.2;
                o[i] += (float) (v * 0.05 * (0.6 + 0.4 * Math.sin(Math.PI * u)));
            }
        }
        return finish(o, n, 0.12);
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
