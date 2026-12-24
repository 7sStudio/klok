package com.sevenstudio.klok.ui.ringing.weather

import android.graphics.Bitmap
import android.opengl.GLES30
import java.nio.ByteBuffer

/**
 * The letters standing in the landscape. They come and go at once when somebody takes them out or puts
 * them back, and one text fades into the next.
 */
internal class Letters(private val prepared: Prepared?) {
    private val textures = IntArray(2)
    private val inks = arrayOf(floatArrayOf(0f, 0f, 0f), floatArrayOf(0f, 0f, 0f))
    private val shades = floatArrayOf(0f, 0f)
    private var latest = 0
    private var size = 0 to 0
    private val blendProgram by lazy { GlProgram(WeatherShaders.FULLSCREEN_VS, WeatherShaders.BLEND_TITLES_FS, prepared) }

    var isDark = false
        private set
    private var isAway = true
    private var isEmpty = true

    /** 1 while they stand there, 0 while they are out. */
    var strength = 0f
        private set

    /** Share of the latest text; the rest is still the one before. */
    var share = 1f
        private set

    val texture get() = textures[latest]
    val textureBefore get() = textures[1 - latest]
    val ink get() = inks[latest]
    val inkBefore get() = inks[1 - latest]
    val shade get() = shades[latest]
    val shadeBefore get() = shades[1 - latest]

    /** They are where they are wanted, and nothing about them changes any more. */
    val isStanding get() = !isEmpty && !isAway && strength >= 1f
    val isGone get() = strength <= 0f

    /** Nothing about them differs from one frame to the next. */
    val isStill get() = share >= 1f && strength == if (isAway || isEmpty) 0f else 1f

    /** @param mask white on nothing, with the shape of the picture. */
    fun set(mask: Bitmap?, dark: Boolean, emptyVao: Int) {
        isEmpty = mask == null
        if (mask == null) return
        if (strength > 0f && textures[latest] != 0) {
            if (share < 1f && share > 0f) melt(emptyVao)
            share = 0f
        } else {
            share = 1f
        }
        latest = 1 - latest
        isDark = dark
        upload(mask)
    }

    /** @param inSeconds how long they take to light up when they come back. */
    fun setAway(away: Boolean, inSeconds: Float = IN_SECONDS) {
        isAway = away
        lightsUpIn = inSeconds
    }

    private var lightsUpIn = IN_SECONDS

    /** They are on their way in, or there. */
    val isLit get() = !isEmpty && !isAway && strength > 0f

    /** @param night how dark it is: letters that shine as at noon would blind. */
    fun step(dt: Float, night: Float) {
        val there = !isAway && !isEmpty
        strength = when {
            dt <= 0f -> if (there) 1f else 0f
            there -> (strength + dt / lightsUpIn).coerceAtMost(1f)
            else -> (strength - dt / OUT_SECONDS).coerceAtLeast(0f)
        }
        share = if (dt <= 0f) 1f else (share + dt / CHANGE_SECONDS).coerceAtMost(1f)
        val light = if (isDark) DARK else LIGHT * (1f - 0.45f * night)
        inks[latest] = if (isDark) floatArrayOf(light * 0.55f, light * 0.8f, light * 1.5f) else floatArrayOf(light * 1.03f, light, light * 0.93f)
        shades[latest] = if (isDark) 0f else 0.34f
    }

    /** A third text while the second is still coming in: the two become one, which then leaves as a whole. */
    private fun melt(emptyVao: Int) {
        val (width, height) = size
        val both = GlTarget(width, height, intArrayOf(GLES30.GL_R8), mipmapped = true)
        GLES30.glBindVertexArray(emptyVao)
        GLES30.glDisable(GLES30.GL_BLEND)
        both.bind()
        blendProgram.use().apply {
            texture("uOld", 0, textures[1 - latest])
            texture("uNew", 1, textures[latest])
            f("uShare", smooth(0f, 1f, share))
        }
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, both.textures[0])
        GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
        val t = smooth(0f, 1f, share)
        inks[latest] = FloatArray(3) { lerp(inks[1 - latest][it], inks[latest][it], t) }
        shades[latest] = lerp(shades[1 - latest], shades[latest], t)
        GLES30.glDeleteTextures(1, textures, latest)
        textures[latest] = both.textures[0]
        both.releaseFramebuffer()
    }

    private fun upload(mask: Bitmap) {
        // A new texture each time: the one before may still be read by frames on their way to the screen.
        if (textures[latest] != 0) GLES30.glDeleteTextures(1, textures, latest)
        GLES30.glGenTextures(1, textures, latest)
        val pixels = ByteBuffer.allocateDirect(mask.byteCount)
        mask.copyPixelsToBuffer(pixels)
        pixels.flip()
        size = mask.width to mask.height
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textures[latest])
        GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 1)
        GLES30.glPixelStorei(GLES30.GL_UNPACK_ROW_LENGTH, mask.rowBytes)
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_R8, mask.width, mask.height, 0, GLES30.GL_RED, GLES30.GL_UNSIGNED_BYTE, pixels)
        GLES30.glPixelStorei(GLES30.GL_UNPACK_ROW_LENGTH, 0)
        GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 4)
        GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
        textureParameters(GLES30.GL_TEXTURE_2D, GLES30.GL_LINEAR_MIPMAP_LINEAR, GLES30.GL_CLAMP_TO_EDGE)
    }

    companion object {
        /** Brightness that comes out of the tone curve as paper white, or ink, whatever the hour. */
        private const val LIGHT = 2.6f
        private const val DARK = 0.010f
        const val IN_SECONDS = LETTERS_GLOW_MS / 1000f
        private const val OUT_SECONDS = 0.05f
        private const val CHANGE_SECONDS = 0.24f
    }
}
