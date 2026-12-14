package com.wanderstar.app

import kotlin.math.acos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Something that can be locked on to and shot: a pirate, or a battleship's turret or reactor. */
interface Target {
    val pos: V3
    val vel: V3
    val alive: Boolean
}

/** A pirate ship: where it is, its shield and hull, and what it's up to (an attack run, or breaking away). */
class Pirate(override val pos: V3, val frame: Frame, var speed: Double, val design: Int, val paint: Int = 0) : Target {
    override val vel = V3()
    var shield = Combat.PIRATE_SHIELD
    var hull = Combat.PIRATE_HULL
    var fireT = 1.5
    /** Seconds since it last fired (for the flash at its guns). */
    var shotAge = 9.0
    var burst = 0
    var breaking = false
    var breakT = 0.0
    var side = 1.0
    /** Which slot it holds in a group, so two pirates don't fly the same line. */
    var lane = 0
    var rise = 1.0
    /** Its shield bubble's glow when hit (fades). */
    var shieldHit = 0f
    override val alive get() = hull > 0
}

/**
 * One of a battleship's weak points: a turret on its deck or flank, or (once enough turrets are gone) the reactor at its
 * stern. A turret stands on the hull along [mount] (in the ship's frame), and is a twin gun ([kind] 0) or a single one (1).
 */
class WeakPoint(val local: V3, val reactor: Boolean, val mount: V3 = V3(0.0, 1.0, 0.0), val kind: Int = 0) : Target {
    override val pos = V3()
    override val vel = V3()
    var hp = if (reactor) Combat.REACTOR_HP else Combat.TURRET_HP
    var fireT = 3.0
    /** Seconds since it last fired, and which way (for the flash at its muzzle). */
    var shotAge = 9.0
    val shotDir = V3()
    /** Glow when hit (fades). */
    var hit = 0f
    override val alive get() = hp > 0
}

/**
 * A pirate battleship: kilometres long, slow, bristling with turrets, launching fighters from its hangar. It hunts
 * you while you're wanted, following you from system to system. Knock out enough turrets and its reactor's shield
 * fails; destroy the reactor and the whole ship goes up.
 */
class Battleship(val pos: V3, val frame: Frame, val look: Long = 1L) {
    private val lookRng = Rng(Rng.mix(0xB5A1EL, look))
    /** Its name ("the Iron Maw"), its paint (one of [Combat.BS_PAINTS]) and its turrets' kinds: all from [look]. */
    val name = "the " + Combat.BS_NAME_A[lookRng.int(Combat.BS_NAME_A.size)] + " " + Combat.BS_NAME_B[lookRng.int(Combat.BS_NAME_B.size)]
    val paint = lookRng.int(Combat.BS_PAINTS.size)
    val vel = V3()
    var speed = 0.0
    val weak = ArrayList<WeakPoint>()
    var launchT = 12.0
    /** Seconds it's been too far from you (then it jumps after you). */
    var farT = 0.0
    /** Counting up once its reactor's gone (it breaks up for a few seconds before it blows). */
    var dying = -1.0
    /** Its warp-in flash (fades). */
    var arrive = 1f
    val reactor get() = weak.last()
    val turretsLeft get() = weak.count { !it.reactor && it.alive }
    /** The reactor's shield is down once enough turrets are destroyed. */
    val exposed get() = turretsLeft <= Combat.TURRETS - Combat.TURRETS_TO_EXPOSE
    init {
        for ((i, t) in Combat.TURRET_SPOTS.withIndex()) {
            val m = Combat.TURRET_MOUNTS[i]
            weak.add(WeakPoint(V3(t[0], t[1], t[2]), false, V3(m[0], m[1], m[2]), if (lookRng.chance(0.4f)) 1 else 0))
        }
        weak.add(WeakPoint(V3(0.0, 0.0, -Combat.BS_HALF_LEN * 0.97), true))
    }
    /** Where a point given in the ship's own frame (metres) is now. */
    fun world(l: V3, out: V3): V3 = out.set(pos).add(frame.right, -l.x).add(frame.up, l.y).add(frame.fwd, l.z)
}

/** A laser bolt in flight. */
class Bolt(val pos: V3, val vel: V3, var life: Double, val mine: Boolean, val damage: Double = Combat.PIRATE_DAMAGE, val big: Boolean = false, val heavy: Boolean = false) {
    val last = V3(pos.x, pos.y, pos.z)
    /** Where it was fired from (its glowing tail never reaches back past the gun). */
    val origin = V3(pos.x, pos.y, pos.z)
}

/** A homing missile: it speeds up, turns after its target, and bursts close to it. */
class Missile(val pos: V3, val vel: V3, val target: Target?, val heavy: Boolean = false) {
    var life = 7.0
    val last = V3(pos.x, pos.y, pos.z)
    /** Where it was launched from (its flame never reaches back past the launcher). */
    val origin = V3(pos.x, pos.y, pos.z)
    /** Where it's been lately (a smoke trail): positions, newest first. */
    val trail = ArrayList<V3>()
    var trailT = 0.0
}

/** The smoke a missile left behind, thinning and spreading after it's gone. */
class Smoke(val trail: List<V3>) { var age = 0.0 }

/** An explosion (grows and fades over a couple of seconds); or, [kind] 1/2, a burst of sparks where a shot hit a shield/hull. */
class Blast(val pos: V3, val size: Double, val kind: Int = 0) { var t = 0.0 }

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
    var lock: Target? = null; private set
    val lead = V3()
    var leadOn = false; private set
    /** Sight in the lead ring: shots go true. */
    var onTarget = false; private set
    private var sinceHit = 99.0
    private var fireT = 0.0
    private var leftGun = true
    private var spawnT = FIRST_SPAWN
    private var lostT = 0.0
    private var lastNear = 0.0
    private val rng = Rng(System.nanoTime())
    /** The battleship hunting you (null: none here). */
    var battleship: Battleship? = null; private set
    /** How wanted you are by the pirate clans: 0..5 stars (fractions fill in). */
    var heat = 0.0
    val stars get() = heat.toInt().coerceIn(0, MAX_STARS)
    /** Seconds until a battleship that's tracking you arrives (below 0: none on its way). */
    var huntT = -1.0
    private var bsCool = 0.0
    /** The looks (paint, turrets, name) of the battleship hunting you (0: none yet; saved, so it's the same one later). */
    var bsLook = 0L
    /** Your last shot: where from (for the muzzle flash) and how long ago. A battleship fires both bow guns. */
    val shotFrom = V3(); val shotFrom2 = V3(); var shotTwin = false; var shotHeavy = false; var shotAge = 9.0; private set
    /** Where the last shot left your ship and which way it went, in the ship's own frame (right, up, forward), so its
     * muzzle flash rides with the ship (an absolute point would be left behind at speed: a "backfire"). */
    val shotLocal = V3(); val shotLocal2 = V3(); val shotDirLocal = V3(); val shotDirLocal2 = V3()
    private val tmp = V3()
    /** Clear every bolt once the loop over them is done. */
    private var wipeBolts = false

    val active get() = pirates.isNotEmpty() || battleship != null
    /** Pirates near enough to jam the pulse drive (a battleship's reach is wider). */
    val jammed get() = pirates.any { it.pos.dist(g.pos) < JAM } || (battleship?.let { it.dying < 0 && it.pos.dist(g.pos) < BS_JAM } ?: false)

    fun reset() {
        pirates.clear(); bolts.clear(); blasts.clear(); missiles.clear(); smokes.clear(); missileCd = 0.0
        shield = SHIELD; hull = HULL; shieldHit = 0f; hurt = 0f; lock = null; leadOn = false; onTarget = false
        spawnT = FIRST_SPAWN; battleship = null; bsLook = 0L; heat = 0.0; huntT = -1.0; bsCool = 0.0
    }

    /** Leaving this system (a jump, a cruise, a wormhole): anyone hunting you follows if you're wanted enough. */
    fun leftSystem() {
        val hunted = battleship != null || stars >= BS_STARS
        pirates.clear(); bolts.clear(); missiles.clear(); smokes.clear(); lock = null; leadOn = false; onTarget = false
        battleship = null
        if (hunted) huntT = HUNT_DELAY + rng.d() * 20
        spawnT = min(spawnT, FIRST_SPAWN)
    }

    /** Your record cleared (paid off at a station). */
    fun clearRecord() { heat = 0.0; huntT = -1.0 }

    private fun addHeat(h: Double) {
        val before = stars
        heat = min(MAX_STARS + 0.99, heat + h)
        if (stars > before) g.combatSay("Wanted: ${"★".repeat(stars)}" + when {
            stars >= BS_STARS && before < BS_STARS -> "  the pirate clans have sent a battleship after you"
            stars >= 2 && before < 2 -> "  pirates will come more often"
            else -> ""
        })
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
        shotAge += dt
        // Stars stay while you're in space, whether you fight, sit still, or fly off. They only cool off while you're landed or docked.
        if (!flying && pirates.isEmpty() && battleship == null && heat > 0 && huntT < 0) {
            val before = stars
            heat = max(0.0, heat - dt / HEAT_FADE_DOCKED)
            if (stars < before) g.combatSay(if (heat <= 0.0) "No longer wanted" else "Laying low. Wanted: ${"★".repeat(stars)}")
        }
        bsCool = max(0.0, bsCool - dt)
        if (!flying) { if (pirates.isNotEmpty()) { pirates.clear(); lock = null }; battleship = null; leadOn = false; return }

        // A battleship: tracking you here from another system, or sent once you're wanted enough
        if (battleship == null && inSpace && !safe && !g.isPulsingFar()) {
            if (huntT >= 0) { huntT -= dt; if (huntT < 0) spawnBattleship(true) }
            else if (stars >= BS_STARS && bsCool <= 0) spawnBattleship(false)
        }
        battleship?.let { stepBattleship(it, dt, inSpace) }

        // Pirates turning up (more often the more wanted you are, and the more you carry)
        if (pirates.isEmpty()) {
            if (inSpace && !safe && !g.isPulsingFar()) {
                spawnT -= dt * (1.0 + min(1.0, cargoWorth / 3000.0))
                if (spawnT <= 0) spawn(cargoWorth)
            }
        } else if (!inSpace) {
            pirates.clear(); lock = null
            g.combatSay("The pirates broke off")
        } else {
            // Lost them?
            val near = pirates.minOf { it.pos.dist(g.pos) }
            // (only while you're getting away: closing on them, even from far off, never loses them)
            val opening = near > lastNear
            lastNear = near
            lostT = if (near > LOSE && opening) lostT + dt else max(0.0, lostT - dt * 2)
            if (lostT > 12.0) {
                pirates.clear(); lock = null
                g.combatSay(if (stars > 0) "You lost them. Still wanted: ${"★".repeat(stars)}" else "You lost the pirates")
                spawnT = SPAWN_GAP + rng.d() * SPAWN_GAP
            }
        }
        for (p in pirates) fly(p, dt, safe)
        unstick()
        targeting()
        if (fire && fireT <= 0) shoot()
        fireT -= dt
    }

    /** Hard separation after they move, so two ships cannot sit inside each other. */
    private fun unstick() {
        val n = pirates.size
        // (well apart: a dozen-metre ship only 110 m from another looked stacked on it from a kilometre off)
        val gap = PIRATE_GAP
        if (n >= 2) {
            repeat(3) {
                for (i in 0 until n) {
                    val a = pirates[i]
                    for (j in i + 1 until n) {
                        val b = pirates[j]
                        var dx = a.pos.x - b.pos.x
                        var dy = a.pos.y - b.pos.y
                        var dz = a.pos.z - b.pos.z
                        var d2 = dx * dx + dy * dy + dz * dz
                        if (d2 >= gap * gap) continue
                        if (d2 < 1.0) {
                            dx = 1.0; dy = 0.25 * (i + 1); dz = -0.4 * (j + 1)
                            d2 = dx * dx + dy * dy + dz * dz
                        }
                        val d = sqrt(d2)
                        val push = (gap - d) * 0.5 + 0.5
                        val away = V3(dx / d, dy / d, dz / d)
                        a.pos.add(away, push)
                        b.pos.add(away, -push)
                    }
                }
            }
        }
        val bs = battleship ?: return
        if (bs.dying >= 0) return
        val rad = 260.0
        for (p in pirates) shoveOffSpine(bs, p.pos, rad)
    }

    /** Keeps a point outside the battleship's hull, along its length. */
    private fun shoveOffSpine(bs: Battleship, pos: V3, rad: Double) {
        val relx = pos.x - bs.pos.x
        val rely = pos.y - bs.pos.y
        val relz = pos.z - bs.pos.z
        val along = relx * bs.frame.fwd.x + rely * bs.frame.fwd.y + relz * bs.frame.fwd.z
        val c = along.coerceIn(-BS_HALF_LEN * 0.92, BS_HALF_LEN * 0.92)
        val cx = bs.pos.x + bs.frame.fwd.x * c
        val cy = bs.pos.y + bs.frame.fwd.y * c
        val cz = bs.pos.z + bs.frame.fwd.z * c
        var dx = pos.x - cx
        var dy = pos.y - cy
        var dz = pos.z - cz
        var d2 = dx * dx + dy * dy + dz * dz
        if (d2 >= rad * rad) return
        if (d2 < 1.0) { dx = bs.frame.up.x; dy = bs.frame.up.y; dz = bs.frame.up.z; d2 = 1.0 }
        val d = sqrt(d2)
        val push = rad - d + 1.0
        pos.add(V3(dx / d, dy / d, dz / d), push)
    }

    private fun pushOffHull(bs: Battleship) {
        for (p in pirates) shoveOffSpine(bs, p.pos, 260.0)
    }

    /** The leviathan's beam ends the battleship. The player is not paid for it. */
    fun leviathanAte() {
        val bs = battleship ?: return
        if (bs.dying >= 0) return
        bs.dying = 0.0
        heat = 0.0
        huntT = -1.0
        pirates.clear()
        lock = null
        g.combatSay("The leviathan's beam destroyed the battleship. The clans lost the trail")
        g.combatEvent("bigboom")
    }

    /** One pirate, or two if you're hauling a rich cargo. Wanted never sends a crowd. */
    fun spawn(worth: Int) {
        val n = if (worth > 4000) 2 else 1
        val f = g.frame
        val base = pirates.size
        for (k in 0 until n) {
            val p = V3(g.pos.x, g.pos.y, g.pos.z).add(f.fwd, -2400.0 + rng.d() * 600).add(f.right, (rng.d() - 0.5) * 1800).add(f.up, (rng.d() - 0.5) * 900)
            val fr = Frame()
            fr.look(V3(g.pos.x - p.x, g.pos.y - p.y, g.pos.z - p.z).norm(), f.up)
            pirates.add(Pirate(p, fr, 120.0, rng.int(PIRATE_DESIGNS), rng.int(PIRATE_PAINTS.size)).also {
                it.fireT = 1.2 + rng.d() * 1.2
                seat(it, base + k)
            })
        }
        spawnT = SPAWN_GAP + rng.d() * SPAWN_GAP
        lostT = 0.0
        g.combatSay(if (n == 1) "Pirate closing in! Hold FIRE to shoot back" else "$n pirates closing in! Hold FIRE to shoot back")
        g.combatEvent("pirates")
    }

    // ---- Pirates ----

    private fun fly(p: Pirate, dt: Double, safe: Boolean) {
        val toPlayer = V3(g.pos.x - p.pos.x, g.pos.y - p.pos.y, g.pos.z - p.pos.z)
        val dist = toPlayer.len()
        val aim = leadPoint(p.pos, p.vel, g.pos, g.vel, PIRATE_BOLT) ?: V3(g.pos.x, g.pos.y, g.pos.z)
        // Each pirate holds its own spot off your bow, so a pair doesn't fly the same line and stack.
        val ahead = 360.0 + (p.lane % 3) * 200.0
        val wide = 520.0 + (p.lane % 4) * 180.0
        val high = 160.0 + (p.lane % 3) * 120.0
        val flank = V3(g.pos.x, g.pos.y, g.pos.z).add(g.frame.fwd, ahead).add(g.frame.right, wide * p.side).add(g.frame.up, high * p.rise)
        if (dist < 240.0) { p.breaking = true; p.breakT = 1.8; p.side = -p.side }
        val peeling = p.breaking
        if (p.breaking) {
            p.breakT -= dt
            if (p.breakT <= 0 && dist > 520) p.breaking = false
        }
        val goal = if (peeling) {
            V3(g.pos.x, g.pos.y, g.pos.z).add(p.frame.right, (900.0 + p.lane * 220.0) * p.side).add(p.frame.up, 260.0 * p.rise).add(p.frame.fwd, 350.0 + p.lane * 80.0)
        } else flank
        for (o in pirates) {
            if (o === p) continue
            val dx = p.pos.x - o.pos.x; val dy = p.pos.y - o.pos.y; val dz = p.pos.z - o.pos.z
            val d2 = dx * dx + dy * dy + dz * dz
            // (they steer apart well before the hard limit, so a group spreads out rather than bunching up)
            val keep = PIRATE_GAP * 2.0
            if (d2 < keep * keep && d2 > 0.25) {
                val d = sqrt(d2)
                goal.add(V3(dx / d, dy / d, dz / d), (keep - d) * 7.0)
            }
        }
        for (b in g.scene.bodies) {
            val gap = b.altitude(p.pos) - b.spec.airHeight
            if (gap < 2500) goal.add(V3(p.pos.x - b.pos.x, p.pos.y - b.pos.y, p.pos.z - b.pos.z).norm(), 3000.0)
        }
        if (safe || p.pos.dist(g.scene.stationPos) < 2000) goal.add(V3(p.pos.x - g.scene.stationPos.x, p.pos.y - g.scene.stationPos.y, p.pos.z - g.scene.stationPos.z).norm(), 4000.0)
        // Face you, so they can shoot while they slide toward the flank
        val face = V3(aim.x - p.pos.x, aim.y - p.pos.y, aim.z - p.pos.z).norm()
        val ang = acos(p.frame.fwd.dot(face).coerceIn(-1.0, 1.0))
        val turn = min(1.0, TURN * dt / max(ang, 1e-6))
        val nf = V3(p.frame.fwd.x + (face.x - p.frame.fwd.x) * turn, p.frame.fwd.y + (face.y - p.frame.fwd.y) * turn, p.frame.fwd.z + (face.z - p.frame.fwd.z) * turn).norm()
        val sideways = face.dot(p.frame.right)
        val up = V3(p.frame.up.x, p.frame.up.y, p.frame.up.z).add(p.frame.right, -sideways * dt * 1.2).norm()
        p.frame.look(nf, up)
        val target = when { dist > 1400 -> 190.0; peeling -> 140.0; else -> 75.0 }
        p.speed += (target - p.speed) * min(1.0, dt * 0.4)
        val move = V3(goal.x - p.pos.x, goal.y - p.pos.y, goal.z - p.pos.z).norm()
        val fly = if (peeling) move else V3(move.x * 0.8 + p.frame.fwd.x * 0.2, move.y * 0.8 + p.frame.fwd.y * 0.2, move.z * 0.8 + p.frame.fwd.z * 0.2).norm()
        p.vel.set(fly).scale(p.speed)
        p.pos.add(p.vel, dt)
        // More shots, from a fighting range, spread enough that flying matters
        p.fireT -= dt
        p.shotAge += dt
        if (!peeling && dist > 320 && dist < 1300 && p.fireT <= 0) {
            val toAim = V3(aim.x - p.pos.x, aim.y - p.pos.y, aim.z - p.pos.z).norm()
            if (p.frame.fwd.dot(toAim) > 0.90) {
                val err = 0.055
                val d = V3(toAim.x + (rng.d() - 0.5) * err, toAim.y + (rng.d() - 0.5) * err, toAim.z + (rng.d() - 0.5) * err).norm()
                val from = V3(p.pos.x, p.pos.y, p.pos.z).add(p.frame.fwd, 6.0)
                bolts.add(Bolt(from, V3(p.vel.x, p.vel.y, p.vel.z).add(d, PIRATE_BOLT), 2.2, false))
                p.shotAge = 0.0
                g.combatEvent("enemylaser")
                p.burst++
                p.fireT = if (p.burst >= 5) { p.burst = 0; 0.55 + rng.d() * 0.45 } else 0.16
            }
        }
    }

    // ---- Your guns and lock ----

    private fun targeting() {
        var l = lock
        if (l != null && (!l.alive || !lockable(l) || l.pos.dist(g.pos) > (if (l is WeakPoint) 13000.0 else 4000.0))) l = null
        // (nothing's locked on to until you tap LOCK, or a pirate's marker)
        lock = l
        if (l != null) {
            val lp = leadPoint(g.pos, g.vel, l.pos, l.vel, MY_BOLT)
            leadOn = lp != null
            if (lp != null) lead.set(lp)
            onTarget = leadOn && angleTo(lead) < ASSIST
        } else { leadOn = false; onTarget = false }
    }

    /** Puts a pirate on its own side of you: left or right, high or low, a different distance out. */
    private fun seat(p: Pirate, k: Int) {
        p.lane = k
        p.side = if (k % 2 == 0) -1.0 else 1.0
        p.rise = if (k % 4 < 2) 1.0 else -1.0
    }

    /** Locks on to [p] (picked by tapping its marker). */
    fun pick(p: Pirate) { if (p in pirates) lock = p }

    /** The LOCK button: locks on to whatever's nearest your sight (a pirate, or a battleship's turret or reactor); tapped again, lets go. */
    fun toggleLock(): String {
        if (lock != null) { lock = null; leadOn = false; onTarget = false; return "Lock released" }
        var best = 0.6; var l: Target? = null
        for (p in pirates) {
            val a = angleTo(p.pos)
            if (a < best && p.pos.dist(g.pos) < 4000) { best = a; l = p }
        }
        battleship?.let { bs ->
            for (w in bs.weak) {
                if (!lockable(w)) continue
                val a = angleTo(w.pos)
                if (a < best && w.pos.dist(g.pos) < 12000) { best = a; l = w }
            }
        }
        lock = l
        return when (l) {
            null -> "Nothing to lock on to: point your nose at a pirate and tap LOCK"
            is WeakPoint -> if (l.reactor) "Locked on: the battleship's reactor" else "Locked on: a battleship turret"
            else -> "Locked on"
        }
    }

    /** Can [t] be locked on to now? (A pirate still here; a turret still standing; the reactor once its shield's down.) */
    private fun lockable(t: Target): Boolean = when (t) {
        is Pirate -> t in pirates
        is WeakPoint -> battleship?.let { bs -> bs.dying < 0 && t in bs.weak && t.alive && (!t.reactor || bs.exposed) } ?: false
        else -> false
    }

    /** Fires a missile (at the lock, if there is one), if one's ready. */
    fun launch() {
        if (missileCd > 0) { g.combatSay("Missile reloading: ${missileCd.toInt() + 1} s"); return }
        val f = g.frame
        // (the launcher at the front, under the nose)
        val tube = if (g.aboardCorvette) hullPoint(0.0, -6.0, 108.0) else V3(g.pos.x, g.pos.y, g.pos.z).add(f.up, -0.6).add(f.fwd, nose() * 0.7)
        // It leaves forward, turned toward what it's locked on to (or else where you're looking) as far as the
        // launcher allows; a target further round, even behind you, it curves back to after it's away
        val tg = lock
        val dir = if (tg != null) {
            val lp = leadPoint(tube, g.vel, tg.pos, tg.vel, MISSILE_SPEED) ?: tg.pos
            withinArc(V3(lp.x - tube.x, lp.y - tube.y, lp.z - tube.z).norm(), MISSILE_ARC)
        } else aimFrom(tube, MISSILE_ARC)
        missiles.add(Missile(tube, V3(g.vel.x, g.vel.y, g.vel.z).add(dir, if (g.aboardCorvette) 220.0 else 120.0), lock, g.aboardCorvette))
        missileCd = MISSILE_COOLDOWN
        g.combatEvent("missile")
        g.combatShake(0.3)
        if (lock == null) g.combatSay("Missile away (no lock: it flies straight)")
    }

    /** Missiles' smoke, lingering after them. */
    val smokes = ArrayList<Smoke>()

    /** A missile's gone (it struck, or burnt out): its smoke stays a while. */
    private fun leaveSmoke(m: Missile) {
        if (m.trail.size < 2) return
        smokes.add(Smoke(ArrayList(m.trail).also { it.add(0, V3(m.pos.x, m.pos.y, m.pos.z)) }))
        if (smokes.size > 5) smokes.removeAt(0)
    }

    private fun stepMissiles(dt: Double) {
        val si = smokes.iterator()
        while (si.hasNext()) { val sm = si.next(); sm.age += dt; if (sm.age > SMOKE_LIFE) si.remove() }
        val it = missiles.iterator()
        while (it.hasNext()) {
            val m = it.next()
            m.last.set(m.pos)
            m.life -= dt
            val sp = m.vel.len()
            var dir = V3(m.vel.x / sp, m.vel.y / sp, m.vel.z / sp)
            val tg = m.target?.takeIf { it.alive && lockable(it) }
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
            // Its smoke trail
            m.trailT -= dt
            if (m.trailT <= 0) { m.trailT = 0.03; m.trail.add(0, V3(m.pos.x, m.pos.y, m.pos.z)); if (m.trail.size > TRAIL_POINTS) m.trail.removeAt(m.trail.size - 1) }
            // A battleship's turret or reactor
            val bs = battleship
            if (bs != null && bs.dying < 0) {
                val w = bs.weak.firstOrNull { it.alive && segHits(m.last, m.pos, it.pos, if (it.reactor) REACTOR_R else TURRET_R) }
                if (w != null) {
                    it.remove(); leaveSmoke(m)
                    blasts.add(Blast(V3(m.pos.x, m.pos.y, m.pos.z), 1.4))
                    g.combatEvent("boom")
                    damageWeak(bs, w, MISSILE_DAMAGE * 1.6)
                    continue
                }
                if (insideHull(bs, m.pos, 0.0)) { it.remove(); leaveSmoke(m); blasts.add(Blast(V3(m.pos.x, m.pos.y, m.pos.z), 1.0)); g.combatEvent("boom"); continue }
            }
            // Bursts beside any pirate it passes close to
            val hit = pirates.firstOrNull { it.alive && segHits(m.last, m.pos, it.pos, 10.0) }
            if (hit != null) {
                it.remove(); leaveSmoke(m)
                blasts.add(Blast(V3(m.pos.x, m.pos.y, m.pos.z), 0.6))
                g.combatEvent("boom")
                // (a missile's blast goes through much of a shield)
                val toShield = min(hit.shield, MISSILE_DAMAGE * 0.4)
                hit.shield -= toShield; hit.shieldHit = 1f
                hit.hull -= MISSILE_DAMAGE - toShield
                if (!hit.alive) damagePirate(hit, 0.0, hit.pos)
                continue
            }
            if (m.life <= 0) { it.remove(); leaveSmoke(m); blasts.add(Blast(V3(m.pos.x, m.pos.y, m.pos.z), 0.3)) }
        }
    }

    /** How far [p] is from where you're aiming: the way you're looking from the ship (its nose unless you look round). */
    private fun angleTo(p: V3): Double {
        val d = V3(p.x - g.pos.x, p.y - g.pos.y, p.z - g.pos.z).norm()
        return acos(g.lookDir().dot(d).coerceIn(-1.0, 1.0))
    }

    /**
     * Which way a shot from [from] (a gun at the front of the ship) goes: at the locked target's lead point when you're
     * aiming near it, otherwise the way you're looking. Never further off the nose than [arc] radians: the guns are at
     * the front and swing only so far, so a shot always leaves forward (look right round and it goes at the edge of
     * that arc, toward where you're looking).
     */
    private fun aimFrom(from: V3, arc: Double = FIRE_ARC): V3 {
        if (leadOn && angleTo(lead) < AIM_ASSIST) {
            val d = V3(lead.x - from.x, lead.y - from.y, lead.z - from.z).norm()
            if (acos(g.frame.fwd.dot(d).coerceIn(-1.0, 1.0)) <= arc) return d
        }
        return withinArc(g.lookDir(), arc)
    }

    /** [d] (unit), turned toward the nose until it's no more than [arc] radians off it. */
    private fun withinArc(d: V3, arc: Double): V3 {
        val f = g.frame.fwd
        val c = f.dot(d).coerceIn(-1.0, 1.0)
        val off = acos(c)
        if (off <= arc) return V3(d.x, d.y, d.z)
        // (the way off the nose it points; straight behind, any side will do: up)
        var sx = d.x - f.x * c; var sy = d.y - f.y * c; var sz = d.z - f.z * c
        var sl = kotlin.math.sqrt(sx * sx + sy * sy + sz * sz)
        if (sl < 1e-6) { sx = g.frame.up.x; sy = g.frame.up.y; sz = g.frame.up.z; sl = 1.0 }
        val ca = kotlin.math.cos(arc); val sa = kotlin.math.sin(arc)
        return V3(f.x * ca + sx / sl * sa, f.y * ca + sy / sl * sa, f.z * ca + sz / sl * sa).norm()
    }

    /** [p] (absolute) and [d] (a direction) in your ship's own frame: right, up, forward. */
    private fun toLocal(p: V3, out: V3): V3 {
        val f = g.frame; val x = p.x - g.pos.x; val y = p.y - g.pos.y; val z = p.z - g.pos.z
        return out.set(x * f.right.x + y * f.right.y + z * f.right.z, x * f.up.x + y * f.up.y + z * f.up.z, x * f.fwd.x + y * f.fwd.y + z * f.fwd.z)
    }
    private fun dirLocal(d: V3, out: V3): V3 {
        val f = g.frame
        return out.set(d.x * f.right.x + d.y * f.right.y + d.z * f.right.z, d.x * f.up.x + d.y * f.up.y + d.z * f.up.z, d.x * f.fwd.x + d.y * f.fwd.y + d.z * f.fwd.z)
    }

    /** How far forward of its middle the nose of your ship is (metres), by design (its model's length). */
    private fun nose(): Double = NOSE.getOrElse(g.scene.shipDesign) { 4.5 }

    private fun shoot() {
        val f = g.frame
        if (g.aboardCorvette) {
            // (the bow guns, at the front of the hull)
            val left = hullPoint(16.0, 8.0, 104.0)
            val right = hullPoint(-16.0, 8.0, 104.0)
            val dirL = aimFrom(left); val dirR = aimFrom(right)
            val kick = V3(g.vel.x, g.vel.y, g.vel.z)
            bolts.add(Bolt(left, V3(kick.x, kick.y, kick.z).add(dirL, MY_BOLT), 2.6, true, MY_DAMAGE * 1.4, heavy = true))
            bolts.add(Bolt(right, V3(kick.x, kick.y, kick.z).add(dirR, MY_BOLT), 2.6, true, MY_DAMAGE * 1.4, heavy = true))
            shotFrom.set(left); shotFrom2.set(right); shotTwin = true; shotHeavy = true
            toLocal(left, shotLocal); toLocal(right, shotLocal2); dirLocal(dirL, shotDirLocal); dirLocal(dirR, shotDirLocal2)
        } else {
            // Left and right guns in turn, just ahead of the nose
            val side = if (leftGun) -1.0 else 1.0
            leftGun = !leftGun
            val gun = V3(g.pos.x, g.pos.y, g.pos.z).add(f.right, side * 1.1).add(f.up, 0.2).add(f.fwd, nose() + 0.4)
            val dir = aimFrom(gun)
            bolts.add(Bolt(gun, V3(g.vel.x, g.vel.y, g.vel.z).add(dir, MY_BOLT), if (battleship != null) 6.0 else 1.15, true, MY_DAMAGE))
            shotFrom.set(gun); shotTwin = false; shotHeavy = false
            toLocal(gun, shotLocal); dirLocal(dir, shotDirLocal)
        }
        shotAge = 0.0
        fireT = 1.0 / FIRE_RATE
        g.combatShake(if (g.aboardCorvette) 0.22 else 0.1)
        g.combatEvent("laser")
    }

    /** A point on your battleship: model +x is port, +y up, +z toward the bow (metres). */
    private fun hullPoint(x: Double, y: Double, z: Double) =
        V3(g.pos.x, g.pos.y, g.pos.z).add(g.frame.right, -x).add(g.frame.up, y).add(g.frame.fwd, z)

    // ---- Bolts, hits and explosions ----

    private fun stepBolts(dt: Double) {
        val it = bolts.iterator()
        while (it.hasNext() && !wipeBolts) {
            val b = it.next()
            b.last.set(b.pos)
            b.pos.add(b.vel, dt)
            b.life -= dt
            if (b.life <= 0) { it.remove(); continue }
            if (b.mine) {
                val hit = pirates.firstOrNull { it.alive && segHits(b.last, b.pos, it.pos, PIRATE_R) }
                if (hit != null) { it.remove(); damagePirate(hit, b.damage, b.pos); continue }
                // Rocks in an asteroid field: sparks
                val rk = g.asteroids.near.firstOrNull { segHits(b.last, b.pos, it.pos, it.r * 0.95) }
                if (rk != null) { it.remove(); blasts.add(Blast(V3(b.pos.x, b.pos.y, b.pos.z), 0.4, 2)); continue }
                val bs = battleship
                if (bs != null && bs.dying < 0) {
                    val w = bs.weak.firstOrNull { it.alive && segHits(b.last, b.pos, it.pos, if (it.reactor) REACTOR_R else TURRET_R) }
                    if (w != null) { it.remove(); damageWeak(bs, w, b.damage, b.pos); continue }
                    // Anywhere else on the hull: sparks, no harm done
                    if (insideHull(bs, b.pos, 0.0)) { it.remove(); blasts.add(Blast(V3(b.pos.x, b.pos.y, b.pos.z), 0.35, 2)); continue }
                }
            } else if (g.mode == Game.Mode.FLY && segHits(b.last, b.pos, g.pos, if (b.big) MY_R * 2.5 else MY_R)) {
                it.remove(); damageMe(b.damage)
            }
        }
        if (wipeBolts) { bolts.clear(); wipeBolts = false }
    }

    private fun damagePirate(p: Pirate, dmg: Double, at: V3) {
        if (dmg > 0) {
            if (p.shield > 0) { p.shield -= dmg; p.shieldHit = 1f; blasts.add(Blast(V3(at.x, at.y, at.z), 0.3, 1)); g.combatEvent("shieldhit") }
            else { p.hull -= dmg; blasts.add(Blast(V3(at.x, at.y, at.z), 0.3, 2)); blasts.add(Blast(V3(at.x, at.y, at.z), 0.2)); g.combatEvent("hit") }
        }
        if (!p.alive) {
            pirates.remove(p)
            if (lock === p) lock = null
            blasts.add(Blast(V3(p.pos.x, p.pos.y, p.pos.z), 1.0))
            g.combatEvent("boom")
            g.combatShake(max(0.15, 0.6 - p.pos.dist(g.pos) / 2500))
            g.pirateDown(rng)
            addHeat(HEAT_PER_KILL)
        }
    }

    // ---- The battleship ----

    private fun spawnBattleship(tracked: Boolean) {
        val f = g.frame
        // Out ahead of you and off to one side, broadside on
        val side = if (rng.d() < 0.5) -1.0 else 1.0
        val at = V3(g.pos.x, g.pos.y, g.pos.z).add(f.fwd, 19000.0).add(f.right, side * 9000.0).add(f.up, (rng.d() - 0.3) * 5000)
        // Keep it out of planets' way
        for (b in g.scene.bodies) {
            val d = at.dist(b.pos)
            if (d < b.R + b.spec.airHeight + 12000) at.add(V3(at.x - b.pos.x, at.y - b.pos.y, at.z - b.pos.z).norm(), b.R + b.spec.airHeight + 12000 - d)
        }
        val fr = Frame()
        fr.look(V3(g.pos.x - at.x, g.pos.y - at.y, g.pos.z - at.z).norm(), f.up)
        // (the one hunting you keeps its looks and name when it tracks you down again; a new one has its own)
        if (!tracked || bsLook == 0L) bsLook = rng.nextLong() or 1L
        val bs = Battleship(at, fr, bsLook)
        battleship = bs
        huntT = -1.0
        stepWeak(bs)
        blasts.add(Blast(V3(at.x, at.y, at.z), 22.0))
        g.combatSay(if (tracked) "The pirate battleship ${bs.name} tracked you here! Destroy its turrets, then its reactor" else "A PIRATE BATTLESHIP, ${bs.name}, has dropped out of hyperspace! Destroy its turrets, then its reactor")
        g.combatEvent("battleship")
    }

    /** Puts a battleship here as it is (for pictures and tests). */
    internal fun placeBattleship(bs: Battleship) { battleship = bs; stepWeak(bs) }

    private fun stepWeak(bs: Battleship) {
        for (w in bs.weak) { bs.world(w.local, w.pos); w.vel.set(bs.vel); w.hit = max(0f, w.hit - 0.03f) }
    }

    private fun stepBattleship(bs: Battleship, dt: Double, inSpace: Boolean) {
        bs.arrive = max(0f, bs.arrive - dt.toFloat() * 0.6f)
        if (bs.dying >= 0) {
            // Breaking up: blasts all along the hull, then one enormous one
            bs.dying += dt
            if (rng.d() < dt * 9) {
                val l = V3((rng.d() - 0.5) * BS_HALF_W * 1.6, (rng.d() - 0.5) * BS_HALF_H * 1.4, (rng.d() - 0.5) * BS_HALF_LEN * 1.8)
                blasts.add(Blast(bs.world(l, V3()), 5.0 + rng.d() * 7))
                if (rng.d() < 0.4) g.combatEvent("boom")
                g.combatShake(max(0.1, 0.5 - bs.pos.dist(g.pos) / 30000))
            }
            if (bs.dying > 4.5) {
                blasts.add(Blast(V3(bs.pos.x, bs.pos.y, bs.pos.z), 60.0))
                g.combatEvent("bigboom")
                g.combatShake(max(0.4, 1.6 - bs.pos.dist(g.pos) / 20000))
                battleship = null; bsLook = 0L
                bsCool = 240.0
            }
            return
        }
        // (it waits out in space while you're in a planet's air, then comes looking again)
        if (!inSpace) { battleship = null; bsCool = 60.0; if (stars >= BS_STARS) huntT = HUNT_DELAY; return }
        val to = V3(g.pos.x - bs.pos.x, g.pos.y - bs.pos.y, g.pos.z - bs.pos.z)
        val dist = to.len()
        // Hunting: too far off for too long and it jumps after you
        bs.farT = if (dist > BS_FAR) bs.farT + dt else 0.0
        if (bs.farT > 14.0) {
            val f = g.frame
            bs.pos.set(g.pos).add(f.fwd, 17000.0).add(f.right, 8000.0)
            bs.frame.look(V3(g.pos.x - bs.pos.x, g.pos.y - bs.pos.y, g.pos.z - bs.pos.z).norm(), f.up)
            bs.farT = 0.0; bs.arrive = 1f
            blasts.add(Blast(V3(bs.pos.x, bs.pos.y, bs.pos.z), 22.0))
            g.combatSay("The battleship jumped after you!")
            g.combatEvent("battleship")
            stepWeak(bs)
            return
        }
        // Turn slowly broadside-on toward you and close to its fighting range
        val want = to.norm()
        val ang = acos(bs.frame.fwd.dot(want).coerceIn(-1.0, 1.0))
        val k = min(1.0, BS_TURN * dt / max(ang, 1e-6))
        val nf = V3(bs.frame.fwd.x + (want.x - bs.frame.fwd.x) * k, bs.frame.fwd.y + (want.y - bs.frame.fwd.y) * k, bs.frame.fwd.z + (want.z - bs.frame.fwd.z) * k).norm()
        bs.frame.look(nf, bs.frame.up)
        val targetSpeed = if (dist > BS_RANGE) BS_SPEED else 0.0
        bs.speed += (targetSpeed - bs.speed) * min(1.0, dt * 0.25)
        bs.vel.set(bs.frame.fwd).scale(bs.speed)
        bs.pos.add(bs.vel, dt)
        pushOffHull(bs)
        stepWeak(bs)
        // Its turrets fire heavy bolts at you when in reach
        if (g.mode == Game.Mode.FLY) for (w in bs.weak) {
            if (w.reactor || !w.alive) continue
            w.fireT -= dt
            w.shotAge += dt
            val d = w.pos.dist(g.pos)
            if (w.fireT <= 0 && d < TURRET_REACH) {
                val aim = leadPoint(w.pos, w.vel, g.pos, g.vel, TURRET_BOLT) ?: g.pos
                val err = 0.03
                val dir = V3(aim.x - w.pos.x + (rng.d() - 0.5) * d * err, aim.y - w.pos.y + (rng.d() - 0.5) * d * err, aim.z - w.pos.z + (rng.d() - 0.5) * d * err).norm()
                bolts.add(Bolt(V3(w.pos.x, w.pos.y, w.pos.z).add(dir, 120.0), V3(w.vel.x, w.vel.y, w.vel.z).add(dir, TURRET_BOLT), d / TURRET_BOLT + 1.0, false, TURRET_DAMAGE, true))
                w.shotAge = 0.0; w.shotDir.set(dir)
                g.combatEvent("enemylaser")
                w.fireT = 1.6 + rng.d() * 2.2
            }
        }
        // Fighters from its hangar
        bs.launchT -= dt
        if (bs.launchT <= 0 && pirates.size < 4 && dist < 30000) {
            bs.launchT = BS_LAUNCH
            for (k2 in 0 until 2) {
                val from = bs.world(V3((k2 - 0.5) * 250.0, -BS_HALF_H * 1.05, BS_HALF_LEN * 0.56), V3())
                val fr = Frame(); fr.look(V3(g.pos.x - from.x, g.pos.y - from.y, g.pos.z - from.z).norm(), bs.frame.up)
                // (in the battleship's own colours)
                pirates.add(Pirate(from, fr, 150.0, rng.int(PIRATE_DESIGNS), BS_FIGHTER_PAINT[bs.paint]).also {
                    it.fireT = 1.4 + rng.d()
                    seat(it, pirates.size)
                })
            }
            lostT = 0.0
            g.combatSay("The battleship launched fighters")
        }
        // Don't fly into it
        if (g.mode == Game.Mode.FLY && insideHull(bs, g.pos, 25.0)) pushOut(bs)
    }

    /** Is [p] inside the battleship's hull (a box round it), grown by [pad] metres? */
    private fun insideHull(bs: Battleship, p: V3, pad: Double): Boolean = hullGap(bs, p, pad) != null

    /**
     * Whether [p] is inside the battleship's hull (its shape: the top and bottom over a grid read off its model), with
     * [pad] metres to spare: how far to move it along the battleship's "up" to get out (+ up, - down), or null if it's out.
     */
    private fun hullGap(bs: Battleship, p: V3, pad: Double): Double? {
        val dx = p.x - bs.pos.x; val dy = p.y - bs.pos.y; val dz = p.z - bs.pos.z
        val f = bs.frame
        val lx = -(dx * f.right.x + dy * f.right.y + dz * f.right.z)   // (the model's +x is the ship's left)
        val ly = dx * f.up.x + dy * f.up.y + dz * f.up.z
        val lz = dx * f.fwd.x + dy * f.fwd.y + dz * f.fwd.z
        if (kotlin.math.abs(lz) > BS_HALF_LEN || kotlin.math.abs(lx) > BS_HALF_W) return null
        val row = ((lz / 100.0 + 50.0) / 100.0 * 40).toInt().coerceIn(0, 39)
        val col = ((lx / 100.0 + 9.8) / 19.6 * 8).toInt().coerceIn(0, 7)
        val top = BS_TOP[row * 8 + col]
        if (top < -900f) return null
        val t = top * 100.0 + pad; val b = BS_BOTTOM[row * 8 + col] * 100.0 - pad
        if (ly > t || ly < b) return null
        return if (t - ly <= ly - b) t - ly else -(ly - b)
    }

    /** Puts you back outside the hull, the shortest way, with a scrape. */
    private fun pushOut(bs: Battleship) {
        val gap = hullGap(bs, g.pos, 26.0) ?: return
        g.pos.add(bs.frame.up, gap)
        g.combatEvent("scrape")
    }

    private fun damageWeak(bs: Battleship, w: WeakPoint, dmg: Double, at: V3 = w.pos) {
        if (w.reactor && !bs.exposed) {
            // Its shield turns the shot
            w.hit = 1f; blasts.add(Blast(V3(at.x, at.y, at.z), 0.5, 1)); g.combatEvent("shieldhit")
            return
        }
        w.hp -= dmg; w.hit = 1f
        blasts.add(Blast(V3(at.x, at.y, at.z), 0.4, 2))
        g.combatEvent("hit")
        if (w.alive) return
        if (lock === w) lock = null
        if (w.reactor) {
            bs.dying = 0.0
            blasts.add(Blast(V3(w.pos.x, w.pos.y, w.pos.z), 6.0))
            g.combatEvent("bigboom")
            heat = 0.0; huntT = -1.0
            pirates.clear()
            g.battleshipDown()
        } else {
            blasts.add(Blast(V3(w.pos.x, w.pos.y, w.pos.z), 2.2))
            g.combatEvent("boom")
            g.turretDown(bs.turretsLeft, bs.exposed)
            addHeat(HEAT_PER_TURRET)
        }
    }

    /** A rock you flew into: the shield takes it, then the hull, the same as a pirate's shot. */
    fun strike(dmg: Double, at: V3) {
        blasts.add(Blast(V3(at.x, at.y, at.z), 0.45, if (shield > 0) 1 else 2))
        damageMe(dmg)
    }

    private fun damageMe(dmg: Double) {
        sinceHit = 0.0
        if (shield > 0) { shield = max(0.0, shield - dmg); shieldHit = 1f; g.combatEvent("shieldhit"); g.combatShake(0.25 + dmg * 0.02) }
        else { hull -= dmg; hurt = 1f; g.combatEvent("hurt"); g.combatShake(0.55 + dmg * 0.03) }
        if (hull <= 0) {
            blasts.add(Blast(V3(g.pos.x, g.pos.y, g.pos.z), 1.3))
            // (the bolts still in flight go once the loop over them is done: clearing them here, mid-loop, would crash)
            pirates.clear(); lock = null; wipeBolts = true
            battleship = null; bsLook = 0L; heat = 0.0; huntT = -1.0; bsCool = 120.0
            g.combatEvent("boom")
            g.destroyed()
            shield = SHIELD; hull = HULL
        }
    }

    /** Only the explosions move on (the slow motion while you die). */
    internal fun stepBlastsOnly(dt: Double) = stepBlasts(dt)

    private fun stepBlasts(dt: Double) {
        val it = blasts.iterator()
        while (it.hasNext()) { val b = it.next(); b.t += dt; if (b.t > blastLife(b)) it.remove() }
    }

    companion object {
        /** How long a blast lasts (seconds): an explosion's smoke lingers longer the bigger it is; a hit's sparks are quick. */
        fun blastLife(b: Blast) = if (b.kind == 0) 1.6 + 1.4 * kotlin.math.sqrt(b.size) else 0.45
        const val SHIELD = 100.0
        const val HULL = 100.0
        const val SHIELD_REFILL = 9.0
        const val PIRATE_SHIELD = 240.0
        const val PIRATE_HULL = 320.0
        const val MY_BOLT = 1700.0
        const val PIRATE_BOLT = 780.0
        const val MY_DAMAGE = 8.0
        const val PIRATE_DAMAGE = 5.5
        const val FIRE_RATE = 7.0
        const val MY_R = 6.5
        const val PIRATE_R = 6.5
        /** Pirates' turn rate (radians a second). Slow ships, a steady aim. */
        const val TURN = 1.15
        /** Pirates within this jam the pulse drive; beyond this you've lost them (after a while). */
        const val JAM = 5000.0
        const val LOSE = 7000.0
        /** How far off the lead ring your sight can be and still have shots go true (radians). */
        const val ASSIST = 0.05
        /** Aiming this close (radians) to a locked target's lead point, your shots go straight to it. */
        const val AIM_ASSIST = 0.12
        /** The closest two pirates ever come to each other (metres, middle to middle). */
        const val PIRATE_GAP = 230.0
        /** How far off the nose (radians) your guns swing, and a missile can leave the launcher. */
        const val FIRE_ARC = 0.7
        const val MISSILE_ARC = 1.05
        /** How far forward of its middle each ship's nose is (metres), by design: Kestrel, Longreach, Bulwark, Wren,
         * Seraph, Comet (their models' lengths). */
        val NOSE = doubleArrayOf(4.5, 7.0, 5.0, 4.8, 6.0, 7.0)
        /**
         * Pirate ships (ShipModel.PIRATES), and the paints they come in: the colour a ship comes out on average (linear
         * rgb; its light and shade kept) and how far it's repainted (none first: as the model's painted).
         */
        const val PIRATE_DESIGNS = 5
        val PIRATE_PAINTS = arrayOf(floatArrayOf(0f, 0f, 0f, 0f), floatArrayOf(0.25f, 0.02f, 0.015f, 0.8f), floatArrayOf(0.03f, 0.03f, 0.035f, 0.85f),
            floatArrayOf(0.32f, 0.2f, 0.02f, 0.75f), floatArrayOf(0.07f, 0.18f, 0.03f, 0.75f), floatArrayOf(0.11f, 0.03f, 0.19f, 0.75f))
        /** Battleships' paints (as above; the first as built: red), their fighters' paints to match, and their names (two words). */
        val BS_PAINTS = arrayOf(floatArrayOf(0f, 0f, 0f, 0f), floatArrayOf(0.045f, 0.045f, 0.05f, 0.88f), floatArrayOf(0.2f, 0.075f, 0.022f, 0.85f),
            floatArrayOf(0.06f, 0.1f, 0.19f, 0.85f), floatArrayOf(0.28f, 0.26f, 0.22f, 0.85f), floatArrayOf(0.07f, 0.13f, 0.035f, 0.85f))
        val BS_FIGHTER_PAINT = intArrayOf(1, 2, 3, 0, 0, 4)
        val BS_NAME_A = arrayOf("Iron", "Crimson", "Black", "Grim", "Savage", "Dread", "Rust", "Bitter", "Hollow", "Scarlet", "Howling", "Burning")
        val BS_NAME_B = arrayOf("Maw", "Fang", "Tide", "Reaver", "Wake", "Judgement", "Talon", "Hunger", "Storm", "Verdict", "Widow", "Furnace")
        /** Missiles: seconds between them, top speed, turn rate, damage (enough to finish most pirates' hulls). */
        const val MISSILE_COOLDOWN = 9.0
        const val MISSILE_SPEED = 1100.0
        /** A missile's smoke trail: how many points it keeps (one every 0.03 s), and how long it lingers once the missile's gone. */
        const val TRAIL_POINTS = 40
        const val SMOKE_LIFE = 2.6
        const val MISSILE_TURN = 2.6
        const val MISSILE_DAMAGE = 55.0

        /** Pirates: the first lot comes sooner, then every [SPAWN_GAP]..2x seconds (less when you're wanted). */
        const val FIRST_SPAWN = 50.0
        const val SPAWN_GAP = 75.0
        /** The wanted level: up to five stars. A pirate kill is one star, a turret less. Stars stay in space. */
        const val MAX_STARS = 5
        const val HEAT_PER_KILL = 1.0
        const val HEAT_PER_TURRET = 0.35
        /** A star cools off this many seconds while you're landed or docked. It does not cool off in space. */
        const val HEAT_FADE_DOCKED = 180.0
        /** Wanted this much and a battleship hunts you; a tracking one turns up this long after you arrive somewhere new. */
        const val BS_STARS = 3
        const val HUNT_DELAY = 25.0
        /** The battleship: half its size (metres; it's 10 km long, as big as a small world), speed, turn rate, the range it fights from, how far off it starts hunting. */
        const val BS_HALF_LEN = 5000.0
        const val BS_HALF_W = 1000.0
        const val BS_HALF_H = 675.0
        const val BS_SCALE = 100f
        const val BS_SPEED = 220.0
        const val BS_TURN = 0.04
        const val BS_RANGE = 6500.0
        const val BS_FAR = 45000.0
        const val BS_JAM = 13000.0
        const val BS_LAUNCH = 32.0
        /** Its turrets (on its deck and sides, in its own frame, metres) and how many must go to drop the reactor's shield. */
        const val TURRETS = 8
        const val TURRETS_TO_EXPOSE = 4
        val TURRET_SPOTS = arrayOf(
            // (where each turret's head turns: 180 m out from the hull's deck or flank, where the turret model's foot
            // stands on it; read off the battleship model, on flat parts of it)
            doubleArrayOf(368.0, 482.0, 3375.0), doubleArrayOf(-368.0, 482.0, 3375.0),
            doubleArrayOf(440.0, 482.0, 2625.0), doubleArrayOf(-440.0, 482.0, 2625.0),
            doubleArrayOf(368.0, 590.0, -125.0), doubleArrayOf(-368.0, 590.0, -125.0),
            doubleArrayOf(902.0, 0.0, 750.0), doubleArrayOf(-902.0, 0.0, 750.0))
        /** Which way each turret stands out from the hull (in the ship's frame: up from the deck, out from the flanks). */
        val TURRET_MOUNTS = arrayOf(
            doubleArrayOf(0.0, 1.0, 0.0), doubleArrayOf(0.0, 1.0, 0.0), doubleArrayOf(0.0, 1.0, 0.0), doubleArrayOf(0.0, 1.0, 0.0),
            doubleArrayOf(0.0, 1.0, 0.0), doubleArrayOf(0.0, 1.0, 0.0), doubleArrayOf(1.0, 0.0, 0.0), doubleArrayOf(-1.0, 0.0, 0.0))
        /** The battleship hull's top and bottom (hundreds of metres) over a grid: 40 rows stern to bow, 8 columns across (-980 m..980 m); -999 / 999 where there's no hull. Read off its model. */
        val BS_TOP = floatArrayOf(
            3.72f, 3.72f, -999.00f, -999.00f, -999.00f, -999.00f, 3.72f, 3.72f,
            3.72f, 3.72f, 3.00f, 3.00f, 3.00f, 3.00f, 3.72f, 3.72f,
            3.72f, 3.72f, 3.00f, 3.00f, 3.00f, 3.00f, 3.72f, 3.72f,
            3.72f, 3.91f, 3.00f, 3.00f, 3.00f, 3.00f, 3.91f, 3.72f,
            4.03f, 4.01f, 3.00f, 3.00f, 3.00f, 3.00f, 4.01f, 4.03f,
            4.14f, 4.13f, 2.65f, 2.65f, 2.65f, 2.65f, 4.13f, 4.14f,
            4.14f, 4.14f, 2.65f, 2.65f, 2.65f, 2.65f, 4.14f, 4.14f,
            3.72f, 3.72f, 2.65f, 2.65f, 2.65f, 2.65f, 3.72f, 3.72f,
            3.72f, 3.72f, 2.66f, 2.66f, 2.66f, 2.66f, 3.72f, 3.72f,
            -999.00f, -999.00f, 3.52f, 3.52f, 3.52f, 3.52f, -999.00f, -999.00f,
            -999.00f, 3.23f, 3.63f, 5.94f, 5.94f, 3.63f, 3.23f, -999.00f,
            -999.00f, 3.23f, 5.85f, 6.18f, 6.18f, 5.85f, 3.23f, -999.00f,
            1.46f, 3.23f, 6.11f, 6.41f, 6.41f, 6.11f, 3.23f, 1.46f,
            1.46f, 3.23f, 5.91f, 6.56f, 6.56f, 5.91f, 3.23f, 1.46f,
            1.46f, 3.23f, 5.95f, 5.95f, 5.95f, 5.95f, 3.23f, 1.46f,
            1.74f, 3.23f, 5.95f, 5.95f, 5.95f, 5.95f, 3.23f, 1.74f,
            1.74f, 3.23f, 4.23f, 5.95f, 5.95f, 4.23f, 3.23f, 1.74f,
            1.46f, 3.23f, 3.63f, 5.95f, 5.95f, 3.63f, 3.23f, 1.46f,
            1.46f, 4.10f, 4.10f, 5.15f, 5.15f, 4.10f, 4.10f, 1.46f,
            -999.00f, 4.10f, 4.10f, 4.54f, 4.54f, 4.10f, 4.10f, -999.00f,
            -999.00f, 4.10f, 4.10f, 4.60f, 4.60f, 4.10f, 4.10f, -999.00f,
            -999.00f, 3.23f, 3.63f, 3.63f, 3.63f, 3.63f, 3.23f, -999.00f,
            -999.00f, 1.55f, 3.63f, 3.63f, 3.63f, 3.63f, 1.55f, -999.00f,
            -999.00f, 1.55f, 3.63f, 3.63f, 3.63f, 3.63f, 1.55f, -999.00f,
            -999.00f, 1.55f, 3.63f, 3.63f, 3.63f, 3.63f, 1.55f, -999.00f,
            -999.00f, 1.55f, 3.63f, 3.63f, 3.63f, 3.63f, 1.55f, -999.00f,
            -999.00f, 1.55f, 3.63f, 3.63f, 3.63f, 3.63f, 1.55f, -999.00f,
            -999.00f, 3.02f, 3.63f, 3.63f, 3.63f, 3.63f, 3.02f, -999.00f,
            -999.00f, 3.02f, 3.63f, 3.63f, 3.63f, 3.63f, 3.02f, -999.00f,
            -999.00f, 3.02f, 3.63f, 3.63f, 3.63f, 3.63f, 3.02f, -999.00f,
            -999.00f, 3.02f, 3.63f, 3.63f, 3.63f, 3.63f, 3.02f, -999.00f,
            -999.00f, 3.02f, 3.63f, 3.63f, 3.63f, 3.63f, 3.02f, -999.00f,
            -999.00f, 3.02f, 3.02f, 3.63f, 3.63f, 3.02f, 3.02f, -999.00f,
            -999.00f, 3.02f, 3.02f, 3.02f, 3.02f, 3.02f, 3.02f, -999.00f,
            -999.00f, 3.02f, 3.02f, 3.02f, 3.02f, 3.02f, 3.02f, -999.00f,
            -999.00f, 3.02f, 3.20f, 3.20f, 3.20f, 3.20f, 3.02f, -999.00f,
            -999.00f, 3.02f, 3.02f, 3.02f, 3.02f, 3.02f, 3.02f, -999.00f,
            -999.00f, 3.02f, 3.02f, 2.89f, 2.89f, 3.02f, 3.02f, -999.00f,
            -999.00f, 1.66f, 1.66f, 0.80f, 0.80f, 1.66f, 1.66f, -999.00f,
            -999.00f, -0.43f, -0.43f, -1.29f, -1.29f, -0.43f, -0.43f, -999.00f)
        val BS_BOTTOM = floatArrayOf(
            -6.60f, -6.60f, 999.00f, 999.00f, 999.00f, 999.00f, -6.60f, -6.60f,
            -6.60f, -6.60f, -6.09f, -6.09f, -6.09f, -6.09f, -6.60f, -6.60f,
            -6.60f, -6.60f, -6.09f, -6.09f, -6.09f, -6.09f, -6.60f, -6.60f,
            -6.60f, -6.60f, -6.09f, -6.09f, -6.09f, -6.09f, -6.60f, -6.60f,
            -6.60f, -6.60f, -6.09f, -6.09f, -6.09f, -6.09f, -6.60f, -6.60f,
            -6.60f, -6.60f, -6.09f, -6.09f, -6.09f, -6.09f, -6.60f, -6.60f,
            -6.60f, -6.60f, -6.09f, -6.09f, -6.09f, -6.09f, -6.60f, -6.60f,
            -6.60f, -6.60f, -6.09f, -6.09f, -6.09f, -6.09f, -6.60f, -6.60f,
            -6.60f, -6.60f, -3.44f, -3.44f, -3.44f, -3.44f, -6.60f, -6.60f,
            999.00f, 999.00f, -3.44f, -3.44f, -3.44f, -3.44f, 999.00f, 999.00f,
            999.00f, -6.14f, -6.14f, -6.14f, -6.14f, -6.14f, -6.14f, 999.00f,
            999.00f, -6.14f, -6.14f, -6.14f, -6.14f, -6.14f, -6.14f, 999.00f,
            -5.22f, -6.14f, -6.14f, -6.14f, -6.14f, -6.14f, -6.14f, -5.22f,
            -5.22f, -6.14f, -6.14f, -6.14f, -6.14f, -6.14f, -6.14f, -5.22f,
            -5.22f, -6.14f, -6.14f, -6.14f, -6.14f, -6.14f, -6.14f, -5.22f,
            -5.22f, -6.14f, -6.14f, -6.14f, -6.14f, -6.14f, -6.14f, -5.22f,
            -5.22f, -6.14f, -6.14f, -6.14f, -6.14f, -6.14f, -6.14f, -5.22f,
            -5.22f, -6.14f, -6.14f, -6.14f, -6.14f, -6.14f, -6.14f, -5.22f,
            -5.22f, -6.14f, -6.14f, -6.14f, -6.14f, -6.14f, -6.14f, -5.22f,
            999.00f, -6.14f, -6.14f, -6.14f, -6.14f, -6.14f, -6.14f, 999.00f,
            999.00f, -6.14f, -6.14f, -6.14f, -6.14f, -6.14f, -6.14f, 999.00f,
            999.00f, -6.14f, -6.14f, -6.14f, -6.14f, -6.14f, -6.14f, 999.00f,
            999.00f, -5.90f, -5.90f, -5.90f, -5.90f, -5.90f, -5.90f, 999.00f,
            999.00f, -5.90f, -5.90f, -5.90f, -5.90f, -5.90f, -5.90f, 999.00f,
            999.00f, -5.90f, -5.90f, -5.90f, -5.90f, -5.90f, -5.90f, 999.00f,
            999.00f, -5.90f, -5.90f, -5.90f, -5.90f, -5.90f, -5.90f, 999.00f,
            999.00f, -5.90f, -5.90f, -5.90f, -5.90f, -5.90f, -5.90f, 999.00f,
            999.00f, -5.90f, -5.90f, -5.90f, -5.90f, -5.90f, -5.90f, 999.00f,
            999.00f, -5.90f, -5.90f, -5.90f, -5.90f, -5.90f, -5.90f, 999.00f,
            999.00f, -5.90f, -5.90f, -5.90f, -5.90f, -5.90f, -5.90f, 999.00f,
            999.00f, -5.90f, -5.90f, -5.90f, -5.90f, -5.90f, -5.90f, 999.00f,
            999.00f, -5.90f, -5.90f, -5.90f, -5.90f, -5.90f, -5.90f, 999.00f,
            999.00f, -5.90f, -5.90f, -5.90f, -5.90f, -5.90f, -5.90f, 999.00f,
            999.00f, -1.38f, -1.38f, -1.38f, -1.38f, -1.38f, -1.38f, 999.00f,
            999.00f, -1.38f, -1.38f, -1.38f, -1.38f, -1.38f, -1.38f, 999.00f,
            999.00f, -1.38f, -1.38f, -1.38f, -1.38f, -1.38f, -1.38f, 999.00f,
            999.00f, -1.84f, -1.84f, -1.84f, -1.84f, -1.84f, -1.84f, 999.00f,
            999.00f, -2.18f, -2.18f, -2.18f, -2.18f, -2.18f, -2.18f, 999.00f,
            999.00f, -2.18f, -2.18f, -2.18f, -2.18f, -2.18f, -2.18f, 999.00f,
            999.00f, -2.18f, -2.18f, -2.18f, -2.18f, -2.18f, -2.18f, 999.00f)
        const val TURRET_HP = 90.0
        const val REACTOR_HP = 420.0
        const val TURRET_R = 150.0
        const val REACTOR_R = 275.0
        const val TURRET_REACH = 9000.0
        const val TURRET_BOLT = 1500.0
        const val TURRET_DAMAGE = 11.0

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
