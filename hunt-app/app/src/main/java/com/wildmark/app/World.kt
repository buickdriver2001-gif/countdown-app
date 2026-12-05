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
 * The valley, built once: grass that sways, wildflowers, ferns and mushrooms, great old trees with roots and
 * hanging vines, a forest all round on rising hills, a pond with lilies and reeds fed by a waterfall, Kaelos's
 * nest, the hunters' camp, mountains and a smoking volcano far off, and the sky. Wind sway is stored per vertex:
 * up to 1 for plants, 2 marks falling water, 3 the pond's surface.
 */
object World {
    private val lattice = Random(7).let { r -> FloatArray(256) { r.nextFloat() } }

    private fun noise(x: Float, z: Float): Float {
        val xi = floor(x).toInt(); val zi = floor(z).toInt()
        val fx = x - xi; val fz = z - zi
        fun l(i: Int, j: Int) = lattice[Math.floorMod(i * 73 + j * 151 + (i * j) % 7, 256)]
        val sx = fx * fx * (3 - 2 * fx); val sz = fz * fz * (3 - 2 * fz)
        val a = l(xi, zi) + (l(xi + 1, zi) - l(xi, zi)) * sx
        val b = l(xi, zi + 1) + (l(xi + 1, zi + 1) - l(xi, zi + 1)) * sx
        return a + (b - a) * sz
    }

    private fun fbm(x: Float, z: Float) = noise(x, z) * 0.55f + noise(x * 2.1f, z * 2.1f) * 0.3f + noise(x * 4.3f, z * 4.3f) * 0.15f

    /** Height of the land outside the fighting ground: hills rising to a forested rim, a cliff by the waterfall. */
    fun height(x: Float, z: Float): Float {
        val r = sqrt(x * x + z * z)
        if (r < 57f) return 0f
        val a = atan2(x, z)
        val k = ((r - 57f) / 34f).coerceIn(0f, 1f)
        val s = k * k * (3 - 2 * k)
        var h = s * (9f + 13f * fbm(a * 3f + 10f, r * 0.05f))
        // The cliff in the east, where the waterfall comes down
        val ea = abs(wrapAngle(a - PI.toFloat() / 2f))
        if (ea < 0.45f) h = max(h, ((r - 55.5f) / 2f).coerceIn(0f, 1f) * 15f * (1f - ea / 0.45f).coerceAtMost(1f).let { it * 0.6f + 0.4f })
        // Higher hills behind the nest in the north
        val na = abs(wrapAngle(a - 0f + 0.18f))
        if (na < 0.5f) h += s * 8f * (1f - na / 0.5f)
        return h
    }

    private fun onPath(x: Float, z: Float): Float {
        // A worn track from the camp up into the clearing
        if (z < -50f || z > -8f) return 0f
        val cx = sin(z * 0.08f) * 3f
        return (1f - abs(x - cx) / 2.2f).coerceIn(0f, 1f)
    }

    private fun inPond(x: Float, z: Float, pad: Float = 0f): Boolean {
        val dx = x - Land.POND[0]; val dz = z - Land.POND[1]
        return dx * dx + dz * dz < (Land.POND[2] + pad) * (Land.POND[2] + pad)
    }

    private fun nearTree(x: Float, z: Float, pad: Float): Boolean {
        for (t in Land.TREES) { val dx = x - t[0]; val dz = z - t[1]; if (dx * dx + dz * dz < (t[2] + pad) * (t[2] + pad)) return true }
        return false
    }

    private fun groundColor(x: Float, z: Float): FloatArray {
        val n = fbm(x * 0.08f, z * 0.08f)
        val n2 = noise(x * 0.5f, z * 0.5f)
        var c = mix(rgb(0x4E7A2E), rgb(0x7FA046), n)
        c = mix(c, rgb(0x5E8A36), n2 * 0.4f)
        // Patches of bare earth, the track, the nest's trampled ground, mud at the pond
        val bare = ((fbm(x * 0.05f + 30f, z * 0.05f) - 0.62f) * 4f).coerceIn(0f, 1f)
        c = mix(c, rgb(0x7A6444), bare * 0.7f)
        c = mix(c, rgb(0x8A7452), onPath(x, z) * 0.85f)
        val nx = x - Land.NEST[0]; val nz = z - Land.NEST[1]
        c = mix(c, rgb(0x6E5A3A), (1f - sqrt(nx * nx + nz * nz) / 9f).coerceIn(0f, 1f) * 0.8f)
        val px = x - Land.POND[0]; val pz = z - Land.POND[1]
        val pd = sqrt(px * px + pz * pz)
        c = mix(c, rgb(0x4A3E2C), (1f - abs(pd - Land.POND[2]) / 1.6f).coerceIn(0f, 1f))
        val cx = x - Land.CAMP[0]; val cz = z - Land.CAMP[1]
        c = mix(c, rgb(0x8A7650), (1f - sqrt(cx * cx + cz * cz) / 6f).coerceIn(0f, 1f) * 0.7f)
        return c
    }

    // ------------------------------------------------------------------ building blocks

    /** A tube from a to b, radius r0 at a narrowing to r1 at b (branches, logs, roots). */
    private fun tube(b: MeshBuilder, ax: Float, ay: Float, az: Float, bx: Float, by: Float, bz: Float, r0: Float, r1: Float, sides: Int, c: FloatArray) {
        val dx = bx - ax; val dy = by - ay; val dz = bz - az
        val len = sqrt(dx * dx + dy * dy + dz * dz)
        if (len < 1e-4f) return
        val fx = dx / len; val fy = dy / len; val fz = dz / len
        // Two directions across the tube
        var ux = -fz; var uy = 0f; var uz = fx
        if (abs(fy) > 0.9f) { ux = 1f; uy = 0f; uz = 0f }
        val ul = sqrt(ux * ux + uy * uy + uz * uz); ux /= ul; uy /= ul; uz /= ul
        val vx = fy * uz - fz * uy; val vy = fz * ux - fx * uz; val vz = fx * uy - fy * ux
        for (i in 0 until sides) {
            val a0 = i * 2f * PI.toFloat() / sides; val a1 = (i + 1) * 2f * PI.toFloat() / sides
            val c0 = cos(a0); val s0 = sin(a0); val c1 = cos(a1); val s1 = sin(a1)
            val n0x = ux * c0 + vx * s0; val n0y = uy * c0 + vy * s0; val n0z = uz * c0 + vz * s0
            val n1x = ux * c1 + vx * s1; val n1y = uy * c1 + vy * s1; val n1z = uz * c1 + vz * s1
            val sw = b.sway
            b.vert(ax + n0x * r0, ay + n0y * r0, az + n0z * r0, n0x, n0y, n0z, c, sw)
            b.vert(ax + n1x * r0, ay + n1y * r0, az + n1z * r0, n1x, n1y, n1z, c, sw)
            b.vert(bx + n1x * r1, by + n1y * r1, bz + n1z * r1, n1x, n1y, n1z, c, sw)
            b.vert(ax + n0x * r0, ay + n0y * r0, az + n0z * r0, n0x, n0y, n0z, c, sw)
            b.vert(bx + n1x * r1, by + n1y * r1, bz + n1z * r1, n1x, n1y, n1z, c, sw)
            b.vert(bx + n0x * r1, by + n0y * r1, bz + n0z * r1, n0x, n0y, n0z, c, sw)
        }
    }

    private val leaves = arrayOf(rgb(0x3E6A26), rgb(0x4A7A2C), rgb(0x2E5A22), rgb(0x5A8A34), rgb(0x36622A))

    /** A great old tree: flared roots, a thick trunk with moss, branching limbs, clouds of leaves, hanging vines. */
    private fun bigTree(b: MeshBuilder, x: Float, z: Float, r: Float, h: Float, rnd: Random) {
        val bark = rgb(0x4A3626); val barkDk = rgb(0x33251A); val moss = rgb(0x4E6A2A)
        b.sway = 0f
        // Roots flaring into the ground
        for (k in 0 until 7) {
            val a = k * 0.9f + rnd.nextFloat() * 0.4f
            val l = r * (1.8f + rnd.nextFloat() * 1.2f)
            tube(b, x + sin(a) * r * 0.5f, 1.1f, z + cos(a) * r * 0.5f, x + sin(a) * l, 0f, z + cos(a) * l, r * 0.42f, r * 0.08f, 6, if (k % 2 == 0) bark else barkDk)
        }
        // Trunk: a few lengths, leaning and twisting a little
        var cx = x; var cz = z; var cy = 0f
        val segs = 4
        val trunkH = h * 0.55f
        var lean = rnd.nextFloat() * 6.28f
        for (s in 0 until segs) {
            val nx = cx + sin(lean) * 0.35f; val nz = cz + cos(lean) * 0.35f; val ny = cy + trunkH / segs
            tube(b, cx, cy, cz, nx, ny, nz, r * (1f - s * 0.13f), r * (1f - (s + 1) * 0.13f), 10, if (s % 2 == 0) bark else rgb(0x544030))
            if (rnd.nextFloat() < 0.7f) b.box(cx + sin(lean + 1.5f) * r * 0.85f, cy + trunkH / segs * 0.5f, cz + cos(lean + 1.5f) * r * 0.85f, r * 0.5f, trunkH / segs * 0.7f, r * 0.2f, moss, (lean + 1.5f) / M4.DEG)
            cx = nx; cz = nz; cy = ny; lean += 0.5f
        }
        // Limbs and leaves
        val crowns = ArrayList<FloatArray>()
        for (k in 0 until 5) {
            val a = k * 1.26f + rnd.nextFloat() * 0.5f
            val l = h * (0.22f + rnd.nextFloat() * 0.12f)
            val ex = cx + sin(a) * l; val ez = cz + cos(a) * l; val ey = cy + l * (0.4f + rnd.nextFloat() * 0.4f)
            tube(b, cx, cy - 0.5f, cz, ex, ey, ez, r * 0.45f, r * 0.12f, 6, bark)
            crowns.add(floatArrayOf(ex, ey, ez))
            // Vines hanging from the limb
            if (k % 2 == 0) {
                for (v in 0 until 3) {
                    val vx = cx + (ex - cx) * (0.4f + v * 0.2f); val vz = cz + (ez - cz) * (0.4f + v * 0.2f); val vy = cy + (ey - cy) * (0.4f + v * 0.2f)
                    val vl = 2.5f + rnd.nextFloat() * 4f
                    b.sway = 0.0f
                    b.vert(vx - 0.06f, vy, vz, 0f, 0f, 1f, moss, 0f); b.vert(vx + 0.06f, vy, vz, 0f, 0f, 1f, moss, 0f); b.vert(vx, vy - vl, vz, 0f, 0f, 1f, moss, 0.9f)
                    b.vert(vx, vy, vz - 0.06f, 1f, 0f, 0f, moss, 0f); b.vert(vx, vy, vz + 0.06f, 1f, 0f, 0f, moss, 0f); b.vert(vx, vy - vl, vz, 1f, 0f, 0f, moss, 0.9f)
                }
            }
        }
        crowns.add(floatArrayOf(cx, cy + h * 0.2f, cz))
        for (c in crowns) {
            for (k in 0 until 4) {
                val lr = h * (0.13f + rnd.nextFloat() * 0.07f)
                b.sway = 0.35f
                b.sphere(c[0] + (rnd.nextFloat() - 0.5f) * lr * 1.2f, c[1] + (rnd.nextFloat() - 0.3f) * lr * 0.7f, c[2] + (rnd.nextFloat() - 0.5f) * lr * 1.2f,
                    lr, 5, 8, leaves[rnd.nextInt(leaves.size)], lr * 0.72f, lr)
            }
        }
        b.sway = 0f
    }

    /** A tree of the surrounding forest: tall firs and rounder broadleaves. */
    private fun forestTree(b: MeshBuilder, x: Float, z: Float, rnd: Random) {
        val y = height(x, z)
        val h = 11f + rnd.nextFloat() * 10f
        if (rnd.nextFloat() < 0.55f) {
            b.sway = 0f
            b.cylinder(x, y - 0.5f, z, 0.45f, h * 0.35f, 6, rgb(0x3A2A1E), top = false, rTop = 0.3f)
            val dark = rgb(if (rnd.nextBoolean()) 0x24452A else 0x2C5030)
            for (k in 0 until 4) {
                b.sway = 0.25f
                val r = h * (0.3f - k * 0.06f)
                b.cylinder(x, y + h * (0.2f + k * 0.18f), z, r, h * 0.32f, 8, shade(dark, 0.9f + k * 0.07f), top = false, rTop = 0f, bottom = true)
            }
        } else {
            b.sway = 0f
            b.cylinder(x, y - 0.5f, z, 0.5f, h * 0.5f, 6, rgb(0x46342A), top = false, rTop = 0.35f)
            for (k in 0 until 3) {
                b.sway = 0.3f
                val r = h * (0.2f + rnd.nextFloat() * 0.08f)
                b.sphere(x + (rnd.nextFloat() - 0.5f) * 3f, y + h * (0.6f + rnd.nextFloat() * 0.2f), z + (rnd.nextFloat() - 0.5f) * 3f, r, 5, 8, leaves[rnd.nextInt(leaves.size)], r * 0.8f, r)
            }
        }
        b.sway = 0f
    }

    // ------------------------------------------------------------------ the valley

    fun build(): MeshBuilder {
        val b = MeshBuilder()
        val rnd = Random(21)
        // Ground: rings out to the hills, coloured patch by patch
        val rings = 34; val segs = 72
        fun rr(i: Int): Float { val u = i.toFloat() / rings; return u * u * 70f + u * 50f }
        for (i in 0 until rings) for (j in 0 until segs) {
            val r0 = rr(i); val r1 = rr(i + 1)
            val a0 = j * 2f * PI.toFloat() / segs; val a1 = (j + 1) * 2f * PI.toFloat() / segs
            val pts = arrayOf(floatArrayOf(sin(a0) * r0, 0f, cos(a0) * r0), floatArrayOf(sin(a1) * r0, 0f, cos(a1) * r0),
                floatArrayOf(sin(a1) * r1, 0f, cos(a1) * r1), floatArrayOf(sin(a0) * r1, 0f, cos(a0) * r1))
            for (p in pts) p[1] = height(p[0], p[2])
            for (tri in arrayOf(intArrayOf(0, 1, 2), intArrayOf(0, 2, 3))) {
                val a = pts[tri[0]]; val c1 = pts[tri[1]]; val c2 = pts[tri[2]]
                val ux = c1[0] - a[0]; val uy = c1[1] - a[1]; val uz = c1[2] - a[2]
                val vx = c2[0] - a[0]; val vy = c2[1] - a[1]; val vz = c2[2] - a[2]
                var nx = uy * vz - uz * vy; var ny = uz * vx - ux * vz; var nz = ux * vy - uy * vx
                val l = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-6f); nx /= l; ny /= l; nz /= l
                if (ny < 0f) { nx = -nx; ny = -ny; nz = -nz }
                for (k in tri) {
                    val p = pts[k]
                    var c = groundColor(p[0], p[2])
                    if (p[1] > 0.5f) c = mix(c, rgb(0x3E5A2A), (p[1] / 20f).coerceIn(0f, 0.6f))
                    if (ny < 0.75f) c = mix(c, rgb(0x5A4A36), ((0.75f - ny) * 3f).coerceIn(0f, 1f))
                    b.vert(p[0], p[1], p[2], nx, ny, nz, c, 0f)
                }
            }
        }
        // Grass: thousands of tufts, three blades each, the tips swaying
        val grassC = arrayOf(rgb(0x5E8A30), rgb(0x76A23C), rgb(0x4E7A2A), rgb(0x88AE48))
        repeat(4600) {
            val a = rnd.nextFloat() * 6.283f; val r = sqrt(rnd.nextFloat()) * 62f
            val x = sin(a) * r; val z = cos(a) * r
            if (inPond(x, z, 0.5f) || nearTree(x, z, 1.2f) || onPath(x, z) > 0.5f) return@repeat
            val y = height(x, z)
            val c = grassC[rnd.nextInt(grassC.size)]
            val tall = 0.35f + rnd.nextFloat() * 0.45f
            for (k in 0 until 3) {
                val ba = rnd.nextFloat() * 6.283f
                val bx = x + (rnd.nextFloat() - 0.5f) * 0.3f; val bz = z + (rnd.nextFloat() - 0.5f) * 0.3f
                val tx = bx + sin(ba) * 0.12f; val tz = bz + cos(ba) * 0.12f
                b.vert(bx - cos(ba) * 0.05f, y, bz + sin(ba) * 0.05f, 0f, 1f, 0f, shade(c, 0.75f), 0f)
                b.vert(bx + cos(ba) * 0.05f, y, bz - sin(ba) * 0.05f, 0f, 1f, 0f, shade(c, 0.75f), 0f)
                b.vert(tx, y + tall * (0.8f + rnd.nextFloat() * 0.4f), tz, 0f, 1f, 0f, shade(c, 1.15f), 1f)
            }
        }
        // Wildflowers in drifts
        val petals = arrayOf(rgb(0xF2D84A), rgb(0xF4F0E6), rgb(0x9A6AD0), rgb(0xE85A4A), rgb(0xF29A3A))
        repeat(70) {
            val a = rnd.nextFloat() * 6.283f; val r = 6f + rnd.nextFloat() * 48f
            val cx = sin(a) * r; val cz = cos(a) * r
            val col = petals[rnd.nextInt(petals.size)]
            repeat(12) {
                val x = cx + (rnd.nextFloat() - 0.5f) * 4f; val z = cz + (rnd.nextFloat() - 0.5f) * 4f
                if (inPond(x, z, 0.5f) || nearTree(x, z, 1f)) return@repeat
                val y = height(x, z); val hh = 0.25f + rnd.nextFloat() * 0.25f
                b.vert(x - 0.015f, y, z, 1f, 0f, 0f, rgb(0x4A7A2A), 0f); b.vert(x + 0.015f, y, z, 1f, 0f, 0f, rgb(0x4A7A2A), 0f); b.vert(x, y + hh, z, 1f, 0f, 0f, rgb(0x5A8A30), 0.8f)
                b.sway = 0.8f
                for (k in 0 until 4) {
                    val pa = k * 1.57f + rnd.nextFloat() * 0.3f
                    b.tri3(x, y + hh, z, x + sin(pa) * 0.07f, y + hh + 0.01f, z + cos(pa) * 0.07f, x + sin(pa + 0.8f) * 0.07f, y + hh + 0.01f, z + cos(pa + 0.8f) * 0.07f, col)
                }
                b.sway = 0f
            }
        }
        // Ferns around the trees' feet and the forest edge
        repeat(150) {
            val t = Land.TREES[rnd.nextInt(Land.TREES.size)]
            val near = rnd.nextFloat() < 0.6f
            val a = rnd.nextFloat() * 6.283f
            val r = if (near) t[2] + 1.5f + rnd.nextFloat() * 4f else 52f + rnd.nextFloat() * 5f
            val x = if (near) t[0] + sin(a) * r else sin(a) * r; val z = if (near) t[1] + cos(a) * r else cos(a) * r
            if (inPond(x, z, 0.5f)) return@repeat
            val y = height(x, z)
            val fc = rgb(if (rnd.nextBoolean()) 0x3E7028 else 0x4E8030)
            for (k in 0 until 7) {
                val fa = k * 0.9f + rnd.nextFloat() * 0.3f; val l = 0.7f + rnd.nextFloat() * 0.5f
                val ex = x + sin(fa) * l; val ez = z + cos(fa) * l
                b.tri3(x, y + 0.05f, z, ex - cos(fa) * 0.18f, y + 0.45f, ez + sin(fa) * 0.18f, ex, y + 0.25f, ez, fc, 0f, 0.7f, 1f)
                b.tri3(x, y + 0.05f, z, ex, y + 0.25f, ez, ex + cos(fa) * 0.18f, y + 0.45f, ez - sin(fa) * 0.18f, shade(fc, 0.85f), 0f, 1f, 0.7f)
            }
        }
        // Mushrooms by the trees
        repeat(40) {
            val t = Land.TREES[rnd.nextInt(Land.TREES.size)]
            val a = rnd.nextFloat() * 6.283f; val r = t[2] + 0.8f + rnd.nextFloat() * 1.5f
            val x = t[0] + sin(a) * r; val z = t[1] + cos(a) * r
            val s = 0.08f + rnd.nextFloat() * 0.12f
            b.cylinder(x, 0f, z, s * 0.3f, s * 1.4f, 5, rgb(0xE8DCC4))
            val red = rnd.nextBoolean()
            b.sphere(x, s * 1.4f, z, s, 3, 6, rgb(if (red) 0xC8382A else 0xB89A6A), s * 0.55f, s)
            if (red) for (k in 0..2) b.box(x + sin(k * 2.1f) * s * 0.5f, s * 1.4f + s * 0.45f, z + cos(k * 2.1f) * s * 0.5f, s * 0.2f, s * 0.08f, s * 0.2f, rgb(0xF4F0E6))
        }
        // The great trees in the clearing
        for (t in Land.TREES) bigTree(b, t[0], t[1], t[2], t[3], rnd)
        // A fallen, hollow log, moss and mushrooms on it
        tube(b, -6f, 0.55f, -24f, 2.5f, 0.45f, -21f, 0.6f, 0.5f, 9, rgb(0x4E3A28))
        b.annulus(0f, 0.45f, 0f, 9, rgb(0x1E160E), -6f, -24f)
        for (k in 0..4) b.box(-5f + k * 1.6f, 1.05f, -23.6f + k * 0.5f, 0.6f, 0.12f, 0.5f, rgb(0x4E6A2A), 18f)
        for (k in 0..2) { val x = -3f + k * 1.8f; b.cylinder(x, 0.95f, -22.9f + k * 0.55f, 0.04f, 0.12f, 5, rgb(0xE8DCC4)); b.sphere(x, 1.08f, -22.9f + k * 0.55f, 0.11f, 3, 6, rgb(0xD8A040), 0.05f, 0.11f) }
        // Bushes along the edge of the clearing
        repeat(130) {
            val a = rnd.nextFloat() * 6.283f; val r = 53f + rnd.nextFloat() * 6f
            val x = sin(a) * r; val z = cos(a) * r
            val ea = abs(wrapAngle(a - PI.toFloat() / 2f))
            if (ea < 0.18f) return@repeat
            val y = height(x, z)
            val s = 1f + rnd.nextFloat() * 1.4f
            b.sway = 0.3f
            b.sphere(x, y + s * 0.5f, z, s, 4, 7, leaves[rnd.nextInt(leaves.size)], s * 0.7f, s)
            b.sway = 0f
        }
        // The forest on the hills
        repeat(150) {
            val a = rnd.nextFloat() * 6.283f; val r = 58f + rnd.nextFloat() * 34f
            val ea = abs(wrapAngle(a - PI.toFloat() / 2f))
            if (ea < 0.12f && r < 64f) return@repeat
            forestTree(b, sin(a) * r, cos(a) * r, rnd)
        }
        pond(b, rnd)
        cliff(b, rnd)
        nest(b, rnd)
        camp(b)
        far(b, rnd)
        return b
    }

    private fun pond(b: MeshBuilder, rnd: Random) {
        val px = Land.POND[0]; val pz = Land.POND[1]; val pr = Land.POND[2]
        // The pond bed, darker toward the middle (seen through the water)
        for (k in 0 until 4) b.annulus(pr * k / 4f, pr * (k + 1) / 4f, -0.05f + k * 0.01f, 32, mix(rgb(0x1E3A34), rgb(0x3A4A30), k / 4f), px, pz)
        // Lily pads (each with a notch) and a few flowers
        repeat(26) {
            val a = rnd.nextFloat() * 6.283f; val r = sqrt(rnd.nextFloat()) * (pr - 1f)
            val x = px + sin(a) * r; val z = pz + cos(a) * r
            val s = 0.3f + rnd.nextFloat() * 0.35f
            val rot = rnd.nextFloat() * 6.283f
            for (k in 0 until 9) {
                val a0 = rot + 0.3f + k * (6.0f / 9f); val a1 = rot + 0.3f + (k + 1) * (6.0f / 9f)
                b.tri3(x, 0.05f, z, x + sin(a1) * s, 0.05f, z + cos(a1) * s, x + sin(a0) * s, 0.05f, z + cos(a0) * s, rgb(if (k % 2 == 0) 0x3E7A2E else 0x4A8A34))
            }
            if (rnd.nextFloat() < 0.3f) for (k in 0 until 5) {
                val fa = k * 1.256f
                b.tri3(x, 0.08f, z, x + sin(fa) * 0.12f, 0.16f, z + cos(fa) * 0.12f, x + sin(fa + 0.6f) * 0.12f, 0.16f, z + cos(fa + 0.6f) * 0.12f, rgb(0xF2B8D0))
            }
        }
        // Reeds and cattails around the edge
        repeat(160) {
            val a = rnd.nextFloat() * 6.283f; val r = pr - 0.6f + rnd.nextFloat() * 1.8f
            val x = px + sin(a) * r; val z = pz + cos(a) * r
            val hh = 0.9f + rnd.nextFloat() * 1.0f
            val c = rgb(if (rnd.nextBoolean()) 0x6A8A3A else 0x58783A)
            val ba = rnd.nextFloat() * 6.283f
            b.vert(x - cos(ba) * 0.03f, 0f, z + sin(ba) * 0.03f, 0f, 1f, 0f, c, 0f)
            b.vert(x + cos(ba) * 0.03f, 0f, z - sin(ba) * 0.03f, 0f, 1f, 0f, c, 0f)
            b.vert(x + sin(ba) * 0.15f, hh, z + cos(ba) * 0.15f, 0f, 1f, 0f, shade(c, 1.2f), 1f)
            if (rnd.nextFloat() < 0.25f) { b.sway = 0.9f; b.box(x + sin(ba) * 0.12f, hh - 0.1f, z + cos(ba) * 0.12f, 0.06f, 0.22f, 0.06f, rgb(0x5A3A22)); b.sway = 0f }
        }
    }

    /** The waterfall's cliff in the east: layered earth, moss on every ledge, vines down the face. */
    private fun cliff(b: MeshBuilder, rnd: Random) {
        val earth = arrayOf(rgb(0x5A4A38), rgb(0x6A5640), rgb(0x4E4032))
        for (k in 0 until 26) {
            val z = -10f + k * 1.6f
            if (z in 7.5f..12.5f) continue
            val top = 14f - abs(z - 10f) * 0.18f + rnd.nextFloat() * 1.5f
            var y = 0f
            var x = 55.5f
            while (y < top) {
                val lh = 1.4f + rnd.nextFloat() * 1.6f
                b.box(x + 1.6f, y + lh / 2f, z, 3.4f, lh, 1.8f, earth[rnd.nextInt(earth.size)], rnd.nextFloat() * 8f - 4f)
                b.box(x + 0.1f, y + lh, z, 0.7f, 0.18f, 1.7f, rgb(0x4E7030))
                y += lh; x += 0.25f + rnd.nextFloat() * 0.3f
            }
            if (rnd.nextFloat() < 0.6f) {
                val vl = 3f + rnd.nextFloat() * 5f
                b.vert(x - 0.2f, top, z - 0.1f, -1f, 0f, 0f, rgb(0x3E6A26), 0f); b.vert(x - 0.2f, top, z + 0.1f, -1f, 0f, 0f, rgb(0x3E6A26), 0f)
                b.vert(x - 0.4f, top - vl, z, -1f, 0f, 0f, rgb(0x4A7A2C), 0.8f)
            }
        }
        // Behind the falling water: dark, wet rock face
        b.box(57.5f, 7f, 10f, 1f, 14f, 6f, rgb(0x2A2622))
        // Stream bed from the plunge pool to the pond
        b.box(48f, -0.04f, 9f, 12f, 0.02f, 4f, rgb(0x2A3A34))
    }

    /** Falling water, the plunge pool, the stream and the pond's surface (drawn see-through, after everything). */
    fun water(): MeshBuilder {
        val b = MeshBuilder()
        val water = rgb(0x5A8AA0)
        // The pond's surface
        b.sway = 3f
        b.annulus(0f, Land.POND[2], 0.03f, 40, water, Land.POND[0], Land.POND[1])
        // The stream down to it
        b.quad(arrayOf(floatArrayOf(55.5f, 0.04f, 8f), floatArrayOf(55.5f, 0.04f, 12f), floatArrayOf(41.5f, 0.04f, 10.5f), floatArrayOf(41.5f, 0.04f, 6f)), floatArrayOf(0f, 1f, 0f), water)
        // The waterfall: a curtain of water from the cliff top
        b.sway = 2f
        val fall = rgb(0xCFE8F2)
        for (k in 0 until 6) {
            val z0 = 7.6f + k * 0.8f; val z1 = z0 + 0.8f
            val bulge = sin(k / 5f * PI.toFloat()) * 0.25f
            for (s in 0 until 8) {
                val y0 = 14f - s * 1.75f; val y1 = y0 - 1.75f
                val x0 = 56.6f - bulge - s * 0.1f; val x1 = x0 - 0.1f
                b.quad(arrayOf(floatArrayOf(x0, y0, z0), floatArrayOf(x0, y0, z1), floatArrayOf(x1, y1, z1), floatArrayOf(x1, y1, z0)), floatArrayOf(-1f, 0f, 0f), fall)
            }
        }
        b.sway = 0f
        return b
    }

    private fun nest(b: MeshBuilder, rnd: Random) {
        val nx = Land.NEST[0]; val nz = Land.NEST[1]
        // A bowl of broken branches, straw inside, old bones and a clutch of eggs
        b.annulus(0f, 4.6f, 0.03f, 24, rgb(0xB89A5A), nx, nz)
        for (k in 0 until 90) {
            val a = rnd.nextFloat() * 6.283f; val r = 4.2f + rnd.nextFloat() * 1.6f
            val x = nx + sin(a) * r; val z = nz + cos(a) * r
            val l = 2f + rnd.nextFloat() * 2.5f
            b.box(x, 0.2f + rnd.nextFloat() * 0.6f, z, 0.16f, 0.16f, l, rgb(if (k % 3 == 0) 0x5A4430 else 0x6E5638), a / M4.DEG + 90f + (rnd.nextFloat() - 0.5f) * 40f, (rnd.nextFloat() - 0.5f) * 30f)
        }
        repeat(60) {
            val a = rnd.nextFloat() * 6.283f; val r = sqrt(rnd.nextFloat()) * 4f
            b.box(nx + sin(a) * r, 0.06f, nz + cos(a) * r, 0.04f, 0.03f, 0.6f, rgb(0xD8BC72), rnd.nextFloat() * 180f, 4f)
        }
        val boneC = rgb(0xE6DCC4)
        for (k in 0 until 6) {
            val a = rnd.nextFloat() * 6.283f; val r = 1.5f + rnd.nextFloat() * 2.5f
            tube(b, nx + sin(a) * r, 0.1f, nz + cos(a) * r, nx + sin(a + 0.4f) * (r + 1.2f), 0.15f, nz + cos(a + 0.4f) * (r + 1.2f), 0.08f, 0.07f, 5, boneC)
        }
        // A big ribcage half buried
        for (k in 0 until 5) {
            val zz = nz + 2f + k * 0.45f
            tube(b, nx + 2.5f, 0f, zz, nx + 3.1f, 1.2f, zz, 0.07f, 0.05f, 5, boneC)
            tube(b, nx + 3.1f, 1.2f, zz, nx + 3.9f, 0.9f, zz, 0.05f, 0.04f, 5, boneC)
        }
        for (k in 0 until 3) {
            val ex = nx - 0.8f + k * 0.7f; val ez = nz - 0.4f + (k % 2) * 0.6f
            b.sphere(ex, 0.38f, ez, 0.3f, 6, 8, rgb(0xEFE6D0), 0.4f, 0.3f)
            for (s in 0..2) b.box(ex + (s - 1) * 0.12f, 0.45f + s * 0.08f, ez + 0.25f, 0.07f, 0.05f, 0.04f, rgb(0x8A6A4A))
        }
    }

    private fun camp(b: MeshBuilder) {
        val cx = Land.CAMP[0]; val cz = Land.CAMP[1]
        val canvas = rgb(0xD8C8A0); val canvasDk = rgb(0xB8A880); val wood = rgb(0x6E5236); val woodDk = rgb(0x4A3624)
        // Tent: an A-frame of canvas on poles, guy ropes pegged down
        val tx = cx - 5f; val tz = cz - 2f
        b.quad(arrayOf(floatArrayOf(tx - 1.6f, 0f, tz - 1.8f), floatArrayOf(tx, 2.4f, tz - 1.8f), floatArrayOf(tx, 2.4f, tz + 1.8f), floatArrayOf(tx - 1.6f, 0f, tz + 1.8f)), normalize3(-0.83f, 0.55f, 0f), canvas)
        b.quad(arrayOf(floatArrayOf(tx + 1.6f, 0f, tz - 1.8f), floatArrayOf(tx, 2.4f, tz - 1.8f), floatArrayOf(tx, 2.4f, tz + 1.8f), floatArrayOf(tx + 1.6f, 0f, tz + 1.8f)), normalize3(0.83f, 0.55f, 0f), canvasDk)
        b.tri(floatArrayOf(tx - 1.6f, 0f, tz - 1.8f), floatArrayOf(tx + 1.6f, 0f, tz - 1.8f), floatArrayOf(tx, 2.4f, tz - 1.8f), floatArrayOf(0f, 0f, -1f), canvasDk)
        b.box(tx, 1.25f, tz + 1.85f, 0.08f, 2.5f, 0.08f, woodDk); b.box(tx, 1.25f, tz - 1.85f, 0.08f, 2.5f, 0.08f, woodDk)
        b.box(tx, 2.45f, tz, 0.08f, 0.08f, 3.9f, woodDk)
        b.box(tx, 0.06f, tz, 1.4f, 0.1f, 2.6f, rgb(0x7A4A3A))
        // Supply crate with iron bands
        for ((ox, oz) in arrayOf(3.5f to -1.5f, 4.4f to -0.4f)) {
            b.box(cx + ox, 0.45f, cz + oz, 1.1f, 0.9f, 0.8f, wood, 12f)
            b.box(cx + ox, 0.45f, cz + oz, 1.13f, 0.08f, 0.83f, rgb(0x4A4A50), 12f)
            b.box(cx + ox, 0.92f, cz + oz, 1.15f, 0.06f, 0.85f, woodDk, 12f)
        }
        // Campfire ringed with logs, embers glowing in the middle
        for (k in 0 until 7) {
            val a = k * 0.9f
            b.box(cx + sin(a) * 0.75f, 0.12f, cz + 3f + cos(a) * 0.75f, 0.22f, 0.22f, 0.7f, woodDk, a / M4.DEG)
        }
        for (k in 0 until 4) b.box(cx + (k - 1.5f) * 0.15f, 0.25f, cz + 3f, 0.1f, 0.1f, 0.9f, rgb(0x2A1A10), k * 45f, 25f)
        b.cylinder(cx, 0.02f, cz + 3f, 0.45f, 0.06f, 10, rgb(0xFF8A2A))
        // Bedroll, a weapon rack, a lantern on a post, the guild's banner
        b.box(cx - 2f, 0.12f, cz + 0.5f, 0.8f, 0.2f, 2f, rgb(0x5A3A4A))
        b.box(cx + 2.5f, 0.75f, cz + 1.5f, 1.6f, 0.08f, 0.08f, wood); b.box(cx + 1.8f, 0.5f, cz + 1.5f, 0.08f, 1f, 0.08f, wood); b.box(cx + 3.2f, 0.5f, cz + 1.5f, 0.08f, 1f, 0.08f, wood)
        b.box(cx + 4f, 1.2f, cz + 3f, 0.1f, 2.4f, 0.1f, woodDk)
        b.box(cx + 4f, 2.35f, cz + 3f, 0.3f, 0.35f, 0.3f, rgb(0xFFD27A))
        b.box(cx - 3f, 2f, cz + 4f, 0.12f, 4f, 0.12f, woodDk)
        b.sway = 1f
        b.quad(arrayOf(floatArrayOf(cx - 3f, 3.9f, cz + 4f), floatArrayOf(cx - 3f, 2.6f, cz + 4f), floatArrayOf(cx - 1.4f, 2.7f, cz + 4.1f), floatArrayOf(cx - 1.3f, 3.85f, cz + 4.1f)), floatArrayOf(0f, 0f, 1f), rgb(0x9A2A22))
        b.sway = 0f
        b.box(cx - 2.2f, 3.25f, cz + 4.08f, 0.5f, 0.5f, 0.02f, rgb(0xE8C26A))
    }

    /** Mountains, a smoking volcano, and the clouds. */
    private fun far(b: MeshBuilder, rnd: Random) {
        repeat(26) {
            val a = it / 26f * 6.283f + rnd.nextFloat() * 0.2f
            val d = 170f + rnd.nextFloat() * 90f
            val h = 45f + rnd.nextFloat() * 70f
            val r = h * (0.9f + rnd.nextFloat() * 0.5f)
            val x = sin(a) * d; val z = cos(a) * d
            b.cylinder(x, -5f, z, r, h, 9, rgb(0x5A6A78), top = false, rTop = r * 0.08f)
            b.cylinder(x, -5f + h * 0.72f, z, r * 0.3f, h * 0.3f, 9, rgb(0xE8EEF4), top = false, rTop = r * 0.02f)
        }
        // The volcano to the north-east, its crater glowing
        val vx = 120f; val vz = 190f
        b.cylinder(vx, -5f, vz, 95f, 85f, 12, rgb(0x3A3634), top = false, rTop = 18f)
        b.cylinder(vx, 79f, vz, 18f, 2f, 12, rgb(0xFF6A2A), top = true, rTop = 14f)
        for (k in 0 until 6) b.sphere(vx + k * 6f, 95f + k * 14f, vz + k * 3f, 14f + k * 4f, 5, 8, rgb(0x5A5652), 9f + k * 3f, 14f + k * 4f)
    }

    /** The sky: a dome from warm haze at the horizon to deep blue overhead, the sun, and drifting clouds. */
    fun sky(): MeshBuilder {
        val b = MeshBuilder()
        val rings = 12; val segs = 32
        val horizon = rgb(0xDCE6EA); val mid = rgb(0x9CC0DE); val top = rgb(0x4A7EC0)
        fun col(u: Float) = if (u < 0.3f) mix(horizon, mid, u / 0.3f) else mix(mid, top, (u - 0.3f) / 0.7f)
        for (i in 0 until rings) for (j in 0 until segs) {
            val e0 = i.toFloat() / rings * 1.5708f - 0.15f; val e1 = (i + 1).toFloat() / rings * 1.5708f - 0.15f
            val a0 = j * 6.283f / segs; val a1 = (j + 1) * 6.283f / segs
            val R = 420f
            fun pt(e: Float, a: Float) = floatArrayOf(cos(e) * sin(a) * R, sin(e) * R, cos(e) * cos(a) * R)
            val p0 = pt(e0, a0); val p1 = pt(e0, a1); val p2 = pt(e1, a1); val p3 = pt(e1, a0)
            val c0 = col(max(0f, e0) / 1.5708f); val c1 = col(max(0f, e1) / 1.5708f)
            for ((p, c) in arrayOf(p0 to c0, p1 to c0, p2 to c1, p0 to c0, p2 to c1, p3 to c1)) b.vert(p[0], p[1], p[2], 0f, -1f, 0f, c, 0f)
        }
        // The sun, with a soft halo
        val sd = normalize3(-0.45f, 0.62f, -0.64f)
        // Two directions across the sun's face
        var ux = -sd[2]; var uz = sd[0]; val ul = sqrt(ux * ux + uz * uz); ux /= ul; uz /= ul
        val vx = -sd[1] * uz; val vy = sd[0] * uz - sd[2] * ux; val vz = sd[1] * ux
        for ((r, c) in arrayOf(46f to rgb(0xF4ECD8), 22f to rgb(0xFFF6E0), 12f to rgb(0xFFFFFF))) {
            val cx = sd[0] * (400f - r * 0.1f); val cy = sd[1] * (400f - r * 0.1f); val cz = sd[2] * (400f - r * 0.1f)
            for (k in 0 until 16) {
                val a0 = k * 6.283f / 16; val a1 = (k + 1) * 6.283f / 16
                b.vert(cx, cy, cz, 0f, -1f, 0f, c, 0f)
                b.vert(cx + (ux * cos(a0) + vx * sin(a0)) * r, cy + vy * sin(a0) * r, cz + (uz * cos(a0) + vz * sin(a0)) * r, 0f, -1f, 0f, c, 0f)
                b.vert(cx + (ux * cos(a1) + vx * sin(a1)) * r, cy + vy * sin(a1) * r, cz + (uz * cos(a1) + vz * sin(a1)) * r, 0f, -1f, 0f, c, 0f)
            }
        }
        // Clouds: soft heaps of flattened puffs
        val rnd = Random(5)
        repeat(18) {
            val a = rnd.nextFloat() * 6.283f; val d = 230f + rnd.nextFloat() * 120f; val y = 70f + rnd.nextFloat() * 70f
            val cx = sin(a) * d; val cz = cos(a) * d
            repeat(6) { k ->
                val s = 14f + rnd.nextFloat() * 16f
                b.sphere(cx + (k - 2.5f) * s * 0.7f, y + rnd.nextFloat() * 6f, cz + (rnd.nextFloat() - 0.5f) * s, s, 4, 8, mix(rgb(0xFFFFFF), rgb(0xD6E0EA), rnd.nextFloat() * 0.5f), s * 0.42f, s * 0.8f)
            }
        }
        return b
    }
}
