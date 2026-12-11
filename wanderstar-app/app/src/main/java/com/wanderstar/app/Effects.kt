package com.wanderstar.app

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max
import kotlin.math.min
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

    fun init(gl: Gl) {
        vao = gl.genVertexArray(); vbo = gl.genBuffer()
        gl.bindVertexArray(vao)
        gl.bindBuffer(Gl.ARRAY_BUFFER, vbo)
        gl.bufferData(Gl.ARRAY_BUFFER, buf.capacity(), null, Gl.STREAM_DRAW)
        gl.enableVertexAttribArray(0); gl.vertexAttribPointer(0, 3, Gl.FLOAT, false, 36, 0)
        gl.enableVertexAttribArray(1); gl.vertexAttribPointer(1, 4, Gl.FLOAT, false, 36, 12)
        gl.enableVertexAttribArray(2); gl.vertexAttribPointer(2, 2, Gl.FLOAT, false, 36, 28)
        gl.bindVertexArray(0)
        for (d in dust) { d[0] = rng.range(0f, BOX); d[1] = rng.range(0f, BOX); d[2] = rng.range(0f, BOX) }
    }

    /** Builds this frame's strips (camera-relative) and draws them, glowing, with the depth test of the pass it's in. */
    fun draw(gl: Gl, p: Renderer.Prog, vp: FloatArray, s: Scene, enc: Float, ship: ShipModel) {
        buf.clear(); quads = 0
        if (s.shipShown) exhaust(s, ship)
        streaks(s)
        weather(s)
        scanWave(s)
        if (s.heat > 0.01f && s.shipShown) flames(s)
        if (s.warp > 0.01f) tunnel(s)
        if (s.gun && s.beam > 0.01f) beam(s)
        s.combat?.let { combat(s, it, ship) }
        s.cab?.let { cabFx(s, it) }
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
            val k = (0.4f + 1.6f * s.engine + 2f * s.boost) * flick
            strip(px, py, pz, ex, ey, ez, 0.42 * wide, gc[0], gc[1], gc[2], k * 1.4f)
            strip(px, py, pz, px - f.fwd.x * len * 0.55, py - f.fwd.y * len * 0.55, pz - f.fwd.z * len * 0.55, 0.2 * wide,
                0.6f + 0.4f * gc[0], 0.6f + 0.4f * gc[1], 0.6f + 0.4f * gc[2], k * 3f)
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
                strip(px, py, pz, px - f.fwd.x * len * 0.5, py - f.fwd.y * len * 0.5, pz - f.fwd.z * len * 0.5, 0.3, 1f, 0.85f, 0.6f, k * 2.6f)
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

    /** Laser bolts (yours green, pirates' red), pirates' exhausts, explosions. */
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
            when {
                b.big -> {
                    // A battleship's heavy bolt: a thick orange slug with a white-hot core
                    strip(x, y, z, x - dx * bk(140.0), y - dy * bk(140.0), z - dz * bk(140.0), 9.0, 1f, 0.35f, 0.08f, 2.4f)
                    strip(x, y, z, x - dx * bk(95.0), y - dy * bk(95.0), z - dz * bk(95.0), 3.0, 1f, 0.85f, 0.6f, 4.5f)
                }
                b.mine -> {
                    // Yours: a long green bolt, a bright core and a faint tail
                    strip(x, y, z, x - dx * bk(28.0), y - dy * bk(28.0), z - dz * bk(28.0), 0.95, 0.25f, 1f, 0.45f, 2.8f)
                    strip(x, y, z, x - dx * bk(20.0), y - dy * bk(20.0), z - dz * bk(20.0), 0.3, 0.85f, 1f, 0.9f, 6f)
                    if (run > 18) strip(x - dx * 18, y - dy * 18, z - dz * 18, x - dx * bk(70.0), y - dy * bk(70.0), z - dz * bk(70.0), 0.45, 0.2f, 0.9f, 0.4f, 0.55f)
                }
                else -> {
                    strip(x, y, z, x - dx * bk(26.0), y - dy * bk(26.0), z - dz * bk(26.0), 0.95, 1f, 0.22f, 0.1f, 2.8f)
                    strip(x, y, z, x - dx * bk(18.0), y - dy * bk(18.0), z - dz * bk(18.0), 0.3, 1f, 0.8f, 0.65f, 6f)
                    if (run > 16) strip(x - dx * 16, y - dy * 16, z - dz * 16, x - dx * bk(60.0), y - dy * bk(60.0), z - dz * bk(60.0), 0.45, 1f, 0.25f, 0.1f, 0.5f)
                }
            }
        }
        // The flash at your cannon's muzzle as it fires
        if (c.shotAge < 0.07 && s.shipShown) {
            val k = (1.0 - c.shotAge / 0.07).toFloat()
            val f = s.shipFrame
            val x = c.shotFrom.x - cx; val y = c.shotFrom.y - cy; val z = c.shotFrom.z - cz
            strip(x - f.fwd.x * 0.5, y - f.fwd.y * 0.5, z - f.fwd.z * 0.5, x + f.fwd.x * 4.5, y + f.fwd.y * 4.5, z + f.fwd.z * 4.5, 1.1, 0.5f, 1f, 0.6f, 4f * k)
            strip(x - f.right.x * 1.2, y - f.right.y * 1.2, z - f.right.z * 1.2, x + f.right.x * 1.2, y + f.right.y * 1.2, z + f.right.z * 1.2, 0.5, 0.8f, 1f, 0.85f, 3f * k)
            strip(x - f.up.x * 1.0, y - f.up.y * 1.0, z - f.up.z * 1.0, x + f.up.x * 1.0, y + f.up.y * 1.0, z + f.up.z * 1.0, 0.45, 0.8f, 1f, 0.85f, 3f * k)
        }
        for (m in c.missiles) {
            if (quads > MAX - 80) break
            val l = m.vel.len().coerceAtLeast(1.0)
            val dx = m.vel.x / l; val dy = m.vel.y / l; val dz = m.vel.z / l
            val x = m.pos.x - cx; val y = m.pos.y - cy; val z = m.pos.z - cz
            // The missile's body and its roaring flame
            val flick = 0.85f + 0.15f * kotlin.math.sin(s.time * 70.0 + m.life * 13).toFloat()
            // (its flame reaches back no further than where it was launched)
            val mr = m.pos.dist(m.origin)
            val body = kotlin.math.min(2.2, mr); val fl = kotlin.math.min(11.0, mr); val fc = kotlin.math.min(6.0, mr)
            strip(x, y, z, x - dx * body, y - dy * body, z - dz * body, 0.45, 1f, 1f, 1f, 3f)
            if (fl > body) strip(x - dx * body, y - dy * body, z - dz * body, x - dx * fl, y - dy * fl, z - dz * fl, 1.3, 1f, 0.55f, 0.15f, 3f * flick)
            if (fc > body) strip(x - dx * body, y - dy * body, z - dz * body, x - dx * fc, y - dy * fc, z - dz * fc, 0.5, 1f, 0.95f, 0.8f, 5f * flick)
            // Its smoke trail, spreading and fading behind it
            val st = kotlin.math.min(9.0, mr)
            var px = x - dx * st; var py = y - dy * st; var pz = z - dz * st
            for ((i, t) in m.trail.withIndex()) {
                val qx = t.x - cx; val qy = t.y - cy; val qz = t.z - cz
                val age = i / m.trail.size.toFloat()
                val w = 1.2 + 4.5 * age
                val k = (1f - age) * (1f - age)
                strip(px, py, pz, qx, qy, qz, w, 0.55f, 0.5f, 0.48f, 0.7f * k)
                if (i < 4) strip(px, py, pz, qx, qy, qz, w * 0.4, 1f, 0.5f, 0.2f, 1.2f * (1f - i / 4f))
                px = qx; py = qy; pz = qz
            }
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
            }
        }
        val ux = s.camFrame.up.x; val uy = s.camFrame.up.y; val uz = s.camFrame.up.z
        val rx = s.camFrame.right.x; val ry = s.camFrame.right.y; val rz = s.camFrame.right.z
        for (bl in c.blasts) {
            if (quads > MAX - 70) break
            val x = bl.pos.x - cx; val y = bl.pos.y - cy; val z = bl.pos.z - cz
            if (bl.kind != 0) {
                // Where a shot struck: a flash and sparks flying off (blue off a shield, orange off a hull)
                val t = (bl.t / 0.45).coerceIn(0.0, 1.0)
                val fade = ((1 - t) * (1 - t)).toFloat()
                val r: Float; val g: Float; val b: Float
                if (bl.kind == 1) { r = 0.35f; g = 0.85f; b = 1f } else { r = 1f; g = 0.6f; b = 0.2f }
                val fr = bl.size * (5.0 + 6.0 * t)
                strip(x - ux * fr * 0.5, y - uy * fr * 0.5, z - uz * fr * 0.5, x + ux * fr * 0.5, y + uy * fr * 0.5, z + uz * fr * 0.5, fr, r, g, b, 3.5f * fade)
                val sr = Rng((bl.pos.x * 7).toLong() * 31 + (bl.pos.z * 7).toLong())
                for (k in 0 until 10) {
                    val sx = sr.range(-1f, 1f).toDouble(); val sy = sr.range(-1f, 1f).toDouble(); val sz = sr.range(-1f, 1f).toDouble()
                    val sp = bl.size * (14.0 + 18.0 * sr.f()) * t
                    strip(x + sx * sp, y + sy * sp, z + sz * sp, x + sx * sp * 0.55, y + sy * sp * 0.55, z + sz * sp * 0.55, 0.12 * bl.size + 0.05, r * 0.5f + 0.5f, g * 0.5f + 0.5f, b * 0.5f + 0.5f, 4f * fade)
                }
                continue
            }
            val t = bl.t / (2.2 * bl.size + 0.3)
            val fade = ((1 - t) * (1 - t)).toFloat()
            val r = bl.size * (8.0 + 42.0 * kotlin.math.sqrt(t))
            // A white flash at the very start
            if (t < 0.12) {
                val fk = (1 - t / 0.12).toFloat()
                val fr = bl.size * 30.0
                strip(x - ux * fr * 0.5, y - uy * fr * 0.5, z - uz * fr * 0.5, x + ux * fr * 0.5, y + uy * fr * 0.5, z + uz * fr * 0.5, fr, 1f, 0.95f, 0.85f, 4f * fk)
            }
            // A fireball (crossed strips toward the camera)
            strip(x - ux * r * 0.5, y - uy * r * 0.5, z - uz * r * 0.5, x + ux * r * 0.5, y + uy * r * 0.5, z + uz * r * 0.5, r, 1f, 0.5f, 0.15f, 1.9f * fade)
            strip(x - rx * r * 0.3, y - ry * r * 0.3, z - rz * r * 0.3, x + rx * r * 0.3, y + ry * r * 0.3, z + rz * r * 0.3, r * 0.6, 1f, 0.85f, 0.6f, 2.6f * fade * fade)
            if (bl.size > 0.5) {
                // A shockwave ring racing outward
                val sw = bl.size * 110.0 * kotlin.math.sqrt(t)
                val sk = (1 - t).toFloat().let { it * it * it } * 1.4f
                val n = 28
                for (k in 0 until n) {
                    val a0 = 2 * Math.PI * k / n; val a1 = 2 * Math.PI * (k + 1) / n
                    val c0 = kotlin.math.cos(a0) * sw; val s0 = kotlin.math.sin(a0) * sw
                    val c1 = kotlin.math.cos(a1) * sw; val s1 = kotlin.math.sin(a1) * sw
                    strip(x + rx * c0 + ux * s0, y + ry * c0 + uy * s0, z + rz * c0 + uz * s0, x + rx * c1 + ux * s1, y + ry * c1 + uy * s1, z + rz * c1 + uz * s1,
                        bl.size * 2.2, 1f, 0.75f, 0.5f, sk)
                }
                // And burning debris flying out
                val sr = Rng(bl.pos.x.toLong() * 31 + bl.pos.z.toLong())
                for (k in 0 until 18) {
                    val dx = sr.range(-1f, 1f).toDouble(); val dy = sr.range(-1f, 1f).toDouble(); val dz = sr.range(-1f, 1f).toDouble()
                    val sp = bl.size * (20.0 + 34.0 * sr.f()) * kotlin.math.sqrt(t) * 2
                    strip(x + dx * sp, y + dy * sp, z + dz * sp, x + dx * sp * 0.75, y + dy * sp * 0.75, z + dz * sp * 0.75, 0.45 * bl.size, 1f, 0.65f, 0.3f, 3.2f * fade)
                }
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
        const val DUST = 220
        const val BOX = 110f
    }
}
