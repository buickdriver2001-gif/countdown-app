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
 * Rukka, the Ember Beak: a jumpy bird wyvern on long legs, with a hooked beak and two great fan-like ears it throws
 * open when it's angry. It pecks (three times in a row), charges about flailing (and trips over itself), lobs balls
 * of burning oil, whips its tail round, beats up gusts with its wings, and in a temper hops and stamps. The easiest
 * of the hunts: a good first quarry.
 */
object Rukka : Species(RUKKA) {
    override val name = "RUKKA"
    override val title = "THE EMBER BEAK"
    override val about = "A jumpy bird wyvern with great fan ears. Pecks, charges, lobs burning oil. A good first hunt."
    override val stars = 2
    override val maxHp = 6800f
    override val rig = RigSpec(
        pelvisH = 2.45f, neckLen = 0.62f, stretch = 0.2f, neckBase = floatArrayOf(-58f, 12f, 14f, 14f),
        tailLen = floatArrayOf(0.75f, 0.72f, 0.7f, 0.68f, 0.66f, 0.64f, 0.62f, 0.6f, 0.58f, 0.56f),
        tailR = floatArrayOf(0.55f, 0.47f, 0.4f, 0.34f, 0.29f, 0.25f, 0.21f, 0.18f, 0.15f, 0.13f),
        thigh = 1.3f, shin = 1.45f, meta = 0.85f, arm = 1.4f, fore = 1.8f, finger = floatArrayOf(3.2f, 2.8f, 2.2f),
        scale = 1.0f, chestY = 0.25f, chestZ = 1.6f, neckY = 0.3f, neckZ = 0.7f, mouthY = -0.1f, mouthZ = 1.25f,
        tailY = 0.15f, tailZ = -0.6f, tailPitch0 = 8f, tailPitchN = 1.5f, legX = 0.6f, legY = -0.2f, legZ = 0.1f,
        legSwing = 30f, legLift = 40f, waddle = 4f, sway = 0.05f, counter = 2f, shoulderX = 0.55f, shoulderY = 0.45f, shoulderZ = 0.3f)
    override val element = Gear.FIRE
    override val weak = floatArrayOf(1f, 0f, 1f, 2f)
    override val hitzone = floatArrayOf(0.9f, 0.6f, 0.5f, 0.65f, 0.65f, 0.55f, 0.6f)
    override val partNames = arrayOf("HEAD", "NECK", "BODY", "LEFT WING", "RIGHT WING", "LEGS", "TAIL")
    override val titleColor = 0xFFFFB26A.toInt()
    override val glowColor = floatArrayOf(1.3f, 0.6f, 0.18f)
    override val headBreak = 320f
    override val wingBreak = 280f
    override val tailBreak = 360f
    override val rageText = "Rukka throws open its ears in a rage!"

    const val PECK = 0; const val PECK3 = 1; const val CHARGE = 2; const val SPIT = 3; const val SPIT3 = 4; const val HOP_SPIT = 5
    const val WHIP = 6; const val FLAP = 7; const val TANTRUM = 8; const val TURN = 9; const val FIZZLE = 10
    const val MOVES = 11
    override val moveLen = floatArrayOf(1.5f, 2.6f, 3.6f, 2.0f, 2.9f, 2.0f, 2.0f, 1.8f, 3.2f, 1.0f, 2.2f)

    override val carves = listOf("Rukka Scale" to 32, "Rukka Shell" to 26, "Flame Sac" to 14, "Rukka Webbing" to 12, "Rukka Ear" to 8, "Ember Plume" to 3)
    override val tailCarves = listOf("Rukka Tail" to 50, "Rukka Scale" to 25, "Flame Sac" to 14, "Ember Plume" to 4)
    override val rewards = listOf("Rukka Scale" to 24, "Rukka Shell" to 22, "Flame Sac" to 16, "Rukka Webbing" to 14, "Rukka Ear" to 10, "Rukka Tail" to 8, "Ember Plume" to 5)
    override fun breakReward(part: Int, rnd: Random) = when (part) {
        Monster.HEAD -> if (rnd.nextInt(100) < 15) "Ember Plume" else "Rukka Ear"
        Monster.WING_L, Monster.WING_R -> "Rukka Webbing"
        else -> "Rukka Scale"
    }
    override fun breakText(part: Int) = if (part == Monster.HEAD) "Ears torn!" else super.breakText(part)

    /** How far its ears are thrown open (angry, roaring): for its looks. */
    fun earsOpen(m: Monster): Float = if (m.state == WState.DEAD) 0.2f else if (m.enraged || m.state == WState.ROAR) 1f else 0.15f

    override fun onStartMove(g: Hunt, mv: Int) {
        val m = g.mon
        when (mv) {
            WHIP -> m.turnTo = m.yaw
            CHARGE -> m.trip = g.rnd.nextFloat() < 0.35f
            SPIT, SPIT3 -> g.event(Hunt.E_CHARGE, g.rig.mouth[0], g.rig.mouth[1], g.rig.mouth[2])
        }
        if ((mv == SPIT || mv == SPIT3) && m.tired) { m.move = FIZZLE; m.lastMove = FIZZLE }
    }

    override fun ambient(g: Hunt, dt: Float) {
        val m = g.mon
        if (m.enraged && g.rnd.nextFloat() < dt * 6f)
            g.sparks.add(Spark(g.rig.mouth[0], g.rig.mouth[1], g.rig.mouth[2], (g.rnd.nextFloat() - 0.5f) * 0.6f, 0.5f, (g.rnd.nextFloat() - 0.5f) * 0.6f, 0.35f, Hunt.P_FLAME))
        if (m.tired && g.rnd.nextFloat() < dt * 3f)
            g.sparks.add(Spark(g.rig.mouth[0], g.rig.mouth[1], g.rig.mouth[2], 0f, 0.6f, 0f, 1.2f, Hunt.P_SMOKE))
    }

    /** A ball of burning oil lobbed high, to come down on (aimX, aimZ) (turned by [yawOffset] for a fan). */
    private fun lob(g: Hunt, aimX: Float, aimZ: Float, yawOffset: Float = 0f) {
        val sx = g.rig.mouth[0]; val sy = g.rig.mouth[1]; val sz = g.rig.mouth[2]
        var dx = aimX - sx; var dz = aimZ - sz
        if (yawOffset != 0f) {
            val c = cos(yawOffset); val s = sin(yawOffset)
            val nx = dx * c + dz * s; val nz = -dx * s + dz * c; dx = nx; dz = nz
        }
        val hd = sqrt(dx * dx + dz * dz).coerceIn(2f, 22f)
        val speed = 11f
        val t = hd / speed
        val vy = (0.5f - sy) / t + 1.5f * t
        val l = sqrt(dx * dx + dz * dz).coerceAtLeast(0.1f)
        g.shoot(Shot(Shot.FIRE, sx, sy, sz, dx / l * speed, vy, dz / l * speed, 4f, 14f, 0.8f))
        g.event(Hunt.E_FIRE, sx, sy, sz)
    }

    private fun gust(g: Hunt, radius: Float, stagger: Float) {
        val m = g.mon; val h = g.hunter
        g.dust(0f)
        val dx = h.x - m.x; val dz = h.z - m.z
        if (dx * dx + dz * dz < radius * radius && !g.invulnerable && (h.state == HState.IDLE || h.state == HState.SWING || h.state == HState.DRINK)) {
            h.state = HState.STAGGER; h.t = 0f; h.stunLen = stagger
            val l = sqrt(dx * dx + dz * dz).coerceAtLeast(0.1f)
            h.vx = dx / l * 3.5f; h.vz = dz / l * 3.5f
        }
    }

    override fun chooseMove(g: Hunt, dist: Float, rel: Float) {
        val m = g.mon
        val ar = abs(rel)
        val w = FloatArray(MOVES)
        val rage = m.enraged
        if (ar > 2.0f && dist < 9f) {
            w[WHIP] = 2.6f; w[TURN] = 1.6f; w[FLAP] = 0.8f
        } else if (ar > 1.0f && dist < 7f) {
            w[WHIP] = 1.6f; w[TURN] = 1.6f; w[FLAP] = 1.0f
        } else if (dist < 7f) {
            w[PECK] = 2.2f; w[PECK3] = if (rage) 2.0f else 1.0f; w[HOP_SPIT] = 1.2f; w[FLAP] = 0.8f
            if (rage) w[TANTRUM] = 1.2f
        } else if (dist < 18f) {
            w[SPIT] = 1.6f; w[SPIT3] = if (rage) 1.6f else 0.4f; w[CHARGE] = 1.8f; w[PECK3] = 0.4f
        } else {
            w[CHARGE] = 2.4f; w[SPIT] = 1.4f; w[SPIT3] = if (rage) 1.0f else 0.2f
        }
        if (ar > 0.7f && dist >= 7f) { w[TURN] += 1.8f; w[CHARGE] *= 0.3f; w[SPIT] *= 0.5f; w[SPIT3] *= 0.3f }
        if (m.tired) { w[SPIT3] = 0f; w[TANTRUM] = 0f }
        g.pickMove(w, TURN, PECK)
    }

    override fun updateMove(g: Hunt, dt: Float, dist: Float, toH: Float) {
        val m = g.mon
        val h = g.hunter
        val t = m.t
        when (m.move) {
            PECK, PECK3 -> {
                val pecks = if (m.move == PECK3) 3 else 1
                for (b in 0 until pecks) {
                    val o = b * 0.65f
                    if (t in o..o + 0.5f) g.turnToward(toH, 70f, dt)
                    if (t in o + 0.5f..o + 0.7f) { m.x += sin(m.yaw) * 5f * dt; m.z += cos(m.yaw) * 5f * dt }
                    if (t in o + 0.55f..o + 0.72f) {
                        if (t - dt < o + 0.55f) g.event(Hunt.E_BITE, g.rig.mouth[0], g.rig.mouth[1], g.rig.mouth[2])
                        g.bodyHit(1 shl Monster.HEAD or (1 shl Monster.NECK), 12f, false, 1 shl b)
                    }
                }
            }
            CHARGE -> {
                if (t < 0.8f) { g.turnToward(toH, 90f, dt); m.walkAmt *= 0.95f }
                else if (t < 2.7f) {
                    if (t < 1.3f) g.turnToward(toH, 55f, dt)
                    g.walk(10f, dt)
                    g.bodyHit(1 shl Monster.HEAD or (1 shl Monster.BODY) or (1 shl Monster.LEGS) or (1 shl Monster.NECK), 16f, true, 1)
                    for (tr in Land.TREES) {
                        val tx = tr[0] - m.x; val tz = tr[1] - m.z
                        if (tx * tx + tz * tz < (tr[2] + 2.0f) * (tr[2] + 2.0f) && abs(wrapAngle(atan2(tx, tz) - m.yaw)) < 0.8f) {
                            m.state = WState.DAZED; m.t = 0f; m.move = -1; m.downLen = 3.0f
                            g.event(Hunt.E_CRASH, m.x, 2f, m.z); g.shake = max(g.shake, 0.5f)
                            g.note("Rukka runs headlong into a column!", 0xFFF0D890.toInt())
                            return
                        }
                    }
                } else {
                    if (m.trip && t < 2.8f) {
                        g.note("Rukka trips over its own feet!", 0xFFF0D890.toInt())
                        g.topple(2.4f)
                        return
                    }
                    val v = 10f * (1f - ease((t - 2.7f) / 0.6f))
                    m.x += sin(m.yaw) * v * dt; m.z += cos(m.yaw) * v * dt
                    g.turnToward(toH, 120f, dt)
                    m.walkAmt *= 0.95f
                }
            }
            SPIT, FIZZLE -> {
                if (t < 0.9f) g.turnToward(toH, 80f, dt)
                m.walkAmt *= 0.9f
                if (t >= 1.05f && m.shots == 0) {
                    m.shots = 1
                    if (m.move == SPIT) lob(g, h.x + h.vx * 0.3f, h.z + h.vz * 0.3f)
                    else {
                        g.event(Hunt.E_COUGH, g.rig.mouth[0], g.rig.mouth[1], g.rig.mouth[2])
                        repeat(14) { g.sparks.add(Spark(g.rig.mouth[0], g.rig.mouth[1], g.rig.mouth[2], (g.rnd.nextFloat() - 0.5f) * 1.5f, g.rnd.nextFloat() * 1.2f, (g.rnd.nextFloat() - 0.5f) * 1.5f, 1.5f, Hunt.P_SMOKE)) }
                    }
                }
            }
            SPIT3 -> {
                if (t < 0.9f) g.turnToward(toH, 90f, dt)
                val times = floatArrayOf(1.0f, 1.5f, 2.0f)
                if (m.shots < 3 && t >= times[m.shots]) { lob(g, h.x, h.z, floatArrayOf(-0.35f, 0f, 0.35f)[m.shots]); m.shots++ }
            }
            HOP_SPIT -> {
                if (t in 0.25f..0.7f) {
                    val k = (t - 0.25f) / 0.45f
                    m.x -= sin(m.yaw) * 13f * dt; m.z -= cos(m.yaw) * 13f * dt
                    m.y = sin(k * PI.toFloat()) * 1.4f
                    if (t - dt < 0.25f) { g.event(Hunt.E_WING, m.x, 2f, m.z); g.dust(0f) }
                } else m.y = max(0f, m.y - dt * 6f)
                if (t > 0.7f && t - dt <= 0.7f) g.footstep()
                if (t < 1f) g.turnToward(toH, 70f, dt)
                if (t >= 1.05f && m.shots == 0) { m.shots = 1; if (m.tired) g.event(Hunt.E_COUGH, g.rig.mouth[0], g.rig.mouth[1], g.rig.mouth[2]) else lob(g, h.x, h.z) }
            }
            WHIP -> {
                if (t < 0.65f) m.yaw = wrapAngle(m.yaw - dt * 0.6f)
                if (t in 0.7f..1.2f) {
                    val k = ease((t - 0.7f) / 0.5f)
                    m.yaw = wrapAngle(m.turnTo - 0.4f + k * 2f * PI.toFloat())
                    m.turnRate = 10f
                    if (t - dt < 0.7f) g.event(Hunt.E_SPIN, m.x, 1.2f, m.z)
                    g.bodyHit(1 shl Monster.TAIL, 14f, true, 1)
                }
                if (t > 1.2f) m.turnRate *= 0.8f
            }
            FLAP -> {
                if (t < 0.5f) g.turnToward(toH, 60f, dt)
                if (t in 0.4f..1.4f) m.y = sin((t - 0.4f) / 1.0f * PI.toFloat()) * 0.8f else m.y = max(0f, m.y - dt * 4f)
                if (t > 0.7f && t - dt <= 0.7f) { g.event(Hunt.E_WING, m.x, 2f, m.z); gust(g, 7f, 0.7f) }
                if (t > 1.1f && t - dt <= 1.1f) { g.event(Hunt.E_WING, m.x, 2f, m.z); gust(g, 7f, 0.7f) }
            }
            TANTRUM -> {
                // Hops on the spot three times, stamping and squawking: don't stand underneath
                g.turnToward(toH, 90f, dt)
                for (k in 0 until 3) {
                    val o = 0.5f + k * 0.8f
                    if (t in o..o + 0.35f) m.y = sin((t - o) / 0.35f * PI.toFloat()) * 1.1f
                    if (t >= o + 0.35f && t - dt < o + 0.35f) {
                        m.y = 0f
                        if (m.hitMask and (1 shl k) == 0) { m.hitMask = m.hitMask or (1 shl k); g.landHit(3.4f, 14f, 0.6f) }
                    }
                }
            }
            TURN -> {
                g.turnToward(toH, 280f, dt)
                m.y = sin((t / 0.8f).coerceIn(0f, 1f) * PI.toFloat()) * 0.6f
                if (t > 0.8f && t - dt <= 0.8f) g.footstep()
            }
        }
    }

    override fun movePose(g: Hunt, q: WPose, t: Float) {
        val m = g.mon
        val time = g.time
        when (m.move) {
            PECK, PECK3 -> {
                val pecks = if (m.move == PECK3) 3 else 1
                var hit = 0f; var pull = 0f
                for (b in 0 until pecks) {
                    val o = b * 0.65f
                    pull = max(pull, ease((t - o) / 0.45f) * (1f - ease((t - o - 0.5f) / 0.07f)))
                    hit = max(hit, ease((t - o - 0.5f) / 0.08f) * (1f - ease((t - o - 0.78f) / 0.3f)))
                }
                q.neckPitch = -30f * pull + 55f * hit; q.headPitch = -10f * pull + 20f * hit
                q.jaw = 0.4f * pull + 0.2f * hit; q.bodyPitch = 10f * hit; q.crouch = 0.15f * pull + 0.3f * hit; q.stretch = 0.6f * hit
            }
            CHARGE -> {
                val wind = ease(t / 0.8f); val run = if (t > 0.8f && t < 2.75f) 1f else 0f
                val stop = ease((t - 2.7f) / 0.5f)
                q.crouch = 0.3f * wind * (1f - stop); q.neckPitch = (35f * wind + 10f * run) * (1f - stop); q.headPitch = 15f * wind * (1f - stop)
                q.bodyPitch = (12f * wind + 6f * run) * (1f - stop); q.wingOpen = (0.5f * wind + 0.4f * run) * (1f - stop)
                q.wingFlap = sin(time * 14f) * 30f * run; q.jaw = 0.6f * run; q.neckYaw = sin(time * 11f) * 18f * run; q.shake = 0.8f * run
            }
            SPIT, FIZZLE, SPIT3 -> {
                val shots = if (m.move == SPIT3) 3 else 1
                var rear = 0f; var spit = 0f; var yaw = 0f
                for (s in 0 until shots) {
                    val o = s * 0.5f
                    val r = ease((t - o - 0.35f) / 0.6f) * (1f - ease((t - o - 1.0f) / 0.06f))
                    val sp = ease((t - o - 1.0f) / 0.06f) * (1f - ease((t - o - 1.25f) / (if (s == shots - 1) 0.5f else 0.2f)))
                    if (r > rear) rear = r
                    if (sp > spit) spit = sp
                    if (r > 0.01f || sp > 0.01f) yaw = if (shots == 3) floatArrayOf(-22f, 0f, 22f)[s] else 0f
                }
                q.bodyPitch = -14f * rear + 8f * spit; q.neckPitch = -50f * rear + 30f * spit; q.headPitch = -30f * rear + 10f * spit
                q.jaw = 0.3f * rear + spit; q.wingOpen = 0.25f * rear + 0.3f * spit; q.neckYaw = yaw
                if (m.move == FIZZLE) {
                    val droop = ease((t - 1.05f) / 0.3f)
                    q.neckPitch += 55f * droop; q.headPitch += 25f * droop; q.crouch = 0.35f * droop; q.look = 1f - droop
                    q.shake = 2f * droop * (1f - ease((t - 1.9f) / 0.3f))
                }
            }
            HOP_SPIT -> {
                val hop = if (t in 0.2f..0.75f) 1f else 0f
                val spit = ease((t - 0.95f) / 0.08f) * (1f - ease((t - 1.3f) / 0.5f))
                q.wingOpen = 0.9f * hop + 0.2f * spit; q.wingFlap = if (hop > 0f) 35f - 60f * ((t - 0.2f) / 0.55f) else 0f
                q.crouch = 0.3f * (1f - hop) * ease(t / 0.2f); q.neckPitch = 35f * spit - 15f * hop; q.headPitch = 15f * spit; q.jaw = spit
                q.legL = 25f * hop; q.legR = 25f * hop; q.kneeL = 35f * hop; q.kneeR = 35f * hop
            }
            WHIP -> {
                val coil = ease(t / 0.65f) * (1f - ease((t - 0.7f) / 0.1f))
                val spin = ease((t - 0.65f) / 0.1f) * (1f - ease((t - 1.2f) / 0.45f))
                q.crouch = 0.35f * coil + 0.3f * spin; q.tailYaw = -70f * coil + 40f * spin; q.tailPitch = 10f * coil
                q.neckYaw = 30f * coil - 20f * spin; q.wingOpen = 0.4f * spin; q.look = 1f - spin
            }
            FLAP -> {
                val up = ease((t - 0.3f) / 0.2f) * (1f - ease((t - 1.4f) / 0.3f))
                q.wingOpen = up; q.wingFlap = sin((t - 0.3f) * 11f) * 40f * up; q.wingFwd = 0.2f * up
                q.neckPitch = -15f * up; q.headPitch = -10f * up; q.jaw = 0.5f * up; q.legL = 12f * up; q.legR = 12f * up
            }
            TANTRUM -> {
                var air = 0f
                for (k in 0 until 3) { val o = 0.5f + k * 0.8f; if (t in o..o + 0.35f) air = 1f }
                q.wingOpen = 0.6f + 0.3f * air; q.wingFlap = sin(time * 12f) * 25f; q.jaw = 0.5f + 0.4f * sin(time * 9f)
                q.neckPitch = -20f + 15f * air; q.headPitch = -15f; q.shake = 1.5f; q.legL = 20f * air; q.legR = 20f * air
                q.kneeL = 30f * air; q.kneeR = 30f * air; q.crouch = 0.25f * (1f - air)
            }
            TURN -> { val k = sin((t / 0.8f).coerceIn(0f, 1f) * PI.toFloat()); q.crouch = 0.3f * k; q.wingOpen = 0.35f * k; q.tailPitch = 8f * k }
        }
    }

    override fun restPose(g: Hunt, q: WPose) {
        val m = g.mon
        // Bird-like: its head bobs and jerks as it watches you
        if (m.state == WState.IDLE || m.state == WState.AMBIENT) {
            q.neckPitch += sin(g.time * 2.3f) * 5f
            q.headPitch += sin(g.time * 4.1f) * 4f
        }
    }

    override fun buildSpheres(g: Hunt) {
        val R = WyvernRig
        val sp = g.rig.spec
        g.sphere(R.HEAD, 0f, 0.0f, 0.5f, 0.6f, Monster.HEAD)
        g.sphere(R.HEAD, 0f, -0.05f, 1.0f, 0.35f, Monster.HEAD)
        g.sphere(R.NECK0 + 1, 0f, 0f, 0.3f, 0.45f, Monster.NECK)
        g.sphere(R.NECK0 + 3, 0f, 0f, 0.3f, 0.42f, Monster.NECK)
        g.sphere(R.CHEST, 0f, -0.1f, 0.1f, 0.95f, Monster.BODY)
        g.sphere(R.PELVIS, 0f, 0.0f, 0.5f, 1.05f, Monster.BODY)
        for (b in intArrayOf(R.LEG_L, R.LEG_R)) {
            g.sphere(b, 0f, -0.55f, 0f, 0.55f, Monster.LEGS)
            g.sphere(b + 1, 0f, -0.6f, 0f, 0.35f, Monster.LEGS)
            g.sphere(b + 3, 0f, 0f, 0.3f, 0.35f, Monster.LEGS)
        }
        for ((side, b) in intArrayOf(R.WING_L, R.WING_R).withIndex()) {
            val part = if (side == 0) Monster.WING_L else Monster.WING_R
            g.sphere(b, sp.arm * 0.5f, 0f, 0f, 0.45f, part)
            g.sphere(b + 1, sp.fore * 0.5f, 0f, 0f, 0.45f, part)
            g.sphere(b + 4, sp.finger[1] * 0.6f, 0f, 0f, 0.55f, part)
        }
        val tailN = if (g.mon.tailCut) tailCutAt else R.TAIL_N
        for (i in 1 until tailN) g.sphere(R.TAIL0 + i, 0f, 0f, sp.tailLen[i] * 0.5f, sp.tailR[i] + 0.12f, Monster.TAIL)
    }

    override fun glow(m: Monster): Float {
        if (m.state == WState.DEAD || m.tired) return 0f
        var k = if (m.enraged) 0.25f else 0f
        if (m.state == WState.MOVE) {
            val t = m.t
            k = max(k, when (m.move) {
                SPIT, HOP_SPIT -> 0.7f * ease((t - 0.4f) / 0.5f) * (1f - ease((t - 1.1f) / 0.3f))
                SPIT3 -> 0.7f * ease((t - 0.4f) / 0.5f) * (1f - ease((t - 2.1f) / 0.3f))
                else -> 0f
            })
        }
        return k
    }

    override fun hitTime(g: Hunt, t: Float): Float {
        val m = g.mon
        return when (m.move) {
            PECK -> 0.55f
            PECK3 -> when { t < 0.6f -> 0.55f; t < 1.25f -> 1.2f; else -> 1.85f }
            CHARGE -> if (t < 0.8f) 0.8f + g.distTo() / 10f - 0.4f else if (t < 2.7f && g.distTo() < 6f) t + 0.12f else -1f
            WHIP -> 0.7f
            TANTRUM -> when { t < 0.85f -> 0.85f; t < 1.65f -> 1.65f; else -> 2.45f }
            FLAP -> if (g.distTo() < 7.5f) (if (t < 0.7f) 0.7f else 1.1f) else -1f
            else -> -1f
        }
    }

    override fun shotTime(g: Hunt): Float {
        val m = g.mon
        return when (m.move) {
            SPIT -> if (m.shots == 0) 1.05f else -1f
            SPIT3 -> if (m.shots < 3) floatArrayOf(1.0f, 1.5f, 2.0f)[m.shots] else -1f
            HOP_SPIT -> if (m.shots == 0) 1.05f else -1f
            else -> -1f
        }
    }
}
