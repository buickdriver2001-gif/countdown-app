package com.wildmark.app

import android.opengl.GLES20
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Triangles uploaded to the graphics card once: position, normal, colour and wind sway for every vertex. */
class Mesh(b: MeshBuilder) {
    val count = b.size / MeshBuilder.VERT
    private val vbo: Int

    init {
        val buf = ByteBuffer.allocateDirect(b.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        buf.put(b.data, 0, b.size).position(0)
        val ids = IntArray(1)
        GLES20.glGenBuffers(1, ids, 0)
        vbo = ids[0]
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vbo)
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, b.size * 4, buf, GLES20.GL_STATIC_DRAW)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
    }

    fun draw(aPos: Int, aNor: Int, aCol: Int, aSway: Int) {
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vbo)
        GLES20.glEnableVertexAttribArray(aPos)
        GLES20.glVertexAttribPointer(aPos, 3, GLES20.GL_FLOAT, false, 40, 0)
        GLES20.glEnableVertexAttribArray(aNor)
        GLES20.glVertexAttribPointer(aNor, 3, GLES20.GL_FLOAT, false, 40, 12)
        GLES20.glEnableVertexAttribArray(aCol)
        GLES20.glVertexAttribPointer(aCol, 3, GLES20.GL_FLOAT, false, 40, 24)
        if (aSway >= 0) {
            GLES20.glEnableVertexAttribArray(aSway)
            GLES20.glVertexAttribPointer(aSway, 1, GLES20.GL_FLOAT, false, 40, 36)
        }
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, count)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
    }
}
