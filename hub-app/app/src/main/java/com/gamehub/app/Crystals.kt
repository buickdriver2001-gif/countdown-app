package com.gamehub.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RectF
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The spinning objects that come out while a NEXUS panel (Settings and the like) is open, and that turn above the
 * List home screen: a slow ring of them (seven glass crystals, unless Settings → Spinning objects or Object Studio
 * says otherwise), each turning on its own axis, catching the light on their faces and edges, with a soft glow
 * behind them. Any shape from [MeshBank] in any [Material]; the far ones drawn first, and within each object its
 * faces farthest first, so every shape reads as solid (or, for glass, as glass you can see into).
 *
 * Drawing a frame makes no new objects: everything is reused (it's only rebuilt when the design changes).
 */
class Crystals(context: Context) {
    private val d = context.resources.displayMetrics.density
    private var t = 0f

    companion object {
        /**
         * One clock for every set of objects in the scene (the home screen's, the one behind a panel, Object
         * Studio's), so they're always in the same places: moved on once per frame however many draw. (Wrapped
         * round every hour, so it never loses its smoothness however long NEXUS runs.)
         */
        private var sceneT = 0.0
        private var sceneAt = 0L
    }

    private class Cr(val a0: Float, val y: Float, val size: Float, val spin: Float, val tilt: Float, val bob: Float,
                     /** For drifting: how fast and from where it wanders across and up and down. */ val wx: Float, val wy: Float, val px: Float, val py: Float)
    private var crystals: Array<Cr> = make(7)
    private fun make(n: Int) = Array(n) { i ->
        val r = java.util.Random(31L + i)
        Cr(i * 6.2832f / n, (r.nextFloat() - 0.5f) * 1.4f, 0.85f + r.nextFloat() * 0.4f,
            (0.35f + r.nextFloat() * 0.35f) * (if (i % 2 == 0) 1f else -1f), (r.nextFloat() - 0.5f) * 0.5f, r.nextFloat() * 6.28f,
            0.07f + r.nextFloat() * 0.08f, 0.05f + r.nextFloat() * 0.07f, r.nextFloat() * 6.28f, r.nextFloat() * 6.28f)
    }

    // The design, built into shapes (again whenever it changes)
    private var built = -1
    private var meshes: Array<MeshBank.Mesh> = arrayOf(MeshBank.build("crystal", null, 16))
    private var orders: Array<IntArray> = arrayOf(IntArray(24) { it })
    private var mats: Array<Material> = arrayOf(Material.GLASS)
    private var glowFilters: Array<PorterDuffColorFilter> = arrayOf(PorterDuffColorFilter(Material.GLASS.glow, PorterDuff.Mode.MULTIPLY))
    private var sizeK = 1f
    private var speedK = 1f
    /**
     * How much detail (set by the home screen from how smoothly it's drawing): 2 everything; 1 no soft glow along the
     * edges and the glow behind only the nearer objects; 0 also no glints, no glow behind, and at most six objects.
     */
    var quality = 2
    private var layout = "ring"
    private var glowK = 1f
    private var sparkle = true
    private var bobK = 1f

    private fun refresh() {
        val v = ObjectDesign.version
        if (v == built) return
        built = v
        val dsn = ObjectDesign.current
        if (crystals.size != dsn.count) crystals = make(dsn.count)
        val shapes = dsn.shapes(); val matIds = dsn.materials()
        val cache = HashMap<String, MeshBank.Mesh>()
        meshes = Array(dsn.count) { i ->
            val id = shapes[i % shapes.size]
            cache.getOrPut(id) {
                // (A shape that can't be made, for whatever reason, is the crystal instead)
                try { MeshBank.build(id, dsn.profile, dsn.sides, dsn.twist, dsn.stretch) } catch (_: Throwable) { MeshBank.build("crystal", null, 16) }
            }
        }
        orders = Array(dsn.count) { i -> IntArray(meshes[i].faces()) { it } }
        val mcache = HashMap<String, Material>()
        mats = Array(dsn.count) { i -> val id = matIds[i % matIds.size]; mcache.getOrPut(id) { Material.byId(id).tinted(dsn.hue) } }
        glowFilters = Array(dsn.count) { i -> PorterDuffColorFilter(mats[i].glow, PorterDuff.Mode.MULTIPLY) }
        sizeK = dsn.size; speedK = dsn.speed; layout = dsn.layout; glowK = dsn.glow; sparkle = dsn.sparkle; bobK = dsn.bob
        meshes.forEach { room(it) }
    }

    // Per frame, reused (grown to fit the biggest shape)
    private var wx = FloatArray(0); private var wy = FloatArray(0); private var wz = FloatArray(0)
    private var sx = FloatArray(0); private var sy = FloatArray(0)
    private var vnx = FloatArray(0); private var vny = FloatArray(0); private var vnz = FloatArray(0)
    private var fnx = FloatArray(0); private var fny = FloatArray(0); private var fnz = FloatArray(0)
    private var fz = FloatArray(0)
    private var front = BooleanArray(0)
    private var verts = FloatArray(0)
    private var cols = IntArray(0)
    private var lines = FloatArray(0)
    private var deco = FloatArray(0)

    private fun room(m: MeshBank.Mesh) {
        val nv = m.vertices(); val nf = m.faces()
        if (wx.size < nv) { wx = FloatArray(nv); wy = FloatArray(nv); wz = FloatArray(nv); sx = FloatArray(nv); sy = FloatArray(nv); vnx = FloatArray(nv); vny = FloatArray(nv); vnz = FloatArray(nv) }
        if (fnx.size < nf) { fnx = FloatArray(nf); fny = FloatArray(nf); fnz = FloatArray(nf); fz = FloatArray(nf); front = BooleanArray(nf); verts = FloatArray(nf * 6); cols = IntArray(nf * 3) }
        if (lines.size < m.edgeA.size * 4) lines = FloatArray(m.edgeA.size * 4)
        if (deco.size < m.decoA.size * 4) deco = FloatArray(m.decoA.size * 4 + 4)
    }

    private var order = IntArray(9) { it }
    private val fill = Paint().apply { color = Color.WHITE }
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND }
    private val glowPaint = Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = PorterDuffColorFilter(Color.rgb(110, 170, 255), PorterDuff.Mode.MULTIPLY); additive() }
    private val glowDst = RectF()
    private fun Paint.additive() { if (android.os.Build.VERSION.SDK_INT >= 29) blendMode = android.graphics.BlendMode.PLUS }

    /** The glow behind each object (high resolution, smooth at any size). */
    private val glowBmp: Bitmap get() = GlowArt.soft
    /** Edges glowing softly, the lines on a face (a rune's), and the glint that now and then flashes at an object's top. */
    private val edgeGlow = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND; additive() }
    private val decoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; additive() }
    private val twinkle = Paint(Paint.FILTER_BITMAP_FLAG).apply { additive() }

    private var ox = FloatArray(12); private var oy = FloatArray(12)
    private var near = FloatArray(12)
    private var big = FloatArray(12)

    /** Light from the upper left, a little in front (the viewer looks along +z). */
    private val lx = -0.45f; private val ly = 0.72f; private val lz = -0.53f

    /**
     * Draws the objects, fading in with [k] (0..1). They orbit an oval (centre [cx], [cy], radii [rx], [ry]; by
     * default round the middle of the screen, above and below an open panel), the near ones larger and brighter,
     * [scale] times their usual size. [dt] seconds have passed.
     */
    fun draw(c: Canvas, w: Int, h: Int, dt: Float, k: Float,
             cx: Float = w / 2f, cy: Float = h * 0.5f, rx: Float = w * 0.41f, ry: Float = h * 0.42f, scale: Float = 1f) {
        if (k <= 0.01f || w <= 0 || h <= 0) return
        refresh()
        val now = System.nanoTime()
        if (now - sceneAt > 6_000_000L) { sceneT = (sceneT + dt * speedK) % 3600.0; sceneAt = now }
        t = sceneT.toFloat()
        val n = crystals.size
        if (ox.size < n) { ox = FloatArray(n); oy = FloatArray(n); near = FloatArray(n) }
        if (order.size != n) order = IntArray(n) { it }
        val turn = t * 0.11f
        // (Fewer objects: each a little bigger, so a lone one still fills its space; more: a little smaller)
        val countK = if (n < 7) 1f + (7 - n) * 0.07f else 1f - (n - 7) * 0.03f
        val unit0 = min(w, h) * 0.085f * scale * sizeK * countK
        if (big.size < n) big = FloatArray(n)
        for (i in 0 until n) {
            val cr = crystals[i]
            big[i] = 1f
            when (layout) {
                "double" -> {
                    // Two rings, the inner one smaller and turning the other way
                    val inner = i % 2 == 1
                    val a = if (inner) cr.a0 + 0.4f - turn * 1.3f else cr.a0 + turn
                    val k = if (inner) 0.52f else 1f
                    ox[i] = cx + cos(a) * rx * k; oy[i] = cy + sin(a) * ry * k
                    near[i] = 0.5f + 0.5f * sin(a); if (inner) big[i] = 0.8f
                }
                "spiral" -> {
                    // Rising round in a spiral (from near the middle at the bottom, out wide at the top)
                    val f = if (n > 1) i / (n - 1f) else 0.5f
                    val a = turn * 1.4f + f * 7.5f
                    val k = 0.35f + 0.65f * f
                    ox[i] = cx + cos(a) * rx * k; oy[i] = cy + ry * (0.8f - 1.6f * f) + sin(a) * ry * 0.12f
                    near[i] = 0.5f + 0.5f * sin(a)
                }
                "drift" -> {
                    // Each on its own slow way about the screen
                    ox[i] = cx + rx * 0.95f * sin(t * cr.wx + cr.px); oy[i] = cy + ry * 0.9f * sin(t * cr.wy + cr.py)
                    near[i] = 0.5f + 0.5f * sin(t * 0.06f + cr.px * 2f)
                }
                "center" -> {
                    // The first big in the middle, the rest round it
                    if (i == 0) { ox[i] = cx; oy[i] = cy; near[i] = 0.9f; big[i] = if (n == 1) 2.2f else 1.9f }
                    else { val a = (i - 1) * 6.2832f / max(1, n - 1) + turn; ox[i] = cx + cos(a) * rx; oy[i] = cy + sin(a) * ry; near[i] = 0.5f + 0.5f * sin(a) }
                }
                else -> {
                    val a = cr.a0 + turn
                    ox[i] = cx + cos(a) * rx; oy[i] = cy + sin(a) * ry
                    near[i] = 0.5f + 0.5f * sin(a) // the bottom of the oval is the near side
                }
            }
        }
        // Far ones first
        for (i in 1 until n) { val v = order[i]; var j = i - 1; while (j >= 0 && near[order[j]] > near[v]) { order[j + 1] = order[j]; j-- }; order[j + 1] = v }
        // (Least detail: only the six nearest)
        val first = if (quality == 0 && n > 6) n - 6 else 0
        for (oi in first until n) {
            val idx = order[oi]
            val cr = crystals[idx]
            val nk = near[idx]
            val unit = unit0 * cr.size * big[idx] * (0.7f + 0.45f * nk) * (0.92f + 0.08f * k)
            val bob = sin(t * 0.8f + cr.bob) * unit * 0.25f * bobK
            glowPaint.colorFilter = glowFilters[idx % glowFilters.size]
            val gk = when { quality >= 2 -> glowK; quality == 1 && nk > 0.45f -> glowK; else -> 0f }
            drawObject(c, meshes[idx], orders[idx], mats[idx % mats.size], ox[idx], oy[idx] + bob, unit, t * cr.spin + cr.bob, cr.tilt,
                (0.55f + 0.45f * nk) * k, cr.bob, gk, sparkle && quality > 0, edgeGlowOn = quality >= 2)
        }
    }

    /**
     * One object on its own (Object Studio's preview): [mesh] in [m], centred on ([cx], [cy]), [unit] pixels to a
     * unit of its size, turned [spin] radians about its upright and leaning [tilt].
     */
    fun drawOne(c: Canvas, mesh: MeshBank.Mesh, m: Material, cx: Float, cy: Float, unit: Float, spin: Float, tilt: Float, dt: Float,
                glow: Float = 1f, twinkle: Boolean = true) {
        t += dt
        room(mesh)
        if (soloMesh !== mesh) { soloMesh = mesh; soloOrder = IntArray(mesh.faces()) { it } }
        if (soloMat !== m) { soloMat = m; soloFilter = PorterDuffColorFilter(m.glow, PorterDuff.Mode.MULTIPLY) }
        glowPaint.colorFilter = soloFilter
        drawObject(c, mesh, soloOrder, m, cx, cy, unit, spin, tilt, 1f, 0.4f, glow, twinkle)
    }
    private var soloFilter: PorterDuffColorFilter? = null

    /** A small still picture of [mesh] in [m], [px] square (Object Studio's tiles). */
    fun thumb(mesh: MeshBank.Mesh, m: Material, px: Int): Bitmap {
        val b = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        // (Its widest point fits the square, whatever the shape)
        var far = 0.1f
        for (i in 0 until mesh.vertices()) far = max(far, sqrt(mesh.x[i] * mesh.x[i] + mesh.y[i] * mesh.y[i] + mesh.z[i] * mesh.z[i]))
        val unit = px * 0.36f / far
        room(mesh)
        val ord = IntArray(mesh.faces()) { it }
        glowPaint.colorFilter = PorterDuffColorFilter(m.glow, PorterDuff.Mode.MULTIPLY)
        // (Drawn twice: the first sorts the faces, the second is the one kept)
        drawObject(c, mesh, ord, m, px / 2f, px / 2f, unit, 0.6f, 0.22f, 1f, 0f, 0.6f, false)
        c.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
        drawObject(c, mesh, ord, m, px / 2f, px / 2f, unit, 0.6f, 0.22f, 1f, 0f, 0.6f, false)
        return b
    }
    private var soloMesh: MeshBank.Mesh? = null
    private var soloOrder = IntArray(0)
    private var soloMat: Material? = null

    private fun drawObject(c: Canvas, mesh: MeshBank.Mesh, ord: IntArray, m: Material, px0: Float, py0: Float, unit: Float,
                           rs: Float, tilt: Float, bright: Float, phase: Float, glowK: Float = 1f, sparkleOn: Boolean = true,
                           edgeGlowOn: Boolean = true) {
        val cs = cos(rs); val sn = sin(rs); val ct = cos(tilt); val st = sin(tilt)
        val nv = mesh.vertices(); val nf = mesh.faces()
        var topV = 0; var topY = -1e9f
        for (v in 0 until nv) {
            // Turn on its own axis and lean a little
            val bx = mesh.x[v]; val by = mesh.y[v]; val bz = mesh.z[v]
            val x1 = bx * cs - bz * sn; val z1 = bx * sn + bz * cs
            val x2 = x1 * ct - by * st; val y2 = x1 * st + by * ct
            wx[v] = x2; wy[v] = y2; wz[v] = z1
            // A touch of perspective: the nearer corners a little bigger
            val p = 1f / (1f + z1 * 0.08f)
            sx[v] = px0 + x2 * unit * p; sy[v] = py0 - y2 * unit * p
            if (y2 > topY) { topY = y2; topV = v }
            if (mesh.smooth) {
                val nx0 = mesh.nx[v]; val ny0 = mesh.ny[v]; val nz0 = mesh.nz[v]
                val nx1 = nx0 * cs - nz0 * sn; val nz1 = nx0 * sn + nz0 * cs
                vnx[v] = nx1 * ct - ny0 * st; vny[v] = nx1 * st + ny0 * ct; vnz[v] = nz1
            }
        }
        // Each face: which way it points (towards you or away), and how far away it is
        val tri = mesh.tri
        for (f in 0 until nf) {
            val i0 = tri[f * 3]; val i1 = tri[f * 3 + 1]; val i2 = tri[f * 3 + 2]
            val ax = wx[i1] - wx[i0]; val ay = wy[i1] - wy[i0]; val az = wz[i1] - wz[i0]
            val bxv = wx[i2] - wx[i0]; val byv = wy[i2] - wy[i0]; val bzv = wz[i2] - wz[i0]
            var nx = ay * bzv - az * byv; var ny = az * bxv - ax * bzv; var nz = ax * byv - ay * bxv
            val nl = sqrt(nx * nx + ny * ny + nz * nz)
            if (nl < 1e-9f) { nx = 0f; ny = 0f; nz = 1f } else { nx /= nl; ny /= nl; nz /= nl }
            fnx[f] = nx; fny[f] = ny; fnz[f] = nz
            front[f] = nz < 0f // facing the viewer
            fz[f] = wz[i0] + wz[i1] + wz[i2]
        }
        // Farthest first (kept from the last frame, so this is quick: it barely changes from one to the next)
        for (i in 1 until nf) { val v = ord[i]; var j = i - 1; while (j >= 0 && fz[ord[j]] < fz[v]) { ord[j + 1] = ord[j]; j-- }; ord[j + 1] = v }
        // Its glow
        val gr = unit * 2.4f
        if (m.glowA > 0 && glowK > 0.01f) {
            glowPaint.alpha = (m.glowA * bright * glowK).toInt().coerceIn(0, 255)
            glowDst.set(px0 - gr, py0 - gr * 1.35f, px0 + gr, py0 + gr * 1.35f)
            c.drawBitmap(glowBmp, null, glowDst, glowPaint)
        }
        // Faces: through glass, the far side faint first; then the near side, shaded by the light
        var vn = 0
        val tipY = topY * 0.9f
        for (pass in 0..1) {
            if (pass == 0 && !m.seeThrough) continue
            for (oi in 0 until nf) {
                val f = ord[oi]
                if ((pass == 1) != front[f]) continue
                val faceCol = if (pass == 0) Color.argb((Color.alpha(m.back) * bright).toInt().coerceIn(0, 255), Color.red(m.back), Color.green(m.back), Color.blue(m.back))
                    else if (!mesh.smooth) shade(m, fnx[f], fny[f], fnz[f], bright) else 0
                if (pass == 0 && Color.alpha(m.back) == 0) continue
                for (q in 0..2) {
                    val vi = tri[f * 3 + q]
                    verts[vn * 2] = sx[vi]; verts[vn * 2 + 1] = sy[vi]
                    var col = if (pass == 1 && mesh.smooth) shade(m, vnx[vi], vny[vi], vnz[vi], bright) else faceCol
                    // (The tips of a facing glass object catch more light: brighter and whiter towards them)
                    if (pass == 1 && m.tips && (wy[vi] >= tipY || mesh.y[vi] <= -1.3f)) col = tip(col)
                    cols[vn] = col
                    vn++
                }
            }
        }
        if (vn > 0 && android.os.Build.VERSION.SDK_INT >= 29) c.drawVertices(Canvas.VertexMode.TRIANGLES, vn * 2, verts, 0, null, 0, cols, 0, null, 0, 0, fill)
        // Its edges: the creases and outlines where a face turned towards you meets another
        var ln = 0
        for (e in mesh.edgeA.indices) {
            val f1 = mesh.edgeF1[e]; val f2 = mesh.edgeF2[e]
            if (!(front[f1] || (f2 >= 0 && front[f2]))) continue
            val a0 = mesh.edgeA[e]; val b0 = mesh.edgeB[e]
            lines[ln++] = sx[a0]; lines[ln++] = sy[a0]; lines[ln++] = sx[b0]; lines[ln++] = sy[b0]
        }
        if (ln > 0) {
            // A soft glow along the edges first, then the sharp edges
            if (Color.alpha(m.edgeGlow) > 0 && glowK > 0.01f && edgeGlowOn) {
                edgeGlow.strokeWidth = max(2f, unit * 0.09f)
                edgeGlow.color = scaleA(m.edgeGlow, bright * min(1.6f, glowK))
                c.drawLines(lines, 0, ln, edgeGlow)
            }
            edge.strokeWidth = max(0.7f, unit * 0.022f)
            edge.color = scaleA(m.edge, bright)
            c.drawLines(lines, 0, ln, edge)
        }
        // Lines cut into a face (a rune stone's rune), glowing, while that face is towards you
        var dn = 0
        for (i in mesh.decoA.indices) {
            if (!front[mesh.decoF[i]]) continue
            val a0 = mesh.decoA[i]; val b0 = mesh.decoB[i]
            deco[dn++] = sx[a0]; deco[dn++] = sy[a0]; deco[dn++] = sx[b0]; deco[dn++] = sy[b0]
        }
        if (dn > 0) {
            decoPaint.strokeWidth = max(3f, unit * 0.13f); decoPaint.color = scaleA(Color.argb(110, Color.red(m.glow), Color.green(m.glow), Color.blue(m.glow)), bright)
            c.drawLines(deco, 0, dn, decoPaint)
            decoPaint.strokeWidth = max(1.2f, unit * 0.045f); decoPaint.color = scaleA(Color.argb(240, 255, 255, 255), bright)
            c.drawLines(deco, 0, dn, decoPaint)
        }
        // Now and then the light glints off its top: a small four-point flash
        if (m.twinkle && sparkleOn) {
            val tw = max(0f, sin(t * 0.9f + phase * 3f)).let { val q2 = it * it; val q4 = q2 * q2; q4 * q4 * q2 }
            if (tw > 0.03f) {
                twinkle.alpha = (230 * tw * bright).toInt().coerceIn(0, 255)
                val l = unit * 1.3f; val th = max(1.5f, unit * 0.07f)
                val tx = sx[topV]; val ty = sy[topV]
                c.save(); c.translate(tx, ty); c.rotate(20f)
                glowDst.set(-l, -th, l, th); c.drawBitmap(GlowArt.streak, null, glowDst, twinkle)
                c.rotate(90f)
                glowDst.set(-l * 0.6f, -th, l * 0.6f, th); c.drawBitmap(GlowArt.streak, null, glowDst, twinkle)
                c.restore()
                val cr2 = unit * 0.28f
                glowDst.set(tx - cr2, ty - cr2, tx + cr2, ty + cr2); c.drawBitmap(GlowArt.core, null, glowDst, twinkle)
            }
        }
    }

    /** A face (or corner) of [m] turned (nx, ny, nz) to the light. */
    private fun shade(m: Material, nx: Float, ny: Float, nz: Float, bright: Float): Int {
        val lit = max(0f, nx * lx + ny * ly + nz * lz)
        var spec = lit
        for (i in 1 until m.specPow) spec *= lit
        val r = Color.red(m.lo) + (Color.red(m.hi) - Color.red(m.lo)) * lit + Color.red(m.spec) * spec
        val g = Color.green(m.lo) + (Color.green(m.hi) - Color.green(m.lo)) * lit + Color.green(m.spec) * spec
        val b = Color.blue(m.lo) + (Color.blue(m.hi) - Color.blue(m.lo)) * lit + Color.blue(m.spec) * spec
        val a = (m.aLo + (m.aHi - m.aLo) * lit) * bright
        return Color.argb(a.toInt().coerceIn(0, 255), r.toInt().coerceIn(0, 255), g.toInt().coerceIn(0, 255), b.toInt().coerceIn(0, 255))
    }

    private fun tip(col: Int) = Color.argb((Color.alpha(col) * 1.3f).toInt().coerceIn(0, 255), (Color.red(col) + 70).coerceAtMost(255),
        (Color.green(col) + 55).coerceAtMost(255), Color.blue(col))

    private fun scaleA(c: Int, k: Float) = Color.argb((Color.alpha(c) * k).toInt().coerceIn(0, 255), Color.red(c), Color.green(c), Color.blue(c))
}
