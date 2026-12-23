package com.sevenstudio.klok.ui.ringing.weather

import android.opengl.GLES30
import java.nio.Buffer
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

internal class GlProgram(vertex: String, fragment: String) {
    val id: Int = GLES30.glCreateProgram()
    private val locations = HashMap<String, Int>()

    init {
        val v = compile(GLES30.GL_VERTEX_SHADER, vertex)
        val f = compile(GLES30.GL_FRAGMENT_SHADER, fragment)
        GLES30.glAttachShader(id, v)
        GLES30.glAttachShader(id, f)
        GLES30.glLinkProgram(id)
        GLES30.glDeleteShader(v)
        GLES30.glDeleteShader(f)
        val status = IntArray(1)
        GLES30.glGetProgramiv(id, GLES30.GL_LINK_STATUS, status, 0)
        check(status[0] != 0) { "Program link failed: ${GLES30.glGetProgramInfoLog(id)}" }
    }

    fun use(): GlProgram = apply { GLES30.glUseProgram(id) }

    private fun at(name: String): Int = locations.getOrPut(name) { GLES30.glGetUniformLocation(id, name) }

    fun f(name: String, x: Float) = GLES30.glUniform1f(at(name), x)
    fun f(name: String, x: Float, y: Float) = GLES30.glUniform2f(at(name), x, y)
    fun f(name: String, v: FloatArray, scale: Float = 1f) =
        GLES30.glUniform3f(at(name), v[0] * scale, v[1] * scale, v[2] * scale)
    fun f(name: String, v: DoubleArray) =
        GLES30.glUniform3f(at(name), v[0].toFloat(), v[1].toFloat(), v[2].toFloat())
    fun i(name: String, x: Int) = GLES30.glUniform1i(at(name), x)

    fun texture(name: String, unit: Int, texture: Int, target: Int = GLES30.GL_TEXTURE_2D) {
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0 + unit)
        GLES30.glBindTexture(target, texture)
        i(name, unit)
    }

    private fun compile(type: Int, source: String): Int {
        val shader = GLES30.glCreateShader(type)
        GLES30.glShaderSource(shader, source)
        GLES30.glCompileShader(shader)
        val status = IntArray(1)
        GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, status, 0)
        check(status[0] != 0) { "Shader compile failed: ${GLES30.glGetShaderInfoLog(shader)}" }
        return shader
    }
}

/** Framebuffer with one or more same-sized colour textures. */
internal class GlTarget(
    val width: Int,
    val height: Int,
    formats: IntArray,
    mipmapped: Boolean = false,
) {
    val textures = IntArray(formats.size)
    val levels = if (mipmapped) 32 - Integer.numberOfLeadingZeros(maxOf(width, height)) else 1
    private val framebuffer = IntArray(1)

    init {
        GLES30.glGenTextures(formats.size, textures, 0)
        GLES30.glGenFramebuffers(1, framebuffer, 0)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, framebuffer[0])
        for (i in formats.indices) {
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textures[i])
            GLES30.glTexStorage2D(GLES30.GL_TEXTURE_2D, levels, formats[i], width, height)
            textureParameters(
                GLES30.GL_TEXTURE_2D,
                if (mipmapped) GLES30.GL_LINEAR_MIPMAP_LINEAR else GLES30.GL_LINEAR,
                GLES30.GL_CLAMP_TO_EDGE,
            )
            GLES30.glFramebufferTexture2D(
                GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0 + i, GLES30.GL_TEXTURE_2D, textures[i], 0,
            )
        }
        GLES30.glDrawBuffers(formats.size, IntArray(formats.size) { GLES30.GL_COLOR_ATTACHMENT0 + it }, 0)
        val status = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER)
        check(status == GLES30.GL_FRAMEBUFFER_COMPLETE) { "Framebuffer incomplete: $status" }
    }

    fun bind() {
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, framebuffer[0])
        GLES30.glViewport(0, 0, width, height)
    }

    fun clear() {
        bind()
        GLES30.glClearColor(0f, 0f, 0f, 0f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
    }

    fun release() {
        GLES30.glDeleteFramebuffers(1, framebuffer, 0)
        GLES30.glDeleteTextures(textures.size, textures, 0)
    }
}

/** Per-instance float attributes streamed each frame. */
internal class GlInstances(private val floats: IntArray, maxInstances: Int) {
    val data: FloatBuffer = floatBuffer(floats.sum() * maxInstances)
    private val vao = IntArray(1)
    private val vbo = IntArray(1)
    private val capacityBytes = data.capacity() * 4

    init {
        GLES30.glGenVertexArrays(1, vao, 0)
        GLES30.glGenBuffers(1, vbo, 0)
        GLES30.glBindVertexArray(vao[0])
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo[0])
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, capacityBytes, null, GLES30.GL_STREAM_DRAW)
        var offset = 0
        for (i in floats.indices) {
            GLES30.glEnableVertexAttribArray(i)
            GLES30.glVertexAttribPointer(i, floats[i], GLES30.GL_FLOAT, false, floats.sum() * 4, offset)
            GLES30.glVertexAttribDivisor(i, 1)
            offset += floats[i] * 4
        }
        GLES30.glBindVertexArray(0)
    }

    fun draw(count: Int) {
        if (count == 0) return
        GLES30.glBindVertexArray(vao[0])
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo[0])
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, capacityBytes, null, GLES30.GL_STREAM_DRAW)
        GLES30.glBufferSubData(GLES30.GL_ARRAY_BUFFER, 0, count * floats.sum() * 4, data as Buffer)
        GLES30.glDrawArraysInstanced(GLES30.GL_TRIANGLE_STRIP, 0, 4, count)
        GLES30.glBindVertexArray(0)
    }

    fun release() {
        GLES30.glDeleteVertexArrays(1, vao, 0)
        GLES30.glDeleteBuffers(1, vbo, 0)
    }
}

internal fun floatBuffer(size: Int): FloatBuffer =
    ByteBuffer.allocateDirect(size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()

internal fun textureParameters(target: Int, minFilter: Int, wrap: Int) {
    GLES30.glTexParameteri(target, GLES30.GL_TEXTURE_MIN_FILTER, minFilter)
    GLES30.glTexParameteri(target, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
    GLES30.glTexParameteri(target, GLES30.GL_TEXTURE_WRAP_S, wrap)
    GLES30.glTexParameteri(target, GLES30.GL_TEXTURE_WRAP_T, wrap)
    GLES30.glTexParameteri(target, GLES30.GL_TEXTURE_WRAP_R, wrap)
}
