package com.example.engine.parser

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.Charset

/**
 * Bounds-safe big-endian binary reader tailored for Adobe Photoshop formats
 * (PSD/PSB, ATN, ASL, ABR, GRD, PAT).
 */
class BinaryReader(private val bytes: ByteArray) {
    private val buffer: ByteBuffer = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)

    val size: Int get() = bytes.size
    var position: Int
        get() = buffer.position()
        set(value) {
            buffer.position(value.coerceIn(0, bytes.size))
        }

    fun remaining(): Int = buffer.remaining()

    fun hasRemaining(count: Int): Boolean = buffer.remaining() >= count

    fun skip(count: Int) {
        if (count > 0) {
            position = (position + count).coerceIn(0, bytes.size)
        }
    }

    fun readUByte(): Int {
        if (!hasRemaining(1)) return 0
        return buffer.get().toInt() and 0xFF
    }

    fun readByte(): Byte = if (hasRemaining(1)) buffer.get() else 0

    fun readUShort(): Int {
        if (!hasRemaining(2)) return 0
        return buffer.short.toInt() and 0xFFFF
    }

    fun readShort(): Int {
        if (!hasRemaining(2)) return 0
        return buffer.short.toInt()
    }

    fun readInt(): Int {
        if (!hasRemaining(4)) return 0
        return buffer.int
    }

    fun readUInt(): Long = readInt().toLong() and 0xFFFFFFFFL

    fun readLong(): Long {
        if (!hasRemaining(8)) return 0L
        return buffer.long
    }

    fun readDouble(): Double {
        if (!hasRemaining(8)) return 0.0
        return buffer.double
    }

    fun readBytes(count: Int): ByteArray {
        val safe = count.coerceIn(0, remaining())
        val out = ByteArray(safe)
        buffer.get(out, 0, safe)
        return out
    }

    fun readFourCC(): String {
        val b = readBytes(4)
        return String(b, Charsets.ISO_8859_1)
    }

    /** PSD Pascal string padded to [padding] byte multiple (typically 2 or 4). */
    fun readPascalString(padding: Int = 2): String {
        val len = readUByte()
        val strBytes = readBytes(len)
        val total = 1 + len
        val rem = if (padding > 1) total % padding else 0
        if (rem != 0) skip(padding - rem)
        return String(strBytes, Charset.forName("ISO-8859-1")).trim()
    }

    /** Adobe UnicodeString: 4-byte char count followed by UTF-16BE code units. */
    fun readUnicodeString(): String {
        val count = readInt().coerceIn(0, 4096)
        if (count == 0 || !hasRemaining(count * 2)) return ""
        val raw = readBytes(count * 2)
        return String(raw, Charsets.UTF_16BE).trimEnd('\u0000')
    }

    /** Adobe Descriptor key/classID: 4-byte length; if 0, reads 4-byte FourCC. */
    fun readIdString(): String {
        val len = readInt()
        return if (len == 0) {
            readFourCC()
        } else {
            val safe = len.coerceIn(0, 256)
            String(readBytes(safe), Charsets.ISO_8859_1)
        }
    }

    /** Produces a compact hex header dump for Inspector forensic preview. */
    fun hexHeaderDump(maxBytes: Int = 48): String {
        val count = bytes.size.coerceAtMost(maxBytes)
        return buildString {
            for (i in 0 until count) {
                append(String.format("%02X ", bytes[i].toInt() and 0xFF))
                if ((i + 1) % 8 == 0 && i + 1 < count) append('\n')
            }
        }.trim()
    }

    /** Decodes PackBits RLE (Adobe PSD compression = 1) into [destLength] bytes. */
    fun decodePackBits(src: ByteArray, destLength: Int): ByteArray {
        com.example.engine.core.NativeRustCore.decodePackBits(src, destLength)?.let { return it }
        val out = ByteArray(destLength)
        var si = 0
        var di = 0
        while (si < src.size && di < destLength) {
            val header = src[si++].toInt()
            if (header in 0..127) {
                val count = header + 1
                var k = 0
                while (k < count && si < src.size && di < destLength) {
                    out[di++] = src[si++]
                    k++
                }
            } else if (header in -127..-1) {
                val count = 1 - header
                if (si >= src.size) break
                val value = src[si++]
                var k = 0
                while (k < count && di < destLength) {
                    out[di++] = value
                    k++
                }
            }
            // -128 is no-op
        }
        return out
    }
}

/**
 * Subset of Adobe ActionDescriptor (v16) AST used by .atn, .asl, .grd, and PSD lfx2/TySh/SoLd.
 */
data class DescriptorRefItem(
    val form: String,
    val name: String = "",
    val classId: String = "",
    val value: String = ""
)

sealed interface DescriptorValue {
    data class DoubleVal(val value: Double, val unit: String? = null) : DescriptorValue
    data class LongVal(val value: Long) : DescriptorValue
    data class BoolVal(val value: Boolean) : DescriptorValue
    data class TextVal(val value: String) : DescriptorValue
    data class EnumVal(val typeId: String, val valueId: String) : DescriptorValue
    data class ObjVal(val name: String, val classId: String, val entries: Map<String, DescriptorValue>) : DescriptorValue
    data class ListVal(val items: List<DescriptorValue>) : DescriptorValue
    data class RefVal(val items: List<DescriptorRefItem>) : DescriptorValue
    data class RawVal(val tag: String, val size: Int) : DescriptorValue
}

object AdobeDescriptorParser {
    fun readDescriptor(reader: BinaryReader, maxDepth: Int = 12): DescriptorValue.ObjVal? {
        if (maxDepth <= 0 || !reader.hasRemaining(8)) return null
        val name = reader.readUnicodeString()
        val classId = reader.readIdString()
        val itemCount = reader.readInt().coerceIn(0, 512)
        val map = LinkedHashMap<String, DescriptorValue>(itemCount)
        for (i in 0 until itemCount) {
            if (!reader.hasRemaining(8)) break
            val key = reader.readIdString()
            val typeTag = reader.readFourCC()
            val value = readValue(reader, typeTag, maxDepth - 1) ?: break
            map[key] = value
        }
        return DescriptorValue.ObjVal(name, classId, map)
    }

    private fun readValue(reader: BinaryReader, typeTag: String, depth: Int): DescriptorValue? {
        return when (typeTag) {
            "doub" -> DescriptorValue.DoubleVal(reader.readDouble())
            "UntF" -> {
                val unit = reader.readFourCC()
                val v = reader.readDouble()
                DescriptorValue.DoubleVal(v, unit)
            }
            "long", "comp" -> DescriptorValue.LongVal(
                if (typeTag == "comp") reader.readLong() else reader.readInt().toLong()
            )
            "bool" -> DescriptorValue.BoolVal(reader.readUByte() != 0)
            "TEXT" -> DescriptorValue.TextVal(reader.readUnicodeString())
            "enum" -> DescriptorValue.EnumVal(reader.readIdString(), reader.readIdString())
            "Objc", "GlbO" -> readDescriptor(reader, depth)
            "VlLs" -> {
                val count = reader.readInt().coerceIn(0, 512)
                val items = ArrayList<DescriptorValue>(count)
                for (i in 0 until count) {
                    if (!reader.hasRemaining(4)) break
                    val t = reader.readFourCC()
                    val v = readValue(reader, t, depth - 1) ?: break
                    items.add(v)
                }
                DescriptorValue.ListVal(items)
            }
            "tdta" -> {
                val len = reader.readInt().coerceIn(0, reader.remaining())
                reader.skip(len)
                DescriptorValue.RawVal("tdta", len)
            }
            "obj " -> {
                val count = reader.readInt().coerceIn(0, 32)
                val refs = ArrayList<DescriptorRefItem>(count)
                for (i in 0 until count) {
                    if (!reader.hasRemaining(4)) break
                    val form = reader.readFourCC()
                    when (form) {
                        "prop" -> {
                            val n = reader.readUnicodeString()
                            val cls = reader.readIdString()
                            val key = reader.readIdString()
                            refs.add(DescriptorRefItem(form, n, cls, key))
                        }
                        "Clss" -> {
                            val n = reader.readUnicodeString()
                            val cls = reader.readIdString()
                            refs.add(DescriptorRefItem(form, n, cls))
                        }
                        "Enmr" -> {
                            val n = reader.readUnicodeString()
                            val cls = reader.readIdString()
                            val typeId = reader.readIdString()
                            val valId = reader.readIdString()
                            refs.add(DescriptorRefItem(form, n, cls, "$typeId:$valId"))
                        }
                        "rele" -> {
                            val n = reader.readUnicodeString()
                            val cls = reader.readIdString()
                            val off = reader.readInt()
                            refs.add(DescriptorRefItem(form, n, cls, off.toString()))
                        }
                        "Idnt", "indx" -> {
                            // Adobe spec: Unicode name + ClassID + 4-byte int identifier/index
                            val n = reader.readUnicodeString()
                            val cls = reader.readIdString()
                            val id = reader.readInt()
                            refs.add(DescriptorRefItem(form, n, cls, id.toString()))
                        }
                        "name" -> {
                            val n = reader.readUnicodeString()
                            val cls = reader.readIdString()
                            val target = reader.readUnicodeString()
                            refs.add(DescriptorRefItem(form, n, cls, target))
                        }
                        else -> return DescriptorValue.RawVal("obj:$form", 0)
                    }
                }
                DescriptorValue.RefVal(refs)
            }
            "alis" -> {
                val len = reader.readInt().coerceIn(0, reader.remaining())
                reader.skip(len)
                DescriptorValue.RawVal("alis", len)
            }
            "type", "GlbC", "Clss" -> {
                reader.readUnicodeString()
                DescriptorValue.TextVal(reader.readIdString())
            }
            "Unts" -> DescriptorValue.EnumVal("Unts", reader.readFourCC())
            "Pth " -> {
                val len = reader.readInt().coerceIn(0, reader.remaining())
                reader.skip(len)
                DescriptorValue.RawVal("Pth ", len)
            }
            "ObAr" -> {
                val arrCount = reader.readInt().coerceIn(0, 512)
                reader.readUnicodeString()
                val cls = reader.readIdString()
                val ic = reader.readInt().coerceIn(0, 64)
                for (i in 0 until ic) {
                    if (!reader.hasRemaining(8)) break
                    reader.readIdString()
                    val vt = reader.readFourCC()
                    if (vt == "UnFl") {
                        reader.readFourCC()
                        val vc = reader.readInt().coerceIn(0, 4096)
                        reader.skip((vc * 8).coerceAtMost(reader.remaining()))
                    } else {
                        break
                    }
                }
                DescriptorValue.RawVal("ObAr:$cls", arrCount)
            }
            else -> DescriptorValue.RawVal(typeTag, 0)
        }
    }
}
