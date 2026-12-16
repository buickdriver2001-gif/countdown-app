package com.wanderstar.app

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Light effects drawn as glowing strips each frame: the engines' exhaust, dust streaking past at speed, the
 * pulse drive's speed lines, flames when coming down into air too fast, and the hyperspace tunnel.
 */
class Effects {
    private var vao = 0; private var vbo = 0
    private val buf: ByteBuffer = ByteBuffer.allocateDirect(MAX * 6 * 9 * 4).order(ByteOrder.nativeOrder())
    private var quads = 0
    private val dust = Array(DUST) { FloatArray(3) }
    private val rng = Rng(77)
    // Explosions' soft sprites (fire, smoke, shock rings, glows): x, y, z, radius, r, g, b, a, seed, age, kind, distance²
    private var pvao = 0; private var pvbo = 0
    private val pbuf: ByteBuffer = ByteBuffer.allocateDirect(PUFFS * 6 * 12 * 4).order(ByteOrder.nativeOrder())
    private val puffs = FloatArray(PUFFS * 12)
    private val order = LongArray(PUFFS)
    private var np = 0

    private var rvao = 0; private var rvbo = 0
    private val rbuf: ByteBuffer = ByteBuffer.allocateDirect(ROPE_VERTS * 9 * 4).order(ByteOrder.nativeOrder())
    private var ropeTris = 0

    fun init(gl: Gl) {
        vao = gl.genVertexArray(); vbo = gl.genBuffer()
        gl.bindVertexArray(vao)
        gl.bindBuffer(Gl.ARRAY_BUFFER, vbo)
        gl.bufferData(Gl.ARRAY_BUFFER, buf.capacity(), null, Gl.STREAM_DRAW)
        gl.enableVertexAttribArray(0); gl.vertexAttribPointer(0, 3, Gl.FLOAT, false, 36, 0)
        gl.enableVertexAttribArray(1); gl.vertexAttribPointer(1, 4, Gl.FLOAT, false, 36, 12)
        gl.enableVertexAttribArray(2); gl.vertexAttribPointer(2, 2, Gl.FLOAT, false, 36, 28)
        gl.bindVertexArray(0)
        pvao = gl.genVertexArray(); pvbo = gl.genBuffer()
        gl.bindVertexArray(pvao)
        gl.bindBuffer(Gl.ARRAY_BUFFER, pvbo)
        gl.bufferData(Gl.ARRAY_BUFFER, pbuf.capacity(), null, Gl.STREAM_DRAW)
        gl.enableVertexAttribArray(0); gl.vertexAttribPointer(0, 3, Gl.FLOAT, false, 48, 0)
        gl.enableVertexAttribArray(1); gl.vertexAttribPointer(1, 4, Gl.FLOAT, false, 48, 12)
        gl.enableVertexAttribArray(2); gl.vertexAttribPointer(2, 2, Gl.FLOAT, false, 48, 28)
        gl.enableVertexAttribArray(3); gl.vertexAttribPointer(3, 3, Gl.FLOAT, false, 48, 36)
        gl.bindVertexArray(0)
        rvao = gl.genVertexArray(); rvbo = gl.genBuffer()
        gl.bindVertexArray(rvao)
        gl.bindBuffer(Gl.ARRAY_BUFFER, rvbo)
        gl.bufferData(Gl.ARRAY_BUFFER, rbuf.capacity(), null, Gl.STREAM_DRAW)
        gl.enableVertexAttribArray(0); gl.vertexAttribPointer(0, 3, Gl.FLOAT, false, 36, 0)
        gl.enableVertexAttribArray(1); gl.vertexAttribPointer(1, 3, Gl.FLOAT, false, 36, 12)
        gl.enableVertexAttribArray(2); gl.vertexAttribPointer(2, 3, Gl.FLOAT, false, 36, 24)
        gl.bindVertexArray(0)
        for (d in dust) { d[0] = rng.range(0f, BOX); d[1] = rng.range(0f, BOX); d[2] = rng.range(0f, BOX) }
    }

    /**
     * Builds this frame's strips and sprites (camera-relative) and draws them, with the depth test of the pass it's in:
     * the sprites ([pp]) back to front first, then the glowing strips ([p]).
     */
    fun draw(gl: Gl, p: Renderer.Prog, pp: Renderer.Prog, vp: FloatArray, s: Scene, enc: Float, ship: ShipModel) {
        buf.clear(); quads = 0; np = 0
        if (s.shipShown) {
            if (s.corvetteFly) corvetteExhaust(s, s.shipPos, s.shipFrame, s.engine)
            else exhaust(s, ship)
        }
        if (s.corvetteParked) corvetteExhaust(s, s.corvettePos, s.corvetteFrame, s.corvetteThrust)
        if (s.cvFlash < 1.4f) callFlash(s)
        streaks(s)
        weather(s)
        scanWave(s)
        if (s.heat > 0.01f && s.shipShown) flames(s)
        if (s.warp > 0.01f) tunnel(s)
        if (s.leviLaser > 0.01f) leviBeam(s)
        if (s.gun && s.beam > 0.01f) beam(s)
        s.combat?.let { combat(s, it, ship) }
        s.cab?.let { cabFx(s, it) }
        if (s.places.isNotEmpty()) wreckSmoke(s)
        if (np > 0) drawPuffs(gl, pp, vp, s, enc)
        if (quads == 0) return
        buf.flip()
        gl.useProgram(p.id)
        gl.uniformMatrix4fv(p.u("uVP"), vp)
        gl.uniform1f(p.u("uEnc"), enc)
        gl.enable(Gl.BLEND); gl.blendFunc(Gl.ONE, Gl.ONE)
        gl.depthMask(false)
        gl.disable(Gl.CULL_FACE)
        gl.bindVertexArray(vao)
        gl.bindBuffer(Gl.ARRAY_BUFFER, vbo)
        gl.bufferData(Gl.ARRAY_BUFFER, buf.capacity(), null, Gl.STREAM_DRAW)
        gl.bufferSubData(Gl.ARRAY_BUFFER, 0, buf.limit(), buf)
        gl.drawArrays(Gl.TRIANGLES, 0, quads * 6)
        gl.bindVertexArray(0)
        gl.depthMask(true)
        gl.disable(Gl.BLEND)
        gl.enable(Gl.CULL_FACE)
    }

    /** Crashed ships on a world with air still smoulder: a thin column of dark smoke rising and drifting off. */
    private fun wreckSmoke(s: Scene) {
        val b = s.near ?: return
        if (!b.spec.hasAir) return
        for (pl in s.places) {
            if (pl.kind != Places.WRECK) continue
            val bx = b.pos.x + pl.local.x - s.cam.x; val by = b.pos.y + pl.local.y - s.cam.y; val bz = b.pos.z + pl.local.z - s.cam.z
            if (bx * bx + by * by + bz * bz > 2500.0 * 2500.0) continue
            val u = pl.up; val f = pl.fwd
            // (once salvaged it's burnt out: only a wisp)
            val k = if (pl.key in s.placesUsed) 0.35 else 1.0
            for (i in 0 until 14) {
                val t = ((s.time * 0.07 + i / 14.0 + (pl.key % 97) / 97.0) % 1.0)
                val h = 2.5 + t * 46.0
                val side = t * t * 14.0
                val x = bx + u.x * h + f.x * side; val y = by + u.y * h + f.y * side; val z = bz + u.z * h + f.z * side
                val cd = sqrt(x * x + y * y + z * z)
                val rad = 2.4 + t * 11.0
                if (cd < rad * 0.7) continue
                val a = (0.62 * k * smooth(0.0, 0.06, t) * (1.0 - t) * sqrt(1.0 - t) * smooth(rad * 0.7, rad * 3.0, cd)).toFloat()
                puff(x, y, z, rad, 0.24f, 0.23f, 0.22f, a, (i * 0.618f) % 1f, t.toFloat(), SMOKE)
            }
        }
    }

    /** A soft sprite at camera-relative (x, y, z), [rad] across (half), facing the camera: see puff.frag for the kinds. */
    private fun puff(x: Double, y: Double, z: Double, rad: Double, r: Float, g: Float, b: Float, a: Float, seed: Float, age: Float, kind: Int) {
        if (np >= PUFFS || a <= 0.002f || rad <= 0) return
        val o = np * 12
        puffs[o] = x.toFloat(); puffs[o + 1] = y.toFloat(); puffs[o + 2] = z.toFloat(); puffs[o + 3] = rad.toFloat()
        puffs[o + 4] = r; puffs[o + 5] = g; puffs[o + 6] = b; puffs[o + 7] = a
        puffs[o + 8] = seed; puffs[o + 9] = age.coerceIn(0f, 1f); puffs[o + 10] = kind.toFloat(); puffs[o + 11] = (x * x + y * y + z * z).toFloat()
        np++
    }

    /** The sprites, farthest first (so smoke in front covers fire behind it, and fire glows through smoke behind). */
    private fun drawPuffs(gl: Gl, pp: Renderer.Prog, vp: FloatArray, s: Scene, enc: Float) {
        // (distance² is positive, so its bits sort the same way it does)
        for (i in 0 until np) order[i] = (java.lang.Float.floatToRawIntBits(puffs[i * 12 + 11]).toLong() shl 32) or i.toLong()
        java.util.Arrays.sort(order, 0, np)
        val r = s.camFrame.right; val u = s.camFrame.up
        val rx = r.x.toFloat(); val ry = r.y.toFloat(); val rz = r.z.toFloat()
        val ux = u.x.toFloat(); val uy = u.y.toFloat(); val uz = u.z.toFloat()
        pbuf.clear()
        for (j in np - 1 downTo 0) {
            val o = (order[j] and 0xffffffffL).toInt() * 12
            val x = puffs[o]; val y = puffs[o + 1]; val z = puffs[o + 2]; val rad = puffs[o + 3]
            fun v(cu: Float, cv: Float) {
                pbuf.putFloat(x + (rx * cu + ux * cv) * rad); pbuf.putFloat(y + (ry * cu + uy * cv) * rad); pbuf.putFloat(z + (rz * cu + uz * cv) * rad)
                pbuf.putFloat(puffs[o + 4]); pbuf.putFloat(puffs[o + 5]); pbuf.putFloat(puffs[o + 6]); pbuf.putFloat(puffs[o + 7])
                pbuf.putFloat(cu); pbuf.putFloat(cv)
                pbuf.putFloat(puffs[o + 8]); pbuf.putFloat(puffs[o + 9]); pbuf.putFloat(puffs[o + 10])
            }
            v(-1f, -1f); v(1f, -1f); v(1f, 1f)
            v(-1f, -1f); v(1f, 1f); v(-1f, 1f)
        }
        pbuf.flip()
        gl.useProgram(pp.id)
        gl.uniformMatrix4fv(pp.u("uVP"), vp)
        gl.uniform1f(pp.u("uEnc"), enc)
        gl.enable(Gl.BLEND); gl.blendFunc(Gl.ONE, Gl.ONE_MINUS_SRC_ALPHA)
        gl.depthMask(false)
        gl.disable(Gl.CULL_FACE)
        gl.bindVertexArray(pvao)
        gl.bindBuffer(Gl.ARRAY_BUFFER, pvbo)
        gl.bufferData(Gl.ARRAY_BUFFER, pbuf.capacity(), null, Gl.STREAM_DRAW)
        gl.bufferSubData(Gl.ARRAY_BUFFER, 0, pbuf.limit(), pbuf)
        gl.drawArrays(Gl.TRIANGLES, 0, np * 6)
        gl.bindVertexArray(0)
        gl.depthMask(true)
        gl.disable(Gl.BLEND)
        gl.enable(Gl.CULL_FACE)
    }

    /** A glowing strip from camera-relative a to b, [w] wide, facing the camera. */
    private fun strip(ax: Double, ay: Double, az: Double, bx: Double, by: Double, bz: Double, w: Double, r: Float, g: Float, bl: Float, k: Float) {
        if (quads >= MAX) return
        val dx = bx - ax; val dy = by - ay; val dz = bz - az
        // Side = along x toward-camera
        var sx = dy * az - dz * ay; var sy = dz * ax - dx * az; var sz = dx * ay - dy * ax
        val sl = sqrt(sx * sx + sy * sy + sz * sz)
        if (sl < 1e-9) return
        sx = sx / sl * w; sy = sy / sl * w; sz = sz / sl * w
        fun v(x: Double, y: Double, z: Double, u: Float, t: Float) {
            buf.putFloat(x.toFloat()); buf.putFloat(y.toFloat()); buf.putFloat(z.toFloat())
            buf.putFloat(r); buf.putFloat(g); buf.putFloat(bl); buf.putFloat(k)
            buf.putFloat(u); buf.putFloat(t)
        }
        v(ax - sx, ay - sy, az - sz, -1f, 0f); v(ax + sx, ay + sy, az + sz, 1f, 0f); v(bx + sx, by + sy, bz + sz, 1f, 1f)
        v(ax - sx, ay - sy, az - sz, -1f, 0f); v(bx + sx, by + sy, bz + sz, 1f, 1f); v(bx - sx, by - sy, bz - sz, -1f, 1f)
        quads++
    }

    /** The corvette's engines: two wide throats at the stern, blue like the small ships. */
    private fun corvetteExhaust(s: Scene, at: V3, f: Frame, thrust: Float) {
        val sc = Game.CV_SCALE.toDouble()
        val bx = at.x - s.cam.x; val by = at.y - s.cam.y; val bz = at.z - s.cam.z
        val len = (8.0 + 18.0 * thrust) * sc / 2.2
        val flick = 0.9f + 0.1f * kotlin.math.sin(s.time * 30.0).toFloat()
        val spots = arrayOf(floatArrayOf(7f, 0.4f, -47f), floatArrayOf(-7f, 0.4f, -47f))
        for (n in spots) {
            val px = bx - f.right.x * n[0] * sc + f.up.x * n[1] * sc + f.fwd.x * n[2] * sc
            val py = by - f.right.y * n[0] * sc + f.up.y * n[1] * sc + f.fwd.y * n[2] * sc
            val pz = bz - f.right.z * n[0] * sc + f.up.z * n[1] * sc + f.fwd.z * n[2] * sc
            val k = (0.7f + 1.4f * thrust) * flick
            val wide = 1.6 * sc
            strip(px, py, pz, px - f.fwd.x * len, py - f.fwd.y * len, pz - f.fwd.z * len, 0.45 * wide, 0.35f, 0.65f, 1f, k * 1.6f)
            val core = (4.5f + 2.2f * thrust) * flick
            puff(px - f.fwd.x * 0.4, py - f.fwd.y * 0.4, pz - f.fwd.z * 0.4, wide * 0.9, 0.45f, 0.75f, 1f, core, 0f, 0f, NOZZLE)
            puff(px - f.fwd.x * 1.2, py - f.fwd.y * 1.2, pz - f.fwd.z * 1.2, wide * 1.6, 0.35f, 0.6f, 1f, core * 0.35f, 0f, 0f, GLOW)
        }
    }

    private fun exhaust(s: Scene, ship: ShipModel) {
        val f = s.shipFrame
        val bx = s.shipPos.x - s.cam.x; val by = s.shipPos.y - s.cam.y; val bz = s.shipPos.z - s.cam.z
        val len = 1.0 + 3.2 * s.engine + 5.0 * s.boost
        val flick = 0.9f + 0.1f * kotlin.math.sin(s.time * 40.0).toFloat()
        val design = ShipModel.DESIGNS[ship.design.coerceIn(0, ShipModel.DESIGNS.size - 1)]
        val gc = design.glow
        for ((e, n) in ship.nozzles.withIndex()) {
            val wide = ship.nozzleRadius(e) / 0.6
            // model +x is the ship's left (-right)
            val px = bx - f.right.x * n[0] + f.up.x * n[1] + f.fwd.x * n[2]
            val py = by - f.right.y * n[0] + f.up.y * n[1] + f.fwd.y * n[2]
            val pz = bz - f.right.z * n[0] + f.up.z * n[1] + f.fwd.z * n[2]
            val ex = px - f.fwd.x * len; val ey = py - f.fwd.y * len; val ez = pz - f.fwd.z * len
            val k = (0.6f + 1.7f * s.engine + 2.1f * s.boost) * flick
            strip(px, py, pz, ex, ey, ez, 0.55 * wide, gc[0], gc[1], gc[2], k * 1.5f)
            strip(px, py, pz, px - f.fwd.x * len * 0.45, py - f.fwd.y * len * 0.45, pz - f.fwd.z * len * 0.45, 0.22 * wide,
                gc[0], gc[1], gc[2], k * 2.2f)
            val nr = ship.nozzleRadius(e)
            // One sprite in the mouth. The shader draws the white core, the blue, and the lip.
            val back = nr * 0.55
            val throat = (1.35f + 0.35f * s.engine + 0.5f * s.boost) * flick
            val phase = ((s.time * 0.07) % 1.0).toFloat()
            puff(px - f.fwd.x * back, py - f.fwd.y * back, pz - f.fwd.z * back, nr * 1.35,
                0.25f, 0.55f, 1f, throat, phase, 0f, NOZZLE)
        }
    }

    /** The fuel cab's engines, and the flash and streak as it drops out of hyperspace or jumps away. */
    private fun cabFx(s: Scene, c: FuelCab) {
        val cx = s.cam.x; val cy = s.cam.y; val cz = s.cam.z
        if (c.shown) {
            val f = c.frame
            val len = 1.5 + 9.0 * c.thrust
            val flick = 0.9f + 0.1f * kotlin.math.sin(s.time * 37.0).toFloat()
            for (e in FuelCab.ENGINES) {
                val px = c.pos.x - cx - f.right.x * e[0] + f.up.x * e[1] + f.fwd.x * e[2]
                val py = c.pos.y - cy - f.right.y * e[0] + f.up.y * e[1] + f.fwd.y * e[2]
                val pz = c.pos.z - cz - f.right.z * e[0] + f.up.z * e[1] + f.fwd.z * e[2]
                val k = (0.5f + 2.2f * c.thrust.toFloat()) * flick
                strip(px, py, pz, px - f.fwd.x * len, py - f.fwd.y * len, pz - f.fwd.z * len, 0.7, 1f, 0.55f, 0.2f, k * 1.3f)
                puff(px - f.fwd.x * 0.35, py - f.fwd.y * 0.35, pz - f.fwd.z * 0.35, 0.85, 0.25f, 0.55f, 1f, 2.0f * flick, ((s.time * 0.07) % 1.0).toFloat(), 0f, NOZZLE)
            }
        }
        // Hyperspace: a burst of light and a long streak along its way, big enough to catch the eye kilometres off
        val age = c.flashAge
        if (age < 1.4) {
            val k = (1.0 - age / 1.4).let { it * it }.toFloat()
            val x = c.flashAt.x - cx; val y = c.flashAt.y - cy; val z = c.flashAt.z - cz
            val d = sqrt(x * x + y * y + z * z)
            val size = 40.0 + d * 0.04
            val dr = c.flashDir
            strip(x - dr.x * size * 14, y - dr.y * size * 14, z - dr.z * size * 14, x + dr.x * size, y + dr.y * size, z + dr.z * size, size * 0.5, 0.55f, 0.75f, 1f, 5f * k)
            // a soft white core, a long blue flare across the view, and a fainter cross-flare
            val r = s.camFrame.right; val u = s.camFrame.up
            for (a in 0 until 6) {
                // a round, soft core: six crossing strips
                val ang = Math.PI * a / 6
                val ca = kotlin.math.cos(ang); val sa = kotlin.math.sin(ang)
                val ox = (r.x * ca + u.x * sa) * size * 0.9; val oy = (r.y * ca + u.y * sa) * size * 0.9; val oz = (r.z * ca + u.z * sa) * size * 0.9
                strip(x - ox, y - oy, z - oz, x + ox, y + oy, z + oz, size * 0.35, 0.9f, 0.95f, 1f, 1.4f * k)
            }
            strip(x - r.x * size * 5, y - r.y * size * 5, z - r.z * size * 5, x + r.x * size * 5, y + r.y * size * 5, z + r.z * size * 5, size * 0.12, 0.45f, 0.7f, 1f, 4f * k)
            strip(x - u.x * size * 1.2, y - u.y * size * 1.2, z - u.z * size * 1.2, x + u.x * size * 1.2, y + u.y * size * 1.2, z + u.z * size * 1.2, size * 0.08, 0.6f, 0.8f, 1f, 2f * k)
        }
    }

    /** The flash as a called battleship drops out of hyperspace. */
    private fun callFlash(s: Scene) {
        val age = s.cvFlash.toDouble()
        val k = (1.0 - age / 1.4).let { it * it }.toFloat()
        val cx = s.cam.x; val cy = s.cam.y; val cz = s.cam.z
        val x = s.cvFlashAt.x - cx; val y = s.cvFlashAt.y - cy; val z = s.cvFlashAt.z - cz
        val d = sqrt(x * x + y * y + z * z)
        val size = 80.0 + d * 0.05
        val dr = s.cvFlashDir
        strip(x - dr.x * size * 16, y - dr.y * size * 16, z - dr.z * size * 16, x + dr.x * size, y + dr.y * size, z + dr.z * size, size * 0.6, 0.55f, 0.75f, 1f, 6f * k)
        puff(x, y, z, size * 0.8, 0.85f, 0.92f, 1f, 2.2f * k, 0.2f, 0f, NOZZLE)
    }

    /** Laser bolts (yours blue, pirates' red), pirates' exhausts, explosions. */
    private fun combat(s: Scene, c: Combat, ship: ShipModel) {
        val cx = s.cam.x; val cy = s.cam.y; val cz = s.cam.z
        for (b in c.bolts) {
            if (quads > MAX - 60) break
            val l = b.vel.len()
            val dx = b.vel.x / l; val dy = b.vel.y / l; val dz = b.vel.z / l
            val x = b.pos.x - cx; val y = b.pos.y - cy; val z = b.pos.z - cz
            if (x * x + y * y + z * z > (if (b.big) 2.5e8 else 4e7)) continue
            // (its glow trails back no further than the gun it came from)
            val run = b.pos.dist(b.origin)
            fun bk(len: Double) = kotlin.math.min(len, run)
            // Each a beam of energy (a white-hot core in its colour, with a soft halo; see fx.frag), its head a hot glow,
            // and a faint wake behind it. (The head's a little ahead of where it is, so the round glow sits on its tip.)
            val flick = 0.9f + 0.1f * kotlin.math.sin(s.time * 90.0 + b.origin.x * 0.37).toFloat()
            val len: Double; val w: Double; val head: Double; val wake: Double
            val r: Float; val gc: Float; val bc: Float; val k: Float
            when {
                // A battleship's heavy bolt: a thick orange slug, still a bolt
                b.big -> { len = 36.0; w = 2.6; head = 2.2; wake = 70.0; r = 1f; gc = 0.42f; bc = 0.06f; k = 2.2f }
                // Your battleship: two long blue beams from the bow guns
                b.mine && b.heavy -> { len = 120.0; w = 4.6; head = 6.0; wake = 200.0; r = 0.3f; gc = 0.6f; bc = 1f; k = 2.8f }
                // Yours: a short blue bolt, the way a blaster shot reads, not a white blob
                b.mine -> { len = 22.0; w = 0.72; head = 1.1; wake = 28.0; r = 0.18f; gc = 0.5f; bc = 1f; k = 1.7f }
                // Pirates': a short red bolt
                else -> { len = 18.0; w = 0.65; head = 1.0; wake = 22.0; r = 1f; gc = 0.12f; bc = 0.05f; k = 1.7f }
            }
            val tip = kotlin.math.min(head * 0.35, run)
            strip(x + dx * tip, y + dy * tip, z + dz * tip, x - dx * bk(len), y - dy * bk(len), z - dz * bk(len), w, r, gc, bc, -k * flick)
            strip(x + dx * tip, y + dy * tip, z + dz * tip, x - dx * bk(len * 0.85), y - dy * bk(len * 0.85), z - dz * bk(len * 0.85), w * 0.28, r, gc, bc, -k * 1.15f * flick)
            if (run > len * 0.6) strip(x - dx * len * 0.6, y - dy * len * 0.6, z - dz * len * 0.6, x - dx * bk(wake), y - dy * bk(wake), z - dz * bk(wake), w * 0.35, r, gc, bc, 0.45f)
        }
        // The flash at pirates' and turrets' guns as they fire
        for (p in c.pirates) {
            if (p.shotAge > 0.09) continue
            val fl = (1.0 - p.shotAge / 0.09).toFloat()
            val f = p.frame
            puff(p.pos.x - cx + f.fwd.x * 6.0, p.pos.y - cy + f.fwd.y * 6.0, p.pos.z - cz + f.fwd.z * 6.0, 1.4, 1f, 0.2f, 0.08f, 1.6f * fl, 0f, 0f, GLOW)
        }
        c.battleship?.let { bs ->
            for (w in bs.weak) {
                if (w.reactor || !w.alive || w.shotAge > 0.16) continue
                val fl = (1.0 - w.shotAge / 0.16).toFloat()
                val mx = w.pos.x - cx + w.shotDir.x * 130.0; val my = w.pos.y - cy + w.shotDir.y * 130.0; val mz = w.pos.z - cz + w.shotDir.z * 130.0
                puff(mx, my, mz, 70.0, 1f, 0.5f, 0.15f, 2.6f * fl, 0f, 0f, GLOW)
                strip(mx, my, mz, mx + w.shotDir.x * 160.0 * fl, my + w.shotDir.y * 160.0 * fl, mz + w.shotDir.z * 160.0 * fl, 30.0, 1f, 0.55f, 0.2f, -2.5f * fl)
            }
        }
        // The flash at your cannon's muzzle as it fires: on the ship, at the gun the shot left, along the way it went
        // (kept in the ship's own frame, so it rides with the ship however fast it's going)
        if (c.shotAge < 0.14 && s.shipShown) {
            val k = (1.0 - c.shotAge / 0.14).toFloat()
            val f = s.shipFrame
            fun flash(local: V3, dl: V3, heavy: Boolean) {
                val x = s.shipPos.x - cx + f.right.x * local.x + f.up.x * local.y + f.fwd.x * local.z
                val y = s.shipPos.y - cy + f.right.y * local.x + f.up.y * local.y + f.fwd.y * local.z
                val z = s.shipPos.z - cz + f.right.z * local.x + f.up.z * local.y + f.fwd.z * local.z
                val dx = f.right.x * dl.x + f.up.x * dl.y + f.fwd.x * dl.z
                val dy = f.right.y * dl.x + f.up.y * dl.y + f.fwd.y * dl.z
                val dz = f.right.z * dl.x + f.up.z * dl.y + f.fwd.z * dl.z
                val len = if (heavy) 48.0 else 6.0
                val w = if (heavy) 3.2 else 0.45
                strip(x - dx * 0.2, y - dy * 0.2, z - dz * 0.2, x + dx * len, y + dy * len, z + dz * len, w, 0.3f, 0.62f, 1f, (if (heavy) 3.2f else 2.4f) * k)
                puff(x + dx * (if (heavy) 8.0 else 0.6), y + dy * (if (heavy) 8.0 else 0.6), z + dz * (if (heavy) 8.0 else 0.6), if (heavy) 7.0 else 0.9, 0.5f, 0.75f, 1f, (if (heavy) 2.2f else 1.4f) * k, 0f, 0f, GLOW)
            }
            flash(c.shotLocal, c.shotDirLocal, c.shotHeavy)
            if (c.shotTwin) flash(c.shotLocal2, c.shotDirLocal2, true)
        }
        for (m in c.missiles) {
            if (quads > MAX - 80) break
            val l = m.vel.len().coerceAtLeast(1.0)
            val dx = m.vel.x / l; val dy = m.vel.y / l; val dz = m.vel.z / l
            val x = m.pos.x - cx; val y = m.pos.y - cy; val z = m.pos.z - cz
            // Its rocket motor (the body itself is a model: ShipModel.drawMissiles): a roaring flame from the nozzle at its
            // tail, white-hot inside, orange round it, flickering, and a hot glow at the nozzle
            val flick = 0.82f + 0.18f * kotlin.math.sin(s.time * 73.0 + m.life * 13).toFloat()
            // (its flame reaches back no further than where it was launched)
            val scale = if (m.heavy) 5.0 else 1.0
            val mr = m.pos.dist(m.origin)
            val nx = x - dx * MISSILE_TAIL * scale; val ny = y - dy * MISSILE_TAIL * scale; val nz = z - dz * MISSILE_TAIL * scale
            val fl = kotlin.math.min(9.0 * flick * scale, mr); val fc = kotlin.math.min(4.0 * scale, mr)
            if (mr > MISSILE_TAIL * scale) {
                strip(nx, ny, nz, nx - dx * fl, ny - dy * fl, nz - dz * fl, 1.1 * scale, 1f, 0.45f, 0.12f, -2.6f * flick)
                strip(nx, ny, nz, nx - dx * fc, ny - dy * fc, nz - dz * fc, 0.45 * scale, 1f, 0.85f, 0.55f, -4f * flick)
                puff(nx, ny, nz, 2.4 * scale, 1f, 0.7f, 0.4f, 1.6f * flick, 0f, 0f, GLOW)
            }
            // In air it leaves smoke. In space it leaves a thin hot exhaust, the way a missile actually looks out there.
            val air = inAir(s, m.pos.x, m.pos.y, m.pos.z)
            val tail = MISSILE_TAIL * scale + if (m.heavy) 6.0 else 0.0
            if (air) smokeTrail(m.trail, 0.0, cx, cy, cz, x - dx * (tail + 6.0), y - dy * (tail + 6.0), z - dz * (tail + 6.0))
            else exhaustTrail(m.trail, 0.0, cx, cy, cz, x - dx * (tail + 2.0), y - dy * (tail + 2.0), z - dz * (tail + 2.0))
        }
        for (sm in c.smokes) {
            val t = sm.trail[0]
            if (inAir(s, t.x, t.y, t.z)) smokeTrail(sm.trail, sm.age / Combat.SMOKE_LIFE, cx, cy, cz, t.x - cx, t.y - cy, t.z - cz)
            else exhaustTrail(sm.trail, sm.age / Combat.SMOKE_LIFE, cx, cy, cz, t.x - cx, t.y - cy, t.z - cz)
        }
        for (p in c.pirates) {
            if (quads > MAX - 40) break
            val f = p.frame
            val d = ShipModel.PIRATES[p.design.coerceIn(0, ShipModel.PIRATES.size - 1)]
            for (n in ship.pirateNozzles(p.design)) {
                // (the model's +x is the ship's left)
                val px = p.pos.x - cx - f.right.x * n[0] + f.up.x * n[1] + f.fwd.x * n[2]
                val py = p.pos.y - cy - f.right.y * n[0] + f.up.y * n[1] + f.fwd.y * n[2]
                val pz = p.pos.z - cz - f.right.z * n[0] + f.up.z * n[1] + f.fwd.z * n[2]
                val len = 4.0 + p.speed / 60.0
                strip(px, py, pz, px - f.fwd.x * len, py - f.fwd.y * len, pz - f.fwd.z * len, 0.85 * n[3], d.glow[0], d.glow[1], d.glow[2], 1.8f)
                val back = n[3] * 0.55
                puff(px - f.fwd.x * back, py - f.fwd.y * back, pz - f.fwd.z * back, n[3] * 2.05, 0.25f, 0.55f, 1f, 2.1f, ((s.time * 0.07) % 1.0).toFloat(), 0f, NOZZLE)
            }
        }
        val ux = s.camFrame.up.x; val uy = s.camFrame.up.y; val uz = s.camFrame.up.z
        for (bl in c.blasts) {
            if (quads > MAX - 70) break
            val x = bl.pos.x - cx; val y = bl.pos.y - cy; val z = bl.pos.z - cz
            if (bl.kind != 0) {
                // Where a shot struck: a flash and sparks flying off (blue off a shield, orange off a hull)
                val t = (bl.t / 0.45).coerceIn(0.0, 1.0)
                val fade = ((1 - t) * (1 - t)).toFloat()
                val r: Float; val g: Float; val b: Float
                if (bl.kind == 1) { r = 0.35f; g = 0.85f; b = 1f } else { r = 1f; g = 0.6f; b = 0.2f }
                puff(x, y, z, bl.size * (7.0 + 8.0 * t), r, g, b, 3.2f * fade, 0f, t.toFloat(), GLOW)
                val fr = bl.size * (5.0 + 6.0 * t)
                strip(x - ux * fr * 0.5, y - uy * fr * 0.5, z - uz * fr * 0.5, x + ux * fr * 0.5, y + uy * fr * 0.5, z + uz * fr * 0.5, fr * 0.5, r, g, b, 2f * fade)
                val sr = Rng((bl.pos.x * 7).toLong() * 31 + (bl.pos.z * 7).toLong())
                for (k in 0 until 10) {
                    val sx = sr.range(-1f, 1f).toDouble(); val sy = sr.range(-1f, 1f).toDouble(); val sz = sr.range(-1f, 1f).toDouble()
                    val sp = bl.size * (14.0 + 18.0 * sr.f()) * t
                    strip(x + sx * sp, y + sy * sp, z + sz * sp, x + sx * sp * 0.55, y + sy * sp * 0.55, z + sz * sp * 0.55, 0.12 * bl.size + 0.05, r * 0.5f + 0.5f, g * 0.5f + 0.5f, b * 0.5f + 0.5f, 4f * fade)
                }
                continue
            }
            explosion(bl, x, y, z)
        }
    }

    private fun smooth(a: Double, b: Double, x: Double): Double { val k = ((x - a) / (b - a)).coerceIn(0.0, 1.0); return k * k * (3 - 2 * k) }

    /** True when [x,y,z] (system coordinates) is inside a world's air. Space has none. */
    private fun inAir(s: Scene, x: Double, y: Double, z: Double): Boolean {
        for (b in s.bodies) {
            if (!b.spec.hasAir) continue
            val dx = x - b.pos.x; val dy = y - b.pos.y; val dz = z - b.pos.z
            if (dx * dx + dy * dy + dz * dz < b.airTop * b.airTop) return true
        }
        return false
    }

    /** A missile in space: a thin white-hot streak that cools to orange, with no smoke. */
    private fun exhaustTrail(trail: List<V3>, fade: Double, cx: Double, cy: Double, cz: Double, hx: Double, hy: Double, hz: Double) {
        if (trail.isEmpty()) return
        val gone = (1.0 - fade).coerceIn(0.0, 1.0).toFloat()
        var px = hx; var py = hy; var pz = hz
        val n = trail.size
        for (i in 0 until n) {
            val t = trail[i]
            val qx = t.x - cx; val qy = t.y - cy; val qz = t.z - cz
            val hot = (1.0 - (i + 0.5) / n).toFloat()
            val w = (0.55 + 1.1 * (i + 0.5) / n) * (1.0 - fade * 0.7)
            strip(px, py, pz, qx, qy, qz, w, 1f, 0.45f + 0.5f * hot, 0.12f + 0.5f * hot, (1.6f * hot + 0.25f) * gone)
            if (i < 2) puff(qx, qy, qz, 1.2, 1f, 0.75f, 0.4f, 0.9f * hot * gone, 0f, 0f, GLOW)
            px = qx; py = qy; pz = qz
        }
    }

    /**
     * A missile's smoke trail along [trail] (newest first, from the camera-relative point (hx, hy, hz) where it starts),
     * [fade] (0..1) of the way to gone: soft puffs of smoke, small and close together near its start and spreading
     * wider behind.
     */
    private fun smokeTrail(trail: List<V3>, fade: Double, cx: Double, cy: Double, cz: Double, hx: Double, hy: Double, hz: Double) {
        if (trail.isEmpty()) return
        val n = trail.size
        val gone = (1.0 - fade).coerceIn(0.0, 1.0)
        var px = hx; var py = hy; var pz = hz
        for (i in 0 until n) {
            val t = trail[i]
            val qx = t.x - cx; val qy = t.y - cy; val qz = t.z - cz
            val seg = sqrt((qx - px) * (qx - px) + (qy - py) * (qy - py) + (qz - pz) * (qz - pz))
            val age = (i + 0.5) / Combat.TRAIL_POINTS
            val rad = 1.8 + 7.5 * age + 9.0 * fade
            // (enough puffs between points that they overlap, but no more than five)
            val steps = (seg / (rad * 0.8)).toInt().coerceIn(1, 5)
            for (j in 0 until steps) {
                val u = (j + 0.5) / steps
                val sx = px + (qx - px) * u; val sy = py + (qy - py) * u; val sz = pz + (qz - pz) * u
                val seed = ((i * 4 + j) * 0.618f) % 1f
                // (thin just behind the motor, thickest a little way back, then thinning as it spreads)
                // (thinning out as the camera nears it, so flying through smoke doesn't fill the screen with it)
                val cd = sqrt(sx * sx + sy * sy + sz * sz)
                if (cd < rad * 0.7) continue
                val a = (0.38 * smooth(0.0, 0.03, age) * (1.0 - age) * (1.0 - age) * gone * gone * smooth(rad * 0.7, rad * 3.0, cd)).toFloat()
                puff(sx, sy, sz, rad, 0.7f, 0.7f, 0.69f, a, seed, (age + fade).toFloat().coerceAtMost(1f), SMOKE)
            }
            px = qx; py = qy; pz = qz
        }
    }

    /**
     * An explosion, [bl] at camera-relative (x, y, z): a blinding flash, boiling fireballs that swell and cool from
     * white through orange to dull red, a shock ring racing out, sparks, burning debris trailing smoke, and dark smoke
     * that spreads and lingers after the fire's gone. Everything about it follows from where it is (so it's the same
     * every frame) and how far through it is.
     */
    private fun explosion(bl: Blast, x: Double, y: Double, z: Double) {
        val sz = bl.size
        val u = (bl.t / Combat.blastLife(bl)).coerceIn(0.0, 1.0)
        val big = sz >= 0.45
        val R = sz * 30.0
        val dist = sqrt(x * x + y * y + z * z).coerceAtLeast(1.0)
        // (tiny on screen: only the flash, the heart of the fire and its smoke)
        val detail = R / dist > 0.006
        val rnd = Rng((bl.pos.x * 7.3 + bl.pos.y * 13.1 + bl.pos.z * 3.7).toLong() * 2654435761L)
        fun dir(out: DoubleArray) {
            var dx: Double; var dy: Double; var dz: Double; var l: Double
            do { dx = rnd.range(-1f, 1f).toDouble(); dy = rnd.range(-1f, 1f).toDouble(); dz = rnd.range(-1f, 1f).toDouble(); l = dx * dx + dy * dy + dz * dz } while (l > 1 || l < 0.01)
            l = sqrt(l); out[0] = dx / l; out[1] = dy / l; out[2] = dz / l
        }
        val d = DoubleArray(3)
        // The flash
        if (u < 0.08) {
            val k = (1 - u / 0.08).let { it * it }.toFloat()
            puff(x, y, z, R * 1.6, 1f, 0.9f, 0.75f, 6f * k, 0f, 0f, GLOW)
            puff(x, y, z, R * 3.6, 1f, 0.7f, 0.45f, 1.4f * k, 0f, 0f, GLOW)
        }
        // The fire: a heart, and fireballs thrown out round it
        run {
            val w = 0.42
            if (u < w) {
                val f = u / w; val ex = 1 - (1 - f) * (1 - f) * (1 - f)
                puff(x, y, z, R * 0.85 * (0.55 + 0.75 * ex), 1f, 1f, 1f, (1.7 * (1 - f)).toFloat(), rnd.f(), f.toFloat(), FIRE)
            } else rnd.f()
        }
        val nf = if (big && detail) 10 else 3
        for (i in 0 until nf) {
            dir(d)
            val reach = 0.2 + 0.8 * rnd.f(); val size = 0.45 + 0.4 * rnd.f(); val w = 0.48 + 0.16 * rnd.f(); val seed = rnd.f()
            if (u >= w) continue
            val f = u / w; val ex = 1 - (1 - f) * (1 - f) * (1 - f)
            val o = R * reach * ex
            puff(x + d[0] * o, y + d[1] * o, z + d[2] * o, R * size * (0.55 + 0.9 * ex), 1f, 1f, 1f, (1.35 * Math.pow(1 - f, 1.1)).toFloat(), seed, f.toFloat(), FIRE)
        }
        // Smoke, lit by the fire at first, then sooty grey, spreading and thinning
        val ns = if (big && detail) 9 else 3
        for (i in 0 until ns) {
            dir(d)
            val reach = 0.2 + 0.8 * rnd.f(); val size = 0.35 + 0.3 * rnd.f(); val start = 0.06 + 0.08 * rnd.f(); val seed = rnd.f()
            if (u < start) continue
            val f = (u - start) / (1 - start); val ex = 1 - (1 - f) * (1 - f)
            val o = R * reach * (0.3 + 0.9 * ex)
            val lit = smoothF(0.05f, 0.4f, f.toFloat())
            val a = smoothF(0f, 0.1f, f.toFloat()) * Math.pow(1 - f, 1.1).toFloat() * 0.9f
            puff(x + d[0] * o, y + d[1] * o, z + d[2] * o, R * size * (0.7 + 1.2 * ex),
                0.6f + (0.34f - 0.6f) * lit, 0.32f + (0.33f - 0.32f) * lit, 0.14f + (0.34f - 0.14f) * lit, a, seed, f.toFloat(), SMOKE)
        }
        if (!big) return
        // The shock ring
        if (u < 0.35) {
            val f = u / 0.35
            puff(x, y, z, R * 3.6 * (1 - (1 - f) * (1 - f)) + 0.1, 0.85f, 0.92f, 1f, ((1 - f) * (1 - f) * 3.2).toFloat(), rnd.f(), f.toFloat(), RING)
        } else rnd.f()
        if (!detail) return
        // Sparks, flung out fast and dying quickly
        for (i in 0 until 22) {
            dir(d)
            val far = R * (2.0 + 4.0 * rnd.f())
            if (u >= 0.45) continue
            val o = far * (1 - kotlin.math.exp(-4 * u)); val o0 = far * (1 - kotlin.math.exp(-4 * max(0.0, u - 0.035)))
            val k = (1 - u / 0.45).let { it * it }.toFloat()
            strip(x + d[0] * o, y + d[1] * o, z + d[2] * o, x + d[0] * o0, y + d[1] * o0, z + d[2] * o0, R * 0.012 + 0.05, 1f, 0.8f, 0.45f, 4f * k)
        }
        // Burning debris, tumbling out and trailing smoke
        for (i in 0 until 7) {
            dir(d)
            val far = R * (1.5 + 2.5 * rnd.f()); val seed = rnd.f()
            fun at(v: Double) = far * (1 - kotlin.math.exp(-2.5 * v))
            val o = at(u)
            val burn = Math.pow(1 - u, 1.5).toFloat()
            puff(x + d[0] * o, y + d[1] * o, z + d[2] * o, R * 0.12, 1f, 0.55f, 0.2f, 3.5f * burn, seed, 0f, GLOW)
            for (j in 1..5) {
                val v = u - 0.045 * j
                if (v <= 0) break
                val oj = at(v)
                puff(x + d[0] * oj, y + d[1] * oj, z + d[2] * oj, R * 0.07 * (1 + j * 0.6), 0.34f, 0.33f, 0.33f, 0.55f * (1 - j / 6f) * burn, seed + j * 0.13f, v.toFloat(), SMOKE)
            }
        }
    }

    private val gunF = Frame()

    /** The terrain tool's beam: a wavering line from the emitter to where it hits, and sparks there. */
    private fun beam(s: Scene) {
        val o = s.gunPose(gunF)
        val f = gunF.fwd
        val ax = o.x + f.x * 0.235; val ay = o.y + f.y * 0.235; val az = o.z + f.z * 0.235
        val bx = s.beamEnd.x - s.cam.x; val by = s.beamEnd.y - s.cam.y; val bz = s.beamEnd.z - s.cam.z
        val r: Float; val g: Float; val b: Float
        if (s.gunBuild) { r = 0.3f; g = 0.85f; b = 1f } else { r = 1f; g = 0.5f; b = 0.18f }
        val k = s.beam * (0.85f + 0.15f * kotlin.math.sin(s.time * 53.0).toFloat())
        strip(ax, ay, az, bx, by, bz, 0.045, r, g, b, k * 2.2f)
        strip(ax, ay, az, bx, by, bz, 0.014, 0.6f + 0.4f * r, 0.6f + 0.4f * g, 0.6f + 0.4f * b, k * 5f)
        if (!s.beamHits) return
        // A glow where it hits, and sparks flying off it
        val l = sqrt(bx * bx + by * by + bz * bz)
        val tx = bx / l; val ty = by / l; val tz = bz / l
        strip(bx - tx * 0.5, by - ty * 0.5, bz - tz * 0.5, bx + tx * 0.2, by + ty * 0.2, bz + tz * 0.2, 0.45, r, g, b, k * 1.5f)
        for (i in 0 until 7) {
            val sx = rng.range(-1f, 1f); val sy = rng.range(-1f, 1f); val sz = rng.range(-1f, 1f)
            val sl = rng.range(0.25f, 0.9f)
            strip(bx, by, bz, bx + sx * sl - tx * 0.3, by + sy * sl - ty * 0.3, bz + sz * sl - tz * 0.3, 0.02,
                0.7f + 0.3f * r, 0.7f + 0.3f * g, 0.6f + 0.4f * b, k * 3f)
        }
    }

    /**
     * The spacewalk tether: a rope from the hatch to the waist. No simulation, just a line with a little sag
     * and a small loop where it clips on.
     */
    fun drawRope(gl: Gl, p: Renderer.Prog, vp: FloatArray, s: Scene, enc: Float) {
        if (!s.tether || rvao == 0) return
        val ax = s.tetherFrom.x - s.cam.x; val ay = s.tetherFrom.y - s.cam.y; val az = s.tetherFrom.z - s.cam.z
        val bx = s.tetherTo.x - s.cam.x; val by = s.tetherTo.y - s.cam.y; val bz = s.tetherTo.z - s.cam.z
        val dx = bx - ax; val dy = by - ay; val dz = bz - az
        val len = sqrt(dx * dx + dy * dy + dz * dz)
        if (len < 0.08) return
        val up = s.shipFrame.up
        var sx = -up.x; var sy = -up.y; var sz = -up.z
        if (abs(sx * dx + sy * dy + sz * dz) > 0.82 * len) {
            val rgt = s.shipFrame.right
            sx = rgt.x; sy = rgt.y; sz = rgt.z
        }
        val sag = min(2.2, len * 0.05)
        val n = ROPE_SEGS
        val px = DoubleArray(n + 1); val py = DoubleArray(n + 1); val pz = DoubleArray(n + 1)
        for (i in 0..n) {
            val t = i.toDouble() / n
            val droop = sin(Math.PI * t) * sag
            px[i] = ax + dx * t + sx * droop
            py[i] = ay + dy * t + sy * droop
            pz[i] = az + dz * t + sz * droop
        }
        rbuf.clear(); ropeTris = 0
        tube(px, py, pz, 0.042, 0.58f, 0.52f, 0.42f)
        val loop = 12
        val lx = DoubleArray(loop + 1); val ly = DoubleArray(loop + 1); val lz = DoubleArray(loop + 1)
        var ux = s.shipFrame.right.x; var uy = s.shipFrame.right.y; var uz = s.shipFrame.right.z
        var vx = s.shipFrame.fwd.x; var vy = s.shipFrame.fwd.y; var vz = s.shipFrame.fwd.z
        val belt = 0.16
        for (i in 0..loop) {
            val a = 2.0 * Math.PI * i / loop
            val c = cos(a) * belt; val sn = sin(a) * belt
            lx[i] = bx + ux * c + vx * sn
            ly[i] = by + uy * c + vy * sn
            lz[i] = bz + uz * c + vz * sn
        }
        tube(lx, ly, lz, 0.026, 0.50f, 0.45f, 0.36f)
        if (ropeTris == 0) return
        rbuf.flip()
        gl.useProgram(p.id)
        gl.uniformMatrix4fv(p.u("uVP"), vp)
        gl.uniform1f(p.u("uEnc"), enc)
        gl.disable(Gl.BLEND)
        gl.depthMask(true)
        gl.enable(Gl.CULL_FACE)
        gl.bindVertexArray(rvao)
        gl.bindBuffer(Gl.ARRAY_BUFFER, rvbo)
        gl.bufferData(Gl.ARRAY_BUFFER, rbuf.capacity(), null, Gl.STREAM_DRAW)
        gl.bufferSubData(Gl.ARRAY_BUFFER, 0, rbuf.limit(), rbuf)
        gl.drawArrays(Gl.TRIANGLES, 0, ropeTris * 3)
        gl.bindVertexArray(0)
    }

    /** A tube along the points. The ends stay open. */
    private fun tube(px: DoubleArray, py: DoubleArray, pz: DoubleArray, rad: Double, cr: Float, cg: Float, cb: Float) {
        val n = px.size - 1
        if (n < 1) return
        val sides = ROPE_SIDES
        val ux = DoubleArray(n + 1); val uy = DoubleArray(n + 1); val uz = DoubleArray(n + 1)
        val vx = DoubleArray(n + 1); val vy = DoubleArray(n + 1); val vz = DoubleArray(n + 1)
        var rx = 0.0; var ry = 1.0; var rz = 0.0
        for (i in 0..n) {
            var tx: Double; var ty: Double; var tz: Double
            if (i == 0) { tx = px[1] - px[0]; ty = py[1] - py[0]; tz = pz[1] - pz[0] }
            else if (i == n) { tx = px[n] - px[n - 1]; ty = py[n] - py[n - 1]; tz = pz[n] - pz[n - 1] }
            else { tx = px[i + 1] - px[i - 1]; ty = py[i + 1] - py[i - 1]; tz = pz[i + 1] - pz[i - 1] }
            var tl = sqrt(tx * tx + ty * ty + tz * tz)
            if (tl < 1e-8) { tx = 0.0; ty = 0.0; tz = 1.0; tl = 1.0 }
            tx /= tl; ty /= tl; tz /= tl
            var sdx = rx - tx * (rx * tx + ry * ty + rz * tz)
            var sdy = ry - ty * (rx * tx + ry * ty + rz * tz)
            var sdz = rz - tz * (rx * tx + ry * ty + rz * tz)
            var sl = sqrt(sdx * sdx + sdy * sdy + sdz * sdz)
            if (sl < 1e-5) {
                val ax = if (abs(tx) < 0.9) 1.0 else 0.0
                val ay = if (abs(tx) < 0.9) 0.0 else 1.0
                val dot = ax * tx + ay * ty
                sdx = ax - tx * dot; sdy = ay - ty * dot; sdz = -tz * dot
                sl = sqrt(sdx * sdx + sdy * sdy + sdz * sdz).coerceAtLeast(1e-8)
            }
            rx = sdx / sl; ry = sdy / sl; rz = sdz / sl
            ux[i] = rx; uy[i] = ry; uz[i] = rz
            vx[i] = ty * rz - tz * ry; vy[i] = tz * rx - tx * rz; vz[i] = tx * ry - ty * rx
        }
        for (i in 0 until n) {
            for (k in 0 until sides) {
                val a0 = 2.0 * Math.PI * k / sides
                val a1 = 2.0 * Math.PI * (k + 1) / sides
                val braid = if (k % 2 == 0) 1f else 0.78f
                val r = cr * braid; val g = cg * braid; val b = cb * braid
                val p00 = ring(px, py, pz, ux, uy, uz, vx, vy, vz, i, cos(a0), sin(a0), rad)
                val p10 = ring(px, py, pz, ux, uy, uz, vx, vy, vz, i + 1, cos(a0), sin(a0), rad)
                val p11 = ring(px, py, pz, ux, uy, uz, vx, vy, vz, i + 1, cos(a1), sin(a1), rad)
                val p01 = ring(px, py, pz, ux, uy, uz, vx, vy, vz, i, cos(a1), sin(a1), rad)
                ropeVert(p00, r, g, b); ropeVert(p01, r, g, b); ropeVert(p11, r, g, b); ropeTris++
                ropeVert(p00, r, g, b); ropeVert(p11, r, g, b); ropeVert(p10, r, g, b); ropeTris++
            }
        }
    }

    private fun ring(px: DoubleArray, py: DoubleArray, pz: DoubleArray, ux: DoubleArray, uy: DoubleArray, uz: DoubleArray, vx: DoubleArray, vy: DoubleArray, vz: DoubleArray, seg: Int, c: Double, sn: Double, rad: Double): DoubleArray {
        val ox = ux[seg] * c + vx[seg] * sn
        val oy = uy[seg] * c + vy[seg] * sn
        val oz = uz[seg] * c + vz[seg] * sn
        return doubleArrayOf(px[seg] + ox * rad, py[seg] + oy * rad, pz[seg] + oz * rad, ox, oy, oz)
    }

    private fun ropeVert(p: DoubleArray, cr: Float, cg: Float, cb: Float) {
        if (rbuf.remaining() < 36) return
        rbuf.putFloat(p[0].toFloat()); rbuf.putFloat(p[1].toFloat()); rbuf.putFloat(p[2].toFloat())
        rbuf.putFloat(p[3].toFloat()); rbuf.putFloat(p[4].toFloat()); rbuf.putFloat(p[5].toFloat())
        rbuf.putFloat(cr); rbuf.putFloat(cg); rbuf.putFloat(cb)
    }

    private fun streaks(s: Scene) {
        val v = s.vel
        val speed = v.len()
        if (speed < 20.0) return
        val k = (min(1.0, (speed - 20.0) / 200.0)).toFloat() * (if (s.onFoot) 0f else 1f)
        if (k <= 0f) return
        val len = min(40.0 + 240.0 * s.pulse, 0.02 * speed + s.pulse * 260.0) * (1.0 + 0.6 * s.superPulse)
        // Pulsing, the streaks take on colours (more crossing to a star, most in a super pulse)
        val tint = (0.75f * s.pulse + 0.3f * s.cruise + 0.2f * s.superPulse).coerceIn(0f, 1f)
        val dx = v.x / speed; val dy = v.y / speed; val dz = v.z / speed
        val half = BOX / 2.0
        for ((i, d) in dust.withIndex()) {
            // Each mote sits at a fixed place in a box that follows the camera round, wrapping
            val x = wrap(d[0] - s.cam.x) - half; val y = wrap(d[1] - s.cam.y) - half; val z = wrap(d[2] - s.cam.z) - half
            val dist = sqrt(x * x + y * y + z * z)
            val fade = (1.0 - dist / half).coerceIn(0.0, 1.0).toFloat()
            if (fade <= 0f) continue
            val br = k * fade * (0.25f + 0.8f * s.pulse) * (1f + 0.4f * s.superPulse) * (1f - 0.35f * tint)
            // (each its own vivid colour: cyan, blue, violet, magenta or gold)
            val pc = WARP_COLS[i % WARP_COLS.size]
            val cr = (0.7f + 0.1f * s.pulse) * (1 - tint) + pc[0] * 1.4f * tint
            val cg = (0.8f + 0.1f * s.pulse) * (1 - tint) + pc[1] * 1.4f * tint
            val cb = 1f * (1 - tint) + pc[2] * 1.4f * tint
            strip(x, y, z, x - dx * len, y - dy * len, z - dz * len, (0.025 + 0.09 * s.pulse) * (1.0 + 0.5 * s.superPulse), cr, cg, cb, br * (1f + 1.5f * s.pulse))
        }
    }

    private fun wrap(v: Double): Double { val m = v % BOX; return if (m < 0) m + BOX else m }

    /** The pulse drive's streak colours. */
    private val WARP_COLS = arrayOf(floatArrayOf(0.15f, 0.85f, 1f), floatArrayOf(0.25f, 0.4f, 1f), floatArrayOf(0.6f, 0.25f, 1f),
        floatArrayOf(1f, 0.25f, 0.75f), floatArrayOf(1f, 0.7f, 0.2f), floatArrayOf(0.3f, 0.6f, 1f))

    /** The scanner's pulse: a bright ring racing out across the ground from where you scanned, hugging the land. */
    private fun scanWave(s: Scene) {
        val age = s.scanAge
        if (age > 1.6f) return
        val b = s.near ?: return
        val r = age * 110.0
        if (r < 1.0) return
        val fade = (1f - age / 1.6f).let { it * it }
        val ux0 = s.scanCentre.x - b.pos.x; val uy0 = s.scanCentre.y - b.pos.y; val uz0 = s.scanCentre.z - b.pos.z
        val ul = sqrt(ux0 * ux0 + uy0 * uy0 + uz0 * uz0)
        if (ul < 1.0) return
        val ux = ux0 / ul; val uy = uy0 / ul; val uz = uz0 / ul
        var ax = -uz; var ay = 0.0; var az = ux
        if (kotlin.math.abs(uy) > 0.9) { ax = 1.0; ay = 0.0; az = 0.0 }
        val al = sqrt(ax * ax + ay * ay + az * az); ax /= al; ay /= al; az /= al
        val bx = uy * az - uz * ay; val by = uz * ax - ux * az; val bz = ux * ay - uy * ax
        val n = 72
        val px = DoubleArray(n + 1); val py = DoubleArray(n + 1); val pz = DoubleArray(n + 1)
        for (k in 0..n) {
            val a = 2 * Math.PI * (k % n) / n
            val c = kotlin.math.cos(a) * r; val sn = kotlin.math.sin(a) * r
            // A point r out along the ground, dropped onto the land (or the sea) just above it
            var dx = ux0 + ax * c + bx * sn; var dy = uy0 + ay * c + by * sn; var dz = uz0 + az * c + bz * sn
            val dl = sqrt(dx * dx + dy * dy + dz * dz); dx /= dl; dy /= dl; dz /= dl
            val gr = b.world.groundRadius(dx, dy, dz) + 0.6
            px[k] = b.pos.x + dx * gr - s.cam.x; py[k] = b.pos.y + dy * gr - s.cam.y; pz[k] = b.pos.z + dz * gr - s.cam.z
        }
        val w = 0.45 + r * 0.008
        if (System.getProperty("dbgscan") != null) System.err.println("scan ring r=$r q=$quads p0=${px[0]},${py[0]},${pz[0]}")
        for (k in 0 until n) {
            // each piece a little longer than its share so the ring has no gaps
            val ex = (px[k + 1] - px[k]) * 0.15; val ey = (py[k + 1] - py[k]) * 0.15; val ez = (pz[k + 1] - pz[k]) * 0.15
            strip(px[k] - ex, py[k] - ey, pz[k] - ez, px[k + 1] + ex, py[k + 1] + ey, pz[k + 1] + ez, w, 0.3f, 0.9f, 1f, 3f * fade)
        }
    }

    /** Rain, snow, dust, ash or strange lights round the camera, and lightning in a storm. */
    private fun weather(s: Scene) {
        val b = s.weatherBody ?: return
        val amt = s.weatherAmt
        val w = s.weather
        val ux0 = s.cam.x - b.pos.x; val uy0 = s.cam.y - b.pos.y; val uz0 = s.cam.z - b.pos.z
        val ul = sqrt(ux0 * ux0 + uy0 * uy0 + uz0 * uz0)
        val ux = ux0 / ul; val uy = uy0 / ul; val uz = uz0 / ul
        // Lightning: a jagged bolt from the clouds to the ground
        if (s.lightning > 0.25f) {
            val r = Rng(s.boltAt.x.toLong() * 7 + s.boltAt.z.toLong())
            var ax = s.boltAt.x - s.cam.x; var ay = s.boltAt.y - s.cam.y; var az = s.boltAt.z - s.cam.z
            for (k in 0 until 12) {
                val step = 110.0
                val jx = r.range(-1f, 1f) * 45.0; val jy = r.range(-1f, 1f) * 45.0; val jz = r.range(-1f, 1f) * 45.0
                val bx = ax + ux * step + jx; val by = ay + uy * step + jy; val bz = az + uz * step + jz
                strip(ax, ay, az, bx, by, bz, 4.0, 0.75f, 0.8f, 1f, 7f * s.lightning)
                strip(ax, ay, az, bx, by, bz, 1.2, 1f, 1f, 1f, 9f * s.lightning)
                ax = bx; ay = by; az = bz
            }
        }
        if (!Weather.falls(w) || amt < 0.03f || b.altitude(s.cam) > 3000) return
        // Directions: down, and the way the wind blows
        var wx = -uz; var wy = 0.0; var wz = ux
        if (kotlin.math.abs(uy) > 0.9) { wx = 1.0; wy = 0.0; wz = 0.0 }
        val wl = sqrt(wx * wx + wy * wy + wz * wz); wx /= wl; wy /= wl; wz /= wl
        val fall: Double; val wind: Double; val n: Int; val len: Double; val wid: Double
        val cr: Float; val cg: Float; val cb: Float; val k: Float
        when (w) {
            Weather.RAIN -> { fall = 14.0; wind = 3.0; n = 240; len = 1.1; wid = 0.012; cr = 0.62f; cg = 0.68f; cb = 0.8f; k = 0.55f }
            Weather.STORM -> { fall = 19.0; wind = 7.0; n = 360; len = 1.6; wid = 0.014; cr = 0.6f; cg = 0.66f; cb = 0.8f; k = 0.6f }
            Weather.ACID -> { fall = 12.0; wind = 3.0; n = 240; len = 1.0; wid = 0.014; cr = 0.55f; cg = 0.9f; cb = 0.3f; k = 0.6f }
            Weather.SNOW -> { fall = 1.3; wind = 1.0; n = 260; len = 0.07; wid = 0.045; cr = 1f; cg = 1f; cb = 1f; k = 0.9f }
            Weather.BLIZZARD -> { fall = 2.5; wind = 13.0; n = 380; len = 0.5; wid = 0.04; cr = 1f; cg = 1f; cb = 1f; k = 0.8f }
            Weather.DUST -> { fall = 0.6; wind = 15.0; n = 300; len = 0.9; wid = 0.05; cr = 0.95f; cg = 0.72f; cb = 0.45f; k = 0.35f }
            Weather.ASH -> { fall = 1.2; wind = 1.8; n = 200; len = 0.08; wid = 0.05; cr = 1f; cg = 0.45f; cb = 0.15f; k = 1.4f }
            Weather.HAIL -> { fall = 16.0; wind = 6.0; n = 220; len = 0.16; wid = 0.03; cr = 0.9f; cg = 0.93f; cb = 1f; k = 0.85f }
            Weather.SPORES -> { fall = 0.4; wind = 1.2; n = 180; len = 0.08; wid = 0.06; cr = 0.55f; cg = 0.85f; cb = 0.4f; k = 1.1f }
            Weather.EMBERS -> { fall = 0.8; wind = 2.4; n = 160; len = 0.12; wid = 0.04; cr = 1f; cg = 0.42f; cb = 0.1f; k = 1.6f }
            else -> { fall = 0.3; wind = 0.6; n = 90; len = 0.1; wid = 0.09; cr = 0.6f; cg = 0.5f; cb = 1f; k = 2.2f }
        }
        val vx = -ux * fall + wx * wind; val vy = -uy * fall + wy * wind; val vz = -uz * fall + wz * wind
        val vl = sqrt(vx * vx + vy * vy + vz * vz)
        val dx = vx / vl; val dy = vy / vl; val dz = vz / vl
        val box = 36.0; val half = box / 2
        val t = s.time
        val count = (n * amt).toInt()
        val r = Rng(911)
        fun wr(v: Double): Double { val m = v % box; return if (m < 0) m + box else m }
        for (i in 0 until count) {
            if (quads > MAX - 20) break
            val bx = r.f() * box; val by = r.f() * box; val bz = r.f() * box
            val ph = r.f()
            // Snowflakes and motes sway as they drift
            val sway = if (w == Weather.SNOW || w == Weather.LIGHTS || w == Weather.ASH) kotlin.math.sin(t * 1.3 + ph * 20) * 0.6 else 0.0
            val x = wr(bx - s.cam.x + vx * t + wx * sway) - half
            val y = wr(by - s.cam.y + vy * t + wy * sway) - half
            val z = wr(bz - s.cam.z + vz * t + wz * sway) - half
            val d2 = x * x + y * y + z * z
            if (d2 > half * half) continue
            val fade = (1.0 - sqrt(d2) / half).toFloat()
            // (a few of the ash's flakes still glowing)
            val glow = if (w == Weather.ASH) (if (ph < 0.25f) 1f else 0.12f) else 1f
            strip(x, y, z, x - dx * len, y - dy * len, z - dz * len, wid, cr, cg, cb, k * fade * amt * glow)
        }
    }

    private fun flames(s: Scene) {
        val f = s.shipFrame
        val v = s.vel
        val sp = max(1.0, v.len())
        val dx = v.x / sp; val dy = v.y / sp; val dz = v.z / sp
        val bx = s.shipPos.x - s.cam.x; val by = s.shipPos.y - s.cam.y; val bz = s.shipPos.z - s.cam.z
        // A cone of fire round the front, trailing back along the way the ship is falling
        val r = Rng((s.time * 30).toLong())
        for (i in 0 until 28) {
            val ang = r.f() * 6.283f
            val rad = 0.6 + 2.2 * r.f()
            val ox = (f.right.x * kotlin.math.cos(ang) + f.up.x * kotlin.math.sin(ang)) * rad
            val oy = (f.right.y * kotlin.math.cos(ang) + f.up.y * kotlin.math.sin(ang)) * rad
            val oz = (f.right.z * kotlin.math.cos(ang) + f.up.z * kotlin.math.sin(ang)) * rad
            val px = bx + dx * 5.5 + ox; val py = by + dy * 5.5 + oy; val pz = bz + dz * 5.5 + oz
            val len = (4.0 + 12.0 * r.f()) * s.heat
            val hot = r.f()
            strip(px, py, pz, px - dx * len, py - dy * len, pz - dz * len, 0.35 + 0.5 * r.f(), 1f, 0.45f + 0.35f * hot, 0.15f + 0.2f * hot, s.heat * (1.5f + 2f * hot))
        }
    }

    /** The mouth sitting in a system: a violet ring up close, and a small beacon you can see from far away. */
    private fun wormMouth(s: Scene) {
        val x = s.wormPos.x - s.cam.x
        val y = s.wormPos.y - s.cam.y
        val z = s.wormPos.z - s.cam.z
        val dist = sqrt(x * x + y * y + z * z).coerceAtLeast(1.0)
        var fx = -s.wormPos.x; var fy = -s.wormPos.y; var fz = -s.wormPos.z
        var fl = sqrt(fx * fx + fy * fy + fz * fz)
        if (fl < 1.0) { fx = 0.0; fy = 0.0; fz = 1.0; fl = 1.0 }
        fx /= fl; fy /= fl; fz /= fl
        var rx = fy; var ry = -fx; var rz = 0.0
        var rl = sqrt(rx * rx + ry * ry + rz * rz)
        if (rl < 1e-4) { rx = 0.0; ry = fz; rz = -fy; rl = sqrt(ry * ry + rz * rz).coerceAtLeast(1e-6) }
        rx /= rl; ry /= rl; rz /= rl
        val ux = fy * rz - fz * ry
        val uy = fz * rx - fx * rz
        val uz = fx * ry - fy * rx
        val t = s.time
        if (dist < 80_000) {
            val spin = t * 0.6
            val ringR = 520.0
            val n = 16
            for (k in 0 until n) {
                val a0 = spin + k * 6.2831853 / n
                val a1 = a0 + 6.2831853 / n
                fun pt(a: Double, rad: Double): Triple<Double, Double, Double> {
                    val c = kotlin.math.cos(a); val sn = kotlin.math.sin(a)
                    return Triple(x + (rx * c + ux * sn) * rad, y + (ry * c + uy * sn) * rad, z + (rz * c + uz * sn) * rad)
                }
                val p0 = pt(a0, ringR); val p1 = pt(a1, ringR)
                strip(p0.first, p0.second, p0.third, p1.first, p1.second, p1.third, 26.0, 0.55f, 0.28f, 1f, 1.7f)
            }
        }
        val glow = if (dist < 2500) 220.0 else min(7000.0, max(900.0, dist * 0.016))
        puff(x, y, z, glow, 0.45f, 0.25f, 1f, 1.5f, ((t * 0.05) % 1.0).toFloat(), 0.15f, RING)
        puff(x, y, z, glow * 0.45, 0.75f, 0.55f, 1f, 0.9f, 0.2f, 0f, GLOW)
    }

    private fun wormhole(s: Scene) {
        val f = s.camFrame
        val t = s.time
        val spin = t * 0.35
        for (i in 0 until 28) {
            val z = 40.0 + i * 48.0
            val wob = kotlin.math.sin(t * 0.6 + i * 0.35) * 18.0
            val wob2 = kotlin.math.cos(t * 0.45 + i * 0.28) * 14.0
            val cx = f.right.x * wob + f.up.x * wob2 + f.fwd.x * z
            val cy = f.right.y * wob + f.up.y * wob2 + f.fwd.y * z
            val cz = f.right.z * wob + f.up.z * wob2 + f.fwd.z * z
            val rad = 70.0 + 10.0 * kotlin.math.sin(i * 0.7 + t)
            val n = 10
            for (k in 0 until n) {
                val a0 = spin + k * 6.2831853 / n
                val a1 = a0 + 6.2831853 / n
                val x0 = cx + (f.right.x * kotlin.math.cos(a0) + f.up.x * kotlin.math.sin(a0)) * rad
                val y0 = cy + (f.right.y * kotlin.math.cos(a0) + f.up.y * kotlin.math.sin(a0)) * rad
                val z0 = cz + (f.right.z * kotlin.math.cos(a0) + f.up.z * kotlin.math.sin(a0)) * rad
                val x1 = cx + (f.right.x * kotlin.math.cos(a1) + f.up.x * kotlin.math.sin(a1)) * rad
                val y1 = cy + (f.right.y * kotlin.math.cos(a1) + f.up.y * kotlin.math.sin(a1)) * rad
                val z1 = cz + (f.right.z * kotlin.math.cos(a1) + f.up.z * kotlin.math.sin(a1)) * rad
                val dark = if (k % 3 == 0) 0.35f else 1f
                strip(x0, y0, z0, x1, y1, z1, 1.6, 0.45f * dark, 0.25f * dark, 0.95f, 1.4f)
            }
        }
    }

    private fun leviBeam(s: Scene) {
        val ax = s.leviMouth.x - s.cam.x
        val ay = s.leviMouth.y - s.cam.y
        val az = s.leviMouth.z - s.cam.z
        val bx = s.leviAim.x - s.cam.x
        val by = s.leviAim.y - s.cam.y
        val bz = s.leviAim.z - s.cam.z
        strip(ax, ay, az, bx, by, bz, 18.0, 0.55f, 0.85f, 1f, 1.6f)
        strip(ax, ay, az, bx, by, bz, 4.0, 0.9f, 0.95f, 1f, 2.2f)
    }

    private fun tunnel(s: Scene) {
        val f = s.camFrame
        val r = Rng(1234)
        val t = s.time
        for (i in 0 until 90) {
            val ang = r.f() * 6.283f
            val rad = 6.0 + 30.0 * r.f()
            val speed = 200.0 + 300.0 * r.f()
            val z = ((r.f() * 400.0 - t * speed) % 400.0 + 400.0) % 400.0 + 10.0
            val ox = (f.right.x * kotlin.math.cos(ang) + f.up.x * kotlin.math.sin(ang)) * rad
            val oy = (f.right.y * kotlin.math.cos(ang) + f.up.y * kotlin.math.sin(ang)) * rad
            val oz = (f.right.z * kotlin.math.cos(ang) + f.up.z * kotlin.math.sin(ang)) * rad
            val px = ox + f.fwd.x * z; val py = oy + f.fwd.y * z; val pz = oz + f.fwd.z * z
            val len = 30.0 + 60.0 * s.warp
            val c = r.f()
            strip(px, py, pz, px + f.fwd.x * len, py + f.fwd.y * len, pz + f.fwd.z * len, 0.2,
                0.5f + 0.5f * c, 0.6f + 0.3f * c, 1f, s.warp * 2.5f)
        }
    }

    companion object {
        const val MAX = 1600
        const val ROPE_SEGS = 16
        const val ROPE_SIDES = 6
        /** The line plus the belt loop, six sides, two triangles each. */
        const val ROPE_VERTS = (ROPE_SEGS + 12) * ROPE_SIDES * 6
        /** How many explosion sprites a frame can have, and their kinds (as in puff.frag). */
        const val PUFFS = 2400
        const val FIRE = 0; const val SMOKE = 1; const val RING = 2; const val GLOW = 3; const val NOZZLE = 4
        /** How far behind a missile's middle its motor's nozzle is (metres; the model's 2.5 m long). */
        const val MISSILE_TAIL = 1.25
        const val DUST = 220
        const val BOX = 110f
    }
}
