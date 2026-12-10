package com.wanderstar.app

import kotlin.math.acos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** A pirate ship: where it is, its shield and hull, and what it's up to (an attack run, or breaking away). */
class Pirate(val pos: V3, val frame: Frame, var speed: Double, val design: Int) {
    val vel = V3()
    var shield = Combat.PIRATE_SHIELD
    var hull = Combat.PIRATE_HULL
    var fireT = 1.5
    var burst = 0
    var breaking = false
    var breakT = 0.0
    var side = 1.0
    /** Its shield bubble's glow when hit (fades). */
    var shieldHit = 0f
    val alive get() = hull > 0
}

/** A laser bolt in flight. */
class Bolt(val pos: V3, val vel: V3, var life: Double, val mine: Boolean) {
    val last = V3(pos.x, pos.y, pos.z)
}

/** A homing missile: it speeds up, turns after its target, and bursts close to it. */
class Missile(val pos: V3, val vel: V3, val target: Pirate?) {
    var life = 7.0
    val last = V3(pos.x, pos.y, pos.z)
}

/** An explosion (grows and fades over a couple of seconds). */
class Blast(val pos: V3, val size: Double) { var t = 0.0 }

/**
 * Pirates, lasers and shields. Pirates turn up now and then out in space (sooner, and more of them, when
 * you're carrying something worth taking), jam the pulse drive, and make attack runs, firing in bursts of three. Your
 * ship has a shield that soaks up hits and refills when you're not being hit, a hull under it, and two
 * cannons that fire in turn; lock on to a pirate and its lead ring shows where to aim, and shots go true when
 * your sight's in the ring.
 */
class Combat(private val g: Game) {
    val pirates = ArrayList<Pirate>()
    val bolts = ArrayList<Bolt>()
    val blasts = ArrayList<Blast>()
    val missiles = ArrayList<Missile>()
    /** Seconds until another missile can be fired (0: ready). */
    var missileCd = 0.0; private set
    var shield = SHIELD; private set
    var hull = HULL; private set
    /** Shield glow (fades), red flash for hull damage (fades). */
    var shieldHit = 0f; private set
    var hurt = 0f; private set
    /** The pirate locked on to, and where to aim to hit it (valid when [leadOn]). */
    var lock: Pirate? = null; private set
    val lead = V3()
    var leadOn = false; private set
    /** Sight in the lead ring: shots go true. */
    var onTarget = false; private set
    private var sinceHit = 99.0
    private var fireT = 0.0
    private var leftGun = true
    private var spawnT = 90.0
    private var lostT = 0.0
    private val rng = Rng(System.nanoTime())

    val active get() = pirates.isNotEmpty()
    /** Pirates near enough to jam the pulse drive. */
    val jammed get() = pirates.any { it.pos.dist(g.pos) < JAM }

    fun reset() {
        pirates.clear(); bolts.clear(); blasts.clear(); missiles.clear(); missileCd = 0.0
        shield = SHIELD; hull = HULL; shieldHit = 0f; hurt = 0f; lock = null; leadOn = false; onTarget = false
        spawnT = 90.0
    }

    /** At a station: everything mended. */
    fun repair() { shield = SHIELD; hull = HULL }

    /**
     * One step. [inSpace]: flying, out of any air (pirates only fight there). [cargoWorth]: what you're carrying
     * is worth (pirates come sooner for more). [safe]: by a station (they keep away).
     */
    fun step(dt: Double, flying: Boolean, inSpace: Boolean, fire: Boolean, cargoWorth: Int, safe: Boolean) {
        shieldHit = max(0f, shieldHit - dt.toFloat() * 2.5f)
        hurt = max(0f, hurt - dt.toFloat() * 1.8f)
        for (p in pirates) p.shieldHit = max(0f, p.shieldHit - dt.toFloat() * 2.5f)
        sinceHit += dt
        // The shield refills once nothing's hit it for a few seconds; the hull mends slowly when no one's about
        if (sinceHit > 4.0) shield = min(SHIELD, shield + SHIELD_REFILL * dt)
        if (pirates.isEmpty() && sinceHit > 6.0) hull = min(HULL, hull + 0.6 * dt)
        stepBlasts(dt)
        stepBolts(dt)
        stepMissiles(dt)
        missileCd = max(0.0, missileCd - dt)
        if (!flying) { if (pirates.isNotEmpty()) { pirates.clear(); lock = null }; leadOn = false; return }

        // Pirates turning up
        if (pirates.isEmpty()) {
            if (inSpace && !safe && !g.isPulsingFar()) {
                spawnT -= dt * (1.0 + min(3.0, cargoWorth / 1500.0))
                if (spawnT <= 0) spawn(cargoWorth)
            }
        } else if (!inSpace) {
            pirates.clear(); lock = null
            g.combatSay("The pirates broke off")
        } else {
            // Lost them?
            val near = pirates.minOf { it.pos.dist(g.pos) }
            lostT = if (near > LOSE) lostT + dt else 0.0
            if (lostT > 12.0) { pirates.clear(); lock = null; g.combatSay("You lost the pirates"); spawnT = 120.0 + rng.d() * 120 }
        }
        for (p in pirates) fly(p, dt, safe)
        targeting()
        if (fire && fireT <= 0) shoot()
        fireT -= dt
    }

    /** Pirates arrive: one to three, more the more you carry. */
    fun spawn(worth: Int) {
        val n = (1 + (if (worth > 800) 1 else 0) + (if (worth > 3000) 1 else 0) + (if (rng.d() < 0.25) 1 else 0)).coerceAtMost(3)
        val f = g.frame
        for (k in 0 until n) {
            val p = V3(g.pos.x, g.pos.y, g.pos.z).add(f.fwd, -2400.0 + rng.d() * 600).add(f.right, (rng.d() - 0.5) * 1800).add(f.up, (rng.d() - 0.5) * 900)
            val fr = Frame()
            fr.look(V3(g.pos.x - p.x, g.pos.y - p.y, g.pos.z - p.z).norm(), f.up)
            pirates.add(Pirate(p, fr, 450.0, rng.int(PIRATE_DESIGNS)).also { it.fireT = 2.0 + rng.d() * 2; it.side = if (rng.d() < 0.5) -1.0 else 1.0 })
        }
        spawnT = 150.0 + rng.d() * 150
        lostT = 0.0
        g.combatSay(if (n == 1) "Pirate closing in! Hold FIRE to shoot back" else "$n pirates closing in! Hold FIRE to shoot back")
        g.combatEvent("pirates")
    }

    // ---- Pirates ----

    private fun fly(p: Pirate, dt: Double, safe: Boolean) {
        val toPlayer = V3(g.pos.x - p.pos.x, g.pos.y - p.pos.y, g.pos.z - p.pos.z)
        val dist = toPlayer.len()
        val aim = leadPoint(p.pos, p.vel, g.pos, g.vel, PIRATE_BOLT) ?: V3(g.pos.x, g.pos.y, g.pos.z)
        val goal: V3
        if (!p.breaking) {
            goal = aim
            if (dist < 170) { p.breaking = true; p.breakT = 1.4 + rng.d() * 1.2; p.side = -p.side }
        } else {
            // Peel off past you and swing round for another run
            goal = V3(g.pos.x, g.pos.y, g.pos.z).add(p.frame.fwd, 900.0).add(p.frame.right, 700.0 * p.side).add(p.frame.up, 250.0)
            p.breakT -= dt
            if (p.breakT <= 0 && dist > 650) p.breaking = false
        }
        // Keep off planets and away from stations
        for (b in g.scene.bodies) {
            val gap = b.altitude(p.pos) - b.spec.airHeight
            if (gap < 2500) goal.add(V3(p.pos.x - b.pos.x, p.pos.y - b.pos.y, p.pos.z - b.pos.z).norm(), 3000.0)
        }
        if (safe || p.pos.dist(g.scene.stationPos) < 2000) goal.add(V3(p.pos.x - g.scene.stationPos.x, p.pos.y - g.scene.stationPos.y, p.pos.z - g.scene.stationPos.z).norm(), 4000.0)
        // Turn toward the goal at a pirate's rate, banking into it
        val want = V3(goal.x - p.pos.x, goal.y - p.pos.y, goal.z - p.pos.z).norm()
        val ang = acos(p.frame.fwd.dot(want).coerceIn(-1.0, 1.0))
        val turn = min(1.0, TURN * dt / max(ang, 1e-6))
        val nf = V3(p.frame.fwd.x + (want.x - p.frame.fwd.x) * turn, p.frame.fwd.y + (want.y - p.frame.fwd.y) * turn, p.frame.fwd.z + (want.z - p.frame.fwd.z) * turn).norm()
        val sideways = want.dot(p.frame.right)
        val up = V3(p.frame.up.x, p.frame.up.y, p.frame.up.z).add(p.frame.right, -sideways * dt * 2.0).norm()
        p.frame.look(nf, up)
        val target = when { dist > 1600 -> 680.0; p.breaking -> 400.0; else -> 330.0 }
        p.speed += (target - p.speed) * min(1.0, dt * 0.8)
        p.vel.set(p.frame.fwd).scale(p.speed)
        p.pos.add(p.vel, dt)
        // Firing: bursts of three when lined up
        p.fireT -= dt
        if (!p.breaking && dist < 1500 && p.fireT <= 0) {
            val toAim = V3(aim.x - p.pos.x, aim.y - p.pos.y, aim.z - p.pos.z).norm()
            if (p.frame.fwd.dot(toAim) > 0.982) {
                val err = 0.022
                val d = V3(toAim.x + (rng.d() - 0.5) * err, toAim.y + (rng.d() - 0.5) * err, toAim.z + (rng.d() - 0.5) * err).norm()
                val from = V3(p.pos.x, p.pos.y, p.pos.z).add(p.frame.fwd, 6.0)
                bolts.add(Bolt(from, V3(p.vel.x, p.vel.y, p.vel.z).add(d, PIRATE_BOLT), 1.3, false))
                g.combatEvent("enemylaser")
                p.burst++
                p.fireT = if (p.burst >= 3) { p.burst = 0; 0.9 + rng.d() * 0.7 } else 0.15
            }
        }
    }

    // ---- Your guns and lock ----

    private fun targeting() {
        var l = lock
        if (l != null && (!l.alive || l !in pirates || l.pos.dist(g.pos) > 4000)) l = null
        if (l == null) {
            var best = 0.55
            for (p in pirates) {
                val a = angleTo(p.pos)
                if (a < best && p.pos.dist(g.pos) < 2600) { best = a; l = p }
            }
        }
        lock = l
        if (l != null) {
            val lp = leadPoint(g.pos, g.vel, l.pos, l.vel, MY_BOLT)
            leadOn = lp != null
            if (lp != null) lead.set(lp)
            onTarget = leadOn && angleTo(lead) < ASSIST
        } else { leadOn = false; onTarget = false }
    }

    /** Locks on to [p] (picked by tapping its marker). */
    fun pick(p: Pirate) { if (p in pirates) lock = p }

    /** Fires a missile (at the lock, if there is one), if one's ready. */
    fun launch() {
        if (missileCd > 0) { g.combatSay("Missile reloading: ${missileCd.toInt() + 1} s"); return }
        val f = g.frame
        val from = V3(g.pos.x, g.pos.y, g.pos.z).add(f.up, -0.9).add(f.fwd, 1.5)
        missiles.add(Missile(from, V3(g.vel.x, g.vel.y, g.vel.z).add(f.fwd, 120.0), lock))
        missileCd = MISSILE_COOLDOWN
        g.combatEvent("missile")
        if (lock == null) g.combatSay("Missile away (no lock: it flies straight)")
    }

    private fun stepMissiles(dt: Double) {
        val it = missiles.iterator()
        while (it.hasNext()) {
            val m = it.next()
            m.last.set(m.pos)
            m.life -= dt
            val sp = m.vel.len()
            var dir = V3(m.vel.x / sp, m.vel.y / sp, m.vel.z / sp)
            val tg = m.target?.takeIf { it.alive && it in pirates }
            if (tg != null) {
                val aim = leadPoint(m.pos, V3(), tg.pos, tg.vel, max(sp, 400.0)) ?: tg.pos
                val want = V3(aim.x - m.pos.x, aim.y - m.pos.y, aim.z - m.pos.z).norm()
                val ang = acos(dir.dot(want).coerceIn(-1.0, 1.0))
                val k = min(1.0, MISSILE_TURN * dt / max(ang, 1e-6))
                dir = V3(dir.x + (want.x - dir.x) * k, dir.y + (want.y - dir.y) * k, dir.z + (want.z - dir.z) * k).norm()
            }
            val nsp = min(MISSILE_SPEED, sp + 700.0 * dt)
            m.vel.set(dir).scale(nsp)
            m.pos.add(m.vel, dt)
            // Bursts beside any pirate it passes close to
            val hit = pirates.firstOrNull { it.alive && segHits(m.last, m.pos, it.pos, 10.0) }
            if (hit != null) {
                it.remove()
                blasts.add(Blast(V3(m.pos.x, m.pos.y, m.pos.z), 0.6))
                g.combatEvent("boom")
                // (a missile's blast goes through much of a shield)
                val toShield = min(hit.shield, MISSILE_DAMAGE * 0.4)
                hit.shield -= toShield; hit.shieldHit = 1f
                hit.hull -= MISSILE_DAMAGE - toShield
                if (!hit.alive) damagePirate(hit, 0.0, hit.pos)
                continue
            }
            if (m.life <= 0) { it.remove(); blasts.add(Blast(V3(m.pos.x, m.pos.y, m.pos.z), 0.3)) }
        }
    }

    private fun angleTo(p: V3): Double {
        val d = V3(p.x - g.pos.x, p.y - g.pos.y, p.z - g.pos.z).norm()
        return acos(g.frame.fwd.dot(d).coerceIn(-1.0, 1.0))
    }

    private fun shoot() {
        val f = g.frame
        // The cannons under each wing, firing in turn (the model's +x is the ship's left)
        val side = if (leftGun) -1.0 else 1.0
        leftGun = !leftGun
        val from = V3(g.pos.x, g.pos.y, g.pos.z).add(f.right, side * 1.9).add(f.up, -0.25).add(f.fwd, 2.5)
        // Lined up on the lead ring: the shot goes true
        val dir = if (onTarget) V3(lead.x - from.x, lead.y - from.y, lead.z - from.z).norm() else V3(f.fwd.x, f.fwd.y, f.fwd.z)
        bolts.add(Bolt(from, V3(g.vel.x, g.vel.y, g.vel.z).add(dir, MY_BOLT), 1.15, true))
        fireT = 1.0 / FIRE_RATE
        g.combatEvent("laser")
    }

    // ---- Bolts, hits and explosions ----

    private fun stepBolts(dt: Double) {
        val it = bolts.iterator()
        while (it.hasNext()) {
            val b = it.next()
            b.last.set(b.pos)
            b.pos.add(b.vel, dt)
            b.life -= dt
            if (b.life <= 0) { it.remove(); continue }
            if (b.mine) {
                val hit = pirates.firstOrNull { it.alive && segHits(b.last, b.pos, it.pos, PIRATE_R) }
                if (hit != null) { it.remove(); damagePirate(hit, MY_DAMAGE, b.pos) }
            } else if (g.mode == Game.Mode.FLY && segHits(b.last, b.pos, g.pos, MY_R)) {
                it.remove(); damageMe(PIRATE_DAMAGE)
            }
        }
    }

    private fun damagePirate(p: Pirate, dmg: Double, at: V3) {
        if (dmg > 0) {
            if (p.shield > 0) { p.shield -= dmg; p.shieldHit = 1f; g.combatEvent("shieldhit") }
            else { p.hull -= dmg; blasts.add(Blast(V3(at.x, at.y, at.z), 0.25)); g.combatEvent("hit") }
        }
        if (!p.alive) {
            pirates.remove(p)
            if (lock === p) lock = null
            blasts.add(Blast(V3(p.pos.x, p.pos.y, p.pos.z), 1.0))
            g.combatEvent("boom")
            g.pirateDown(rng)
        }
    }

    private fun damageMe(dmg: Double) {
        sinceHit = 0.0
        if (shield > 0) { shield = max(0.0, shield - dmg); shieldHit = 1f; g.combatEvent("shieldhit") }
        else { hull -= dmg; hurt = 1f; g.combatEvent("hurt") }
        if (hull <= 0) {
            blasts.add(Blast(V3(g.pos.x, g.pos.y, g.pos.z), 1.3))
            pirates.clear(); lock = null; bolts.clear()
            g.combatEvent("boom")
            g.destroyed()
            shield = SHIELD; hull = HULL
        }
    }

    private fun stepBlasts(dt: Double) {
        val it = blasts.iterator()
        while (it.hasNext()) { val b = it.next(); b.t += dt; if (b.t > 2.2 * b.size + 0.3) it.remove() }
    }

    companion object {
        const val SHIELD = 100.0
        const val HULL = 100.0
        const val SHIELD_REFILL = 9.0
        const val PIRATE_SHIELD = 45.0
        const val PIRATE_HULL = 60.0
        const val MY_BOLT = 1700.0
        const val PIRATE_BOLT = 1300.0
        const val MY_DAMAGE = 8.0
        const val PIRATE_DAMAGE = 6.0
        const val FIRE_RATE = 7.0
        const val MY_R = 6.5
        const val PIRATE_R = 6.5
        /** Pirates' turn rate (radians a second). */
        const val TURN = 1.45
        /** Pirates within this jam the pulse drive; beyond this you've lost them (after a while). */
        const val JAM = 5000.0
        const val LOSE = 7000.0
        /** How far off the lead ring your sight can be and still have shots go true (radians). */
        const val ASSIST = 0.05
        const val PIRATE_DESIGNS = 2
        /** Missiles: seconds between them, top speed, turn rate, damage (enough to finish most pirates' hulls). */
        const val MISSILE_COOLDOWN = 9.0
        const val MISSILE_SPEED = 1100.0
        const val MISSILE_TURN = 2.6
        const val MISSILE_DAMAGE = 55.0

        /** Where to aim from [from] (moving [fv]) at a bolt speed [s] to hit something at [at] moving [tv]; null if it can't. */
        fun leadPoint(from: V3, fv: V3, at: V3, tv: V3, s: Double): V3? {
            val rx = at.x - from.x; val ry = at.y - from.y; val rz = at.z - from.z
            val vx = tv.x - fv.x; val vy = tv.y - fv.y; val vz = tv.z - fv.z
            val a = vx * vx + vy * vy + vz * vz - s * s
            val b = 2 * (rx * vx + ry * vy + rz * vz)
            val c = rx * rx + ry * ry + rz * rz
            val disc = b * b - 4 * a * c
            if (disc < 0 || a == 0.0) return null
            val sq = sqrt(disc)
            val t1 = (-b - sq) / (2 * a); val t2 = (-b + sq) / (2 * a)
            val t = listOf(t1, t2).filter { it > 0 }.minOrNull() ?: return null
            return V3(at.x + vx * t, at.y + vy * t, at.z + vz * t)
        }

        /** Does the segment [a]-[b] pass within [r] of [c]? */
        fun segHits(a: V3, b: V3, c: V3, r: Double): Boolean {
            val dx = b.x - a.x; val dy = b.y - a.y; val dz = b.z - a.z
            val l2 = dx * dx + dy * dy + dz * dz
            var t = if (l2 > 0) ((c.x - a.x) * dx + (c.y - a.y) * dy + (c.z - a.z) * dz) / l2 else 0.0
            t = t.coerceIn(0.0, 1.0)
            val px = a.x + dx * t - c.x; val py = a.y + dy * t - c.y; val pz = a.z + dz * t - c.z
            return px * px + py * py + pz * pz < r * r
        }
    }
}
