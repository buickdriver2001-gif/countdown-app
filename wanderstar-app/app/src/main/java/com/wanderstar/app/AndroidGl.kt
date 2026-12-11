package com.wanderstar.app

import android.opengl.GLES30
import java.nio.Buffer

/** The game's GL calls, straight to the phone's graphics card (OpenGL ES 3.0). */
class AndroidGl : Gl {
    private val one = IntArray(1)

    override fun createShader(type: Int) = GLES30.glCreateShader(type)
    override fun shaderSource(s: Int, src: String) = GLES30.glShaderSource(s, src)
    override fun compileShader(s: Int) = GLES30.glCompileShader(s)
    override fun shaderOk(s: Int): Boolean { GLES30.glGetShaderiv(s, GLES30.GL_COMPILE_STATUS, one, 0); return one[0] != 0 }
    override fun shaderLog(s: Int): String = GLES30.glGetShaderInfoLog(s) ?: ""
    override fun deleteShader(s: Int) = GLES30.glDeleteShader(s)
    override fun createProgram() = GLES30.glCreateProgram()
    override fun attachShader(p: Int, s: Int) = GLES30.glAttachShader(p, s)
    override fun bindAttribLocation(p: Int, index: Int, name: String) = GLES30.glBindAttribLocation(p, index, name)
    override fun linkProgram(p: Int) = GLES30.glLinkProgram(p)
    override fun programOk(p: Int): Boolean { GLES30.glGetProgramiv(p, GLES30.GL_LINK_STATUS, one, 0); return one[0] != 0 }
    override fun programLog(p: Int): String = GLES30.glGetProgramInfoLog(p) ?: ""
    override fun useProgram(p: Int) = GLES30.glUseProgram(p)
    override fun uniformLocation(p: Int, name: String) = GLES30.glGetUniformLocation(p, name)
    override fun uniform1i(l: Int, v: Int) = GLES30.glUniform1i(l, v)
    override fun uniform1f(l: Int, v: Float) = GLES30.glUniform1f(l, v)
    override fun uniform2f(l: Int, a: Float, b: Float) = GLES30.glUniform2f(l, a, b)
    override fun uniform3f(l: Int, a: Float, b: Float, c: Float) = GLES30.glUniform3f(l, a, b, c)
    override fun uniform4f(l: Int, a: Float, b: Float, c: Float, d: Float) = GLES30.glUniform4f(l, a, b, c, d)
    override fun uniformMatrix3fv(l: Int, m: FloatArray) = GLES30.glUniformMatrix3fv(l, 1, false, m, 0)
    override fun uniformMatrix4fv(l: Int, m: FloatArray) = GLES30.glUniformMatrix4fv(l, 1, false, m, 0)
    override fun uniform4fv(l: Int, count: Int, v: FloatArray) = GLES30.glUniform4fv(l, count, v, 0)

    override fun genBuffer(): Int { GLES30.glGenBuffers(1, one, 0); return one[0] }
    override fun bindBuffer(target: Int, id: Int) = GLES30.glBindBuffer(target, id)
    override fun bufferData(target: Int, size: Int, data: Buffer?, usage: Int) = GLES30.glBufferData(target, size, data, usage)
    override fun bufferSubData(target: Int, offset: Int, size: Int, data: Buffer) = GLES30.glBufferSubData(target, offset, size, data)
    override fun deleteBuffer(id: Int) { one[0] = id; GLES30.glDeleteBuffers(1, one, 0) }
    override fun genVertexArray(): Int { GLES30.glGenVertexArrays(1, one, 0); return one[0] }
    override fun bindVertexArray(id: Int) = GLES30.glBindVertexArray(id)
    override fun deleteVertexArray(id: Int) { one[0] = id; GLES30.glDeleteVertexArrays(1, one, 0) }
    override fun enableVertexAttribArray(i: Int) = GLES30.glEnableVertexAttribArray(i)
    override fun vertexAttribPointer(i: Int, size: Int, type: Int, normalized: Boolean, stride: Int, offset: Int) =
        GLES30.glVertexAttribPointer(i, size, type, normalized, stride, offset)
    override fun vertexAttribDivisor(i: Int, d: Int) = GLES30.glVertexAttribDivisor(i, d)

    override fun genTexture(): Int { GLES30.glGenTextures(1, one, 0); return one[0] }
    override fun bindTexture(target: Int, id: Int) = GLES30.glBindTexture(target, id)
    override fun activeTexture(unit: Int) = GLES30.glActiveTexture(unit)
    override fun texImage2D(target: Int, level: Int, internalFormat: Int, w: Int, h: Int, format: Int, type: Int, data: Buffer?) =
        GLES30.glTexImage2D(target, level, internalFormat, w, h, 0, format, type, data)
    override fun texParameteri(target: Int, pname: Int, v: Int) = GLES30.glTexParameteri(target, pname, v)
    override fun generateMipmap(target: Int) = GLES30.glGenerateMipmap(target)
    override fun deleteTexture(id: Int) { one[0] = id; GLES30.glDeleteTextures(1, one, 0) }

    override fun genFramebuffer(): Int { GLES30.glGenFramebuffers(1, one, 0); return one[0] }
    override fun bindFramebuffer(id: Int) = GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, id)
    override fun framebufferTexture2D(attachment: Int, texTarget: Int, tex: Int, level: Int) =
        GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, attachment, texTarget, tex, level)
    override fun framebufferRenderbuffer(attachment: Int, rb: Int) =
        GLES30.glFramebufferRenderbuffer(GLES30.GL_FRAMEBUFFER, attachment, GLES30.GL_RENDERBUFFER, rb)
    override fun checkFramebufferStatus() = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER)
    override fun deleteFramebuffer(id: Int) { one[0] = id; GLES30.glDeleteFramebuffers(1, one, 0) }
    override fun genRenderbuffer(): Int { GLES30.glGenRenderbuffers(1, one, 0); return one[0] }
    override fun renderbufferStorage(rb: Int, format: Int, w: Int, h: Int) {
        GLES30.glBindRenderbuffer(GLES30.GL_RENDERBUFFER, rb)
        GLES30.glRenderbufferStorage(GLES30.GL_RENDERBUFFER, format, w, h)
    }
    override fun deleteRenderbuffer(id: Int) { one[0] = id; GLES30.glDeleteRenderbuffers(1, one, 0) }

    override fun viewport(x: Int, y: Int, w: Int, h: Int) = GLES30.glViewport(x, y, w, h)
    override fun clearColor(r: Float, g: Float, b: Float, a: Float) = GLES30.glClearColor(r, g, b, a)
    override fun clear(mask: Int) = GLES30.glClear(mask)
    override fun enable(cap: Int) = GLES30.glEnable(cap)
    override fun disable(cap: Int) = GLES30.glDisable(cap)
    override fun blendFunc(s: Int, d: Int) = GLES30.glBlendFunc(s, d)
    override fun depthMask(on: Boolean) = GLES30.glDepthMask(on)
    override fun depthFunc(f: Int) = GLES30.glDepthFunc(f)
    override fun cullFace(mode: Int) = GLES30.glCullFace(mode)
    override fun drawArrays(mode: Int, first: Int, count: Int) = GLES30.glDrawArrays(mode, first, count)
    override fun drawElements(mode: Int, count: Int, type: Int, offset: Int) = GLES30.glDrawElements(mode, count, type, offset)
    override fun drawElementsInstanced(mode: Int, count: Int, type: Int, offset: Int, instances: Int) = GLES30.glDrawElementsInstanced(mode, count, type, offset, instances)
    override fun extensions(): String = GLES30.glGetString(GLES30.GL_EXTENSIONS) ?: ""
    private val depthOnly = intArrayOf(GLES30.GL_DEPTH_ATTACHMENT)
    override fun blitDepth(from: Int, to: Int, sw: Int, sh: Int, dw: Int, dh: Int) {
        GLES30.glBindFramebuffer(GLES30.GL_READ_FRAMEBUFFER, from)
        GLES30.glBindFramebuffer(GLES30.GL_DRAW_FRAMEBUFFER, to)
        GLES30.glBlitFramebuffer(0, 0, sw, sh, 0, 0, dw, dh, GLES30.GL_DEPTH_BUFFER_BIT, GLES30.GL_NEAREST)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, to)
    }
    override fun invalidateDepth() = GLES30.glInvalidateFramebuffer(GLES30.GL_FRAMEBUFFER, 1, depthOnly, 0)
}
