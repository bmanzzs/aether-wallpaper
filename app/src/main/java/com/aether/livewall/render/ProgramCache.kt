package com.aether.livewall.render

import android.opengl.GLES30
import android.util.Log
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.concurrent.Executors
import java.util.zip.CRC32

/**
 * Compiles shaders, and keeps the result on disk so that a scene appears at once the next time. [dir] should
 * be the app's code cache, which Android empties whenever the app or the system is updated.
 */
internal class ProgramCache(private val dir: File?) {

    private var driver: String? = null

    /** Returns 0 if the shaders do not compile on this phone. */
    fun program(vert: String, frag: String, tag: String): Int {
        val file = fileFor(vert, frag)
        if (file != null) {
            val cached = load(file)
            if (cached != 0) return cached
        }
        val program = link(vert, frag, tag, keepBinary = file != null)
        if (program != 0 && file != null) save(program, file)
        return program
    }

    private fun fileFor(vert: String, frag: String): File? {
        if (dir == null) return null
        val gpu = driver ?: run {
            val formats = IntArray(1)
            GLES30.glGetIntegerv(GLES30.GL_NUM_PROGRAM_BINARY_FORMATS, formats, 0)
            val name = if (formats[0] == 0) "" else
                GLES30.glGetString(GLES30.GL_RENDERER).orEmpty() + GLES30.glGetString(GLES30.GL_VERSION).orEmpty()
            name.also { driver = it }
        }
        if (gpu.isEmpty()) return null
        val digest = MessageDigest.getInstance("SHA-256")
        for (part in arrayOf(gpu, vert, frag)) digest.update(part.toByteArray())
        return File(dir, digest.digest().take(12).joinToString("") { "%02x".format(it) })
    }

    private fun load(file: File): Int {
        val bytes = runCatching { if (file.isFile) file.readBytes() else null }.getOrNull() ?: return 0
        val buffer = ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder()).put(bytes)
        buffer.flip()
        if (bytes.size > HEADER) {
            val sum = buffer.getInt()
            val format = buffer.getInt()
            if (sum == checksum(bytes)) {
                val program = GLES30.glCreateProgram()
                GLES30.glProgramBinary(program, format, buffer, bytes.size - HEADER)
                if (linked(program)) return program
                GLES30.glDeleteProgram(program)
                GLES30.glGetError()
            }
        }
        file.delete()
        return 0
    }

    private fun save(program: Int, file: File) {
        val size = IntArray(1)
        GLES30.glGetProgramiv(program, GLES30.GL_PROGRAM_BINARY_LENGTH, size, 0)
        if (size[0] <= 0) return
        val binary = ByteBuffer.allocateDirect(size[0]).order(ByteOrder.nativeOrder())
        val format = IntArray(1)
        GLES30.glGetProgramBinary(program, size[0], size, 0, format, 0, binary)
        if (GLES30.glGetError() != GLES30.GL_NO_ERROR || size[0] <= 0) return
        disk.execute {
            runCatching {
                val bytes = ByteArray(HEADER + size[0])
                binary.position(0)
                binary.get(bytes, HEADER, size[0])
                val header = ByteBuffer.wrap(bytes).order(ByteOrder.nativeOrder())
                header.putInt(4, format[0])
                header.putInt(0, checksum(bytes))
                file.parentFile?.mkdirs()
                val part = File.createTempFile("program", ".part", file.parentFile)
                part.writeBytes(bytes)
                if (!part.renameTo(file)) part.delete()
            }.onFailure { Log.w(TAG, "Could not keep a compiled shader", it) }
        }
    }

    // Covers everything after the checksum itself.
    private fun checksum(bytes: ByteArray): Int =
        CRC32().apply { update(bytes, 4, bytes.size - 4) }.value.toInt()

    private fun link(vert: String, frag: String, tag: String, keepBinary: Boolean): Int {
        val vs = compile(GLES30.GL_VERTEX_SHADER, vert, "$tag.vert")
        if (vs == 0) return 0
        val fs = compile(GLES30.GL_FRAGMENT_SHADER, frag, "$tag.frag")
        if (fs == 0) {
            GLES30.glDeleteShader(vs)
            return 0
        }
        val program = GLES30.glCreateProgram()
        GLES30.glAttachShader(program, vs)
        GLES30.glAttachShader(program, fs)
        if (keepBinary) {
            GLES30.glProgramParameteri(program, GLES30.GL_PROGRAM_BINARY_RETRIEVABLE_HINT, GLES30.GL_TRUE)
        }
        GLES30.glLinkProgram(program)
        GLES30.glDeleteShader(vs)
        GLES30.glDeleteShader(fs)
        if (linked(program)) return program
        Log.e(TAG, "GL link failed ($tag): ${GLES30.glGetProgramInfoLog(program)}")
        GLES30.glDeleteProgram(program)
        return 0
    }

    private fun linked(program: Int): Boolean {
        val status = IntArray(1)
        GLES30.glGetProgramiv(program, GLES30.GL_LINK_STATUS, status, 0)
        return status[0] != 0
    }

    private fun compile(type: Int, source: String, name: String): Int {
        val shader = GLES30.glCreateShader(type)
        GLES30.glShaderSource(shader, source)
        GLES30.glCompileShader(shader)
        val status = IntArray(1)
        GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, status, 0)
        if (status[0] != 0) return shader
        Log.e(TAG, "GL compile failed ($name): ${GLES30.glGetShaderInfoLog(shader)}")
        GLES30.glDeleteShader(shader)
        return 0
    }

    private companion object {
        const val TAG = "ProgramCache"
        const val HEADER = 8 // checksum and binary format
        val disk = Executors.newSingleThreadExecutor { job ->
            Thread(job, "AetherShaderCache").apply {
                isDaemon = true
                priority = Thread.MIN_PRIORITY
            }
        }
    }
}
