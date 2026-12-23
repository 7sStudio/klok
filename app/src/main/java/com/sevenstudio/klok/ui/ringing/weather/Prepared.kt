package com.sevenstudio.klok.ui.ringing.weather

import android.content.Context
import android.opengl.GLES30
import android.util.Log
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.util.concurrent.Executors

/**
 * What the renderer would work out again at every start, always with the same result: compiled shaders,
 * cloud noise, the landscape. Made once per phone, then only read. Widgets are drawn with the same
 * things, so after an update most of it is here before the app is opened.
 *
 * Every name contains what the content depends on, so there is nothing to invalidate; and everything
 * works without it, only later.
 */
internal class Prepared private constructor(private val folder: File) {
    /** Call with a current context, whose driver is part of every name. */
    fun name(kind: String, vararg from: Any): String {
        val driver = GLES30.glGetString(GLES30.GL_RENDERER) + GLES30.glGetString(GLES30.GL_VERSION)
        val key = from.joinToString("|") + driver
        return "$kind-%08x%08x".format(key.hashCode(), key.reversed().hashCode())
    }

    /** The content of [name] if it is there and has [size] bytes, or any size for null. */
    fun read(name: String, size: Int? = null): ByteBuffer? = runCatching {
        val file = File(folder, name)
        val now = System.currentTimeMillis()
        if (now - file.lastModified() > DAY) file.setLastModified(now)
        if (!file.exists() || (size != null && file.length() != size.toLong())) return null
        RandomAccessFile(file, "r").use { it.channel.map(FileChannel.MapMode.READ_ONLY, 0, it.length()) }.order(ByteOrder.nativeOrder())
    }.getOrNull()

    /** [content] is only asked for on the writing thread. */
    fun write(name: String, content: () -> ByteBuffer) {
        writer.execute {
            try {
                folder.mkdirs()
                val part = File(folder, "$name.part")
                RandomAccessFile(part, "rw").use {
                    it.setLength(0)
                    it.channel.write(content())
                }
                // Complete or not there at all.
                part.renameTo(File(folder, name))
            } catch (e: Exception) {
                Log.w("KlokWeather", "$name not kept", e)
            }
        }
    }

    /** Forgets what has not been used for a month, such as what earlier versions of the app have left. */
    fun tidy() = writer.execute {
        val now = System.currentTimeMillis()
        folder.listFiles()?.filter { now - it.lastModified() > 30 * DAY }?.forEach { it.delete() }
    }

    companion object {
        private const val DAY = 86_400_000L
        private val writer = Executors.newSingleThreadExecutor { Thread(it, "KlokPrepared").apply { priority = Thread.MIN_PRIORITY } }

        /** In storage that is open before the first unlock, as the ringing screen may need it then. */
        fun of(context: Context) = Prepared(File(context.createDeviceProtectedStorageContext().noBackupFilesDir, "landscape"))
    }
}
