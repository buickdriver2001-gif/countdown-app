package com.wildmark.app

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * The land round the castle, built as one piece per area so the phone only draws what's near: level ground in each
 * area's colours, cliffs walling the areas and the passes in, rolling rocky hills filling the land between, and what
 * stands in each area (pines in the forest, dead trees and pools in the marsh, standing stones on the moor, spires of
 * ice, black basalt and glowing cracks on the peak). Pure Kotlin, like the castle: the tests draw exactly this.
 */
object Wilds {
    /** One area's share of the land, with the box it fits in (for skipping what's out of sight). */
    class Chunk(val mesh: MeshBuilder, val area: Int) {
        var minX = 1e9f; var maxX = -1e9f; var minY = 1e9f; var maxY = -1e9f; var minZ = 1e9f; var maxZ = -1e9f
        /** Always drawn (the far peaks on the horizon). */
        var always = false
        fun measure() {
            val d = mesh.data
            var i = 0
            while (i < mesh.size) {
                val x = d[i]; val y = d[i + 1]; val z = d[i + 2]
                if (x < minX) minX = x; if (x > maxX) maxX = x
                if (y < minY) minY = y; if (y > maxY) maxY = y
                if (z < minZ) minZ = z; if (z > maxZ) maxZ = z
                i += MeshBuilder.VERT
            }
        }
    }

    // ------------------------------------------------------------------ colours

    private class Palette(val ground: FloatArray, val ground2: FloatArray, val rock: FloatArray, val rock2: FloatArray, val cap: FloatArray, val hill: FloatArray)

    private val PALETTES = arrayOf(
        Palette(rgb(0x5E5A46), rgb(0x4E5A34), rgb(0x6E665A), rgb(0x5A5248), rgb(0x4E5A30), rgb(0x5A564C)),    // courtyard surrounds
        Palette(rgb(0x5E7A34), rgb(0x7A8A3E), rgb(0x7A6A58), rgb(0x66584A), rgb(0x5E7A34), rgb(0x5E6A40)),    // meadow
        Palette(rgb(0x2E4A26), rgb(0x3E5A2A), rgb(0x4E5248), rgb(0x3E4440), rgb(0x34502A), rgb(0x2E3E2A)),    // forest
        Palette(rgb(0x4A4E30), rgb(0x3A3E2A), rgb(0x4A463E), rgb(0x3A3832), rgb(0x4E5A34), rgb(0x3E4234)),    // marsh
        Palette(rgb(0x7A7A4A), rgb(0x6A6A44), rgb(0x8A8A80), rgb(0x76766E), rgb(0x6E6448), rgb(0x6E6E5E)),    // highlands
        Palette(rgb(0xD8E2EC), rgb(0xC4D0DC), rgb(0x7A8694), rgb(0x66717E), rgb(0xE8EEF4), rgb(0x9AA6B4)),    // frost
        Palette(rgb(0x3A3030), rgb(0x2A2424), rgb(0x2E2626), rgb(0x241E1E), rgb(0x4A4040), rgb(0x302828)))    // peak

    private val bark = rgb(0x4A3626); private val barkDk = rgb(0x34261A); private val pine = rgb(0x1E3A22); private val pineLt = rgb(0x2A4A2A)
    private val oakLeaf = rgb(0x3E5A26); private val deadWood = rgb(0x6E6458); private val water = rgb(0x1E3238); private val waterLt = rgb(0x2E4A50)
    private val reed = rgb(0x7A7A3E); private val stoneC = rgb(0x8A8478); private val stoneDk = rgb(0x6A665E); private val lichen = rgb(0x8A8A4A)
    private val ice = rgb(0xA8D8EE); private val iceLt = rgb(0xD8F2FF); private val snow = rgb(0xEEF2F6); private val basalt = rgb(0x1E1A1A)
    private val lava = rgb(0xFF6A1E); private val lavaDk = rgb(0xC0400E); private val ash = rgb(0x5A5050); private val grass = rgb(0x6A8A3A)
    private val grassDry = rgb(0x8A8A4A); private val heather = rgb(0x7A4A6A); private val flowerY = rgb(0xE0C04A); private val flowerW = rgb(0xE8E4D8)
    private val dirt = rgb(0x7A6448); private val towerStone = rgb(0x7E766A); private val wood = rgb(0x5A4030)

    // ------------------------------------------------------------------ building blocks (like the castle's)

    private val rv = FloatArray(3)
    private fun rot(x: Float, y: Float, z: Float, yaw: Float, pitch: Float, roll: Float): FloatArray {
        val r = roll * M4.DEG; val p = pitch * M4.DEG; val w = yaw * M4.DEG
        val x1 = x * cos(r) - y * sin(r); val y1 = x * sin(r) + y * cos(r); val z1 = z
        val y2 = y1 * cos(p) - z1 * sin(p); val z2 = y1 * sin(p) + z1 * cos(p); val x2 = x1
        rv[0] = x2 * cos(w) + z2 * sin(w); rv[1] = y2; rv[2] = -x2 * sin(w) + z2 * cos(w)
        return rv
    }

    /** A box centred at (cx, cy, cz), sizes (sx, sy, sz), turned by yaw/pitch/roll (degrees). [bottom]: draw its underside. */
    private fun ob(b: MeshBuilder, cx: Float, cy: Float, cz: Float, sx: Float, sy: Float, sz: Float, c: FloatArray,
                   yaw: Float = 0f, pitch: Float = 0f, roll: Float = 0f, bottom: Boolean = false) {
        val ex = rot(1f, 0f, 0f, yaw, pitch, roll).copyOf()
        val ey = rot(0f, 1f, 0f, yaw, pitch, roll).copyOf()
        val ez = rot(0f, 0f, 1f, yaw, pitch, roll).copyOf()
        val hx = sx / 2; val hy = sy / 2; val hz = sz / 2
        val su = floatArrayOf(-1f, 1f, 1f, -1f); val sv = floatArrayOf(-1f, -1f, 1f, 1f)
        fun face(n: FloatArray, sn: Float, u: FloatArray, hu: Float, v: FloatArray, hv: Float, hn: Float) {
            val ox = cx + n[0] * sn * hn; val oy = cy + n[1] * sn * hn; val oz = cz + n[2] * sn * hn
            val p = Array(4) { i -> floatArrayOf(ox + u[0] * su[i] * hu + v[0] * sv[i] * hv, oy + u[1] * su[i] * hu + v[1] * sv[i] * hv, oz + u[2] * su[i] * hu + v[2] * sv[i] * hv) }
            b.quad(p, floatArrayOf(n[0] * sn, n[1] * sn, n[2] * sn), c)
        }
        for (sn in floatArrayOf(1f, -1f)) {
            face(ex, sn, ey, hy, ez, hz, hx)
            if (sn > 0f || bottom) face(ey, sn, ex, hx, ez, hz, hy)
            face(ez, sn, ex, hx, ey, hy, hz)
        }
    }

    /** An upright tube from y0 to y1 (a cone when r1 is 0), its faces shaded alternately. */
    private fun shaft(b: MeshBuilder, cx: Float, cz: Float, y0: Float, y1: Float, r0: Float, r1: Float, sides: Int, c: FloatArray, flute: Float = 0.88f, cap: Boolean = false) {
        val dark = shade(c, flute)
        for (i in 0 until sides) {
            val a0 = (i.toFloat() / sides * 2 * PI).toFloat(); val a1 = ((i + 1).toFloat() / sides * 2 * PI).toFloat()
            val am = (a0 + a1) / 2
            val n = normalize3(sin(am), (r0 - r1) / (y1 - y0), cos(am))
            b.quad(arrayOf(
                floatArrayOf(cx + sin(a0) * r0, y0, cz + cos(a0) * r0), floatArrayOf(cx + sin(a1) * r0, y0, cz + cos(a1) * r0),
                floatArrayOf(cx + sin(a1) * r1, y1, cz + cos(a1) * r1), floatArrayOf(cx + sin(a0) * r1, y1, cz + cos(a0) * r1)), n, if (i % 2 == 0) c else dark)
            if (cap && r1 > 0f) b.tri(floatArrayOf(cx, y1, cz), floatArrayOf(cx + sin(a0) * r1, y1, cz + cos(a0) * r1), floatArrayOf(cx + sin(a1) * r1, y1, cz + cos(a1) * r1), floatArrayOf(0f, 1f, 0f), c)
        }
    }

    private val lattice = FloatArray(256).also { val r = Random(77); for (i in it.indices) it[i] = r.nextFloat() }
    private fun noise(x: Float, z: Float): Float {
        val xi = floor(x).toInt(); val zi = floor(z).toInt()
        val sx = x - xi; val sz = z - zi
        fun l(i: Int, j: Int) = lattice[Math.floorMod(i * 73 + j * 151 + (i * j) % 7, 256)]
        val ux = sx * sx * (3 - 2 * sx); val uz = sz * sz * (3 - 2 * sz)
        val a = l(xi, zi) + (l(xi + 1, zi) - l(xi, zi)) * ux
        val bb = l(xi, zi + 1) + (l(xi + 1, zi + 1) - l(xi, zi + 1)) * ux
        return a + (bb - a) * uz
    }
    private fun fbm(x: Float, z: Float) = noise(x, z) * 0.55f + noise(x * 2.1f, z * 2.1f) * 0.3f + noise(x * 4.3f, z * 4.3f) * 0.15f
    private fun vary(c: FloatArray, r: Random, amt: Float = 0.12f) = shade(c, 1f - amt + r.nextFloat() * amt * 2f)

    /** Which area's chunk a piece at (x, z) belongs to: the area whose clearing is nearest. */
    private fun owner(x: Float, z: Float): Int {
        var best = 0; var bestD = 1e9f
        for (a in Atlas.AREAS) {
            val d = Atlas.dist(x, z, a.x, a.z) - a.r * (if (a.kind == Atlas.COURTYARD) 1.15f else 1f)
            if (d < bestD) { bestD = d; best = a.kind }
        }
        return best
    }

    /** The kind of land for colouring (x, z): the area it's in, or nearest to. */
    private fun landKind(x: Float, z: Float): Int { val a = Atlas.areaAt(x, z); return if (a >= 0) a else owner(x, z) }

    // ------------------------------------------------------------------ the whole land

    /** Everything outside the castle walls, one chunk per area (the courtyard's chunk is what lies just outside the walls). */
    fun build(): List<Chunk> {
        val b = Array(Atlas.COUNT) { MeshBuilder() }
        val rnd = Random(2024)
        under(b)
        ground(b)
        cliffs(b, rnd)
        hills(b, rnd)
        gateRoad(b[Atlas.MEADOW])
        meadow(b[Atlas.MEADOW], rnd)
        forest(b[Atlas.FOREST], rnd)
        marsh(b[Atlas.MARSH], rnd)
        highlands(b[Atlas.HIGHLANDS], rnd)
        frost(b[Atlas.FROST], rnd)
        peak(b[Atlas.PEAK], rnd)
        for (o in Atlas.OBSTACLES) obstacle(b[owner(o[0], o[1])], o, rnd)
        return split(b)
    }

    /** The side of the square tiles the land is cut into for drawing (only tiles in sight are drawn). */
    const val TILE = 48f

    /**
     * Cuts the areas' meshes into square tiles (each triangle goes to the tile its middle is in), so what's drawn
     * is only what's in front of the camera and within sight, not a whole area at a time.
     */
    private fun split(b: Array<MeshBuilder>): List<Chunk> {
        val tiles = HashMap<Long, Chunk>()
        val tri = MeshBuilder.VERT * 3
        for ((area, m) in b.withIndex()) {
            val d = m.data
            var i = 0
            while (i + tri <= m.size) {
                val cx = (d[i] + d[i + MeshBuilder.VERT] + d[i + 2 * MeshBuilder.VERT]) / 3f
                val cz = (d[i + 2] + d[i + MeshBuilder.VERT + 2] + d[i + 2 * MeshBuilder.VERT + 2]) / 3f
                val key = (floor(cx / TILE).toLong() shl 32) or (floor(cz / TILE).toLong() and 0xFFFFFFFFL)
                val c = tiles.getOrPut(key) { Chunk(MeshBuilder(), area) }
                val o = c.mesh
                if (o.size + tri > o.data.size) o.data = o.data.copyOf(max(o.data.size * 2, o.size + tri))
                System.arraycopy(d, i, o.data, o.size, tri)
                o.size += tri
                i += tri
            }
        }
        val out = ArrayList<Chunk>(tiles.values)
        for (c in out) c.measure()
        return out
    }

    /**
     * From inside the castle courtyard, is everything in [box] (min x, y, z, max x, y, z) hidden behind the castle
     * walls (at least 11 m high all round, but for the breaches and the gate)? Then it needn't be drawn.
     */
    fun hiddenByWalls(cx: Float, cy: Float, cz: Float, box: FloatArray): Boolean {
        val inner = 46.4f
        if (cx * cx + cz * cz > 43f * 43f || cy > 10f) return false
        // Where the sight lines to the box's corners leave the courtyard: never through a gap in the walls
        var farWall = 0f
        for (k in 0 until 4) {
            val tx = if (k % 2 == 0) box[0] else box[3]; val tz = if (k < 2) box[2] else box[5]
            val dx = tx - cx; val dz = tz - cz
            val l = sqrt(dx * dx + dz * dz)
            if (l < 1f) return false
            val ux = dx / l; val uz = dz / l
            // (the ray from the camera meets the wall's inner face at distance t)
            val pf = cx * ux + cz * uz
            val t = -pf + sqrt(pf * pf - (cx * cx + cz * cz - inner * inner))
            if (t >= l) return false // the corner is inside the walls
            val wx = cx + ux * t; val wz = cz + uz * t
            val a = atan2(wx, wz)
            if (abs(wrapAngle(a - PI.toFloat())) < 0.3f) return false // the gate
            if (abs(wrapAngle(a - Atlas.BREACH_NE)) < Atlas.BREACH_HALF * 2.2f || abs(wrapAngle(a - Atlas.BREACH_W)) < Atlas.BREACH_HALF * 2.2f) return false
            farWall = max(farWall, t)
        }
        // A corner's sight line could pass a gap between corners: also the box's middle
        run {
            val dx = (box[0] + box[3]) / 2 - cx; val dz = (box[2] + box[5]) / 2 - cz
            val l = sqrt(dx * dx + dz * dz)
            if (l > 1f) {
                val ux = dx / l; val uz = dz / l
                val pf = cx * ux + cz * uz
                val t = -pf + sqrt(pf * pf - (cx * cx + cz * cz - inner * inner))
                val a = atan2(cx + ux * t, cz + uz * t)
                if (abs(wrapAngle(a - PI.toFloat())) < 0.3f) return false
                if (abs(wrapAngle(a - Atlas.BREACH_NE)) < Atlas.BREACH_HALF * 2.2f || abs(wrapAngle(a - Atlas.BREACH_W)) < Atlas.BREACH_HALF * 2.2f) return false
            }
        }
        // The nearest the box comes, and how high a sight line just clearing the walls is by then
        val nx = cx.coerceIn(box[0], box[3]); val nz = cz.coerceIn(box[2], box[5])
        val near = sqrt((nx - cx) * (nx - cx) + (nz - cz) * (nz - cz))
        val clear = cy + (11f - cy) * near / farWall
        return box[4] < clear - 0.5f
    }

    /** A dark rocky floor under all of it, a little below the ground, so nothing ever shows through to the sky. */
    private fun under(b: Array<MeshBuilder>) {
        val step = 60f
        var x = -300f
        while (x < 300f) {
            var z = -320f
            while (z < 340f) {
                val cx = x + step / 2; val cz = z + step / 2
                // (not under the castle: its own paving is there)
                if (cx * cx + cz * cz > 50f * 50f) {
                    val c = PALETTES[landKind(cx, cz)].hill
                    b[owner(cx, cz)].quad(arrayOf(floatArrayOf(x, -0.6f, z), floatArrayOf(x, -0.6f, z + step), floatArrayOf(x + step, -0.6f, z + step), floatArrayOf(x + step, -0.6f, z)), floatArrayOf(0f, 1f, 0f), shade(c, 0.6f))
                }
                z += step
            }
            x += step
        }
    }

    /** Level ground over every area and pass (a 3 m grid, only where you can walk and a little beyond, under the cliffs). */
    private fun ground(b: Array<MeshBuilder>) {
        val step = 3f
        var x = -200f
        while (x < 210f) {
            var z = -230f
            while (z < 250f) {
                val cx = x + step / 2; val cz = z + step / 2
                val r = sqrt(cx * cx + cz * cz)
                if (r > 45.8f && Atlas.room(cx, cz) > -4f) {
                    val k = landKind(cx, cz)
                    val p = PALETTES[k]
                    val n = fbm(cx * 0.06f, cz * 0.06f)
                    var c = mix(p.ground, p.ground2, n)
                    c = shade(c, 0.9f + noise(cx * 0.5f, cz * 0.5f) * 0.2f)
                    val bb = b[owner(cx, cz)]
                    bb.quad(arrayOf(floatArrayOf(x, 0f, z), floatArrayOf(x, 0f, z + step), floatArrayOf(x + step, 0f, z + step), floatArrayOf(x + step, 0f, z)), floatArrayOf(0f, 1f, 0f), c)
                }
                z += step
            }
            x += step
        }
    }

    /**
     * Cliffs round the edge of the land: wherever an area's or a pass's edge isn't inside another piece of land, a
     * craggy wall of rock stands just beyond it (not by the castle, whose own walls are there).
     */
    private fun cliffs(b: Array<MeshBuilder>, rnd: Random) {
        val spacing = 6.5f
        for (s in Atlas.SHAPES) {
            val ex = s.x1 - s.x0; val ez = s.z1 - s.z0
            val len = sqrt(ex * ex + ez * ez)
            val pts = ArrayList<FloatArray>()   // x, z, nx, nz
            if (len < 0.01f) {
                val n = max(12, (2 * PI * s.r / spacing).toInt())
                for (i in 0 until n) { val a = i.toFloat() / n * 2f * PI.toFloat(); pts.add(floatArrayOf(s.x0 + sin(a) * s.r, s.z0 + cos(a) * s.r, sin(a), cos(a))) }
            } else {
                val tx = ex / len; val tz = ez / len
                val nx = -tz; val nz = tx
                val n = max(2, (len / spacing).toInt())
                for (i in 0..n) for (sd in intArrayOf(-1, 1)) {
                    val u = i.toFloat() / n
                    pts.add(floatArrayOf(s.x0 + ex * u + nx * sd * s.r, s.z0 + ez * u + nz * sd * s.r, nx * sd, nz * sd))
                }
                // Round the ends
                for (end in 0..1) {
                    val ox = if (end == 0) s.x0 else s.x1; val oz = if (end == 0) s.z0 else s.z1
                    val base = atan2(if (end == 0) -tx else tx, if (end == 0) -tz else tz)
                    for (k in -3..3) { val a = base + k * 0.45f; pts.add(floatArrayOf(ox + sin(a) * s.r, oz + cos(a) * s.r, sin(a), cos(a))) }
                }
            }
            for (p in pts) {
                val x = p[0]; val z = p[1]
                // On the edge of the land as a whole (not inside some other area or pass), and clear of the castle
                if (Atlas.room(x + p[2] * 0.6f, z + p[3] * 0.6f) > 0f) continue
                if (x * x + z * z < 53f * 53f) continue
                // A cliff's face is wide: where a narrow pass opens off an area, a face set round the corner would
                // stand right across the way. Only faces whose whole width stays out of the walkable land.
                val tx = p[3]; val tz = -p[2]
                var blocks = false
                for (k in -2..2) {
                    val fx = x + p[2] * 0.9f + tx * k * 1.95f; val fz = z + p[3] * 0.9f + tz * k * 1.95f
                    if (Atlas.room(fx, fz) > -0.4f) { blocks = true; break }
                }
                if (blocks) continue
                cliff(b[owner(x, z)], x, z, p[2], p[3], landKind(x - p[2] * 2f, z - p[3] * 2f), rnd)
            }
        }
    }

    private fun cliff(b: MeshBuilder, x: Float, z: Float, nx: Float, nz: Float, kind: Int, rnd: Random) {
        val pal = PALETTES[kind]
        val yaw = atan2(nx, nz) / M4.DEG
        val h = 10f + fbm(x * 0.03f, z * 0.03f) * 14f + rnd.nextFloat() * 3f
        val d = 6f + rnd.nextFloat() * 3f
        val off = 0.9f + d / 2
        val c1 = vary(pal.rock, rnd, 0.1f); val c2 = vary(pal.rock2, rnd, 0.1f)
        // The face, a taller block behind it leaning back, a ledge part way up, the top
        ob(b, x + nx * off, h / 2 - 1f, z + nz * off, 7.6f, h + 2f, d, c1, yaw, (rnd.nextFloat() - 0.5f) * 4f, (rnd.nextFloat() - 0.5f) * 4f)
        val h2 = h * (1.15f + rnd.nextFloat() * 0.3f)
        ob(b, x + nx * (off + d * 0.45f), h2 / 2 - 1f, z + nz * (off + d * 0.45f), 6.2f, h2 + 2f, d * 0.8f, c2, yaw + (rnd.nextFloat() - 0.5f) * 14f, -4f - rnd.nextFloat() * 5f, 0f)
        if (rnd.nextFloat() < 0.6f) {
            val ly = h * (0.3f + rnd.nextFloat() * 0.4f)
            ob(b, x + nx * (0.6f), ly, z + nz * 0.6f, 3f + rnd.nextFloat() * 3f, 1.2f + rnd.nextFloat(), 1.6f, shade(c1, 0.9f), yaw + (rnd.nextFloat() - 0.5f) * 30f, 0f, (rnd.nextFloat() - 0.5f) * 20f)
        }
        ob(b, x + nx * off, h + 0.15f, z + nz * off, 7.4f, 0.5f, d * 0.95f, vary(pal.cap, rnd, 0.1f), yaw)
        // A tumble of rock at the foot, half buried
        if (rnd.nextFloat() < 0.35f) ob(b, x + nx * 0.2f + (rnd.nextFloat() - 0.5f) * 3f, 0.4f, z + nz * 0.2f + (rnd.nextFloat() - 0.5f) * 3f, 1.6f, 1.4f, 1.4f, shade(c2, 0.9f), rnd.nextFloat() * 360f, 10f, 15f)
        // On the peak, lava glowing in the cracks of its cliffs
        if (kind == Atlas.PEAK && rnd.nextFloat() < 0.4f) {
            b.sway = 4f
            ob(b, x + nx * 0.85f, h * (0.2f + rnd.nextFloat() * 0.5f), z + nz * 0.85f, 0.25f, 2f + rnd.nextFloat() * 3f, 0.1f, lava, yaw, 0f, (rnd.nextFloat() - 0.5f) * 40f)
            b.sway = 0f
        }
    }

    /** Rocky hills filling all the land between the areas, rising to mountains toward the edges of the world. */
    private fun hills(b: Array<MeshBuilder>, rnd: Random) {
        val step = 17f
        var x = -270f
        while (x < 280f) {
            var z = -290f
            while (z < 310f) {
                val px = x + (rnd.nextFloat() - 0.5f) * 9f; val pz = z + (rnd.nextFloat() - 0.5f) * 9f
                val out = -Atlas.room(px, pz)
                val r = 10f + rnd.nextFloat() * 6f
                // (its foot wholly outside the walkable land: never a slope poking into an area or a pass)
                if (out > 11f && out > r + 1.5f && px * px + pz * pz > 58f * 58f) {
                    val k = owner(px, pz)
                    val pal = PALETTES[landKind(px, pz)]
                    val h = min(55f, 9f + (out - 11f) * 0.55f + fbm(px * 0.02f, pz * 0.02f) * 12f)
                    val c = vary(pal.hill, rnd, 0.12f)
                    shaft(b[k], px, pz, -1f, h * 0.55f, r, r * 0.55f, 6, c, 0.82f)
                    shaft(b[k], px + (rnd.nextFloat() - 0.5f) * 3f, pz + (rnd.nextFloat() - 0.5f) * 3f, h * 0.55f - 0.5f, h, r * 0.55f, r * 0.12f, 6, if (pal === PALETTES[Atlas.FROST] || h > 40f) shade(snow, 0.85f) else vary(pal.rock, rnd, 0.1f), 0.82f, cap = true)
                }
                z += step
            }
            x += step
        }
    }

    // ------------------------------------------------------------------ the areas

    /** The road from the castle gate down into the meadow: a worn track, a milestone, fence posts along it. */
    private fun gateRoad(b: MeshBuilder) {
        // Gravel along the road (just above the grass), out to the middle of the meadow
        var z = -52f
        while (z > -112f) {
            val w = if (z > -70f) 4.6f else 4.6f + (-70f - z) * 0.05f
            b.quad(arrayOf(floatArrayOf(-w, 0.02f, z), floatArrayOf(w, 0.02f, z), floatArrayOf(w, 0.02f, z - 3f), floatArrayOf(-w, 0.02f, z - 3f)), floatArrayOf(0f, 1f, 0f), shade(dirt, 0.92f + 0.12f * noise(z * 0.3f, 1f)))
            z -= 3f
        }
        for (k in 0 until 7) {
            val zz = -70f - k * 5.5f
            for (sd in intArrayOf(-1, 1)) {
                if ((k + sd) % 3 == 0) continue
                ob(b, sd * 6.3f, 0.55f, zz, 0.2f, 1.1f, 0.2f, wood)
                if (k < 6) ob(b, sd * 6.3f, 0.8f, zz - 2.75f, 0.1f, 0.12f, 5.5f, shade(wood, 1.1f))
            }
        }
    }

    /** Grass blades in a tuft, swaying at the tips. */
    private fun tuft(b: MeshBuilder, x: Float, z: Float, h: Float, c: FloatArray, rnd: Random) {
        for (k in 0 until 3) {
            val a = rnd.nextFloat() * 6.283f
            val dx = sin(a) * 0.14f; val dz = cos(a) * 0.14f
            val lean = (rnd.nextFloat() - 0.5f) * 0.3f
            b.tri3(x - dz, 0f, z + dx, x + dz, 0f, z - dx, x + sin(a) * lean, h * (0.7f + rnd.nextFloat() * 0.5f), z + cos(a) * lean, c, 0f, 0f, 1f)
            b.tri3(x + dz, 0f, z - dx, x - dz, 0f, z + dx, x + sin(a) * lean, h * (0.7f + rnd.nextFloat() * 0.5f), z + cos(a) * lean, shade(c, 0.85f), 0f, 0f, 1f)
        }
    }

    /** A spot in area [a] for something small (clear of the passes' middles and of whatever stands there). */
    private fun spot(a: Int, rnd: Random, edge: Float = 3f): FloatArray {
        val ar = Atlas.AREAS[a]
        val ang = rnd.nextFloat() * 6.283f; val rr = sqrt(rnd.nextFloat()) * (ar.r - edge)
        return floatArrayOf(ar.x + sin(ang) * rr, ar.z + cos(ang) * rr)
    }

    private fun meadow(b: MeshBuilder, rnd: Random) {
        val a = Atlas.MEADOW
        repeat(420) { val p = spot(a, rnd, 2f); if (abs(p[0]) > 5f || p[1] > -66f) tuft(b, p[0], p[1], 0.5f + rnd.nextFloat() * 0.35f, vary(if (rnd.nextFloat() < 0.3f) grassDry else grass, rnd, 0.15f), rnd) }
        // Wildflowers
        b.sway = 0.6f
        repeat(160) {
            val p = spot(a, rnd, 3f)
            ob(b, p[0], 0.3f, p[1], 0.12f, 0.12f, 0.12f, if (rnd.nextFloat() < 0.6f) flowerY else flowerW)
        }
        b.sway = 0f
        // A broken cart by the road, a wheel fallen beside it
        ob(b, 9f, 0.7f, -96f, 2.2f, 0.25f, 3.4f, wood, 20f, 0f, 8f)
        ob(b, 9f, 1.1f, -96f, 2.2f, 0.6f, 0.15f, wood, 20f)
        shaft(b, 11f, -99f, 0.02f, 0.18f, 0.7f, 0.7f, 10, shade(wood, 0.8f), 0.9f, cap = true)
    }

    private fun forest(b: MeshBuilder, rnd: Random) {
        val a = Atlas.FOREST
        // Undergrowth: ferns and low bushes, a few mushrooms, fallen logs
        repeat(300) { val p = spot(a, rnd, 2f); tuft(b, p[0], p[1], 0.6f + rnd.nextFloat() * 0.5f, vary(pineLt, rnd, 0.2f), rnd) }
        repeat(40) {
            val p = spot(a, rnd, 4f)
            if (Atlas.OBSTACLES.any { Atlas.dist(p[0], p[1], it[0], it[1]) < it[2] + 1.5f }) return@repeat
            b.sphere(p[0], 0.4f, p[1], 0.9f + rnd.nextFloat() * 0.6f, 3, 6, vary(oakLeaf, rnd, 0.2f), 0.6f, 0.9f)
        }
        repeat(9) {
            val p = spot(a, rnd, 6f)
            if (Atlas.OBSTACLES.any { Atlas.dist(p[0], p[1], it[0], it[1]) < it[2] + 4f }) return@repeat
            val yaw = rnd.nextFloat() * 360f
            ob(b, p[0], 0.45f, p[1], 0.9f, 0.9f, 6f + rnd.nextFloat() * 3f, vary(bark, rnd, 0.15f), yaw)
            ob(b, p[0], 0.92f, p[1], 0.7f, 0.06f, 4f, shade(oakLeaf, 0.8f), yaw)
        }
        repeat(30) {
            val p = spot(a, rnd, 3f)
            shaft(b, p[0], p[1], 0f, 0.25f, 0.05f, 0.05f, 5, flowerW, 0.9f)
            shaft(b, p[0], p[1], 0.22f, 0.36f, 0.18f, 0.02f, 6, rgb(0xA84A3A), 0.85f)
        }
    }

    private fun marsh(b: MeshBuilder, rnd: Random) {
        val a = Atlas.MARSH
        val ar = Atlas.AREAS[a]
        // Pools of dark water (lily pads on some), reeds round their edges
        for (k in 0 until 8) {
            val ang = k / 8f * 6.283f + 0.4f; val rr = 14f + (k % 3) * 9f
            val px = ar.x + sin(ang) * rr; val pz = ar.z + cos(ang) * rr
            val pr = 3.5f + rnd.nextFloat() * 4f
            if (Atlas.room(px, pz) < pr) continue
            b.annulus(0f, pr, 0.03f, 18, water, px, pz)
            b.annulus(pr, pr + 0.6f, 0.025f, 18, shade(water, 1.4f), px, pz)
            repeat(4) { val la = rnd.nextFloat() * 6.283f; val lr = rnd.nextFloat() * pr * 0.8f; b.annulus(0f, 0.35f, 0.045f, 7, oakLeaf, px + sin(la) * lr, pz + cos(la) * lr) }
            b.sway = 0.8f
            repeat(16) {
                val ra = rnd.nextFloat() * 6.283f; val rd = pr + 0.2f + rnd.nextFloat() * 0.9f
                val rx = px + sin(ra) * rd; val rz = pz + cos(ra) * rd
                b.tri3(rx - 0.05f, 0f, rz, rx + 0.05f, 0f, rz, rx + (rnd.nextFloat() - 0.5f) * 0.2f, 1.4f + rnd.nextFloat() * 0.8f, rz, vary(reed, rnd, 0.15f), 0f, 0f, 1f)
            }
            b.sway = 0f
        }
        // Mud mounds, sedge tufts
        repeat(14) { val p = spot(a, rnd, 5f); b.sphere(p[0], 0f, p[1], 1.4f + rnd.nextFloat(), 3, 7, vary(rgb(0x4A3E2C), rnd, 0.15f), 0.45f, 1.4f) }
        repeat(260) { val p = spot(a, rnd, 2f); tuft(b, p[0], p[1], 0.55f + rnd.nextFloat() * 0.4f, vary(reed, rnd, 0.2f), rnd) }
    }

    private fun highlands(b: MeshBuilder, rnd: Random) {
        val a = Atlas.HIGHLANDS
        repeat(380) { val p = spot(a, rnd, 2f); tuft(b, p[0], p[1], 0.45f + rnd.nextFloat() * 0.3f, vary(if (rnd.nextFloat() < 0.5f) grassDry else grass, rnd, 0.15f), rnd) }
        // Heather in purple patches
        b.sway = 0.5f
        repeat(120) { val p = spot(a, rnd, 3f); ob(b, p[0], 0.18f, p[1], 0.5f, 0.36f, 0.5f, vary(heather, rnd, 0.15f), rnd.nextFloat() * 90f) }
        b.sway = 0f
        // A low ruined wall across part of the moor
        for (k in 0 until 9) ob(b, 100f + k * 2.1f, 0.5f + (k % 3) * 0.15f, 78f - k * 0.9f, 2.2f, 1.0f + (k % 3) * 0.3f, 0.9f, vary(stoneC, rnd, 0.12f), -23f)
    }

    private fun frost(b: MeshBuilder, rnd: Random) {
        val a = Atlas.FROST
        val ar = Atlas.AREAS[a]
        // A frozen pond, snow drifts, a few shards of ice sticking up
        b.annulus(0f, 9f, 0.03f, 24, ice, ar.x - 14f, ar.z + 10f)
        b.annulus(9f, 10f, 0.025f, 24, iceLt, ar.x - 14f, ar.z + 10f)
        repeat(26) { val p = spot(a, rnd, 4f); b.sphere(p[0], 0f, p[1], 1.6f + rnd.nextFloat() * 1.6f, 3, 8, vary(snow, rnd, 0.05f), 0.16f + rnd.nextFloat() * 0.12f, 1.8f + rnd.nextFloat() * 1.2f) }
        repeat(30) {
            val p = spot(a, rnd, 4f)
            shaft(b, p[0], p[1], 0f, 0.6f + rnd.nextFloat() * 0.8f, 0.18f, 0.02f, 5, vary(iceLt, rnd, 0.05f), 0.85f)
        }
    }

    private fun peak(b: MeshBuilder, rnd: Random) {
        val a = Atlas.PEAK
        val ar = Atlas.AREAS[a]
        // Glowing cracks across the black ground, a pool of lava, drifts of ash
        b.sway = 4f
        repeat(26) {
            val p = spot(a, rnd, 5f)
            val yaw = rnd.nextFloat() * 360f
            var x = p[0]; var z = p[1]; var yw = yaw
            for (k in 0 until 4) {
                val len = 1.5f + rnd.nextFloat() * 2.5f
                ob(b, x, 0.03f, z, 0.18f, 0.04f, len, if (k % 2 == 0) lava else lavaDk, yw)
                x += sin(yw * M4.DEG) * len * 0.9f; z += cos(yw * M4.DEG) * len * 0.9f
                yw += (rnd.nextFloat() - 0.5f) * 70f
            }
        }
        b.annulus(0f, Atlas.LAVA[2], 0.04f, 20, lava, Atlas.LAVA[0], Atlas.LAVA[1])
        b.annulus(Atlas.LAVA[2], Atlas.LAVA[2] + 1.2f, 0.035f, 20, lavaDk, Atlas.LAVA[0], Atlas.LAVA[1])
        b.sway = 0f
        repeat(20) { val p = spot(a, rnd, 4f); b.sphere(p[0], 0f, p[1], 1.2f + rnd.nextFloat(), 3, 7, vary(ash, rnd, 0.1f), 0.35f, 1.3f) }
        // Charred stumps
        repeat(8) { val p = spot(a, rnd, 6f); shaft(b, p[0], p[1], 0f, 1.5f + rnd.nextFloat() * 2f, 0.35f, 0.2f, 6, basalt, 0.8f, cap = true) }
    }

    // ------------------------------------------------------------------ what stands in the way

    private fun obstacle(b: MeshBuilder, o: FloatArray, rnd: Random) {
        val x = o[0]; val z = o[1]; val r = o[2]; val h = o[3]
        when (o[4].toInt()) {
            Atlas.OB_TREE -> {
                // A tall pine: a straight trunk, tiers of dark needles narrowing to the top
                shaft(b, x, z, 0f, h * 0.45f, r, r * 0.6f, 7, vary(bark, rnd, 0.1f), 0.8f)
                shaft(b, x, z, -0.2f, 0.4f, r * 1.4f, r, 7, barkDk, 0.8f)
                b.sway = 0.15f
                val tiers = 4
                for (k in 0 until tiers) {
                    val y0 = h * (0.25f + k * 0.17f); val y1 = y0 + h * 0.3f
                    val rr = (r * 4.2f) * (1f - k * 0.2f)
                    shaft(b, x, z, y0, y1, rr, 0.15f, 8, vary(if (k % 2 == 0) pine else pineLt, rnd, 0.1f), 0.85f)
                }
                b.sway = 0f
            }
            Atlas.OB_OAK -> {
                shaft(b, x, z, 0f, h * 0.5f, r, r * 0.75f, 7, vary(bark, rnd, 0.1f), 0.8f)
                b.sway = 0.12f
                b.sphere(x, h * 0.62f, z, r * 4.5f, 4, 8, vary(oakLeaf, rnd, 0.12f), r * 3f, r * 4.2f)
                b.sphere(x + r * 2f, h * 0.75f, z - r, r * 3f, 3, 7, vary(oakLeaf, rnd, 0.15f), r * 2.4f, r * 3f)
                b.sway = 0f
            }
            Atlas.OB_DEAD_TREE -> {
                shaft(b, x, z, 0f, h, r, r * 0.25f, 6, vary(deadWood, rnd, 0.12f), 0.8f)
                for (k in 0 until 4) {
                    val yy = h * (0.45f + k * 0.13f); val yaw = rnd.nextFloat() * 360f
                    val len = 1.2f + rnd.nextFloat() * 1.6f
                    ob(b, x + sin(yaw * M4.DEG) * len * 0.45f, yy + len * 0.2f, z + cos(yaw * M4.DEG) * len * 0.45f, 0.14f, 0.14f, len, deadWood, yaw, -25f)
                }
            }
            Atlas.OB_STONE -> {
                val yaw = rnd.nextFloat() * 360f
                ob(b, x, h / 2 - 0.2f, z, r * 1.6f, h, r * 1.1f, vary(stoneC, rnd, 0.1f), yaw, (rnd.nextFloat() - 0.5f) * 6f, (rnd.nextFloat() - 0.5f) * 6f)
                ob(b, x, h * 0.62f, z, r * 1.62f, h * 0.25f, r * 1.12f, vary(lichen, rnd, 0.15f), yaw)
            }
            Atlas.OB_SPIRE -> {
                shaft(b, x, z, -0.2f, h, r, r * 0.12f, 6, vary(ice, rnd, 0.06f), 0.8f)
                shaft(b, x + r * 0.7f, z - r * 0.3f, -0.2f, h * 0.55f, r * 0.55f, r * 0.08f, 5, vary(iceLt, rnd, 0.05f), 0.8f)
                shaft(b, x - r * 0.6f, z + r * 0.4f, -0.2f, h * 0.4f, r * 0.45f, r * 0.06f, 5, vary(ice, rnd, 0.05f), 0.8f)
            }
            Atlas.OB_BASALT -> {
                for (k in 0 until 4) {
                    val ox = if (k == 0) 0f else (rnd.nextFloat() - 0.5f) * r * 1.1f
                    val oz = if (k == 0) 0f else (rnd.nextFloat() - 0.5f) * r * 1.1f
                    val hh = if (k == 0) h else h * (0.4f + rnd.nextFloat() * 0.5f)
                    val rr = if (k == 0) r * 0.6f else r * 0.4f
                    shaft(b, x + ox, z + oz, -0.2f, hh, rr, rr, 6, vary(basalt, rnd, 0.15f), 0.75f, cap = true)
                }
            }
            Atlas.OB_TOWER -> {
                // A ruined watchtower: its walls broken off at different heights, a gap for a door
                for (k in 0 until 12) {
                    if (k == 7) continue
                    val a0 = k / 12f * 6.283f
                    val hh = h * (0.45f + 0.55f * abs(sin(k * 1.7f)))
                    ob(b, x + sin(a0 + 0.26f) * r * 0.9f, hh / 2, z + cos(a0 + 0.26f) * r * 0.9f, r * 0.52f, hh, 0.8f, vary(towerStone, rnd, 0.1f), (a0 + 0.26f) / M4.DEG)
                }
                ob(b, x, 0.05f, z, r * 1.6f, 0.1f, r * 1.6f, shade(towerStone, 0.6f))
            }
        }
    }

    // ------------------------------------------------------------------ the far horizon

    /** Far peaks beyond the edges of the world (always drawn, lost in the haze), and a burning city on a far ridge. */
    fun horizon(): Chunk {
        val b = MeshBuilder()
        val rnd = Random(91)
        val rock = rgb(0x4A4048); val rockDk = rgb(0x2E2830); val lit = rgb(0xFF9C48)
        for (i in 0 until 22) {
            val a = i / 22f * 6.283f + rnd.nextFloat() * 0.2f
            val d = 480f + rnd.nextFloat() * 240f
            val h = 90f + rnd.nextFloat() * 150f
            val cx = sin(a) * d; val cz = cos(a) * d
            for (k in 0 until 4) {
                val oa = rnd.nextFloat() * 6.283f; val od = if (k == 0) 0f else 25f + rnd.nextFloat() * 50f
                val hh = if (k == 0) h else h * (0.4f + rnd.nextFloat() * 0.45f)
                val px = cx + sin(oa) * od; val pz = cz + cos(oa) * od
                val base = 45f + rnd.nextFloat() * 40f
                shaft(b, px, pz, -40f, hh * 0.45f, base, base * 0.5f, 7, vary(rockDk, rnd, 0.18f), 0.7f)
                shaft(b, px + (rnd.nextFloat() - 0.5f) * 6f, pz + (rnd.nextFloat() - 0.5f) * 6f, hh * 0.45f - 1f, hh, base * 0.5f, 1.5f, 6, vary(rock, rnd, 0.15f), 0.7f)
            }
        }
        val ca = 2.4f; val cd = 560f
        val cx = sin(ca) * cd; val cz = cos(ca) * cd
        shaft(b, cx, cz, -40f, 30f, 80f, 34f, 12, rockDk, 0.8f)
        for (k in 0 until 14) {
            val ox = (rnd.nextFloat() - 0.5f) * 56f; val oz = (rnd.nextFloat() - 0.5f) * 56f
            val h = 10f + rnd.nextFloat() * 26f
            ob(b, cx + ox, 30f + h / 2, cz + oz, 5f, h, 5f, rockDk)
            shaft(b, cx + ox, cz + oz, 30f + h, 40f + h, 3.2f, 0.1f, 6, rockDk, 0.9f)
            b.sway = 4f
            for (w in 0 until 3) ob(b, cx + ox - sin(ca) * 2.6f, 32f + w * h / 3.5f, cz + oz - cos(ca) * 2.6f, 1.4f, 2f, 0.1f, lit, ca / M4.DEG)
            b.sway = 0f
        }
        val c = Chunk(b, -1); c.measure(); c.always = true
        return c
    }
}
