package com.steelwind.app;

import static com.steelwind.app.Anim.*;

import java.util.ArrayList;

/**
 * Ren's techniques beyond the first handful, each strung together from single blows: a horizontal cut, a cut down,
 * a rising cut, a heavy overhead, a quick draw, thrusts high and low, a sweep, a grab, a blade of wind, a leaping
 * blow, a diving thrust. Each blow has its wind-up, the moment it lands (where Duel resolves it) and its
 * follow-through, and the animation and the fight are built from the same numbers, so they always agree.
 */
final class Moves {
    private Moves() {}

    // Kinds of single blow
    static final int CUT = 0, DOWN = 1, UP = 2, HEAVY = 3, DRAW = 4, THRUST = 5, LOW_THRUST = 6, SWEEP = 7, GRAB = 8,
        WIND = 9, LEAP = 10, DIVE = 11;

    // For each: two wind-up poses, the pose as it lands and how it gets there, the follow-through
    private static final int[][] SEG = {
        {R_BACK, R_BACK_A, R_FLAT, IN | RAW, R_FLAT_F},
        {R_HIGH, R_HIGH, R_LOW, IN, R_LOW_F},
        {R_RISE_W, R_RISE_W_A, R_RISE_E, IN | RAW, R_RISE_F},
        {R_HIGH_DEEP, R_HIGH_DEEP_A, R_LOW_H, IN | RAW, R_LOW_H_F},
        {R_IAI, R_IAI, R_IAI_X, IN, R_IAI_F},
        {R_THRUST_W, R_THRUST_WA, R_THRUST_X, IN, R_THRUST_F},
        {R_TLOW_W, R_TLOW_WA, R_TLOW_X, IN, R_TLOW_F},
        {R_SWEEP_W, R_SWEEP_WA, R_SWEEP_E, IN, R_SWEEP_F},
        {R_GRAB_W, R_GRAB_W, R_GRAB_X, IN, R_GRAB_X},
        {R_ARC_W, R_ARC_WA, R_ARC_X, IN | RAW, R_ARC_F},
        {R_AIR, R_AIR_A, R_LOW_H, IN | RAW, R_LOW_H_F},
        {R_AIR, R_DIVE_T, R_THRUST_X, IN, R_THRUST_F},
    };

    /** A technique being put together, blow by blow. */
    private static final class B {
        final float[] k = new float[3 * 120];
        int kn;
        final ArrayList<Duel.Strike> strikes = new ArrayList<>();
        final float[] ln = new float[3 * 8];
        int lnn;
        float t;
        int last;
        float spinFrom = -1, spinTo, blurFrom = -1, blurTo, leapFrom = -1, leapTo, leapHeight;

        B() { key(0, R_STANCE, SMOOTH); }

        B key(float at, int pose, int ease) {
            k[kn++] = at; k[kn++] = pose; k[kn++] = ease;
            last = pose;
            return this;
        }

        /** Stays still a while. */
        B hold(float d) { t += d; return key(t, last, SMOOTH); }

        B gap(float d) { t += d; return this; }

        B lunge(float from, float to, float dist) {
            if (lnn < ln.length) { ln[lnn++] = from; ln[lnn++] = to; ln[lnn++] = dist; }
            return this;
        }

        /** A blow wound up over [wind] seconds from now (closing [dist] as it comes), then its follow-through. */
        B blow(int kind, float wind, float dist) { return blow(kind, wind, 0, dist); }

        /** The same, held still at the top for [hold] seconds before it falls. */
        B blow(int kind, float wind, float hold, float dist) {
            float s0 = t;
            int[] sg = SEG[kind];
            key(s0 + 0.55f * wind, sg[0], SMOOTH);
            key(s0 + 0.85f * wind, sg[1], OUT);
            if (hold > 0) key(s0 + 0.85f * wind + hold, sg[1], SMOOTH);
            float at = s0 + wind + hold;
            key(at, sg[2], sg[3]);
            key(at + 0.1f, sg[4], OUT);
            if (dist != 0) lunge(at - 0.55f * wind, at - 0.04f, dist);
            strikes.add(strike(kind, at));
            t = at + 0.1f;
            return this;
        }

        /** A leap into the air and down onto you: [kind] LEAP (a heavy blow) or DIVE (a thrust from above). */
        B leap(int kind, float wind, float dist, float height) {
            float s0 = t;
            int[] sg = SEG[kind];
            key(s0 + 0.3f * wind, R_CROUCH, SMOOTH);
            key(s0 + 0.55f * wind, sg[0], OUT);
            key(s0 + 0.85f * wind, sg[1], SMOOTH);
            float at = s0 + wind;
            key(at, sg[2], sg[3]);
            key(at + 0.1f, sg[4], OUT);
            leapFrom = s0 + 0.35f * wind; leapTo = at; leapHeight = height;
            lunge(s0 + 0.35f * wind, at - 0.05f, dist);
            blurFrom = s0 + 0.35f * wind; blurTo = at + 0.05f;
            strikes.add(strike(kind, at));
            t = at + 0.1f;
            return this;
        }

        /** Turns her round through the last blow's wind-up (she spins on the spot). */
        B spin() {
            float at = strikes.get(strikes.size() - 1).t;
            spinFrom = at - 0.42f; spinTo = at - 0.17f;
            return this;
        }

        /** Afterimages through the last blow's approach. */
        B blur() {
            float at = strikes.get(strikes.size() - 1).t;
            blurFrom = at - 0.5f; blurTo = at + 0.06f;
            return this;
        }

        /** Makes the last blow a heavy one (it staggers her when deflected). */
        B heavy() {
            Duel.Strike s = strikes.remove(strikes.size() - 1);
            strikes.add(new Duel.Strike(s.t, Duel.HEAVY, Math.max(s.range, 160), Math.max(s.dmg, 22), Math.max(s.post, 26), Math.max(s.dpost, 18), true));
            return this;
        }

        Duel.Move done(int id, float recover, float cooldown, String name, String tip) {
            key(t + 0.15f, last, SMOOTH);
            float dur = t + recover;
            key(dur, R_STANCE, SMOOTH);
            float first = strikes.get(0).t;
            float[] lunges = new float[lnn];
            System.arraycopy(ln, 0, lunges, 0, lnn);
            Duel.Move m = new Duel.Move(id, dur, Math.max(0.2f, first - 0.3f), cooldown, lunges, strikes.toArray(new Duel.Strike[0]));
            m.named(name, tip);
            m.spinFrom = spinFrom; m.spinTo = spinTo;
            m.blurFrom = blurFrom; m.blurTo = blurTo;
            m.leapFrom = leapFrom; m.leapTo = leapTo; m.leapHeight = leapHeight;
            float[] v = new float[kn];
            System.arraycopy(k, 0, v, 0, kn);
            Anim.MOVE[id] = new Anim.Line(v);
            Duel.MOVE[id] = m;
            return m;
        }
    }

    private static Duel.Strike strike(int kind, float t) {
        switch (kind) {
            case HEAVY: return new Duel.Strike(t, Duel.HEAVY, 165, 24, 28, 20, true);
            case DRAW: return new Duel.Strike(t, Duel.NORMAL, 165, 16, 18, 12, false);
            case THRUST: case DIVE: return new Duel.Strike(t, Duel.THRUST, 150, 26, 0, 22, true);
            case LOW_THRUST: return new Duel.Strike(t, Duel.THRUST, 160, 24, 0, 22, true);
            case SWEEP: return new Duel.Strike(t, Duel.SWEEP, 195, 22, 0, 0, false);
            case GRAB: return new Duel.Strike(t, Duel.GRAB, 125, 30, 0, 0, false);
            case WIND: return new Duel.Strike(t, Duel.WAVE, 2000, 14, 14, 9, false);
            case LEAP: return new Duel.Strike(t, Duel.HEAVY, 145, 28, 30, 24, true);
            default: return new Duel.Strike(t, Duel.NORMAL, 150, 13, 15, 10, false);
        }
    }

    static void build() {
        // ----- cuts, all to be deflected
        new B().blow(HEAVY, 0.6f, 0.75f, 40).done(Duel.M_DELAY, 0.6f, 5,
            "Delayed cut", "She holds it high... wait, then DEFLECT").uses(1.2f, 0, 0, 1.2f, 0, 0);
        new B().blow(CUT, 0.72f, 60).spin().heavy().done(Duel.M_WHIRL, 0.6f, 5,
            "Whirlwind", "She spins: DEFLECT as she comes round").uses(1, 0, 0, 1.4f, 0, 0);
        new B().key(0.35f, R_IAI, SMOOTH).hold(0.8f).blow(DRAW, 0.16f, 230).blur().done(Duel.M_IAI, 0.7f, 5,
            "Quick draw", "Still as stone, then a flash: DEFLECT the moment she moves").uses(0.6f, 1.6f, 0.8f, 0.6f, 1.6f, 0.8f);
        new B().blow(DOWN, 0.5f, 40).gap(0.08f).blow(UP, 0.36f, 30).done(Duel.M_LOWHIGH, 0.55f, 4,
            "Low and rising", "Down, then up from below: DEFLECT both").uses(1.4f, 0, 0, 1.4f, 0, 0);
        new B().blow(UP, 0.5f, 40).gap(0.1f).blow(HEAVY, 0.48f, 40).done(Duel.M_CRESCENT, 0.6f, 5,
            "Crescent", "Rising, then crashing down: DEFLECT both").uses(1, 0, 0, 1.3f, 0, 0);
        new B().blow(CUT, 0.42f, 50).blow(DOWN, 0.28f, 0).blow(CUT, 0.3f, 20).blow(DOWN, 0.28f, 30)
            .gap(0.14f).blow(HEAVY, 0.45f, 50).done(Duel.M_HURRICANE, 0.7f, 7,
            "Hurricane", "Five blows, the last heavy: DEFLECT every one").uses(0, 0, 0, 1.6f, 0, 0);
        new B().blow(WIND, 0.5f, 0).gap(0.25f).blow(WIND, 0.42f, 0).done(Duel.M_TWINWAVE, 0.55f, 6,
            "Twin wind blades", "Two blades of wind: DEFLECT each as it reaches you").uses(0, 0, 0, 0, 1.4f, 2.2f);
        new B().blow(UP, 0.5f, 40).blow(DOWN, 0.28f, 0).blow(UP, 0.3f, 30).done(Duel.M_RISING3, 0.55f, 5,
            "Rising flurry", "Up, down, up: DEFLECT all three").uses(1, 0, 0, 1.2f, 0, 0);
        new B().leap(LEAP, 0.9f, 380, 160).gap(0.12f).blow(CUT, 0.36f, 30).done(Duel.M_LEAP2, 0.6f, 6,
            "Leaping twin", "From the air, then a cut: DEFLECT both").uses(0, 1, 0.6f, 0, 1.4f, 1);

        // ----- thrusts: step into them (DODGE toward her)
        new B().key(0.25f, R_DASH, SMOOTH).blow(THRUST, 0.75f, 420).blur().done(Duel.M_LUNGE_T, 0.6f, 6,
            "Red warning: lunging thrust", "From afar: DODGE toward her as she arrives (Mikiri)").uses(0, 1.5f, 2, 0, 1.5f, 2)
            .maxRange = 760;
        new B().blow(THRUST, 0.6f, 0.6f, 200).done(Duel.M_DELAY_T, 0.6f, 6,
            "Red warning: delayed thrust", "She waits... DODGE toward her as it comes").uses(0.8f, 1, 0, 0.8f, 1, 0);
        new B().blow(CUT, 0.45f, 50).blow(DOWN, 0.3f, 0).gap(0.12f).blow(THRUST, 0.5f, 150).done(Duel.M_CUTS_T, 0.6f, 6,
            "Red warning: cuts into a thrust", "DEFLECT the cuts, then DODGE toward her").uses(1, 0, 0, 1.4f, 0, 0);
        new B().blow(LOW_THRUST, 0.75f, 220).done(Duel.M_LOW_T, 0.6f, 6,
            "Red warning: low thrust", "At your legs: DODGE toward her").uses(0.8f, 1, 0, 0.8f, 1, 0);
        new B().leap(DIVE, 1.0f, 420, 150).done(Duel.M_DIVE_T, 0.6f, 7,
            "Red warning: diving thrust", "From the air: DODGE toward her as she comes down").uses(0, 0, 0, 0, 1.6f, 1);

        // ----- sweeps: jump them
        new B().blow(SWEEP, 0.82f, 80).gap(0.55f).blow(SWEEP, 0.45f, 40).done(Duel.M_SWEEP2, 0.6f, 7,
            "Red warning: double sweep", "JUMP, land, and JUMP again").uses(0, 0, 0, 1.4f, 0, 0);
        new B().blow(SWEEP, 0.8f, 90).spin().done(Duel.M_SPIN_S, 0.6f, 6,
            "Red warning: spinning sweep", "She spins low: JUMP").uses(0.8f, 0, 0, 1.2f, 0, 0);
        new B().blow(CUT, 0.45f, 50).blow(DOWN, 0.3f, 0).gap(0.12f).blow(SWEEP, 0.5f, 60).done(Duel.M_CUTS_S, 0.6f, 6,
            "Red warning: cuts into a sweep", "DEFLECT the cuts, then JUMP").uses(1, 0, 0, 1.4f, 0, 0);
        new B().key(0.25f, R_DASH, SMOOTH).blow(SWEEP, 0.8f, 380).blur().done(Duel.M_SLIDE_S, 0.7f, 6,
            "Red warning: sliding sweep", "She slides in low from afar: JUMP").uses(0, 1.2f, 1.4f, 0, 1.2f, 1.4f).maxRange = 720;

        // ----- grabs, and a mix of the two
        new B().blow(CUT, 0.45f, 50).gap(0.1f).blow(GRAB, 0.5f, 100).done(Duel.M_CUTS_G, 0.7f, 7,
            "Red warning: cut into a grab", "DEFLECT the cut, then DODGE away").uses(0, 0, 0, 1.2f, 0, 0);
        new B().blow(THRUST, 0.7f, 200).gap(0.35f).blow(SWEEP, 0.5f, 40).done(Duel.M_MIXUP, 0.6f, 7,
            "Red warning: thrust, then sweep", "DODGE toward her. Miss that and a sweep follows: JUMP").uses(0, 0, 0, 1, 1, 0);

        // ----- Stormfall: up into the air, three seconds of lightning gathering on the blade, then down on you
        float[] keys = {0, R_STANCE, SMOOTH, 0.42f, R_CROUCH, SMOOTH, 0.85f, R_HOVER, OUT, 1.25f, R_CHARGE, SMOOTH,
            3.95f, R_CHARGE, SMOOTH, 4.08f, R_HIGH_DEEP_A, OUT, 4.2f, R_LOW_H, IN | RAW, 4.35f, R_LOW_H_F, OUT,
            5.0f, R_LOW_H_F, SMOOTH, 5.5f, R_STANCE, SMOOTH};
        Anim.MOVE[Duel.M_STORM] = new Anim.Line(keys);
        Duel.Strike fall = new Duel.Strike(4.2f, Duel.HOLD, 340, 100, 45, 0, true);
        fall.warnAt = 0.9f;
        Duel.Move storm = new Duel.Move(Duel.M_STORM, 5.5f, 0.5f, 30, new float[0], fall)
            .named("Stormfall", "HOLD GUARD until she lands. Nothing else saves you").uses(0.5f, 0.5f, 0.5f, 0.9f, 0.9f, 0.9f);
        storm.leapFrom = 0.45f; storm.riseTo = 0.85f; storm.diveAt = 4.0f; storm.leapTo = 4.2f;
        storm.blurFrom = 4.0f; storm.blurTo = 4.25f;
        storm.fixed = true;
        Duel.MOVE[Duel.M_STORM] = storm;
    }
}
