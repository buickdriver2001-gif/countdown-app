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
 * The ruined castle, built once: a paved courtyard with a sunburst mosaic at its heart, broken columns, braziers,
 * swords of the fallen standing in the stones; a curtain wall with battlements, buttresses, banners and two breaches;
 * round towers (one burnt out), the gatehouse with its portcullis, an arcade with two kneeling stone knights before
 * the keep's great door; and beyond, the mountain dropping away into a sea of cloud under a burning sky.
 * Sway per vertex: up to 1 for things that move in the wind (weeds, banners, ivy); 4 marks things that glow
 * with their own light (lit windows, coals, the sunset on the clouds).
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

    /** The courtyard is level. */
    @Suppress("UNUSED_PARAMETER")
    fun height(x: Float, z: Float): Float = 0f

    /** Toward the sun from the courtyard: low in the west-north-west, burning. */
    val SUN = normalize3(0.74f, 0.26f, 0.6f)
    /** The dusk's light: violet sky fill, the low sun's orange, and the reddish haze that swallows distance. */
    val AMB = floatArrayOf(0.46f, 0.36f, 0.42f)
    val SUN_C = floatArrayOf(1.35f, 0.74f, 0.44f)
    val FOG = floatArrayOf(0.5f, 0.27f, 0.24f)

    /** Where the curtain wall is broken open (angle, half-width in radians). */
    /** Where the curtain wall is broken open (angle, half-width of the ragged part in radians): the land's ways in. */
    private val BREACHES = arrayOf(floatArrayOf(Atlas.BREACH_NE, Atlas.BREACH_HALF * 2f), floatArrayOf(Atlas.BREACH_W, Atlas.BREACH_HALF * 2f))
    private const val GATE = PI.toFloat()
    private val TOWERS = floatArrayOf(0.62f, -0.62f, 2.3f, -2.3f)
    private const val WALL_R = 48f
    private const val WALL_T = 3f

    /** How far out the camera may go: the wall's inner face is at 46.5, the arcade's piers and the keep's door at 45. */
    const val CAMERA_R = 44.3f
    /**
     * What the camera must neither sit inside nor look through, as circles on the ground (x, z, radius with room to
     * spare): the columns, the round towers' bases, the gatehouse towers, the kneeling statues. (Not the braziers:
     * they're waist-high, and the camera always looks over them.)
     */
    val CAMERA_BLOCKS: Array<FloatArray> = run {
        val list = ArrayList<FloatArray>()
        for (c in Land.TREES) list.add(floatArrayOf(c[0], c[1], c[2] + 0.6f))
        for (a in TOWERS) list.add(floatArrayOf(sin(a) * (WALL_R + 0.5f), cos(a) * (WALL_R + 0.5f), 6.6f))
        for (sd in intArrayOf(-1, 1)) { val ta = GATE + sd * 0.15f; list.add(floatArrayOf(sin(ta) * (WALL_R + 0.5f), cos(ta) * (WALL_R + 0.5f), 6.3f)) }
        for (sd in intArrayOf(-1, 1)) list.add(floatArrayOf(sd * 7.4f, 43.6f, 3.0f))
        // The smith's forge, with its hood and chimney
        list.add(floatArrayOf(Land.FORGE[0], Land.FORGE[1], 1.9f))
        // Out in the wilds: the trees, stones, spires and columns of rock
        for (o in Atlas.OBSTACLES) if (o[4].toInt() != Atlas.OB_COLUMN) list.add(floatArrayOf(o[0], o[1], o[2] + 0.6f))
        list.toTypedArray()
    }

    private fun breach(a: Float): Float {
        var k = 0f
        for (b in BREACHES) { val d = abs(wrapAngle(a - b[0])); if (d < b[1]) k = max(k, 1f - d / b[1]) }
        return k
    }

    // ------------------------------------------------------------------ colours

    private val stone = rgb(0x8A8074); private val stoneDk = rgb(0x5E564E); private val stoneLt = rgb(0xA89C8C)
    private val mortar = rgb(0x2E2824); private val moss = rgb(0x4E5A30); private val ivy = rgb(0x2C4422)
    private val iron = rgb(0x2A2624); private val rust = rgb(0x5A3A28); private val slate = rgb(0x363844)
    private val beam = rgb(0x261C16); private val banner = rgb(0x7A1A16); private val bannerDk = rgb(0x4E0E0C); private val gold = rgb(0xC9A048)
    private val lit = rgb(0xFF9C48); private val coals = rgb(0xFF5A1E); private val soot = rgb(0x221C1A)
    private val rock = rgb(0x4A4048); private val rockDk = rgb(0x2E2830); private val cloud = rgb(0x9C5A50)
    private val weed = rgb(0x6A6A38); private val weedDry = rgb(0x8A7A48)

    private fun vary(c: FloatArray, r: Random, amt: Float = 0.12f): FloatArray = shade(c, 1f - amt + r.nextFloat() * amt * 2f)

    // ------------------------------------------------------------------ building blocks

    private val rv = FloatArray(3)
    /** Turns (x, y, z) by roll (about z), then pitch (about x), then yaw (about y), degrees, like the drawing matrices. */
    private fun rot(x: Float, y: Float, z: Float, yaw: Float, pitch: Float, roll: Float): FloatArray {
        val r = roll * M4.DEG; val p = pitch * M4.DEG; val w = yaw * M4.DEG
        val x1 = x * cos(r) - y * sin(r); val y1 = x * sin(r) + y * cos(r); val z1 = z
        val y2 = y1 * cos(p) - z1 * sin(p); val z2 = y1 * sin(p) + z1 * cos(p); val x2 = x1
        rv[0] = x2 * cos(w) + z2 * sin(w); rv[1] = y2; rv[2] = -x2 * sin(w) + z2 * cos(w)
        return rv
    }

    /** A box centred at (cx, cy, cz), sizes (sx, sy, sz), turned by yaw/pitch/roll (degrees). */
    private fun ob(b: MeshBuilder, cx: Float, cy: Float, cz: Float, sx: Float, sy: Float, sz: Float, c: FloatArray,
                   yaw: Float = 0f, pitch: Float = 0f, roll: Float = 0f) {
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
            face(ey, sn, ex, hx, ez, hz, hy)
            face(ez, sn, ex, hx, ey, hy, hz)
        }
    }

    /** A box standing at height y0 around angle [a] of the courtyard, [r] out from the middle, its length along the ring. */
    private fun ringBox(b: MeshBuilder, a: Float, r: Float, y0: Float, along: Float, h: Float, depth: Float, c: FloatArray) {
        ob(b, sin(a) * r, y0 + h / 2, cos(a) * r, along, h, depth, c, a / M4.DEG)
    }

    /** An upright tube from y0 to y1, its faces shaded alternately (fluting, stone courses). */
    private fun shaft(b: MeshBuilder, cx: Float, cz: Float, y0: Float, y1: Float, r0: Float, r1: Float, sides: Int, c: FloatArray, flute: Float = 0.88f) {
        val dark = shade(c, flute)
        for (i in 0 until sides) {
            val a0 = (i.toFloat() / sides * 2 * PI).toFloat(); val a1 = ((i + 1).toFloat() / sides * 2 * PI).toFloat()
            val am = (a0 + a1) / 2
            val n = normalize3(sin(am), (r0 - r1) / (y1 - y0), cos(am))
            b.quad(arrayOf(
                floatArrayOf(cx + sin(a0) * r0, y0, cz + cos(a0) * r0), floatArrayOf(cx + sin(a1) * r0, y0, cz + cos(a1) * r0),
                floatArrayOf(cx + sin(a1) * r1, y1, cz + cos(a1) * r1), floatArrayOf(cx + sin(a0) * r1, y1, cz + cos(a0) * r1)), n, if (i % 2 == 0) c else dark)
        }
    }

    private fun lid(b: MeshBuilder, cx: Float, cz: Float, y: Float, r: Float, sides: Int, c: FloatArray) = b.annulus(0f, r, y, sides, c, cx, cz)

    /** A pointed arch of voussoirs: two arcs from (±w/2, spring) meeting at the top, laid out by [place] (local x, y → world). */
    private fun arch(w: Float, spring: Float, rise: Float, steps: Int, place: (x: Float, y: Float, len: Float, angDeg: Float, k: Int) -> Unit) {
        for (sd in intArrayOf(-1, 1)) for (k in 0 until steps) {
            val th0 = k / steps.toFloat() * 1.047f; val th1 = (k + 1) / steps.toFloat() * 1.047f
            val x0 = sd * (w / 2 - w * (1f - cos(th0)) * 0.5f); val y0 = spring + w * sin(th0) * rise
            val x1 = sd * (w / 2 - w * (1f - cos(th1)) * 0.5f); val y1 = spring + w * sin(th1) * rise
            place((x0 + x1) / 2, (y0 + y1) / 2, sqrt((x1 - x0) * (x1 - x0) + (y1 - y0) * (y1 - y0)), atan2(y1 - y0, x1 - x0) / M4.DEG, k)
        }
    }

    // ------------------------------------------------------------------ the whole castle

    /** The castle and its courtyard (the land round it is built by [Wilds]). */
    fun build(): MeshBuilder {
        val b = MeshBuilder()
        val rnd = Random(11)
        paving(b, rnd)
        mosaic(b)
        for ((i, c) in Land.TREES.withIndex()) column(b, c[0], c[1], c[2], c[3], i, rnd)
        for (br in Land.BRAZIERS) brazier(b, br[0], br[1])
        fallen(b, rnd)
        wall(b, rnd)
        for ((i, a) in TOWERS.withIndex()) tower(b, a, i == 2, rnd)
        gatehouse(b, rnd)
        north(b, rnd)
        banners(b)
        camp(b, rnd)
        return b
    }

    /** The hunters' camp inside the gate: a canvas tent, a campfire ringed with logs, a supply crate and barrel, a bedroll, a pennant. */
    private fun camp(b: MeshBuilder, rnd: Random) {
        val cx = Land.CAMP[0]; val cz = Land.CAMP[1]
        val canvas = rgb(0xC8B48C); val canvasDk = rgb(0x9A8664); val wood = rgb(0x6A4A2E); val woodDk = rgb(0x4A3220); val rope = rgb(0xB8A070)
        // Tent: an A-frame, its ridge along x, open toward the courtyard
        val tx = cx - 4.5f; val tz = cz - 2.2f
        for (sd in intArrayOf(-1, 1)) ob(b, tx, 1.05f, tz + sd * 0.85f, 3.2f, 0.06f, 2.3f, if (sd < 0) canvas else canvasDk, 0f, sd * 48f, 0f)
        b.tri3(tx - 1.6f, 0f, tz - 1.65f, tx - 1.6f, 0f, tz + 1.65f, tx - 1.6f, 1.95f, tz, canvasDk, 0f, 0f, 0f)
        b.tri3(tx + 1.6f, 0f, tz - 1.65f, tx + 1.6f, 1.95f, tz, tx + 1.2f, 0f, tz + 0.2f, canvas, 0f, 0f, 0.3f)
        ob(b, tx, 1.98f, tz, 3.5f, 0.07f, 0.07f, woodDk)
        for (sd in intArrayOf(-1, 1)) { ob(b, tx + sd * 1.7f, 1.0f, tz, 0.08f, 2.0f, 0.08f, woodDk); ob(b, tx + sd * 2.4f, 0.55f, tz, 1.5f, 0.02f, 0.02f, rope, 0f, 0f, -sd * 40f) }
        ob(b, tx, 0.04f, tz, 2.8f, 0.04f, 2.6f, rgb(0x3A2E24))
        // Bedroll inside, a pack beside it
        ob(b, tx - 0.4f, 0.1f, tz, 0.8f, 0.12f, 1.9f, rgb(0x6A3A2A))
        ob(b, tx - 0.4f, 0.15f, tz - 0.8f, 0.7f, 0.16f, 0.3f, rgb(0x8A5A3A))
        ob(b, tx + 0.8f, 0.3f, tz + 0.4f, 0.5f, 0.6f, 0.35f, rgb(0x5A4030))
        // Campfire: logs laid in a ring and crossed in the middle, the embers glowing
        val fx = cx + 3f; val fz = cz + 1.5f
        for (k in 0 until 8) { val a = k / 8f * 6.283f; ob(b, fx + sin(a) * 0.62f, 0.1f, fz + cos(a) * 0.62f, 0.5f, 0.18f, 0.2f, woodDk, a / M4.DEG + 90f) }
        for (k in 0 until 3) ob(b, fx, 0.2f, fz, 1.0f, 0.14f, 0.14f, woodDk, k * 60f, 0f, 14f)
        b.sway = 4f
        b.annulus(0f, 0.45f, 0.12f, 12, rgb(0xFF6A22), fx, fz)
        b.sway = 0f
        b.annulus(0.75f, 1.5f, 0.06f, 16, soot, fx, fz)
        // A spit over the fire on two forked sticks
        for (sd in intArrayOf(-1, 1)) ob(b, fx + sd * 0.8f, 0.5f, fz, 0.06f, 1.0f, 0.06f, wood)
        ob(b, fx, 0.95f, fz, 1.8f, 0.04f, 0.04f, iron)
        // Logs to sit on
        ob(b, fx, 0.18f, fz + 1.6f, 1.6f, 0.36f, 0.36f, wood, 8f)
        ob(b, fx + 1.6f, 0.18f, fz + 0.1f, 0.36f, 0.36f, 1.4f, wood, -12f)
        // Supply crate with iron bands, a barrel, a lantern on the crate
        val sx = cx + 4.6f; val sz = cz - 2.4f
        ob(b, sx, 0.45f, sz, 1.3f, 0.9f, 0.9f, wood, 12f)
        for (k in 0..1) ob(b, sx, 0.2f + k * 0.5f, sz, 1.34f, 0.08f, 0.94f, iron, 12f)
        ob(b, sx, 0.92f, sz, 1.36f, 0.06f, 0.96f, woodDk, 12f)
        shaft(b, sx + 1.4f, sz + 0.4f, 0f, 1.0f, 0.38f, 0.38f, 12, wood, 0.9f)
        for (k in 0..1) shaft(b, sx + 1.4f, sz + 0.4f, 0.15f + k * 0.62f, 0.23f + k * 0.62f, 0.4f, 0.4f, 12, iron, 1f)
        lid(b, sx + 1.4f, sz + 0.4f, 1.0f, 0.38f, 12, woodDk)
        ob(b, sx - 0.2f, 1.08f, sz, 0.18f, 0.26f, 0.18f, iron)
        b.sway = 4f
        ob(b, sx - 0.2f, 1.08f, sz, 0.12f, 0.16f, 0.12f, lit)
        b.sway = 0f
        forge(b)
        board(b)
        grill(b)
        stall(b, rnd)
        challengeBoard(b)
        yard(b)
        // A pennant on a tall pole beyond the supplies (out of the way of the view out of camp)
        val px = cx + 12.0f; val pz = cz + 2.5f
        shaft(b, px, pz, 0f, 5.5f, 0.07f, 0.05f, 6, woodDk, 0.9f)
        for (k in 0 until 4) {
            val u0 = k / 4f; val u1 = (k + 1) / 4f
            val w0 = 0.7f * (1f - u0 * 0.6f); val w1 = 0.7f * (1f - u1 * 0.6f)
            b.tri3(px + u0 * 1.8f, 5.3f + w0 / 2, pz, px + u1 * 1.8f, 5.3f + w1 / 2, pz, px + u1 * 1.8f, 5.3f - w1 / 2, pz, if (k % 2 == 0) banner else gold, u0, u1, u1)
            b.tri3(px + u0 * 1.8f, 5.3f + w0 / 2, pz, px + u1 * 1.8f, 5.3f - w1 / 2, pz, px + u0 * 1.8f, 5.3f - w0 / 2, pz, if (k % 2 == 0) banner else gold, u0, u1, u0)
        }
        // A worn rug of hides on the stones
        ob(b, cx, 0.075f, cz - 0.5f, 2.4f, 0.02f, 1.8f, rgb(0x7A5A3A), 8f)
    }

    /**
     * The smith's corner, against the gatehouse tower: a stone hearth with its bed of coals under a brick hood and
     * chimney, bellows, an anvil on a stump, a quenching trough, a rack of finished blades.
     */
    private fun forge(b: MeshBuilder) {
        val fx = Land.FORGE[0]; val fz = Land.FORGE[1]
        val brick = rgb(0x7A4A3A); val brickDk = rgb(0x5A3428); val wood = rgb(0x6A4A2E); val woodDk = rgb(0x4A3220); val hide = rgb(0x7A5238)
        // Hearth: a stone block, a lip round the coal bed, the coals glowing
        ob(b, fx, 0.45f, fz, 1.9f, 0.9f, 1.3f, stoneDk)
        ob(b, fx, 0.93f, fz + 0.6f, 1.95f, 0.08f, 0.14f, stone)
        ob(b, fx, 0.93f, fz - 0.6f, 1.95f, 0.08f, 0.14f, stone)
        for (sd in intArrayOf(-1, 1)) ob(b, fx + sd * 0.92f, 0.93f, fz, 0.14f, 0.08f, 1.3f, stone)
        b.sway = 4f
        ob(b, fx, 0.92f, fz, 1.6f, 0.06f, 1.0f, coals)
        ob(b, fx, 0.95f, fz + 0.05f, 0.9f, 0.05f, 0.5f, lit)
        b.sway = 0f
        // The opening under the hearth, ash and a little glow
        ob(b, fx, 0.3f, fz + 0.62f, 1.1f, 0.42f, 0.08f, soot)
        // Hood and chimney of brick, against the tower
        b.tri3(fx - 1.05f, 1.6f, fz + 0.75f, fx + 1.05f, 1.6f, fz + 0.75f, fx + 0.45f, 2.7f, fz - 0.1f, brick, 0f, 0f, 0f)
        b.tri3(fx - 1.05f, 1.6f, fz + 0.75f, fx + 0.45f, 2.7f, fz - 0.1f, fx - 0.45f, 2.7f, fz - 0.1f, brick, 0f, 0f, 0f)
        for (sd in intArrayOf(-1, 1)) b.tri3(fx + sd * 1.05f, 1.6f, fz + 0.75f, fx + sd * 1.05f, 1.6f, fz - 0.65f, fx + sd * 0.45f, 2.7f, fz - 0.1f, brickDk, 0f, 0f, 0f)
        ob(b, fx, 1.55f, fz + 0.72f, 2.2f, 0.12f, 0.12f, brickDk)
        ob(b, fx, 1.2f, fz - 0.55f, 1.9f, 0.7f, 0.25f, brick)
        ob(b, fx, 3.2f, fz - 0.15f, 0.9f, 1.1f, 0.8f, brick)
        ob(b, fx, 3.78f, fz - 0.15f, 1.0f, 0.1f, 0.9f, brickDk)
        for (sd in intArrayOf(-1, 1)) ob(b, fx + sd * 1.0f, 1.25f, fz + 0.6f, 0.14f, 0.7f, 0.14f, brickDk)
        // Bellows on the left of the hearth: two boards and a leather bag, its nozzle into the fire
        val bx = fx - 1.35f; val bz = fz + 0.25f
        ob(b, bx, 0.75f, bz, 0.5f, 0.05f, 0.8f, wood, 0f, 0f, 12f)
        ob(b, bx, 0.55f, bz, 0.5f, 0.05f, 0.8f, wood, 0f, 0f, -6f)
        ob(b, bx, 0.65f, bz, 0.42f, 0.16f, 0.66f, hide)
        ob(b, bx + 0.32f, 0.66f, bz + 0.1f, 0.3f, 0.06f, 0.06f, iron)
        ob(b, bx - 0.1f, 0.78f, bz - 0.55f, 0.06f, 0.06f, 0.4f, woodDk)
        ob(b, bx, 0.25f, bz, 0.12f, 0.5f, 0.12f, woodDk)
        // The anvil on its stump
        val ax = Land.ANVIL[0]; val az = Land.ANVIL[1]
        shaft(b, ax, az, 0f, 0.5f, 0.36f, 0.32f, 10, woodDk, 0.95f)
        lid(b, ax, az, 0.5f, 0.32f, 10, wood)
        ob(b, ax, 0.56f, az, 0.38f, 0.12f, 0.26f, iron)
        ob(b, ax, 0.66f, az, 0.26f, 0.1f, 0.18f, iron)
        ob(b, ax, 0.78f, az, 0.6f, 0.14f, 0.26f, iron)
        b.tri3(ax + 0.3f, 0.85f, az - 0.12f, ax + 0.3f, 0.85f, az + 0.12f, ax + 0.62f, 0.8f, az, iron, 0f, 0f, 0f)
        b.tri3(ax + 0.3f, 0.71f, az - 0.12f, ax + 0.62f, 0.8f, az, ax + 0.3f, 0.71f, az + 0.12f, iron, 0f, 0f, 0f)
        b.tri3(ax + 0.3f, 0.85f, az + 0.12f, ax + 0.3f, 0.71f, az + 0.12f, ax + 0.62f, 0.8f, az, iron, 0f, 0f, 0f)
        b.tri3(ax + 0.3f, 0.85f, az - 0.12f, ax + 0.62f, 0.8f, az, ax + 0.3f, 0.71f, az - 0.12f, iron, 0f, 0f, 0f)
        ob(b, ax - 0.34f, 0.81f, az, 0.08f, 0.08f, 0.22f, iron)
        // A quenching trough of water, a pair of tongs resting on it
        val qx = Land.CAMP[0] - 9.2f; val qz = Land.CAMP[1] - 1.8f
        ob(b, qx, 0.3f, qz, 0.6f, 0.6f, 1.0f, woodDk, 8f)
        ob(b, qx, 0.56f, qz, 0.5f, 0.04f, 0.9f, rgb(0x1E2A30), 8f)
        for (k in 0..1) ob(b, qx, 0.15f + k * 0.3f, qz, 0.64f, 0.05f, 1.04f, iron, 8f)
        ob(b, qx + 0.1f, 0.63f, qz + 0.1f, 0.05f, 0.04f, 0.7f, iron, 20f)
        // A rack of finished blades leaning against a rail
        val rx = Land.CAMP[0] - 10.7f; val rz = Land.CAMP[1] - 2.3f
        for (sd in intArrayOf(-1, 1)) ob(b, rx, 0.6f, rz + sd * 0.8f, 0.1f, 1.2f, 0.1f, woodDk)
        ob(b, rx, 1.1f, rz, 0.1f, 0.08f, 1.8f, wood)
        ob(b, rx, 0.15f, rz, 0.1f, 0.06f, 1.8f, wood)
        val bladeC = rgb(0x8E949C)
        for (k in 0 until 4) {
            val z = rz - 0.6f + k * 0.4f
            val len = if (k == 1) 1.4f else 1.15f
            val w = if (k == 1) 0.2f else 0.08f
            ob(b, rx + 0.18f, len * 0.5f + 0.05f, z, 0.03f, len, w, bladeC, 90f, 0f, -10f)
            ob(b, rx + 0.2f + sin(10f * M4.DEG) * len, len + 0.12f, z, 0.05f, 0.3f, 0.05f, woodDk, 90f, 0f, -10f)
            ob(b, rx + 0.2f + sin(10f * M4.DEG) * (len - 0.02f), len - 0.02f, z, 0.06f, 0.04f, 0.22f, gold, 90f, 0f, -10f)
        }
    }

    /** The quest board: a roofed board on two posts, notices pinned to it, each with a wax seal. */
    private fun board(b: MeshBuilder) {
        val bx = Land.BOARD[0]; val bz = Land.BOARD[1]
        val wood = rgb(0x6A4A2E); val woodDk = rgb(0x4A3220); val paper = rgb(0xE6D8B8); val paperDk = rgb(0xCDBB94); val seal = rgb(0x9A2A22)
        for (sd in intArrayOf(-1, 1)) ob(b, bx + sd * 0.95f, 1.15f, bz, 0.14f, 2.3f, 0.14f, woodDk)
        ob(b, bx, 1.55f, bz, 1.8f, 1.1f, 0.08f, wood)
        ob(b, bx, 2.13f, bz, 1.95f, 0.07f, 0.12f, woodDk)
        ob(b, bx, 0.97f, bz, 1.95f, 0.07f, 0.12f, woodDk)
        // A little roof of two boards
        for (sd in intArrayOf(-1, 1)) ob(b, bx, 2.42f, bz + sd * 0.2f, 2.2f, 0.05f, 0.5f, beam, 0f, sd * 30f, 0f)
        // Notices
        val spots = arrayOf(floatArrayOf(-0.55f, 1.75f, 4f), floatArrayOf(0.05f, 1.8f, -3f), floatArrayOf(0.6f, 1.7f, 6f),
            floatArrayOf(-0.4f, 1.28f, -5f), floatArrayOf(0.3f, 1.3f, 2f))
        for ((k, sp) in spots.withIndex()) {
            ob(b, bx + sp[0], sp[1], bz + 0.05f, 0.42f, 0.36f, 0.01f, if (k % 2 == 0) paper else paperDk, 0f, 0f, sp[2])
            ob(b, bx + sp[0], sp[1] - 0.06f, bz + 0.06f, 0.3f, 0.02f, 0.01f, rgb(0x5A4A3A), 0f, 0f, sp[2])
            ob(b, bx + sp[0], sp[1] + 0.06f, bz + 0.06f, 0.24f, 0.02f, 0.01f, rgb(0x5A4A3A), 0f, 0f, sp[2])
            ob(b, bx + sp[0] + 0.12f, sp[1] - 0.12f, bz + 0.065f, 0.06f, 0.06f, 0.012f, seal, 0f, 0f, 45f)
            ob(b, bx + sp[0], sp[1] + 0.16f, bz + 0.065f, 0.03f, 0.03f, 0.02f, iron)
        }
    }

    /** An iron grate over the campfire, with skewers of meat on it: the camp's grill. */
    private fun grill(b: MeshBuilder) {
        val gx = Land.GRILL[0]; val gz = Land.GRILL[1]
        val meat = rgb(0x8A3A2A); val meatDk = rgb(0x5A2418); val fat = rgb(0xD8B88A)
        // Four stones to rest it on, the grate across them
        for (k in 0 until 4) { val a = 0.785f + k * 1.5708f; ob(b, gx + sin(a) * 0.55f, 0.18f, gz + cos(a) * 0.55f, 0.28f, 0.36f, 0.28f, stoneDk, k * 23f) }
        ob(b, gx, 0.38f, gz, 1.0f, 0.03f, 1.0f, rust)
        for (k in 0 until 6) ob(b, gx - 0.45f + k * 0.18f, 0.41f, gz, 0.025f, 0.03f, 0.95f, iron)
        // Skewers of meat on the grate
        for (k in 0 until 3) {
            val zz = gz - 0.28f + k * 0.28f
            ob(b, gx, 0.45f, zz, 0.9f, 0.015f, 0.015f, iron)
            for (j in 0 until 4) ob(b, gx - 0.3f + j * 0.2f, 0.47f, zz, 0.12f, 0.09f, 0.1f, if ((j + k) % 2 == 0) meat else meatDk, j * 17f + k * 9f)
            ob(b, gx + 0.38f, 0.47f, zz, 0.06f, 0.06f, 0.06f, fat)
        }
    }

    /** The trader's stall: a counter under a striped awning, crates and sacks of goods, a set of scales. */
    private fun stall(b: MeshBuilder, rnd: Random) {
        val sx = Land.STALL[0]; val sz = Land.STALL[1]
        val wood = rgb(0x7A5634); val woodDk = rgb(0x4A3220); val awn = rgb(0xB84A3A); val awn2 = rgb(0xE6D2A8)
        val sack = rgb(0xA8946A); val brass = rgb(0xB8913E)
        // The counter (facing the camp, -x), posts, and the awning in stripes
        ob(b, sx, 0.5f, sz, 0.8f, 1.0f, 2.4f, wood)
        ob(b, sx - 0.02f, 1.02f, sz, 0.9f, 0.06f, 2.5f, woodDk)
        for (sd in intArrayOf(-1, 1)) for (bk in intArrayOf(-1, 1)) ob(b, sx + bk * 0.5f + 0.45f, 1.25f, sz + sd * 1.25f, 0.09f, 2.5f, 0.09f, woodDk)
        for (k in 0 until 6) ob(b, sx + 0.45f, 2.55f, sz - 1.35f + k * 0.54f + 0.27f, 1.6f, 0.05f, 0.54f, if (k % 2 == 0) awn else awn2, 0f, 0f, -12f)
        // On the counter: scales, a few bottles, a ledger
        ob(b, sx - 0.1f, 1.08f, sz - 0.7f, 0.04f, 0.3f, 0.04f, brass)
        ob(b, sx - 0.1f, 1.23f, sz - 0.7f, 0.04f, 0.02f, 0.4f, brass)
        for (sd in intArrayOf(-1, 1)) ob(b, sx - 0.1f, 1.18f, sz - 0.7f + sd * 0.18f, 0.12f, 0.02f, 0.12f, brass)
        for (k in 0 until 3) shaft(b, sx - 0.15f, sz + 0.3f + k * 0.16f, 1.05f, 1.28f, 0.05f, 0.03f, 6, if (k == 1) rgb(0x3A6A4A) else rgb(0x6A3A2A), 1f)
        ob(b, sx - 0.15f, 1.07f, sz - 0.1f, 0.3f, 0.04f, 0.22f, rgb(0x5A3A2A), 20f)
        // Goods round about: crates, sacks, a rolled hide
        ob(b, sx + 0.9f, 0.35f, sz + 1.6f, 0.7f, 0.7f, 0.7f, wood, 15f)
        ob(b, sx + 0.9f, 0.85f, sz + 1.6f, 0.5f, 0.3f, 0.5f, woodDk, 40f)
        for (k in 0 until 3) b.sphere(sx + 0.4f + k * 0.35f, 0.3f, sz - 1.7f - (k % 2) * 0.3f, 0.32f, 3, 8, vary(sack, rnd, 0.06f), 1.0f, 0.9f)
        shaft(b, sx + 1.1f, sz - 1.4f, 0.25f, 0.25f, 0.25f, 0.25f, 8, rgb(0x8A6A4A), 1f)
    }

    /** The challenge board: a wider board under its own little roof, jobs pinned up with gold-sealed notes. */
    private fun challengeBoard(b: MeshBuilder) {
        val bx = Land.CHALLENGE[0]; val bz = Land.CHALLENGE[1]
        val wood = rgb(0x5A4030); val woodDk = rgb(0x3A2818); val paper = rgb(0xE6D8B8); val goldSeal = rgb(0xD8A83A)
        for (sd in intArrayOf(-1, 1)) ob(b, bx + sd * 0.95f, 1.15f, bz, 0.14f, 2.3f, 0.14f, woodDk)
        ob(b, bx, 1.55f, bz, 1.8f, 1.1f, 0.08f, wood)
        ob(b, bx, 2.13f, bz, 1.95f, 0.07f, 0.12f, woodDk)
        ob(b, bx, 0.97f, bz, 1.95f, 0.07f, 0.12f, woodDk)
        for (sd in intArrayOf(-1, 1)) ob(b, bx, 2.42f, bz + sd * 0.2f, 2.2f, 0.05f, 0.5f, rgb(0x6A2A22), 0f, sd * 30f, 0f)
        for (k in 0 until 3) {
            val x = bx - 0.55f + k * 0.55f
            ob(b, x, 1.6f, bz + 0.05f, 0.42f, 0.6f, 0.01f, paper, 0f, 0f, (k - 1) * 3f)
            for (j in 0 until 3) ob(b, x, 1.75f - j * 0.12f, bz + 0.06f, 0.3f, 0.02f, 0.01f, rgb(0x5A4A3A), 0f, 0f, (k - 1) * 3f)
            ob(b, x, 1.38f, bz + 0.065f, 0.09f, 0.09f, 0.012f, goldSeal, 0f, 0f, 45f)
        }
        // A sign above: a coin
        shaft(b, bx, bz + 0.07f, 2.45f, 2.47f, 0.2f, 0.2f, 12, goldSeal, 1f)
    }

    /** The training yard: a ring of posts with a rope, straw on the stones, the practice post in the middle. */
    private fun yard(b: MeshBuilder) {
        val yx = Land.YARD[0]; val yz = Land.YARD[1]
        val wood = rgb(0x6A4A2E); val rope = rgb(0xB8A070); val straw = rgb(0xC8AA5A)
        b.annulus(0f, 5.2f, 0.02f, 24, straw, yx, yz)
        for (k in 0 until 10) {
            val a = k / 10f * 6.283f
            val a2 = (k + 1) / 10f * 6.283f
            // (the way in, toward camp: no rope across it)
            ob(b, yx + sin(a) * 5.6f, 0.55f, yz + cos(a) * 5.6f, 0.14f, 1.1f, 0.14f, wood)
            if (k != 3) {
                val mx = (sin(a) + sin(a2)) / 2 * 5.6f; val mz = (cos(a) + cos(a2)) / 2 * 5.6f
                ob(b, yx + mx, 0.95f, yz + mz, 3.5f, 0.04f, 0.04f, rope, atan2(sin(a2) - sin(a), cos(a2) - cos(a)) / M4.DEG + 90f)
            }
        }
        // Bales of straw to sit on
        for (k in 0 until 2) ob(b, yx + 6.6f, 0.3f, yz - 1.5f + k * 1.2f, 0.8f, 0.6f, 1.1f, straw, 5f + k * 10f)
    }

    /** Paving in running courses, worn and scorched, with missing flags and weeds in the cracks. */
    private fun paving(b: MeshBuilder, rnd: Random) {
        b.annulus(0f, 47.5f, -0.005f, 64, mortar)
        val row = 1.55f
        var z = -47f
        var ri = 0
        while (z < 47f) {
            var x = -47f + (ri % 3) * 0.6f
            while (x < 47f) {
                val len = 1.3f + rnd.nextFloat() * 1.3f
                val cx = x + len / 2; val cz = z + row / 2
                x += len
                val r = sqrt(cx * cx + cz * cz)
                if (r > 46.6f || r < 8.0f) continue
                if (Land.TREES.any { abs(cx - it[0]) < 2.1f && abs(cz - it[1]) < 2.1f }) continue
                if (rnd.nextFloat() < 0.035f) continue // a flag missing: bare earth
                var c = vary(stone, rnd, 0.14f)
                // Scorched black where fire has burned, greener toward the walls
                val scorch = (fbm(cx * 0.09f + 3f, cz * 0.09f) - 0.55f) * 3f
                if (scorch > 0f) c = mix(c, soot, min(0.75f, scorch))
                if (r > 41f) c = mix(c, moss, ((r - 41f) / 6f) * 0.45f * fbm(cx * 0.3f, cz * 0.3f))
                val h = 0.04f + rnd.nextFloat() * 0.03f
                val tilt = if (rnd.nextFloat() < 0.08f) (rnd.nextFloat() - 0.5f) * 4f else 0f
                if (rnd.nextFloat() < 0.06f) {
                    // Cracked across: two halves, one sunk a little
                    ob(b, cx - len * 0.26f, h / 2, cz, len * 0.46f, h, row - 0.1f, c, 0f, tilt, 0f)
                    ob(b, cx + len * 0.25f, h / 2 - 0.015f, cz, len * 0.46f, h, row - 0.1f, shade(c, 0.9f), 0f, 0f, 2f)
                } else ob(b, cx, h / 2, cz, len - 0.08f, h, row - 0.08f, c, 0f, tilt, 0f)
            }
            z += row; ri++
        }
        // Weeds and dry grass pushing up between the stones, thicker toward the walls
        for (i in 0 until 1300) {
            val a = rnd.nextFloat() * 6.283f
            val r = 8f + sqrt(rnd.nextFloat()) * 38.5f
            if (rnd.nextFloat() > 0.35f + r / 60f) continue
            val x = sin(a) * r; val z = cos(a) * r
            val c = vary(if (rnd.nextFloat() < 0.5f) weed else weedDry, rnd, 0.15f)
            val hgt = 0.15f + rnd.nextFloat() * 0.35f
            for (k in 0 until 3) {
                val ba = rnd.nextFloat() * 6.283f
                val bx = x + sin(ba) * 0.08f; val bz = z + cos(ba) * 0.08f
                val lean = (rnd.nextFloat() - 0.5f) * 0.25f
                b.tri3(bx - 0.03f, 0.03f, bz, bx + 0.03f, 0.03f, bz, bx + lean, hgt, bz + lean * 0.6f, c, 0f, 0f, 0.6f)
            }
        }
    }

    /** At the centre: a great sunburst of light and dark stone in rings, with a bronze heart. */
    private fun mosaic(b: MeshBuilder) {
        val rnd = Random(5)
        val light = rgb(0xB6A68C); val dark = rgb(0x5A4E46); val bronze = rgb(0x9A7440)
        b.annulus(0f, 1.3f, 0.065f, 24, bronze)
        b.annulus(1.3f, 1.45f, 0.06f, 24, iron)
        var r0 = 1.45f
        var ring = 0
        val up = floatArrayOf(0f, 1f, 0f)
        while (r0 < 7.8f) {
            val r1 = r0 + 0.82f
            val n = ((r0 + r1) * PI / 1.25f).toInt().coerceAtLeast(8)
            for (i in 0 until n) {
                val a0 = i * 2f * PI.toFloat() / n + 0.012f; val a1 = (i + 1) * 2f * PI.toFloat() / n - 0.012f
                val am = (a0 + a1) / 2
                // Twelve rays of pale stone, widening outward; the last ring a dark border
                val ray = abs(wrapAngle(am * 12f) / 12f) < 0.045f + 0.012f * ring
                var c = if (r1 > 7.7f) dark else if (ray) light else if (ring % 2 == 0) stoneDk else shade(dark, 1.2f)
                c = vary(c, rnd, 0.08f)
                val y = 0.055f
                val pIn0 = floatArrayOf(sin(a0) * (r0 + 0.04f), y, cos(a0) * (r0 + 0.04f)); val pIn1 = floatArrayOf(sin(a1) * (r0 + 0.04f), y, cos(a1) * (r0 + 0.04f))
                val pOut0 = floatArrayOf(sin(a0) * (r1 - 0.04f), y, cos(a0) * (r1 - 0.04f)); val pOut1 = floatArrayOf(sin(a1) * (r1 - 0.04f), y, cos(a1) * (r1 - 0.04f))
                b.quad(arrayOf(pIn0, pIn1, pOut1, pOut0), up, c)
                b.quad(arrayOf(floatArrayOf(pOut0[0], 0f, pOut0[2]), floatArrayOf(pOut1[0], 0f, pOut1[2]), pOut1, pOut0), floatArrayOf(sin(am), 0f, cos(am)), shade(c, 0.7f))
            }
            r0 = r1; ring++
        }
        // A scorched ring where something huge has landed before
        for (i in 0 until 40) {
            val a = i / 40f * 6.283f
            ob(b, sin(a) * 4.6f, 0.07f, cos(a) * 4.6f, 0.9f, 0.01f, 0.4f, soot, a / M4.DEG + 90f)
        }
    }

    /** A column: stepped plinth, moulded base, fluted shaft; whole ones keep their capital, broken ones end jagged. */
    private fun column(b: MeshBuilder, x: Float, z: Float, r: Float, h: Float, i: Int, rnd: Random) {
        val c = vary(stone, rnd, 0.06f)
        ob(b, x, 0.25f, z, 3.8f, 0.5f, 3.8f, shade(c, 0.85f))
        ob(b, x, 0.68f, z, 3.2f, 0.36f, 3.2f, c)
        shaft(b, x, z, 0.86f, 1.12f, r * 1.24f, r * 1.2f, 20, c, 0.95f)
        shaft(b, x, z, 1.12f, 1.3f, r * 1.12f, r * 1.04f, 20, shade(c, 0.9f), 0.95f)
        val broken = h < 6f
        val top = if (broken) h - 0.7f else h - 1.1f
        shaft(b, x, z, 1.3f, top, r, r * 0.93f, 20, c, 0.84f)
        // Cracks and soot streaks down the shaft
        for (k in 0 until 3) {
            val a = rnd.nextFloat() * 6.283f
            ob(b, x + sin(a) * (r * 0.96f), 1.3f + (top - 1.3f) * (0.3f + k * 0.2f), z + cos(a) * (r * 0.96f), 0.04f, (top - 1.3f) * 0.35f, 0.04f, soot, a / M4.DEG, 0f, (rnd.nextFloat() - 0.5f) * 20f)
        }
        if (!broken) {
            shaft(b, x, z, top, top + 0.55f, r * 0.93f, r * 1.32f, 20, shade(c, 1.05f), 0.95f)
            ob(b, x, top + 0.8f, z, 3.4f, 0.5f, 3.4f, shade(c, 1.08f))
            ob(b, x, top + 1.12f, z, 3.0f, 0.16f, 3.0f, shade(c, 0.9f))
            // A stub of the fallen lintel still resting on top
            if (i % 2 == 0) ob(b, x, top + 1.6f, z, 4.2f, 0.8f, 1.6f, shade(c, 0.95f), atan2(x, z) / M4.DEG + 90f)
        } else {
            // A jagged break: wedges of differing height around the top
            lid(b, x, z, top, r * 0.93f, 20, shade(c, 0.75f))
            for (k in 0 until 7) {
                val a = k / 7f * 6.283f + rnd.nextFloat() * 0.3f
                val hh = 0.2f + rnd.nextFloat() * 0.9f
                ob(b, x + sin(a) * r * 0.6f, top + hh / 2, z + cos(a) * r * 0.6f, r * 0.75f, hh, r * 0.55f, shade(c, 0.85f + rnd.nextFloat() * 0.2f), a / M4.DEG, (rnd.nextFloat() - 0.5f) * 14f, (rnd.nextFloat() - 0.5f) * 14f)
            }
        }
        // Ivy climbing some of them
        if (i % 3 == 0) {
            b.sway = 0.25f
            for (k in 0 until 26) {
                val a = 0.4f + rnd.nextFloat() * 1.6f + i
                val y = 1.3f + rnd.nextFloat() * (top - 1.6f) * (1f - rnd.nextFloat() * 0.5f)
                ob(b, x + sin(a) * (r * 0.97f), y, z + cos(a) * (r * 0.97f), 0.5f + rnd.nextFloat() * 0.4f, 0.4f + rnd.nextFloat() * 0.5f, 0.06f, vary(ivy, rnd, 0.2f), a / M4.DEG)
            }
            b.sway = 0f
        }
    }

    /** A brazier: a stone pedestal, an iron bowl on claws, the coals glowing in it. */
    private fun brazier(b: MeshBuilder, x: Float, z: Float) {
        ob(b, x, 0.12f, z, 1.3f, 0.24f, 1.3f, stoneDk)
        ob(b, x, 0.6f, z, 0.9f, 0.8f, 0.9f, stone)
        ob(b, x, 1.06f, z, 1.15f, 0.14f, 1.15f, stoneLt)
        for (k in 0 until 4) {
            val a = k * PI.toFloat() / 2 + PI.toFloat() / 4
            ob(b, x + sin(a) * 0.36f, 1.25f, z + cos(a) * 0.36f, 0.08f, 0.4f, 0.08f, iron, a / M4.DEG)
        }
        shaft(b, x, z, 1.25f, 1.62f, 0.32f, 0.62f, 14, iron, 0.8f)
        shaft(b, x, z, 1.6f, 1.66f, 0.66f, 0.66f, 14, rust, 0.9f)
        b.sway = 4f
        lid(b, x, z, 1.56f, 0.58f, 14, coals)
        b.sway = 0f
        // Soot blackening the stones round it
        b.annulus(0.9f, 2.1f, 0.075f, 18, soot, x, z)
    }

    /** Swords of the knights who came before, standing where they fell; their shields lying near. */
    private fun fallen(b: MeshBuilder, rnd: Random) {
        val blade = rgb(0x6E6A66)
        var made = 0
        var tries = 0
        while (made < 14 && tries < 200) {
            tries++
            val a = rnd.nextFloat() * 6.283f
            val r = 10f + rnd.nextFloat() * 21f
            val x = sin(a) * r; val z = cos(a) * r
            if (Land.TREES.any { (x - it[0]) * (x - it[0]) + (z - it[1]) * (z - it[1]) < 16f }) continue
            if (abs(x) < 3f && z < -10f) continue // (not in the way in)
            made++
            val yaw = rnd.nextFloat() * 360f; val tilt = 8f + rnd.nextFloat() * 18f
            val c = vary(blade, rnd, 0.15f)
            val up = rot(0f, 1f, 0f, yaw, tilt, 0f).copyOf()
            fun at(d: Float) = floatArrayOf(x + up[0] * d, up[1] * d, z + up[2] * d)
            val m = at(0.42f); ob(b, m[0], m[1], m[2], 0.07f, 0.85f, 0.015f, c, yaw, tilt, 0f)
            val g = at(0.88f); ob(b, g[0], g[1], g[2], 0.3f, 0.04f, 0.05f, iron, yaw, tilt, 0f)
            val gr = at(1.0f); ob(b, gr[0], gr[1], gr[2], 0.035f, 0.2f, 0.035f, beam, yaw, tilt, 0f)
            val pm = at(1.13f); ob(b, pm[0], pm[1], pm[2], 0.07f, 0.06f, 0.07f, rust, yaw, tilt, 0f)
            if (rnd.nextFloat() < 0.45f) {
                // A shield fallen face-up beside it, its paint long faded
                val sa = rnd.nextFloat() * 6.283f
                val sx = x + sin(sa) * 1.1f; val sz = z + cos(sa) * 1.1f
                val sc = vary(if (rnd.nextBoolean()) rgb(0x5A3A30) else rgb(0x3A4250), rnd, 0.1f)
                ob(b, sx, 0.09f, sz, 0.6f, 0.04f, 0.5f, sc, rnd.nextFloat() * 360f, (rnd.nextFloat() - 0.5f) * 10f, (rnd.nextFloat() - 0.5f) * 10f)
                ob(b, sx, 0.11f, sz, 0.12f, 0.04f, 0.12f, iron)
            }
        }
    }

    /** The curtain wall: thick, battlemented, buttressed, with stone courses, arrow slits and ivy; broken open in two places. */
    private fun wall(b: MeshBuilder, rnd: Random) {
        val n = 48
        val segLen = (2 * PI * WALL_R / n).toFloat() + 0.12f
        for (i in 0 until n) {
            val a = (i + 0.5f) / n * 2 * PI.toFloat()
            if (abs(wrapAngle(a - GATE)) < 0.2f) continue // the gatehouse stands here
            val br = breach(a)
            // The middle of each breach is knocked clean away: the way through for the beasts (and for you)
            if (Atlas.breachOpen(a)) continue
            val c = vary(stone, rnd, 0.07f)
            val full = 11f + fbm(a * 3f, 2f) * 2.5f
            if (br > 0f) {
                // Broken open: a ragged stub, stones stepping down into the gap
                val stub = full * (1f - br) * 0.7f + 0.8f
                for (k in 0 until 4) {
                    val hh = stub * (0.6f + rnd.nextFloat() * 0.6f)
                    val off = (k - 1.5f) / 4f * segLen
                    val ta = a + off / WALL_R
                    ringBox(b, ta, WALL_R + (rnd.nextFloat() - 0.5f) * 0.6f, 0f, segLen / 4f + 0.1f, hh, WALL_T * (0.7f + rnd.nextFloat() * 0.3f), shade(c, 0.85f + rnd.nextFloat() * 0.2f))
                }
                continue
            }
            ringBox(b, a, WALL_R, 0f, segLen, full, WALL_T, c)
            // The wall-walk's inner parapet and the merlons along the outer edge
            ringBox(b, a, WALL_R - WALL_T / 2 + 0.25f, full, segLen, 0.9f, 0.5f, shade(c, 0.95f))
            for (k in 0 until 3) {
                val ta = a + ((k - 1f) / 3f * segLen) / WALL_R
                ringBox(b, ta, WALL_R + WALL_T / 2 - 0.35f, full, segLen / 3f * 0.55f, 1.5f, 0.7f, shade(c, 0.9f + rnd.nextFloat() * 0.15f))
            }
            ringBox(b, a, WALL_R + WALL_T / 2 - 0.35f, full, segLen, 0.35f, 0.75f, shade(c, 0.85f))
            // On the courtyard face: courses of darker stone, an arrow slit, and a buttress every other length
            val face = WALL_R - WALL_T / 2
            for (k in 1..3) ringBox(b, a, face - 0.02f, k * 2.9f, segLen, 0.16f, 0.1f, shade(c, 0.72f))
            ringBox(b, a, face - 0.04f, 0f, segLen, 0.5f, 0.2f, stoneDk)
            if (i % 2 == 0) {
                ringBox(b, a, face - 0.6f, 0f, 1.6f, full * 0.62f, 1.3f, shade(c, 0.92f))
                ringBox(b, a, face - 0.35f, full * 0.62f, 1.3f, full * 0.22f, 0.8f, shade(c, 0.95f))
                ob(b, sin(a) * (face - 0.75f), full * 0.62f, cos(a) * (face - 0.75f), 1.62f, 0.3f, 1.0f, shade(c, 0.8f), a / M4.DEG, -35f, 0f)
            } else {
                ringBox(b, a, face - 0.03f, 5.2f, 0.28f, 1.6f, 0.1f, mortar)
                ringBox(b, a, face - 0.03f, 6.85f, 0.5f, 0.12f, 0.1f, stoneDk)
            }
            // Ivy creeping up from the ground
            if (rnd.nextFloat() < 0.45f) {
                b.sway = 0.18f
                val base = rnd.nextFloat() * segLen - segLen / 2
                for (k in 0 until 10) {
                    val ta = a + (base + (rnd.nextFloat() - 0.5f) * 2.4f) / WALL_R
                    val y = rnd.nextFloat() * full * (0.3f + rnd.nextFloat() * 0.5f)
                    ringBox(b, ta, face - 0.06f, y, 0.5f + rnd.nextFloat() * 0.7f, 0.4f + rnd.nextFloat() * 0.6f, 0.07f, vary(ivy, rnd, 0.25f))
                }
                b.sway = 0f
            }
        }
        // Moss along the foot of the wall all round, where it meets the paving
        b.annulus(45.6f, 46.8f, 0.03f, 96, mix(mortar, moss, 0.3f))
    }

    /** A round tower on the wall: banded stone, slit windows (a few lit), battlements, a slate roof; one burnt out and open. */
    private fun tower(b: MeshBuilder, a: Float, ruined: Boolean, rnd: Random) {
        val r = 5.2f
        val tx = sin(a) * (WALL_R + 0.5f); val tz = cos(a) * (WALL_R + 0.5f)
        val h = if (ruined) 17f else 21f + rnd.nextFloat() * 4f
        val c = vary(stone, rnd, 0.05f)
        shaft(b, tx, tz, 0f, 1.5f, r * 1.12f, r * 1.04f, 22, shade(c, 0.85f), 0.93f)
        var y = 1.5f
        var band = 0
        while (y < h - 0.01f) {
            val y1 = min(h, y + 3.2f)
            shaft(b, tx, tz, y, y1, r, r, 22, if (band % 2 == 0) c else shade(c, 0.94f), 0.9f)
            if (y1 < h) shaft(b, tx, tz, y1 - 0.15f, y1 + 0.05f, r * 1.03f, r * 1.03f, 22, shade(c, 0.75f), 1f)
            y = y1; band++
        }
        // Slit windows round it, some glowing from fires within
        for (k in 0 until 10) {
            val wa = k / 10f * 6.283f + a
            for (lvl in 0..1) {
                val wy = 6f + lvl * 7f + (k % 2) * 1.2f
                if (wy > h - 2f) continue
                val glow = !ruined && rnd.nextFloat() < 0.35f
                if (glow) b.sway = 4f
                ob(b, tx + sin(wa) * (r + 0.01f), wy, tz + cos(wa) * (r + 0.01f), 0.35f, 1.5f, 0.08f, if (glow) lit else mortar, wa / M4.DEG)
                b.sway = 0f
                ob(b, tx + sin(wa) * (r + 0.03f), wy + 0.85f, tz + cos(wa) * (r + 0.03f), 0.6f, 0.2f, 0.12f, shade(c, 0.8f), wa / M4.DEG)
            }
        }
        if (!ruined) {
            // A corbelled crown, merlons, then the roof
            shaft(b, tx, tz, h, h + 0.8f, r, r * 1.14f, 22, shade(c, 0.88f), 0.9f)
            lid(b, tx, tz, h + 0.8f, r * 1.14f, 22, shade(c, 0.7f))
            for (k in 0 until 16) {
                val ma = k / 16f * 6.283f
                ob(b, tx + sin(ma) * r * 1.08f, h + 1.5f, tz + cos(ma) * r * 1.08f, 1.0f, 1.4f, 0.5f, shade(c, 0.9f + (k % 3) * 0.05f), ma / M4.DEG)
            }
            shaft(b, tx, tz, h + 0.8f, h + 10.5f, r * 0.98f, 0.05f, 22, slate, 0.86f)
            // Dormers with lit windows, and an iron finial
            for (k in 0 until 4) {
                val da = k / 4f * 6.283f + a + 0.4f
                ob(b, tx + sin(da) * r * 0.62f, h + 3.6f, tz + cos(da) * r * 0.62f, 0.9f, 1.4f, 1.4f, shade(slate, 1.15f), da / M4.DEG, -20f, 0f)
                b.sway = 4f
                ob(b, tx + sin(da) * r * 0.75f, h + 3.5f, tz + cos(da) * r * 0.75f, 0.4f, 0.7f, 0.05f, lit, da / M4.DEG, -20f, 0f)
                b.sway = 0f
            }
            shaft(b, tx, tz, h + 10.3f, h + 12.5f, 0.12f, 0.02f, 6, iron, 1f)
        } else {
            // Burnt out: no roof, the top broken in steps, charred beams standing out against the sky
            for (k in 0 until 14) {
                val ma = k / 14f * 6.283f
                val hh = rnd.nextFloat() * 2.8f
                ob(b, tx + sin(ma) * r * 0.92f, h + hh / 2, tz + cos(ma) * r * 0.92f, 2.4f, hh + 0.01f, 0.9f, shade(c, 0.6f + rnd.nextFloat() * 0.3f), ma / M4.DEG + 90f)
            }
            for (k in 0 until 6) {
                val ba = rnd.nextFloat() * 6.283f
                ob(b, tx + sin(ba) * r * 0.5f, h - 0.5f + rnd.nextFloat() * 2f, tz + cos(ba) * r * 0.5f, 0.3f, 0.3f, r * 1.7f, beam, ba / M4.DEG, (rnd.nextFloat() - 0.5f) * 40f, (rnd.nextFloat() - 0.5f) * 30f)
            }
            for (k in 0 until 8) {
                val sa = rnd.nextFloat() * 6.283f
                ob(b, tx + sin(sa) * (r + 0.02f), h - 1f - rnd.nextFloat() * 6f, tz + cos(sa) * (r + 0.02f), 1.2f + rnd.nextFloat(), 3f + rnd.nextFloat() * 3f, 0.05f, soot, sa / M4.DEG)
            }
        }
    }

    /** The gatehouse behind you: two square towers and a pointed archway, the portcullis half raised over the dark. */
    private fun gatehouse(b: MeshBuilder, rnd: Random) {
        val a = GATE
        val c = vary(stone, rnd, 0.05f)
        val yaw = a / M4.DEG
        for (sd in intArrayOf(-1, 1)) {
            val ta = a + sd * 0.15f
            val x = sin(ta) * (WALL_R + 0.5f); val z = cos(ta) * (WALL_R + 0.5f)
            ob(b, x, 12f, z, 8f, 24f, 8f, c, yaw)
            ob(b, x, 0.6f, z, 8.6f, 1.2f, 8.6f, shade(c, 0.85f), yaw)
            ob(b, x, 24.4f, z, 8.8f, 0.8f, 8.8f, shade(c, 0.9f), yaw)
            for (k in 0 until 4) for (side in 0 until 4) {
                val along = (k - 1.5f) * 2.1f
                val lx = if (side < 2) along else (if (side == 2) -4.1f else 4.1f)
                val lz = if (side < 2) (if (side == 0) -4.1f else 4.1f) else along
                val p = rot(lx, 0f, lz, yaw, 0f, 0f)
                ob(b, x + p[0], 25.5f, z + p[2], 1.1f, 1.4f, 1.1f, shade(c, 0.9f), yaw)
            }
            for (lvl in 0..2) {
                val p = rot(0f, 0f, 4.02f, yaw + 180f, 0f, 0f)
                if (lvl == 2) b.sway = 4f
                ob(b, x + p[0], 8f + lvl * 5.5f, z + p[2], 0.6f, 2f, 0.1f, if (lvl == 2) lit else mortar, yaw)
                b.sway = 0f
            }
        }
        // The block over the gate, the passage dark beneath, a pointed arch of voussoirs round the opening
        val gx = sin(a) * WALL_R; val gz = cos(a) * WALL_R
        ob(b, gx, 15f, gz, 9f, 12f, WALL_T + 0.6f, c, yaw)
        // The way through, between the gatehouse towers: worn flagstones, the vault's dark underside overhead
        ob(b, gx, 0.015f, gz - 0.3f, 5.8f, 0.03f, 9.4f, shade(stoneDk, 0.85f), yaw)
        ob(b, gx, 8.95f, gz, 5.9f, 0.1f, WALL_T + 0.6f, shade(mortar, 1.2f), yaw)
        for (k in 0 until 4) ob(b, gx, 0.04f, gz - 3.5f + k * 2.3f, 5.6f, 0.02f, 0.12f, mortar, yaw)
        val front = -WALL_T / 2 - 0.35f
        arch(6.8f, 5.6f, 0.62f, 7) { x, y, len, ang, k ->
            val p = rot(x, 0f, front, yaw, 0f, 0f)
            ob(b, gx + p[0], y, gz + p[2], len + 0.1f, 0.7f, 0.5f, shade(c, if (k % 2 == 0) 1.05f else 0.92f), yaw, 0f, ang)
        }
        for (sd in intArrayOf(-1, 1)) { val p = rot(sd * 3.4f, 0f, front, yaw, 0f, 0f); ob(b, gx + p[0], 2.8f, gz + p[2], 0.7f, 5.6f, 0.5f, shade(c, 0.95f), yaw) }
        // The portcullis, half raised: iron bars, cross bars, points at the bottom
        for (k in 0 until 7) {
            val p = rot(-2.7f + k * 0.9f, 0f, -WALL_T / 2 + 0.2f, yaw, 0f, 0f)
            ob(b, gx + p[0], 8.9f, gz + p[2], 0.14f, 4.4f, 0.14f, iron, yaw)
            ob(b, gx + p[0], 6.5f, gz + p[2], 0.14f, 0.4f, 0.14f, rust, yaw, 0f, 45f)
        }
        for (k in 0 until 4) { val p = rot(0f, 0f, -WALL_T / 2 + 0.2f, yaw, 0f, 0f); ob(b, gx + p[0], 7.3f + k * 1.2f, gz + p[2], 6.2f, 0.14f, 0.14f, iron, yaw) }
    }

    /** The north side: an arcade along the wall, the keep's great door between two kneeling stone knights, the keep above. */
    private fun north(b: MeshBuilder, rnd: Random) {
        val c = vary(stoneLt, rnd, 0.04f)
        // Arcade: piers and pointed arches along the inside of the wall
        val r = 45.3f
        val step = 0.1f
        var a = -0.6f
        while (a <= 0.601f) {
            if (abs(a) < 0.17f) { a += step; continue }
            val x = sin(a) * r; val z = cos(a) * r
            ob(b, x, 0.3f, z, 1.0f, 0.6f, 1.0f, shade(c, 0.85f), a / M4.DEG)
            ob(b, x, 2.7f, z, 0.7f, 4.4f, 0.7f, c, a / M4.DEG)
            ob(b, x, 5.05f, z, 0.95f, 0.3f, 0.95f, shade(c, 1.05f), a / M4.DEG)
            val a2 = a + step
            if (a2 <= 0.601f && abs(a2) >= 0.17f) {
                val span = step * r
                val am = a + step / 2
                arch(span, 5.2f, 0.5f, 4) { lx, y, len, ang, _ ->
                    val pa = am + lx / r
                    ob(b, sin(pa) * r, y, cos(pa) * r, len + 0.05f, 0.45f, 0.6f, shade(c, 0.96f), am / M4.DEG, 0f, ang)
                }
                ringBox(b, am, r, 7.4f, span + 0.2f, 1.0f, 0.8f, shade(c, 0.9f))
                ringBox(b, am, 46.45f, 0f, span, 7.2f, 0.05f, shade(mortar, 1.3f))
            }
            a += step
        }
        // The great door into the keep: a tall pointed opening, its depths lit by a dull glow
        ob(b, 0f, 9f, 46.4f, 9.5f, 18f, 1.4f, shade(c, 0.95f))
        ob(b, 0f, 4.2f, 45.75f, 5.2f, 8.4f, 0.2f, mortar)
        b.sway = 4f
        ob(b, 0f, 2.2f, 45.86f, 3.2f, 4.4f, 0.05f, shade(lit, 0.32f))
        b.sway = 0f
        arch(5.8f, 7.2f, 0.6f, 7) { x, y, len, ang, k -> ob(b, x, y, 45.55f, len + 0.1f, 0.6f, 0.5f, shade(c, if (k % 2 == 0) 1.06f else 0.94f), 0f, 0f, ang) }
        for (sd in intArrayOf(-1, 1)) ob(b, sd * 2.9f, 3.6f, 45.55f, 0.6f, 7.2f, 0.5f, c)
        // The two kneeling knights in stone, heads bowed over their swords (one's head long since broken away)
        for (sd in intArrayOf(-1, 1)) statue(b, sd * 7.4f, 43.6f, sd < 0, rnd)
        for (k in 0 until 3) ob(b, 0f, 0.12f + k * 0.2f, 44.6f + k * 0.4f, 8f - k * 0.8f, 0.24f, 1.2f, shade(c, 0.9f - k * 0.04f))
        // The keep beyond the wall: buttressed, tall lit windows, a rose window, corner turrets, a spire
        val kz = 68f
        val kc = shade(stone, 0.9f)
        ob(b, 0f, 18f, kz, 34f, 36f, 18f, kc)
        ob(b, 0f, 36.6f, kz, 35f, 1.2f, 19f, shade(kc, 0.85f))
        for (k in 0 until 12) ob(b, -15.5f + k * 2.82f, 38.2f, kz - 9.2f, 1.4f, 2f, 0.9f, shade(kc, 0.9f))
        for (k in 0 until 5) {
            val x = -13f + k * 6.5f
            ob(b, x, 14f, kz - 9.6f, 1.6f, 28f, 1.6f, shade(kc, 0.95f))
            if (k < 4) {
                b.sway = 4f
                ob(b, x + 3.25f, 22f, kz - 9.05f, 1.4f, 7f, 0.1f, lit)
                b.sway = 0f
                ob(b, x + 3.25f, 26f, kz - 9.1f, 2f, 0.5f, 0.3f, shade(kc, 0.8f))
            }
        }
        b.sway = 4f
        for (k in 0 until 16) {
            val ra = k / 16f * 6.283f
            ob(b, sin(ra) * 2.2f, 30f + cos(ra) * 2.2f, kz - 9.05f, 0.9f, 1.4f, 0.1f, if (k % 2 == 0) lit else shade(lit, 0.7f), 0f, 0f, ra / M4.DEG)
        }
        b.sway = 0f
        for (k in 0 until 8) ob(b, 0f, 30f, kz - 9.15f, 0.25f, 5f, 0.12f, iron, 0f, 0f, k * 22.5f)
        for (sx in intArrayOf(-1, 1)) for (sz in intArrayOf(-1, 1)) {
            val x = sx * 17f; val z = kz + sz * 9f
            shaft(b, x, z, 0f, 44f, 3.4f, 3.2f, 16, kc, 0.92f)
            for (k in 0 until 10) { val ma = k / 10f * 6.283f; ob(b, x + sin(ma) * 3.3f, 44.7f, z + cos(ma) * 3.3f, 1f, 1.4f, 0.5f, shade(kc, 0.92f), ma / M4.DEG) }
            shaft(b, x, z, 44f, 53f, 3.5f, 0.05f, 16, slate, 0.86f)
        }
        shaft(b, 0f, kz + 2f, 36f, 46f, 4f, 4f, 12, kc, 0.9f)
        b.sway = 4f
        for (k in 0 until 4) { val ba = k / 4f * 6.283f + 0.4f; ob(b, sin(ba) * 4.01f, 42f, kz + 2f + cos(ba) * 4.01f, 1.2f, 3f, 0.1f, lit, ba / M4.DEG) }
        b.sway = 0f
        shaft(b, 0f, kz + 2f, 46f, 64f, 4.3f, 0.05f, 12, slate, 0.86f)
    }

    /** A knight kneeling in stone on a plinth, both hands on the pommel of a sword set point-down before him. */
    private fun statue(b: MeshBuilder, x: Float, z: Float, headless: Boolean, rnd: Random) {
        val c = rgb(0x8C867A)
        val dk = shade(c, 0.8f)
        ob(b, x, 0.7f, z, 3.6f, 1.4f, 3.6f, shade(c, 0.85f))
        ob(b, x, 1.5f, z, 3.2f, 0.2f, 3.2f, dk)
        val y0 = 1.6f
        // He faces into the courtyard (toward -z)
        ob(b, x - 0.5f, y0 + 0.45f, z + 0.3f, 0.7f, 0.9f, 1.8f, c)
        ob(b, x + 0.55f, y0 + 0.75f, z - 0.35f, 0.7f, 1.5f, 0.7f, c)
        ob(b, x + 0.55f, y0 + 1.45f, z + 0.1f, 0.72f, 0.6f, 1.3f, c)
        ob(b, x, y0 + 2.6f, z + 0.35f, 1.7f, 2.2f, 1.1f, c, 0f, -8f, 0f)
        ob(b, x, y0 + 1.65f, z + 0.35f, 1.8f, 0.6f, 1.2f, dk)
        for (sd in intArrayOf(-1, 1)) ob(b, x + sd * 1.0f, y0 + 3.4f, z + 0.35f, 0.75f, 0.5f, 1.1f, dk)
        for (sd in intArrayOf(-1, 1)) ob(b, x + sd * 0.55f, y0 + 2.6f, z - 0.35f, 0.4f, 1.3f, 0.45f, c, 0f, -35f, sd * 10f)
        ob(b, x, y0 + 2.0f, z - 0.75f, 0.55f, 0.45f, 0.5f, c)
        ob(b, x, y0 + 2.45f, z - 0.75f, 0.2f, 0.4f, 0.2f, dk)
        ob(b, x, y0 + 1.75f, z - 0.75f, 1.3f, 0.18f, 0.25f, dk)
        ob(b, x, y0 + 0.8f, z - 0.75f, 0.32f, 1.7f, 0.1f, shade(c, 1.05f))
        if (!headless) {
            ob(b, x, y0 + 4.0f, z + 0.15f, 0.7f, 0.8f, 0.8f, c, 0f, 25f, 0f)
            ob(b, x, y0 + 4.45f, z + 0.25f, 0.12f, 0.4f, 0.9f, dk, 0f, 25f, 0f)
        } else ob(b, x, y0 + 3.75f, z + 0.25f, 0.5f, 0.25f, 0.5f, shade(c, 0.7f))
        b.sway = 0.1f
        for (k in 0 until 8) ob(b, x + (rnd.nextFloat() - 0.5f) * 1.8f, y0 + rnd.nextFloat() * 3f, z - 0.6f + rnd.nextFloat() * 0.2f, 0.3f, 0.2f, 0.05f, vary(moss, rnd, 0.2f))
        b.sway = 0f
    }

    /** Long banners hanging from the battlements: crimson, gold-bordered, a sunburst device, their ends torn. */
    private fun banners(b: MeshBuilder) {
        val at = floatArrayOf(0.34f, -0.34f, 1.45f, -1.45f, 2.7f, -2.7f, 0.25f + PI.toFloat() / 2, -0.25f - PI.toFloat() / 2)
        for (a in at) {
            if (breach(a) > 0f || abs(wrapAngle(a - GATE)) < 0.25f) continue
            val r = WALL_R - WALL_T / 2 - 0.25f
            val cx = sin(a) * r; val cz = cos(a) * r
            val tx = cos(a); val tz = -sin(a)   // along the wall
            val ox = -sin(a) * 0.03f; val oz = -cos(a) * 0.03f
            val w = 1.8f; val top = 10.6f; val len = 6.5f
            ob(b, cx, top + 0.1f, cz, 2.4f, 0.15f, 0.15f, iron, a / M4.DEG)
            val rows = 6
            for (row in 0 until rows) {
                val u0 = row / rows.toFloat(); val u1 = (row + 1) / rows.toFloat()
                val y0 = top - u0 * len; val y1 = top - u1 * len
                val s0 = u0 * 0.9f; val s1 = u1 * 0.9f
                for (col in 0 until 3) {
                    val v0 = col / 3f - 0.5f; val v1 = (col + 1) / 3f - 0.5f
                    val c = if (col == 1) banner else shade(banner, 0.9f)
                    // The last row ragged: the middle torn shorter
                    val yb = if (row == rows - 1) y1 + (if (col == 1) 0.6f else 0.15f * col) else y1
                    b.tri3(cx + tx * v0 * w, y0, cz + tz * v0 * w, cx + tx * v1 * w, y0, cz + tz * v1 * w, cx + tx * v1 * w, yb, cz + tz * v1 * w, c, s0, s0, s1)
                    b.tri3(cx + tx * v0 * w, y0, cz + tz * v0 * w, cx + tx * v1 * w, yb, cz + tz * v1 * w, cx + tx * v0 * w, y1, cz + tz * v0 * w, c, s0, s1, s1)
                }
                for (sd in intArrayOf(-1, 1)) {
                    val e = sd * 0.47f * w
                    b.tri3(cx + tx * e + ox, y0, cz + tz * e + oz, cx + tx * (e + sd * 0.07f) + ox, y0, cz + tz * (e + sd * 0.07f) + oz, cx + tx * e + ox, y1, cz + tz * e + oz, gold, s0, s0, s1)
                    b.tri3(cx + tx * (e + sd * 0.07f) + ox, y0, cz + tz * (e + sd * 0.07f) + oz, cx + tx * (e + sd * 0.07f) + ox, y1, cz + tz * (e + sd * 0.07f) + oz, cx + tx * e + ox, y1, cz + tz * e + oz, gold, s0, s1, s1)
                }
            }
            // The sunburst device, just in front of the cloth
            val dy = top - len * 0.32f
            for (k in 0 until 12) {
                val ra = k / 12f * 6.283f
                val rr = if (k % 2 == 0) 0.62f else 0.42f
                val x0 = sin(ra - 0.12f) * 0.18f; val y0 = cos(ra - 0.12f) * 0.18f
                val x1 = sin(ra + 0.12f) * 0.18f; val y1 = cos(ra + 0.12f) * 0.18f
                val x2 = sin(ra) * rr; val y2 = cos(ra) * rr
                b.tri3(cx + tx * x0 + ox, dy + y0, cz + tz * x0 + oz, cx + tx * x1 + ox, dy + y1, cz + tz * x1 + oz, cx + tx * x2 + ox, dy + y2, cz + tz * x2 + oz, gold, 0.28f, 0.28f, 0.3f)
            }
            // The banner's shadow on the stones behind it
            ringBox(b, a, WALL_R - WALL_T / 2 - 0.02f, top - len, w * 1.05f, len, 0.02f, bannerDk)
        }
    }

    /** Beyond the walls: the crag falling away beneath, a sea of cloud, far peaks, and a burning city on a ridge. */
    private fun far(b: MeshBuilder, rnd: Random) {
        val n = 36
        for (i in 0 until n) {
            val a0 = i / n.toFloat() * 6.283f; val a1 = (i + 1) / n.toFloat() * 6.283f
            val r0 = 50.5f + fbm(a0 * 4f, 1f) * 3f; val r1 = 50.5f + fbm(a1 * 4f, 1f) * 3f
            val o0 = 64f + fbm(a0 * 3f, 5f) * 14f; val o1 = 64f + fbm(a1 * 3f, 5f) * 14f
            val c = vary(rock, rnd, 0.12f)
            b.quad(arrayOf(floatArrayOf(sin(a0) * r0, 0f, cos(a0) * r0), floatArrayOf(sin(a1) * r1, 0f, cos(a1) * r1),
                floatArrayOf(sin(a1) * o1, -70f, cos(a1) * o1), floatArrayOf(sin(a0) * o0, -70f, cos(a0) * o0)),
                normalize3(sin((a0 + a1) / 2), 0.35f, cos((a0 + a1) / 2)), c)
            b.quad(arrayOf(floatArrayOf(sin(a0) * 46.8f, 0f, cos(a0) * 46.8f), floatArrayOf(sin(a1) * 46.8f, 0f, cos(a1) * 46.8f),
                floatArrayOf(sin(a1) * r1, 0f, cos(a1) * r1), floatArrayOf(sin(a0) * r0, 0f, cos(a0) * r0)), floatArrayOf(0f, 1f, 0f), mix(rock, moss, 0.3f))
        }
        // The cloud sea, lit from beneath by the sunset
        val rings = floatArrayOf(60f, 140f, 280f, 520f, 820f)
        fun cc(a: Float, r: Float): FloatArray {
            val toSun = (sin(a) * SUN[0] + cos(a) * SUN[2]) * 0.5f + 0.5f
            return mix(shade(cloud, 0.5f), rgb(0xE88A5A), toSun * toSun * (r / 820f).coerceIn(0.25f, 1f))
        }
        b.sway = 4f
        for (ri in 0 until rings.size - 1) {
            val seg = 48
            val r0 = rings[ri]; val r1 = rings[ri + 1]
            for (i in 0 until seg) {
                val a0 = i / seg.toFloat() * 6.283f; val a1 = (i + 1) / seg.toFloat() * 6.283f
                val y0 = -42f + fbm(a0 * 5f, r0 * 0.02f) * 6f; val y1 = -42f + fbm(a1 * 5f, r0 * 0.02f) * 6f
                val q0 = -42f + fbm(a0 * 5f, r1 * 0.02f) * 6f; val q1 = -42f + fbm(a1 * 5f, r1 * 0.02f) * 6f
                b.vert(sin(a0) * r0, y0, cos(a0) * r0, 0f, 1f, 0f, cc(a0, r0)); b.vert(sin(a1) * r0, y1, cos(a1) * r0, 0f, 1f, 0f, cc(a1, r0)); b.vert(sin(a1) * r1, q1, cos(a1) * r1, 0f, 1f, 0f, cc(a1, r1))
                b.vert(sin(a0) * r0, y0, cos(a0) * r0, 0f, 1f, 0f, cc(a0, r0)); b.vert(sin(a1) * r1, q1, cos(a1) * r1, 0f, 1f, 0f, cc(a1, r1)); b.vert(sin(a0) * r1, q0, cos(a0) * r1, 0f, 1f, 0f, cc(a0, r1))
            }
        }
        b.sway = 0f
        // Far peaks standing out of the clouds: ranges of jagged summits, each a cluster of crags
        for (i in 0 until 18) {
            val a = i / 18f * 6.283f + rnd.nextFloat() * 0.25f
            val d = 280f + rnd.nextFloat() * 260f
            val h = 60f + rnd.nextFloat() * 130f
            val cx = sin(a) * d; val cz = cos(a) * d
            for (k in 0 until 4) {
                val oa = rnd.nextFloat() * 6.283f; val od = if (k == 0) 0f else 25f + rnd.nextFloat() * 45f
                val hh = if (k == 0) h else h * (0.4f + rnd.nextFloat() * 0.45f)
                val px = cx + sin(oa) * od; val pz = cz + cos(oa) * od
                val base = 35f + rnd.nextFloat() * 35f
                // Rough flanks: a broad base, a narrower body, a sharp tip leaning a little
                shaft(b, px, pz, -45f, hh * 0.45f, base, base * 0.5f, 7, vary(rockDk, rnd, 0.18f), 0.7f)
                shaft(b, px + (rnd.nextFloat() - 0.5f) * 6f, pz + (rnd.nextFloat() - 0.5f) * 6f, hh * 0.45f - 1f, hh, base * 0.5f, 1.5f, 6, vary(rock, rnd, 0.15f), 0.7f)
            }
        }
        // A city on a far ridge, burning: dark spires with lit windows
        val ca = 2.4f; val cd = 330f
        val cx = sin(ca) * cd; val cz = cos(ca) * cd
        shaft(b, cx, cz, -45f, 22f, 70f, 30f, 12, rockDk, 0.8f)
        for (k in 0 until 14) {
            val ox = (rnd.nextFloat() - 0.5f) * 50f; val oz = (rnd.nextFloat() - 0.5f) * 50f
            val h = 8f + rnd.nextFloat() * 22f
            ob(b, cx + ox, 22f + h / 2, cz + oz, 4f, h, 4f, rockDk)
            shaft(b, cx + ox, cz + oz, 22f + h, 30f + h, 2.6f, 0.1f, 6, rockDk, 0.9f)
            b.sway = 4f
            for (w in 0 until 3) ob(b, cx + ox - sin(ca) * 2.05f, 24f + w * h / 3.5f, cz + oz - cos(ca) * 2.05f, 1.2f, 1.6f, 0.1f, lit, ca / M4.DEG)
            b.sway = 0f
        }
    }

    // ------------------------------------------------------------------ sky

    /** The dusk: a burning horizon round the sun, crimson rising to violet, banks of cloud lit beneath, the first stars. */
    fun sky(): MeshBuilder {
        val b = MeshBuilder()
        val R = 700f
        val sunA = atan2(SUN[0], SUN[2]); val sunE = kotlin.math.asin(SUN[1])
        val deep = rgb(0x2E1630); val top = rgb(0x140E22)
        fun col(e: Float, a: Float): FloatArray {
            val toSun = cos(a - sunA) * 0.5f + 0.5f
            val glow = toSun * toSun * toSun
            val u = (e / (PI.toFloat() / 2)).coerceIn(0f, 1f)
            val horizon = mix(rgb(0x8A3A34), rgb(0xFF7A2E), glow)
            val mid = mix(rgb(0x5A2034), rgb(0xB8442E), glow * 0.7f)
            return if (u < 0.12f) mix(horizon, mid, u / 0.12f) else if (u < 0.5f) mix(mid, deep, (u - 0.12f) / 0.38f) else mix(deep, top, (u - 0.5f) / 0.5f)
        }
        val rings = 18; val segs = 48
        fun pt(e: Float, a: Float) = floatArrayOf(cos(e) * sin(a) * R, sin(e) * R, cos(e) * cos(a) * R)
        for (i in 0 until rings) for (j in 0 until segs) {
            val e0 = if (i == 0) -0.35f else ((i.toFloat() / rings).let { it * it } * PI.toFloat() / 2)
            val e1 = (((i + 1).toFloat() / rings).let { it * it } * PI.toFloat() / 2)
            val a0 = j.toFloat() / segs * 2 * PI.toFloat(); val a1 = (j + 1).toFloat() / segs * 2 * PI.toFloat()
            val p00 = pt(e0, a0); val p01 = pt(e0, a1); val p11 = pt(e1, a1); val p10 = pt(e1, a0)
            val c00 = col(max(0f, e0), a0); val c01 = col(max(0f, e0), a1); val c11 = col(e1, a1); val c10 = col(e1, a0)
            for ((p, c) in arrayOf(p00 to c00, p01 to c01, p11 to c11, p00 to c00, p11 to c11, p10 to c10)) b.vert(p[0], p[1], p[2], 0f, 0f, 0f, c)
        }
        // The sun: a great swollen disc low over the mountains, a halo round it
        fun disc(e: Float, a: Float, rad: Float, c: FloatArray, cEdge: FloatArray, dist: Float) {
            val n = 28
            val cx = cos(e) * sin(a) * dist; val cy = sin(e) * dist; val cz = cos(e) * cos(a) * dist
            val ux = cos(a); val uz = -sin(a)
            val vx = -sin(e) * sin(a); val vy = cos(e); val vz = -sin(e) * cos(a)
            for (k in 0 until n) {
                val t0 = k / n.toFloat() * 6.283f; val t1 = (k + 1) / n.toFloat() * 6.283f
                b.vert(cx, cy, cz, 0f, 0f, 0f, c)
                b.vert(cx + (ux * cos(t0) + vx * sin(t0)) * rad, cy + vy * sin(t0) * rad, cz + (uz * cos(t0) + vz * sin(t0)) * rad, 0f, 0f, 0f, cEdge)
                b.vert(cx + (ux * cos(t1) + vx * sin(t1)) * rad, cy + vy * sin(t1) * rad, cz + (uz * cos(t1) + vz * sin(t1)) * rad, 0f, 0f, 0f, cEdge)
            }
        }
        disc(sunE, sunA, 130f, rgb(0xC85A30), rgb(0x9A3E30), R * 0.985f)
        disc(sunE, sunA, 56f, rgb(0xFFD08A), rgb(0xFF9A4A), R * 0.98f)
        // Cloud banks: long dark streaks, their undersides catching the light toward the sun
        val rnd = Random(3)
        for (k in 0 until 34) {
            val a = rnd.nextFloat() * 6.283f
            val e = 0.03f + rnd.nextFloat() * 0.3f
            val len = 0.25f + rnd.nextFloat() * 0.5f
            val th = 0.012f + rnd.nextFloat() * 0.03f
            val toSun = (cos(a - sunA) * 0.5f + 0.5f).let { it * it }
            val cTop = mix(rgb(0x2A1424), rgb(0x5A2430), toSun)
            val under = mix(rgb(0x5A2A30), rgb(0xFF8A44), toSun)
            val d = R * 0.97f
            val steps = 6
            fun q(aa: Float, ee: Float) = floatArrayOf(cos(ee) * sin(aa) * d, sin(ee) * d, cos(ee) * cos(aa) * d)
            for (s in 0 until steps) {
                val aa0 = a + (s / steps.toFloat() - 0.5f) * len; val aa1 = a + ((s + 1) / steps.toFloat() - 0.5f) * len
                val tp0 = sin((s / steps.toFloat()) * PI.toFloat()).coerceAtLeast(0.15f); val tp1 = sin(((s + 1) / steps.toFloat()) * PI.toFloat()).coerceAtLeast(0.15f)
                val p0 = q(aa0, e - th * tp0); val p1 = q(aa1, e - th * tp1); val p2 = q(aa1, e + th * tp1); val p3 = q(aa0, e + th * tp0)
                for ((p, c) in arrayOf(p0 to under, p1 to under, p2 to cTop, p0 to under, p2 to cTop, p3 to cTop)) b.vert(p[0], p[1], p[2], 0f, 0f, 0f, c)
            }
        }
        // The first stars, high in the violet away from the sun
        for (k in 0 until 140) {
            val a = rnd.nextFloat() * 6.283f
            if (cos(a - sunA) > 0.2f) continue
            val e = 0.6f + rnd.nextFloat() * 0.9f
            val s = 0.9f + rnd.nextFloat() * 1.6f
            val c = shade(rgb(0xFFF4E0), 0.5f + rnd.nextFloat() * 0.5f)
            val d = R * 0.96f
            val cx = cos(e) * sin(a) * d; val cy = sin(e) * d; val cz = cos(e) * cos(a) * d
            b.vert(cx - s, cy, cz, 0f, 0f, 0f, c); b.vert(cx + s, cy, cz, 0f, 0f, 0f, c); b.vert(cx, cy + s * 1.2f, cz, 0f, 0f, 0f, c)
            b.vert(cx - s, cy, cz, 0f, 0f, 0f, c); b.vert(cx + s, cy, cz, 0f, 0f, 0f, c); b.vert(cx, cy - s * 1.2f, cz, 0f, 0f, 0f, c)
        }
        return b
    }
}
