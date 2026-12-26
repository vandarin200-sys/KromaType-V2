package com.example.engine.export

import android.graphics.Bitmap
import android.graphics.Color
import java.io.OutputStream
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pure-Kotlin GIF89a encoder with zero external dependencies.
 * Supports single-frame static GIF export and multi-frame animated Timelapse GIF export.
 */
object GifEncoder {

    private const val COLOR_DEPTH = 8
    private const val PALETTE_SIZE = 256 // 6x6x6 = 216 RGB web colors + 40 neutral grays

    /** Builds a fast deterministic 256-color RGB palette (216 web-cube + 40 grayscale). */
    fun buildPalette(): ByteArray {
        val pal = ByteArray(PALETTE_SIZE * 3)
        var idx = 0
        val levels = intArrayOf(0, 51, 102, 153, 204, 255)
        for (r in levels) {
            for (g in levels) {
                for (b in levels) {
                    pal[idx++] = r.toByte()
                    pal[idx++] = g.toByte()
                    pal[idx++] = b.toByte()
                }
            }
        }
        // Remaining 40 entries: crisp grayscale ramp
        for (i in 0 until 40) {
            val v = (i * 255f / 39f).roundToInt().coerceIn(0, 255).toByte()
            pal[idx++] = v
            pal[idx++] = v
            pal[idx++] = v
        }
        return pal
    }

    /** Maps an ARGB pixel to the nearest index in [buildPalette]. */
    fun quantizeArgb(argb: Int): Int {
        val r = (argb ushr 16) and 0xFF
        val g = (argb ushr 8) and 0xFF
        val b = argb and 0xFF
        // Prefer grayscale ramp for near-neutral pixels for silky shading
        val maxC = maxOf(r, g, b)
        val minC = minOf(r, g, b)
        if (maxC - minC <= 10) {
            val grayIdx = ((r + g + b) / 3f * 39f / 255f).roundToInt().coerceIn(0, 39)
            return 216 + grayIdx
        }
        val rq = (r * 5f / 255f).roundToInt().coerceIn(0, 5)
        val gq = (g * 5f / 255f).roundToInt().coerceIn(0, 5)
        val bq = (b * 5f / 255f).roundToInt().coerceIn(0, 5)
        return rq * 36 + gq * 6 + bq
    }

    /**
     * Pure-Kotlin GIF89a writer for indexed pixel frames (100% JVM unit-testable).
     * [delayCs] is frame delay in centiseconds (e.g., 20 = 200ms = 5 fps).
     */
    fun encodeIndexedFrames(
        width: Int,
        height: Int,
        frames: List<ByteArray>,
        delayCs: Int,
        loop: Boolean,
        out: OutputStream
    ): Boolean {
        if (width <= 0 || height <= 0 || frames.isEmpty()) return false
        val w = width.coerceAtMost(0xFFFF)
        val h = height.coerceAtMost(0xFFFF)
        val palette = buildPalette()

        // Header
        out.write("GIF89a".toByteArray(Charsets.US_ASCII))
        // Logical Screen Descriptor
        writeShortLE(out, w)
        writeShortLE(out, h)
        out.write(0xF7) // Global Color Table Flag=1, ColorRes=7, Sort=0, GCT Size=7 (256 colors)
        out.write(0)    // Background color index
        out.write(0)    // Pixel aspect ratio
        // Global Color Table
        out.write(palette)

        // Netscape Application Extension for infinite looping animated GIF
        if (loop && frames.size > 1) {
            out.write(0x21)
            out.write(0xFF)
            out.write(11)
            out.write("NETSCAPE2.0".toByteArray(Charsets.US_ASCII))
            out.write(3)
            out.write(1)
            writeShortLE(out, 0) // 0 = loop forever
            out.write(0)
        }

        val clampedDelay = delayCs.coerceIn(2, 600)
        for (indices in frames) {
            // Graphic Control Extension
            out.write(0x21)
            out.write(0xF9)
            out.write(4)
            out.write(0x04) // disposal=restore to previous/do not dispose (1)
            writeShortLE(out, clampedDelay)
            out.write(0)    // transparent color index (unused)
            out.write(0)

            // Image Descriptor
            out.write(0x2C)
            writeShortLE(out, 0)
            writeShortLE(out, 0)
            writeShortLE(out, w)
            writeShortLE(out, h)
            out.write(0) // No local color table

            // LZW Image Data
            writeLzwStream(indices, COLOR_DEPTH, out)
        }

        // Trailer
        out.write(0x3B)
        out.flush()
        return true
    }

    fun writeBitmapGif(bitmap: Bitmap, out: OutputStream, maxDim: Int = 960): Boolean {
        return writeAnimatedGif(listOf(bitmap), delayCs = 10, out = out, maxDim = maxDim, loop = false)
    }

    fun writeAnimatedGif(
        bitmaps: List<Bitmap>,
        delayCs: Int,
        out: OutputStream,
        maxDim: Int = 480,
        loop: Boolean = true
    ): Boolean {
        val valid = bitmaps.filter { !it.isRecycled && it.width > 0 && it.height > 0 }
        if (valid.isEmpty()) return false
        val first = valid.first()
        val scale = min(1f, maxDim.toFloat() / maxOf(first.width, first.height).coerceAtLeast(1))
        val targetW = (first.width * scale).roundToInt().coerceAtLeast(1)
        val targetH = (first.height * scale).roundToInt().coerceAtLeast(1)
        val argbBuf = IntArray(targetW * targetH)

        val indexedFrames = valid.map { bmp ->
            val scaled = if (bmp.width == targetW && bmp.height == targetH) bmp
            else Bitmap.createScaledBitmap(bmp, targetW, targetH, true)
            scaled.getPixels(argbBuf, 0, targetW, 0, 0, targetW, targetH)
            val indices = ByteArray(targetW * targetH)
            for (i in argbBuf.indices) {
                val p = argbBuf[i]
                val a = Color.alpha(p)
                val opaque = if (a < 128) Color.WHITE else p
                indices[i] = quantizeArgb(opaque).toByte()
            }
            if (scaled !== bmp) scaled.recycle()
            indices
        }
        return encodeIndexedFrames(targetW, targetH, indexedFrames, delayCs, loop, out)
    }

    private fun writeShortLE(out: OutputStream, value: Int) {
        out.write(value and 0xFF)
        out.write((value ushr 8) and 0xFF)
    }

    /**
     * Compact, fast GIF LZW compressor (uses periodic Clear codes so no hash bloat on large frames).
     */
    private fun writeLzwStream(pixels: ByteArray, minCodeSize: Int, out: OutputStream) {
        out.write(minCodeSize)
        if (pixels.isEmpty()) {
            out.write(0)
            return
        }
        val clearCode = 1 shl minCodeSize
        val eoiCode = clearCode + 1
        var codeSize = minCodeSize + 1
        var nextCode = eoiCode + 1
        val maxTableSize = 4096

        val subBlock = ByteArray(255)
        var subLen = 0
        var bitBuf = 0
        var bitCount = 0

        fun flushSubBlock() {
            if (subLen > 0) {
                out.write(subLen)
                out.write(subBlock, 0, subLen)
                subLen = 0
            }
        }

        fun emitCode(code: Int) {
            bitBuf = bitBuf or (code shl bitCount)
            bitCount += codeSize
            while (bitCount >= 8) {
                subBlock[subLen++] = (bitBuf and 0xFF).toByte()
                if (subLen == 255) flushSubBlock()
                bitBuf = bitBuf ushr 8
                bitCount -= 8
            }
        }

        // Open-addressed dictionary: key = (prefix shl 8) or suffix
        val tableKeys = IntArray(8192) { -1 }
        val tableVals = IntArray(8192)

        fun clearTable() {
            tableKeys.fill(-1)
            nextCode = eoiCode + 1
            codeSize = minCodeSize + 1
        }

        fun findSlot(key: Int): Int {
            var h = ((key * 2654435761L.toInt()) ushr 19) and 8191
            while (tableKeys[h] != -1 && tableKeys[h] != key) {
                h = (h + 1) and 8191
            }
            return h
        }

        emitCode(clearCode)
        var prefix = pixels[0].toInt() and 0xFF

        for (i in 1 until pixels.size) {
            val k = pixels[i].toInt() and 0xFF
            val key = (prefix shl 8) or k
            val slot = findSlot(key)
            if (tableKeys[slot] == key) {
                prefix = tableVals[slot]
            } else {
                emitCode(prefix)
                if (nextCode < maxTableSize) {
                    tableKeys[slot] = key
                    tableVals[slot] = nextCode++
                    if (nextCode > (1 shl codeSize) && codeSize < 12) {
                        codeSize++
                    }
                } else {
                    emitCode(clearCode)
                    clearTable()
                }
                prefix = k
            }
        }

        emitCode(prefix)
        emitCode(eoiCode)

        if (bitCount > 0) {
            subBlock[subLen++] = (bitBuf and 0xFF).toByte()
        }
        flushSubBlock()
        out.write(0) // Block terminator
    }
}
