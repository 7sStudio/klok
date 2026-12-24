package com.sevenstudio.klok.ui.ringing.weather

import android.opengl.GLES30
import java.nio.Buffer
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

internal class GlProgram(vertex: String, fragment: String, private val prepared: Prepared? = null) {
    val id: Int = GLES30.glCreateProgram()
    private val locations = HashMap<String, Int>()
    private val name = prepared?.name("program", vertex, fragment)
    private var shaders: IntArray? = null
    private var isChecked = false

    init {
        if (!load()) {
            shaders = intArrayOf(submit(GLES30.GL_VERTEX_SHADER, vertex), submit(GLES30.GL_FRAGMENT_SHADER, fragment)).onEach {
                GLES30.glAttachShader(id, it)
            }
            if (prepared != null) GLES30.glProgramParameteri(id, GLES30.GL_PROGRAM_BINARY_RETRIEVABLE_HINT, GLES30.GL_TRUE)
            // Asking how it went would wait for it. Left alone, drivers work on several programs at a time.
            GLES30.glLinkProgram(id)
        }
    }

    /** Four bytes of format, then what the driver gave. It may refuse its own after an update. */
    private fun load(): Boolean {
        val kept = name?.let { prepared?.read(it) } ?: return false
        if (kept.remaining() <= 4) return false
        val format = kept.int
        GLES30.glProgramBinary(id, format, kept, kept.remaining())
        isChecked = isLinked()
        while (GLES30.glGetError() != GLES30.GL_NO_ERROR) Unit
        return isChecked
    }

    private fun isLinked(): Boolean {
        val status = IntArray(1)
        GLES30.glGetProgramiv(id, GLES30.GL_LINK_STATUS, status, 0)
        return status[0] != 0
    }

    fun use(): GlProgram = apply {
        if (!isChecked) check()
        GLES30.glUseProgram(id)
    }

    private fun check() {
        isChecked = true
        val parts = shaders ?: return
        check(isLinked()) {
            "Program link failed: ${GLES30.glGetProgramInfoLog(id)} ${parts.joinToString { GLES30.glGetShaderInfoLog(it) }}"
        }
        parts.forEach { GLES30.glDeleteShader(it) }
        keep()
    }

    private fun keep() {
        val name = name ?: return
        val size = IntArray(1)
        GLES30.glGetProgramiv(id, GLES30.GL_PROGRAM_BINARY_LENGTH, size, 0)
        if (size[0] <= 0) return
        val content = ByteBuffer.allocateDirect(size[0] + 4).order(ByteOrder.nativeOrder())
        val format = IntArray(1)
        content.position(4)
        GLES30.glGetProgramBinary(id, size[0], size, 0, format, 0, content)
        if (GLES30.glGetError() != GLES30.GL_NO_ERROR || size[0] <= 0) return
        content.putInt(0, format[0])
        content.position(0)
        content.limit(size[0] + 4)
        prepared?.write(name) { content }
    }

    fun at(name: String): Int = locations.getOrPut(name) { GLES30.glGetUniformLocation(id, name) }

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

    private fun submit(type: Int, source: String): Int = GLES30.glCreateShader(type).also {
        GLES30.glShaderSource(it, source)
        GLES30.glCompileShader(it)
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
    val framebufferId: Int get() = framebuffer[0]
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
        releaseFramebuffer()
        GLES30.glDeleteTextures(textures.size, textures, 0)
    }

    /** For whoever keeps the textures. */
    fun releaseFramebuffer() = GLES30.glDeleteFramebuffers(1, framebuffer, 0)
}

/** Fetches pixels from the GPU without ever waiting for it. */
internal class GlReader {
    private val buffer = IntArray(1)
    private var capacity = 0
    private var fence = 0L
    private var bytes = 0

    val isBusy: Boolean get() = fence != 0L

    /** Asks for the framebuffer that is bound. */
    fun request(width: Int, height: Int, type: Int) {
        bytes = width * height * if (type == GLES30.GL_FLOAT) 16 else 4
        if (buffer[0] == 0) GLES30.glGenBuffers(1, buffer, 0)
        GLES30.glBindBuffer(GLES30.GL_PIXEL_PACK_BUFFER, buffer[0])
        if (capacity < bytes) {
            GLES30.glBufferData(GLES30.GL_PIXEL_PACK_BUFFER, bytes, null, GLES30.GL_STREAM_READ)
            capacity = bytes
        }
        GLES30.glReadPixels(0, 0, width, height, GLES30.GL_RGBA, type, 0)
        GLES30.glBindBuffer(GLES30.GL_PIXEL_PACK_BUFFER, 0)
        fence = GLES30.glFenceSync(GLES30.GL_SYNC_GPU_COMMANDS_COMPLETE, 0)
    }

    /** What was asked for, once it is there. [wait] for it, or come again with the next frame. */
    fun collect(wait: Boolean = false): ByteBuffer? {
        if (fence == 0L) return null
        val state = GLES30.glClientWaitSync(fence, GLES30.GL_SYNC_FLUSH_COMMANDS_BIT, if (wait) 1_000_000_000L else 0L)
        if (state != GLES30.GL_ALREADY_SIGNALED && state != GLES30.GL_CONDITION_SATISFIED && !wait) return null
        GLES30.glDeleteSync(fence)
        fence = 0L
        GLES30.glBindBuffer(GLES30.GL_PIXEL_PACK_BUFFER, buffer[0])
        val mapped = GLES30.glMapBufferRange(GLES30.GL_PIXEL_PACK_BUFFER, 0, bytes, GLES30.GL_MAP_READ_BIT) as? ByteBuffer
        val copy = mapped?.let { ByteBuffer.allocate(bytes).order(ByteOrder.nativeOrder()).put(it).apply { flip() } }
        GLES30.glUnmapBuffer(GLES30.GL_PIXEL_PACK_BUFFER)
        GLES30.glBindBuffer(GLES30.GL_PIXEL_PACK_BUFFER, 0)
        return copy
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

    private var uploaded = 0

    /** Sends the first [count] of [data]. */
    fun upload(count: Int) {
        uploaded = count
        if (count == 0) return
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo[0])
        // Only as much as there is: a new buffer of full size for a handful of drops would cost more than drawing them.
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, count * floats.sum() * 4, data as Buffer, GLES30.GL_STREAM_DRAW)
    }

    /** Draws what was sent last. */
    fun draw() {
        if (uploaded == 0) return
        GLES30.glBindVertexArray(vao[0])
        GLES30.glDrawArraysInstanced(GLES30.GL_TRIANGLE_STRIP, 0, 4, uploaded)
        GLES30.glBindVertexArray(0)
    }

    fun draw(count: Int) {
        upload(count)
        draw()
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
