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
 * Kaelos, the Sky Flame: a great red fire wyvern, armoured in dark plates, with swept horns and a spiked club of a
 * tail. It bites, spins its tail round, charges, spits fireballs that burst into flame where they land (three in a
 * row when it's angry), hops back to fire, and takes to the air: to rain fire from above, or to dive at you with
 * poisoned talons. The hardest of the hunts.
 */
object Kaelos : Species(KAELOS) {
    override val name = "KAELOS"
    override val title = "THE SKY FLAME"
    override val about = "A great fire wyvern. Fireballs, a spiked tail, and it flies: fire from above or a poisoned dive."
    override val stars = 5
    override val maxHp = 16000f
    override val rig = RigSpec(
        pelvisH = 2.75f, neckLen = 0.78f, stretch = 0.3f, neckBase = floatArrayOf(-32f, 8f, 11f, 13f),
        tailLen = floatArrayOf(0.92f, 0.86f, 0.8f, 0.75f, 0.7f, 0.66f, 0.62f, 0.58f, 0.55f, 0.52f),
        tailR = floatArrayOf(0.95f, 0.84f, 0.74f, 0.65f, 0.57f, 0.5f, 0.43f, 0.37f, 0.32f, 0.28f),
        thigh = 1.5f, shin = 1.3f, meta = 0.8f, arm = 1.9f, fore = 2.5f, finger = floatArrayOf(4.7f, 4.2f, 3.4f),
        scale = 1.15f)
    override val element = Gear.FIRE
    override val weak = floatArrayOf(1f, 0f, 1.5f, 1f)
    override val hitzone = floatArrayOf(0.85f, 0.55f, 0.45f, 0.5f, 0.5f, 0.5f, 0.65f)
    override val titleColor = 0xFFFF8A5A.toInt()
    override val glowColor = floatArrayOf(1.3f, 0.55f, 0.15f)
    override val headBreak = 520f
    override val wingBreak = 440f
    override val tailBreak = 600f
    override val rageText = "Kaelos is enraged!"

    const val BITE = 0; const val BITE2 = 1; const val SPIN = 2; const val CHARGE = 3; const val FIRE = 4; const val FIRE3 = 5
    const val HOP_FIRE = 6; const val HIP = 7; const val POUNCE = 8; const val FLY = 9; const val FIZZLE = 10; const val TURN = 11
    const val MOVES = 12
    /** Every move runs this much slower than its quick first version: readable, never a flurry. */
    private const val S = 1.2f
    override val moveLen = floatArrayOf(1.25f, 1.9f, 2.3f, 3.7f, 1.9f, 3.1f, 2.0f, 1.4f, 1.8f, 7.6f, 2.4f, 0.9f).map { it * S }.toFloatArray()

    override val carves = listOf("Kaelos Scale" to 30, "Kaelos Shell" to 26, "Inferno Sac" to 16, "Kaelos Webbing" to 12, "Kaelos Crest" to 8, "Kaelos Plate" to 6, "Sky Ruby" to 2)
    override val tailCarves = listOf("Kaelos Tail" to 50, "Kaelos Scale" to 22, "Inferno Sac" to 14, "Kaelos Plate" to 10, "Sky Ruby" to 4)
    override val rewards = listOf("Kaelos Scale" to 24, "Kaelos Shell" to 22, "Inferno Sac" to 16, "Kaelos Webbing" to 14, "Kaelos Crest" to 10, "Kaelos Plate" to 10, "Sky Ruby" to 4)
    override fun breakReward(part: Int, rnd: Random) = when (part) {
        Monster.HEAD -> if (rnd.nextInt(100) < 12) "Sky Ruby" else "Kaelos Crest"
        Monster.WING_L, Monster.WING_R -> if (rnd.nextInt(100) < 15) "Kaelos Plate" else "Kaelos Webbing"
        else -> "Kaelos Scale"
    }
    override fun breakText(part: Int) = if (part == Monster.HEAD) "Horns broken!" else super.breakText(part)

    override fun onStartMove(g: Hunt, mv: Int) {
        val m = g.mon; val h = g.hunter
        when (mv) {
            SPIN -> m.turnTo = m.yaw
            HIP -> m.side = if (wrapAngle(atan2(h.x - m.x, h.z - m.z) - m.yaw) > 0f) 1f else -1f
            FLY -> { m.bigCd = if (m.enraged) 30f else 40f; m.shots = if (g.rnd.nextFloat() < 0.5f) 0 else 1 }
            CHARGE -> m.trip = g.rnd.nextFloat() < 0.15f
            FIRE, FIRE3 -> g.event(Hunt.E_CHARGE, g.rig.mouth[0], g.rig.mouth[1], g.rig.mouth[2])
        }
        if ((mv == FIRE || mv == FIRE3) && m.tired) { m.move = FIZZLE; m.lastMove = FIZZLE }
    }

    override fun ambient(g: Hunt, dt: Float) {
        val m = g.mon
        // Smoke curling from its jaws when it's angry; when it's tired, only smoke
        if ((m.enraged || m.tired) && g.rnd.nextFloat() < dt * 5f)
            g.sparks.add(Spark(g.rig.mouth[0], g.rig.mouth[1], g.rig.mouth[2], (g.rnd.nextFloat() - 0.5f) * 0.4f, 0.8f, (g.rnd.nextFloat() - 0.5f) * 0.4f, 1.5f, Hunt.P_SMOKE))
        if (m.enraged && g.rnd.nextFloat() < dt * 8f)
            g.sparks.add(Spark(g.rig.mouth[0], g.rig.mouth[1], g.rig.mouth[2], (g.rnd.nextFloat() - 0.5f) * 0.6f, 0.6f, (g.rnd.nextFloat() - 0.5f) * 0.6f, 0.4f, Hunt.P_FLAME))
    }

    /** A fireball from its mouth, aimed to come down on (aimX, aimZ) (turned by [yawOffset] for a fan). */
    private fun fireball(g: Hunt, aimX: Float, aimZ: Float, speed: Float, yawOffset: Float = 0f) {
        val sx = g.rig.mouth[0]; val sy = g.rig.mouth[1]; val sz = g.rig.mouth[2]
        var dx = aimX - sx; var dz = aimZ - sz
        if (yawOffset != 0f) {
            val c = cos(yawOffset); val s = sin(yawOffset)
            val nx = dx * c + dz * s; val nz = -dx * s + dz * c; dx = nx; dz = nz
        }
        val hd = sqrt(dx * dx + dz * dz).coerceAtLeast(0.5f)
        val t = (hd / speed).coerceAtLeast(0.25f)
        // (falls at 3 m/s/s: see the hunt's fire)
        val vy = (0.5f - sy) / t + 1.5f * t
        g.shoot(Shot(Shot.FIRE, sx, sy, sz, dx / hd * speed, vy, dz / hd * speed, 4f, 18f, 0.95f))
        g.event(Hunt.E_FIRE, sx, sy, sz)
    }

    /** The wind of its wings: dust, and (with [stagger]) it staggers you if you're close. */
    private fun gust(g: Hunt, radius: Float, stagger: Float) {
        val m = g.mon; val h = g.hunter
        g.dust(0f)
        if (stagger <= 0f) return
        val dx = h.x - m.x; val dz = h.z - m.z
        if (dx * dx + dz * dz < radius * radius && !g.invulnerable && (h.state == HState.IDLE || h.state == HState.SWING || h.state == HState.DRINK)) {
            h.state = HState.STAGGER; h.t = 0f; h.stunLen = stagger
            val l = sqrt(dx * dx + dz * dz).coerceAtLeast(0.1f)
            h.vx = dx / l * 3f; h.vz = dz / l * 3f
        }
    }

    override fun chooseMove(g: Hunt, dist: Float, rel: Float) {
        val m = g.mon
        val ar = abs(rel)
        val w = FloatArray(MOVES)
        val rage = m.enraged
        if (ar > 2.1f && dist < 12f) {
            w[SPIN] = 3f; w[TURN] = 1.5f; w[HIP] = 0.4f
        } else if (ar > 1.0f && dist < 8f) {
            w[HIP] = 2.5f; w[SPIN] = 1.6f; w[TURN] = 1.2f
        } else if (dist < 8.5f) {
            w[BITE] = 2.4f; w[BITE2] = if (rage) 2f else 0.6f; w[HOP_FIRE] = 1.2f; w[SPIN] = 0.9f; w[HIP] = 0.5f
        } else if (dist < 20f) {
            w[FIRE] = 1.9f; w[FIRE3] = if (rage) 1.6f else 0.3f; w[CHARGE] = 1.3f; w[POUNCE] = 1.5f
        } else {
            w[CHARGE] = 2.2f; w[FIRE] = 1.8f; w[FIRE3] = if (rage) 1.2f else 0f; w[POUNCE] = 0.6f
        }
        if (ar > 0.7f && dist >= 8f) { w[TURN] += 1.6f; w[CHARGE] *= 0.4f; w[FIRE] *= 0.5f; w[FIRE3] *= 0.3f; w[POUNCE] *= 0.4f }
        if (m.bigCd <= 0f && !m.tired && m.fightT > 30f) w[FLY] = if (dist > 8f) 1.4f else 0.8f
        if (m.tired) { w[FIRE3] = 0f; w[FLY] = 0f }
        g.pickMove(w, TURN, BITE)
    }

    override fun updateMove(g: Hunt, dt0: Float, dist: Float, toH: Float) {
        val m = g.mon
        val h = g.hunter
        val t = m.t / S
        val dt = dt0 / S
        when (m.move) {
            BITE, BITE2 -> {
                val bites = if (m.move == BITE2) 2 else 1
                for (b in 0 until bites) {
                    val o = b * 0.55f
                    if (t in o..o + 0.45f) g.turnToward(toH, 70f, dt)
                    if (t in o + 0.45f..o + 0.65f) { m.x += sin(m.yaw) * 6f * dt; m.z += cos(m.yaw) * 6f * dt }
                    if (t in o + 0.5f..o + 0.72f) {
                        if (t - dt < o + 0.5f) g.event(Hunt.E_BITE, g.rig.mouth[0], g.rig.mouth[1], g.rig.mouth[2])
                        g.bodyHit(1 shl Monster.HEAD or (1 shl Monster.NECK), 17f, false, 1 shl b)
                    }
                }
            }
            SPIN -> {
                if (t < 0.7f) m.yaw = wrapAngle(m.yaw - dt * 0.7f)
                if (t in 0.75f..1.35f) {
                    val k = ease((t - 0.75f) / 0.6f)
                    m.yaw = wrapAngle(m.turnTo - 0.49f + k * 2f * PI.toFloat())
                    m.turnRate = 9f
                    if (t - dt < 0.75f) g.event(Hunt.E_SPIN, m.x, 1.5f, m.z)
                    g.bodyHit(1 shl Monster.TAIL or (1 shl Monster.BODY), 20f, true, 1)
                }
                if (t > 1.35f && t < 1.6f) m.turnRate *= 0.8f
            }
            CHARGE -> {
                if (t < 0.7f) { g.turnToward(toH, 90f, dt); m.walkAmt *= 0.95f }
                else if (t < 2.5f && !passed(g)) {
                    if (t < 1.4f) g.turnToward(toH, 45f, dt)
                    g.walk(13f, dt)
                    g.bodyHit(1 shl Monster.HEAD or (1 shl Monster.BODY) or (1 shl Monster.LEGS) or (1 shl Monster.NECK), 22f, true, 1)
                    for (tr in Land.TREES) {
                        val tx = tr[0] - m.x; val tz = tr[1] - m.z
                        if (tx * tx + tz * tz < (tr[2] + 3.0f) * (tr[2] + 3.0f) && abs(wrapAngle(atan2(tx, tz) - m.yaw)) < 0.8f) {
                            m.state = WState.DAZED; m.t = 0f; m.move = -1; m.downLen = 2.6f
                            g.event(Hunt.E_CRASH, m.x, 3f, m.z); g.shake = max(g.shake, 0.7f)
                            g.note("Kaelos crashes into a column!", 0xFFF0D890.toInt())
                            repeat(40) { g.sparks.add(Spark(tr[0] + (g.rnd.nextFloat() - 0.5f) * 3f, 2f + g.rnd.nextFloat() * 6f, tr[1] + (g.rnd.nextFloat() - 0.5f) * 3f, (g.rnd.nextFloat() - 0.5f) * 3f, g.rnd.nextFloat() * 2f, (g.rnd.nextFloat() - 0.5f) * 3f, 2f, Hunt.P_DUST)) }
                            return
                        }
                    }
                } else {
                    if (m.ty == 0f) m.ty = t   // (when the run ended: it may stop early, once it's run past you)
                    if (m.trip && t < m.ty + 0.1f) {
                        g.topple(1.8f)
                        repeat(20) { g.sparks.add(Spark(m.x + (g.rnd.nextFloat() - 0.5f) * 4f, 0.2f, m.z + (g.rnd.nextFloat() - 0.5f) * 4f, (g.rnd.nextFloat() - 0.5f) * 3f, 1f, (g.rnd.nextFloat() - 0.5f) * 3f, 1.2f, Hunt.P_DUST)) }
                        return
                    }
                    // Skids to a stop, turning back toward you
                    val v = 13f * (1f - ease((t - m.ty) / 0.7f))
                    m.x += sin(m.yaw) * v * dt; m.z += cos(m.yaw) * v * dt
                    g.turnToward(toH, 120f, dt)
                    m.walkAmt *= 0.95f
                    if (g.rnd.nextFloat() < dt0 * 20f) g.sparks.add(Spark(m.x, 0.1f, m.z, (g.rnd.nextFloat() - 0.5f) * 2f, 0.8f, (g.rnd.nextFloat() - 0.5f) * 2f, 1f, Hunt.P_DUST))
                }
            }
            FIRE, FIZZLE -> {
                if (t < 0.85f) g.turnToward(toH, 80f, dt)
                m.walkAmt *= 0.9f
                if (t >= 0.95f && m.shots == 0) {
                    m.shots = 1
                    if (m.move == FIRE) fireball(g, h.x + h.vx * 0.3f, h.z + h.vz * 0.3f, 21f)
                    else {
                        g.event(Hunt.E_COUGH, g.rig.mouth[0], g.rig.mouth[1], g.rig.mouth[2])
                        repeat(16) { g.sparks.add(Spark(g.rig.mouth[0], g.rig.mouth[1], g.rig.mouth[2], (g.rnd.nextFloat() - 0.5f) * 1.5f, g.rnd.nextFloat() * 1.2f, (g.rnd.nextFloat() - 0.5f) * 1.5f, 1.6f, Hunt.P_SMOKE)) }
                    }
                }
            }
            FIRE3 -> {
                if (t < 0.85f) g.turnToward(toH, 90f, dt)
                val times = floatArrayOf(0.95f, 1.6f, 2.25f)
                if (m.shots < 3 && t >= times[m.shots]) {
                    fireball(g, h.x, h.z, 22f, floatArrayOf(-0.32f, 0f, 0.32f)[m.shots])
                    m.shots++
                }
            }
            HOP_FIRE -> {
                if (t in 0.25f..0.75f) {
                    val k = (t - 0.25f) / 0.5f
                    m.x -= sin(m.yaw) * 14f * dt; m.z -= cos(m.yaw) * 14f * dt
                    m.y = sin(k * PI.toFloat()) * 1.6f
                    if (t - dt < 0.25f) { g.event(Hunt.E_WING, m.x, 3f, m.z); gust(g, 6f, 0f) }
                } else m.y = max(0f, m.y - dt0 * 6f)
                if (t > 0.75f && t - dt <= 0.75f) g.footstep()
                if (t < 1f) g.turnToward(toH, 60f, dt)
                if (t >= 1.05f && m.shots == 0) {
                    m.shots = 1
                    if (m.tired) g.event(Hunt.E_COUGH, g.rig.mouth[0], g.rig.mouth[1], g.rig.mouth[2]) else fireball(g, h.x, h.z, 24f)
                }
            }
            HIP -> {
                if (t in 0.45f..0.65f) {
                    val lx = cos(m.yaw); val lz = -sin(m.yaw)
                    m.x += lx * m.side * 16f * dt; m.z += lz * m.side * 16f * dt
                    g.bodyHit(1 shl Monster.BODY or (1 shl Monster.LEGS) or (1 shl Monster.TAIL), 16f, true, 1)
                }
                if (t > 0.66f && t - dt <= 0.66f) g.footstep()
            }
            POUNCE -> {
                if (t < 0.55f) {
                    g.turnToward(toH, 90f, dt)
                    val ax = h.x - m.x; val az = h.z - m.z
                    val ad = sqrt(ax * ax + az * az).coerceAtLeast(0.1f)
                    val go = min(ad - 3.0f, 12f).coerceAtLeast(0f)
                    m.tx = m.x + ax / ad * go; m.tz = m.z + az / ad * go
                    m.fromX = m.x; m.fromZ = m.z
                } else if (t < 1.0f) {
                    val k = (t - 0.55f) / 0.45f
                    m.x = m.fromX + (m.tx - m.fromX) * k; m.z = m.fromZ + (m.tz - m.fromZ) * k
                    m.y = sin(k * PI.toFloat()) * 2.6f
                    if (t - dt < 0.55f) g.event(Hunt.E_WING, m.x, 3f, m.z)
                } else {
                    m.y = 0f
                    if (m.hitMask and 1 == 0) { m.hitMask = m.hitMask or 1; g.landHit(3.6f, 20f, 1.6f) }
                }
            }
            FLY -> fly(g, t, dt, dt0, toH)
            TURN -> {
                g.turnToward(toH, 260f, dt)
                m.y = sin((t / 0.9f).coerceIn(0f, 1f) * PI.toFloat()) * 0.5f
                if (t > 0.85f && t - dt <= 0.85f) g.footstep()
            }
        }
    }

    /** Has the charge run past the hunter (the hunter well behind it)? Then it pulls up. */
    private fun passed(g: Hunt): Boolean {
        val m = g.mon; val h = g.hunter
        val dx = h.x - m.x; val dz = h.z - m.z
        return dx * sin(m.yaw) + dz * cos(m.yaw) < -6f
    }

    /** Up into the air: either fire from above, or a dive with its poisoned talons. Then down again. */
    private fun fly(g: Hunt, t: Float, dt: Float, dt0: Float, toH: Float) {
        val m = g.mon; val h = g.hunter
        val flapPeriod = 0.62f
        if ((t / flapPeriod).toInt() != ((t - dt) / flapPeriod).toInt()) g.event(Hunt.E_WING, m.x, m.y + 3f, m.z)
        when {
            t < 1.3f -> {
                g.turnToward(toH, 60f, dt)
                if (t > 0.4f) m.y = min(6f, m.y + dt * 7f)
                if (t > 0.6f && t - dt <= 0.6f) gust(g, 8f, 0.8f)
            }
            t < 5.6f -> {
                // Hovering: it drifts to keep its distance and faces you
                m.y += (6f + sin(t * 2.4f) * 0.3f - m.y) * min(1f, dt0 * 3f)
                g.turnToward(toH, 70f, dt)
                val dx = h.x - m.x; val dz = h.z - m.z; val d = sqrt(dx * dx + dz * dz)
                if (m.shots == 0) {
                    if (d < 9f) { m.x -= sin(m.yaw) * 2.5f * dt; m.z -= cos(m.yaw) * 2.5f * dt }
                    if ((t >= 2.2f && m.hitMask and 2 == 0) || (t >= 3.6f && m.hitMask and 4 == 0)) {
                        m.hitMask = m.hitMask or (if (t < 3.6f) 2 else 4)
                        fireball(g, h.x, h.z, 24f)
                    }
                } else {
                    // Talon dive: rises, then strikes down at where you stood
                    if (t < 2.4f) { m.tx = h.x; m.tz = h.z; m.fromX = m.x; m.fromZ = m.z }
                    else if (t < 3.1f) {
                        val k = ease((t - 2.4f) / 0.7f)
                        m.x = m.fromX + (m.tx - m.fromX) * k; m.z = m.fromZ + (m.tz - m.fromZ) * k
                        m.y = 6f - 4.6f * sin(k * PI.toFloat() * 0.5f)
                        g.bodyHit(1 shl Monster.LEGS, 22f, true, 8, status = Hunter.ST_POISON)
                    } else if (t < 3.8f) {
                        m.y += (5.5f - m.y) * min(1f, dt0 * 3f)
                    }
                }
            }
            else -> {
                // Landing
                m.y = max(0f, m.y - dt0 * 3.5f)
                if (m.y <= 0f && m.hitMask and 16 == 0) { m.hitMask = m.hitMask or 16; g.footstep(); gust(g, 7f, 0.6f) }
            }
        }
    }

    override fun airborne(m: Monster): Boolean = m.y > 1.5f && (m.move == FLY || m.move == POUNCE || m.move == HOP_FIRE)

    override fun movePose(g: Hunt, q: WPose, t0: Float) {
        val m = g.mon
        val t = t0 / S
        val time = g.time
        when (m.move) {
            BITE, BITE2 -> {
                val bites = if (m.move == BITE2) 2 else 1
                var best = 0f; var pull = 0f
                for (b in 0 until bites) {
                    val o = b * 0.55f
                    pull = max(pull, ease((t - o) / 0.4f) * (1f - ease((t - o - 0.45f) / 0.08f)))
                    best = max(best, ease((t - o - 0.45f) / 0.1f) * (1f - ease((t - o - 0.75f) / 0.4f)))
                }
                q.neckPitch = -18f * pull + 42f * best; q.headPitch = -10f * pull + 12f * best
                q.jaw = 0.35f * pull + (if (best > 0.1f && best < 0.8f) 1f else 0.2f) * best
                q.chestPitch = 8f * best; q.bodyPitch = 6f * best; q.crouch = 0.2f * pull + 0.35f * best
            }
            SPIN -> {
                val coil = ease(t / 0.7f) * (1f - ease((t - 0.75f) / 0.1f))
                val spin = ease((t - 0.7f) / 0.1f) * (1f - ease((t - 1.35f) / 0.5f))
                q.crouch = 0.5f * coil + 0.55f * spin; q.tailYaw = -60f * coil + 35f * spin; q.tailPitch = 8f * coil - 6f * spin
                q.neckYaw = 25f * coil - 15f * spin; q.bodyRoll = 4f * coil - 6f * spin; q.wingOpen = 0.3f * spin; q.look = 1f - spin
            }
            CHARGE -> {
                val wind = ease(t / 0.7f); val run = if (t > 0.7f && t < 2.95f) 1f else 0f
                val stop = ease((t - 2.9f) / 0.5f)
                q.crouch = 0.4f * wind * (1f - stop); q.neckPitch = (25f * wind + 6f * run) * (1f - stop); q.headPitch = 12f * wind * (1f - stop)
                q.bodyPitch = (8f * wind + 4f * run) * (1f - stop); q.wingOpen = (0.25f * wind + 0.15f * run) * (1f - stop)
                q.wingFlap = sin(time * 10f) * 10f * run; q.jaw = 0.25f * run
            }
            FIRE, FIZZLE, FIRE3 -> {
                val shots = if (m.move == FIRE3) 3 else 1
                var rear = 0f; var spit = 0f; var yaw = 0f
                for (s in 0 until shots) {
                    val o = s * 0.65f
                    val r = ease((t - o - 0.4f) / 0.5f) * (1f - ease((t - o - 0.92f) / 0.06f))
                    val sp = ease((t - o - 0.92f) / 0.06f) * (1f - ease((t - o - 1.2f) / (if (s == shots - 1) 0.6f else 0.25f)))
                    if (r > rear) rear = r
                    if (sp > spit) spit = sp
                    if (r > 0.01f || sp > 0.01f) yaw = if (shots == 3) floatArrayOf(-20f, 0f, 20f)[s] else 0f
                }
                q.bodyPitch = -10f * rear + 4f * spit; q.neckPitch = -45f * rear + 15f * spit; q.headPitch = -25f * rear
                q.jaw = 0.4f * rear + spit; q.wingOpen = 0.3f * rear + 0.2f * spit; q.wingFwd = 0.15f * rear; q.neckYaw = yaw
                if (m.move == FIZZLE) {
                    val droop = ease((t - 1.0f) / 0.3f)
                    q.neckPitch += 60f * droop; q.headPitch += 30f * droop; q.crouch = 0.45f * droop
                    q.shake = 2.5f * droop * (1f - ease((t - 2f) / 0.4f)); q.look = 1f - droop
                }
            }
            HOP_FIRE -> {
                val hop = if (t in 0.2f..0.8f) 1f else 0f
                val spit = ease((t - 0.95f) / 0.08f) * (1f - ease((t - 1.3f) / 0.6f))
                q.wingOpen = 0.85f * hop + 0.2f * spit; q.wingFlap = if (hop > 0f) 30f - 50f * ((t - 0.2f) / 0.6f) else 0f
                q.crouch = 0.3f * (1f - hop) * ease(t / 0.2f); q.neckPitch = 35f * spit - 10f * hop; q.headPitch = 18f * spit; q.jaw = spit
                q.legL = 20f * hop; q.legR = 20f * hop; q.kneeL = 25f * hop; q.kneeR = 25f * hop
            }
            HIP -> {
                val wind = ease(t / 0.42f) * (1f - ease((t - 0.45f) / 0.1f)); val hit = ease((t - 0.45f) / 0.1f) * (1f - ease((t - 0.7f) / 0.6f))
                q.bodyRoll = (-8f * wind + 16f * hit) * m.side; q.crouch = 0.3f * wind + 0.2f * hit; q.tailYaw = 25f * m.side * (wind - hit)
                q.neckYaw = 20f * m.side * hit; q.wingOpen = 0.25f * hit
            }
            POUNCE -> {
                val crouch = ease(t / 0.5f) * (1f - ease((t - 0.55f) / 0.08f))
                val air = if (t in 0.55f..1.0f) 1f else 0f
                val land = ease((t - 1.0f) / 0.06f) * (1f - ease((t - 1.15f) / 0.6f))
                q.crouch = 0.9f * crouch - 0.2f * air + 0.8f * land; q.bodyPitch = 10f * crouch - 6f * air + 8f * land
                q.wingOpen = 0.4f * crouch + 0.9f * air + 0.4f * land; q.wingFlap = -25f * air + 20f * crouch
                q.legL = -15f * air; q.legR = -15f * air; q.neckPitch = 15f * crouch + 25f * land; q.jaw = 0.6f * air
            }
            FLY -> {
                val up = if (t < 5.6f) 1f else 1f - ease((t - 5.6f) / 1.6f)
                q.wingOpen = up; q.wingFlap = sin(t * 10.1f) * 38f * up
                q.crouch = if (t < 0.6f) 0.7f * ease(t / 0.4f) else -0.2f * up
                q.legL = 18f * up; q.legR = 18f * up; q.kneeL = 30f * up; q.kneeR = 30f * up; q.tailPitch = -14f * up; q.neckPitch = 12f * up
                if (m.shots == 1 && t in 2.2f..3.3f) {
                    val dive = ease((t - 2.3f) / 0.2f) * (1f - ease((t - 3.0f) / 0.3f))
                    q.bodyPitch = -25f * dive; q.legL = 45f * dive + 18f * (1f - dive); q.legR = 45f * dive + 18f * (1f - dive); q.jaw = 0.5f * dive
                }
                if (m.shots == 0) for (o in floatArrayOf(2.2f, 3.6f)) {
                    val r = ease((t - o + 0.5f) / 0.45f) * (1f - ease((t - o) / 0.4f))
                    q.neckPitch -= 30f * r; q.jaw = max(q.jaw, r)
                }
            }
            TURN -> { val k = sin((t / 0.9f).coerceIn(0f, 1f) * PI.toFloat()); q.crouch = 0.4f * k; q.wingOpen = 0.3f * k; q.tailPitch = 8f * k }
        }
    }

    override fun buildSpheres(g: Hunt) {
        val R = WyvernRig
        val sp = g.rig.spec
        g.sphere(R.HEAD, 0f, 0.05f, 1.05f, 1.0f, Monster.HEAD)
        g.sphere(R.NECK0 + 1, 0f, 0f, 0.4f, 0.72f, Monster.NECK)
        g.sphere(R.NECK0 + 3, 0f, 0f, 0.4f, 0.66f, Monster.NECK)
        g.sphere(R.CHEST, 0f, -0.1f, 0.2f, 1.45f, Monster.BODY)
        g.sphere(R.PELVIS, 0f, 0.1f, 0.7f, 1.45f, Monster.BODY)
        for (b in intArrayOf(R.LEG_L, R.LEG_R)) {
            g.sphere(b, 0f, -0.7f, 0f, 0.78f, Monster.LEGS)
            g.sphere(b + 1, 0f, -0.6f, 0f, 0.55f, Monster.LEGS)
            g.sphere(b + 3, 0f, 0f, 0.35f, 0.5f, Monster.LEGS)
        }
        for ((side, b) in intArrayOf(R.WING_L, R.WING_R).withIndex()) {
            val part = if (side == 0) Monster.WING_L else Monster.WING_R
            g.sphere(b, sp.arm * 0.5f, 0f, 0f, 0.6f, part)
            g.sphere(b + 1, sp.fore * 0.5f, 0f, 0f, 0.6f, part)
            g.sphere(b + 4, sp.finger[1] * 0.6f, 0f, 0f, 0.7f, part)
        }
        val tailN = if (g.mon.tailCut) tailCutAt else R.TAIL_N
        for (i in 1 until tailN) g.sphere(R.TAIL0 + i, 0f, 0f, sp.tailLen[i] * 0.5f, sp.tailR[i] + 0.12f, Monster.TAIL)
    }

    override fun glow(m: Monster): Float {
        if (m.state == WState.DEAD || m.tired) return 0f
        var k = if (m.enraged) 0.35f + 0.1f * sin(m.t * 7f) else 0f
        if (m.state == WState.MOVE) {
            val t = m.t / S
            k = max(k, when (m.move) {
                FIRE, HOP_FIRE -> 0.8f * ease((t - 0.4f) / 0.5f) * (1f - ease((t - 1.0f) / 0.3f))
                FIRE3 -> 0.8f * ease((t - 0.4f) / 0.5f) * (1f - ease((t - 2.4f) / 0.3f))
                FLY -> if (m.shots == 0 && t in 1.5f..4f) 0.6f else 0f
                else -> 0f
            })
        }
        return k
    }

    override fun hitTime(g: Hunt, t0: Float): Float {
        val m = g.mon
        val t = t0 / S
        val r = when (m.move) {
            BITE -> 0.5f
            BITE2 -> if (t < 0.55f) 0.5f else 1.05f
            SPIN -> 0.75f
            CHARGE -> if (t < 0.7f) 0.7f + max(0f, g.distTo() - 9f) / 13f else if (t < 2.5f && g.distTo() < 10f) t + 0.12f else -1f
            HIP -> 0.45f; POUNCE -> 1.0f
            FLY -> if (m.shots == 1 && t < 3.0f) 2.6f else if (t < 0.6f) 0.6f else -1f
            else -> -1f
        }
        return if (r < 0f) -1f else r * S
    }

    override fun shotTime(g: Hunt): Float {
        val m = g.mon
        val t = m.t / S
        val r = when (m.move) {
            FIRE -> if (m.shots == 0) 0.95f else -1f
            FIRE3 -> if (m.shots < 3) floatArrayOf(0.95f, 1.6f, 2.25f)[m.shots] else -1f
            HOP_FIRE -> if (m.shots == 0) 1.05f else -1f
            FLY -> if (m.shots == 0 && t < 3.6f) (if (t < 2.2f) 2.2f else 3.6f) else -1f
            else -> -1f
        }
        return if (r < 0f) -1f else r * S
    }
}
