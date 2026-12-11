import com.wanderstar.app.Gl
import java.io.BufferedOutputStream
import java.io.DataOutputStream
import java.io.FileOutputStream
import java.nio.Buffer
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Writes down every GL call (with its data) so replay.py can play it back on a desktop's software GL. */
class TraceGl(path: String) : Gl {
    private val out = DataOutputStream(BufferedOutputStream(FileOutputStream(path), 1 shl 20))
    private var nextId = 1
    private val locs = HashMap<String, Int>()
    private var nextLoc = 1
    /** While true, draws and uniform settings aren't written (frames run only to load things up). */
    var muted = false

    private fun op(o: Int) = out.writeByte(o)
    private fun i(v: Int) = out.writeInt(Integer.reverseBytes(v))
    private fun f(v: Float) = out.writeInt(Integer.reverseBytes(java.lang.Float.floatToRawIntBits(v)))
    private fun s(v: String) { val b = v.toByteArray(); i(b.size); out.write(b) }
    private fun bytes(data: Buffer?, size: Int) {
        if (data == null) { i(-1); return }
        val bb = (data as ByteBuffer).duplicate().order(ByteOrder.nativeOrder())
        val arr = ByteArray(size)
        bb.get(arr, 0, size)
        i(size); out.write(arr)
    }
    private fun id(): Int = nextId++

    fun snapshot(name: String) { op(70); s(name); out.flush() }
    fun close() = out.close()

    override fun createShader(type: Int): Int { val k = id(); op(1); i(type); i(k); return k }
    override fun shaderSource(s: Int, src: String) { op(2); i(s); s(src) }
    override fun compileShader(s: Int) { op(3); i(s) }
    override fun shaderOk(s: Int) = true
    override fun shaderLog(s: Int) = ""
    override fun deleteShader(s: Int) { op(4); i(s) }
    override fun createProgram(): Int { val k = id(); op(5); i(k); return k }
    override fun attachShader(p: Int, s: Int) { op(6); i(p); i(s) }
    override fun bindAttribLocation(p: Int, index: Int, name: String) { op(7); i(p); i(index); s(name) }
    override fun linkProgram(p: Int) { op(8); i(p) }
    override fun programOk(p: Int) = true
    override fun programLog(p: Int) = ""
    override fun useProgram(p: Int) { op(9); i(p) }
    override fun uniformLocation(p: Int, name: String): Int {
        val key = "$p/$name"
        locs[key]?.let { return it }
        val k = nextLoc++
        locs[key] = k
        op(10); i(p); s(name); i(k)
        return k
    }
    override fun uniform1i(l: Int, v: Int) { if (muted) return; op(11); i(l); i(v) }
    override fun uniform1f(l: Int, v: Float) { if (muted) return; op(12); i(l); f(v) }
    override fun uniform2f(l: Int, a: Float, b: Float) { if (muted) return; op(13); i(l); f(a); f(b) }
    override fun uniform3f(l: Int, a: Float, b: Float, c: Float) { if (muted) return; op(14); i(l); f(a); f(b); f(c) }
    override fun uniform4f(l: Int, a: Float, b: Float, c: Float, d: Float) { if (muted) return; op(15); i(l); f(a); f(b); f(c); f(d) }
    override fun uniformMatrix3fv(l: Int, m: FloatArray) { if (muted) return; op(16); i(l); for (k in 0 until 9) f(m[k]) }
    override fun uniformMatrix4fv(l: Int, m: FloatArray) { if (muted) return; op(17); i(l); for (k in 0 until 16) f(m[k]) }
    override fun uniform4fv(l: Int, count: Int, v: FloatArray) { if (muted) return; op(18); i(l); i(count); for (k in 0 until count * 4) f(v[k]) }

    override fun genBuffer(): Int { val k = id(); op(20); i(k); return k }
    override fun bindBuffer(target: Int, id: Int) { op(21); i(target); i(id) }
    override fun bufferData(target: Int, size: Int, data: Buffer?, usage: Int) { op(22); i(target); i(size); bytes(data, size); i(usage) }
    override fun bufferSubData(target: Int, offset: Int, size: Int, data: Buffer) { op(23); i(target); i(offset); bytes(data, size) }
    override fun deleteBuffer(id: Int) { op(24); i(id) }
    override fun genVertexArray(): Int { val k = id(); op(25); i(k); return k }
    override fun bindVertexArray(id: Int) { op(26); i(id) }
    override fun deleteVertexArray(id: Int) { op(27); i(id) }
    override fun enableVertexAttribArray(i: Int) { op(28); i(i) }
    override fun vertexAttribPointer(i: Int, size: Int, type: Int, normalized: Boolean, stride: Int, offset: Int) {
        op(29); i(i); i(size); i(type); i(if (normalized) 1 else 0); i(stride); i(offset)
    }
    override fun vertexAttribDivisor(i: Int, d: Int) { op(30); i(i); i(d) }

    override fun genTexture(): Int { val k = id(); op(31); i(k); return k }
    override fun bindTexture(target: Int, id: Int) { op(32); i(target); i(id) }
    override fun activeTexture(unit: Int) { op(33); i(unit) }
    override fun texImage2D(target: Int, level: Int, internalFormat: Int, w: Int, h: Int, format: Int, type: Int, data: Buffer?) {
        op(34); i(target); i(level); i(internalFormat); i(w); i(h); i(format); i(type)
        if (data == null) i(-1) else bytes(data, (data as ByteBuffer).remaining())
    }
    override fun texParameteri(target: Int, pname: Int, v: Int) { op(35); i(target); i(pname); i(v) }
    override fun generateMipmap(target: Int) { op(36); i(target) }
    override fun deleteTexture(id: Int) { op(37); i(id) }

    override fun genFramebuffer(): Int { val k = id(); op(40); i(k); return k }
    override fun bindFramebuffer(id: Int) { op(41); i(id) }
    override fun framebufferTexture2D(attachment: Int, texTarget: Int, tex: Int, level: Int) { op(42); i(attachment); i(texTarget); i(tex); i(level) }
    override fun framebufferRenderbuffer(attachment: Int, rb: Int) { op(43); i(attachment); i(rb) }
    override fun checkFramebufferStatus(): Int { op(44); return Gl.FRAMEBUFFER_COMPLETE }
    override fun deleteFramebuffer(id: Int) { op(45); i(id) }
    override fun genRenderbuffer(): Int { val k = id(); op(46); i(k); return k }
    override fun renderbufferStorage(rb: Int, format: Int, w: Int, h: Int) { op(47); i(rb); i(format); i(w); i(h) }
    override fun deleteRenderbuffer(id: Int) { op(48); i(id) }
    override fun blitDepth(from: Int, to: Int, sw: Int, sh: Int, dw: Int, dh: Int) { op(49); i(from); i(to); i(sw); i(sh); i(dw); i(dh) }

    override fun viewport(x: Int, y: Int, w: Int, h: Int) { op(50); i(x); i(y); i(w); i(h) }
    override fun clearColor(r: Float, g: Float, b: Float, a: Float) { op(51); f(r); f(g); f(b); f(a) }
    override fun clear(mask: Int) { if (muted) return; op(52); i(mask) }
    override fun enable(cap: Int) { op(53); i(cap) }
    override fun disable(cap: Int) { op(54); i(cap) }
    override fun blendFunc(s: Int, d: Int) { op(55); i(s); i(d) }
    override fun depthMask(on: Boolean) { op(56); i(if (on) 1 else 0) }
    override fun depthFunc(f: Int) { op(57); i(f) }
    override fun cullFace(mode: Int) { op(58); i(mode) }
    override fun drawArrays(mode: Int, first: Int, count: Int) { if (muted) return; op(59); i(mode); i(first); i(count) }
    override fun drawElements(mode: Int, count: Int, type: Int, offset: Int) { if (muted) return; op(60); i(mode); i(count); i(type); i(offset) }
    override fun drawElementsInstanced(mode: Int, count: Int, type: Int, offset: Int, instances: Int) { if (muted) return; op(62); i(mode); i(count); i(type); i(offset); i(instances) }
    override fun extensions() = "GL_EXT_color_buffer_half_float GL_EXT_color_buffer_float"
    override fun invalidateDepth() { op(61) }
}
