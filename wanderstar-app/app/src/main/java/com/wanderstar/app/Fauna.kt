package com.wanderstar.app

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * One kind of animal on a world: its build ([plan]: four-legged grazer, two-legged runner, hopper or flyer), its
 * size and proportions, its colours, how fast it goes and how many keep together. Its body parts are built once
 * as meshes (body, head, a leg, tail, wing) and posed every frame.
 */
class Species(val index: Int, val name: String, val plan: Int, val size: Float, val colA: FloatArray, val colB: FloatArray,
              val speed: Double, val herd: Int, val bodyLen: Float, val bodyH: Float, val legLen: Float, val neck: Float,
              val headR: Float, val tailLen: Float, val horns: Boolean, val seed: Long) {
    val flyer get() = plan == Fauna.FLYER
    val legs get() = when (plan) { Fauna.QUAD -> 4; Fauna.FLYER -> 2; else -> 2 }
    /** The made animal it's drawn as (assets/models/creature_<model>.wsc; if that's missing, its own built shape). */
    var model = ""
    /** Its meshes on the graphics card (vertex array and index count per part; 0 until uploaded). */
    val vao = IntArray(Fauna.PARTS); val count = IntArray(Fauna.PARTS)
    var uploaded = false
    /** Wolves and dragons are the natural hunters in the current CC0 creature roster. */
    val predator get() = model == "wolf" || model == "dragon"
}

/** One animal: where it is (planet-relative), the way it's facing, how fast it's going, and what it's doing. */
class Creature(val species: Species, val pos: V3, val heading: V3) {
    var speed = 0.0
    var phase = 0.0
    var timer = 0.0
    var fleeing = 0.0
    /** Time spent actively pursuing nearby prey. */
    var hunting = 0.0
    /** Height above the ground (flyers). */
    var lift = 0.0
    var turn = 0.0
    /** Its moves: how far through walking (or hopping, flying) it is, in seconds of the move, and how much it's going
     *  (0 standing, 1 on the move: they blend across). */
    var animT = 0.0
    var move = 0.0
    /** Stood in the test lineup: the game does not walk it off. */
    var pinned = false
}

/**
 * The animals of a world near you: each world gets a few species of its own, which turn up in herds (always the same
 * ones in the same places when you come back), wander and graze, and bolt when you come close. Flyers wheel overhead.
 */
class Fauna(private val body: Body) {
    val species: List<Species>
    val near = ArrayList<Creature>()
    /** The test build's row of every animal model. */
    val gallery = ArrayList<Creature>()
    private val cells = HashMap<Long, ArrayList<Creature>>()

    init {
        species = speciesOf(body.spec)
    }

    /** Builds a species' body parts (in its own units: a body about a metre long, scaled by its size when drawn). */
    fun build(s: Species): Array<ShipModel.Builder> {
        val parts = Array(PARTS) { ShipModel.Builder() }
        val skin = ShipModel.Mat(s.colA, 0f, 0.65f, -1f)
        val belly = ShipModel.Mat(s.colB, 0f, 0.7f, -1f)
        val dark = ShipModel.Mat(floatArrayOf(0.03f, 0.025f, 0.02f), 0f, 0.3f, -1f)
        val n = Noise(s.seed)
        // Body: a rounded lump, paler underneath, with lumps and ridges from the species' own noise
        blob(parts[BODY], 0f, 0f, 0f, s.bodyH * 0.55f, s.bodyH * 0.5f, s.bodyLen * 0.5f, n, 0.12f) { p -> if (p[1] < -s.bodyH * 0.12f) belly else skin }
        // Head (with a snout, dark eyes and maybe horns)
        val hr = s.headR
        blob(parts[HEAD], 0f, 0f, hr * 0.3f, hr * 0.85f, hr * 0.8f, hr * 1.1f, n, 0.06f) { p -> if (p[1] < -hr * 0.3f) belly else skin }
        blob(parts[HEAD], 0f, -hr * 0.15f, hr * 1.25f, hr * 0.45f, hr * 0.4f, hr * 0.5f, n, 0.03f) { _ -> belly }
        for (sd in intArrayOf(1, -1)) blob(parts[HEAD], sd * hr * 0.55f, hr * 0.28f, hr * 0.8f, hr * 0.16f, hr * 0.16f, hr * 0.12f, null, 0f) { _ -> dark }
        if (s.horns) for (sd in intArrayOf(1, -1)) tube(parts[HEAD], sd * hr * 0.45f, hr * 0.6f, hr * 0.2f, sd * hr * 1.1f, hr * 1.5f, -hr * 0.3f, hr * 0.13f, 0.01f, belly)
        // A leg (hanging down -y from the hip), a foot at its end
        val lw = 0.07f + 0.05f * s.bodyH
        tube(parts[LEG], 0f, 0f, 0f, 0f, -s.legLen, 0f, lw * 1.3f, lw * 0.75f, skin)
        blob(parts[LEG], 0f, -s.legLen, lw * 0.6f, lw * 1.1f, lw * 0.6f, lw * 1.6f, null, 0f) { _ -> dark }
        // Tail (out the back, along -z)
        tube(parts[TAIL], 0f, 0f, 0f, 0f, s.tailLen * 0.25f, -s.tailLen, s.bodyH * 0.18f, 0.015f, skin)
        // Wing (flyers: out along +x from the shoulder, a broad membrane)
        if (s.flyer) {
            val w = parts[WING]
            val span = s.bodyLen * 1.6f
            w.grid(2, 6, false, false, { i, j, out ->
                val t = j / 5f
                out[0] = span * t; out[1] = 0.04f * sin(t * 3f); out[2] = if (i == 0) 0.25f - 0.15f * t else -0.35f + 0.25f * t * t
            }) { _, _ -> skin }
            w.grid(2, 6, false, true, { i, j, out ->
                val t = j / 5f
                out[0] = span * t; out[1] = 0.04f * sin(t * 3f) - 0.005f; out[2] = if (i == 0) 0.25f - 0.15f * t else -0.35f + 0.25f * t * t
            }) { _, _ -> belly }
        }
        return parts
    }

    private fun blob(b: ShipModel.Builder, cx: Float, cy: Float, cz: Float, rx: Float, ry: Float, rz: Float, n: Noise?, bump: Float, paint: (FloatArray) -> ShipModel.Mat) {
        val nu = 10; val nv = 16
        b.grid(nu + 1, nv, true, false, { i, j, out ->
            val th = PI.toFloat() * i / nu
            val ph = 2 * PI.toFloat() * j / nv
            val x = sin(th) * sin(ph); val y = cos(th); val z = sin(th) * cos(ph)
            val k = if (n != null) 1f + bump * n.fbm(x * 2f, y * 2f, z * 2f, 3f) else 1f
            out[0] = cx + x * rx * k; out[1] = cy + y * ry * k; out[2] = cz + z * rz * k
        }) { p, _ -> paint(p) }
    }

    private fun tube(b: ShipModel.Builder, x0: Float, y0: Float, z0: Float, x1: Float, y1: Float, z1: Float, r0: Float, r1: Float, m: ShipModel.Mat) {
        val dx = x1 - x0; val dy = y1 - y0; val dz = z1 - z0
        val l = sqrt(dx * dx + dy * dy + dz * dz)
        val ax = dx / l; val ay = dy / l; val az = dz / l
        var ux = -az; var uy = 0f; var uz = ax
        if (ux * ux + uz * uz < 1e-4f) { ux = 1f; uy = 0f; uz = 0f }
        val ul = sqrt(ux * ux + uy * uy + uz * uz); ux /= ul; uy /= ul; uz /= ul
        val vx = ay * uz - az * uy; val vy = az * ux - ax * uz; val vz = ax * uy - ay * ux
        b.grid(2, 10, true, false, { i, j, out ->
            val a = 2 * PI.toFloat() * j / 10
            val r = if (i == 0) r0 else r1
            val c = cos(a); val s = sin(a)
            val px = if (i == 0) x0 else x1; val py = if (i == 0) y0 else y1; val pz = if (i == 0) z0 else z1
            out[0] = px + (ux * c + vx * s) * r; out[1] = py + (uy * c + vy * s) * r; out[2] = pz + (uz * c + vz * s) * r
        }) { _, _ -> m }
    }

    /**
     * Brings herds in round [player] (planet-relative) and sends far ones away, then moves everyone: grazing,
     * wandering, fleeing from you if you're close on foot ([onFoot]) or low in the ship.
     */
    fun update(dt: Double, player: V3, onFoot: Boolean) {
        if (species.isEmpty() && gallery.isEmpty()) return
        val R = body.R
        val pl = player.len()
        // Only near the ground
        if (pl - R > 800) {
            cells.clear(); near.clear()
            if (gallery.isNotEmpty()) near.addAll(gallery)
            return
        }
        if (species.isEmpty()) { near.clear(); near.addAll(gallery); return }
        val ix0 = floor(player.x / CELL).toLong(); val iy0 = floor(player.y / CELL).toLong(); val iz0 = floor(player.z / CELL).toLong()
        val want = HashSet<Long>()
        for (i in -2..2) for (j in -2..2) for (k in -2..2) {
            val ix = ix0 + i; val iy = iy0 + j; val iz = iz0 + k
            val cx = (ix + 0.5) * CELL; val cy = (iy + 0.5) * CELL; val cz = (iz + 0.5) * CELL
            val cl = sqrt(cx * cx + cy * cy + cz * cz)
            if (abs(cl - R) > CELL * 0.9) continue
            val dx = cx - player.x; val dy = cy - player.y; val dz = cz - player.z
            if (dx * dx + dy * dy + dz * dz > RANGE * RANGE) continue
            val key = (ix and 0x1FFFFF) or ((iy and 0x1FFFFF) shl 21) or ((iz and 0x1FFFFF) shl 42)
            want.add(key)
            if (key !in cells) cells[key] = spawn(key, cx / cl, cy / cl, cz / cl)
        }
        cells.keys.retainAll(want)
        near.clear()
        for (l in cells.values) near.addAll(l)
        near.addAll(gallery)
        val w = body.world
        // Keep the ecosystem local: only animals already streamed around the player take part.
        val hunters = near.filter { it.species.predator && !it.pinned }
        for (c in near) {
            val s = c.species
            val up = V3(c.pos.x, c.pos.y, c.pos.z).norm()
            // Predators pursue nearby non-predators; nearby prey bolt in the opposite direction.
            var closest: Creature? = null
            var closestD2 = if (s.predator) 34.0 * 34.0 else 22.0 * 22.0
            if (s.predator) {
                for (other in near) {
                    if (other === c || other.pinned || other.species.predator) continue
                    val dx = other.pos.x - c.pos.x; val dy = other.pos.y - c.pos.y; val dz = other.pos.z - c.pos.z
                    val d2 = dx * dx + dy * dy + dz * dz
                    if (d2 < closestD2) { closestD2 = d2; closest = other }
                }
            } else {
                for (hunter in hunters) {
                    val dx = c.pos.x - hunter.pos.x; val dy = c.pos.y - hunter.pos.y; val dz = c.pos.z - hunter.pos.z
                    val d2 = dx * dx + dy * dy + dz * dz
                    if (d2 < closestD2) { closestD2 = d2; closest = hunter }
                }
            }
            if (closest != null) {
                val other = closest!!
                if (s.predator) {
                    c.hunting = 1.0
                    c.heading.set(other.pos.x - c.pos.x, other.pos.y - c.pos.y, other.pos.z - c.pos.z)
                    c.turn = 0.0
                } else {
                    c.fleeing = max(c.fleeing, 2.0)
                    c.heading.set(c.pos.x - other.pos.x, c.pos.y - other.pos.y, c.pos.z - other.pos.z)
                }
            }
            // You coming close: run
            val dpx = c.pos.x - player.x; val dpy = c.pos.y - player.y; val dpz = c.pos.z - player.z
            val dp = sqrt(dpx * dpx + dpy * dpy + dpz * dpz)
            if (!s.flyer && dp < (if (onFoot) 14.0 else 30.0) + s.size * 3) {
                c.fleeing = 3.0 + Rng(c.hashCode().toLong()).d() * 2
                c.heading.set(dpx, dpy, dpz)
            }
            c.timer -= dt
            c.hunting = max(0.0, c.hunting - dt)
            if (c.fleeing > 0) {
                c.fleeing -= dt
                c.speed += (s.speed * 1.8 - c.speed) * min(1.0, dt * 4)
            } else if (c.hunting > 0) {
                c.speed += (s.speed * 1.35 - c.speed) * min(1.0, dt * 3)
            } else if (s.flyer) {
                c.turn += (Rng((c.timer * 10).toLong() + c.hashCode()).d() - 0.5) * dt * 0.3
                c.speed = s.speed
                if (c.timer <= 0) c.timer = 4.0
            } else {
                if (c.timer <= 0) {
                    // Graze a while, or wander off a little way
                    val r = Rng(c.hashCode().toLong() * 31 + (c.phase * 100).toLong())
                    c.timer = 2.0 + r.d() * 5
                    c.turn = (r.d() - 0.5) * 1.2
                    c.speed = if (r.chance(0.45f)) 0.0 else s.speed * (0.25 + r.d() * 0.3)
                }
            }
            // Turn and walk along the ground
            val side = V3().cross(up, c.heading)
            c.heading.add(side, c.turn * dt * (if (s.flyer) 1.0 else 0.6))
            c.heading.add(up, -c.heading.dot(up)).norm()
            c.pos.add(c.heading, c.speed * dt)
            val dir = V3(c.pos.x, c.pos.y, c.pos.z).norm()
            val h = w.height(dir.x, dir.y, dir.z, 1.2f).toDouble()
            if (!s.flyer && w.hasSea && h < w.sea + 0.3) {
                // Not into the sea: back the way it came
                c.pos.add(c.heading, -c.speed * dt * 1.5); c.heading.scale(-1.0); continue
            }
            val ground = R + max(h, if (w.hasSea) w.sea.toDouble() else -1e9)
            c.lift = if (s.flyer) 22.0 + s.size * 8 + 6 * sin(c.phase * 0.07) else 0.0
            val d = R + h + c.lift
            c.pos.set(dir).scale(if (s.flyer) max(d, ground + 15) else d)
            c.phase += (if (s.flyer) 6.0 else c.speed / (0.5 * s.size + 0.2)) * dt
            // Its moves: quicker the faster it goes (and back to standing, blended, when it stops)
            val going = if (s.flyer || c.speed > 0.05) 1.0 else 0.0
            c.move += (going - c.move) * min(1.0, dt * 4)
            c.animT += dt * (if (s.flyer) 1.0 else (c.speed / max(0.1, s.speed * 0.4)).coerceIn(0.6, 2.6))
        }
    }

    private fun spawn(key: Long, ux: Double, uy: Double, uz: Double): ArrayList<Creature> {
        val out = ArrayList<Creature>()
        val r = Rng(Rng.mix(body.spec.seed xor 0xC0FFEE, key))
        if (!r.chance(0.22f)) return out
        val s = species[r.int(species.size)]
        val n = 1 + r.int(s.herd)
        val t1 = V3().cross(V3(ux, uy, uz), if (abs(uy) < 0.9) V3(0.0, 1.0, 0.0) else V3(1.0, 0.0, 0.0)).norm()
        val t2 = V3().cross(V3(ux, uy, uz), t1)
        for (k in 0 until n) {
            val p = V3(ux, uy, uz).scale(body.R).add(t1, (r.d() - 0.5) * CELL * 0.6).add(t2, (r.d() - 0.5) * CELL * 0.6)
            val a = r.d() * 6.28
            val hd = V3(t1.x, t1.y, t1.z).scale(cos(a)).add(t2, sin(a))
            out.add(Creature(s, p, hd).also { it.timer = r.d() * 3; it.phase = r.d() * 10 })
        }
        return out
    }

    /** Lines every animal model up in front of [at] (planet-relative) so the test build can look at them. */
    fun lineUp(at: V3) {
        gallery.clear()
        val models = arrayOf("cow", "horse", "zebra", "wolf", "dog", "cat", "sheep", "pig", "llama", "bat", "dragon")
        val up = V3(at.x, at.y, at.z).norm()
        var right = V3().cross(up, V3(0.0, 1.0, 0.0))
        if (right.len() < 0.2) right = V3().cross(up, V3(1.0, 0.0, 0.0))
        right = right.norm()
        val fwd = V3().cross(right, up).norm()
        val w = body.world
        for (i in models.indices) {
            val name = models[i]
            val plan = when (name) { "sheep", "pig", "llama" -> HOPPER; "bat", "dragon" -> FLYER; else -> QUAD }
            val sp = Species(200 + i, name, plan, 1.3f, floatArrayOf(0.55f, 0.42f, 0.28f), floatArrayOf(0.9f, 0.84f, 0.72f),
                0.0, 1, 1.2f, 0.7f, 0.55f, 0.35f, 0.22f, 0.45f, false, i.toLong())
            sp.model = name
            val spot = V3(at.x, at.y, at.z).add(fwd, 16.0).add(right, (i - models.size / 2.0) * 5.5)
            val dir = spot.norm()
            val h = w.height(dir.x, dir.y, dir.z, 1.2f).toDouble()
            val lift = if (plan == FLYER) 4.0 else 0.0
            spot.set(dir).scale(body.R + h + lift)
            gallery.add(Creature(sp, spot, V3(fwd.x, fwd.y, fwd.z)).also { it.pinned = true })
        }
    }

    fun clearLine() { gallery.clear() }

    companion object {
        const val QUAD = 0; const val BIPED = 1; const val HOPPER = 2; const val FLYER = 3

        /** The same animals a world always has, without standing the herds up. Used by the discoveries log. */
        fun speciesOf(spec: PlanetSpec): List<Species> {
            val r = Rng(Rng.mix(spec.seed, 0xFA0A))
            val n = if (!spec.hasAir) 0 else when (spec.kind) {
                Kind.LUSH -> 5 + r.int(2); Kind.OCEAN -> 3 + r.int(2); Kind.EXOTIC -> 3 + r.int(2)
                Kind.DESERT, Kind.FROZEN, Kind.TOXIC, Kind.GLACIAL -> 2 + r.int(2)
                Kind.MARSH, Kind.FUNGAL -> 4 + r.int(2)
                Kind.VOLCANIC, Kind.SCORCHED -> 1 + r.int(2); Kind.BARREN -> r.int(3); else -> 2
            }
            val list = ArrayList<Species>()
            for (i in 0 until n) list.add(makeSpecies(i, Rng(Rng.mix(spec.seed, 0x5BEC1E5L + i * 977L))))
            val used = HashSet<String>()
            for (s in list) {
                val pool = when (s.plan) { QUAD -> QUAD_MODELS; BIPED -> BIPED_MODELS; HOPPER -> HOPPER_MODELS; else -> FLYER_MODELS }
                val start = Rng(Rng.mix(s.seed, 0x40DE1)).int(pool.size)
                val pick = (0 until pool.size).map { pool[(start + it) % pool.size] }.firstOrNull { it !in used } ?: pool[start]
                s.model = pick; used.add(pick)
            }
            return list
        }

        /** How that animal gets about, in plain words. */
        fun gait(plan: Int): String = when (plan) {
            QUAD -> "Walks on four legs"
            BIPED -> "Walks on two legs"
            HOPPER -> "Hops"
            else -> "Flies"
        }

        private fun makeSpecies(i: Int, r: Rng): Species {
            val plan = when { i == 0 -> QUAD; r.chance(0.25f) -> FLYER; r.chance(0.35f) -> HOPPER; r.chance(0.5f) -> BIPED; else -> QUAD }
            val size = when (plan) { FLYER -> 0.5f + r.f() * 1.1f; HOPPER -> 0.4f + r.f() * 0.9f; else -> 0.6f + r.f() * r.f() * 3.2f }
            val h = r.f()
            val a = FloatArray(3); val b = FloatArray(3)
            PlanetSpec.hsv(h, 0.35f + r.f() * 0.5f, 0.45f + r.f() * 0.45f, a)
            PlanetSpec.hsv(h + 0.08f + r.f() * 0.2f, 0.2f + r.f() * 0.3f, 0.7f + r.f() * 0.25f, b)
            val nameEnd = when (plan) {
                QUAD -> arrayOf("Grazer", "Stomper", "Horn", "Ox", "Lumber", "Mossback", "Herder", "Bison", "Treader")
                BIPED -> arrayOf("Strider", "Runner", "Stilt", "Darter", "Lopers", "Walker", "Sentinel")
                HOPPER -> arrayOf("Hopper", "Skip", "Bounder", "Springer", "Leaper", "Bouncer")
                else -> arrayOf("Glider", "Wing", "Soarer", "Flitter")
            }
            val first = Names.system(r.nextLong()).split(' ', '-')[0]
            val name = "$first ${nameEnd[r.int(nameEnd.size)]}"
            return Species(i, name, plan, size, a, b,
                speed = (2.2 + r.d() * 2.5) * (if (plan == FLYER) 3.0 else 1.0) * sqrt(size.toDouble()),
                herd = if (plan == FLYER) 1 + r.int(3) else 1 + r.int(5),
                bodyLen = when (plan) { QUAD -> 1.1f + r.f() * 0.6f; BIPED -> 0.8f + r.f() * 0.4f; HOPPER -> 0.7f + r.f() * 0.3f; else -> 0.7f },
                bodyH = 0.45f + r.f() * 0.25f,
                legLen = when (plan) { QUAD -> 0.5f + r.f() * 0.5f; BIPED -> 0.9f + r.f() * 0.5f; HOPPER -> 0.55f + r.f() * 0.3f; else -> 0.25f },
                neck = if (plan == BIPED) 0.4f + r.f() * 0.4f else r.f() * 0.25f,
                headR = 0.22f + r.f() * 0.12f, tailLen = 0.2f + r.f() * 0.7f, horns = plan == QUAD && r.chance(0.5f), seed = r.nextLong())
        }

        /** The made animals each body plan can be (see tools/convert_creatures.py). */
        val QUAD_MODELS = arrayOf("cow", "horse", "zebra", "wolf", "dog", "cat")
        val BIPED_MODELS = arrayOf("horse", "zebra", "dog", "cat")
        val HOPPER_MODELS = arrayOf("sheep", "pig", "llama")
        val FLYER_MODELS = arrayOf("bat", "dragon")
        const val BODY = 0; const val HEAD = 1; const val LEG = 2; const val TAIL = 3; const val WING = 4
        const val PARTS = 5
        const val CELL = 70.0
        const val RANGE = 170.0
    }
}
