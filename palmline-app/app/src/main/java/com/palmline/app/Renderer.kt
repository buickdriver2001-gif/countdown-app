package com.palmline.app

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.tan

/**
 * Draws the city: the sun's shadow map round you, the sky, every building, street and palm lit physically (in high
 * dynamic range), you, then the glow of bright things, a film-like tone curve, smoothed edges and a warm grade.
 */
class Renderer(private val gl: Gl, private val read: (String) -> String) {

    class Prog(private val gl: Gl, val id: Int) {
        private val locs = HashMap<String, Int>()
        fun u(n: String): Int = locs.getOrPut(n) { gl.uniformLocation(id, n) }
    }

    private lateinit var pLit: Prog
    private lateinit var pDepth: Prog
    private lateinit var pSky: Prog
    private lateinit var pPost: Prog
    private lateinit var pFinal: Prog
    private val city = ArrayList<GpuMesh>()
    private var quadVao = 0
    private var width = 1; private var height = 1; private var fbW = 1; private var fbH = 1
    private var sceneFb = 0; private var sceneTex = 0; private var depthRb = 0
    private val bloomFb = IntArray(BLOOM); private val bloomTex = IntArray(BLOOM); private val bloomW = IntArray(BLOOM); private val bloomH = IntArray(BLOOM)
    private var hdr = true
    private var colorFormat = Gl.RGBA16F
    private var enc = 1f
    private var shadowFb = 0; private var shadowTex = 0
    private val shadowVP = FloatArray(16)
    private var shadowTexel = 0f
    private val view = FloatArray(16); private val proj = FloatArray(16); private val vp = FloatArray(16); private val tr = FloatArray(16)
    private val ident = FloatArray(16).also { M4.identity(it) }
    var ready = false; private set
    /** Pixels drawn per screen pixel (eased down if the phone can't keep up). */
    var scale = 1f

    // The late afternoon sun
    private val sun = V3(-0.55, 0.42, -0.72).norm()
    private val sunCol = floatArrayOf(3.2f, 2.45f, 1.8f)

    fun init(c: City, person: Person) {
        val ext = gl.extensions()
        hdr = ext.contains("GL_EXT_color_buffer_half_float") || ext.contains("GL_EXT_color_buffer_float")
        pLit = program("lit.vert", "lit.frag")
        pDepth = program("lit.vert", "depth.frag")
        pSky = program("quad.vert", "skybox.frag")
        pPost = program("quad.vert", "post.frag")
        pFinal = program("quad.vert", "final.frag")
        city.clear()
        for (m in c.meshes) city.add(GpuMesh.upload(gl, m))
        person.upload(gl)
        quadVao = gl.genVertexArray()
        // The shadow map
        shadowTex = gl.genTexture()
        gl.bindTexture(Gl.TEXTURE_2D, shadowTex)
        gl.texImage2D(Gl.TEXTURE_2D, 0, Gl.DEPTH_COMPONENT24, SHADOW, SHADOW, Gl.DEPTH_COMPONENT, Gl.UNSIGNED_INT, null)
        gl.texParameteri(Gl.TEXTURE_2D, Gl.TEXTURE_MIN_FILTER, Gl.LINEAR)
        gl.texParameteri(Gl.TEXTURE_2D, Gl.TEXTURE_MAG_FILTER, Gl.LINEAR)
        gl.texParameteri(Gl.TEXTURE_2D, Gl.TEXTURE_WRAP_S, Gl.CLAMP_TO_EDGE)
        gl.texParameteri(Gl.TEXTURE_2D, Gl.TEXTURE_WRAP_T, Gl.CLAMP_TO_EDGE)
        gl.texParameteri(Gl.TEXTURE_2D, Gl.TEXTURE_COMPARE_MODE, Gl.COMPARE_REF_TO_TEXTURE)
        gl.texParameteri(Gl.TEXTURE_2D, Gl.TEXTURE_COMPARE_FUNC, Gl.LEQUAL)
        shadowFb = gl.genFramebuffer()
        gl.bindFramebuffer(shadowFb)
        gl.framebufferTexture2D(Gl.DEPTH_ATTACHMENT, Gl.TEXTURE_2D, shadowTex, 0)
        gl.bindFramebuffer(0)
        ready = true
        resize(width, height)
    }

    fun resize(w: Int, h: Int) {
        width = max(1, w); height = max(1, h)
        if (!ready) return
        fbW = max(1, (width * scale).toInt()); fbH = max(1, (height * scale).toInt())
        if (sceneFb != 0) { gl.deleteFramebuffer(sceneFb); gl.deleteTexture(sceneTex); gl.deleteRenderbuffer(depthRb) }
        for (i in 0 until BLOOM) if (bloomFb[i] != 0) { gl.deleteFramebuffer(bloomFb[i]); gl.deleteTexture(bloomTex[i]) }
        colorFormat = if (hdr) Gl.RGBA16F else Gl.RGB10_A2
        if (!makeScene()) { hdr = false; colorFormat = Gl.RGB10_A2; makeScene() }
        enc = if (hdr) 1f else 0.25f
        var bw = fbW; var bh = fbH
        for (i in 0 until BLOOM) {
            bw = max(1, bw / 2); bh = max(1, bh / 2)
            bloomW[i] = bw; bloomH[i] = bh
            bloomTex[i] = colorTexture(bw, bh)
            bloomFb[i] = gl.genFramebuffer()
            gl.bindFramebuffer(bloomFb[i])
            gl.framebufferTexture2D(Gl.COLOR_ATTACHMENT0, Gl.TEXTURE_2D, bloomTex[i], 0)
        }
        gl.bindFramebuffer(0)
    }

    private fun makeScene(): Boolean {
        sceneTex = colorTexture(fbW, fbH)
        depthRb = gl.genRenderbuffer()
        gl.renderbufferStorage(depthRb, Gl.DEPTH_COMPONENT24, fbW, fbH)
        sceneFb = gl.genFramebuffer()
        gl.bindFramebuffer(sceneFb)
        gl.framebufferTexture2D(Gl.COLOR_ATTACHMENT0, Gl.TEXTURE_2D, sceneTex, 0)
        gl.framebufferRenderbuffer(Gl.DEPTH_ATTACHMENT, depthRb)
        return gl.checkFramebufferStatus() == Gl.FRAMEBUFFER_COMPLETE
    }

    private fun colorTexture(w: Int, h: Int): Int {
        val t = gl.genTexture()
        gl.bindTexture(Gl.TEXTURE_2D, t)
        if (colorFormat == Gl.RGBA16F) gl.texImage2D(Gl.TEXTURE_2D, 0, Gl.RGBA16F, w, h, Gl.RGBA, Gl.HALF_FLOAT, null)
        else gl.texImage2D(Gl.TEXTURE_2D, 0, Gl.RGB10_A2, w, h, Gl.RGBA, Gl.UNSIGNED_INT_2_10_10_10_REV, null)
        gl.texParameteri(Gl.TEXTURE_2D, Gl.TEXTURE_MIN_FILTER, Gl.LINEAR)
        gl.texParameteri(Gl.TEXTURE_2D, Gl.TEXTURE_MAG_FILTER, Gl.LINEAR)
        gl.texParameteri(Gl.TEXTURE_2D, Gl.TEXTURE_WRAP_S, Gl.CLAMP_TO_EDGE)
        gl.texParameteri(Gl.TEXTURE_2D, Gl.TEXTURE_WRAP_T, Gl.CLAMP_TO_EDGE)
        return t
    }

    fun draw(g: Game, person: Person) {
        if (!ready || sceneFb == 0) return
        val aspect = fbW.toFloat() / fbH
        val fov = 1.05f
        drawShadows(g, person)
        // The camera: turn, then move to where it is
        val cf = g.camFrame
        M4.view(view, cf.right, cf.up, cf.fwd)
        M4.perspective(proj, fov, aspect, 0.15f, 2500f)
        M4.mul(vp, proj, view)
        M4.identity(tr); tr[12] = (-g.cam.x).toFloat(); tr[13] = (-g.cam.y).toFloat(); tr[14] = (-g.cam.z).toFloat()
        M4.mul(vp, vp, tr)

        gl.bindFramebuffer(sceneFb)
        gl.viewport(0, 0, fbW, fbH)
        gl.depthMask(true)
        gl.clearColor(0f, 0f, 0f, 1f)
        gl.clear(Gl.COLOR_BUFFER_BIT or Gl.DEPTH_BUFFER_BIT)
        // The sky
        gl.disable(Gl.DEPTH_TEST); gl.disable(Gl.CULL_FACE); gl.disable(Gl.BLEND)
        gl.useProgram(pSky.id)
        val th = tan(fov / 2.0)
        gl.uniform3f(pSky.u("uCamR"), (cf.right.x * th * aspect).toFloat(), (cf.right.y * th * aspect).toFloat(), (cf.right.z * th * aspect).toFloat())
        gl.uniform3f(pSky.u("uCamU"), (cf.up.x * th).toFloat(), (cf.up.y * th).toFloat(), (cf.up.z * th).toFloat())
        gl.uniform3f(pSky.u("uCamF"), cf.fwd.x.toFloat(), cf.fwd.y.toFloat(), cf.fwd.z.toFloat())
        sunUniforms(pSky)
        gl.uniform1f(pSky.u("uTime"), (g.time % 10000.0).toFloat())
        gl.bindVertexArray(quadVao)
        gl.drawArrays(Gl.TRIANGLES, 0, 3)
        // The city and you
        gl.enable(Gl.DEPTH_TEST); gl.depthFunc(Gl.LEQUAL)
        gl.enable(Gl.CULL_FACE); gl.cullFace(Gl.BACK)
        val p = pLit
        gl.useProgram(p.id)
        gl.uniformMatrix4fv(p.u("uVP"), vp)
        gl.uniform3f(p.u("uCam"), g.cam.x.toFloat(), g.cam.y.toFloat(), g.cam.z.toFloat())
        sunUniforms(p)
        gl.activeTexture(Gl.TEXTURE0 + 4); gl.bindTexture(Gl.TEXTURE_2D, shadowTex)
        gl.uniform1i(p.u("uShadow"), 4)
        gl.activeTexture(Gl.TEXTURE0)
        gl.uniformMatrix4fv(p.u("uShadowVP"), shadowVP)
        gl.uniform1f(p.u("uShadowUV"), 1f / SHADOW)
        gl.uniform1f(p.u("uShadowTexel"), shadowTexel)
        gl.uniformMatrix4fv(p.u("uModel"), ident)
        // (palm fronds are two-sided)
        gl.disable(Gl.CULL_FACE)
        for (m in city) { gl.bindVertexArray(m.vao); gl.drawElements(Gl.TRIANGLES, m.count, Gl.UNSIGNED_SHORT, 0) }
        gl.enable(Gl.CULL_FACE)
        person.each { m, model ->
            gl.uniformMatrix4fv(p.u("uModel"), model)
            gl.bindVertexArray(m.vao); gl.drawElements(Gl.TRIANGLES, m.count, Gl.UNSIGNED_SHORT, 0)
        }
        gl.bindVertexArray(0)
        gl.invalidateDepth()
        post(g)
    }

    private fun sunUniforms(p: Prog) {
        gl.uniform3f(p.u("uSunDir"), sun.x.toFloat(), sun.y.toFloat(), sun.z.toFloat())
        gl.uniform3f(p.u("uSunCol"), sunCol[0], sunCol[1], sunCol[2])
        gl.uniform1f(p.u("uEnc"), enc)
    }

    /** Everything round you as the sun sees it (only depth): the shadow map. */
    private fun drawShadows(g: Game, person: Person) {
        val R = 70.0; val D = 300.0
        val L = sun
        val ref = if (abs(L.y) < 0.9) V3(0.0, 1.0, 0.0) else V3(1.0, 0.0, 0.0)
        val ax = V3().cross(V3(-L.x, -L.y, -L.z), ref).norm()
        val ay = V3().cross(ax, V3(-L.x, -L.y, -L.z)).norm()
        // Round you (a little ahead of the camera), snapped to whole texels so edges don't crawl as you move
        val f = g.camFrame.fwd
        var cx = g.pos.x + f.x * R * 0.35; var cy = g.pos.y; var cz = g.pos.z + f.z * R * 0.35
        val texel = 2 * R / SHADOW
        val a = cx * ax.x + cy * ax.y + cz * ax.z; val b = cx * ay.x + cy * ay.y + cz * ay.z
        val da = floor(a / texel) * texel - a; val db = floor(b / texel) * texel - b
        cx += ax.x * da + ay.x * db; cy += ax.y * da + ay.y * db; cz += ax.z * da + ay.z * db
        val m = shadowVP
        m[0] = (ax.x / R).toFloat(); m[4] = (ax.y / R).toFloat(); m[8] = (ax.z / R).toFloat(); m[12] = (-(cx * ax.x + cy * ax.y + cz * ax.z) / R).toFloat()
        m[1] = (ay.x / R).toFloat(); m[5] = (ay.y / R).toFloat(); m[9] = (ay.z / R).toFloat(); m[13] = (-(cx * ay.x + cy * ay.y + cz * ay.z) / R).toFloat()
        m[2] = (-L.x / D).toFloat(); m[6] = (-L.y / D).toFloat(); m[10] = (-L.z / D).toFloat(); m[14] = ((cx * L.x + cy * L.y + cz * L.z) / D).toFloat()
        m[3] = 0f; m[7] = 0f; m[11] = 0f; m[15] = 1f
        shadowTexel = texel.toFloat()
        gl.bindFramebuffer(shadowFb)
        gl.viewport(0, 0, SHADOW, SHADOW)
        gl.enable(Gl.DEPTH_TEST); gl.depthFunc(Gl.LEQUAL); gl.depthMask(true)
        gl.clear(Gl.DEPTH_BUFFER_BIT)
        gl.disable(Gl.BLEND); gl.disable(Gl.CULL_FACE)
        val p = pDepth
        gl.useProgram(p.id)
        gl.uniformMatrix4fv(p.u("uVP"), m)
        gl.uniformMatrix4fv(p.u("uModel"), ident)
        for (c in city) { gl.bindVertexArray(c.vao); gl.drawElements(Gl.TRIANGLES, c.count, Gl.UNSIGNED_SHORT, 0) }
        person.each { mesh, model ->
            gl.uniformMatrix4fv(p.u("uModel"), model)
            gl.bindVertexArray(mesh.vao); gl.drawElements(Gl.TRIANGLES, mesh.count, Gl.UNSIGNED_SHORT, 0)
        }
        gl.bindVertexArray(0)
    }

    private fun post(g: Game) {
        gl.disable(Gl.DEPTH_TEST); gl.disable(Gl.CULL_FACE); gl.disable(Gl.BLEND); gl.depthMask(false)
        gl.useProgram(pPost.id)
        gl.uniform1i(pPost.u("uTex"), 0)
        gl.uniform1f(pPost.u("uEnc"), enc)
        gl.uniform1f(pPost.u("uDec"), 1f / enc)
        gl.uniform1f(pPost.u("uThreshold"), 1.4f)
        gl.bindVertexArray(quadVao)
        gl.activeTexture(Gl.TEXTURE0)
        var src = sceneTex; var sw = fbW; var sh = fbH
        for (i in 0 until BLOOM) {
            gl.bindFramebuffer(bloomFb[i])
            gl.viewport(0, 0, bloomW[i], bloomH[i])
            gl.bindTexture(Gl.TEXTURE_2D, src)
            gl.uniform1i(pPost.u("uStep"), if (i == 0) 0 else 1)
            gl.uniform2f(pPost.u("uTexel"), 1f / sw, 1f / sh)
            gl.drawArrays(Gl.TRIANGLES, 0, 3)
            src = bloomTex[i]; sw = bloomW[i]; sh = bloomH[i]
        }
        gl.enable(Gl.BLEND); gl.blendFunc(Gl.ONE, Gl.ONE)
        gl.uniform1i(pPost.u("uStep"), 2)
        for (i in BLOOM - 1 downTo 1) {
            gl.bindFramebuffer(bloomFb[i - 1])
            gl.viewport(0, 0, bloomW[i - 1], bloomH[i - 1])
            gl.bindTexture(Gl.TEXTURE_2D, bloomTex[i])
            gl.uniform2f(pPost.u("uTexel"), 1f / bloomW[i], 1f / bloomH[i])
            gl.drawArrays(Gl.TRIANGLES, 0, 3)
        }
        gl.disable(Gl.BLEND)
        gl.bindFramebuffer(0)
        gl.viewport(0, 0, width, height)
        gl.useProgram(pFinal.id)
        gl.activeTexture(Gl.TEXTURE0); gl.bindTexture(Gl.TEXTURE_2D, sceneTex)
        gl.uniform1i(pFinal.u("uScene"), 0)
        gl.activeTexture(Gl.TEXTURE0 + 1); gl.bindTexture(Gl.TEXTURE_2D, bloomTex[0])
        gl.uniform1i(pFinal.u("uBloom"), 1)
        gl.uniform1f(pFinal.u("uDec"), 1f / enc)
        gl.uniform1f(pFinal.u("uEnc"), enc)
        gl.uniform1f(pFinal.u("uExposure"), 0.95f)
        gl.uniform2f(pFinal.u("uRes"), width.toFloat(), height.toFloat())
        gl.uniform2f(pFinal.u("uSceneTexel"), 1f / fbW, 1f / fbH)
        gl.uniform1f(pFinal.u("uTime"), (g.time % 1000.0).toFloat())
        gl.drawArrays(Gl.TRIANGLES, 0, 3)
        gl.bindVertexArray(0)
        gl.activeTexture(Gl.TEXTURE0)
        gl.depthMask(true)
    }

    // ---- Shaders ----

    private fun source(name: String): String {
        val sb = StringBuilder()
        for (line in read(name).lines()) {
            val t = line.trim()
            if (t.startsWith("#include ")) sb.append(read(t.removePrefix("#include ").trim() + ".glsl")).append('\n')
            else sb.append(line).append('\n')
        }
        return sb.toString()
    }

    private fun program(vs: String, fs: String): Prog {
        val head = "#version 300 es\nprecision highp float;\nprecision highp int;\n"
        val v = shader(Gl.VERTEX_SHADER, head + source(vs), vs)
        val f = shader(Gl.FRAGMENT_SHADER, head + source(fs), fs)
        val p = gl.createProgram()
        gl.attachShader(p, v); gl.attachShader(p, f)
        gl.linkProgram(p)
        if (!gl.programOk(p)) throw IllegalStateException("Couldn't link $vs + $fs: ${gl.programLog(p)}")
        gl.deleteShader(v); gl.deleteShader(f)
        return Prog(gl, p)
    }

    private fun shader(type: Int, src: String, name: String): Int {
        val s = gl.createShader(type)
        gl.shaderSource(s, src)
        gl.compileShader(s)
        if (!gl.shaderOk(s)) throw IllegalStateException("Couldn't compile $name: ${gl.shaderLog(s)}")
        return s
    }

    companion object {
        const val BLOOM = 5
        const val SHADOW = 2048
    }
}
