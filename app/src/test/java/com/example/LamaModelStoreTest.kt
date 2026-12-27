package com.example

import com.example.engine.retouch.LamaModelStore
import java.io.File
import java.io.IOException
import java.net.ServerSocket
import java.security.MessageDigest
import kotlin.concurrent.thread
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LamaModelStoreTest {
    private val body = ByteArray(200_000) { (it * 31).toByte() }
    private val hash = MessageDigest.getInstance("SHA-256").digest(body)
        .joinToString("") { "%02x".format(it) }

    /** Serves one request, honoring `Range`, and records the requested offset. */
    private fun serve(offsets: MutableList<Int>): String {
        val server = ServerSocket(0)
        thread {
            server.use {
                it.accept().use { socket ->
                    val reader = socket.getInputStream().bufferedReader()
                    var offset = 0
                    while (true) {
                        val line = reader.readLine()
                        if (line.isNullOrEmpty()) break
                        if (line.startsWith("Range:", ignoreCase = true)) {
                            offset = line.substringAfter("bytes=").substringBefore('-').toInt()
                        }
                    }
                    offsets += offset
                    val status = if (offset > 0) "206 Partial Content" else "200 OK"
                    val out = socket.getOutputStream()
                    out.write(
                        ("HTTP/1.1 $status\r\nContent-Length: ${body.size - offset}\r\n" +
                            "Connection: close\r\n\r\n").toByteArray()
                    )
                    out.write(body, offset, body.size - offset)
                    out.flush()
                }
            }
        }
        return "http://127.0.0.1:${server.localPort}/model"
    }

    private fun tempTarget() = File.createTempFile("lama", ".onnx").apply {
        delete()
        deleteOnExit()
    }

    @Test
    fun downloadsAndResumesAPartialFile() {
        val target = tempTarget()
        File(target.path + ".part").writeBytes(body.copyOf(50_000))
        val offsets = mutableListOf<Int>()
        var percent = 0
        LamaModelStore.downloadVerified(serve(offsets), target, hash) { percent = it }
        assertEquals(listOf(50_000), offsets)
        assertEquals(100, percent)
        assertArrayEquals(body, target.readBytes())
    }

    @Test
    fun rejectsAFileWithTheWrongHash() {
        val target = tempTarget()
        val failed = try {
            LamaModelStore.downloadVerified(serve(mutableListOf()), target, "0".repeat(64)) {}
            false
        } catch (_: IOException) {
            true
        }
        assertTrue(failed)
        assertFalse(target.exists())
        assertFalse(File(target.path + ".part").exists())
    }
}
