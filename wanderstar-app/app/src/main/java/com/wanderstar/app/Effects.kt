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
        if (s.heat > 0.01f && s.shipShown) flames(s)
        if (s.warp > 0.01f) tunnel(s)
        if (s.gun && s.beam > 0.01f) beam(s)
        s.combat?.let { combat(s, it) }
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
            val wide = design.engines[e][2] / 0.6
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

    /** Laser bolts (yours green, pirates' red), pirates' exhausts, explosions. */
    private fun combat(s: Scene, c: Combat) {
        val cx = s.cam.x; val cy = s.cam.y; val cz = s.cam.z
        for (b in c.bolts) {
            if (quads > MAX - 40) break
            val l = b.vel.len()
            val dx = b.vel.x / l; val dy = b.vel.y / l; val dz = b.vel.z / l
            val x = b.pos.x - cx; val y = b.pos.y - cy; val z = b.pos.z - cz
            if (x * x + y * y + z * z > 9e6) continue
            if (b.mine) {
                strip(x, y, z, x - dx * 16, y - dy * 16, z - dz * 16, 0.5, 0.25f, 1f, 0.45f, 2.2f)
                strip(x, y, z, x - dx * 12, y - dy * 12, z - dz * 12, 0.16, 0.8f, 1f, 0.85f, 4f)
            } else {
                strip(x, y, z, x - dx * 16, y - dy * 16, z - dz * 16, 0.55, 1f, 0.22f, 0.1f, 2.2f)
                strip(x, y, z, x - dx * 12, y - dy * 12, z - dz * 12, 0.17, 1f, 0.75f, 0.6f, 4f)
            }
        }
        for (m in c.missiles) {
            if (quads > MAX - 40) break
            val l = m.vel.len().coerceAtLeast(1.0)
            val dx = m.vel.x / l; val dy = m.vel.y / l; val dz = m.vel.z / l
            val x = m.pos.x - cx; val y = m.pos.y - cy; val z = m.pos.z - cz
            // The missile's body, its flame, and a long fading trail
            strip(x, y, z, x - dx * 1.6, y - dy * 1.6, z - dz * 1.6, 0.35, 1f, 1f, 1f, 2.5f)
            strip(x - dx * 1.6, y - dy * 1.6, z - dz * 1.6, x - dx * 7, y - dy * 7, z - dz * 7, 0.7, 1f, 0.6f, 0.2f, 2.5f)
            strip(x - dx * 5, y - dy * 5, z - dz * 5, x - dx * 45, y - dy * 45, z - dz * 45, 1.2, 0.9f, 0.55f, 0.35f, 0.6f)
        }
        for (p in c.pirates) {
            if (quads > MAX - 40) break
            val f = p.frame
            val d = ShipModel.PIRATES[p.design.coerceIn(0, ShipModel.PIRATES.size - 1)]
            for (n in d.nozzles) {
                // (the model's +x is the ship's left)
                val px = p.pos.x - cx - f.right.x * n[0] + f.up.x * n[1] + f.fwd.x * n[2]
                val py = p.pos.y - cy - f.right.y * n[0] + f.up.y * n[1] + f.fwd.y * n[2]
                val pz = p.pos.z - cz - f.right.z * n[0] + f.up.z * n[1] + f.fwd.z * n[2]
                val len = 4.0 + p.speed / 60.0
                strip(px, py, pz, px - f.fwd.x * len, py - f.fwd.y * len, pz - f.fwd.z * len, 0.5, d.glow[0], d.glow[1], d.glow[2], 1.8f)
            }
        }
        for (bl in c.blasts) {
            if (quads > MAX - 60) break
            val x = bl.pos.x - cx; val y = bl.pos.y - cy; val z = bl.pos.z - cz
            val t = bl.t / (2.2 * bl.size + 0.3)
            val fade = ((1 - t) * (1 - t)).toFloat()
            val r = bl.size * (8.0 + 42.0 * kotlin.math.sqrt(t))
            // A fireball (crossed strips toward the camera) and sparks flying out
            val ux = s.camFrame.up.x; val uy = s.camFrame.up.y; val uz = s.camFrame.up.z
            val rx = s.camFrame.right.x; val ry = s.camFrame.right.y; val rz = s.camFrame.right.z
            strip(x - ux * r * 0.5, y - uy * r * 0.5, z - uz * r * 0.5, x + ux * r * 0.5, y + uy * r * 0.5, z + uz * r * 0.5, r, 1f, 0.55f, 0.2f, 1.6f * fade)
            strip(x - rx * r * 0.3, y - ry * r * 0.3, z - rz * r * 0.3, x + rx * r * 0.3, y + ry * r * 0.3, z + rz * r * 0.3, r * 0.6, 1f, 0.85f, 0.6f, 2.2f * fade * fade)
            if (bl.size > 0.5) {
                val sr = Rng(bl.pos.x.toLong() * 31 + bl.pos.z.toLong())
                for (k in 0 until 14) {
                    val dx = sr.range(-1f, 1f).toDouble(); val dy = sr.range(-1f, 1f).toDouble(); val dz = sr.range(-1f, 1f).toDouble()
                    val sp = bl.size * (20.0 + 30.0 * sr.f()) * kotlin.math.sqrt(t) * 2
                    strip(x + dx * sp, y + dy * sp, z + dz * sp, x + dx * sp * 0.8, y + dy * sp * 0.8, z + dz * sp * 0.8, 0.35 * bl.size, 1f, 0.7f, 0.35f, 3f * fade)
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
        val len = min(40.0, 0.02 * speed + s.pulse * 30.0)
        val dx = v.x / speed; val dy = v.y / speed; val dz = v.z / speed
        val half = BOX / 2.0
        for (d in dust) {
            // Each mote sits at a fixed place in a box that follows the camera round, wrapping
            val x = wrap(d[0] - s.cam.x) - half; val y = wrap(d[1] - s.cam.y) - half; val z = wrap(d[2] - s.cam.z) - half
            val dist = sqrt(x * x + y * y + z * z)
            val fade = (1.0 - dist / half).coerceIn(0.0, 1.0).toFloat()
            if (fade <= 0f) continue
            val br = k * fade * (0.25f + 0.8f * s.pulse)
            strip(x, y, z, x - dx * len, y - dy * len, z - dz * len, 0.025 + 0.03 * s.pulse, 0.7f + 0.2f * s.pulse, 0.8f + 0.1f * s.pulse, 1f, br)
        }
    }

    private fun wrap(v: Double): Double { val m = v % BOX; return if (m < 0) m + BOX else m }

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
        const val MAX = 700
        const val DUST = 220
        const val BOX = 110f
    }
}
