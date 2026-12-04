package com.steelwind.app;

/**
 * A master of the sword playing the Wanderer, for "Watch it done": reads each of Ren's techniques and answers it as
 * it should be answered, at the right moment, through the same buttons a player has, and says what it's doing and
 * why (a short title and a line, for the screen).
 */
public final class Master {
    private final Duel d;

    /** What's happening and what to do about it (shown on screen), and when it was said (fight time). */
    public String title = "", line = "";
    public float saidAt = -10;
    private int saidPri;

    /** The button pressed last (Controls.*) and when (fight time), and whether guard is being held, for the picture. */
    public int pressed = -1;
    public float pressedAt = -10;

    private int announced = -1;
    private int answered = -1;
    private int cutsThisOpening;
    private boolean wasOpen, queued;
    private float waveAnswered = -10;
    private int lastPhase = 1;

    public Master(Duel d) { this.d = d; }

    private void say(int pri, String t, String l) {
        if (t.equals(title) && l.equals(line)) return;
        // (A less pressing line waits a moment, so each line can be read, but never long: it has to keep up)
        if (pri < saidPri && d.time - saidAt < 0.7f) return;
        title = t; line = l; saidAt = d.time; saidPri = pri;
    }

    private void press(int button) {
        pressed = button;
        pressedAt = d.time;
        switch (button) {
            case Controls.ATTACK: d.pressAttack(); break;
            case Controls.GUARD: d.pressGuard(); break;
            case Controls.DODGE: d.pressDodge(); break;
            case Controls.JUMP: d.pressJump(); break;
            case Controls.HEAL: d.pressHeal(); break;
        }
    }

    /** One frame's worth of thinking: called just before the fight moves on. */
    public void step() {
        Duel.Fighter p = d.p, b = d.b;
        d.moveX = 0;
        d.guardHeld = false;
        float dist = Math.abs(b.x - p.x), toward = Math.signum(b.x - p.x);
        if (toward == 0) toward = 1;

        if (b.state == Duel.B_INTRO) { say(1, "Ren, Warden of the Pass", "Watch her blade. Every blow has its answer"); return; }
        if (p.state == Duel.P_FALLING) {
            say(9, "Fallen", "REVIVE: you can rise again once a fight");
            if (p.stateT > 0.8f) d.chooseRevive();
            return;
        }
        if (p.state == Duel.P_REVIVE) { say(8, "Risen again", "Half your health back. Steady now"); return; }
        if (p.state == Duel.P_DEAD || d.over || b.state == Duel.B_DEAD) {
            if (d.won) say(9, "Warden felled", "Deflect, answer the red warnings, finish her. Twice");
            return;
        }
        if (d.phase != lastPhase) { lastPhase = d.phase; announced = -1; }
        if (b.state == Duel.B_PHASE) { say(7, "Storm stance", "Her second life: faster, with new techniques"); return; }

        // Her posture is broken: the finishing strike
        if (b.state == Duel.B_BROKEN) {
            say(8, "Her posture is broken", "ATTACK now: the finishing strike");
            if (dist > 230) d.moveX = toward;
            else if (p.state == Duel.P_IDLE || p.state == Duel.P_GUARD || p.state == Duel.P_STUN) press(Controls.ATTACK);
            return;
        }

        // In the air after jumping her sweep: stamp down on her
        if (p.state == Duel.P_AIR && d.time - d.sweepJumpT < 0.5f) {
            say(6, "Sweep jumped", "ATTACK in the air: stamp on her blade");
            press(Controls.ATTACK);
            return;
        }

        // Her techniques, each with its answer
        float nextIn = 9;
        if (b.state == Duel.B_ATTACK && d.move >= 0) {
            Duel.Move m = Duel.MOVE[d.move];
            if (d.moveSerial != announced) { announced = d.moveSerial; announce(d.move); }
            if (d.strikeIdx < m.strikes.length) {
                Duel.Strike s = m.strikes[d.strikeIdx];
                float toImpact = (s.t - d.moveT) / d.moveSpeed;
                nextIn = toImpact;
                int key = d.moveSerial * 16 + d.strikeIdx;
                if (key != answered) {
                    switch (s.kind) {
                        case Duel.NORMAL:
                        case Duel.HEAVY:
                            if (toImpact <= 0.07f && canGuard()) { press(Controls.GUARD); answered = key; }
                            break;
                        case Duel.SWEEP:
                            if (toImpact <= 0.3f && canMove()) { press(Controls.JUMP); answered = key; }
                            // (Caught mid-cut, a jump can't come out of it: dodge back out of its reach instead)
                            else if (toImpact <= 0.3f && d.p.state == Duel.P_ATTACK) { d.moveX = -toward; press(Controls.DODGE); answered = key; }
                            break;
                        case Duel.THRUST:
                            if (toImpact <= 0.2f && canMove()) { d.moveX = toward; press(Controls.DODGE); answered = key; }
                            break;
                        case Duel.GRAB:
                            if (toImpact <= 0.16f && canMove()) { d.moveX = -toward; press(Controls.DODGE); answered = key; }
                            break;
                        default:
                            break;
                    }
                }
            } else nextIn = (m.dur - d.moveT) / d.moveSpeed + 0.2f;
        }
        // Her blade of wind, flying in
        if (d.waveOn && (d.waveX - p.x) * d.waveDir < 0) {
            float toWave = Math.abs(d.waveX - p.x) / (560 * d.moveSpeed);
            nextIn = Math.min(nextIn, toWave);
            if (toWave <= 0.07f && d.time - waveAnswered > 0.5f && canGuard()) {
                press(Controls.GUARD);
                waveAnswered = d.time;
            }
        }

        // Openings: strike, but never so long that she can deflect you and answer
        boolean staggered = b.state == Duel.B_STAGGER && d.staggerFor - b.stateT > 0.3f;
        boolean open = staggered || b.state == Duel.B_FLINCH || b.state == Duel.B_IDLE
            || b.state == Duel.B_ATTACK && nextIn > 0.6f && d.strikeIdx >= Duel.MOVE[d.move].strikes.length;
        if (open && d.guardStreak >= 2 && !staggered) open = false;
        int most = staggered ? 3 : 2;
        // (Mid-cut: the next cut follows on, if the opening's still there)
        if (p.state == Duel.P_ATTACK) {
            // (Only while she's truly staggered: chaining cuts keeps you committed too long to deflect her next move)
            boolean longStagger = b.state == Duel.B_STAGGER && d.staggerFor - b.stateT > 0.6f;
            if (longStagger && cutsThisOpening < most && p.stateT > 0.13f && !queued && dist < 190) {
                press(Controls.ATTACK);
                cutsThisOpening++;
                queued = true;
            }
            return;
        }
        queued = false;
        if (p.state != Duel.P_IDLE && p.state != Duel.P_GUARD) return;

        // A moment to drink: only when she can't punish it
        boolean longOpening = b.state == Duel.B_STAGGER && d.staggerFor - b.stateT > 0.95f;
        if (p.hp < p.hpMax * 0.5f && d.heals > 0 && (longOpening || dist > 650 && b.state != Duel.B_ATTACK)) {
            say(7, "Health low", "HEAL while she can't reach you");
            press(Controls.HEAL);
            return;
        }

        if (!open) { cutsThisOpening = 0; wasOpen = false; }
        if (open && cutsThisOpening < most && nextIn > 0.55f) {
            if (dist > 172) {
                d.moveX = toward;
                say(2, "Close in", "Step within a blade's reach");
            } else if (p.state == Duel.P_IDLE) {
                if (!wasOpen) say(4, staggered ? "She's off balance" : "An opening",
                    staggered ? "ATTACK: cut after cut while she reels" : "ATTACK once, then be ready to deflect");
                wasOpen = true;
                press(Controls.ATTACK);
                cutsThisOpening++;
            }
            return;
        }
        // Otherwise keep to a striking distance and wait for her
        if (dist > 230 && b.state != Duel.B_ATTACK) {
            d.moveX = toward;
            say(2, "Close in", "Stay within a blade's reach");
        } else if (b.state != Duel.B_ATTACK && !open) say(1, "Wait for her", "Watch her blade. Don't swing into her guard");
    }

    /** Whether a guard pressed now can count (mid-cut it's held until the cut can be called off). */
    private boolean canGuard() {
        int s = d.p.state;
        return s == Duel.P_IDLE || s == Duel.P_GUARD || s == Duel.P_STUN || s == Duel.P_ATTACK || s == Duel.P_RECOIL;
    }

    private boolean canMove() {
        int s = d.p.state;
        return s == Duel.P_IDLE || s == Duel.P_GUARD || s == Duel.P_ATTACK && d.p.stateT > 0.1f;
    }

    private void announce(int m) {
        switch (m) {
            case Duel.M_TWIN: say(5, "Twin cut", "Two blows: DEFLECT each as it lands"); break;
            case Duel.M_TWIN3: say(5, "Three cuts", "DEFLECT all three, the last is heavy"); break;
            case Duel.M_FLURRY: say(5, "Flurry", "Four blows, quick then slow: DEFLECT every one"); break;
            case Duel.M_RISING: say(5, "Rising cut", "From low: DEFLECT as it comes up"); break;
            case Duel.M_OVERHEAD: say(5, "Overhead", "Wait for it... DEFLECT as it falls"); break;
            case Duel.M_THRUST: say(6, "Red warning: thrust", "DODGE toward her: step on the blade (Mikiri)"); break;
            case Duel.M_SWEEP: say(6, "Red warning: sweep", "JUMP over it. A guard won't stop it"); break;
            case Duel.M_DASH: say(5, "Dashing cut", "She closes in: DEFLECT as she arrives"); break;
            case Duel.M_COUNTER: say(6, "Her answer", "She deflected you: DEFLECT her reply"); break;
            case Duel.M_BACKSTEP: say(3, "She steps back", "Keep your distance close"); break;
            case Duel.M_GALE: say(5, "Gale", "Five blows: DEFLECT each one in time"); break;
            case Duel.M_ARC: say(5, "Wind blade", "From afar: DEFLECT it when it reaches you"); break;
            case Duel.M_MOON: say(5, "Falling moon", "She leaps: DEFLECT as she lands"); break;
            case Duel.M_FEINT: say(6, "Red warning: feint", "Not a thrust, a sweep: JUMP"); break;
            case Duel.M_GRAB: say(6, "Red warning: grab", "DODGE away. It can't be guarded"); break;
        }
    }
}
