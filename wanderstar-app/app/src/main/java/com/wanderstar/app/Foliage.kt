package com.wanderstar.app

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.sqrt

/**
 * The plants and rocks round the camera on one world. Where each one stands is worked out on a background
 * thread over a grid of cells (the same cells always give the same plants), in rings: trees out to a few
 * hundred metres, smaller plants nearer, grass close by. The drawing thread uploads each finished set and
 * draws every kind with one call.
 */
class Foliage(private val body: Body) {
    private val spec = body.spec
    private val world = body.world
    private val flora = FloraModel.floraOf(spec)
    private val density = Noise(spec.seed xor 0x7E11L)

    /** A finished set: positions relative to [ox], [oy], [oz] (planet-relative), 11 floats per plant, per kind. */
    private class Set(val ox: Double, val oy: Double, val oz: Double, val data: Array<FloatArray>, val counts: IntArray)

    @Volatile private var done: Set? = null
    @Volatile var busy = false; private set
    /** The test build is showing one of every plant: don't replace that row until it's cleared. */
    @Volatile var hold = false
    private var lastX = Double.NaN; private var lastY = 0.0; private var lastZ = 0.0
    private var version = -1

    // On the graphics card: one instance buffer per kind, and where the current set is centred
    private val vbo = IntArray(FloraModel.COUNT)
    val counts = IntArray(FloraModel.COUNT)
    var ox = 0.0; var oy = 0.0; var oz = 0.0
    private var hasSet = false

    /**
     * Called each frame on the drawing thread with the camera relative to the planet: starts a new set when the
     * camera's moved far enough from the last one's centre, and takes a finished one.
     */
    fun update(gl: Gl, cx: Double, cy: Double, cz: Double, altitude: Double, ship: V3?, editVersion: Int) {
        val f = done
        if (f != null) { done = null; upload(gl, f) }
        if (hold) return
        if (busy || altitude > MAX_ALT) return
        val moved = if (lastX.isNaN()) 1e9 else sqrt((cx - lastX) * (cx - lastX) + (cy - lastY) * (cy - lastY) + (cz - lastZ) * (cz - lastZ))
        if (moved < STEP && editVersion == version) return
        lastX = cx; lastY = cy; lastZ = cz; version = editVersion
        busy = true
        val sx = ship?.x ?: Double.NaN; val sy = ship?.y ?: 0.0; val sz = ship?.z ?: 0.0
        val grassToo = altitude < 60
        pool.execute {
            try { done = place(cx, cy, cz, sx, sy, sz, grassToo) } catch (_: Throwable) { } finally { busy = false }
        }
    }

    val shown get() = hasSet

    private fun upload(gl: Gl, s: Set) {
        ox = s.ox; oy = s.oy; oz = s.oz
        for (k in 0 until FloraModel.COUNT) {
            val n = s.counts[k]
            counts[k] = n
            if (n == 0) continue
            if (vbo[k] == 0) vbo[k] = gl.genBuffer()
            val bytes = ByteBuffer.allocateDirect(n * INST * 4).order(ByteOrder.nativeOrder())
            bytes.asFloatBuffer().put(s.data[k], 0, n * INST)
            gl.bindBuffer(Gl.ARRAY_BUFFER, vbo[k])
            gl.bufferData(Gl.ARRAY_BUFFER, n * INST * 4, bytes, Gl.DYNAMIC_DRAW)
        }
        hasSet = true
    }

    /** The instance buffer for [kind] (0 if none yet). */
    fun buffer(kind: Int) = vbo[kind]

    fun dispose(gl: Gl) {
        for (k in vbo.indices) if (vbo[k] != 0) { gl.deleteBuffer(vbo[k]); vbo[k] = 0 }
        counts.fill(0); hasSet = false
    }

    /** The graphics card's buffers are gone (the app was away): start again. */
    fun lost() { vbo.fill(0); counts.fill(0); hasSet = false; lastX = Double.NaN }

    /** One of every plant and rock, in a row ahead of the camera (planet-relative). */
    fun lineUp(cx: Double, cy: Double, cz: Double) {
        val R = body.R
        val l = sqrt(cx * cx + cy * cy + cz * cz).coerceAtLeast(1.0)
        val ux = cx / l; val uy = cy / l; val uz = cz / l
        val oh = world.height(ux, uy, uz, 2f).toDouble()
        val ox = ux * (R + oh); val oy = uy * (R + oh); val oz = uz * (R + oh)
        val up = V3(ux, uy, uz)
        var right = V3().cross(up, V3(0.0, 1.0, 0.0))
        if (right.len() < 0.2) right = V3().cross(up, V3(1.0, 0.0, 0.0))
        right = right.norm()
        val fwd = V3().cross(right, up).norm()
        val kinds = intArrayOf(FloraModel.TREE, FloraModel.PINE, FloraModel.BIRCH, FloraModel.PALM, FloraModel.SNOWPINE,
            FloraModel.DEAD, FloraModel.CACTUS, FloraModel.FUNGUS, FloraModel.SPIRE, FloraModel.BUSH,
            FloraModel.FLOWERS, FloraModel.BERRIES, FloraModel.GRASS, FloraModel.ROCK)
        val data = Array(FloraModel.COUNT) { FloatArray(0) }
        val n = IntArray(FloraModel.COUNT)
        val tint = FloraModel.tint(spec, FloraModel.TREE)
        for (i in kinds.indices) {
            val spot = V3(ox, oy, oz).add(fwd, 22.0).add(right, (i - kinds.size / 2.0) * 8.0)
            val dir = spot.norm()
            val h = world.height(dir.x, dir.y, dir.z, 1.2f).toDouble()
            val x = dir.x * (R + h); val y = dir.y * (R + h); val z = dir.z * (R + h)
            val arr = FloatArray(INST)
            arr[0] = (x - ox).toFloat(); arr[1] = (y - oy).toFloat(); arr[2] = (z - oz).toFloat(); arr[3] = 1.3f
            arr[4] = dir.x.toFloat(); arr[5] = dir.y.toFloat(); arr[6] = dir.z.toFloat(); arr[7] = 0f
            arr[8] = tint[0]; arr[9] = tint[1]; arr[10] = tint[2]
            data[kinds[i]] = arr
            n[kinds[i]] = 1
        }
        done = Set(ox, oy, oz, data, n)
        hold = true
    }

    fun clearLine() { hold = false; lastX = Double.NaN }

    // ---- Where things grow (background thread) ----

    private fun place(cx: Double, cy: Double, cz: Double, sx: Double, sy: Double, sz: Double, grassToo: Boolean): Set {
        val R = body.R
        val l = sqrt(cx * cx + cy * cy + cz * cz)
        val ux = cx / l; val uy = cy / l; val uz = cz / l
        val oh = world.height(ux, uy, uz, 2f).toDouble()
        val ox = ux * (R + oh); val oy = uy * (R + oh); val oz = uz * (R + oh)
        val data = Array(FloraModel.COUNT) { FloatArray(256 * INST) }
        val counts = IntArray(FloraModel.COUNT)
        // Which cube face we're over, and where on it
        val ax = abs(ux); val ay = abs(uy); val az = abs(uz)
        val axis = if (ax >= ay && ax >= az) 0 else if (ay >= az) 1 else 2
        val m = when (axis) { 0 -> ux; 1 -> uy; else -> uz }
        val face = axis * 2 + (if (m < 0) 1 else 0)
        val am = abs(m)
        val pu = (if (axis == 0) uy else ux) / am
        val pv = (if (axis == 2) uy else uz) / am
        val sg = if (m < 0) -1.0 else 1.0
        val treeLine = spec.maxHeight * spec.snowLine * 0.9
        val shipX = sx; val shipY = sy; val shipZ = sz
        // Pods, outposts, wrecks and monoliths stand in clearings
        val clearings = ArrayList<Place>()
        try { Places.near(body, V3(cx, cy, cz), clearings, TREE_REACH + 30.0) } catch (_: Exception) { clearings.clear() }

        fun add(kind: Int, x: Double, y: Double, z: Double, upx: Double, upy: Double, upz: Double, scale: Float, turn: Float, tint: FloatArray, vary: Float) {
            var arr = data[kind]
            val n = counts[kind]
            if ((n + 1) * INST > arr.size) { arr = arr.copyOf(arr.size * 2); data[kind] = arr }
            val o = n * INST
            arr[o] = (x - ox).toFloat(); arr[o + 1] = (y - oy).toFloat(); arr[o + 2] = (z - oz).toFloat(); arr[o + 3] = scale
            arr[o + 4] = upx.toFloat(); arr[o + 5] = upy.toFloat(); arr[o + 6] = upz.toFloat(); arr[o + 7] = turn
            arr[o + 8] = tint[0] * vary; arr[o + 9] = tint[1] * (0.9f + 0.1f * vary); arr[o + 10] = tint[2] * vary
            counts[kind] = n + 1
        }

        // One ring of cells: [cell] metres apart out to [reach]; [pick] says what (if anything) grows in a cell
        fun ring(layer: Long, cell: Double, reach: Double, pick: (h01: Double, dens: Float) -> Int, sizeLo: Float, sizeHi: Float, slopeMax: Double, clear: Double) {
            val cs = cell / R
            val iu0 = floor(pu / cs).toInt(); val iv0 = floor(pv / cs).toInt()
            val span = (reach / cell).toInt() + 1
            for (du in -span..span) for (dv in -span..span) {
                val iu = iu0 + du; val iv = iv0 + dv
                val key = (layer shl 58) xor (face.toLong() shl 52) xor ((iu + (1 shl 23)).toLong() shl 26) xor (iv + (1 shl 23)).toLong()
                val h0 = Trade.hash01(spec.seed xor key)
                val u = (iu + 0.1 + 0.8 * Trade.hash01(spec.seed + key * 3 + 1)) * cs
                val v = (iv + 0.1 + 0.8 * Trade.hash01(spec.seed + key * 5 + 2)) * cs
                var dx: Double; var dy: Double; var dz: Double
                when (axis) { 0 -> { dx = sg; dy = u; dz = v }; 1 -> { dx = u; dy = sg; dz = v }; else -> { dx = u; dy = v; dz = sg } }
                val dl = sqrt(dx * dx + dy * dy + dz * dz); dx /= dl; dy /= dl; dz /= dl
                // Near enough? (measured on the sphere)
                val ex = dx * R - ux * R; val ey = dy * R - uy * R; val ez = dz * R - uz * R
                if (ex * ex + ey * ey + ez * ez > reach * reach) continue
                val dens = (density.fbm((dx * R / 420).toFloat(), (dy * R / 420).toFloat(), (dz * R / 420).toFloat(), 3f) * 1.6f + 0.5f).coerceIn(0f, 1f)
                val kind = pick(h0, dens)
                if (kind < 0) continue
                val h = world.height(dx, dy, dz, 1.2f).toDouble()
                if (world.hasSea && h < world.sea + 0.4) continue
                if (kind != FloraModel.ROCK && h > treeLine) continue
                val px = dx * (R + h); val py = dy * (R + h); val pz = dz * (R + h)
                if (!shipX.isNaN()) {
                    val qx = px - shipX; val qy = py - shipY; val qz = pz - shipZ
                    if (qx * qx + qy * qy + qz * qz < clear * clear) continue
                }
                if (clearings.isNotEmpty() && clearings.any { c ->
                        val qx = px - c.local.x; val qy = py - c.local.y; val qz = pz - c.local.z
                        val cr = Places.CLEAR[c.kind]
                        qx * qx + qy * qy + qz * qz < cr * cr }) continue
                if (slopeMax < 9.0) {
                    // How steep: the ground a few metres off to two sides
                    val step = 2.5 / R
                    var tx = -dy; var ty = dx; var tz = 0.0
                    if (abs(dz) > 0.9) { tx = 0.0; ty = -dz; tz = dy }
                    val tl = sqrt(tx * tx + ty * ty + tz * tz); tx /= tl; ty /= tl; tz /= tl
                    val bx = dy * tz - dz * ty; val by = dz * tx - dx * tz; val bz = dx * ty - dy * tx
                    val h1 = world.height(dx + tx * step, dy + ty * step, dz + tz * step, 1.2f)
                    val h2 = world.height(dx + bx * step, dy + by * step, dz + bz * step, 1.2f)
                    val sl = sqrt((h1 - h) * (h1 - h) + (h2 - h) * (h2 - h)) / 2.5
                    if (sl > slopeMax) continue
                }
                val r2 = Trade.hash01(spec.seed + key * 7 + 3)
                val scale = sizeLo + (sizeHi - sizeLo) * r2.toFloat()
                val turn = (Trade.hash01(spec.seed + key * 11 + 4) * 6.283).toFloat()
                val vary = (0.82 + 0.36 * Trade.hash01(spec.seed + key * 13 + 5)).toFloat()
                // Trees far off use their simpler shapes
                val far = (ex * ex + ey * ey + ez * ez) > NEAR_TREES * NEAR_TREES
                val k = if (far) FloraModel.farOf(kind) else kind
                // (sunk a little, so nothing floats on a slope)
                add(k, px - dx * 0.15 * scale, py - dy * 0.15 * scale, pz - dz * 0.15 * scale, dx, dy, dz, scale, turn, tints[kind], vary)
            }
        }

        val fl = flora
        if (fl != null) {
            ring(1, 13.0, TREE_REACH, { h0, dens -> if (h0 < dens * fl.forest * 0.85) fl.trees[((h0 * 997).toInt()) % fl.trees.size] else -1 }, 0.75f, 1.35f, 0.6, 12.0)
            ring(2, 6.5, 150.0 * reach, { h0, dens -> if (h0 < 0.12 + dens * 0.3) fl.shrubs[((h0 * 991).toInt()) % fl.shrubs.size] else -1 }, 0.5f, 1.2f, 0.75, 7.0)
            if (fl.grass && grassToo) ring(3, 1.9, 42.0 * reach, { h0, dens -> if (h0 < 0.25 + dens * 0.5) FloraModel.GRASS else -1 }, 0.8f, 1.5f, 1.2, 5.0)
        }
        // Loose rocks on every world with ground
        ring(4, 11.0, 220.0, { h0, _ -> if (h0 < 0.09) FloraModel.ROCK else -1 }, 0.35f, 2.2f, 99.0, 8.0)
        return Set(ox, oy, oz, data, counts)
    }

    private val tints = Array(FloraModel.COUNT) { FloraModel.tint(spec, it) }

    companion object {
        /** Floats per plant: position (3) and size, up (3) and turn, tint (3). */
        /** How far out bushes and grass grow (the graphics setting: 1, or more on Ultra). */
        @Volatile var reach = 1.0
        const val INST = 11
        /** How far the camera moves before a new set; the highest it can be and still see them. */
        const val STEP = 22.0
        const val MAX_ALT = 1500.0
        const val TREE_REACH = 420.0
        /** Trees nearer than this use their full shapes; further off, the simplified ones (the same shapes, coarser). */
        const val NEAR_TREES = 110.0

        private val pool = Executors.newSingleThreadExecutor { r -> Thread(r, "foliage").apply { isDaemon = true; priority = Thread.MIN_PRIORITY + 1 } }
    }
}
