package com.wanderstar.app

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.Executors
import java.util.concurrent.ThreadFactory
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.PI
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * A planet's ground as a cube blown up into a sphere, each face a tree of square patches that split into four
 * finer ones as the camera comes near and join again as it leaves, so the same planet can be seen whole from
 * space and walked on, with no loading in between. Patches are built on worker threads.
 */
class Terrain(val world: World, private val gpu: Gpu, private val sun: V3) {
    /** Handed patches to put on (and take off) the graphics card; only ever called on the drawing thread. */
    interface Gpu {
        fun upload(c: Chunk): Boolean
        fun free(c: Chunk)
    }

    val R = world.R
    val maxLevel: Int = max(4, (ln(R * PI / 2 / N / 1.1) / ln(2.0)).toInt())

    /** Pixels per radian of view (screen height over field of view), set each frame. */
    private var pxPerRad = 700.0
    private val roots = Array(6) { Chunk(this, it, 0, 0, 0, null) }
    private var frame = 0L
    private val inFlight = AtomicInteger(0)
    val drawList = ArrayList<Chunk>(512)
    private val wanted = ArrayList<Chunk>(256)
    @Volatile private var disposed = false
    var built = 0; private set

    /** Patches drawn last frame, and those still being built (for the graphics menu and the checks). */
    val pending get() = inFlight.get() + wanted.size

    /**
     * Picks this frame's patches for a camera at (cx, cy, cz) relative to the planet's centre, with [planes]
     * (6 x 4, planet-relative) to skip what's off screen (null: keep everything). [uploads] patches at most go
     * onto the graphics card this frame; what's left of that allowance is returned.
     */
    fun update(cx: Double, cy: Double, cz: Double, planes: DoubleArray?, uploads: Int, pixelsPerRadian: Double): Int {
        frame++
        pxPerRad = pixelsPerRadian
        drawList.clear(); wanted.clear()
        var budget = uploads
        val camR = sqrt(cx * cx + cy * cy + cz * cz)
        val horizonR = lowestR
        for (root in roots) budget = visit(root, cx, cy, cz, camR, horizonR, planes, budget)
        // Start building the nearest wanted patches first
        if (wanted.isNotEmpty() && !disposed) {
            // (changed ground first, so what you dig shows at once)
            wanted.sortBy { (if (it.ready) -1e12 else 0.0) + it.level * 1e9 + it.dist }
            for (c in wanted) {
                if (inFlight.get() >= MAX_IN_FLIGHT) break
                if (c.building) continue
                c.building = true
                inFlight.incrementAndGet()
                pool.execute {
                    try { if (!disposed) build(c) } finally { c.building = false; inFlight.decrementAndGet() }
                }
            }
        }
        // Every so often, let go of patches nobody has needed for a while
        if (frame % 60 == 0L) for (root in roots) prune(root)
        return budget
    }

    /** No ground anywhere on the planet is lower than this (for hiding what's round the curve). */
    private val lowestR = R + (if (world.hasSea) world.sea.toDouble()
        else -(world.spec.continentAmp + world.spec.craterAmp + world.spec.detailAmp).toDouble() * 1.2)

    private fun visit(c: Chunk, cx: Double, cy: Double, cz: Double, camR: Double, horizonR: Double, planes: DoubleArray?, budget0: Int): Int {
        var budget = budget0
        c.lastUsed = frame
        // A patch built again (the ground changed): swap the new one in
        val f = c.fresh
        if (f != null) {
            if (!c.uploaded) settle(c)
            else if (budget > 0) { gpu.free(c); settle(c); if (gpu.upload(c)) budget-- }
        }
        val dx = c.ex - cx; val dy = c.ey - cy; val dz = c.ez - cz
        val d = max(0.0, sqrt(dx * dx + dy * dy + dz * dz) - c.radiusGuess)
        c.dist = d
        // Off screen or round the far side of the planet: nothing to draw here or below
        if (c.ready && planes != null && !inFrustum(c, planes)) return budget
        if (c.ready && hiddenByHorizon(c, cx, cy, cz, camR, horizonR)) return budget
        val split = (c.level < maxLevel || (c.level < maxLevel + EXTRA && changedNear(c))) && c.size / N * pxPerRad > maxError * max(d, 1.0)
        if (split) {
            if (c.kids == null) c.kids = Array(4) { k -> Chunk(this, c.face, c.level + 1, c.i * 2 + (k and 1), c.j * 2 + (k shr 1), c) }
            val kids = c.kids!!
            var allReady = true
            for (k in kids) {
                if (!k.uploaded) settle(k)
                if (!k.ready) { allReady = false; k.lastUsed = frame; k.dist = d; if (!k.building) wanted.add(k) }
                else if (!k.uploaded) {
                    if (budget > 0 && gpu.upload(k)) budget-- else allReady = false
                }
            }
            if (allReady) {
                for (k in kids) budget = visit(k, cx, cy, cz, camR, horizonR, planes, budget)
                return budget
            }
        }
        // Draw this patch itself (building and uploading it first if need be)
        if (!c.ready) { if (!c.building) wanted.add(c); return budget }
        if (!c.uploaded) { if (budget > 0 && gpu.upload(c)) budget-- else return budget }
        if (c.builtGen != c.gen && !c.building) wanted.add(c)
        drawList.add(c)
        return budget
    }

    /** Ground's been dug or built near this patch (so it's worth finer patches, to show the changes smoothly). */
    private fun changedNear(c: Chunk): Boolean {
        val ed = world.edits ?: return false
        if (ed.count == 0) return false
        val l = sqrt(c.cx * c.cx + c.cy * c.cy + c.cz * c.cz)
        return ed.near(c.cx / l, c.cy / l, c.cz / l, c.size * 0.8 / R)
    }

    /** Takes a freshly built patch's vertices and reach (drawing thread, with nothing of it on the graphics card). */
    private fun settle(c: Chunk) {
        val f = c.fresh ?: return
        c.fresh = null
        c.cx = f.cx; c.cy = f.cy; c.cz = f.cz
        c.bound = f.bound; c.minR = f.minR; c.maxR = f.maxR
        c.data = f.data
    }

    /**
     * The ground changed within [r] metres of (x, y, z) (planet-relative): every patch fine enough to show it
     * and close enough to be touched by it is built again (the old one stays drawn until the new one's ready).
     */
    fun touch(x: Double, y: Double, z: Double, r: Double) {
        for (root in roots) touchIn(root, x, y, z, r)
    }

    private fun touchIn(c: Chunk, x: Double, y: Double, z: Double, r: Double) {
        val dx = c.cx - x; val dy = c.cy - y; val dz = c.cz - z
        val spacing = c.size / N
        if (sqrt(dx * dx + dy * dy + dz * dz) > c.bound + r + spacing * 2) return
        if (spacing * 2.2 < Edits.DETAIL) c.gen++
        c.kids?.forEach { touchIn(it, x, y, z, r) }
    }

    private fun inFrustum(c: Chunk, p: DoubleArray): Boolean {
        for (k in 0 until 6) {
            val o = k * 4
            if (p[o] * c.cx + p[o + 1] * c.cy + p[o + 2] * c.cz + p[o + 3] < -c.bound) return false
        }
        return true
    }

    /** True when the whole patch is round the curve of the planet from the camera. */
    private fun hiddenByHorizon(c: Chunk, cx: Double, cy: Double, cz: Double, camR: Double, r: Double): Boolean {
        if (camR <= r) return false
        val dh = sqrt(camR * camR - r * r)
        // The patch's highest point
        val cl = sqrt(c.cx * c.cx + c.cy * c.cy + c.cz * c.cz)
        val qx = c.cx / cl * c.maxR; val qy = c.cy / cl * c.maxR; val qz = c.cz / cl * c.maxR
        val dp = sqrt(max(0.0, c.maxR * c.maxR - r * r))
        val ddx = qx - cx; val ddy = qy - cy; val ddz = qz - cz
        return sqrt(ddx * ddx + ddy * ddy + ddz * ddz) > dh + dp + c.bound
    }

    private fun prune(c: Chunk) {
        val kids = c.kids ?: return
        if (frame - c.lastUsed > 90 || kids.all { frame - it.lastUsed > 90 }) {
            for (k in kids) freeAll(k)
            c.kids = null
        } else for (k in kids) prune(k)
    }

    private fun freeAll(c: Chunk) {
        c.kids?.forEach { freeAll(it) }
        c.kids = null
        if (c.uploaded) gpu.free(c)
        c.data = null
        c.fresh = null
        c.dead = true
    }

    /** The graphics card lost everything (the app was put away): forget the handles, so patches get built again. */
    fun lostGpu() {
        fun walk(c: Chunk) { c.vbo = 0; c.vao = 0; c.kids?.forEach { walk(it) } }
        for (r in roots) walk(r)
    }

    /** Takes everything off the graphics card (drawing thread) and stops building. */
    fun dispose() {
        disposed = true
        for (r in roots) freeAll(r)
    }

    /** Builds a patch's vertices: positions, normals, colours and water depth. Runs on a worker thread. */
    private fun build(c: Chunk) {
        if (c.dead) return
        val gen = c.gen
        val n = N
        val g = n + 3                       // the grid plus a ring outside it, for normals that match the neighbours
        val px = DoubleArray(g * g); val py = DoubleArray(g * g); val pz = DoubleArray(g * g)
        val dirs = DoubleArray(g * g * 3)
        val hs = FloatArray(g * g)
        val span = 2.0 / (1 shl c.level)
        val a0 = -1.0 + c.i * span; val b0 = -1.0 + c.j * span
        val minWave = (c.size / n * 2.2).toFloat()
        val sea = world.sea; val hasSea = world.hasSea
        val d = DoubleArray(3)
        for (jj in 0 until g) for (ii in 0 until g) {
            val a = a0 + (ii - 1) * span / n; val b = b0 + (jj - 1) * span / n
            cubeToSphere(c.face, a, b, d)
            val h = world.height(d[0], d[1], d[2], minWave)
            val k = ii + jj * g
            hs[k] = h
            val rr = R + (if (hasSea) max(h, sea) else h)
            px[k] = d[0] * rr; py[k] = d[1] * rr; pz[k] = d[2] * rr
            dirs[k * 3] = d[0]; dirs[k * 3 + 1] = d[1]; dirs[k * 3 + 2] = d[2]
        }
        val mid = (n / 2 + 1) + (n / 2 + 1) * g
        val ox = px[mid]; val oy = py[mid]; val oz = pz[mid]
        val buf = ByteBuffer.allocateDirect(VERTS * STRIDE).order(ByteOrder.nativeOrder())
        var bound = 0.0; var minR = Double.MAX_VALUE; var maxR = 0.0
        val col = FloatArray(4)
        // The hills' shadows, worked out at every other vertex and blended between (they're soft anyway)
        val hn = n / 2 + 1
        val shade = FloatArray(hn * hn)
        for (jj in 0 until hn) for (ii in 0 until hn) {
            val k = (ii * 2 + 1) + (jj * 2 + 1) * g
            shade[ii + jj * hn] = if (hasSea && hs[k] < sea) 1f
                else sunlight(px[k], py[k], pz[k], dirs[k * 3], dirs[k * 3 + 1], dirs[k * 3 + 2], c.size / n).toFloat()
        }
        val skirt = c.size * 0.04 + 3.0
        for (pass in 0..1) for (j in 0..n) for (i in 0..n) {
            val onEdge = i == 0 || j == 0 || i == n || j == n
            if (pass == 1 && !onEdge) continue
            val k = (i + 1) + (j + 1) * g
            val dx = dirs[k * 3]; val dy = dirs[k * 3 + 1]; val dz = dirs[k * 3 + 2]
            // Normal from the four neighbours
            val kl = k - 1; val kr = k + 1; val kd = k - g; val ku = k + g
            val ux = px[kr] - px[kl]; val uy = py[kr] - py[kl]; val uz = pz[kr] - pz[kl]
            val vx = px[ku] - px[kd]; val vy = py[ku] - py[kd]; val vz = pz[ku] - pz[kd]
            var nx = uy * vz - uz * vy; var ny = uz * vx - ux * vz; var nz = ux * vy - uy * vx
            val nl = sqrt(nx * nx + ny * ny + nz * nz)
            if (nl > 0) { nx /= nl; ny /= nl; nz /= nl } else { nx = dx; ny = dy; nz = dz }
            val h = hs[k]
            val water = hasSea && h < sea
            if (water) { nx = dx; ny = dy; nz = dz }
            val slope = (1.0 - (nx * dx + ny * dy + nz * dz)).toFloat().coerceIn(0f, 1f) * 1.6f
            if (pass == 0) {
                val r = sqrt(px[k] * px[k] + py[k] * py[k] + pz[k] * pz[k])
                minR = min(minR, r); maxR = max(maxR, r)
                val ex = px[k] - ox; val ey = py[k] - oy; val ez = pz[k] - oz
                bound = max(bound, sqrt(ex * ex + ey * ey + ez * ez))
            }
            world.surface(dx, dy, dz, h, if (water) 0f else slope, col, minWave)
            var sx = px[k]; var sy = py[k]; var sz = pz[k]
            if (pass == 1) { sx -= dx * skirt; sy -= dy * skirt; sz -= dz * skirt }
            buf.putFloat((sx - ox).toFloat()); buf.putFloat((sy - oy).toFloat()); buf.putFloat((sz - oz).toFloat())
            buf.put(snorm(nx)); buf.put(snorm(ny)); buf.put(snorm(nz))
            val sh = if (water || pass == 1) 1f else {
                val fi = i * 0.5f; val fj = j * 0.5f
                val i0 = minOf(fi.toInt(), hn - 2); val j0 = minOf(fj.toInt(), hn - 2)
                val ti = fi - i0; val tj = fj - j0
                val a0 = shade[i0 + j0 * hn] + (shade[i0 + 1 + j0 * hn] - shade[i0 + j0 * hn]) * ti
                val a1 = shade[i0 + (j0 + 1) * hn] + (shade[i0 + 1 + (j0 + 1) * hn] - shade[i0 + (j0 + 1) * hn]) * ti
                a0 + (a1 - a0) * tj
            }
            buf.put(snorm(sh.toDouble()))
            buf.put(unorm(sqrt(col[0].coerceIn(0f, 1f)))); buf.put(unorm(sqrt(col[1].coerceIn(0f, 1f))))
            buf.put(unorm(sqrt(col[2].coerceIn(0f, 1f)))); buf.put(unorm(col[3]))
            buf.putFloat(sea - h)                 // (below zero on land, so the shore can be found between vertices)
            buf.putFloat(h - sea)
        }
        buf.flip()
        // (handed over whole, for the drawing thread to take when it's ready)
        c.fresh = Fresh(buf, ox, oy, oz, bound + skirt, minR - skirt, maxR)
        c.builtGen = gen
        built++
    }

    /**
     * How much of the sun's disc a point of ground sees past the hills toward it (0 in shadow .. 1), worked out
     * by stepping toward the sun and checking the ground's height under each step; soft at the edges.
     */
    private fun sunlight(x: Double, y: Double, z: Double, nx: Double, ny: Double, nz: Double, spacing: Double): Double {
        val sx = sun.x; val sy = sun.y; val sz = sun.z
        val r0 = sqrt(x * x + y * y + z * z)
        // Already facing away from the sun, or the sun below the horizon here: the shader shades that itself
        if ((x * sx + y * sy + z * sz) / r0 < -0.05) return 1.0
        if (nx * sx + ny * sy + nz * sz <= 0.0) return 1.0
        var vis = 1.0
        // (only hills a few squares across or more cast shadows here: single bumps would just speckle the ground)
        var d = max(4.0, spacing * 2.5)
        val maxD = min(R * 0.35, spacing * 600)
        while (d < maxD) {
            val px = x + sx * d; val py = y + sy * d; val pz = z + sz * d
            val r = sqrt(px * px + py * py + pz * pz)
            if (r > R + world.spec.maxHeight * 1.05) break
            val g = R + world.height(px / r, py / r, pz / r, max(d * 0.5, spacing * 3).toFloat())
            // How far above the ground the ray passes, against how far along it is (the sun's disc is about a degree)
            val clear = (r - g) / (d * 0.035)
            vis = min(vis, clear)
            if (vis <= 0.0) return 0.0
            d *= 2.1
        }
        return vis.coerceIn(0.0, 1.0)
    }

    private fun snorm(v: Double): Byte = (v * 127.0).toInt().coerceIn(-127, 127).toByte()
    private fun unorm(v: Float): Byte = (v * 255f + 0.5f).toInt().coerceIn(0, 255).toByte()

    companion object {
        /** Patches split when their squares would look bigger than this many pixels (less: finer ground, more work). */
        @Volatile var maxError = 3.5
        /** Squares along each side of a patch. */
        const val N = 32
        /** Bytes per vertex: position (3 floats), normal + sunlight past the hills (4 bytes), colour + rockiness (4 bytes), water depth, height above sea. */
        const val STRIDE = 12 + 4 + 4 + 8
        private const val MAX_IN_FLIGHT = 6
        /** Levels of finer patches allowed where the ground's been changed. */
        private const val EXTRA = 2

        /** Vertex count of a patch: the grid, then a skirt vertex under each edge vertex (in the order the builder writes them). */
        const val VERTS = (N + 1) * (N + 1) + 4 * N

        /** Triangle indices shared by every patch: the grid, then the skirts (both ways round, so they show from either side). */
        val INDICES: ShortArray by lazy {
            val list = ArrayList<Short>()
            val n = N
            fun v(i: Int, j: Int) = (i + j * (n + 1)).toShort()
            for (j in 0 until n) for (i in 0 until n) {
                list.add(v(i, j)); list.add(v(i + 1, j)); list.add(v(i, j + 1))
                list.add(v(i + 1, j)); list.add(v(i + 1, j + 1)); list.add(v(i, j + 1))
            }
            // The skirt vertices were written in the same row-by-row order as the edge vertices they hang from
            val edgeOrder = ArrayList<Int>()
            for (j in 0..n) for (i in 0..n) if (i == 0 || j == 0 || i == n || j == n) edgeOrder.add(i + j * (n + 1))
            val skirtOf = HashMap<Int, Int>()
            for ((k, gi) in edgeOrder.withIndex()) skirtOf[gi] = (n + 1) * (n + 1) + k
            fun quad(a: Int, b: Int) {
                val sa = skirtOf[a]!!; val sb = skirtOf[b]!!
                list.add(a.toShort()); list.add(b.toShort()); list.add(sa.toShort())
                list.add(b.toShort()); list.add(sb.toShort()); list.add(sa.toShort())
                list.add(a.toShort()); list.add(sa.toShort()); list.add(b.toShort())
                list.add(b.toShort()); list.add(sa.toShort()); list.add(sb.toShort())
            }
            for (i in 0 until n) { quad(i, i + 1); quad(i + n * (n + 1), i + 1 + n * (n + 1)) }
            for (j in 0 until n) { quad(j * (n + 1), (j + 1) * (n + 1)); quad(n + j * (n + 1), n + (j + 1) * (n + 1)) }
            list.toShortArray()
        }

        private val pool = Executors.newFixedThreadPool(max(1, min(3, Runtime.getRuntime().availableProcessors() - 1)), ThreadFactory { r ->
            Thread(r, "terrain").apply { isDaemon = true; priority = Thread.NORM_PRIORITY - 1 }
        })

        // Each cube face: its outward direction, then two directions across it (u x v = outward)
        private val FACE = arrayOf(
            doubleArrayOf(1.0, 0.0, 0.0, 0.0, 0.0, -1.0, 0.0, 1.0, 0.0),
            doubleArrayOf(-1.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0, 1.0, 0.0),
            doubleArrayOf(0.0, 1.0, 0.0, 1.0, 0.0, 0.0, 0.0, 0.0, -1.0),
            doubleArrayOf(0.0, -1.0, 0.0, 1.0, 0.0, 0.0, 0.0, 0.0, 1.0),
            doubleArrayOf(0.0, 0.0, 1.0, 1.0, 0.0, 0.0, 0.0, 1.0, 0.0),
            doubleArrayOf(0.0, 0.0, -1.0, -1.0, 0.0, 0.0, 0.0, 1.0, 0.0),
        )

        /** The point (a, b) in -1..1 across cube face [f], moved out onto the unit sphere (evenly spread). */
        fun cubeToSphere(f: Int, a: Double, b: Double, out: DoubleArray) {
            val F = FACE[f]
            val x = F[0] + F[3] * a + F[6] * b
            val y = F[1] + F[4] * a + F[7] * b
            val z = F[2] + F[5] * a + F[8] * b
            val x2 = x * x; val y2 = y * y; val z2 = z * z
            val sx = x * sqrt(max(0.0, 1 - y2 / 2 - z2 / 2 + y2 * z2 / 3))
            val sy = y * sqrt(max(0.0, 1 - z2 / 2 - x2 / 2 + z2 * x2 / 3))
            val sz = z * sqrt(max(0.0, 1 - x2 / 2 - y2 / 2 + x2 * y2 / 3))
            val l = sqrt(sx * sx + sy * sy + sz * sz)
            out[0] = sx / l; out[1] = sy / l; out[2] = sz / l
        }
    }

    /** A patch's newly built vertices and reach, waiting to be taken on the drawing thread. */
    class Fresh(val data: ByteBuffer, val cx: Double, val cy: Double, val cz: Double, val bound: Double, val minR: Double, val maxR: Double)

    /** One square patch of ground (a node of a face's tree). */
    class Chunk(t: Terrain, val face: Int, val level: Int, val i: Int, val j: Int, val parent: Chunk?) {
        /** Size along a side in metres (roughly). */
        val size = t.R * PI / 2 / (1 shl level)
        // Estimated middle (planet-relative) before it's built, for choosing detail
        val ex: Double; val ey: Double; val ez: Double
        val radiusGuess = size * 0.75
        // Measured once built: the middle the vertices are relative to, and the reach of the patch
        var cx = 0.0; var cy = 0.0; var cz = 0.0
        var bound = 0.0; var minR = 0.0; var maxR = 0.0
        @Volatile var data: ByteBuffer? = null
        @Volatile var building = false
        @Volatile var dead = false
        @Volatile var fresh: Fresh? = null
        /** Goes up each time the ground under the patch changes; [builtGen] is the one it was last built for. */
        @Volatile var gen = 0
        @Volatile var builtGen = 0
        var kids: Array<Chunk>? = null
        var lastUsed = 0L
        var dist = 0.0
        /** The graphics card's handles for this patch (set by the renderer). */
        var vbo = 0; var vao = 0
        /** Built (and maybe already on the graphics card, its vertices let go of here). */
        val ready get() = data != null || vbo != 0 || fresh != null
        val uploaded get() = vbo != 0

        init {
            val span = 2.0 / (1 shl level)
            val d = DoubleArray(3)
            cubeToSphere(face, -1.0 + (i + 0.5) * span, -1.0 + (j + 0.5) * span, d)
            val r = t.R + t.world.spec.maxHeight * 0.3
            ex = d[0] * r; ey = d[1] * r; ez = d[2] * r
            cx = ex; cy = ey; cz = ez
            maxR = t.R + t.world.spec.maxHeight
            bound = size
        }
    }
}
