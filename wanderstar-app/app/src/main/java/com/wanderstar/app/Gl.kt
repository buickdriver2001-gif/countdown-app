package com.wanderstar.app

import java.nio.Buffer

/**
 * The OpenGL ES 3.0 calls the game draws with. On the phone they go straight to the graphics card; on a desktop
 * they can be written down and played back (to check how the game looks without a phone).
 */
interface Gl {
    fun createShader(type: Int): Int
    fun shaderSource(s: Int, src: String)
    fun compileShader(s: Int)
    fun shaderOk(s: Int): Boolean
    fun shaderLog(s: Int): String
    fun deleteShader(s: Int)
    fun createProgram(): Int
    fun attachShader(p: Int, s: Int)
    fun bindAttribLocation(p: Int, index: Int, name: String)
    fun linkProgram(p: Int)
    fun programOk(p: Int): Boolean
    fun programLog(p: Int): String
    fun useProgram(p: Int)
    fun uniformLocation(p: Int, name: String): Int
    fun uniform1i(l: Int, v: Int)
    fun uniform1f(l: Int, v: Float)
    fun uniform2f(l: Int, a: Float, b: Float)
    fun uniform3f(l: Int, a: Float, b: Float, c: Float)
    fun uniform4f(l: Int, a: Float, b: Float, c: Float, d: Float)
    fun uniformMatrix3fv(l: Int, m: FloatArray)
    fun uniformMatrix4fv(l: Int, m: FloatArray)
    /** Sets [count] vec4s of a uniform array from [v]. */
    fun uniform4fv(l: Int, count: Int, v: FloatArray)

    fun genBuffer(): Int
    fun bindBuffer(target: Int, id: Int)
    fun bufferData(target: Int, size: Int, data: Buffer?, usage: Int)
    fun bufferSubData(target: Int, offset: Int, size: Int, data: Buffer)
    fun deleteBuffer(id: Int)
    fun genVertexArray(): Int
    fun bindVertexArray(id: Int)
    fun deleteVertexArray(id: Int)
    fun enableVertexAttribArray(i: Int)
    fun vertexAttribPointer(i: Int, size: Int, type: Int, normalized: Boolean, stride: Int, offset: Int)
    fun vertexAttribDivisor(i: Int, d: Int)

    fun genTexture(): Int
    fun bindTexture(target: Int, id: Int)
    fun activeTexture(unit: Int)
    fun texImage2D(target: Int, level: Int, internalFormat: Int, w: Int, h: Int, format: Int, type: Int, data: Buffer?)
    fun texParameteri(target: Int, pname: Int, v: Int)
    fun generateMipmap(target: Int)
    fun deleteTexture(id: Int)

    fun genFramebuffer(): Int
    fun bindFramebuffer(id: Int)
    fun framebufferTexture2D(attachment: Int, texTarget: Int, tex: Int, level: Int)
    fun framebufferRenderbuffer(attachment: Int, rb: Int)
    fun checkFramebufferStatus(): Int
    fun deleteFramebuffer(id: Int)
    fun genRenderbuffer(): Int
    fun renderbufferStorage(rb: Int, format: Int, w: Int, h: Int)
    fun deleteRenderbuffer(id: Int)
    /** Copies framebuffer [from]'s depth (sw x sh) into [to]'s (dw x dh, nearest), and leaves [to] bound for drawing. */
    fun blitDepth(from: Int, to: Int, sw: Int, sh: Int, dw: Int, dh: Int)

    fun viewport(x: Int, y: Int, w: Int, h: Int)
    fun clearColor(r: Float, g: Float, b: Float, a: Float)
    fun clear(mask: Int)
    fun enable(cap: Int)
    fun disable(cap: Int)
    fun blendFunc(s: Int, d: Int)
    fun depthMask(on: Boolean)
    fun depthFunc(f: Int)
    fun cullFace(mode: Int)
    fun drawArrays(mode: Int, first: Int, count: Int)
    fun drawElements(mode: Int, count: Int, type: Int, offset: Int)
    fun drawElementsInstanced(mode: Int, count: Int, type: Int, offset: Int, instances: Int)
    fun extensions(): String
    /** Tells a tiled graphics card it needn't save the depth buffer (or colour) once a pass is done. */
    fun invalidateDepth()

    companion object {
        const val VERTEX_SHADER = 0x8B31; const val FRAGMENT_SHADER = 0x8B30
        const val ARRAY_BUFFER = 0x8892; const val ELEMENT_ARRAY_BUFFER = 0x8893
        const val STATIC_DRAW = 0x88E4; const val DYNAMIC_DRAW = 0x88E8; const val STREAM_DRAW = 0x88E0
        const val FLOAT = 0x1406; const val BYTE = 0x1400; const val UNSIGNED_BYTE = 0x1401
        const val UNSIGNED_SHORT = 0x1403; const val HALF_FLOAT = 0x140B
        const val TRIANGLES = 4; const val TRIANGLE_STRIP = 5; const val POINTS = 0; const val LINES = 1
        const val TEXTURE_2D = 0x0DE1; const val TEXTURE_CUBE_MAP = 0x8513; const val TEXTURE_CUBE_MAP_POSITIVE_X = 0x8515
        const val TEXTURE0 = 0x84C0
        const val TEXTURE_MIN_FILTER = 0x2801; const val TEXTURE_MAG_FILTER = 0x2800
        const val TEXTURE_WRAP_S = 0x2802; const val TEXTURE_WRAP_T = 0x2803; const val TEXTURE_WRAP_R = 0x8072
        const val NEAREST = 0x2600; const val LINEAR = 0x2601; const val LINEAR_MIPMAP_LINEAR = 0x2703
        const val REPEAT = 0x2901; const val CLAMP_TO_EDGE = 0x812F
        const val RGBA = 0x1908; const val RGB = 0x1907; const val RGBA8 = 0x8058; const val RGBA16F = 0x881A
        const val RGB10_A2 = 0x8059; const val UNSIGNED_INT_2_10_10_10_REV = 0x8368
        const val DEPTH_COMPONENT24 = 0x81A6; const val DEPTH_COMPONENT = 0x1902; const val UNSIGNED_INT = 0x1405
        const val TEXTURE_COMPARE_MODE = 0x884C; const val TEXTURE_COMPARE_FUNC = 0x884D; const val COMPARE_REF_TO_TEXTURE = 0x884E
        const val FRAMEBUFFER_COMPLETE = 0x8CD5
        const val COLOR_ATTACHMENT0 = 0x8CE0; const val DEPTH_ATTACHMENT = 0x8D00
        const val COLOR_BUFFER_BIT = 0x4000; const val DEPTH_BUFFER_BIT = 0x100
        const val DEPTH_TEST = 0x0B71; const val BLEND = 0x0BE2; const val CULL_FACE = 0x0B44
        const val LEQUAL = 0x0203; const val LESS = 0x0201; const val ALWAYS = 0x0207
        const val BACK = 0x0405; const val FRONT = 0x0404
        const val ZERO = 0; const val ONE = 1; const val SRC_ALPHA = 0x0302; const val ONE_MINUS_SRC_ALPHA = 0x0303
    }
}
