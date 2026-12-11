package com.palmline.app

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Something solid to bump into: a box on the ground (x0..x1, z0..z1, up to height h). */
class Solid(val x0: Float, val z0: Float, val x1: Float, val z1: Float, val h: Float)

/**
 * The city: a grid of blocks by the sea. Each block has a raised sidewalk round its edge and buildings on lots inside
 * (pastel stucco low-rises, glass towers, brick), palms and street lamps along the curbs, cars parked at the kerb.
 * Roads run between the blocks (their markings are drawn by the shader from where each point is); beyond the city
 * there's a beach and the sea.
 */
class City(seed: Long) {
    val meshes = ArrayList<Mesh>()
    val solids = ArrayList<Solid>()
    private var cur = Mesh()
    private val rng = Rng(seed)

    /** How high the ground is at (x, z): the sidewalks and lots are a kerb above the road. */
    fun ground(x: Double, z: Double): Double {
        if (abs(x) > HALF + ROAD || abs(z) > HALF + ROAD) return if (abs(x) > BEACH || abs(z) > BEACH) -0.35 else 0.0
        val qx = posMod(x, PITCH); val qz = posMod(z, PITCH)
        return if (qx > ROAD && qz > ROAD) CURB else 0.0
    }

    private fun posMod(a: Double, b: Double): Double { val m = a % b; return if (m < 0) m + b else m }

    private fun mesh(): Mesh {
        if (cur.vertices > Mesh.MAX_VERTS - 2500) { meshes.add(cur); cur = Mesh() }
        return cur
    }

    init {
        val asphalt = Mat(Mat.lin(0.3f, 0.3f, 0.32f), 0f, 0.85f, 3f)
        val pave = Mat(Mat.lin(0.78f, 0.75f, 0.7f), 0f, 0.8f, 4f)
        val kerb = Mat(Mat.lin(0.82f, 0.8f, 0.76f), 0f, 0.7f)
        val sand = Mat(Mat.lin(0.93f, 0.82f, 0.62f), 0f, 0.95f)
        val sea = Mat(Mat.lin(0.05f, 0.25f, 0.33f), 0f, 0.05f, 7f)
        // The roads under everything in the city, the beach round it, the sea beyond
        val h = (HALF + ROAD).toFloat()
        mesh().quad(floatArrayOf(-h, 0f, h), floatArrayOf(h, 0f, h), floatArrayOf(h, 0f, -h), floatArrayOf(-h, 0f, -h), asphalt)
        val b = BEACH.toFloat()
        for ((x0, z0, x1, z1) in listOf(floatArrayOf(-b, h, b, b), floatArrayOf(-b, -b, b, -h), floatArrayOf(-b, -h, -h, h), floatArrayOf(h, -h, b, h)))
            mesh().quad(floatArrayOf(x0, -0.01f, z1), floatArrayOf(x1, -0.01f, z1), floatArrayOf(x1, -0.01f, z0), floatArrayOf(x0, -0.01f, z0), sand)
        val far = 3000f
        for ((x0, z0, x1, z1) in listOf(floatArrayOf(-far, b, far, far), floatArrayOf(-far, -far, far, -b), floatArrayOf(-far, -b, -b, b), floatArrayOf(b, -b, far, b)))
            mesh().quad(floatArrayOf(x0, -0.35f, z1), floatArrayOf(x1, -0.35f, z1), floatArrayOf(x1, -0.35f, z0), floatArrayOf(x0, -0.35f, z0), sea)
        // The blocks
        for (i in 0 until BLOCKS) for (j in 0 until BLOCKS) {
            val x0 = (-HALF + ROAD / 2 + i * PITCH).toFloat() + ROAD.toFloat() / 2
            val z0 = (-HALF + ROAD / 2 + j * PITCH).toFloat() + ROAD.toFloat() / 2
            val x1 = x0 + BLOCK.toFloat(); val z1 = z0 + BLOCK.toFloat()
            val c = CURB.toFloat()
            mesh().box(x0, -0.05f, z0, x1, c, z1, kerb, top = pave)
            block(x0, z0, x1, z1)
        }
        meshes.add(cur)
    }

    /** One block: lots with buildings inside the sidewalk ring, palms and lamps along the kerb, cars parked beside it. */
    private fun block(x0: Float, z0: Float, x1: Float, z1: Float) {
        val walk = 4.5f
        val ix0 = x0 + walk; val iz0 = z0 + walk; val ix1 = x1 - walk; val iz1 = z1 - walk
        // Split into two to four lots
        val lots = ArrayList<FloatArray>()
        if (rng.chance(0.3f)) lots.add(floatArrayOf(ix0, iz0, ix1, iz1))
        else {
            val sx = ix0 + (ix1 - ix0) * rng.range(0.4f, 0.6f)
            val sz = iz0 + (iz1 - iz0) * rng.range(0.4f, 0.6f)
            if (rng.chance(0.5f)) { lots.add(floatArrayOf(ix0, iz0, sx, sz)); lots.add(floatArrayOf(sx, iz0, ix1, sz)); lots.add(floatArrayOf(ix0, sz, sx, iz1)); lots.add(floatArrayOf(sx, sz, ix1, iz1)) }
            else { lots.add(floatArrayOf(ix0, iz0, sx, iz1)); lots.add(floatArrayOf(sx, iz0, ix1, iz1)) }
        }
        val cx = (x0 + x1) / 2; val cz = (z0 + z1) / 2
        val central = 1f - (kotlin.math.sqrt(cx * cx + cz * cz) / HALF.toFloat()).coerceIn(0f, 1f)
        for (l in lots) building(l[0] + 0.8f, l[1] + 0.8f, l[2] - 0.8f, l[3] - 0.8f, central)
        // Palms and lamps along each side
        val c = CURB.toFloat()
        var t = 6f
        while (t < BLOCK - 4) {
            for ((px, pz) in listOf(x0 + t to z0 + 1.6f, x0 + t to z1 - 1.6f, x0 + 1.6f to z0 + t, x1 - 1.6f to z0 + t)) {
                if (rng.chance(0.75f)) palm(px, c, pz)
            }
            t += 11f + rng.range(0f, 4f)
        }
        for ((px, pz) in listOf(x0 + 1.2f to z0 + 1.2f, x1 - 1.2f to z1 - 1.2f, x0 + 1.2f to z1 - 1.2f, x1 - 1.2f to z0 + 1.2f)) lamp(px, c, pz)
        // Cars parked at the kerb on two sides
        var u = 7f
        while (u < BLOCK - 6) {
            if (rng.chance(0.35f)) car(x0 + u, z0 - 2.2f, true)
            if (rng.chance(0.35f)) car(x1 + 2.2f, z0 + u, false)
            u += 6.5f
        }
    }

    private fun building(x0: Float, z0: Float, x1: Float, z1: Float, central: Float) {
        val c = CURB.toFloat()
        val style = rng.int(10)
        val tall = rng.f() * rng.f()
        val height: Float
        val wall: Mat
        when {
            style < 4 -> {
                // Pastel stucco: low to mid-rise
                val pal = arrayOf(floatArrayOf(0.98f, 0.82f, 0.78f), floatArrayOf(0.72f, 0.9f, 0.86f), floatArrayOf(0.98f, 0.93f, 0.75f), floatArrayOf(0.85f, 0.8f, 0.95f), floatArrayOf(0.96f, 0.96f, 0.93f))
                val p = pal[rng.int(pal.size)]
                wall = Mat(Mat.lin(p[0], p[1], p[2]), 0f, 0.85f, 1f)
                height = 7f + 17f * tall + 10f * central
            }
            style < 7 -> {
                // Glass tower
                val tint = if (rng.chance(0.5f)) floatArrayOf(0.3f, 0.45f, 0.5f) else floatArrayOf(0.35f, 0.38f, 0.42f)
                wall = Mat(Mat.lin(tint[0], tint[1], tint[2]), 0.2f, 0.25f, 2f)
                height = 28f + 55f * tall + 35f * central
            }
            else -> {
                // Brick and concrete
                val br = if (rng.chance(0.5f)) floatArrayOf(0.62f, 0.38f, 0.3f) else floatArrayOf(0.7f, 0.68f, 0.64f)
                wall = Mat(Mat.lin(br[0], br[1], br[2]), 0f, 0.9f, 1f)
                height = 12f + 22f * tall + 12f * central
            }
        }
        val h = (c + height)
        val roof = Mat(Mat.lin(0.45f, 0.44f, 0.42f), 0f, 0.9f)
        mesh().box(x0, c, z0, x1, h, z1, wall, top = roof)
        solids.add(Solid(x0, z0, x1, z1, h))
        // A parapet round the roof, and the things that sit up there
        val trim = Mat(Mat.lin(0.9f, 0.88f, 0.84f), 0f, 0.7f)
        mesh().box(x0 - 0.15f, h, z0 - 0.15f, x1 + 0.15f, h + 0.7f, z0 + 0.25f, trim)
        mesh().box(x0 - 0.15f, h, z1 - 0.25f, x1 + 0.15f, h + 0.7f, z1 + 0.15f, trim)
        mesh().box(x0 - 0.15f, h, z0, x0 + 0.25f, h + 0.7f, z1, trim)
        mesh().box(x1 - 0.25f, h, z0, x1 + 0.15f, h + 0.7f, z1, trim)
        val metalBox = Mat(Mat.lin(0.6f, 0.62f, 0.64f), 0.7f, 0.4f)
        repeat(1 + rng.int(3)) {
            val bx = rng.range(x0 + 1.5f, max(x0 + 1.6f, x1 - 4f)); val bz = rng.range(z0 + 1.5f, max(z0 + 1.6f, z1 - 4f))
            mesh().box(bx, h, bz, bx + rng.range(1.5f, 3f), h + rng.range(1f, 2.2f), bz + rng.range(1.5f, 3f), metalBox)
        }
        // Stucco low-rises get an awning over the shopfront
        if (style < 4) {
            val aw = Mat(Mat.lin(rng.range(0.6f, 1f), rng.range(0.2f, 0.5f), rng.range(0.2f, 0.4f)), 0f, 0.8f)
            mesh().box(x0 + 1f, c + 3.1f, z0 - 1.4f, x1 - 1f, c + 3.35f, z0, aw)
        }
    }

    /** A palm: a gently curving trunk and a crown of drooping fronds. */
    private fun palm(x: Float, y: Float, z: Float) {
        val m = mesh()
        val bark = Mat(Mat.lin(0.55f, 0.45f, 0.34f), 0f, 0.9f)
        val leaf = Mat(Mat.lin(0.3f, 0.55f, 0.22f), 0f, 0.6f, 6f)
        val hgt = rng.range(7f, 11f)
        val lean = rng.range(0f, 6.28f); val bend = rng.range(0.4f, 1.4f)
        var px = x; var py = y; var pz = z
        val segs = 7
        for (i in 0 until segs) {
            val t1 = (i + 1f) / segs
            val off = bend * t1 * t1
            val nx = x + cos(lean) * off; val nz = z + sin(lean) * off; val ny = y + hgt * t1
            m.tube(px, py, pz, nx, ny, nz, 0.2f - 0.07f * i / segs, 0.2f - 0.07f * (i + 1) / segs, 7, bark, i == segs - 1)
            px = nx; py = ny; pz = nz
        }
        // Fronds: long blades arching out and down, each made of a few bent pieces
        val fronds = 9
        for (k in 0 until fronds) {
            val a = 2 * PI.toFloat() * k / fronds + rng.range(-0.2f, 0.2f)
            val dx = cos(a); val dz = sin(a)
            var ax = px; var ay = py; var az = pz
            val len = rng.range(3.2f, 4.2f)
            val pieces = 5
            for (pIdx in 0 until pieces) {
                val t = (pIdx + 1f) / pieces
                val bx = px + dx * len * t; val bz = pz + dz * len * t
                val by = py + 0.6f * t - 2.2f * t * t
                val w0 = 0.55f * (1f - (pIdx.toFloat() / pieces) * 0.8f); val w1 = 0.55f * (1f - t * 0.8f)
                // (sideways across the blade, and tilted so it's not edge-on from above)
                val sx = -dz; val sz = dx
                m.quad(floatArrayOf(ax - sx * w0, ay, az - sz * w0), floatArrayOf(ax + sx * w0, ay, az + sz * w0),
                    floatArrayOf(bx + sx * w1, by, bz + sz * w1), floatArrayOf(bx - sx * w1, by, bz - sz * w1), leaf)
                ax = bx; ay = by; az = bz
            }
        }
        solids.add(Solid(x - 0.25f, z - 0.25f, x + 0.25f, z + 0.25f, y + hgt))
    }

    private fun lamp(x: Float, y: Float, z: Float) {
        val m = mesh()
        val pole = Mat(Mat.lin(0.25f, 0.27f, 0.28f), 0.8f, 0.35f)
        m.tube(x, y, z, x, y + 7f, z, 0.09f, 0.07f, 8, pole)
        val dx = if (x > 0) 1f else -1f
        m.tube(x, y + 7f, z, x + dx * 1.4f, y + 7.2f, z, 0.05f, 0.05f, 6, pole)
        m.box(x + dx * 1.2f, y + 6.95f, z - 0.18f, x + dx * 1.7f, y + 7.15f, z + 0.18f, pole)
        m.box(x + dx * 1.25f, y + 6.9f, z - 0.14f, x + dx * 1.65f, y + 6.95f, z + 0.14f, Mat(floatArrayOf(1f, 0.85f, 0.6f), 0f, 0.5f, 5f))
        solids.add(Solid(x - 0.15f, z - 0.15f, x + 0.15f, z + 0.15f, y + 7f))
    }

    /** A parked car: a rounded body, a glassy cabin, wheels and lights (along x if [alongX]). */
    private fun car(cx: Float, cz: Float, alongX: Boolean) {
        val m = mesh()
        val paints = arrayOf(floatArrayOf(0.85f, 0.1f, 0.12f), floatArrayOf(0.95f, 0.95f, 0.95f), floatArrayOf(0.25f, 0.27f, 0.3f), floatArrayOf(0.1f, 0.35f, 0.8f), floatArrayOf(0.95f, 0.7f, 0.1f), floatArrayOf(0.2f, 0.75f, 0.7f), floatArrayOf(0.95f, 0.45f, 0.6f), floatArrayOf(0.7f, 0.72f, 0.75f))
        val p = paints[rng.int(paints.size)]
        val paint = Mat(Mat.lin(p[0], p[1], p[2]), 0.55f, 0.28f)
        val glass = Mat(Mat.lin(0.08f, 0.1f, 0.12f), 0f, 0.05f)
        val tyre = Mat(Mat.lin(0.08f, 0.08f, 0.08f), 0f, 0.8f)
        val hl = 2.2f; val hw = 0.92f
        fun bx(a0: Float, y0: Float, b0: Float, a1: Float, y1: Float, b1: Float, mat: Mat) {
            if (alongX) m.box(cx + a0, y0, cz + b0, cx + a1, y1, cz + b1, mat) else m.box(cx + b0, y0, cz + a0, cx + b1, y1, cz + a1, mat)
        }
        bx(-hl, 0.3f, -hw, hl, 0.72f, hw, paint)
        bx(-hl + 0.15f, 0.72f, -hw + 0.04f, hl - 0.1f, 0.86f, hw - 0.04f, paint)
        bx(-1.15f, 0.86f, -hw + 0.1f, 0.95f, 1.0f, hw - 0.1f, glass)
        bx(-1.05f, 1.0f, -hw + 0.14f, 0.75f, 1.3f, hw - 0.14f, glass)
        bx(-1.0f, 1.3f, -hw + 0.16f, 0.7f, 1.38f, hw - 0.16f, paint)
        bx(-hl - 0.04f, 0.3f, -hw + 0.05f, -hl + 0.06f, 0.5f, hw - 0.05f, Mat(Mat.lin(0.15f, 0.15f, 0.16f), 0.3f, 0.5f))
        bx(hl - 0.06f, 0.3f, -hw + 0.05f, hl + 0.04f, 0.5f, hw - 0.05f, Mat(Mat.lin(0.15f, 0.15f, 0.16f), 0.3f, 0.5f))
        bx(hl - 0.05f, 0.62f, -hw + 0.1f, hl + 0.02f, 0.76f, -hw + 0.4f, Mat(floatArrayOf(1f, 0.95f, 0.8f), 0f, 0.4f, 5f))
        bx(hl - 0.05f, 0.62f, hw - 0.4f, hl + 0.02f, 0.76f, hw - 0.1f, Mat(floatArrayOf(1f, 0.95f, 0.8f), 0f, 0.4f, 5f))
        bx(-hl - 0.02f, 0.62f, -hw + 0.1f, -hl + 0.05f, 0.74f, -hw + 0.4f, Mat(floatArrayOf(0.8f, 0.05f, 0.05f), 0f, 0.4f, 5f))
        bx(-hl - 0.02f, 0.62f, hw - 0.4f, -hl + 0.05f, 0.74f, hw - 0.1f, Mat(floatArrayOf(0.8f, 0.05f, 0.05f), 0f, 0.4f, 5f))
        for (wa in floatArrayOf(-1.4f, 1.4f)) for (wb in floatArrayOf(-hw, hw)) {
            val wx = if (alongX) cx + wa else cx + wb; val wz = if (alongX) cz + wb else cz + wa
            if (alongX) m.tube(wx, 0.34f, wz - 0.12f, wx, 0.34f, wz + 0.12f, 0.34f, 0.34f, 12, tyre)
            else m.tube(wx - 0.12f, 0.34f, wz, wx + 0.12f, 0.34f, wz, 0.34f, 0.34f, 12, tyre)
        }
        if (alongX) solids.add(Solid(cx - hl, cz - hw, cx + hl, cz + hw, 1.42f)) else solids.add(Solid(cx - hw, cz - hl, cx + hw, cz + hl, 1.42f))
    }

    companion object {
        const val BLOCKS = 6
        const val BLOCK = 60.0
        const val ROAD = 14.0
        const val PITCH = BLOCK + ROAD
        const val HALF = BLOCKS * PITCH / 2
        const val CURB = 0.15
        const val BEACH = HALF + 90.0
    }
}
