package com.sevenstudio.klok.ui.ringing.weather

import android.graphics.Bitmap

/**
 * What frosted glass shows: the scene, far out of focus. A picture of some fifty by a hundred and
 * fifty pixels holds everything that is left of it, so glass costs no more than any other picture.
 */
internal object Backdrop {
    private const val RADIUS = 2
    private const val PASSES = 3

    /** @param rgba rows from the bottom up, as OpenGL reads them. */
    fun soften(rgba: ByteArray, width: Int, height: Int): Bitmap {
        val from = IntArray(width * height * 3)
        for (y in 0 until height) for (x in 0 until width) for (c in 0..2) {
            from[((height - 1 - y) * width + x) * 3 + c] = rgba[(y * width + x) * 4 + c].toInt() and 0xFF
        }
        val to = IntArray(from.size)
        repeat(PASSES) {
            box(from, to, width, height, step = 1, stride = width, lines = height, length = width)
            box(to, from, width, height, step = width, stride = 1, lines = width, length = height)
        }
        val pixels = IntArray(width * height) { i -> (0xFF shl 24) or (from[i * 3] shl 16) or (from[i * 3 + 1] shl 8) or from[i * 3 + 2] }
        return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
    }

    /** Averages every pixel with its neighbours along one direction. */
    private fun box(from: IntArray, to: IntArray, width: Int, height: Int, step: Int, stride: Int, lines: Int, length: Int) {
        check(from.size == width * height * 3)
        val size = RADIUS * 2 + 1
        for (line in 0 until lines) for (c in 0..2) {
            fun at(i: Int) = (line * stride + i.coerceIn(0, length - 1) * step) * 3 + c
            var sum = 0
            for (i in -RADIUS..RADIUS) sum += from[at(i)]
            for (i in 0 until length) {
                to[at(i)] = sum / size
                sum += from[at(i + RADIUS + 1)] - from[at(i - RADIUS)]
            }
        }
    }
}
