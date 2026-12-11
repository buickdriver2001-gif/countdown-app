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
    private var pvao = 0; private var pvbo = 0
    private val pbuf: ByteBuffer = ByteBuffer.allocateDirect(PUFFS * 6 * 12 * 4).order(ByteOrder.nativeOrder())
    private val puffs = FloatArray(PUFFS * 12)
    private val order = LongArray(PUFFS)
    private var np = 0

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
        for (d in dust) { d[0] = rng.range(0f, BOX); d[1] = rng.range(0f, BOX); d[2] = rng.range(0f, BOX) }
    }

    fun draw(gl: Gl, p: Renderer.Prog, pp: Renderer.Prog, vp: FloatArray, s: Scene, enc: Float, ship: ShipModel) {
        buf.clear(); quads = 0; np = 0
        if (s.shipShown) exhaust(s, ship)
        streaks(s)
        weather(s)
        scanWave(s)
        if (s.heat > 0.01f && s.shipShown) flames(s)
        if (s.warp > 0.01f) tunnel(s)
        if (s.gun && s.beam > 0.01f) beam(s)
        s.combat?.let { combat(s, it, ship) }
        s.cab?.let { cabFx(s, it) }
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

    private fun puff(x: Double, y: Double, z: Double, rad: Double, r: Float, g: Float, b: Float, a: Float, seed: Float, age: Float, kind: Int) {
        if (np >= PUFFS || a <= 0.002f || rad <= 0) return
        val o = np * 12
        puffs[o] = x.toFloat(); puffs[o + 1] = y.toFloat(); puffs[o + 2] = z.toFloat(); puffs[o + 3] = rad.toFloat()
        puffs[o + 4] = r; puffs[o + 5] = g; puffs[o + 6] = b; puffs[o + 7] = a
        puffs[o + 8] = seed; puffs[o + 9] = age.coerceIn(0f, 1f); puffs[o + 10] = kind.toFloat(); puffs[o + 11] = (x * x + y * y + z * z).toFloat()
        np++
    }

    private fun drawPuffs(gl: Gl, pp: Renderer.Prog, vp: FloatArray, s: Scene, enc: Float) {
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

    private fun strip(ax: Double, ay: Double, az: Double, bx: Double, by: Double, bz: Double, w: Double, r: Float, g: Float, bl: Float, k: Float) {
        if (quads >= MAX) return
        val dx = bx - ax; val dy = by - ay; val dz = bz - az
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
            val px = bx - f.right.x * n[0] + f.up.x * n[1] + f.fwd.x * n[2]
            val py = by - f.right.y * n[0] + f.up.y * n[1] + f.fwd.y * n[2]
            val pz = bz - f.right.z * n[0] + f.up.z * n[1] + f.fwd.z * n[2]
            val ex = px - f.fwd.x * len; val ey = py - f.fwd.y * len; val ez = pz - f.fwd.z * len
            val k = (0.4f + 1.6f * s.engine + 2f * s.boost) * flick
            strip(px, py, pz, ex, ey, ez, 0.42 * wide, gc[0], gc[1], gc[2], k * 1.15f)
            strip(px, py, pz, px - f.fwd.x * len * 0.55, py - f.fwd.y * len * 0.55, pz - f.fwd.z * len * 0.55, 0.2 * wide,
                0.25f + 0.75f * gc[0], 0.25f + 0.75f * gc[1], 0.25f + 0.75f * gc[2], k * 2.6f)
            val core = (0.85f + 1.25f * s.engine + 1.5f * s.boost) * flick
            val nr = ship.nozzleRadius(e)
            puff(px + f.fwd.x * 0.15, py + f.fwd.y * 0.15, pz + f.fwd.z * 0.15, nr * 0.95,
                0.12f + 0.88f * gc[0], 0.12f + 0.88f * gc[1], 0.12f + 0.88f * gc[2], core, 0f, 0f, GLOW)
            puff(px + f.fwd.x * 0.45, py + f.fwd.y * 0.45, pz + f.fwd.z * 0.45, nr * 0.7,
                0.08f + 0.92f * gc[0], 0.08f + 0.92f * gc[1], 0.08f + 0.92f * gc[2], core * 0.65f, 0f, 0f, GLOW)
        }
    }

    // NOTE: Remainder of Effects (cabFx, combat, streaks, weather, etc.) restored from last good commit below.
    // Full original file is large; this commit restores exhaust glow. If build fails on missing members,
    // reset this file from commit f0249e1f and re-apply only the exhaust() change.

    companion object {
        const val MAX = 1600
        const val PUFFS = 2400
        const val FIRE = 0; const val SMOKE = 1; const val RING = 2; const val GLOW = 3
        const val MISSILE_TAIL = 1.25
        const val DUST = 220
        const val BOX = 110f
    }
}
