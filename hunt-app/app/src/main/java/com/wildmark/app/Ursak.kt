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
 * Ursak, the Frost Maw: a hulking four-legged beast in thick white fur, a ridge of ice spines down its back, great
 * hooked forepaws and two fangs jutting from its jaw. It swipes, rears up to swipe twice or to slam both paws down
 * in a burst of frost, slides at you on its belly leaving ice behind, breathes balls of frost that roll along the
 * ground, pounces, and stands up tall to throw itself down on you. Its frost chills you: slower stamina for a while.
 */
object Ursak : Species(URSAK) {
    override val name = "URSAK"
    override val title = "THE FROST MAW"
    override val about = "A hulking white-furred beast. Swipes, slams frost, slides on its belly, rolls balls of ice."
    override val stars = 3
    override val maxHp = 15000f
    override val rig = RigSpec(
        pelvisH = 1.85f, neckLen = 0.26f, stretch = 0.2f, neckBase = floatArrayOf(-8f, 6f, 6f, 6f),
        tailLen = floatArrayOf(0.25f, 0.22f, 0.2f, 0.18f, 0.16f, 0.14f, 0.12f, 0.1f, 0.1f, 0.1f),
        tailR = floatArrayOf(0.45f, 0.4f, 0.33f, 0.27f, 0.22f, 0.18f, 0.14f, 0.11f, 0.09f, 0.08f),
        thigh = 0.9f, shin = 0.75f, meta = 0.4f, arm = 0.92f, fore = 0.85f, finger = floatArrayOf(0.3f, 0.3f, 0.3f),
        scale = 1.3f, chestY = 0.25f, chestZ = 1.5f, neckY = 0.35f, neckZ = 0.9f, mouthY = -0.15f, mouthZ = 1.0f,
        tailY = 0.3f, tailZ = -0.9f, tailPitch0 = 30f, tailPitchN = 4f, legX = 0.7f, legY = -0.25f, legZ = 0.0f,
        legSwing = 26f, legLift = 30f, waddle = 4f, sway = 0.1f, counter = 3f, quad = true,
        shoulderX = 0.75f, shoulderY = -0.25f, shoulderZ = 0.55f)
    override val element = Gear.ICE
    override val weak = floatArrayOf(1f, 2f, 1f, 0f)
    override val hitzone = floatArrayOf(0.75f, 0.55f, 0.42f, 0.6f, 0.6f, 0.48f, 0.65f)
    override val partNames = arrayOf("HEAD", "NECK", "BODY", "LEFT ARM", "RIGHT ARM", "LEGS", "RUMP")
    override val hasWings = false
    override val canCutTail = false
    override val titleColor = 0xFFB8E4FF.toInt()
    override val glowColor = floatArrayOf(0.55f, 0.85f, 1.25f)
    override val headBreak = 420f
    override val wingBreak = 340f
    override val rageText = "Ursak bellows, frost steaming off its spines!"

    const val SWIPE = 0; const val DOUBLE = 1; const val SLAM = 2; const val SLIDE = 3; const val BREATH = 4
    const val POUNCE = 5; const val FLOP = 6; const val SPIN = 7; const val TURN = 8; const val FIZZLE = 9
    const val MOVES = 10
    override val moveLen = floatArrayOf(1.8f, 2.8f, 2.6f, 4.2f, 2.4f, 2.0f, 3.6f, 1.9f, 1.0f, 2.0f)

    override val carves = listOf("Ursak Fur" to 32, "Ursak Pelt" to 26, "Frost Sac" to 14, "Ursak Claw" to 12, "Ursak Fang" to 8, "Frost Pearl" to 3)
    override val tailCarves = listOf("Ursak Fur" to 60, "Ursak Pelt" to 40)
    override val rewards = listOf("Ursak Fur" to 24, "Ursak Pelt" to 22, "Frost Sac" to 16, "Ursak Claw" to 14, "Ursak Fang" to 10, "Frost Pearl" to 5)
    override fun breakReward(part: Int, rnd: Random) = when (part) {
        Monster.HEAD -> if (rnd.nextInt(100) < 14) "Frost Pearl" else "Ursak Fang"
        Monster.WING_L, Monster.WING_R -> "Ursak Claw"
        else -> "Ursak Fur"
    }
    override fun breakText(part: Int) = when (part) {
        Monster.HEAD -> "Fang broken!"; Monster.WING_L -> "Left claws broken!"; Monster.WING_R -> "Right claws broken!"; else -> super.breakText(part)
    }

    override fun onStartMove(g: Hunt, mv: Int) {
        val m = g.mon; val h = g.hunter
        when (mv) {
            SWIPE, SPIN -> m.side = if (wrapAngle(atan2(h.x - m.x, h.z - m.z) - m.yaw) > 0f) 1f else -1f
            FLOP -> m.bigCd = if (m.enraged) 18f else 24f
            BREATH -> g.event(Hunt.E_CHARGE, g.rig.mouth[0], g.rig.mouth[1], g.rig.mouth[2])
        }
        if (mv == SPIN) m.turnTo = m.yaw
        if (mv == BREATH && m.tired) { m.move = FIZZLE; m.lastMove = FIZZLE }
    }

    override fun ambient(g: Hunt, dt: Float) {
        val m = g.mon
        // Frost steaming off it when it's angry; its breath clouding
        if (m.enraged && g.rnd.nextFloat() < dt * 14f && g.hsCount > 4) {
            val i = g.rnd.nextInt(g.hsCount)
            g.sparks.add(Spark(g.hsX[i], g.hsY[i] + g.hsR[i] * 0.7f, g.hsZ[i], 0f, 0.6f, 0f, 1.0f, Hunt.P_MIST))
        }
        if (g.rnd.nextFloat() < dt * 2.5f)
            g.sparks.add(Spark(g.rig.mouth[0], g.rig.mouth[1], g.rig.mouth[2], sin(m.yaw) * 0.6f, 0.2f, cos(m.yaw) * 0.6f, 0.9f, Hunt.P_MIST))
    }

    /** A ball of ice breathed to the ground: it rolls in a straight line (turned by [yawOffset] for a fan). */
    private fun iceBall(g: Hunt, yawOffset: Float) {
        val m = g.mon
        val sx = g.rig.mouth[0]; val sz = g.rig.mouth[2]
        val a = m.yaw + yawOffset
        val sp = if (m.enraged) 10.5f else 9f
        g.shoot(Shot(Shot.ICE, sx, 0.8f, sz, sin(a) * sp, 0f, cos(a) * sp, 2.8f, 16f, 1.0f))
        g.event(Hunt.E_ICE, sx, 1f, sz)
        repeat(12) { g.sparks.add(Spark(sx, g.rig.mouth[1], sz, (g.rnd.nextFloat() - 0.5f) * 2f, (g.rnd.nextFloat() - 0.5f) * 2f, (g.rnd.nextFloat() - 0.5f) * 2f, 0.6f, Hunt.P_MIST)) }
    }

    /** Frost bursting out from (x, z): hurts and chills within [radius], and leaves ice on the stones. */
    private fun frostBurst(g: Hunt, x: Float, z: Float, radius: Float, dmg: Float, bit: Int) {
        g.blast(x, z, radius, dmg, true, Hunter.ST_FROST, bit)
        g.event(Hunt.E_ICE, x, 0.5f, z)
        g.shake = max(g.shake, 0.45f)
        repeat(50) {
            val a = g.rnd.nextFloat() * 6.283f; val s = radius * (1.2f + g.rnd.nextFloat())
            g.sparks.add(Spark(x, 0.3f, z, sin(a) * s, 0.5f + g.rnd.nextFloat() * 2f, cos(a) * s, 0.5f + g.rnd.nextFloat() * 0.3f, Hunt.P_MIST))
        }
        g.patches.add(Patch(Shot.ICE, x, z, radius * 0.6f, 4f))
    }

    override fun chooseMove(g: Hunt, dist: Float, rel: Float) {
        val m = g.mon
        val ar = abs(rel)
        val w = FloatArray(MOVES)
        val rage = m.enraged
        val flop = m.bigCd <= 0f && !m.tired && m.fightT > 20f
        if (ar > 2.0f && dist < 9f) {
            w[SPIN] = 2.4f; w[TURN] = 1.8f
        } else if (ar > 1.0f && dist < 7f) {
            w[SPIN] = 1.8f; w[SWIPE] = 1.2f; w[TURN] = 1.2f
        } else if (dist < 7f) {
            w[SWIPE] = 2.2f; w[DOUBLE] = if (rage) 1.6f else 0.9f; w[SLAM] = 1.0f; w[BREATH] = 0.6f; w[POUNCE] = 0.6f
            if (flop) w[FLOP] = 0.9f
        } else if (dist < 18f) {
            w[SLIDE] = 2.4f; w[BREATH] = 1.6f; w[POUNCE] = 1.6f
            if (flop) w[FLOP] = 0.6f
        } else {
            w[SLIDE] = 2.6f; w[BREATH] = 1.2f; w[POUNCE] = 0.6f
        }
        if (ar > 0.7f && dist >= 7f) { w[TURN] += 1.8f; w[SLIDE] *= 0.3f; w[BREATH] *= 0.5f; w[POUNCE] *= 0.4f }
        if (m.tired) { w[FLOP] = 0f; w[SLIDE] *= 0.6f }
        g.pickMove(w, TURN, SWIPE)
    }

    override fun updateMove(g: Hunt, dt: Float, dist: Float, toH: Float) {
        val m = g.mon
        val h = g.hunter
        val t = m.t
        val paw = if (m.side > 0f) Monster.WING_L else Monster.WING_R
        when (m.move) {
            SWIPE -> {
                if (t < 0.7f) g.turnToward(toH, 60f, dt)
                if (t in 0.8f..1.1f) {
                    if (t - dt < 0.8f) g.event(Hunt.E_SWING, m.x, 1.5f, m.z)
                    m.x += sin(m.yaw) * 3f * dt; m.z += cos(m.yaw) * 3f * dt
                    g.bodyHit(1 shl paw or (1 shl Monster.HEAD), 16f, true, 1)
                }
            }
            DOUBLE -> {
                if (t < 0.8f) g.turnToward(toH, 60f, dt)
                if (t in 1.0f..1.25f) { if (t - dt < 1.0f) g.event(Hunt.E_SWING, m.x, 2f, m.z); g.bodyHit(1 shl Monster.WING_R or (1 shl Monster.HEAD), 15f, false, 1) }
                if (t in 1.5f..1.75f) { if (t - dt < 1.5f) g.event(Hunt.E_SWING, m.x, 2f, m.z); g.bodyHit(1 shl Monster.WING_L or (1 shl Monster.HEAD), 17f, true, 2) }
                if (t in 0.95f..1.8f) { m.x += sin(m.yaw) * 2.5f * dt; m.z += cos(m.yaw) * 2.5f * dt }
            }
            SLAM -> {
                if (t < 0.9f) g.turnToward(toH, 50f, dt)
                if (t >= 1.3f && m.hitMask and 1 == 0) {
                    m.hitMask = 1; g.footstep()
                    frostBurst(g, m.x + sin(m.yaw) * 3.0f, m.z + cos(m.yaw) * 3.0f, if (m.enraged) 5f else 4.2f, 20f, 0)
                }
            }
            SLIDE -> {
                // Drops onto its belly and toboggans across the stones, leaving a trail of ice
                if (t < 0.9f) { g.turnToward(toH, 70f, dt); m.walkAmt *= 0.9f }
                else if (t < 2.9f) {
                    if (t < 1.4f) g.turnToward(toH, 40f, dt)
                    val v = 13f * ease((t - 0.9f) / 0.3f)
                    m.x += sin(m.yaw) * v * dt; m.z += cos(m.yaw) * v * dt
                    m.walkAmt *= 0.8f
                    g.bodyHit(1 shl Monster.HEAD or (1 shl Monster.BODY) or (1 shl Monster.NECK) or (1 shl Monster.WING_L) or (1 shl Monster.WING_R), 18f, true, 1, status = Hunter.ST_FROST)
                    m.tick -= dt
                    if (m.tick <= 0f) { m.tick = 0.35f; g.patches.add(Patch(Shot.ICE, m.x, m.z, 1.4f, 3.5f)) }
                    if (g.rnd.nextFloat() < dt * 30f) g.sparks.add(Spark(m.x, 0.2f, m.z, (g.rnd.nextFloat() - 0.5f) * 3f, 0.8f, (g.rnd.nextFloat() - 0.5f) * 3f, 0.7f, Hunt.P_MIST))
                    for (tr in Land.TREES) {
                        val tx = tr[0] - m.x; val tz = tr[1] - m.z
                        if (tx * tx + tz * tz < (tr[2] + 2.4f) * (tr[2] + 2.4f) && abs(wrapAngle(atan2(tx, tz) - m.yaw)) < 0.8f) {
                            m.state = WState.DAZED; m.t = 0f; m.move = -1; m.downLen = 3.0f
                            g.event(Hunt.E_CRASH, m.x, 2f, m.z); g.shake = max(g.shake, 0.6f)
                            g.note("Ursak slides into a column!", 0xFFF0D890.toInt())
                            return
                        }
                    }
                } else {
                    val v = 13f * (1f - ease((t - 2.9f) / 0.5f))
                    m.x += sin(m.yaw) * v * dt; m.z += cos(m.yaw) * v * dt
                    if (t > 3.3f) g.turnToward(toH, 60f, dt)
                }
            }
            BREATH, FIZZLE -> {
                if (t < 0.9f) g.turnToward(toH, 60f, dt)
                m.walkAmt *= 0.9f
                if (t < 1.25f && g.rnd.nextFloat() < dt * 20f) g.sparks.add(Spark(g.rig.mouth[0], g.rig.mouth[1], g.rig.mouth[2], 0f, 0.4f, 0f, 0.6f, Hunt.P_MIST))
                if (t >= 1.3f && m.shots == 0) {
                    m.shots = 1
                    if (m.move == BREATH) { if (m.enraged) for (o in floatArrayOf(-0.4f, 0f, 0.4f)) iceBall(g, o) else iceBall(g, 0f) }
                    else {
                        g.event(Hunt.E_COUGH, g.rig.mouth[0], g.rig.mouth[1], g.rig.mouth[2])
                        repeat(16) { g.sparks.add(Spark(g.rig.mouth[0], g.rig.mouth[1], g.rig.mouth[2], (g.rnd.nextFloat() - 0.5f) * 1.5f, g.rnd.nextFloat(), (g.rnd.nextFloat() - 0.5f) * 1.5f, 1.2f, Hunt.P_MIST)) }
                    }
                }
            }
            POUNCE -> {
                if (t < 0.75f) {
                    g.turnToward(toH, 70f, dt)
                    val ax = h.x - m.x; val az = h.z - m.z
                    val ad = sqrt(ax * ax + az * az).coerceAtLeast(0.1f)
                    val go = min(ad - 2.6f, 11f).coerceAtLeast(0f)
                    m.tx = m.x + ax / ad * go; m.tz = m.z + az / ad * go
                    m.fromX = m.x; m.fromZ = m.z
                } else if (t < 1.25f) {
                    val k = (t - 0.75f) / 0.5f
                    m.x = m.fromX + (m.tx - m.fromX) * k; m.z = m.fromZ + (m.tz - m.fromZ) * k
                    m.y = sin(k * PI.toFloat()) * 2.4f
                } else {
                    m.y = 0f
                    if (m.hitMask and 1 == 0) { m.hitMask = 1; g.landHit(3.4f, 18f, 1.8f) }
                }
            }
            FLOP -> {
                // Stands up to its full height... and throws itself forward onto you in a burst of frost
                if (t < 1.1f) g.turnToward(toH, 40f, dt)
                if (t in 1.3f..1.6f) { m.x += sin(m.yaw) * 8f * dt; m.z += cos(m.yaw) * 8f * dt }
                if (t >= 1.6f && m.hitMask and 1 == 0) {
                    m.hitMask = 1
                    g.landHit(3.5f, 10f, 2.5f)
                    frostBurst(g, m.x + sin(m.yaw) * 2.5f, m.z + cos(m.yaw) * 2.5f, 5f, 20f, 0)
                }
            }
            SPIN -> {
                // A backhand swipe as it wheels round
                if (t < 0.6f) m.yaw = wrapAngle(m.yaw + m.side * dt * 0.4f)
                if (t in 0.65f..1.2f) {
                    val k = ease((t - 0.65f) / 0.55f)
                    m.yaw = wrapAngle(m.turnTo + m.side * (0.25f - k * PI.toFloat()))
                    m.turnRate = 7f * m.side
                    if (t - dt < 0.65f) g.event(Hunt.E_SWING, m.x, 1.5f, m.z)
                    g.bodyHit(1 shl Monster.WING_L or (1 shl Monster.WING_R) or (1 shl Monster.BODY), 16f, true, 1)
                }
                if (t > 1.2f) m.turnRate *= 0.8f
            }
            TURN -> {
                g.turnToward(toH, 230f, dt)
                m.y = sin((t / 0.9f).coerceIn(0f, 1f) * PI.toFloat()) * 0.35f
                if (t > 0.9f && t - dt <= 0.9f) g.footstep()
            }
        }
    }

    override fun movePose(g: Hunt, q: WPose, t: Float) {
        val m = g.mon
        val right = m.side < 0f
        when (m.move) {
            SWIPE -> {
                val raise = ease((t - 0.15f) / 0.6f) * (1f - ease((t - 0.8f) / 0.08f))
                val swipe = ease((t - 0.8f) / 0.12f) * (1f - ease((t - 1.15f) / 0.5f))
                val arm = 1.1f * raise + 0.4f * swipe
                if (right) q.armR = arm else q.armL = arm
                q.neckYaw = 18f * m.side * raise - 25f * m.side * swipe; q.bodyRoll = -8f * m.side * raise + 10f * m.side * swipe
                q.bodyPitch = -6f * raise + 8f * swipe; q.jaw = 0.4f * raise + 0.7f * swipe; q.crouch = 0.15f * swipe
            }
            DOUBLE -> {
                val rear = ease(t / 0.8f) * (1f - ease((t - 1.9f) / 0.6f))
                val s1 = ease((t - 0.95f) / 0.1f) * (1f - ease((t - 1.3f) / 0.25f))
                val s2 = ease((t - 1.45f) / 0.1f) * (1f - ease((t - 1.8f) / 0.4f))
                q.bodyPitch = -38f * rear + 10f * s2; q.wingFlap = 0.7f * rear; q.armR = 0.6f * rear + 0.5f * s1; q.armL = 0.6f * rear + 0.5f * s2 - 0.3f * s1
                q.neckPitch = 25f * rear; q.headPitch = 10f * rear; q.jaw = 0.5f * rear + 0.4f * (s1 + s2)
                q.bodyRoll = 10f * s1 - 10f * s2; q.neckYaw = -20f * s1 + 20f * s2; q.tailPitch = -10f * rear
                q.legL = -10f * rear; q.legR = -10f * rear
            }
            SLAM -> {
                val rear = ease((t - 0.15f) / 1.0f) * (1f - ease((t - 1.22f) / 0.1f))
                val slam = ease((t - 1.22f) / 0.1f) * (1f - ease((t - 1.8f) / 0.6f))
                q.bodyPitch = -55f * rear + 14f * slam; q.wingFlap = 1.1f * rear - 0.2f * slam; q.wingFwd = 0.5f * slam
                q.neckPitch = 30f * rear + 20f * slam; q.headPitch = 10f * rear; q.jaw = 0.6f * rear + 0.8f * slam
                q.crouch = 0.4f * slam; q.legL = -12f * rear; q.legR = -12f * rear; q.kneeL = 15f * slam; q.kneeR = 15f * slam; q.look = 1f - rear
            }
            SLIDE -> {
                val down = ease(t / 0.8f) * (1f - ease((t - 3.2f) / 0.7f))
                val sliding = if (t in 0.9f..3.1f) 1f else 0f
                q.crouch = 1.0f * down; q.bodyPitch = 6f * down; q.wingFwd = -0.6f * down + 0.4f * sliding; q.wingOpen = 0.6f * down
                q.legL = -40f * down; q.legR = -40f * down; q.kneeL = -20f * down; q.kneeR = -20f * down
                q.neckPitch = -10f * down; q.headPitch = -12f * sliding; q.jaw = 0.4f * sliding; q.look = 1f - down * 0.5f
            }
            BREATH, FIZZLE -> {
                val rear = ease((t - 0.3f) / 0.9f) * (1f - ease((t - 1.3f) / 0.06f))
                val out = ease((t - 1.3f) / 0.06f) * (1f - ease((t - 1.7f) / 0.6f))
                q.bodyPitch = -14f * rear + 8f * out; q.neckPitch = -35f * rear + 25f * out; q.headPitch = -20f * rear + 10f * out
                q.jaw = 0.4f * rear + out; q.wingFlap = 0.2f * rear
                if (m.move == FIZZLE) { val droop = ease((t - 1.35f) / 0.3f); q.neckPitch += 40f * droop; q.headPitch += 20f * droop; q.look = 1f - droop }
            }
            POUNCE -> {
                val crouch = ease(t / 0.7f) * (1f - ease((t - 0.75f) / 0.08f))
                val air = if (t in 0.75f..1.25f) 1f else 0f
                val land = ease((t - 1.25f) / 0.06f) * (1f - ease((t - 1.4f) / 0.6f))
                q.crouch = 0.6f * crouch - 0.1f * air + 0.4f * land; q.bodyPitch = 8f * crouch - 12f * air + 10f * land
                q.wingFwd = 0.8f * air + 0.3f * land; q.wingFlap = 0.3f * air; q.legL = -30f * air; q.legR = -30f * air
                q.jaw = 0.7f * air + 0.4f * land; q.neckPitch = 10f * crouch
            }
            FLOP -> {
                val up = ease(t / 1.1f) * (1f - ease((t - 1.3f) / 0.15f))
                val fall = ease((t - 1.3f) / 0.3f)
                val down = (1f - ease((t - 2.7f) / 0.7f))
                q.bodyPitch = (-70f * up + 10f * fall) * down; q.wingFlap = (1.3f * up - 0.3f * fall) * down; q.wingOpen = 0.5f * up
                q.crouch = (-0.1f * up + 1.1f * fall) * down; q.wingFwd = 0.7f * fall * down
                q.legL = (-20f * up - 30f * fall) * down; q.legR = (-20f * up - 30f * fall) * down
                q.neckPitch = (30f * up - 10f * fall) * down; q.jaw = 0.7f * up + 0.4f * fall * down; q.look = 1f - up
            }
            SPIN -> {
                val coil = ease(t / 0.6f) * (1f - ease((t - 0.65f) / 0.1f))
                val spin = ease((t - 0.6f) / 0.1f) * (1f - ease((t - 1.2f) / 0.5f))
                if (right) q.armR = 0.8f * spin + 0.4f * coil else q.armL = 0.8f * spin + 0.4f * coil
                q.bodyRoll = 8f * m.side * coil - 10f * m.side * spin; q.crouch = 0.25f * coil; q.neckYaw = -20f * m.side * spin; q.jaw = 0.5f * spin
            }
            TURN -> { val k = sin((t / 0.9f).coerceIn(0f, 1f) * PI.toFloat()); q.crouch = 0.2f * k; q.armL = 0.25f * k }
        }
    }

    override fun restPose(g: Hunt, q: WPose) {
        // Four-legged: lying down (asleep, toppled, dead) the forelegs stretch out in front instead of through the floor
        if (q.crouch > 0.5f) q.wingFwd = max(q.wingFwd, (q.crouch - 0.5f) * 0.9f)
        // A roar: rears up onto its hind legs, forepaws raised
        if (g.mon.state == WState.ROAR) { val k = ease(g.mon.t / 0.6f) * (1f - ease((g.mon.t - 2.0f) / 0.5f)); q.bodyPitch -= 30f * k; q.wingFlap += 0.6f * k; q.wingOpen = 0.3f * k }
    }

    override fun buildSpheres(g: Hunt) {
        val R = WyvernRig
        val sp = g.rig.spec
        g.sphere(R.HEAD, 0f, 0.05f, 0.6f, 0.75f, Monster.HEAD)
        g.sphere(R.NECK0 + 2, 0f, 0f, 0.2f, 0.75f, Monster.NECK)
        g.sphere(R.CHEST, 0f, 0.0f, 0.15f, 1.2f, Monster.BODY)
        g.sphere(R.PELVIS, 0f, 0.05f, 0.4f, 1.15f, Monster.BODY)
        for (b in intArrayOf(R.LEG_L, R.LEG_R)) {
            g.sphere(b, 0f, -0.45f, 0f, 0.6f, Monster.LEGS)
            g.sphere(b + 1, 0f, -0.4f, 0f, 0.45f, Monster.LEGS)
        }
        for ((side, b) in intArrayOf(R.WING_L, R.WING_R).withIndex()) {
            val part = if (side == 0) Monster.WING_L else Monster.WING_R
            g.sphere(b, 0f, -sp.arm * 0.5f, 0f, 0.55f, part)
            g.sphere(b + 1, 0f, -sp.fore * 0.5f, 0f, 0.48f, part)
            g.sphere(b + 2, 0f, -0.1f, 0.15f, 0.45f, part)
        }
        g.sphere(R.TAIL0, 0f, 0f, 0.2f, 0.65f, Monster.TAIL)
    }

    override fun glow(m: Monster): Float {
        if (m.state == WState.DEAD || m.tired) return 0f
        var k = if (m.enraged) 0.35f else 0f
        if (m.state == WState.MOVE) {
            val t = m.t
            k = max(k, when (m.move) {
                BREATH -> 0.8f * ease((t - 0.3f) / 0.9f) * (1f - ease((t - 1.45f) / 0.3f))
                SLAM, FLOP -> 0.5f * ease((t - 0.5f) / 0.7f) * (1f - ease((t - 1.7f) / 0.4f))
                SLIDE -> if (t in 0.9f..3.0f) 0.4f else 0f
                else -> 0f
            })
        }
        return k
    }

    override fun hitTime(g: Hunt, t: Float): Float {
        val m = g.mon
        return when (m.move) {
            SWIPE -> 0.8f
            DOUBLE -> if (t < 1.1f) 1.0f else 1.5f
            SLAM -> if (g.distTo() < 9f) 1.3f else -1f
            SLIDE -> if (t < 0.9f) 0.9f + g.distTo() / 13f - 0.3f else if (t < 2.9f && g.distTo() < 7f) t + 0.1f else -1f
            POUNCE -> 1.25f
            FLOP -> if (g.distTo() < 10f) 1.6f else -1f
            SPIN -> 0.65f
            else -> -1f
        }
    }

    override fun shotTime(g: Hunt): Float = if (g.mon.move == BREATH && g.mon.shots == 0) 1.3f else -1f
}
