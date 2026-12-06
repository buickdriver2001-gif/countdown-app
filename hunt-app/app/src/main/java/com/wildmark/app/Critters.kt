package com.wildmark.app

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The small creatures of the land: not bosses, just the life of each area. Grazers wander in herds and run when
 * you go for them; the little predators come at you in packs and nip. A few cuts put one down; carve its body for
 * its materials.
 */
class CritterKind(
    val id: Int, val name: String,
    /** Health; how big (its body's radius and height); how fast it walks and runs. */
    val hp: Float, val radius: Float, val height: Float, val walk: Float, val run: Float,
    /** Comes at the hunter (true) or runs away (false). */
    val predator: Boolean,
    /** The areas it lives in; how many go about together. */
    val areas: IntArray, val groupMin: Int, val groupMax: Int,
    /** How many times its body can be carved, and what each carve can give (item, weight). */
    val carves: Int, val drops: List<Pair<String, Int>>,
    /** How hard its bite or kick lands. */
    val bite: Float,
)

/** One small creature in the land. */
class Critter(val kind: CritterKind, var x: Float, var z: Float, val group: Int) {
    var yaw = 0f
    var hp = kind.hp
    var state = WANDER
    /** Time in the current state; where it's wandering to; when it next picks somewhere to go. */
    var t = 0f
    var tx = x; var tz = z; var wanderT = 0f
    /** Its legs' swing (grows with distance walked), and how much it's moving (0 still .. 1 running). */
    var walkPhase = 0f; var moving = 0f
    var attackCd = 1f
    var hurtFlash = 0f
    var carvesLeft = 0
    /** Seconds since it died (its body fades away a while after it's been carved, or after a minute). */
    var deadT = 0f
    /** The bite or kick has landed in this attack. */
    var struck = false
    companion object { const val WANDER = 0; const val FLEE = 1; const val CHASE = 2; const val ATTACK = 3; const val HURT = 4; const val DEAD = 5 }
}

object Critters {
    const val MOSSBACK = 0; const val SNAPJAW = 1; const val RIMEHOPPER = 2; const val CINDERLING = 3

    val KINDS = listOf(
        CritterKind(MOSSBACK, "Mossback", 260f, 1.05f, 1.7f, 1.1f, 4.2f, false,
            intArrayOf(Atlas.MEADOW, Atlas.HIGHLANDS, Atlas.MARSH), 3, 4, 2,
            listOf("Raw Meat" to 6, "Mossback Hide" to 5, "Mossback Horn" to 1), 0f),
        CritterKind(SNAPJAW, "Snapjaw", 150f, 0.55f, 1.3f, 1.4f, 6.4f, true,
            intArrayOf(Atlas.FOREST, Atlas.MARSH, Atlas.MEADOW), 2, 3, 1,
            listOf("Snapjaw Scale" to 6, "Snapjaw Tail" to 4, "Snapjaw Fang" to 2), 7f),
        CritterKind(RIMEHOPPER, "Rimehopper", 180f, 0.6f, 1.0f, 1.2f, 5.6f, false,
            intArrayOf(Atlas.FROST), 3, 4, 1,
            listOf("Rimehopper Fur" to 6, "Rimehopper Fat" to 4), 0f),
        CritterKind(CINDERLING, "Cinderling", 170f, 0.5f, 0.8f, 1.3f, 5.8f, true,
            intArrayOf(Atlas.PEAK, Atlas.HIGHLANDS), 2, 3, 1,
            listOf("Cinder Scale" to 6, "Cinder Gland" to 2), 8f),
    )

    fun kind(id: Int): CritterKind = KINDS[id.coerceIn(0, KINDS.size - 1)]
}

/**
 * The small creatures' part of the hunt: where they are, what they do, and what happens to them. Kept apart from the
 * big monsters' code; [Hunt] calls in.
 */
class CritterLife(private val g: Hunt) {
    val list = ArrayList<Critter>()
    private var nextGroup = 0
    /** Seconds until each area may have a new group come in (after one's been killed off). */
    private val refill = FloatArray(Atlas.COUNT)

    /** A fresh land: groups in their areas (none in the courtyard, where the camp is). */
    fun start() {
        list.clear()
        for (a in 0 until Atlas.COUNT) refill[a] = 0f
        for (a in 0 until Atlas.COUNT) {
            if (a == Atlas.COURTYARD) continue
            val here = Critters.KINDS.filter { a in it.areas }
            if (here.isEmpty()) continue
            // One or two groups an area
            val n = if (g.rnd.nextFloat() < 0.6f) 1 else 2
            for (k in 0 until n) spawnGroup(here[g.rnd.nextInt(here.size)], a)
        }
    }

    private fun spawnGroup(kind: CritterKind, area: Int) {
        val c = Atlas.spotIn(area, g.rnd, 6f, floatArrayOf(Land.CAMP[0], Land.CAMP[1], 30f))
        val n = kind.groupMin + g.rnd.nextInt(kind.groupMax - kind.groupMin + 1)
        val grp = nextGroup++
        for (i in 0 until n) {
            val a = g.rnd.nextFloat() * 6.283f; val r = 1.5f + g.rnd.nextFloat() * 4f
            val cr = Critter(kind, c[0] + sin(a) * r, c[1] + cos(a) * r, grp)
            cr.yaw = g.rnd.nextFloat() * 6.283f; cr.wanderT = g.rnd.nextFloat() * 4f
            cr.tx = cr.x; cr.tz = cr.z
            keepIn(cr)
            list.add(cr)
        }
    }

    private val keep = FloatArray(2)
    private fun keepIn(c: Critter) {
        keep[0] = c.x; keep[1] = c.z
        if (Atlas.keepIn(keep, c.kind.radius + 0.3f, true)) { c.x = keep[0]; c.z = keep[1] }
    }

    fun update(dt: Float) {
        val h = g.hunter
        val it = list.iterator()
        while (it.hasNext()) {
            val c = it.next()
            if (c.state == Critter.DEAD) {
                c.deadT += dt
                // Its body fades a while after it's carved, or after a couple of minutes either way
                if ((c.carvesLeft <= 0 && c.deadT > 8f) || c.deadT > 120f) it.remove()
                continue
            }
            val d = Atlas.dist(c.x, c.z, h.x, h.z)
            if (d > 160f) continue // (out of the way: nothing to work out)
            c.t += dt
            c.hurtFlash = max(0f, c.hurtFlash - dt * 4f)
            c.attackCd -= dt
            val k = c.kind
            val inCamp = Atlas.dist(h.x, h.z, Land.CAMP[0], Land.CAMP[1]) < 14f
            val canReach = h.state != HState.FAINT && !inCamp && g.mode == Hunt.MODE_HUNT
            when (c.state) {
                Critter.WANDER -> {
                    if (k.predator && canReach && d < 16f) { c.state = Critter.CHASE; c.t = 0f }
                    else if (!k.predator && canReach && d < 5f && h.drawn) { flee(c) }
                    else {
                        c.wanderT -= dt
                        if (c.wanderT <= 0f) {
                            // A few steps somewhere near the group, or a pause to graze
                            c.wanderT = 3f + g.rnd.nextFloat() * 5f
                            if (g.rnd.nextFloat() < 0.6f) {
                                val a = g.rnd.nextFloat() * 6.283f; val r = 2f + g.rnd.nextFloat() * 6f
                                val mate = list.firstOrNull { it.group == c.group && it !== c && it.state != Critter.DEAD } ?: c
                                c.tx = (mate.x + c.x) / 2f + sin(a) * r; c.tz = (mate.z + c.z) / 2f + cos(a) * r
                            } else { c.tx = c.x; c.tz = c.z }
                        }
                        walkTo(c, c.tx, c.tz, k.walk, dt)
                    }
                }
                Critter.FLEE -> {
                    // Away from the hunter until far enough, then back to grazing
                    val ax = c.x - h.x; val az = c.z - h.z; val l = sqrt(ax * ax + az * az).coerceAtLeast(0.01f)
                    walkTo(c, c.x + ax / l * 6f, c.z + az / l * 6f, k.run, dt)
                    if (c.t > 7f && d > 22f) { c.state = Critter.WANDER; c.t = 0f; c.wanderT = 0f }
                }
                Critter.CHASE -> {
                    if (!canReach || d > 30f) { c.state = Critter.WANDER; c.t = 0f; c.wanderT = 0f }
                    else if (d < k.radius + 1.3f && c.attackCd <= 0f) { c.state = Critter.ATTACK; c.t = 0f; c.struck = false }
                    else {
                        // Circle in a little (a pack spreads round you rather than queueing)
                        val side = if (c.group % 2 == 0) 1f else -1f
                        val ox = (h.z - c.z) * 0.25f * side; val oz = -(h.x - c.x) * 0.25f * side
                        walkTo(c, h.x + (if (d > 5f) ox else 0f), h.z + (if (d > 5f) oz else 0f), if (d > 2.5f) k.run else k.walk, dt, stopAt = k.radius + 0.9f)
                    }
                }
                Critter.ATTACK -> {
                    // A crouch, then a lunge with a bite (or a kick) that lands once
                    val toH = atan2(h.x - c.x, h.z - c.z)
                    if (c.t < 0.35f) turnTo(c, toH, 6f, dt)
                    else if (c.t < 0.55f) {
                        c.x += sin(c.yaw) * 5f * dt; c.z += cos(c.yaw) * 5f * dt; c.moving = 1f
                        if (!c.struck && d < k.radius + 1.1f && abs(wrapAngle(toH - c.yaw)) < 1.1f) {
                            c.struck = true
                            g.hurtHunterBy(k.bite, c.x, c.z)
                        }
                    }
                    if (c.t > 0.95f) { c.state = Critter.CHASE; c.t = 0f; c.attackCd = 1.2f + g.rnd.nextFloat() * 1.3f }
                }
                Critter.HURT -> {
                    c.moving *= 0.8f
                    if (c.t > 0.35f) {
                        c.t = 0f
                        if (k.predator) c.state = Critter.CHASE else flee(c)
                    }
                }
            }
            // Nobody stands inside anybody: the hunter, each other, the big monsters (who simply shoulder them aside)
            for (o in list) {
                if (o === c || o.state == Critter.DEAD) continue
                val dx = c.x - o.x; val dz = c.z - o.z; val dd = dx * dx + dz * dz
                val mn = c.kind.radius + o.kind.radius
                if (dd < mn * mn && dd > 1e-4f) { val l = sqrt(dd); val e = (mn - l) * 0.5f; c.x += dx / l * e; c.z += dz / l * e }
            }
            for (b in g.beasts) {
                if (b.mon.state == WState.DEAD) continue
                val dx = c.x - b.mon.x; val dz = c.z - b.mon.z; val dd = dx * dx + dz * dz
                val mn = c.kind.radius + b.bulk
                if (dd < mn * mn && dd > 1e-4f) { val l = sqrt(dd); c.x = b.mon.x + dx / l * mn; c.z = b.mon.z + dz / l * mn }
            }
            for (o in Atlas.OBSTACLES) {
                val r = o[2] + c.kind.radius
                val dx = c.x - o[0]; val dz = c.z - o[1]
                if (abs(dx) > r || abs(dz) > r) continue
                val dd = dx * dx + dz * dz
                if (dd < r * r && dd > 1e-4f) { val l = sqrt(dd); c.x = o[0] + dx / l * r; c.z = o[1] + dz / l * r }
            }
            // The camp is for hunters only
            val cx = c.x - Land.CAMP[0]; val cz = c.z - Land.CAMP[1]; val cd = sqrt(cx * cx + cz * cz)
            if (cd < 13f && cd > 0.01f) { c.x = Land.CAMP[0] + cx / cd * 13f; c.z = Land.CAMP[1] + cz / cd * 13f }
            keepIn(c)
        }
        // A group wiped out: after a while another comes into that area (while you're elsewhere)
        for (a in 0 until Atlas.COUNT) {
            if (a == Atlas.COURTYARD) continue
            val alive = list.count { it.state != Critter.DEAD && Atlas.areaAt(it.x, it.z) == a }
            if (alive > 0) { refill[a] = 0f; continue }
            refill[a] += dt
            val here = Critters.KINDS.filter { a in it.areas }
            if (refill[a] > 150f && here.isNotEmpty() && g.hunterArea != a) { refill[a] = 0f; spawnGroup(here[g.rnd.nextInt(here.size)], a) }
        }
    }

    private fun flee(c: Critter) { c.state = Critter.FLEE; c.t = 0f }

    private fun turnTo(c: Critter, yaw: Float, rate: Float, dt: Float) {
        val dy = wrapAngle(yaw - c.yaw)
        c.yaw = wrapAngle(c.yaw + dy.coerceIn(-rate * dt, rate * dt))
    }

    private fun walkTo(c: Critter, x: Float, z: Float, speed: Float, dt: Float, stopAt: Float = 0.6f) {
        val dx = x - c.x; val dz = z - c.z
        val l = sqrt(dx * dx + dz * dz)
        if (l < stopAt) { c.moving += (0f - c.moving) * min(1f, dt * 5f); return }
        turnTo(c, atan2(dx, dz), 5f, dt)
        // Only goes the way it's facing (it turns first, as an animal does)
        val face = cos(wrapAngle(atan2(dx, dz) - c.yaw)).coerceAtLeast(0f)
        val v = speed * face
        c.x += sin(c.yaw) * v * dt; c.z += cos(c.yaw) * v * dt
        c.walkPhase += v * dt * 2.2f
        c.moving += (min(1f, v / c.kind.run * 1.4f) - c.moving) * min(1f, dt * 5f)
    }

    /** A cut lands on [c]: [dmg] off its health; at nothing it falls, ready to carve. */
    fun hit(c: Critter, dmg: Float) {
        if (c.state == Critter.DEAD) return
        c.hp -= dmg; c.hurtFlash = 1f
        g.nums.add(DmgNum(c.x, c.kind.height + 0.3f, c.z, dmg.toInt().coerceAtLeast(1), false))
        // The rest of its group takes notice: grazers bolt, predators close in
        for (o in list) if (o.group == c.group && o.state == Critter.WANDER) { if (o.kind.predator) { o.state = Critter.CHASE; o.t = 0f } else flee(o) }
        if (c.hp <= 0f) {
            c.state = Critter.DEAD; c.t = 0f; c.deadT = 0f; c.carvesLeft = c.kind.carves; c.moving = 0f
            g.critterSlain(c)
        } else { c.state = Critter.HURT; c.t = 0f }
    }

    /** The dead creature within carving reach of the hunter, or null. */
    fun carvable(): Critter? {
        val h = g.hunter
        var best: Critter? = null; var bd = 1e9f
        for (c in list) {
            if (c.state != Critter.DEAD || c.carvesLeft <= 0) continue
            val d = Atlas.dist(c.x, c.z, h.x, h.z) - c.kind.radius
            if (d < 1.9f && d < bd) { bd = d; best = c }
        }
        return best
    }
}
