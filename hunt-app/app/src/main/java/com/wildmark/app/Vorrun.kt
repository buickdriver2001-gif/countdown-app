package com.wildmark.app

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Vorrun, the Pale Thunder: a blind, pale, rubbery cave wyvern, low and heavy. It finds you by smell, bites and
 * shoots its neck out long, swings it round at you, spits balls of lightning that roll in straight lines, and
 * discharges all around itself. Supercharged when angry; tired, its charge only sputters.
 */
object Vorrun : Species(VORRUN) {
    override val name = "VORRUN"
    override val title = "THE PALE THUNDER"
    override val about = "A blind, pale wyvern crackling with lightning. Bites, stretches its neck, discharges all around itself."
    override val stars = 3
    override val maxHp = 11500f
    override val rig = VORRUN_RIG
    override val element = Gear.THUNDER
    override val weak = floatArrayOf(1f, 2f, 0f, 1f)
    override val hitzone = floatArrayOf(0.8f, 0.5f, 0.4f, 0.45f, 0.45f, 0.5f, 0.6f)
    override val titleColor = 0xFF9AC8F0.toInt()
    override val rageText = "Vorrun is supercharged!"
    /** The neck, drawn out long for the stretching bite: soft and open. */
    const val NECK_STRETCHED = 0.8f

    const val BITE = 0; const val STRETCH = 1
    /** The neck swung out sideways and swept across in front of it. */
    const val SWING = 2
    const val CHARGE = 3; const val BOLT = 4; const val BOLT3 = 5
    const val HOP_BOLT = 6; const val HIP = 7; const val POUNCE = 8
    /** A big, clumsy leap that lands belly-first (supercharged, with a discharge as it lands). */
    const val LEAP = 9
    const val SHOCK = 10; const val TURN = 11
    /** Tired, it tries to discharge or spit and only sputters. */
    const val FIZZLE = 12
    const val MOVES = 13
    override val moveLen = floatArrayOf(1.9f, 2.6f, 2.4f, 4.3f, 2.6f, 2.8f, 2.6f, 1.9f, 2.5f, 3.8f, 3.6f, 1.1f, 3.2f)

    override val carves = listOf("Pale Hide" to 30, "Rubbery Skin" to 26, "Thunder Sac" to 16, "Vorrun Fang" to 12, "Pale Webbing" to 10, "Pale Tail Pad" to 4, "Storm Pearl" to 2)
    override val tailCarves = listOf("Vorrun Tail" to 50, "Pale Hide" to 25, "Thunder Sac" to 13, "Pale Tail Pad" to 10, "Storm Pearl" to 2)
    override val rewards = listOf("Pale Hide" to 26, "Rubbery Skin" to 24, "Thunder Sac" to 16, "Pale Webbing" to 12, "Vorrun Fang" to 10, "Pale Tail Pad" to 8, "Storm Pearl" to 4)
    override fun breakReward(part: Int, rnd: Random) = when (part) {
        Monster.HEAD -> if (rnd.nextInt(100) < 12) "Storm Pearl" else "Vorrun Fang"
        Monster.WING_L, Monster.WING_R -> "Pale Webbing"
        else -> "Pale Hide"
    }

    override fun hitzoneNow(g: Hunt, part: Int): Float = if (part == Monster.NECK && g.pose.stretch > 0.35f) NECK_STRETCHED else hitzone[part]

    override fun onStartMove(g: Hunt, mv: Int) {
        val m = g.mon; val h = g.hunter
        when (mv) {
            SWING, HIP -> m.side = if (wrapAngle(atan2(h.x - m.x, h.z - m.z) - m.yaw) > 0f) 1f else -1f
            LEAP -> m.bigCd = if (m.enraged) 20f else 30f
            CHARGE -> m.trip = g.rnd.nextFloat() < 0.3f
            SHOCK -> g.event(Hunt.E_CHARGE, m.x, 2f, m.z)
            BOLT, BOLT3 -> g.event(Hunt.E_CHARGE, g.rig.mouth[0], g.rig.mouth[1], g.rig.mouth[2])
        }
        // Tired, its charge won't come: it only sputters
        if (m.tired && (mv == SHOCK || mv == BOLT || mv == BOLT3)) { m.move = FIZZLE; m.lastMove = FIZZLE }
    }

    override fun ambient(g: Hunt, dt: Float) {
        val m = g.mon
        // Static crawling over its pale hide when it's supercharged; drool when it's tired
        if (m.enraged && g.rnd.nextFloat() < dt * 24f && g.hsCount > 4) { val i = g.rnd.nextInt(g.hsCount); g.zapAt(g.hsX[i], g.hsY[i], g.hsZ[i], g.hsR[i], 3) }
        if (m.enraged && g.rnd.nextFloat() < dt * 6f) g.zapAt(g.rig.mouth[0], g.rig.mouth[1], g.rig.mouth[2], 0.4f, 2)
        if (m.tired && g.rnd.nextFloat() < dt * 4f) g.sparks.add(Spark(g.rig.mouth[0], g.rig.mouth[1] - 0.2f, g.rig.mouth[2], 0f, -0.5f, 0f, 1.2f, Hunt.P_DROP))
    }

    /**
     * A ball of lightning spat to the ground beneath its jaws. It rolls in a straight line the way its head points
     * (turned by [yawOffset] for the fan of three): it never follows you, so step out of its line.
     */
    private fun spitOrb(g: Hunt, yawOffset: Float = 0f) {
        val m = g.mon
        val sx = g.rig.mouth[0]; val sz = g.rig.mouth[2]
        val a = m.yaw + yawOffset
        val sp = if (m.enraged) 10.5f else 9f
        g.shoot(Shot(Shot.ORB, sx, 0.75f, sz, sin(a) * sp, 0f, cos(a) * sp, 2.6f, 16f, 0.95f))
        g.event(Hunt.E_FIRE, sx, 1f, sz)
        // The spit: a crackling streak from its mouth down to where the orb lands
        for (k in 0 until 10) {
            val u = k / 9f
            g.sparks.add(Spark(sx, g.rig.mouth[1] * (1f - u) + 0.7f * u, sz, (g.rnd.nextFloat() - 0.5f) * 3f, (g.rnd.nextFloat() - 0.5f) * 3f, (g.rnd.nextFloat() - 0.5f) * 3f, 0.3f, Hunt.P_ZAP))
        }
    }

    /** The discharge: lightning bursts out from its whole body across the stones. Rolling through it, or distance, saves you. */
    fun discharge(g: Hunt, radius: Float, dmg: Float, bit: Int) {
        val m = g.mon; val h = g.hunter
        if (m.hitMask and bit != 0) return
        m.hitMask = m.hitMask or bit
        g.bodyCentre()
        val cx = g.tmp3[0]; val cz = g.tmp3[2]
        g.event(Hunt.E_SHOCK, cx, 2f, cz)
        g.shake = max(g.shake, 0.55f); g.flash = max(g.flash, 0.3f)
        repeat(110) {
            val a = g.rnd.nextFloat() * 6.283f
            val sp = radius * (1.7f + g.rnd.nextFloat() * 0.5f)
            g.sparks.add(Spark(cx + sin(a) * 1.5f, 0.2f + g.rnd.nextFloat() * 0.5f, cz + cos(a) * 1.5f, sin(a) * sp, g.rnd.nextFloat() * 1.5f, cos(a) * sp, 0.42f + g.rnd.nextFloat() * 0.12f, Hunt.P_ZAP))
        }
        for (i in 0 until g.hsCount) g.zapAt(g.hsX[i], g.hsY[i], g.hsZ[i], g.hsR[i], 6)
        val dx = h.x - cx; val dz = h.z - cz
        if (dx * dx + dz * dz < radius * radius) g.hurtHunter(dmg, cx, cz, false, status = Hunter.ST_SHOCK)
    }

    override fun chooseMove(g: Hunt, dist: Float, rel: Float) {
        val m = g.mon
        val ar = abs(rel)
        val w = FloatArray(MOVES)
        val rage = m.enraged
        val leap = m.bigCd <= 0f && !m.tired && m.fightT > 25f
        if (ar > 2.1f && dist < 13f) {
            // Behind it: it turns, bumps you with its hip, or discharges
            w[TURN] = 1.6f; w[HIP] = 0.6f; w[SHOCK] = if (rage) 2.4f else 1.6f
        } else if (ar > 1.0f && dist < 9f) {
            // At its side: the neck swings round at you
            w[SWING] = 2.0f; w[HIP] = 1.6f; w[TURN] = 1.0f; w[SHOCK] = if (rage) 1.5f else 1.0f
        } else if (dist < 9.5f) {
            w[BITE] = 2.0f; w[STRETCH] = 0.8f; w[SWING] = 0.6f; w[HOP_BOLT] = 0.9f; w[POUNCE] = 0.3f
            w[SHOCK] = if (rage) 1.4f else 0.9f
        } else if (dist < 21f) {
            w[BOLT] = 1.3f; w[BOLT3] = if (rage) 1.5f else 0.8f; w[CHARGE] = 1.4f; w[POUNCE] = 1.2f
            w[STRETCH] = if (dist < 15f) 2.0f else 0.3f
            if (leap) w[LEAP] = 0.9f
        } else {
            w[CHARGE] = 2.2f; w[BOLT] = 1.3f; w[BOLT3] = if (rage) 1.0f else 0.5f; w[POUNCE] = 0.5f
            if (leap) w[LEAP] = 1.0f
        }
        if (ar > 0.7f && dist >= 9.5f) { w[TURN] += 1.6f; w[CHARGE] *= 0.4f; w[BOLT] *= 0.5f; w[BOLT3] *= 0.3f; w[POUNCE] *= 0.4f; w[STRETCH] *= 0.3f; w[LEAP] *= 0.3f }
        if (m.tired) { w[BOLT3] *= 0.3f; w[LEAP] = 0f }
        // Not the same thing twice running (turning aside)
        if (m.lastMove >= 0 && m.lastMove != TURN) w[m.lastMove] *= 0.25f
        val total = w.sum()
        if (total <= 0f) { g.toIdle(0.5f); return }
        var r = g.rnd.nextFloat() * total
        for (i in w.indices) { if (r < w[i]) { g.startMove(i); return }; r -= w[i] }
        g.startMove(BITE)
    }

    override fun updateMove(g: Hunt, dt: Float, dist: Float, toH: Float) {
        val m = g.mon
        val h = g.hunter
        val t = m.t
        when (m.move) {
            BITE -> {
                if (t < 0.75f) g.turnToward(toH, 55f, dt)
                if (t in 0.75f..0.98f) { val v = 9.4f * sin((t - 0.75f) / 0.23f * PI.toFloat()); m.x += sin(m.yaw) * v * dt; m.z += cos(m.yaw) * v * dt }
                if (t in 0.8f..1.02f) {
                    if (t - dt < 0.8f) g.event(Hunt.E_BITE, g.rig.mouth[0], g.rig.mouth[1], g.rig.mouth[2])
                    g.bodyHit(1 shl Monster.HEAD or (1 shl Monster.NECK), 16f, false, 1)
                }
            }
            STRETCH -> {
                // Draws its head back, then the neck shoots out to more than twice its length and snaps shut
                if (t < 0.95f) g.turnToward(toH, 60f, dt)
                if (t in 1.02f..1.3f) {
                    if (t - dt < 1.02f) g.event(Hunt.E_BITE, g.rig.mouth[0], g.rig.mouth[1], g.rig.mouth[2])
                    g.bodyHit(1 shl Monster.HEAD, 20f, false, 1)
                }
            }
            SWING -> {
                // The neck pulls round to the far side, then sweeps across in front, long and low
                if (t < 0.5f) g.turnToward(toH, 40f, dt)
                if (t in 1.0f..1.42f) {
                    if (t - dt < 1.0f) g.event(Hunt.E_BITE, g.rig.mouth[0], g.rig.mouth[1], g.rig.mouth[2])
                    g.bodyHit(1 shl Monster.HEAD or (1 shl Monster.NECK), 18f, false, 1)
                }
            }
            CHARGE -> {
                if (t < 1.0f) { g.turnToward(toH, 70f, dt); m.walkAmt *= 0.95f }
                else if (t < 3.0f) {
                    if (t < 1.5f) g.turnToward(toH, 35f, dt)
                    g.walk(11f * (0.25f + 0.75f * ease((t - 1.0f) / 0.4f)), dt)
                    g.bodyHit(1 shl Monster.HEAD or (1 shl Monster.BODY) or (1 shl Monster.LEGS) or (1 shl Monster.NECK), 22f, true, 1)
                    for (tr in Land.TREES) {
                        val tx = tr[0] - m.x; val tz = tr[1] - m.z
                        if (tx * tx + tz * tz < (tr[2] + 3.0f) * (tr[2] + 3.0f) && abs(wrapAngle(atan2(tx, tz) - m.yaw)) < 0.8f) {
                            m.state = WState.DAZED; m.t = 0f; m.move = -1; m.downLen = 3.0f
                            g.event(Hunt.E_CRASH, m.x, 3f, m.z); g.shake = max(g.shake, 0.7f)
                            g.note("Vorrun crashes into a column!", 0xFFF0D890.toInt())
                            repeat(40) { g.sparks.add(Spark(tr[0] + (g.rnd.nextFloat() - 0.5f) * 3f, 2f + g.rnd.nextFloat() * 6f, tr[1] + (g.rnd.nextFloat() - 0.5f) * 3f, (g.rnd.nextFloat() - 0.5f) * 3f, g.rnd.nextFloat() * 2f, (g.rnd.nextFloat() - 0.5f) * 3f, 2f, Hunt.P_DUST)) }
                            return
                        }
                    }
                } else {
                    if (m.trip && t < 3.1f) {
                        g.topple(2.2f)
                        repeat(20) { g.sparks.add(Spark(m.x + (g.rnd.nextFloat() - 0.5f) * 4f, 0.2f, m.z + (g.rnd.nextFloat() - 0.5f) * 4f, (g.rnd.nextFloat() - 0.5f) * 3f, 1f, (g.rnd.nextFloat() - 0.5f) * 3f, 1.2f, Hunt.P_DUST)) }
                        return
                    }
                    val v = 11f * (1f - ease((t - 3.0f) / 0.8f))
                    m.x += sin(m.yaw) * v * dt; m.z += cos(m.yaw) * v * dt
                    if (t > 3.4f) g.turnToward(toH, 70f, dt)
                    m.walkAmt *= 0.95f
                    if (g.rnd.nextFloat() < dt * 20f) g.sparks.add(Spark(m.x, 0.1f, m.z, (g.rnd.nextFloat() - 0.5f) * 2f, 0.8f, (g.rnd.nextFloat() - 0.5f) * 2f, 1f, Hunt.P_DUST))
                }
            }
            BOLT -> {
                // It aims while it rears; its head is set well before it spits, and the orb runs straight from there
                if (t < 0.85f) g.turnToward(toH, 60f, dt)
                m.walkAmt *= 0.9f
                if (t < 1.25f && g.rnd.nextFloat() < dt * 30f) g.zapAt(g.rig.mouth[0], g.rig.mouth[1], g.rig.mouth[2], 0.5f, 1)
                if (t >= 1.3f && m.shots == 0) { m.shots = 1; spitOrb(g) }
            }
            BOLT3 -> {
                // Three at once, fanned out from where its head points
                if (t < 0.9f) g.turnToward(toH, 60f, dt)
                m.walkAmt *= 0.9f
                if (t < 1.35f && g.rnd.nextFloat() < dt * 40f) g.zapAt(g.rig.mouth[0], g.rig.mouth[1], g.rig.mouth[2], 0.6f, 1)
                if (t >= 1.4f && m.shots == 0) { m.shots = 1; for (o in floatArrayOf(-0.42f, 0f, 0.42f)) spitOrb(g, o) }
            }
            HOP_BOLT -> {
                if (t in 0.35f..0.85f) {
                    val k = (t - 0.35f) / 0.5f
                    m.x -= sin(m.yaw) * 12f * dt; m.z -= cos(m.yaw) * 12f * dt
                    m.y = sin(k * PI.toFloat()) * 1.8f
                    if (t - dt < 0.35f) { g.event(Hunt.E_WING, m.x, 3f, m.z); g.dust(0f) }
                } else m.y = max(0f, m.y - dt * 6f)
                if (t > 0.85f && t - dt <= 0.85f) g.footstep()
                if (t < 1.0f) g.turnToward(toH, 60f, dt)
                if (t >= 1.4f && m.shots == 0) { m.shots = 1; spitOrb(g) }
            }
            HIP -> {
                if (t in 0.65f..0.85f) {
                    val lx = cos(m.yaw); val lz = -sin(m.yaw)
                    val v = 23.5f * sin((t - 0.65f) / 0.2f * PI.toFloat())
                    m.x += lx * m.side * v * dt; m.z += lz * m.side * v * dt
                    g.bodyHit(1 shl Monster.BODY or (1 shl Monster.LEGS) or (1 shl Monster.TAIL), 15f, true, 1)
                }
                if (t > 0.86f && t - dt <= 0.86f) g.footstep()
            }
            POUNCE -> {
                if (t < 0.85f) {
                    g.turnToward(toH, 70f, dt)
                    val ax = h.x - m.x; val az = h.z - m.z
                    val ad = sqrt(ax * ax + az * az).coerceAtLeast(0.1f)
                    val go = min(ad - 3.5f, 11f).coerceAtLeast(0f)
                    m.tx = m.x + ax / ad * go; m.tz = m.z + az / ad * go
                    m.fromX = m.x; m.fromZ = m.z
                } else if (t < 1.35f) {
                    val k = (t - 0.85f) / 0.5f
                    m.x = m.fromX + (m.tx - m.fromX) * k; m.z = m.fromZ + (m.tz - m.fromZ) * k
                    m.y = sin(k * PI.toFloat()) * 3.0f
                    if (t - dt < 0.85f) g.event(Hunt.E_WING, m.x, 3f, m.z)
                } else {
                    m.y = 0f
                    if (m.hitMask and 1 == 0) { m.hitMask = m.hitMask or 1; g.landHit(4.0f, 20f, 2f) }
                }
            }
            LEAP -> {
                // Crouches low, flapping its small wings, then heaves itself up and comes down belly-first where you were,
                // and takes a while to get up again
                if (t < 1.2f) {
                    g.turnToward(toH, 50f, dt)
                    val ax = h.x - m.x; val az = h.z - m.z
                    val ad = sqrt(ax * ax + az * az).coerceAtLeast(0.1f)
                    val go = min(ad - 1.5f, 16f).coerceAtLeast(0f)
                    m.tx = m.x + ax / ad * go; m.tz = m.z + az / ad * go
                    m.fromX = m.x; m.fromZ = m.z
                    if (t > 0.9f && t - dt <= 0.9f) { g.event(Hunt.E_WING, m.x, 3f, m.z); g.dust(0f) }
                } else if (t < 2.0f) {
                    val k = (t - 1.2f) / 0.8f
                    m.x = m.fromX + (m.tx - m.fromX) * k; m.z = m.fromZ + (m.tz - m.fromZ) * k
                    m.y = sin(k * PI.toFloat()) * 6.5f
                    if (t - dt < 1.2f) g.event(Hunt.E_WING, m.x, 3f, m.z)
                } else {
                    m.y = 0f
                    if (m.hitMask and 1 == 0) {
                        m.hitMask = m.hitMask or 1
                        g.landHit(4.5f, 24f, 1f)
                        if (m.enraged) discharge(g, 7f, 18f, 2)
                    }
                }
            }
            SHOCK -> {
                // Crouches as the charge builds, g.sparks crawling over it faster and faster; then it all bursts out at once
                // (supercharged, it bursts twice, the second wider)
                m.walkAmt *= 0.9f
                if (t < 0.5f) g.turnToward(toH, 45f, dt)
                val charging = t < 1.5f || (m.enraged && t in 2.0f..2.4f)
                if (charging && g.hsCount > 0) {
                    val k = if (t < 1.5f) t / 1.5f else (t - 2.0f) / 0.4f
                    if (g.rnd.nextFloat() < dt * (20f + 100f * k)) { val i = g.rnd.nextInt(g.hsCount); g.zapAt(g.hsX[i], g.hsY[i], g.hsZ[i], g.hsR[i], 2) }
                }
                if (t >= 1.5f) discharge(g, 8f, 24f, 1)
                if (m.enraged && t >= 2.4f) discharge(g, 10.5f, 20f, 2)
            }
            FIZZLE -> {
                // The charge builds... and sputters out. It stands there drooling, open to attack
                m.walkAmt *= 0.9f
                if (t < 1.4f && g.hsCount > 0 && g.rnd.nextFloat() < dt * 25f) { val i = g.rnd.nextInt(g.hsCount); g.zapAt(g.hsX[i], g.hsY[i], g.hsZ[i], g.hsR[i], 1) }
                if (t >= 1.5f && m.shots == 0) {
                    m.shots = 1
                    g.event(Hunt.E_COUGH, g.rig.mouth[0], g.rig.mouth[1], g.rig.mouth[2])
                    g.zapAt(g.rig.mouth[0], g.rig.mouth[1], g.rig.mouth[2], 0.5f, 8)
                }
            }
            TURN -> {
                g.turnToward(toH, 200f, dt)
                m.y = sin((t / 1.1f).coerceIn(0f, 1f) * PI.toFloat()) * 0.45f
                if (t > 1.0f && t - dt <= 1.0f) g.footstep()
            }
        }
    }

    override fun movePose(g: Hunt, q: WPose, t: Float) {
        val m = g.mon
        when (m.move) {
            BITE -> {
                val pull = ease(t / 0.7f) * (1f - ease((t - 0.75f) / 0.08f))
                val bite = ease((t - 0.75f) / 0.1f) * (1f - ease((t - 1.05f) / 0.5f))
                q.neckPitch = -20f * pull + 40f * bite; q.headPitch = -12f * pull + 12f * bite
                q.jaw = 0.35f * pull + (if (bite > 0.1f && bite < 0.8f) 1f else 0.2f) * bite
                q.chestPitch = 8f * bite; q.bodyPitch = 6f * bite; q.crouch = 0.2f * pull + 0.3f * bite; q.stretch = 0.2f * bite
            }
            STRETCH -> {
                // The neck coils back, then shoots out low and long, jaws wide
                val coil = ease(t / 0.9f) * (1f - ease((t - 0.97f) / 0.06f))
                val out = ease((t - 0.95f) / 0.1f) * (1f - ease((t - 1.45f) / 0.6f))
                q.neckPitch = -40f * coil + 26f * out; q.headPitch = -16f * coil + 16f * out
                q.stretch = out; q.jaw = 0.5f * coil + (if (t < 1.3f) 1f else 0.3f) * out
                q.crouch = 0.25f * coil + 0.35f * out; q.bodyPitch = -8f * coil + 10f * out; q.chestPitch = 6f * out
                q.look = 1f - 0.5f * out; q.wingOpen = 0.12f * coil
            }
            SWING -> {
                // Pulls its neck round to the far side, then sweeps it across in front, long and low
                val wind = ease(t / 0.9f)
                val sweep = ease((t - 0.98f) / 0.42f)
                val settle = ease((t - 1.5f) / 0.7f)
                val a = if (t < 0.98f) -70f * m.side * wind else (-70f * m.side + 155f * m.side * sweep) * (1f - settle)
                q.neckYaw = a; q.neckPitch = 20f * wind * (1f - settle); q.headPitch = 10f * wind * (1f - settle)
                q.stretch = (0.55f * sin(sweep * PI.toFloat()) + 0.2f * wind) * (1f - settle)
                q.jaw = 0.6f * wind * (1f - settle); q.crouch = 0.3f * wind * (1f - settle); q.bodyRoll = -6f * m.side * wind * (1f - sweep) + 6f * m.side * sweep * (1f - settle)
                q.tailYaw = 30f * m.side * (wind - sweep) * (1f - settle); q.look = 0.15f
            }
            CHARGE -> {
                val wind = ease(t / 1.0f); val run = if (t > 1.0f && t < 3.05f) 1f else 0f
                val stop = ease((t - 3.0f) / 0.6f)
                q.crouch = 0.35f * wind * (1f - stop); q.neckPitch = (22f * wind + 8f * run) * (1f - stop); q.headPitch = 10f * wind * (1f - stop)
                q.bodyPitch = (8f * wind + 4f * run) * (1f - stop); q.wingOpen = (0.15f * wind + 0.2f * run) * (1f - stop)
                q.wingFlap = sin(g.time * 9f) * 14f * run; q.jaw = 0.35f * run; q.neckYaw = sin(g.time * 9f) * 8f * run
            }
            BOLT, BOLT3 -> {
                // Rears up, mouth crackling, then thrusts its head down and spits at the ground
                val at = if (m.move == BOLT3) 1.4f else 1.3f
                val rear = ease((t - 0.3f) / (at - 0.4f)) * (1f - ease((t - at) / 0.06f))
                val spit = ease((t - at) / 0.06f) * (1f - ease((t - at - 0.3f) / 0.6f))
                q.bodyPitch = -12f * rear + 6f * spit; q.neckPitch = -40f * rear + 38f * spit; q.headPitch = -22f * rear + 16f * spit
                q.jaw = 0.55f * rear + spit; q.wingOpen = 0.18f * rear + 0.2f * spit; q.wingFwd = 0.12f * rear; q.crouch = 0.35f * spit
                q.look = 1f - rear * 0.7f
                if (m.move == BOLT3) { q.wingOpen += 0.2f * spit; q.shake = 1.5f * spit }
            }
            SHOCK -> {
                val charge = ease(t / 1.3f) * (1f - ease((t - 3.0f) / 0.5f))
                var burst = ease((t - 1.48f) / 0.05f) * (1f - ease((t - 1.9f) / 0.4f))
                if (m.enraged) burst = max(burst, ease((t - 2.38f) / 0.05f) * (1f - ease((t - 2.8f) / 0.4f)))
                q.crouch = 0.65f * charge - 0.15f * burst; q.bodyPitch = 5f * charge - 4f * burst
                q.neckPitch = 24f * charge - 40f * burst; q.headPitch = 12f * charge - 22f * burst
                q.jaw = 0.25f * charge + burst; q.wingOpen = 0.15f * charge + 0.5f * burst; q.wingFwd = 0.1f * charge
                q.shake = 3f * charge * (1f - burst); q.look = 1f - charge; q.tailPitch = 12f * burst
                q.legL = 6f * charge; q.legR = 6f * charge; q.kneeL = 20f * charge; q.kneeR = 20f * charge
            }
            HOP_BOLT -> {
                val hop = if (t in 0.3f..0.9f) 1f else 0f
                val spit = ease((t - 1.35f) / 0.08f) * (1f - ease((t - 1.7f) / 0.6f))
                q.wingOpen = 0.6f * hop + 0.15f * spit; q.wingFlap = if (hop > 0f) 30f - 50f * ((t - 0.3f) / 0.6f) else 0f
                q.crouch = 0.3f * (1f - hop) * ease(t / 0.3f) + 0.3f * spit; q.neckPitch = 36f * spit - 10f * hop; q.headPitch = 16f * spit; q.jaw = spit
                q.legL = 20f * hop; q.legR = 20f * hop; q.kneeL = 25f * hop; q.kneeR = 25f * hop
            }
            HIP -> {
                val wind = ease(t / 0.6f) * (1f - ease((t - 0.65f) / 0.1f)); val hit = ease((t - 0.65f) / 0.1f) * (1f - ease((t - 0.9f) / 0.6f))
                q.bodyRoll = (-8f * wind + 16f * hit) * m.side; q.crouch = 0.3f * wind + 0.2f * hit; q.tailYaw = 25f * m.side * (wind - hit)
                q.neckYaw = 20f * m.side * hit; q.wingOpen = 0.15f * hit
            }
            POUNCE -> {
                val crouch = ease(t / 0.8f) * (1f - ease((t - 0.85f) / 0.08f))
                val air = if (t in 0.85f..1.35f) 1f else 0f
                val land = ease((t - 1.35f) / 0.06f) * (1f - ease((t - 1.5f) / 0.7f))
                q.crouch = 0.75f * crouch - 0.15f * air + 0.6f * land; q.bodyPitch = 10f * crouch - 6f * air + 8f * land
                q.wingOpen = 0.25f * crouch + 0.6f * air + 0.3f * land; q.wingFlap = -25f * air + 20f * crouch
                q.legL = -15f * air; q.legR = -15f * air; q.neckPitch = 15f * crouch + 25f * land; q.jaw = 0.6f * air + 0.4f * land
            }
            LEAP -> {
                // A heavy crouch with its small wings beating, a lumbering leap, a belly-flop, then hauling itself up
                val crouch = ease(t / 1.0f) * (1f - ease((t - 1.2f) / 0.08f))
                val flapping = if (t in 0.6f..2.0f) 1f else 0f
                val air = if (t in 1.2f..2.0f) 1f else 0f
                val flop = ease((t - 2.0f) / 0.08f) * (1f - ease((t - 2.9f) / 0.75f))
                q.crouch = 0.9f * crouch - 0.2f * air + 1.3f * flop; q.bodyPitch = 12f * crouch - 10f * air + 6f * flop
                q.wingOpen = 0.35f * crouch + 0.75f * flapping * (1f - flop) + 0.4f * flop; q.wingFlap = sin(g.time * 11f) * 32f * flapping * (1f - flop) - 20f * flop
                q.legL = -18f * air + 30f * flop; q.legR = -18f * air + 30f * flop; q.kneeL = 40f * flop; q.kneeR = 40f * flop
                q.neckPitch = 14f * crouch - 12f * air + 34f * flop; q.headPitch = 10f * flop; q.jaw = 0.5f * air + 0.5f * flop
                q.tailPitch = -10f * air; q.look = 1f - flop
            }
            FIZZLE -> {
                val charge = ease(t / 1.3f) * (1f - ease((t - 1.5f) / 0.2f))
                val slump = ease((t - 1.5f) / 0.3f) * (1f - ease((t - 2.8f) / 0.4f))
                q.crouch = 0.55f * charge + 0.4f * slump; q.neckPitch = 24f * charge + 38f * slump; q.headPitch = 10f * charge + 14f * slump
                q.jaw = 0.25f * charge + 0.5f * slump; q.shake = 2.5f * charge + 1.2f * slump * sin(g.time * 9f); q.look = 1f - charge
                q.wingOpen = 0.12f * charge + 0.08f * slump; q.tailPitch = -6f * slump
            }
            TURN -> { val k = sin((t / 1.1f).coerceIn(0f, 1f) * PI.toFloat()); q.crouch = 0.3f * k; q.wingOpen = 0.15f * k; q.tailPitch = 8f * k }
        }
    }

    override fun buildSpheres(g: Hunt) {
        val R = WyvernRig
        val sp = g.rig.spec
        g.sphere(R.HEAD, 0f, 0.05f, 0.95f, 0.95f, Monster.HEAD)
        g.sphere(R.NECK0 + 1, 0f, 0f, 0.4f, 0.76f, Monster.NECK)
        g.sphere(R.NECK0 + 3, 0f, 0f, 0.4f, 0.7f, Monster.NECK)
        g.sphere(R.CHEST, 0f, -0.1f, 0.15f, 1.3f, Monster.BODY)
        g.sphere(R.PELVIS, 0f, 0.0f, 0.7f, 1.55f, Monster.BODY)
        for (b in intArrayOf(R.LEG_L, R.LEG_R)) {
            g.sphere(b, 0f, -0.45f, 0f, 0.8f, Monster.LEGS)
            g.sphere(b + 1, 0f, -0.45f, 0f, 0.55f, Monster.LEGS)
            g.sphere(b + 3, 0f, 0f, 0.3f, 0.5f, Monster.LEGS)
        }
        for ((side, b) in intArrayOf(R.WING_L, R.WING_R).withIndex()) {
            val part = if (side == 0) Monster.WING_L else Monster.WING_R
            g.sphere(b, sp.arm * 0.5f, 0f, 0f, 0.6f, part)
            g.sphere(b + 1, sp.fore * 0.5f, 0f, 0f, 0.6f, part)
            g.sphere(b + 4, sp.finger[1] * 0.6f, 0f, 0f, 0.7f, part)
        }
        val tailN = if (g.mon.tailCut) tailCutAt else WyvernRig.TAIL_N
        for (i in 1 until tailN) g.sphere(R.TAIL0 + i, 0f, 0f, sp.tailLen[i] * 0.5f, sp.tailR[i] + 0.12f, Monster.TAIL)
    }

    override fun glow(m: Monster): Float {
        if (m.state == WState.DEAD) return 0f
        var k = if (m.enraged) 0.45f + 0.15f * sin(m.t * 9f) else 0f
        if (m.state == WState.MOVE) {
            val t = m.t
            k = max(k, when (m.move) {
                SHOCK -> {
                    val a = ease(t / 1.45f) * (1f - ease((t - 1.55f) / 0.25f))
                    val b = if (m.enraged) ease((t - 2.0f) / 0.38f) * (1f - ease((t - 2.45f) / 0.25f)) else 0f
                    1.5f * max(a, b)
                }
                BOLT, BOLT3, HOP_BOLT -> 0.7f * ease((t - 0.3f) / 0.8f) * (1f - ease((t - 1.45f) / 0.3f))
                LEAP -> if (m.enraged) ease((t - 1.4f) / 0.6f) * (1f - ease((t - 2.2f) / 0.4f)) * 1.2f else 0f
                SWING -> 0.35f * ease((t - 0.6f) / 0.4f) * (1f - ease((t - 1.5f) / 0.4f))
                else -> 0f
            })
        }
        return k
    }

    override fun hitTime(g: Hunt, t: Float): Float {
        val m = g.mon
        g.bodyCentre()
        val bx = g.hunter.x - g.tmp3[0]; val bz = g.hunter.z - g.tmp3[2]
        val bodyD = sqrt(bx * bx + bz * bz)
        return when (m.move) {
            BITE -> 0.8f; STRETCH -> 1.02f
            SWING -> if (g.distTo() < 10f) 1.0f else -1f
            CHARGE -> if (t < 1.0f) 1.0f + g.distTo() / 11f - 0.5f else if (t < 3.0f && g.distTo() < 8f) t + 0.15f else -1f
            HIP -> 0.65f; POUNCE -> 1.35f
            LEAP -> { val dx = g.hunter.x - m.tx; val dz = g.hunter.z - m.tz; if (t < 2.0f && dx * dx + dz * dz < 30f) 2.0f else -1f }
            SHOCK -> if (t < 1.5f && bodyD < 9.5f) 1.5f else if (m.enraged && t < 2.4f && bodyD < 12f) 2.4f else -1f
            else -> -1f
        }
    }

    override fun shotTime(g: Hunt): Float = if (g.mon.shots != 0) -1f else when (g.mon.move) { BOLT -> 1.3f; BOLT3, HOP_BOLT -> 1.4f; else -> -1f }
}
