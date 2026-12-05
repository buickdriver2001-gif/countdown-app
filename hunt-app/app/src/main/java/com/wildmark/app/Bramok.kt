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
 * Bramok, the Stone Ram: a huge wingless brute caked in dried mud, with a great domed crown of stone for a head, tusks,
 * stubby arms, and a tail that ends in a club of rock. It headbutts, rams across the courtyard, rears up and slams its
 * crown into the ground, swings its club all the way round, shakes off clods of mud, and throws its whole weight down
 * on you. Slow, but every blow is heavy.
 */
object Bramok : Species(BRAMOK) {
    override val name = "BRAMOK"
    override val title = "THE STONE RAM"
    override val about = "A wingless brute with a crown of stone and a club for a tail. Slow, heavy, relentless."
    override val stars = 4
    override val maxHp = 14000f
    override val rig = RigSpec(
        pelvisH = 2.7f, neckLen = 0.42f, stretch = 0.2f, neckBase = floatArrayOf(-22f, 8f, 8f, 8f),
        tailLen = floatArrayOf(0.82f, 0.78f, 0.74f, 0.7f, 0.66f, 0.62f, 0.58f, 0.56f, 0.54f, 0.5f),
        tailR = floatArrayOf(1.05f, 0.95f, 0.86f, 0.78f, 0.7f, 0.63f, 0.57f, 0.53f, 0.5f, 0.48f),
        thigh = 1.4f, shin = 1.15f, meta = 0.6f, arm = 0.7f, fore = 0.8f, finger = floatArrayOf(0.45f, 0.4f, 0.35f),
        scale = 1.45f, chestY = 0.15f, chestZ = 2.0f, neckY = 0.25f, neckZ = 1.1f, mouthY = -0.2f, mouthZ = 1.6f,
        tailY = 0.1f, tailZ = -0.9f, tailPitch0 = 14f, tailPitchN = 2.6f, legX = 1.05f, legY = -0.3f, legZ = 0.15f,
        legSwing = 18f, legLift = 26f, waddle = 6f, sway = 0.15f, counter = 3f, shoulderX = 0.8f, shoulderY = -0.2f, shoulderZ = 0.9f)
    override val element = Gear.NONE
    override val weak = floatArrayOf(1f, 1.5f, 0.5f, 1f)
    override val hitzone = floatArrayOf(0.7f, 0.65f, 0.4f, 0.6f, 0.6f, 0.45f, 0.5f)
    override val partNames = arrayOf("CROWN", "NECK", "BODY", "LEFT ARM", "RIGHT ARM", "LEGS", "TAIL")
    override val hasWings = false
    override val titleColor = 0xFFD8B890.toInt()
    override val glowColor = floatArrayOf(0.9f, 0.7f, 0.5f)
    override val headBreak = 600f
    override val wingBreak = 300f
    override val tailBreak = 620f
    override val tailCutAt = 6
    override val rageText = "Bramok snorts and paws the ground!"

    const val HEADBUTT = 0; const val RAM = 1; const val CROWN_SLAM = 2; const val TAIL_SWING = 3; const val MUD = 4
    const val HIP = 5; const val BODY_SLAM = 6; const val STOMP = 7; const val TURN = 8
    const val MOVES = 9
    override val moveLen = floatArrayOf(1.9f, 4.6f, 2.7f, 2.5f, 2.6f, 1.9f, 3.6f, 2.0f, 1.2f)

    override val carves = listOf("Bramok Hide" to 32, "Bramok Shell" to 26, "Bramok Tusk" to 12, "Bramok Plate" to 14, "Bramok Club" to 8, "Heartstone" to 3)
    override val tailCarves = listOf("Bramok Club" to 50, "Bramok Hide" to 22, "Bramok Plate" to 14, "Heartstone" to 4)
    override val rewards = listOf("Bramok Hide" to 24, "Bramok Shell" to 22, "Bramok Plate" to 16, "Bramok Tusk" to 14, "Bramok Club" to 10, "Heartstone" to 5)
    override fun breakReward(part: Int, rnd: Random) = when (part) {
        Monster.HEAD -> if (rnd.nextInt(100) < 14) "Heartstone" else "Bramok Tusk"
        Monster.WING_L, Monster.WING_R -> "Bramok Shell"
        else -> "Bramok Hide"
    }
    override fun breakText(part: Int) = when (part) {
        Monster.HEAD -> "Crown cracked!"; Monster.WING_L -> "Left arm broken!"; Monster.WING_R -> "Right arm broken!"; else -> super.breakText(part)
    }

    override fun onStartMove(g: Hunt, mv: Int) {
        val m = g.mon; val h = g.hunter
        when (mv) {
            TAIL_SWING -> m.turnTo = m.yaw
            HIP -> m.side = if (wrapAngle(atan2(h.x - m.x, h.z - m.z) - m.yaw) > 0f) 1f else -1f
            RAM -> m.trip = g.rnd.nextFloat() < 0.2f
            BODY_SLAM -> m.bigCd = if (m.enraged) 18f else 26f
        }
    }

    override fun ambient(g: Hunt, dt: Float) {
        val m = g.mon
        // Dust and flakes of dried mud falling off it as it moves; snorting steam when angry
        if (m.walkAmt > 0.3f && g.rnd.nextFloat() < dt * 6f && g.hsCount > 4) {
            val i = g.rnd.nextInt(g.hsCount)
            g.sparks.add(Spark(g.hsX[i], g.hsY[i], g.hsZ[i], 0f, -1f, 0f, 1f, Hunt.P_DUST))
        }
        if (m.enraged && g.rnd.nextFloat() < dt * 3f)
            g.sparks.add(Spark(g.rig.mouth[0], g.rig.mouth[1], g.rig.mouth[2], sin(m.yaw) * 1.5f, 0.3f, cos(m.yaw) * 1.5f, 0.9f, Hunt.P_SMOKE))
    }

    /** A tremor through the stones: staggers you if you're close and on your feet. */
    private fun tremor(g: Hunt, x: Float, z: Float, radius: Float, stagger: Float) {
        val h = g.hunter
        val dx = h.x - x; val dz = h.z - z
        if (dx * dx + dz * dz < radius * radius && !g.invulnerable && (h.state == HState.IDLE || h.state == HState.SWING || h.state == HState.DRINK)) {
            h.state = HState.STAGGER; h.t = 0f; h.stunLen = stagger; h.vx = 0f; h.vz = 0f
        }
        repeat(30) { val a = g.rnd.nextFloat() * 6.283f; g.sparks.add(Spark(x + sin(a) * 1.5f, 0.1f, z + cos(a) * 1.5f, sin(a) * 6f, 0.5f, cos(a) * 6f, 0.9f, Hunt.P_DUST)) }
        g.shake = max(g.shake, 0.45f)
    }

    /** A clod of mud flung up in an arc, to come down near (aimX, aimZ). */
    private fun clod(g: Hunt, aimX: Float, aimZ: Float) {
        val m = g.mon
        val sx = m.x; val sy = 3.5f; val sz = m.z
        val dx = aimX - sx; val dz = aimZ - sz
        val hd = sqrt(dx * dx + dz * dz).coerceIn(3f, 18f)
        val l = sqrt(dx * dx + dz * dz).coerceAtLeast(0.1f)
        val t = 1.0f + hd / 18f
        val vy = (0.5f - sy) / t + 7f * t
        g.shoot(Shot(Shot.MUD, sx, sy, sz, dx / l * hd / t, vy, dz / l * hd / t, 4f, 18f, 1.1f))
    }

    override fun chooseMove(g: Hunt, dist: Float, rel: Float) {
        val m = g.mon
        val ar = abs(rel)
        val w = FloatArray(MOVES)
        val rage = m.enraged
        val slam = m.bigCd <= 0f && !m.tired && m.fightT > 20f
        if (ar > 2.0f && dist < 13f) {
            w[TAIL_SWING] = 2.8f; w[TURN] = 1.4f; w[HIP] = 0.6f; w[MUD] = 0.6f
        } else if (ar > 1.0f && dist < 9f) {
            w[HIP] = 2.2f; w[TAIL_SWING] = 1.4f; w[TURN] = 1.2f; w[STOMP] = 0.8f
        } else if (dist < 9f) {
            w[HEADBUTT] = 2.4f; w[CROWN_SLAM] = if (rage) 2.0f else 1.2f; w[STOMP] = 0.8f; w[MUD] = 0.6f
        } else if (dist < 22f) {
            w[RAM] = 2.4f; w[MUD] = 1.2f; w[CROWN_SLAM] = 0.4f
            if (slam) w[BODY_SLAM] = 1.2f
        } else {
            w[RAM] = 3f; w[MUD] = 0.8f
            if (slam) w[BODY_SLAM] = 0.8f
        }
        if (ar > 0.7f && dist >= 9f) { w[TURN] += 1.8f; w[RAM] *= 0.3f; w[BODY_SLAM] *= 0.3f; w[MUD] *= 0.6f }
        if (m.tired) { w[BODY_SLAM] = 0f; w[RAM] *= 0.6f }
        g.pickMove(w, TURN, HEADBUTT)
    }

    override fun updateMove(g: Hunt, dt: Float, dist: Float, toH: Float) {
        val m = g.mon
        val h = g.hunter
        val t = m.t
        when (m.move) {
            HEADBUTT -> {
                if (t < 0.8f) g.turnToward(toH, 50f, dt)
                if (t in 0.8f..1.05f) { val v = 10f * sin((t - 0.8f) / 0.25f * PI.toFloat()); m.x += sin(m.yaw) * v * dt; m.z += cos(m.yaw) * v * dt }
                if (t in 0.85f..1.08f) {
                    if (t - dt < 0.85f) g.event(Hunt.E_BITE, g.rig.mouth[0], g.rig.mouth[1], g.rig.mouth[2])
                    g.bodyHit(1 shl Monster.HEAD or (1 shl Monster.NECK), 22f, true, 1)
                }
            }
            RAM -> {
                if (t < 1.1f) {
                    g.turnToward(toH, 60f, dt); m.walkAmt *= 0.95f
                    if (t > 0.5f && g.rnd.nextFloat() < dt * 10f) g.sparks.add(Spark(m.x, 0.1f, m.z, (g.rnd.nextFloat() - 0.5f) * 2f, 0.6f, (g.rnd.nextFloat() - 0.5f) * 2f, 1f, Hunt.P_DUST))
                    if (t > 0.9f && t - dt <= 0.9f) g.event(Hunt.E_GROWL, m.x, 3f, m.z)
                } else if (t < 3.6f) {
                    if (t < 1.7f) g.turnToward(toH, 30f, dt)
                    g.walk(11.5f * (0.3f + 0.7f * ease((t - 1.1f) / 0.5f)), dt)
                    g.bodyHit(1 shl Monster.HEAD or (1 shl Monster.BODY) or (1 shl Monster.LEGS) or (1 shl Monster.NECK), 22f, true, 1)
                    for (tr in Land.TREES) {
                        val tx = tr[0] - m.x; val tz = tr[1] - m.z
                        if (tx * tx + tz * tz < (tr[2] + 3.2f) * (tr[2] + 3.2f) && abs(wrapAngle(atan2(tx, tz) - m.yaw)) < 0.8f) {
                            m.state = WState.DAZED; m.t = 0f; m.move = -1; m.downLen = 3.4f
                            g.event(Hunt.E_CRASH, m.x, 3f, m.z); g.shake = max(g.shake, 0.8f)
                            g.note("Bramok rams a column and reels!", 0xFFF0D890.toInt())
                            repeat(40) { g.sparks.add(Spark(tr[0] + (g.rnd.nextFloat() - 0.5f) * 3f, 2f + g.rnd.nextFloat() * 6f, tr[1] + (g.rnd.nextFloat() - 0.5f) * 3f, (g.rnd.nextFloat() - 0.5f) * 3f, g.rnd.nextFloat() * 2f, (g.rnd.nextFloat() - 0.5f) * 3f, 2f, Hunt.P_DUST)) }
                            return
                        }
                    }
                } else {
                    if (m.trip && t < 3.7f) { g.topple(2.4f); return }
                    val v = 11.5f * (1f - ease((t - 3.6f) / 0.9f))
                    m.x += sin(m.yaw) * v * dt; m.z += cos(m.yaw) * v * dt
                    if (t > 4.0f) g.turnToward(toH, 60f, dt)
                    m.walkAmt *= 0.95f
                    if (g.rnd.nextFloat() < dt * 25f) g.sparks.add(Spark(m.x, 0.1f, m.z, (g.rnd.nextFloat() - 0.5f) * 2f, 0.8f, (g.rnd.nextFloat() - 0.5f) * 2f, 1f, Hunt.P_DUST))
                }
            }
            CROWN_SLAM -> {
                // Rears up on its hind legs, then brings its crown crashing down: the stones shake all round
                if (t < 0.9f) g.turnToward(toH, 45f, dt)
                if (t >= 1.35f && m.hitMask and 1 == 0) {
                    m.hitMask = 1
                    g.landHit(4.0f, 24f, 4.5f)
                    val fx = m.x + sin(m.yaw) * 4.5f; val fz = m.z + cos(m.yaw) * 4.5f
                    tremor(g, fx, fz, if (m.enraged) 9f else 7f, 0.6f)
                }
            }
            TAIL_SWING -> {
                if (t < 0.8f) m.yaw = wrapAngle(m.yaw - dt * 0.5f)
                if (t in 0.85f..1.6f) {
                    val k = ease((t - 0.85f) / 0.75f)
                    m.yaw = wrapAngle(m.turnTo - 0.4f + k * 2f * PI.toFloat())
                    m.turnRate = 8f
                    if (t - dt < 0.85f) g.event(Hunt.E_SPIN, m.x, 1.5f, m.z)
                    g.bodyHit(1 shl Monster.TAIL or (1 shl Monster.BODY), 24f, true, 1)
                }
                if (t > 1.6f) m.turnRate *= 0.8f
            }
            MUD -> {
                // Shakes itself like a wet dog: clods of mud fly out and come down around you
                m.walkAmt *= 0.9f
                if (t < 0.6f) g.turnToward(toH, 50f, dt)
                val times = floatArrayOf(1.1f, 1.3f, 1.5f)
                if (m.shots < 3 && t >= times[m.shots]) {
                    val a = g.rnd.nextFloat() * 6.283f; val r = if (m.shots == 0) 0.5f else 3f + g.rnd.nextFloat() * 3f
                    clod(g, h.x + sin(a) * r, h.z + cos(a) * r)
                    if (m.shots == 0) g.event(Hunt.E_SPIN, m.x, 2f, m.z)
                    m.shots++
                }
                if (t in 1.0f..1.6f && g.rnd.nextFloat() < dt * 40f && g.hsCount > 0) {
                    val i = g.rnd.nextInt(g.hsCount)
                    g.sparks.add(Spark(g.hsX[i], g.hsY[i], g.hsZ[i], (g.rnd.nextFloat() - 0.5f) * 8f, g.rnd.nextFloat() * 4f, (g.rnd.nextFloat() - 0.5f) * 8f, 0.8f, Hunt.P_DUST))
                }
            }
            HIP -> {
                if (t in 0.7f..0.92f) {
                    val lx = cos(m.yaw); val lz = -sin(m.yaw)
                    val v = 22f * sin((t - 0.7f) / 0.22f * PI.toFloat())
                    m.x += lx * m.side * v * dt; m.z += lz * m.side * v * dt
                    g.bodyHit(1 shl Monster.BODY or (1 shl Monster.LEGS) or (1 shl Monster.TAIL), 20f, true, 1)
                }
                if (t > 0.93f && t - dt <= 0.93f) g.footstep()
            }
            BODY_SLAM -> {
                // A heavy crouch, a lumbering leap, and it throws itself down on you; it takes a while to get up
                if (t < 1.1f) {
                    g.turnToward(toH, 50f, dt)
                    val ax = h.x - m.x; val az = h.z - m.z
                    val ad = sqrt(ax * ax + az * az).coerceAtLeast(0.1f)
                    val go = min(ad - 2f, 14f).coerceAtLeast(0f)
                    m.tx = m.x + ax / ad * go; m.tz = m.z + az / ad * go
                    m.fromX = m.x; m.fromZ = m.z
                } else if (t < 1.85f) {
                    val k = (t - 1.1f) / 0.75f
                    m.x = m.fromX + (m.tx - m.fromX) * k; m.z = m.fromZ + (m.tz - m.fromZ) * k
                    m.y = sin(k * PI.toFloat()) * 4.5f
                } else {
                    m.y = 0f
                    if (m.hitMask and 1 == 0) {
                        m.hitMask = 1
                        g.landHit(5.0f, 26f, 1f)
                        tremor(g, m.x, m.z, 9f, 0.5f)
                    }
                }
            }
            STOMP -> {
                if (t < 0.7f) g.turnToward(toH, 40f, dt)
                if (t >= 0.9f && m.hitMask and 1 == 0) {
                    m.hitMask = 1; g.footstep()
                    tremor(g, m.x, m.z, if (m.enraged) 8f else 6.5f, 0.8f)
                    g.landHit(2.6f, 14f, 1.2f)
                }
            }
            TURN -> {
                g.turnToward(toH, 170f, dt)
                m.y = sin((t / 1.15f).coerceIn(0f, 1f) * PI.toFloat()) * 0.35f
                if (t > 1.1f && t - dt <= 1.1f) g.footstep()
            }
        }
    }

    override fun movePose(g: Hunt, q: WPose, t: Float) {
        val m = g.mon
        val time = g.time
        when (m.move) {
            HEADBUTT -> {
                val wind = ease(t / 0.75f) * (1f - ease((t - 0.8f) / 0.08f))
                val hit = ease((t - 0.8f) / 0.1f) * (1f - ease((t - 1.15f) / 0.5f))
                q.neckPitch = -25f * wind + 35f * hit; q.headPitch = -15f * wind + 25f * hit
                q.bodyPitch = -8f * wind + 12f * hit; q.crouch = 0.25f * wind + 0.4f * hit; q.jaw = 0.3f * wind
                q.legL = 10f * hit; q.legR = -6f * hit
            }
            RAM -> {
                val wind = ease(t / 1.1f); val run = if (t > 1.1f && t < 3.65f) 1f else 0f
                val stop = ease((t - 3.6f) / 0.8f)
                q.crouch = 0.4f * wind * (1f - stop); q.neckPitch = (30f * wind + 10f * run) * (1f - stop); q.headPitch = 25f * wind * (1f - stop)
                q.bodyPitch = (10f * wind + 6f * run) * (1f - stop); q.wingFlap = sin(time * 8f) * 20f * run; q.jaw = 0.2f * run
                if (t < 1.1f) { q.legR = 15f * sin(time * 9f) * wind } // pawing the ground
            }
            CROWN_SLAM -> {
                val rear = ease((t - 0.2f) / 0.95f) * (1f - ease((t - 1.2f) / 0.15f))
                val slam = ease((t - 1.2f) / 0.15f) * (1f - ease((t - 1.9f) / 0.7f))
                q.bodyPitch = -28f * rear + 22f * slam; q.neckPitch = -20f * rear + 30f * slam; q.headPitch = -15f * rear + 35f * slam
                q.crouch = -0.2f * rear + 0.6f * slam; q.tailPitch = -15f * rear + 10f * slam; q.wingFlap = 40f * rear - 20f * slam
                q.legL = -10f * rear + 15f * slam; q.legR = -10f * rear + 15f * slam; q.kneeL = 20f * slam; q.kneeR = 20f * slam
                q.look = 1f - rear
            }
            TAIL_SWING -> {
                val coil = ease(t / 0.8f) * (1f - ease((t - 0.85f) / 0.1f))
                val spin = ease((t - 0.8f) / 0.1f) * (1f - ease((t - 1.6f) / 0.5f))
                q.crouch = 0.4f * coil + 0.5f * spin; q.tailYaw = -55f * coil + 30f * spin; q.tailPitch = 6f * coil
                q.neckYaw = 20f * coil - 15f * spin; q.bodyRoll = 4f * coil - 6f * spin; q.look = 1f - spin
            }
            MUD -> {
                val wind = ease(t / 0.9f) * (1f - ease((t - 1.0f) / 0.1f))
                val shake = if (t in 1.0f..1.7f) 1f else 0f
                q.crouch = 0.35f * wind + 0.2f * shake; q.bodyRoll = sin(time * 30f) * 9f * shake; q.neckYaw = sin(time * 30f + 1f) * 20f * shake
                q.tailYaw = sin(time * 30f + 2f) * 25f * shake; q.shake = 2f * shake; q.neckPitch = 10f * wind
            }
            HIP -> {
                val wind = ease(t / 0.65f) * (1f - ease((t - 0.7f) / 0.1f)); val hit = ease((t - 0.7f) / 0.1f) * (1f - ease((t - 0.95f) / 0.6f))
                q.bodyRoll = (-9f * wind + 18f * hit) * m.side; q.crouch = 0.3f * wind + 0.2f * hit; q.tailYaw = 28f * m.side * (wind - hit)
                q.neckYaw = 18f * m.side * hit
            }
            BODY_SLAM -> {
                val crouch = ease(t / 1.0f) * (1f - ease((t - 1.1f) / 0.08f))
                val air = if (t in 1.1f..1.85f) 1f else 0f
                val flop = ease((t - 1.85f) / 0.08f) * (1f - ease((t - 2.9f) / 0.7f))
                q.crouch = 0.9f * crouch - 0.2f * air + 1.4f * flop; q.bodyPitch = 12f * crouch - 8f * air + 6f * flop; q.bodyRoll = 25f * flop
                q.legL = -18f * air + 30f * flop; q.legR = -18f * air + 30f * flop; q.kneeL = 40f * flop; q.kneeR = 40f * flop
                q.neckPitch = 14f * crouch - 10f * air + 30f * flop; q.jaw = 0.4f * flop; q.tailPitch = -10f * air; q.look = 1f - flop
                q.wingFlap = 30f * air
            }
            STOMP -> {
                val lift = ease((t - 0.2f) / 0.6f) * (1f - ease((t - 0.85f) / 0.06f))
                val hit = ease((t - 0.85f) / 0.06f) * (1f - ease((t - 1.2f) / 0.6f))
                q.legR = 35f * lift; q.kneeR = 30f * lift; q.bodyRoll = -8f * lift + 4f * hit; q.crouch = 0.3f * hit; q.neckPitch = 15f * hit
            }
            TURN -> { val k = sin((t / 1.15f).coerceIn(0f, 1f) * PI.toFloat()); q.crouch = 0.3f * k; q.tailPitch = 6f * k }
        }
    }

    override fun restPose(g: Hunt, q: WPose) {
        // Carries its great head low, the tiny arms tucked in
        q.neckPitch += 6f
        q.wingFwd += 0.3f
    }

    override fun buildSpheres(g: Hunt) {
        val R = WyvernRig
        val sp = g.rig.spec
        g.sphere(R.HEAD, 0f, 0.2f, 0.6f, 1.05f, Monster.HEAD)
        g.sphere(R.NECK0 + 1, 0f, 0f, 0.25f, 0.85f, Monster.NECK)
        g.sphere(R.NECK0 + 3, 0f, 0f, 0.25f, 0.8f, Monster.NECK)
        g.sphere(R.CHEST, 0f, -0.1f, 0.15f, 1.5f, Monster.BODY)
        g.sphere(R.PELVIS, 0f, 0.0f, 0.6f, 1.6f, Monster.BODY)
        for (b in intArrayOf(R.LEG_L, R.LEG_R)) {
            g.sphere(b, 0f, -0.6f, 0f, 0.85f, Monster.LEGS)
            g.sphere(b + 1, 0f, -0.55f, 0f, 0.6f, Monster.LEGS)
            g.sphere(b + 3, 0f, 0f, 0.3f, 0.55f, Monster.LEGS)
        }
        for ((side, b) in intArrayOf(R.WING_L, R.WING_R).withIndex()) {
            val part = if (side == 0) Monster.WING_L else Monster.WING_R
            g.sphere(b + 1, sp.fore * 0.5f, 0f, 0f, 0.42f, part)
        }
        val tailN = if (g.mon.tailCut) tailCutAt else R.TAIL_N
        for (i in 1 until tailN) g.sphere(R.TAIL0 + i, 0f, 0f, sp.tailLen[i] * 0.5f, sp.tailR[i] + 0.15f, Monster.TAIL)
        if (!g.mon.tailCut) g.sphere(R.TAIL0 + R.TAIL_N - 1, 0f, 0f, sp.tailLen[R.TAIL_N - 1] * 1.1f, 0.85f, Monster.TAIL)
    }

    override fun hitTime(g: Hunt, t: Float): Float {
        val m = g.mon
        return when (m.move) {
            HEADBUTT -> 0.85f
            RAM -> if (t < 1.1f) 1.1f + g.distTo() / 11.5f - 0.4f else if (t < 3.6f && g.distTo() < 8f) t + 0.12f else -1f
            CROWN_SLAM -> if (g.distTo() < 10f) 1.35f else -1f
            TAIL_SWING -> 0.85f
            HIP -> 0.7f
            BODY_SLAM -> { val dx = g.hunter.x - m.tx; val dz = g.hunter.z - m.tz; if (t < 1.85f && dx * dx + dz * dz < 36f) 1.85f else -1f }
            STOMP -> if (g.distTo() < 8f) 0.9f else -1f
            else -> -1f
        }
    }

    override fun shotTime(g: Hunt): Float = if (g.mon.move == MUD && g.mon.shots < 3) floatArrayOf(1.1f, 1.3f, 1.5f)[g.mon.shots] + 0.6f else -1f
}
