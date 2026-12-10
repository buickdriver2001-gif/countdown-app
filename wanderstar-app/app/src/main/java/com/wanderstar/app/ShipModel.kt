package com.wanderstar.app

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The player's ship: a smooth fighter built from curved surfaces (a lofted hull, swept wings, two engines, a
 * glass canopy, fins and landing legs), painted and shaded like real metal and glass.
 * Built nose along +z, top along +y, left side along +x; about 12 metres long.
 */
class ShipModel {
    private var vao = 0; private var count = 0
    private var gearVao = 0; private var gearCount = 0
    private val model = FloatArray(16)
    private val gearM = FloatArray(16)

    /** Where the engines' exhausts are (model space) and which way they point (always -z). */
    val nozzles = arrayOf(floatArrayOf(1.35f, 0.02f, -6.15f), floatArrayOf(-1.35f, 0.02f, -6.15f))
    /** Height of the hull's belly above the feet of the legs, fully down. */
    val legHeight = 1.55f

    fun init(gl: Gl) {
        val hull = Builder()
        buildHull(hull)
        val (v, i) = hull.finish()
        vao = upload(gl, v, i); count = i.size
        val gear = Builder()
        buildGear(gear)
        val (gv, gi) = gear.finish()
        gearVao = upload(gl, gv, gi); gearCount = gi.size
    }

    private fun upload(gl: Gl, v: ByteBuffer, idx: ShortArray): Int {
        val vao = gl.genVertexArray()
        gl.bindVertexArray(vao)
        val vb = gl.genBuffer(); gl.bindBuffer(Gl.ARRAY_BUFFER, vb)
        gl.bufferData(Gl.ARRAY_BUFFER, v.limit(), v, Gl.STATIC_DRAW)
        val s = Builder.STRIDE
        gl.enableVertexAttribArray(0); gl.vertexAttribPointer(0, 3, Gl.FLOAT, false, s, 0)
        gl.enableVertexAttribArray(1); gl.vertexAttribPointer(1, 3, Gl.FLOAT, false, s, 12)
        gl.enableVertexAttribArray(2); gl.vertexAttribPointer(2, 3, Gl.FLOAT, false, s, 24)
        gl.enableVertexAttribArray(3); gl.vertexAttribPointer(3, 3, Gl.FLOAT, false, s, 36)
        val ib = gl.genBuffer(); gl.bindBuffer(Gl.ELEMENT_ARRAY_BUFFER, ib)
        val b = ByteBuffer.allocateDirect(idx.size * 2).order(ByteOrder.nativeOrder())
        for (x in idx) b.putShort(x)
        b.flip()
        gl.bufferData(Gl.ELEMENT_ARRAY_BUFFER, idx.size * 2, b, Gl.STATIC_DRAW)
        gl.bindVertexArray(0)
        return vao
    }

    fun draw(gl: Gl, p: Renderer.Prog, vp: FloatArray, s: Scene, sunDir: V3, sunCol: FloatArray, amb: FloatArray, gnd: FloatArray,
             inAir: Float, env: Int, enc: Float) {
        val x = (s.shipPos.x - s.cam.x).toFloat(); val y = (s.shipPos.y - s.cam.y).toFloat(); val z = (s.shipPos.z - s.cam.z).toFloat()
        M4.model(model, x, y, z, s.shipFrame, 1f)
        gl.enable(Gl.DEPTH_TEST); gl.depthFunc(Gl.LEQUAL); gl.depthMask(true)
        gl.enable(Gl.CULL_FACE); gl.cullFace(Gl.BACK)
        gl.disable(Gl.BLEND)
        gl.useProgram(p.id)
        gl.uniformMatrix4fv(p.u("uVP"), vp)
        gl.uniformMatrix4fv(p.u("uModel"), model)
        gl.uniform3f(p.u("uSunDir"), sunDir.x.toFloat(), sunDir.y.toFloat(), sunDir.z.toFloat())
        gl.uniform3f(p.u("uSunCol"), sunCol[0], sunCol[1], sunCol[2])
        gl.uniform3f(p.u("uAmb"), amb[0], amb[1], amb[2])
        gl.uniform3f(p.u("uGnd"), gnd[0], gnd[1], gnd[2])
        // "Up" for the sky's light: away from the nearest planet
        val near = s.near
        if (near != null) {
            val u = V3(s.shipPos.x - near.pos.x, s.shipPos.y - near.pos.y, s.shipPos.z - near.pos.z).norm()
            gl.uniform3f(p.u("uUp"), u.x.toFloat(), u.y.toFloat(), u.z.toFloat())
        } else gl.uniform3f(p.u("uUp"), 0f, 1f, 0f)
        gl.uniform1f(p.u("uInAir"), inAir)
        gl.uniform1f(p.u("uEngine"), s.engine)
        gl.uniform1f(p.u("uTime"), (s.time % 1000.0).toFloat())
        gl.uniform1f(p.u("uEnc"), enc)
        gl.activeTexture(Gl.TEXTURE0 + 3); gl.bindTexture(Gl.TEXTURE_CUBE_MAP, env)
        gl.uniform1i(p.u("uEnv"), 3)
        gl.bindVertexArray(vao)
        gl.drawElements(Gl.TRIANGLES, count, Gl.UNSIGNED_SHORT, 0)
        // Legs: slide out of the belly as they come down
        if (s.gear > 0.02f) {
            val g = s.gear
            System.arraycopy(model, 0, gearM, 0, 16)
            // scale along the model's up axis about the belly, and drop into place
            for (k in 4..6) gearM[k] = model[k] * g
            val drop = (1f - g) * 0.4f
            gearM[12] = model[12] + model[4] * drop; gearM[13] = model[13] + model[5] * drop; gearM[14] = model[14] + model[6] * drop
            gl.uniformMatrix4fv(p.u("uModel"), gearM)
            gl.bindVertexArray(gearVao)
            gl.drawElements(Gl.TRIANGLES, gearCount, Gl.UNSIGNED_SHORT, 0)
        }
        gl.bindVertexArray(0)
    }

    // ---- Building the shape ----

    /** Collects vertices: position, normal, colour (linear), and metal / roughness / glow. */
    class Builder {
        private val f = ArrayList<Float>(40000)
        private val idx = ArrayList<Short>(60000)
        val size get() = f.size / 12

        fun vert(px: Float, py: Float, pz: Float, nx: Float, ny: Float, nz: Float, c: FloatArray, metal: Float, rough: Float, glow: Float = 0f): Int {
            val l = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-6f)
            f.add(px); f.add(py); f.add(pz); f.add(nx / l); f.add(ny / l); f.add(nz / l)
            f.add(c[0]); f.add(c[1]); f.add(c[2]); f.add(metal); f.add(rough); f.add(glow)
            return size - 1
        }
        fun tri(a: Int, b: Int, c: Int) { idx.add(a.toShort()); idx.add(b.toShort()); idx.add(c.toShort()) }

        /**
         * A smooth surface from a grid of points (rows along [u], columns around [v]), normals from the grid,
         * coloured per point by [paint]. [closeV]: the columns wrap round.
         */
        fun grid(nu: Int, nv: Int, closeV: Boolean, flip: Boolean, pos: (Int, Int, FloatArray) -> Unit, paint: (FloatArray, FloatArray) -> Mat) {
            val px = Array(nu) { FloatArray(nv * 3) }
            val t = FloatArray(3)
            for (i in 0 until nu) for (j in 0 until nv) { pos(i, j, t); px[i][j * 3] = t[0]; px[i][j * 3 + 1] = t[1]; px[i][j * 3 + 2] = t[2] }
            val base = size
            val n = FloatArray(3)
            for (i in 0 until nu) for (j in 0 until nv) {
                val i0 = max(0, i - 1); val i1 = minOf(nu - 1, i + 1)
                val j0 = if (closeV) (j - 1 + nv) % nv else max(0, j - 1)
                val j1 = if (closeV) (j + 1) % nv else minOf(nv - 1, j + 1)
                val ux = px[i1][j * 3] - px[i0][j * 3]; val uy = px[i1][j * 3 + 1] - px[i0][j * 3 + 1]; val uz = px[i1][j * 3 + 2] - px[i0][j * 3 + 2]
                val vx = px[i][j1 * 3] - px[i][j0 * 3]; val vy = px[i][j1 * 3 + 1] - px[i][j0 * 3 + 1]; val vz = px[i][j1 * 3 + 2] - px[i][j0 * 3 + 2]
                n[0] = uy * vz - uz * vy; n[1] = uz * vx - ux * vz; n[2] = ux * vy - uy * vx
                if (flip) { n[0] = -n[0]; n[1] = -n[1]; n[2] = -n[2] }
                val p = floatArrayOf(px[i][j * 3], px[i][j * 3 + 1], px[i][j * 3 + 2])
                val m = paint(p, n)
                vert(p[0], p[1], p[2], n[0], n[1], n[2], m.color, m.metal, m.rough, m.glow)
            }
            val cols = if (closeV) nv else nv - 1
            for (i in 0 until nu - 1) for (j in 0 until cols) {
                val a = base + i * nv + j; val b = base + i * nv + (j + 1) % nv
                val c = base + (i + 1) * nv + j; val d = base + (i + 1) * nv + (j + 1) % nv
                if (!flip) { tri(a, c, b); tri(b, c, d) } else { tri(a, b, c); tri(b, d, c) }
            }
        }

        fun finish(): Pair<ByteBuffer, ShortArray> {
            val b = ByteBuffer.allocateDirect(f.size * 4).order(ByteOrder.nativeOrder())
            for (x in f) b.putFloat(x)
            b.flip()
            return b to idx.toShortArray()
        }

        companion object { const val STRIDE = 48 }
    }

    class Mat(val color: FloatArray, val metal: Float, val rough: Float, val glow: Float = 0f)

    private fun lin(r: Float, g: Float, b: Float) = floatArrayOf(r.pow(2.2f), g.pow(2.2f), b.pow(2.2f))
    private val paint = Mat(lin(0.86f, 0.85f, 0.82f), 0.15f, 0.38f)
    private val paintDark = Mat(lin(0.3f, 0.32f, 0.35f), 0.35f, 0.45f)
    private val accent = Mat(lin(0.95f, 0.45f, 0.12f), 0.1f, 0.35f)
    private val metal = Mat(lin(0.55f, 0.56f, 0.58f), 0.95f, 0.3f)
    private val darkMetal = Mat(lin(0.22f, 0.22f, 0.24f), 0.9f, 0.4f)
    private val glass = Mat(lin(0.04f, 0.09f, 0.12f), 0.0f, 0.05f)
    private val nozzleGlow = Mat(floatArrayOf(0.35f, 0.75f, 1f), 0f, 0.6f, 1f)

    /** Smoothly through the given (z, value) points. */
    private fun curve(z: Float, pts: FloatArray): Float {
        val n = pts.size / 2
        if (z <= pts[0]) return pts[1]
        if (z >= pts[(n - 1) * 2]) return pts[(n - 1) * 2 + 1]
        var k = 0
        while (k < n - 2 && z > pts[(k + 1) * 2]) k++
        val z0 = pts[k * 2]; val z1 = pts[(k + 1) * 2]
        val t = (z - z0) / (z1 - z0)
        val p0 = pts[max(0, k - 1) * 2 + 1]; val p1 = pts[k * 2 + 1]; val p2 = pts[(k + 1) * 2 + 1]; val p3 = pts[minOf(n - 1, k + 2) * 2 + 1]
        // Catmull-Rom
        return 0.5f * ((2 * p1) + (-p0 + p2) * t + (2 * p0 - 5 * p1 + 4 * p2 - p3) * t * t + (-p0 + 3 * p1 - 3 * p2 + p3) * t * t * t)
    }

    private val halfW = floatArrayOf(-5.6f, 0.75f, -4.2f, 1.05f, -1.5f, 1.3f, 1.0f, 1.22f, 3.0f, 0.95f, 4.8f, 0.5f, 6.2f, 0.06f)
    private val halfH = floatArrayOf(-5.6f, 0.5f, -4.2f, 0.66f, -1.5f, 0.86f, 1.0f, 0.88f, 3.0f, 0.7f, 4.8f, 0.36f, 6.2f, 0.05f)
    private val midY = floatArrayOf(-5.6f, 0.12f, -3.0f, 0.05f, 1.0f, 0.02f, 4.0f, -0.08f, 6.2f, -0.18f)

    private fun buildHull(b: Builder) {
        // The hull: a rounded-square section, wide at the middle and drawn to a point at the nose
        val nu = 44; val nv = 40
        // (rows run nose-ward and columns anticlockwise seen from the front, so the grid's normals face in: flip)
        b.grid(nu, nv, true, true, { i, j, out ->
            val z = -5.6f + 11.8f * i / (nu - 1)
            val a = 2 * PI.toFloat() * j / nv
            val w = curve(z, halfW); val h = curve(z, halfH); val cy = curve(z, midY)
            val ca = cos(a); val sa = sin(a)
            val e = 2f / 2.8f
            out[0] = sign(ca) * abs(ca).pow(e) * w
            out[1] = cy + sign(sa) * abs(sa).pow(e) * h
            out[2] = z
        }) { p, _ ->
            val z = p[2]
            val w = curve(z, halfW); val cy = curve(z, midY); val h = curve(z, halfH)
            val side = abs(p[0]) / max(w, 0.01f)
            val low = (p[1] - cy) / max(h, 0.01f)
            when {
                z < -5.3f -> darkMetal
                low < -0.55f -> paintDark
                side > 0.8f && abs(low) < 0.28f && z > -4f && z < 4.2f -> accent
                z > 5.4f -> darkMetal
                else -> paint
            }
        }
        // Tail plate
        val c = b.vert(0f, curve(-5.6f, midY), -5.62f, 0f, 0f, -1f, darkMetal.color, darkMetal.metal, darkMetal.rough)
        val ring = IntArray(40)
        for (j in 0 until 40) {
            val a = 2 * PI.toFloat() * j / 40
            val ca = cos(a); val sa = sin(a); val e = 2f / 2.8f
            ring[j] = b.vert(sign(ca) * abs(ca).pow(e) * curve(-5.6f, halfW), curve(-5.6f, midY) + sign(sa) * abs(sa).pow(e) * curve(-5.6f, halfH), -5.6f,
                0f, 0f, -1f, darkMetal.color, darkMetal.metal, darkMetal.rough)
        }
        for (j in 0 until 40) b.tri(c, ring[(j + 1) % 40], ring[j])

        // The canopy: a glass bubble set into the top of the hull
        ellipsoid(b, 0f, 0.62f, 2.1f, 0.62f, 0.5f, 1.9f, 24, 32, glass, upperOnly = true)
        // A frame round the canopy
        ellipsoid(b, 0f, 0.6f, 2.1f, 0.66f, 0.18f, 1.95f, 8, 32, metal, upperOnly = true)

        // Wings, swept back and tipped up a little
        for (sd in intArrayOf(1, -1)) wing(b, sd.toFloat())
        // Engines
        for (sd in intArrayOf(1, -1)) engine(b, sd * 1.35f)
        // Tail fins, leaning outward
        for (sd in intArrayOf(1, -1)) fin(b, sd.toFloat())
    }

    private fun ellipsoid(b: Builder, cx: Float, cy: Float, cz: Float, rx: Float, ry: Float, rz: Float, nu: Int, nv: Int, m: Mat, upperOnly: Boolean) {
        val top = if (upperOnly) PI.toFloat() / 2f else PI.toFloat()
        b.grid(nu + 1, nv, true, false, { i, j, out ->
            val th = top * i / nu                       // from the top down
            val ph = 2 * PI.toFloat() * j / nv
            out[0] = cx + rx * sin(th) * sin(ph)
            out[1] = cy + ry * cos(th)
            out[2] = cz + rz * sin(th) * cos(ph)
        }) { _, _ -> m }
    }

    private fun wing(b: Builder, side: Float) {
        val nu = 14; val nv = 24
        b.grid(nu, nv, true, side < 0, { i, j, out ->
            val t = i / (nu - 1f)
            val x = side * (0.9f + 4.6f * t)
            val chord = 3.9f - 2.6f * t
            val lead = 1.6f - 3.1f * t                     // leading edge z
            val thick = 0.26f - 0.18f * t
            val dihedral = 0.08f + 0.42f * t * t
            val a = 2 * PI.toFloat() * j / nv
            // An airfoil: round at the front, thin at the back
            val u = 0.5f - 0.5f * cos(a)                  // 0 front .. 1 back
            val thk = thick * (1f - u).pow(0.35f) * u.pow(0.25f) * 1.6f
            out[0] = x
            out[1] = dihedral - 0.05f + (if (sin(a) >= 0f) thk else -thk * 0.55f)
            out[2] = lead - chord * u
        }) { p, _ ->
            val t = (abs(p[0]) - 0.9f) / 4.6f
            when {
                t > 0.86f -> accent
                p[1] < 0.0f -> paintDark
                else -> paint
            }
        }
        // Little winglets at the tips, with a light on each (red on the left, green on the right)
        val tipX = side * 5.5f; val tipZ = 1.6f - 3.1f
        val lightCol = if (side > 0) floatArrayOf(1f, 0.08f, 0.05f) else floatArrayOf(0.1f, 1f, 0.25f)
        box(b, tipX, 0.62f, tipZ - 0.65f, 0.05f, 0.32f, 0.55f, paintDark)
        sphere(b, tipX, 0.48f, tipZ + 0.2f, 0.07f, Mat(lightCol, 0f, 0.4f, 0.9f))
    }

    private fun engine(b: Builder, x: Float) {
        val nu = 22; val nv = 28
        // A nacelle: rounded at the intake, a cylinder, then a nozzle that narrows and flares
        val prof = floatArrayOf(-6.15f, 0.48f, -5.7f, 0.56f, -4.6f, 0.6f, -2.2f, 0.58f, -1.2f, 0.5f, -0.7f, 0.36f, -0.55f, 0.05f)
        b.grid(nu, nv, true, true, { i, j, out ->
            val z = -6.15f + 5.6f * i / (nu - 1)
            val r = curve(z, prof)
            val a = 2 * PI.toFloat() * j / nv
            out[0] = x + cos(a) * r; out[1] = 0.02f + sin(a) * r; out[2] = z
        }) { p, _ -> if (p[2] < -5.6f) darkMetal else if (p[2] < -4.9f) metal else if (abs(p[1] - 0.02f) < 0.15f && p[2] > -4.5f) accent else paint }
        // Inside the nozzle: the glow
        val c = b.vert(x, 0.02f, -5.95f, 0f, 0f, -1f, nozzleGlow.color, 0f, 0.6f, 1f)
        val ring = IntArray(nv)
        for (j in 0 until nv) {
            val a = 2 * PI.toFloat() * j / nv
            ring[j] = b.vert(x + cos(a) * 0.44f, 0.02f + sin(a) * 0.44f, -6.12f, 0f, 0f, -1f, nozzleGlow.color, 0f, 0.6f, 0.6f)
        }
        for (j in 0 until nv) b.tri(c, ring[(j + 1) % nv], ring[j])
        // Struts joining it to the hull
        box(b, x * 0.68f, 0.05f, -3.6f, abs(x) * 0.35f, 0.12f, 1.4f, paintDark)
    }

    private fun fin(b: Builder, side: Float) {
        val nu = 10; val nv = 16
        b.grid(nu, nv, true, true, { i, j, out ->
            val t = i / (nu - 1f)                         // root to tip
            val lean = 0.38f
            val chord = 2.3f - 1.3f * t
            val lead = -2.6f - 1.4f * t
            val a = 2 * PI.toFloat() * j / nv
            val u = 0.5f - 0.5f * cos(a)
            val thk = (0.14f - 0.08f * t) * (1f - u).pow(0.35f) * u.pow(0.25f) * 1.6f
            val h = 0.55f + 1.25f * t
            out[0] = side * (0.55f + h * lean) + (if (sin(a) >= 0f) thk else -thk)
            out[1] = h
            out[2] = lead - chord * u
        }) { p, _ -> if (p[1] > 1.55f) accent else paint }
    }

    private fun box(b: Builder, cx: Float, cy: Float, cz: Float, hx: Float, hy: Float, hz: Float, m: Mat) {
        // A box with softly rounded edges (a rounded-square tube capped by flat ends)
        val nv = 24
        b.grid(2, nv, true, true, { i, j, out ->
            val a = 2 * PI.toFloat() * j / nv
            val ca = cos(a); val sa = sin(a); val e = 2f / 5f
            out[0] = cx + sign(ca) * abs(ca).pow(e) * hx
            out[1] = cy + sign(sa) * abs(sa).pow(e) * hy
            out[2] = cz + (if (i == 0) -hz else hz)
        }) { _, _ -> m }
        for (end in 0..1) {
            val z = cz + (if (end == 0) -hz else hz); val nz = if (end == 0) -1f else 1f
            val c = b.vert(cx, cy, z, 0f, 0f, nz, m.color, m.metal, m.rough, m.glow)
            val ring = IntArray(nv)
            for (j in 0 until nv) {
                val a = 2 * PI.toFloat() * j / nv
                val ca = cos(a); val sa = sin(a); val e = 2f / 5f
                ring[j] = b.vert(cx + sign(ca) * abs(ca).pow(e) * hx, cy + sign(sa) * abs(sa).pow(e) * hy, z, 0f, 0f, nz, m.color, m.metal, m.rough, m.glow)
            }
            for (j in 0 until nv) if (end == 0) b.tri(c, ring[(j + 1) % nv], ring[j]) else b.tri(c, ring[j], ring[(j + 1) % nv])
        }
    }

    private fun sphere(b: Builder, cx: Float, cy: Float, cz: Float, r: Float, m: Mat) = ellipsoid(b, cx, cy, cz, r, r, r, 8, 12, m, false)

    private fun cylinder(b: Builder, x0: Float, y0: Float, z0: Float, x1: Float, y1: Float, z1: Float, r: Float, m: Mat) {
        val dx = x1 - x0; val dy = y1 - y0; val dz = z1 - z0
        val l = sqrt(dx * dx + dy * dy + dz * dz)
        val ax = dx / l; val ay = dy / l; val az = dz / l
        // Two directions square to the axis
        var ux = -az; var uy = 0f; var uz = ax
        if (abs(ux) + abs(uz) < 1e-3f) { ux = 1f; uy = 0f; uz = 0f }
        val ul = sqrt(ux * ux + uy * uy + uz * uz); ux /= ul; uy /= ul; uz /= ul
        val vx = ay * uz - az * uy; val vy = az * ux - ax * uz; val vz = ax * uy - ay * ux
        val nv = 12
        b.grid(2, nv, true, true, { i, j, out ->
            val a = 2 * PI.toFloat() * j / nv
            val c = cos(a) * r; val s = sin(a) * r
            out[0] = (if (i == 0) x0 else x1) + ux * c + vx * s
            out[1] = (if (i == 0) y0 else y1) + uy * c + vy * s
            out[2] = (if (i == 0) z0 else z1) + uz * c + vz * s
        }) { _, _ -> m }
    }

    private fun buildGear(b: Builder) {
        // Three legs: one under the nose, two under the wings' roots, each with a foot
        val legs = arrayOf(floatArrayOf(0f, 3.4f), floatArrayOf(1.5f, -2.6f), floatArrayOf(-1.5f, -2.6f))
        val foot = -legHeight
        for (l in legs) {
            val x = l[0]; val z = l[1]
            cylinder(b, x, -0.45f, z, x, foot + 0.12f, z + 0.05f, 0.09f, metal)
            cylinder(b, x, -0.6f, z - 0.25f, x, foot + 0.3f, z + 0.02f, 0.05f, darkMetal)
            ellipsoid(b, x, foot + 0.07f, z + 0.05f, 0.34f, 0.08f, 0.42f, 6, 16, darkMetal, false)
        }
    }
}
