package com.starwake.app;

import java.util.Random;

/**
 * Starwake's sounds, made from scratch (no recordings): the effects and a looping soundtrack. Everything is kept
 * above about 220 Hz, where a phone's speaker plays cleanly (deeper notes only make a small speaker buzz and
 * crackle), and well below full scale.
 */
public final class Synth {
    public static final int RATE = 22050;
    /** The soundtrack's length in samples (8 bars of 2 seconds). */
    public static final int MUSIC_SAMPLES = RATE * 16;
    private static final double TAU = Math.PI * 2;

    private Synth() {}

    /** Sound effect [id] (World.S_*). */
    public static short[] sfx(int id) {
        Random r = new Random(7 + id);
        float[] o;
        switch (id) {
            case World.S_SHOT: {
                o = new float[(int) (RATE * 0.07)];
                double ph = 0;
                for (int i = 0; i < o.length; i++) {
                    double t = (double) i / RATE, f = 700 + 900 * Math.exp(-t * 45);
                    ph += f / RATE;
                    double v = Math.sin(TAU * ph) + 0.33 * Math.sin(3 * TAU * ph) + 0.2 * Math.sin(5 * TAU * ph);
                    o[i] = (float) (v * env(t, 0.002, 0.055) * 0.5);
                }
                break;
            }
            case World.S_HIT: {
                o = noise(r, 0.05, 0.03);
                highPass(o, 1400);
                break;
            }
            case World.S_POP: o = boom(r, 0.32, 3500, 600, 520); break;
            case World.S_BOOM: o = boom(r, 0.6, 3000, 450, 420); break;
            case World.S_BIGBOOM: o = boom(r, 1.3, 2600, 320, 330); break;
            case World.S_POWER: {
                o = new float[(int) (RATE * 0.32)];
                double[] notes = {659.25, 880, 1318.5};
                for (int i = 0; i < o.length; i++) {
                    double t = (double) i / RATE;
                    int k = Math.min(2, (int) (t / 0.075));
                    double tt = t - k * 0.075, f = notes[k];
                    double v = Math.sin(TAU * f * t) + 0.3 * Math.sin(TAU * 2 * f * t);
                    o[i] = (float) (v * env(tt, 0.003, k == 2 ? 0.22 : 0.07) * 0.45);
                }
                break;
            }
            case World.S_HURT: {
                o = new float[(int) (RATE * 0.34)];
                double ph = 0;
                for (int i = 0; i < o.length; i++) {
                    double t = (double) i / RATE, f = 260 + 500 * Math.exp(-t * 9);
                    ph += f / RATE;
                    double v = Math.sin(TAU * ph) + 0.4 * Math.sin(2 * TAU * ph) + 0.25 * Math.sin(3 * TAU * ph) + (r.nextFloat() - 0.5) * 0.5;
                    o[i] = (float) (v * env(t, 0.003, 0.3) * 0.5);
                }
                break;
            }
            case World.S_BOMB: {
                float[] whoosh = noise(r, 0.5, 0.45);
                for (int i = 0; i < whoosh.length; i++) { double t = (double) i / RATE; whoosh[i] *= (float) Math.min(1, t / 0.4); }
                lowPass(whoosh, 2500);
                float[] b = boom(r, 1.1, 2800, 350, 330);
                o = new float[(int) (RATE * 1.5)];
                for (int i = 0; i < whoosh.length; i++) o[i] += whoosh[i] * 0.6f;
                int off = (int) (RATE * 0.38);
                for (int i = 0; i < b.length && off + i < o.length; i++) o[off + i] += b[i];
                break;
            }
            case World.S_ALARM: {
                o = new float[(int) (RATE * 1.3)];
                for (int i = 0; i < o.length; i++) {
                    double t = (double) i / RATE;
                    int k = (int) (t / 0.16);
                    double f = k % 2 == 0 ? 880 : 660, tt = t - k * 0.16;
                    double v = Math.sin(TAU * f * t) + 0.3 * Math.sin(TAU * 3 * f * t);
                    o[i] = (float) (v * env(tt, 0.005, 0.14) * 0.4 * Math.min(1, (1.3 - t) / 0.1));
                }
                break;
            }
            case World.S_SHARD: {
                o = new float[(int) (RATE * 0.09)];
                for (int i = 0; i < o.length; i++) {
                    double t = (double) i / RATE;
                    o[i] = (float) ((Math.sin(TAU * 1760 * t) + 0.6 * Math.sin(TAU * 2637 * t)) * env(t, 0.002, 0.08) * 0.35);
                }
                break;
            }
            default: { // S_LASER
                o = new float[(int) (RATE * 0.6)];
                double ph = 0;
                for (int i = 0; i < o.length; i++) {
                    double t = (double) i / RATE, f = 520 + 60 * Math.sin(TAU * 30 * t);
                    ph += f / RATE;
                    double v = Math.sin(TAU * ph) + 0.5 * Math.sin(2 * TAU * ph) + 0.3 * Math.sin(3 * TAU * ph) + (r.nextFloat() - 0.5) * 0.3;
                    o[i] = (float) (v * env(t, 0.01, 0.55) * 0.4);
                }
            }
        }
        highPass(o, 220);
        return toShort(o, 0.7f);
    }

    /** An explosion: noise darkening as it fades, with a falling tone under it (kept above the speaker's floor). */
    private static float[] boom(Random r, double len, double cut0, double cut1, double tone0) {
        float[] o = new float[(int) (RATE * len)];
        double lp = 0, ph = 0;
        for (int i = 0; i < o.length; i++) {
            double t = (double) i / RATE, u = t / len;
            double cut = cut1 + (cut0 - cut1) * Math.exp(-u * 4);
            double k = 1 - Math.exp(-TAU * cut / RATE);
            lp += k * ((r.nextFloat() - 0.5) * 2 - lp);
            double f = 230 + (tone0 - 230) * Math.exp(-u * 3);
            ph += f / RATE;
            double e = env(t, 0.004, len * 0.9);
            o[i] = (float) ((lp * 1.6 + 0.35 * Math.sin(TAU * ph)) * e);
        }
        return o;
    }

    private static float[] noise(Random r, double len, double decay) {
        float[] o = new float[(int) (RATE * len)];
        for (int i = 0; i < o.length; i++) {
            double t = (double) i / RATE;
            o[i] = (float) ((r.nextFloat() - 0.5) * 2 * env(t, 0.002, decay));
        }
        return o;
    }

    /** A quick rise and a smooth fall over [len] seconds. */
    private static double env(double t, double attack, double len) {
        if (t < attack) return t / attack;
        double u = (t - attack) / Math.max(1e-4, len - attack);
        if (u >= 1) return 0;
        return Math.pow(1 - u, 2.2);
    }

    // ---------------------------------------------------------------- the soundtrack

    /**
     * A looping soundtrack: 8 bars at 120 beats a minute (16 seconds), a minor chord sequence with a pulsing low line
     * (an octave higher than usual, for a phone's speaker), a soft pad and a bright arpeggio over it.
     */
    public static short[] music() {
        int bars = 8;
        double beat = 0.5, bar = beat * 4;
        int n = MUSIC_SAMPLES;
        // (Made twice over and the second kept: the filters have settled by then, so the loop joins without a seam)
        float[] o = new float[n * 2];
        // Am  F  C  G  Am  F  G  E (as root frequencies an octave up for the low line)
        double[][] chords = {
            {220.00, 261.63, 329.63}, {174.61, 220.00, 261.63}, {261.63, 329.63, 392.00}, {196.00, 246.94, 293.66},
            {220.00, 261.63, 329.63}, {174.61, 220.00, 261.63}, {196.00, 246.94, 293.66}, {164.81, 207.65, 246.94}};
        Random r = new Random(11);
        float[] hat = new float[n * 2];
        for (int b = 0; b < bars * 2; b++) {
            double[] ch = chords[b % bars];
            double t0 = b * bar;
            // Low line: the root, an octave up, on every eighth
            for (int e = 0; e < 8; e++) {
                double st = t0 + e * beat / 2;
                double f = ch[0] * 2 > 500 ? ch[0] : ch[0] * 2;
                note(o, st, beat / 2 * 0.9, f, 0.16, 3);
            }
            // Pad: the chord, soft and long
            for (double f : ch) note(o, t0, bar, f * 2, 0.05, 1);
            // Arpeggio: sixteenths up and down the chord, two octaves up
            int[] seq = {0, 1, 2, 1, 0, 1, 2, 1, 0, 1, 2, 1, 0, 2, 1, 2};
            for (int s = 0; s < 16; s++) {
                double f = ch[seq[s]] * 4;
                note(o, t0 + s * beat / 4, beat / 4 * 0.85, f, 0.06, 2);
            }
            // Hats on the off-beats
            for (int e = 0; e < 8; e++) {
                if (e % 2 == 0) continue;
                int st = (int) ((t0 + e * beat / 2) * RATE);
                for (int i = 0; i < RATE * 0.04 && st + i < 2 * n; i++) hat[st + i] += (float) ((r.nextFloat() - 0.5) * 2 * Math.pow(1 - i / (RATE * 0.04), 3) * 0.12);
            }
        }
        highPass(hat, 5000);
        for (int i = 0; i < 2 * n; i++) o[i] += hat[i];
        highPass(o, 200);
        float[] loop = new float[n];
        System.arraycopy(o, n, loop, 0, n);
        // A level that leaves room for the effects over it
        double sum = 0;
        for (float v : loop) sum += v * (double) v;
        double rms = Math.sqrt(sum / n), g = 0.11 / (rms + 1e-9);
        for (int i = 0; i < n; i++) loop[i] = (float) Math.tanh(loop[i] * g * 1.2) * 0.8f;
        return toShort(loop, 1f);
    }

    /** A note into [o]: [shape] 1 pad (soft), 2 bell (bright, quick), 3 pluck (the low line). */
    private static void note(float[] o, double start, double len, double f, double amp, int shape) {
        int s = (int) (start * RATE), m = (int) (len * RATE);
        for (int i = 0; i < m && s + i < o.length; i++) {
            double t = (double) i / RATE;
            double v;
            if (shape == 1) {
                double e = Math.min(1, t / 0.25) * Math.min(1, (len - t) / 0.3);
                v = (Math.sin(TAU * f * t) + 0.5 * Math.sin(TAU * f * 1.003 * t) + 0.25 * Math.sin(TAU * 2 * f * t)) * Math.max(0, e);
            } else if (shape == 2) {
                double e = Math.exp(-t * 18) * Math.min(1, t / 0.003) * Math.max(0, Math.min(1, (len - t) / 0.012));
                v = (Math.sin(TAU * f * t) + 0.25 * Math.sin(TAU * 3 * f * t)) * e;
            } else {
                double e = Math.exp(-t * 7) * Math.min(1, t / 0.004) * Math.min(1, (len - t) / 0.01);
                v = (Math.sin(TAU * f * t) + 0.45 * Math.sin(TAU * 2 * f * t) + 0.2 * Math.sin(TAU * 3 * f * t)) * Math.max(0, e);
            }
            o[s + i] += (float) (v * amp);
        }
    }

    // ---------------------------------------------------------------- filters

    /** Takes away what's below [hz] (two passes of a second-order filter: a steep cut). */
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

    /** To 16-bit, its loudest point at [peak] of full scale (and a short fade at each end, so no clicks). */
    private static short[] toShort(float[] x, float peak) {
        float max = 1e-6f;
        for (float v : x) max = Math.max(max, Math.abs(v));
        float g = Math.min(peak / max, 8f);
        if (peak >= 1f) g = 1f; // (the soundtrack is levelled already)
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
