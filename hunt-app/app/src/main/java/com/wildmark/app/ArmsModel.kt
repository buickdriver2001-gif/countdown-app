package com.wildmark.app

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

// ====================================================================== how the hunter moves with each weapon

private fun ez(x: Float) = x.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
private fun sn(x: Float) = 1f - (1f - x.coerceIn(0f, 1f)).let { it * it * it }
private fun lp(a: Float, b: Float, k: Float) = a + (b - a) * k
private const val PIF = PI.toFloat()

/** Weapons held in both hands (the left hand on the grip). */
internal fun twoHanded(type: Int, k: KitState): Boolean = when (type) {
    Gear.GREAT_SWORD, Gear.HAMMER, Gear.WAR_HORN, Gear.VAULT_STAFF, Gear.LIGHT_XBOW, Gear.HEAVY_XBOW -> true
    Gear.SHIFT_AXE -> true
    Gear.BULWARK -> k.axe
    else -> false
}

/** Weapons with a shield on the left arm. */
internal fun hasShield(type: Int, k: KitState): Boolean = type == Gear.SWORD_SHIELD || type == Gear.LANCE || type == Gear.CANNON_LANCE || (type == Gear.BULWARK && !k.axe)

/** The left arm mirrors the right on a two-handed grip. */
private fun grip(q: Pose) { q.twoHand = 1f; q.armLPitch = q.armRPitch; q.armLYaw = q.armRYaw - 28f; q.elbowL = q.elbowR + 25f }

/** The shield held out in front, ready. */
private fun shieldUp(q: Pose, k: Float) {
    q.twoHand = 0f
    q.armLPitch = lp(q.armLPitch, -55f, k); q.armLYaw = lp(q.armLYaw, -35f, k); q.elbowL = lp(q.elbowL, 75f, k)
}

/** Weapon drawn, standing or running: how each type is held. [run] 0 standing → 1 running; [sw] the stride. */
internal fun kitHeld(q: Pose, type: Int, k: KitState, run: Float, sw: Float) {
    val st = 1f - run
    when (type) {
        Gear.GREAT_SWORD, Gear.SHIFT_AXE -> {
            if (type == Gear.SHIFT_AXE && k.sword) {
                q.armRPitch = lp(-40f, 10f + sw * 10f, run); q.armRYaw = lp(22f, 12f, run); q.elbowR = lp(50f, 25f, run); q.wristR = lp(-45f, 50f, run)
                grip(q); q.twoHand = st
            } else {
                // Standing: the great blade held up before you, both hands on the grip. Running: over the right shoulder
                q.armRPitch = lp(-35f, -20f, run); q.armRYaw = lp(20f, 5f, run); q.elbowR = lp(45f, 100f, run); q.wristR = lp(-55f, -150f, run)
                grip(q); q.twoHand = st
                if (run > 0.3f) { q.armLPitch = -15f + sw * 40f; q.armLYaw = 0f; q.elbowL = 60f }
            }
        }
        Gear.HAMMER, Gear.WAR_HORN -> {
            // Held low at the right side, head forward
            q.armRPitch = lp(-25f, 5f + sw * 8f, run); q.armRYaw = lp(18f, 8f, run); q.elbowR = lp(55f, 30f, run); q.wristR = lp(-55f, 30f, run)
            grip(q); q.twoHand = st
            if (run > 0.3f) { q.armLPitch = -15f + sw * 40f; q.armLYaw = 0f; q.elbowL = 60f }
        }
        Gear.VAULT_STAFF -> {
            q.armRPitch = lp(-35f, -20f, run); q.armRYaw = lp(25f, 15f, run); q.elbowR = lp(70f, 80f, run); q.wristR = lp(-80f, -90f, run)
            grip(q)
        }
        Gear.DUAL_BLADES -> {
            // A blade in each hand, held low and back, ready to spring
            q.twoHand = 0f
            q.armRPitch = lp(-25f, -15f - sw * 30f, run); q.armRYaw = lp(-15f, 0f, run); q.elbowR = lp(70f, 60f, run); q.wristR = lp(50f, 60f, run)
            q.armLPitch = lp(-25f, -15f + sw * 38f, run); q.armLYaw = lp(15f, 0f, run); q.elbowL = lp(70f, 60f, run)
            if (k.fury) { q.armRPitch -= 20f * st; q.armLPitch -= 20f * st; q.lean += 10f * st; q.kneeL += 15f * st; q.kneeR += 15f * st }
        }
        Gear.SWORD_SHIELD, Gear.BULWARK -> {
            if (type == Gear.BULWARK && k.axe) {
                q.armRPitch = lp(-30f, -20f, run); q.armRYaw = lp(15f, 5f, run); q.elbowR = lp(95f, 100f, run); q.wristR = -150f
                grip(q); q.twoHand = st
                if (run > 0.3f) { q.armLPitch = -15f + sw * 40f; q.armLYaw = 0f; q.elbowL = 60f }
            } else {
                q.armRPitch = lp(-30f, 5f + sw * 15f, run); q.armRYaw = lp(-5f, 5f, run); q.elbowR = lp(55f, 35f, run); q.wristR = lp(-55f, 20f, run)
                shieldUp(q, 1f - run * 0.7f)
            }
        }
        Gear.LANCE, Gear.CANNON_LANCE -> {
            // The lance couched at the hip, pointing forward; the great shield before you
            q.armRPitch = lp(-20f, -10f, run); q.armRYaw = lp(-10f, -5f, run); q.elbowR = lp(70f, 70f, run); q.wristR = lp(0f, -10f, run)
            shieldUp(q, 1f)
        }
        Gear.BOW -> {
            q.twoHand = 0f
            q.armLPitch = lp(-35f, -15f + sw * 30f, run); q.armLYaw = lp(-10f, 0f, run); q.elbowL = lp(25f, 40f, run)
            q.armRPitch = lp(-15f, -15f - sw * 30f, run); q.elbowR = lp(30f, 40f, run)
        }
        Gear.LIGHT_XBOW, Gear.HEAVY_XBOW -> {
            // Carried at the hip, muzzle forward, the left hand under the barrel
            q.armRPitch = lp(-15f, -10f, run); q.armRYaw = lp(15f, 8f, run); q.elbowR = lp(75f, 70f, run); q.wristR = lp(0f, -15f, run)
            q.twoHand = 1f
            q.armLPitch = lp(-55f, -45f, run); q.armLYaw = -40f; q.elbowL = lp(40f, 50f, run)
        }
    }
}

/** Holding up the guard. */
internal fun kitGuardPose(q: Pose, type: Int, k: KitState, t: Float) {
    val a = ez(t / 0.12f)
    q.kneeL = lp(q.kneeL, 30f, a); q.kneeR = lp(q.kneeR, 24f, a); q.legL = lp(q.legL, 18f, a); q.legR = lp(q.legR, -12f, a)
    q.lift = lp(q.lift, -0.1f, a); q.lean = lp(q.lean, 14f, a); q.headPitch = -6f * a
    if (type == Gear.GREAT_SWORD) {
        // The broad blade held flat before you
        q.armRPitch = lp(q.armRPitch, -75f, a); q.armRYaw = lp(q.armRYaw, 35f, a); q.elbowR = lp(q.elbowR, 70f, a); q.wristR = lp(q.wristR, -10f, a); q.wristRoll = 90f * a
        grip(q)
        q.armLPitch = lp(q.armLPitch, -100f, a); q.armLYaw = -60f * a; q.elbowL = 40f
    } else {
        // The shield forward and high, the weapon drawn back
        q.twoHand = 0f
        q.armLPitch = lp(q.armLPitch, -85f, a); q.armLYaw = lp(q.armLYaw, -50f, a); q.elbowL = lp(q.elbowL, 80f, a)
        q.armRPitch = lp(q.armRPitch, -25f, a); q.armRYaw = lp(q.armRYaw, -20f, a); q.elbowR = lp(q.elbowR, 70f, a)
        if (type == Gear.LANCE || type == Gear.CANNON_LANCE) { q.wristR = 0f }
    }
}

/** Holding a charge: the great sword over the shoulder, the hammer low behind, the bow drawn, the lance braced. */
internal fun kitChargePose(q: Pose, type: Int, k: KitState, t: Float, time: Float) {
    val a = ez(t / 0.18f)
    val shake = if (k.level >= 3 || (type == Gear.HEAVY_XBOW)) sin(time * 60f) * 1.5f else 0f
    when (type) {
        Gear.GREAT_SWORD -> {
            q.armRPitch = lp(q.armRPitch, -160f, a); q.armRYaw = lp(q.armRYaw, -10f, a); q.elbowR = lp(q.elbowR, 70f, a); q.wristR = lp(q.wristR, -40f, a)
            grip(q)
            q.twist = -30f * a + shake; q.lean = -8f * a; q.kneeL = 35f * a; q.kneeR = 25f * a; q.legL = 22f * a; q.legR = -18f * a; q.lift = -0.12f * a
        }
        Gear.HAMMER -> {
            q.armRPitch = lp(q.armRPitch, 15f, a); q.armRYaw = lp(q.armRYaw, -45f, a); q.elbowR = lp(q.elbowR, 30f, a); q.wristR = lp(q.wristR, -30f, a)
            grip(q)
            q.twist = -35f * a + shake; q.lean = 18f * a; q.kneeL = 40f * a; q.kneeR = 30f * a; q.lift = -0.14f * a
        }
        Gear.BOW -> bowDraw(q, 1f, a)
        Gear.CANNON_LANCE -> {
            q.armRPitch = -75f; q.armRYaw = -5f; q.elbowR = 20f; q.wristR = -10f
            shieldUp(q, 1f)
            q.kneeL = 40f * a; q.kneeR = 30f * a; q.legL = 25f * a; q.legR = -20f * a; q.lift = -0.14f * a; q.lean = 18f * a + shake
        }
        Gear.HEAVY_XBOW -> { gunAim(q, a); q.lean += 4f * a + shake; q.armRPitch -= 6f * a; q.kneeL = 25f * a; q.kneeR = 20f * a; q.lift = -0.08f * a }
    }
}

/** The bow drawn: left arm out with the bow, right hand pulled back to the cheek ([draw] 0 → 1). */
private fun bowDraw(q: Pose, draw: Float, a: Float) {
    q.twoHand = 0f
    q.armLPitch = lp(q.armLPitch, -90f, a); q.armLYaw = lp(q.armLYaw, -12f, a); q.elbowL = lp(q.elbowL, 4f, a)
    q.armRPitch = lp(q.armRPitch, -90f, a); q.armRYaw = lp(q.armRYaw, lp(25f, 55f, draw), a); q.elbowR = lp(q.elbowR, lp(60f, 140f, draw), a); q.wristR = 0f
    q.twist = lp(q.twist, -25f, a); q.headYaw = lp(q.headYaw, -20f, a)
}

/** A crossbow up at the shoulder, aimed. */
private fun gunAim(q: Pose, a: Float) {
    q.twoHand = 1f
    q.armRPitch = lp(q.armRPitch, -38f, a); q.armRYaw = lp(q.armRYaw, 32f, a); q.elbowR = lp(q.elbowR, 52f, a); q.wristR = lp(q.wristR, 0f, a)
    q.armLPitch = lp(q.armLPitch, -72f, a); q.armLYaw = lp(q.armLYaw, -48f, a); q.elbowL = lp(q.elbowL, 22f, a)
    q.headPitch = lp(q.headPitch, 4f, a); q.twist = lp(q.twist, -10f, a)
}

/** A move under way: wind-up, the strike, follow-through and settle, by the kind of move it is. */
internal fun kitMovePose(q: Pose, h: Hunter, type: Int, mv: Move, k: KitState) {
    val t = h.t; val len = mv.len
    val kk = (t / len).coerceIn(0f, 1f)
    val a = mv.impact; val b = max(mv.impactEnd, a + 0.03f)
    val wind = ez(kk / max(0.02f, a * 0.9f))
    val hit = sn((kk - a * 0.9f) / max(0.04f, b - a * 0.9f + 0.04f))
    val rec = ez((kk - b - 0.06f) / max(0.1f, 1f - b - 0.06f))
    val dir = mv.dir
    val two = twoHanded(type, k)
    val heavy = type == Gear.GREAT_SWORD || type == Gear.HAMMER || (type == Gear.SHIFT_AXE && !k.sword) || (type == Gear.BULWARK && k.axe)
    val big = if (heavy) 1.25f else 1f
    when (mv.anim) {
        Arms.A_CHOP -> {
            q.armRPitch = lp(lp(-40f, -175f, wind), -45f, hit); q.elbowR = lp(lp(50f, 35f, wind), 5f, hit); q.wristR = lp(-40f, -10f, hit)
            q.armRYaw = lp(lp(15f, 5f, wind), 10f + 6f * dir, hit)
            q.lean = lp(-8f * wind, 22f * big, hit); q.lift = lp(0.02f * wind, -0.1f * big, hit); q.headPitch = lp(-8f * wind, 8f, hit)
            q.legL = lp(10f, 30f, hit); q.legR = lp(-6f, -22f, hit); q.kneeL = lp(12f, 42f * big, hit); q.kneeR = lp(12f, 26f, hit)
        }
        Arms.A_SWEEP -> {
            // A wide horizontal cut, from out on one side round across the body
            q.armRPitch = lp(lp(-40f, -95f, wind), -80f, hit); q.elbowR = lp(lp(50f, 40f, wind), 8f, hit); q.wristR = lp(-40f, -15f, wind)
            q.armRYaw = lp(lp(15f, -85f * dir, wind), 75f * dir, hit)
            q.twist = lp(-35f * dir * wind, 40f * dir, hit); q.lean = lp(0f, 14f * big, hit); q.sway = lp(-5f * dir * wind, 6f * dir, hit)
            q.legL = lp(10f, 26f, hit); q.legR = lp(-8f, -20f, hit); q.kneeL = lp(15f, 35f, hit); q.kneeR = lp(12f, 22f, hit); q.lift = -0.07f * hit
        }
        Arms.A_UPSWING -> {
            q.armRPitch = lp(lp(-40f, 15f, wind), -165f, hit); q.elbowR = lp(30f, 10f, hit); q.wristR = lp(-10f, -60f, hit)
            q.armRYaw = lp(15f, 0f, wind)
            q.lean = lp(20f * wind * big, -12f, hit); q.lift = lp(-0.14f * wind, 0.05f, hit); q.headPitch = lp(10f * wind, -14f, hit)
            q.kneeL = lp(40f * wind, 10f, hit); q.kneeR = lp(28f * wind, 8f, hit); q.legL = 10f; q.legR = -10f
        }
        Arms.A_POKE, Arms.A_POKE_HIGH, Arms.A_FIRE -> {
            // A thrust: drawn back, then driven straight out (one-handed for lances, with the shield held up)
            val high = mv.anim == Arms.A_POKE_HIGH
            val fire = mv.anim == Arms.A_FIRE
            val pull = if (fire) 0f else ez(kk / max(0.02f, a))
            val go = if (fire) 1f else sn((kk - a * 0.8f) / 0.12f)
            q.armRPitch = lp(lp(-30f, -55f, pull), if (high) -150f else -88f, go); q.armRYaw = lp(lp(0f, -35f, pull), 5f, go)
            q.elbowR = lp(lp(60f, 110f, pull), 0f, go); q.wristR = lp(lp(-60f, -10f, pull), -2f, go)
            q.twist = lp(-25f * pull, 18f, go); q.lean = lp(4f, 22f, go); q.lift = -0.12f * go
            q.legL = 34f * go + 6f * pull; q.legR = -24f * go; q.kneeL = 44f * go; q.kneeR = 16f * go
            if (fire) {
                // The shell's kick
                val kick = sn((kk - a) / 0.05f) * (1f - ez((kk - a - 0.05f) / 0.3f))
                q.lean -= 18f * kick; q.armRPitch += 18f * kick; q.lift -= 0.05f * kick
            }
            if (two) grip(q)
            else if (hasShield(type, k)) shieldUp(q, 1f)
            else if (type == Gear.DUAL_BLADES) { q.armLPitch = q.armRPitch + 10f; q.armLYaw = q.armRYaw - 40f; q.elbowL = q.elbowR + 10f }
        }
        Arms.A_SPIN, Arms.A_DANCE, Arms.A_WHIRL, Arms.A_AIR -> {
            // The blade out flat, the whole body turning (the turn itself comes from [kitSpin])
            q.armRPitch = lp(-40f, -88f, wind); q.elbowR = lp(40f, 8f, wind); q.wristR = lp(-40f, -5f, wind)
            q.armRYaw = lp(15f, -70f, wind)
            q.lean = 10f; q.kneeL = 30f; q.kneeR = 30f; q.lift = -0.1f
            if (mv.anim == Arms.A_AIR) { q.legL = 50f; q.kneeL = 80f; q.legR = 30f; q.kneeR = 70f; q.lift = 0f; q.lean = 20f }
            if (mv.anim == Arms.A_WHIRL && kk > 0.75f) {
                // The golf swing at the end
                val g = sn((kk - 0.78f) / 0.1f)
                q.armRPitch = lp(30f, -170f, g); q.armRYaw = lp(-30f, 10f, g); q.lean = lp(25f, -10f, g)
            }
            if (type == Gear.DUAL_BLADES) { q.twoHand = 0f; q.armLPitch = q.armRPitch; q.armLYaw = -q.armRYaw; q.elbowL = q.elbowR }
            if (rec > 0f) { q.armRPitch = lp(q.armRPitch, -35f, rec); q.armRYaw = lp(q.armRYaw, 20f, rec) }
        }
        Arms.A_BASH -> {
            // The shield driven forward
            val go = sn((kk - a * 0.7f) / 0.12f)
            q.twoHand = 0f
            q.armLPitch = lp(-50f, -88f, go); q.armLYaw = lp(-30f, -45f, go); q.elbowL = lp(100f, 15f, go)
            q.armRPitch = -20f; q.armRYaw = -25f; q.elbowR = 60f
            q.twist = lp(25f, -20f, go); q.lean = lp(5f, 24f, go); q.legL = 30f * go; q.legR = -20f * go; q.kneeL = 40f * go; q.lift = -0.1f * go
        }
        Arms.A_LEAP, Arms.A_TRUE -> {
            // A leap (or a lunge) and a great blow down onto it
            val leap = mv.anim == Arms.A_LEAP
            val air = if (leap) sin((kk / max(0.05f, a)).coerceIn(0f, 1f) * PIF) * (1f - hit) else 0f
            val first = if (!leap && kk < a + 0.1f) sn((kk - 0.03f) / 0.07f) * (1f - ez((kk - a) / 0.1f)) else 0f
            val bh = if (mv.hits.size >= 4) (mv.hits[2] / len) else a
            val wind2 = ez(kk / max(0.05f, bh * 0.9f)); val down = sn((kk - bh * 0.9f) / 0.1f)
            q.armRPitch = lp(lp(-40f, -178f, wind2), -40f, down) + 40f * first; q.elbowR = lp(lp(40f, 30f, wind2), 5f, down); q.wristR = lp(-30f, -10f, down)
            q.armRYaw = 10f
            q.lift = 0.55f * air - 0.15f * down * (1f - rec)
            q.lean = lp(-14f * wind2, 28f * big, down) * (1f - rec * 0.6f); q.headPitch = lp(-10f, 10f, down)
            q.legL = 40f * air + 32f * down * (1f - rec); q.legR = 25f * air - 22f * down * (1f - rec)
            q.kneeL = 70f * air + 50f * down * (1f - rec); q.kneeR = 70f * air + 28f * down * (1f - rec)
        }
        Arms.A_DUAL -> {
            // Quick alternating cuts, a blade in each hand
            val p2 = ((kk - a * 0.6f) / max(0.1f, b - a * 0.6f + 0.25f)).coerceIn(0f, 1f)
            val sw = sin(p2 * PIF * 2f)
            q.twoHand = 0f
            q.armRPitch = -80f - 30f * sw; q.armRYaw = (-60f + 120f * ez(p2)) * dir; q.elbowR = 25f; q.wristR = -10f
            q.armLPitch = -80f + 30f * sw; q.armLYaw = (60f - 120f * ez(p2)) * dir; q.elbowL = 25f
            q.twist = 25f * dir * (ez(p2) * 2f - 1f); q.lean = 16f; q.kneeL = 25f; q.kneeR = 18f; q.lift = -0.06f; q.legL = 18f; q.legR = -12f
        }
        Arms.A_PLAY -> {
            // The horn lifted and played, then brought down in a ringing blow
            val lift2 = ez(kk / 0.25f) * (1f - hit)
            q.armRPitch = lp(lp(-40f, -150f, lift2), -50f, hit); q.armRYaw = lp(20f, 35f, lift2); q.elbowR = lp(lp(55f, 120f, lift2), 10f, hit); q.wristR = lp(-50f, -20f, lift2)
            grip(q)
            q.lean = lp(-10f * lift2, 24f, hit); q.headPitch = -15f * lift2 + 8f * hit; q.kneeL = 35f * hit; q.kneeR = 20f * hit; q.lift = -0.1f * hit
            if (kk > 0.25f && kk < a) q.rootRoll = sin(kk * 40f) * 3f
        }
        Arms.A_BLAST -> {
            // Braced low, the lance aimed; the great blast throws you back
            val brace = ez(kk / 0.2f)
            val kick = sn((kk - a) / 0.04f) * (1f - ez((kk - a - 0.05f) / 0.35f))
            q.armRPitch = -80f + 25f * kick; q.armRYaw = -5f; q.elbowR = 15f; q.wristR = -8f
            shieldUp(q, 1f)
            q.kneeL = 50f * brace; q.kneeR = 35f * brace; q.legL = 32f * brace; q.legR = -24f * brace; q.lift = -0.18f * brace
            q.lean = 22f * brace - 40f * kick; q.headPitch = -10f * kick
            if (kk < a) q.rootRoll = sin(kk * 70f) * 2f * brace
        }
        Arms.A_RELOAD -> {
            val pump = sin(ez(kk) * PIF * 2f)
            if (type == Gear.CANNON_LANCE) {
                q.armRPitch = -50f; q.armRYaw = 10f; q.elbowR = 80f; q.wristR = -60f + 25f * pump
                shieldUp(q, 1f)
            } else {
                q.twoHand = 1f
                q.armRPitch = -30f; q.armRYaw = 25f; q.elbowR = 75f; q.wristR = -10f
                q.armLPitch = -55f + 15f * pump; q.armLYaw = -45f; q.elbowL = 60f + 25f * pump
            }
            q.headPitch = 18f; q.lean = 6f
        }
        Arms.A_MORPH -> {
            // The weapon swung round in a great circle as it changes
            val c = ez(kk / 0.85f)
            q.armRPitch = -40f - 140f * sin(c * PIF); q.armRYaw = 15f + 50f * sin(c * PIF * 2f) * dir; q.elbowR = 40f - 30f * sin(c * PIF); q.wristR = -30f
            if (two || (type == Gear.BULWARK)) grip(q)
            q.twist = 30f * sin(c * PIF * 2f) * dir; q.lean = 10f * sin(c * PIF); q.kneeL = 20f; q.kneeR = 20f
        }
        Arms.A_DISCHARGE -> {
            // Driven in, held there pouring it out, then the final burst
            val go = sn(kk / 0.15f)
            val endK = if (mv.hits.size >= 2) mv.hits[mv.hits.size - 2] / len else 0.8f
            val fin = sn((kk - endK + 0.02f) / 0.05f)
            q.armRPitch = lp(-40f, -88f, go); q.armRYaw = lp(15f, 8f, go); q.elbowR = lp(50f, 5f, go); q.wristR = -5f
            grip(q)
            q.lean = 22f * go - 20f * fin; q.kneeL = 45f * go; q.kneeR = 30f * go; q.legL = 30f * go; q.legR = -24f * go; q.lift = -0.16f * go
            if (kk in 0.15f..endK) { q.rootRoll = sin(kk * 90f) * 2.5f; q.armRPitch += sin(kk * 70f) * 4f }
        }
        Arms.A_HOP -> {
            val hop = sin(ez(kk / 0.75f) * PIF)
            q.lift = 0.25f * hop; q.kneeL = 30f + 40f * hop; q.kneeR = 30f + 50f * hop; q.legL = 20f * hop; q.legR = -10f * hop
            q.lean = if (mv.has(Arms.F_BACK)) -12f * hop else 6f
            if (type == Gear.BOW) { q.armLPitch = -50f; q.elbowL = 20f }
        }
        Arms.A_VAULT -> {
            // Planting the staff and springing up off it, legs swinging up
            val plant = ez(kk / 0.2f) * (1f - ez((kk - 0.2f) / 0.15f))
            val up = ez((kk - 0.15f) / 0.3f)
            q.armRPitch = lp(-60f, 10f, plant) + lp(0f, -60f, up); q.elbowR = lp(20f, 0f, plant); q.wristR = -70f
            grip(q)
            q.lean = 30f * plant - 15f * up; q.legL = 60f * up; q.legR = 40f * up; q.kneeL = 90f * up; q.kneeR = 70f * up
        }
        Arms.A_FALL -> {
            q.armRPitch = -60f; q.armRYaw = 30f; q.elbowR = 30f
            q.armLPitch = -50f; q.armLYaw = 40f; q.elbowL = 30f; q.twoHand = 0f
            q.legL = 20f; q.legR = -10f; q.kneeL = 30f; q.kneeR = 25f
        }
        Arms.A_POINT -> {
            // The beetle sent off the left arm
            val go = sn(kk / 0.3f)
            q.twoHand = 0f
            q.armLPitch = lp(-40f, -95f, go); q.armLYaw = lp(0f, -10f, go); q.elbowL = lp(60f, 5f, go)
            q.armRPitch = -30f; q.armRYaw = -10f; q.elbowR = 70f; q.wristR = -80f
            q.twist = 15f * go
        }
        Arms.A_SHOOT -> {
            // Loosed: the string hand flies back, then the bow comes down a little
            val rel = sn(kk / 0.12f)
            bowDraw(q, 1f - rel * 0.6f, 1f - rec)
            q.armRYaw += 20f * rel * (1f - rec)
        }
        Arms.A_POWER -> {
            val draw = ez(kk / max(0.05f, a))
            val rel = sn((kk - a) / 0.08f)
            bowDraw(q, draw * (1f - rel * 0.6f), 1f - rec)
            q.kneeL = 40f * draw; q.kneeR = 30f * draw; q.legL = 26f * draw; q.legR = -22f * draw; q.lift = -0.14f * draw; q.lean = 10f * draw - 14f * rel
        }
        Arms.A_GUN -> {
            gunAim(q, ez(kk / 0.15f) * (1f - rec * 0.5f))
            val kick = sn((kk - a) / 0.04f) * (1f - ez((kk - a - 0.04f) / 0.25f))
            val hv = if (type == Gear.HEAVY_XBOW) 1.3f else 1f
            q.armRPitch -= 6f * kick * hv; q.lean -= 7f * kick * hv; q.headPitch -= 4f * kick
        }
        Arms.A_FURY -> {
            // Blades crossed high, then flung wide
            val c = ez(kk / 0.5f); val o = ez((kk - 0.5f) / 0.3f)
            q.twoHand = 0f
            q.armRPitch = lp(-30f, -160f, c) + 60f * o; q.armRYaw = lp(0f, 30f, c) - 90f * o; q.elbowR = 20f
            q.armLPitch = q.armRPitch; q.armLYaw = -q.armRYaw; q.elbowL = 20f
            q.lean = -10f * c + 15f * o; q.headPitch = -20f * c
        }
    }
    // Hands back on the grip for two-handed weapons (except where the move sets its own grip)
    if (two && mv.anim != Arms.A_RELOAD && mv.anim != Arms.A_FALL && mv.anim != Arms.A_GUN && mv.anim != Arms.A_POINT) grip(q)
    // One blade in each hand: the off hand follows the cut
    if (type == Gear.DUAL_BLADES && mv.anim != Arms.A_DUAL && mv.anim != Arms.A_SPIN && mv.anim != Arms.A_DANCE && mv.anim != Arms.A_FURY && mv.anim != Arms.A_POKE) {
        q.twoHand = 0f; q.armLPitch = q.armRPitch + 15f; q.armLYaw = -q.armRYaw * 0.6f; q.elbowL = q.elbowR + 15f
    }
    // A shield stays up through one-handed cuts
    if (hasShield(type, k) && mv.anim != Arms.A_BASH && mv.anim != Arms.A_MORPH) shieldUp(q, 0.9f)
    if (kk > 0.75f) { val r = ez((kk - 0.75f) / 0.25f) * 0.6f; q.lean *= 1f - r; q.twist *= 1f - r }
}

/** Extra turn of the whole body in spinning moves (degrees). */
internal fun kitSpin(h: Hunter, type: Int): Float {
    if (h.state != HState.SWING) return 0f
    val mv = Arms.of(type)?.moves?.getOrNull(h.swing) ?: return 0f
    val kk = (h.t / mv.len).coerceIn(0f, 1f)
    return when (mv.anim) {
        Arms.A_SPIN -> 360f * ez((kk - mv.impact * 0.6f) / max(0.05f, mv.impactEnd - mv.impact * 0.6f + 0.15f))
        Arms.A_DANCE -> 720f * ez((kk - 0.1f) / 0.75f)
        Arms.A_WHIRL -> 1080f * ez((kk - 0.1f) / 0.66f)
        Arms.A_AIR -> 360f * ez(kk / 0.6f)
        else -> 0f
    }
}

// ====================================================================== the weapons themselves

private val woodC = rgb(0x6A4A2E); private val woodDk = rgb(0x3E2A1A); private val stringC = rgb(0xE8E0CC)
private val gunMetal = rgb(0x4A4E56); private val gunDk = rgb(0x2A2C32); private val shieldFace = rgb(0x7A5A3A)
private val beetleC = rgb(0x3A6A3A); private val beetleLt = rgb(0x9AE07A)

/** The weapon's edge glows faintly with its element. */
private fun Models.edge(kind: Int, x: Float, y: Float, z: Float, sx: Float, sy: Float, sz: Float, c: FloatArray) {
    if (elemGlow > 0f) {
        val a = er; val b = eg; val cc = eb
        val k = elemGlow * (0.8f + 0.2f * sin(y * 3f + weaponPulse))
        er += elemR * k; eg += elemG * k; eb += elemB * k
        p(kind, x, y, z, sx, sy, sz, c, Mat.METAL, 2.2f)
        er = a; eg = b; eb = cc
    } else p(kind, x, y, z, sx, sy, sz, c, Mat.METAL, 2.2f)
}

/** A wrapped grip from y0 down to y1. */
private fun Models.wrap(y0: Float, y1: Float, r: Float) {
    p(Shapes.BOX, 0f, (y0 + y1) / 2f, 0f, r, y0 - y1, r, gripC)
    var y = y0 - 0.04f
    while (y > y1) { p(Shapes.BOX, 0f, y, 0f, r + 0.008f, 0.02f, r + 0.008f, gripLt, Mat.HIDE, 0.3f); y -= 0.065f }
}

/** The trail follows the weapon's edge: its base and its tip, in the current frame. */
private fun Models.trailPoints(baseY: Float, tipY: Float) { st.point(0f, baseY, 0f, blade, 0); st.point(0f, tipY, 0f, blade, 3) }

/** The weapon in the right hand (grip at the hand, running down -Y). */
internal fun Models.kitRight(type: Int, k: KitState, capture: Boolean) {
    val tc = trimC
    when (type) {
        Gear.GREAT_SWORD -> {
            p(Shapes.BOX, 0f, 0.24f, 0f, 0.07f, 0.06f, 0.07f, tc, Mat.METAL, 1f)
            wrap(0.2f, -0.2f, 0.05f)
            p(Shapes.BOX, 0f, -0.23f, 0f, 0.09f, 0.07f, 0.44f, tc, Mat.METAL, 1.1f)
            p(Shapes.BOX, 0f, -1.0f, 0f, 0.05f, 1.5f, 0.32f, bladeC, Mat.METAL, 1.6f)
            p(Shapes.BOX, 0f, -0.95f, 0f, 0.056f, 1.3f, 0.06f, ironDk, Mat.METAL, 1f)      // fuller
            edge(Shapes.BOX, 0f, -1.0f, 0.17f, 0.04f, 1.5f, 0.03f, hamon)
            pr(Shapes.BOX, 0f, -1.8f, 0.05f, 0f, -38f, 0f, 0.05f, 0.24f, 0.26f, bladeC, Mat.METAL, 1.6f)
            if (capture) trailPoints(-0.35f, -1.85f)
        }
        Gear.SWORD_SHIELD -> {
            p(Shapes.BOX, 0f, 0.1f, 0f, 0.045f, 0.03f, 0.045f, tc, Mat.METAL, 1f)
            wrap(0.08f, -0.08f, 0.04f)
            p(Shapes.BOX, 0f, -0.1f, 0f, 0.05f, 0.04f, 0.2f, tc, Mat.METAL, 1.1f)
            p(Shapes.BOX, 0f, -0.45f, 0f, 0.025f, 0.66f, 0.075f, bladeC, Mat.METAL, 1.8f)
            edge(Shapes.BOX, 0f, -0.45f, 0.04f, 0.027f, 0.66f, 0.012f, hamon)
            pr(Shapes.BOX, 0f, -0.82f, 0.01f, 0f, -30f, 0f, 0.025f, 0.1f, 0.055f, bladeC, Mat.METAL, 1.8f)
            if (capture) trailPoints(-0.15f, -0.85f)
        }
        Gear.DUAL_BLADES -> { shortBlade(); if (capture) trailPoints(-0.12f, -0.72f) }
        Gear.HAMMER -> {
            p(Shapes.BOX, 0f, 0.16f, 0f, 0.06f, 0.05f, 0.06f, tc, Mat.METAL, 1f)
            p(Shapes.CYL, 0f, -0.95f, 0f, 0.035f, 1.1f, 0.035f, woodDk)
            wrap(0.12f, -0.18f, 0.045f)
            for (y in floatArrayOf(-0.4f, -0.75f)) p(Shapes.CYL, 0f, y, 0f, 0.045f, 0.03f, 0.045f, tc, Mat.METAL, 1f)
            // The head: a heavy block, banded, faces front and back
            p(Shapes.BOX, 0f, -1.05f, 0.02f, 0.3f, 0.3f, 0.52f, iron, Mat.METAL, 1f)
            p(Shapes.BOX, 0f, -1.05f, 0.02f, 0.32f, 0.08f, 0.54f, tc, Mat.METAL, 1.1f)
            for (s in intArrayOf(-1, 1)) p(Shapes.BOX, 0f, -1.05f, 0.02f + s * 0.27f, 0.34f, 0.34f, 0.04f, bladeC, Mat.METAL, 1.4f)
            if (elemGlow > 0f) glow(Shapes.BALL, 0.16f, -1.05f, 0.02f, 0.05f, 0.05f, 0.05f, elemR * 0.8f, elemG * 0.8f, elemB * 0.8f)
            if (capture) trailPoints(-0.85f, -1.2f)
        }
        Gear.WAR_HORN -> {
            p(Shapes.CYL, 0f, -0.85f, 0f, 0.035f, 1.0f, 0.035f, woodDk)
            wrap(0.12f, -0.16f, 0.045f)
            // The horn: a great curled bell on a bone mount, with pipes along it
            p(Shapes.BOX, 0f, -0.95f, 0f, 0.18f, 0.22f, 0.2f, bone, Mat.HIDE, 0.5f)
            pr(Shapes.CONE, 0f, -0.95f, 0.08f, 0f, 90f, 0f, 0.2f, 0.42f, 0.2f, bladeC, Mat.METAL, 1.4f)
            pr(Shapes.CYL, 0f, -0.95f, -0.08f, 0f, -90f, 0f, 0.1f, 0.25f, 0.1f, tc, Mat.METAL, 1.1f)
            for (i in 0 until 3) p(Shapes.CYL, 0.09f, -1.12f + i * 0.02f, -0.05f + i * 0.06f, 0.018f, 0.32f, 0.018f, tc, Mat.METAL, 1.1f)
            if (capture) trailPoints(-0.75f, -1.1f)
        }
        Gear.LANCE, Gear.CANNON_LANCE -> {
            val cl = type == Gear.CANNON_LANCE
            val len = if (cl) 1.75f else 2.3f
            p(Shapes.CYL, 0f, -0.05f, 0f, 0.035f, 0.3f, 0.035f, gripC)                         // grip, and the butt behind
            p(Shapes.BALL, 0f, 0.27f, 0f, 0.05f, 0.05f, 0.05f, tc, Mat.METAL, 1f)
            pr(Shapes.CONE, 0f, -0.12f, 0f, 0f, 180f, 0f, 0.17f, 0.18f, 0.17f, tc, Mat.METAL, 1.1f) // the hand guard
            pr(Shapes.CONE, 0f, -0.15f, 0f, 0f, 180f, 0f, 0.11f, len, 0.11f, bladeC, Mat.METAL, 1.6f)
            for (i in 1..3) pr(Shapes.CYL, 0f, -0.15f - len * i * 0.2f, 0f, 0f, 0f, 0f, 0.11f * (1f - i * 0.2f) + 0.008f, 0.03f, 0.11f * (1f - i * 0.2f) + 0.008f, tc, Mat.METAL, 1.2f)
            if (cl) {
                // The cannon along it: a barrel, the shell chamber at the grip, a muzzle
                p(Shapes.CYL, 0f, -1.35f, 0.12f, 0.045f, 1.2f, 0.045f, gunMetal, Mat.METAL, 1.2f)
                p(Shapes.BOX, 0f, -0.3f, 0.1f, 0.1f, 0.22f, 0.12f, gunDk, Mat.METAL, 1f)
                p(Shapes.CYL, 0f, -1.42f, 0.12f, 0.06f, 0.08f, 0.06f, tc, Mat.METAL, 1.2f)
            }
            if (capture) trailPoints(-0.4f, -0.15f - len)
        }
        Gear.SHIFT_AXE -> {
            p(Shapes.CYL, 0f, -0.85f, 0f, 0.035f, 1.0f, 0.035f, woodDk)
            wrap(0.12f, -0.18f, 0.045f)
            if (k.sword) {
                // Sword: the blade slid out long and straight; the axe head folded along its back
                p(Shapes.BOX, 0f, -1.05f, 0.02f, 0.04f, 1.15f, 0.13f, bladeC, Mat.METAL, 1.8f)
                edge(Shapes.BOX, 0f, -1.05f, 0.09f, 0.042f, 1.15f, 0.02f, hamon)
                p(Shapes.BOX, 0f, -0.75f, -0.09f, 0.06f, 0.5f, 0.07f, iron, Mat.METAL, 1f)
                p(Shapes.BOX, 0f, -0.6f, 0f, 0.07f, 0.12f, 0.2f, tc, Mat.METAL, 1.1f)
                if (capture) trailPoints(-0.5f, -1.65f)
            } else {
                // Axe: a broad crescent head at the end
                p(Shapes.BOX, 0f, -0.95f, 0.13f, 0.05f, 0.5f, 0.32f, bladeC, Mat.METAL, 1.6f)
                edge(Shapes.BOX, 0f, -0.95f, 0.3f, 0.052f, 0.56f, 0.04f, hamon)
                p(Shapes.BOX, 0f, -0.95f, -0.05f, 0.08f, 0.24f, 0.12f, tc, Mat.METAL, 1.1f)
                if (capture) trailPoints(-0.75f, -1.2f)
            }
        }
        Gear.BULWARK -> {
            if (k.axe) {
                // The axe: the sword set into the shield, which is now a great round axe head
                p(Shapes.CYL, 0f, -0.75f, 0f, 0.035f, 0.9f, 0.035f, gripC)
                wrap(0.12f, -0.15f, 0.045f)
                pr(Shapes.CYL, 0.04f, -1.05f, 0.18f, 0f, 0f, 90f, 0.4f, 0.08f, 0.4f, shieldFace, Mat.HIDE, 0.5f)
                pr(Shapes.CYL, 0.045f, -1.05f, 0.18f, 0f, 0f, 90f, 0.43f, 0.06f, 0.43f, tc, Mat.METAL, 1.1f)
                edge(Shapes.BOX, 0f, -1.05f, 0.55f, 0.05f, 0.62f, 0.05f, hamon)
                p(Shapes.BOX, 0f, -1.5f, 0f, 0.03f, 0.5f, 0.08f, bladeC, Mat.METAL, 1.6f)
                if (capture) trailPoints(-0.7f, -1.5f)
            } else {
                p(Shapes.BOX, 0f, 0.1f, 0f, 0.045f, 0.03f, 0.045f, tc, Mat.METAL, 1f)
                wrap(0.08f, -0.1f, 0.04f)
                p(Shapes.BOX, 0f, -0.12f, 0f, 0.06f, 0.05f, 0.24f, tc, Mat.METAL, 1.1f)
                p(Shapes.BOX, 0f, -0.6f, 0f, 0.03f, 0.9f, 0.1f, bladeC, Mat.METAL, 1.8f)
                edge(Shapes.BOX, 0f, -0.6f, 0.052f, 0.032f, 0.9f, 0.014f, hamon)
                pr(Shapes.BOX, 0f, -1.08f, 0.01f, 0f, -30f, 0f, 0.03f, 0.12f, 0.07f, bladeC, Mat.METAL, 1.8f)
                if (capture) trailPoints(-0.2f, -1.1f)
            }
        }
        Gear.VAULT_STAFF -> {
            // A staff held in the middle, a curved blade at each end
            p(Shapes.CYL, 0f, -0.85f, 0f, 0.03f, 1.7f, 0.03f, woodDk)
            wrap(0.12f, -0.12f, 0.04f)
            for (s in intArrayOf(-1, 1)) {
                val y = s * 0.85f
                p(Shapes.CYL, 0f, y - 0.05f, 0f, 0.045f, 0.1f, 0.045f, tc, Mat.METAL, 1.1f)
                pr(Shapes.BOX, 0f, y + s * 0.2f, 0.06f, 0f, s * 15f, 0f, 0.03f, 0.42f, 0.11f, bladeC, Mat.METAL, 1.6f)
                edge(Shapes.BOX, 0f, y + s * 0.2f, 0.12f, 0.032f, 0.4f, 0.015f, hamon)
            }
            if (capture) trailPoints(-0.7f, -1.25f)
        }
        Gear.LIGHT_XBOW, Gear.HEAVY_XBOW -> crossbow(type == Gear.HEAVY_XBOW)
        Gear.BOW -> {}
    }
}

/** A short blade (each of the dual blades). */
private fun Models.shortBlade() {
    p(Shapes.BOX, 0f, 0.08f, 0f, 0.04f, 0.03f, 0.04f, trimC, Mat.METAL, 1f)
    wrap(0.06f, -0.08f, 0.036f)
    p(Shapes.BOX, 0f, -0.1f, 0f, 0.05f, 0.035f, 0.14f, trimC, Mat.METAL, 1.1f)
    p(Shapes.BOX, 0f, -0.4f, 0.01f, 0.022f, 0.56f, 0.07f, bladeC, Mat.METAL, 1.8f)
    edge(Shapes.BOX, 0f, -0.4f, 0.048f, 0.024f, 0.56f, 0.012f, hamon)
    pr(Shapes.BOX, 0f, -0.72f, 0.02f, 0f, -35f, 0f, 0.022f, 0.1f, 0.05f, bladeC, Mat.METAL, 1.8f)
}

/** A crossbow: the stock to the shoulder (+Y), the body and barrel forward (-Y), its bow arms at the front. */
private fun Models.crossbow(heavy: Boolean) {
    val s = if (heavy) 1.35f else 1f
    p(Shapes.BOX, 0f, 0.2f * s, 0f, 0.07f * s, 0.34f * s, 0.12f * s, woodC)                   // stock
    p(Shapes.BOX, 0f, -0.18f * s, 0.02f, 0.11f * s, 0.42f * s, 0.15f * s, gunMetal, Mat.METAL, 1f)
    p(Shapes.CYL, 0f, -0.95f * s, 0.05f, 0.04f * s, 0.6f * s, 0.04f * s, gunDk, Mat.METAL, 1.2f)
    p(Shapes.CYL, 0f, -1.0f * s, 0.05f, 0.055f * s, 0.06f, 0.055f * s, trimC, Mat.METAL, 1.1f)
    p(Shapes.BOX, 0f, -0.25f * s, -0.1f * s, 0.06f, 0.16f * s, 0.1f * s, gunDk, Mat.METAL, 1f)   // magazine
    // The bow arms
    for (side in intArrayOf(-1, 1)) pr(Shapes.BOX, side * 0.2f * s, -0.62f * s, 0.06f, 0f, 0f, side * 12f, 0.42f * s, 0.05f, 0.04f, woodDk)
    if (heavy) {
        // A shield plate on the side, and a heavier muzzle
        p(Shapes.BOX, 0.13f, -0.4f, 0.03f, 0.03f, 0.55f, 0.3f, trimC, Mat.METAL, 1f)
        p(Shapes.BOX, 0f, -1.32f, 0.05f, 0.12f, 0.08f, 0.12f, gunMetal, Mat.METAL, 1.1f)
    }
}

/** On the left arm or in the left hand: the shield, the second blade, the bow, the beetle. */
internal fun Models.kitLeft(type: Int, k: KitState, drawn: Boolean, draw: Float) {
    when {
        type == Gear.DUAL_BLADES && drawn -> { st.push(); st.tr(0f, -0.24f, 0f); st.rx(-60f); shortBlade(); st.pop() }
        type == Gear.BOW && drawn -> { st.push(); st.tr(0f, -0.26f, 0f); bow(draw); st.pop() }
        type == Gear.VAULT_STAFF && k.bug == 0 -> beetle(0.05f, -0.12f, 0f, 0f)
    }
    if (drawn && hasShield(type, k)) shield(type)
}

/** A shield strapped to the left forearm (its face outward from the arm). */
private fun Models.shield(type: Int) {
    val tc = trimC
    when (type) {
        Gear.SWORD_SHIELD -> {
            pr(Shapes.CYL, 0.11f, -0.12f, 0f, 0f, 0f, 90f, 0.26f, 0.035f, 0.26f, shieldFace, Mat.HIDE, 0.5f)
            pr(Shapes.RING, 0.115f, -0.12f, 0f, 0f, 0f, 90f, 0.27f, 0.27f, 0.27f, tc, Mat.METAL, 1f)
            p(Shapes.BALL, 0.115f, -0.12f, 0f, 0.06f, 0.06f, 0.06f, bladeC, Mat.METAL, 1.4f)
        }
        Gear.LANCE, Gear.CANNON_LANCE -> {
            val big = type == Gear.LANCE
            val hY = if (big) 0.95f else 0.75f; val hZ = if (big) 0.6f else 0.5f
            p(Shapes.BOX, 0.1f, -0.15f, 0f, 0.05f, hY, hZ, shieldFace, Mat.HIDE, 0.5f)
            p(Shapes.BOX, 0.125f, -0.15f, 0f, 0.02f, hY - 0.08f, hZ - 0.08f, iron, Mat.METAL, 1f)
            for (s in intArrayOf(-1, 1)) p(Shapes.BOX, 0.1f, -0.15f, s * hZ / 2f, 0.07f, hY, 0.04f, tc, Mat.METAL, 1.1f)
            p(Shapes.BOX, 0.1f, -0.15f + hY / 2f, 0f, 0.07f, 0.04f, hZ, tc, Mat.METAL, 1.1f)
            p(Shapes.BALL, 0.14f, -0.1f, 0f, 0.07f, 0.07f, 0.05f, bladeC, Mat.METAL, 1.4f)
        }
        Gear.BULWARK -> {
            p(Shapes.BOX, 0.1f, -0.15f, 0f, 0.05f, 0.62f, 0.42f, shieldFace, Mat.HIDE, 0.5f)
            pr(Shapes.CYL, 0.125f, -0.2f, 0f, 0f, 0f, 90f, 0.16f, 0.03f, 0.16f, tc, Mat.METAL, 1.1f)
            for (s in intArrayOf(-1, 1)) p(Shapes.BOX, 0.1f, -0.15f, s * 0.21f, 0.07f, 0.62f, 0.03f, tc, Mat.METAL, 1.1f)
        }
    }
}

/** The bow in the left hand: its limbs run up and down (local Z), the string behind (local +Y), drawn back by [draw]. */
private fun Models.bow(draw: Float) {
    val tc = trimC
    p(Shapes.BOX, 0f, 0f, 0f, 0.05f, 0.06f, 0.3f, woodDk)
    for (s in intArrayOf(-1, 1)) {
        // Each limb in three pieces, bending back toward the string as it goes out
        st.push(); st.tr(0f, 0f, s * 0.15f)
        for (i in 0 until 3) {
            st.rx(s * (14f + draw * 10f))
            p(Shapes.BOX, 0f, 0f, s * 0.11f, 0.035f, 0.035f, 0.23f, bladeC, Mat.METAL, 1.2f)
            st.tr(0f, 0f, s * 0.22f)
        }
        p(Shapes.BALL, 0f, 0f, 0f, 0.025f, 0.025f, 0.025f, tc, Mat.METAL, 1f)
        st.point(0f, 0f, 0f, bowTip, if (s < 0) 0 else 3)
        st.pop()
    }
    // The string: from each tip to the drawing hand (straight across when slack)
    val pull = 0.08f + draw * 0.55f
    st.point(0f, pull, 0f, bowTip, 6)
    stringLine(bowTip[0], bowTip[1], bowTip[2], bowTip[6], bowTip[7], bowTip[8])
    stringLine(bowTip[3], bowTip[4], bowTip[5], bowTip[6], bowTip[7], bowTip[8])
    if (draw > 0.3f) {
        // An arrow nocked
        st.push()
        p(Shapes.BOX, 0f, pull / 2f - 0.15f, 0f, 0.014f, pull + 0.4f, 0.014f, woodC)
        p(Shapes.CONE, 0f, -0.35f, 0f, 0.025f, 0.06f, 0.025f, iron, Mat.METAL, 1f)
        st.pop()
    }
}

private val bowTip = FloatArray(9)

/** A thin line between two world points (a bowstring), drawn from the world frame. */
private fun Models.stringLine(ax: Float, ay: Float, az: Float, bx: Float, by: Float, bz: Float) {
    val dx = bx - ax; val dy = by - ay; val dz = bz - az
    val len = sqrt(dx * dx + dy * dy + dz * dz)
    if (len < 0.01f) return
    val horiz = sqrt(dx * dx + dz * dz)
    st.push(); M4.identity(st.m, st.off); st.tr(ax, ay, az)
    st.ry(atan2(dx, dz) * 180f / PIF); st.rx(atan2(horiz, dy) * 180f / PIF)
    p(Shapes.CYL, 0f, 0f, 0f, 0.007f, len, 0.007f, stringC, Mat.HIDE, 0.2f)
    st.pop()
}

/** The weapon put away on the back. */
internal fun Models.kitBack(type: Int, k: KitState) {
    st.push()
    when (type) {
        Gear.GREAT_SWORD -> { st.tr(0f, 0.25f, -0.24f); st.rz(-24f); st.tr(0f, 0.9f, 0f); kitRight(type, k, false) }
        Gear.SWORD_SHIELD -> {
            st.push(); st.tr(0.1f, 0.15f, -0.22f); st.rz(-150f); kitRight(type, k, false); st.pop()
            st.tr(0f, 0.42f, -0.24f); st.ry(90f); st.tr(-0.11f, 0f, 0f); shield(type)
        }
        Gear.DUAL_BLADES -> for (s in intArrayOf(-1, 1)) { st.push(); st.tr(s * 0.12f, 0.12f, -0.2f); st.rz(s * 160f); shortBlade(); st.pop() }
        Gear.HAMMER, Gear.WAR_HORN -> { st.tr(0.05f, -0.15f, -0.27f); st.rz(160f); st.tr(0f, 0f, 0f); kitRight(type, k, false) }
        Gear.LANCE, Gear.CANNON_LANCE -> {
            st.push(); st.tr(0.12f, 0.55f, -0.26f); st.rz(-165f); kitRight(type, k, false); st.pop()
            st.tr(0f, 0.36f, -0.3f); st.ry(90f); st.tr(-0.11f, 0f, 0f); shield(type)
        }
        Gear.SHIFT_AXE -> { st.tr(0.05f, -0.1f, -0.26f); st.rz(160f); kitRight(type, k, false) }
        Gear.BULWARK -> {
            st.push(); st.tr(0.1f, 0.2f, -0.22f); st.rz(-150f); kitRight(type, k, false); st.pop()
            st.tr(0f, 0.42f, -0.26f); st.ry(90f); st.tr(-0.11f, 0f, 0f); shield(type)
        }
        Gear.VAULT_STAFF -> { st.tr(0f, 0.38f, -0.24f); st.rz(-55f); kitRight(type, k, false) }
        Gear.BOW -> {
            st.push(); st.tr(0f, 0.38f, -0.23f); st.ry(90f); st.rx(55f); bow(0f); st.pop()
            // The quiver at the hip
            p(Shapes.CYL, 0.22f, -0.1f, -0.12f, 0.06f, 0.45f, 0.06f, leatherDk)
            for (i in 0 until 4) p(Shapes.BOX, 0.2f + (i % 2) * 0.04f, 0.38f, -0.14f + (i / 2) * 0.04f, 0.01f, 0.1f, 0.03f, bone)
        }
        Gear.LIGHT_XBOW, Gear.HEAVY_XBOW -> { st.tr(0f, 0.3f, -0.25f); st.rz(-30f); st.rx(180f); crossbow(type == Gear.HEAVY_XBOW) }
    }
    st.pop()
}

/** The vault staff's beetle: a green-backed beetle with glowing wing-cases ([flap] its wings beating). */
internal fun Models.beetle(x: Float, y: Float, z: Float, flap: Float) {
    st.push(); st.tr(x, y, z)
    p(Shapes.BLOB, 0f, 0f, 0f, 0.07f, 0.05f, 0.1f, beetleC, Mat.HIDE, 0.8f)
    p(Shapes.BALL, 0f, 0.0f, 0.09f, 0.035f, 0.03f, 0.035f, beetleC, Mat.HIDE, 0.6f)
    p(Shapes.CONE, 0f, 0.02f, 0.12f, 0.012f, 0.08f, 0.012f, beetleLt, Mat.HIDE, 0.6f)
    if (flap > 0f) for (s in intArrayOf(-1, 1)) pr(Shapes.BOX, s * 0.07f, 0.04f, 0f, 0f, 0f, s * (20f + 50f * flap), 0.12f, 0.005f, 0.08f, beetleLt, Mat.PLAIN, 0.3f)
    glow(Shapes.BLOB, 0f, 0.035f, -0.01f, 0.05f, 0.02f, 0.07f, 0.15f, 0.4f, 0.1f)
    st.pop()
}

/** Arrows and bolts in flight, and the beetle when it's out. */
internal fun Models.drawBolts(s: Sink, g: Hunt) {
    sink = s
    for (b in g.bolts) {
        val sp = sqrt(b.vx * b.vx + b.vy * b.vy + b.vz * b.vz).coerceAtLeast(0.01f)
        val horiz = sqrt(b.vx * b.vx + b.vz * b.vz)
        st.reset(); st.tr(b.x, b.y, b.z)
        st.ry(atan2(b.vx, b.vz) * 180f / PIF); st.rx(atan2(horiz, b.vy) * 180f / PIF - 180f)
        when (b.kind) {
            Bolt.ARROW, Bolt.POWER -> {
                val L = if (b.kind == Bolt.POWER) 1.1f else 0.8f
                p(Shapes.BOX, 0f, L / 2f, 0f, 0.016f, L, 0.016f, woodC)
                p(Shapes.CONE, 0f, -0.06f, 0f, 0.03f, 0.08f, 0.03f, iron, Mat.METAL, 1f)
                for (k in 0 until 2) pr(Shapes.BOX, 0f, L - 0.06f, 0f, k * 90f, 0f, 0f, 0.07f, 0.1f, 0.004f, bone)
                if (b.kind == Bolt.POWER) glow(Shapes.BOX, 0f, L / 2f, 0f, 0.05f, L, 0.05f, 0.6f, 0.5f, 0.3f)
                else if (b.elem > 0f && elemGlow > 0f) glow(Shapes.BALL, 0f, 0f, 0f, 0.05f, 0.05f, 0.05f, elemR * 0.6f, elemG * 0.6f, elemB * 0.6f)
            }
            Bolt.PELLET -> glow(Shapes.BALL, 0f, 0f, 0f, 0.04f, 0.04f, 0.04f, 1f, 0.8f, 0.4f)
            Bolt.ELEMENT -> glow(Shapes.BOX, 0f, 0.2f, 0f, 0.06f, 0.4f, 0.06f, elemR + 0.2f, elemG + 0.2f, elemB + 0.2f)
            else -> glow(Shapes.BOX, 0f, 0.2f, 0f, 0.04f, 0.4f, 0.04f, 1.2f, 0.9f, 0.5f)
        }
    }
    val h = g.hunter
    if (g.weapon.type == Gear.VAULT_STAFF && h.k.bug != 0) {
        st.reset()
        val dx = h.k.bugTX - h.k.bugX; val dz = h.k.bugTZ - h.k.bugZ
        st.tr(h.k.bugX, h.k.bugY, h.k.bugZ); st.ry(atan2(dx, dz) * 180f / PIF)
        beetle(0f, 0f, 0f, 0.5f + 0.5f * sin(g.time * 70f))
    }
}
