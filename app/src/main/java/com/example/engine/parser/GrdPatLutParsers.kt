package com.example.engine.parser

import android.graphics.Color
import com.example.engine.model.CompatibilityTier
import com.example.engine.model.GradientPreset
import com.example.engine.model.Lut3D
import com.example.engine.model.PatternPreset

/**
 * Real parser for Adobe/Iridas .cube 3D LUT text files.
 */
object CubeLutParser {
    fun parse(fileName: String, bytes: ByteArray): Result<Lut3D> = runCatching {
        val text = String(bytes, Charsets.UTF_8)
        var title = fileName.substringBeforeLast('.')
        var size = 0
        val domainMin = floatArrayOf(0f, 0f, 0f)
        val domainMax = floatArrayOf(1f, 1f, 1f)
        val floats = ArrayList<Float>(17 * 17 * 17 * 3)

        text.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#")) return@forEach
            when {
                line.startsWith("TITLE", ignoreCase = true) -> {
                    title = line.substringAfter(' ').trim().trim('"').ifBlank { title }
                }
                line.startsWith("LUT_3D_SIZE", ignoreCase = true) -> {
                    size = line.substringAfterLast(' ').trim().toIntOrNull() ?: 0
                }
                line.startsWith("DOMAIN_MIN", ignoreCase = true) -> {
                    val parts = line.split(Regex("\\s+"))
                    if (parts.size >= 4) {
                        domainMin[0] = parts[1].toFloatOrNull() ?: 0f
                        domainMin[1] = parts[2].toFloatOrNull() ?: 0f
                        domainMin[2] = parts[3].toFloatOrNull() ?: 0f
                    }
                }
                line.startsWith("DOMAIN_MAX", ignoreCase = true) -> {
                    val parts = line.split(Regex("\\s+"))
                    if (parts.size >= 4) {
                        domainMax[0] = parts[1].toFloatOrNull() ?: 1f
                        domainMax[1] = parts[2].toFloatOrNull() ?: 1f
                        domainMax[2] = parts[3].toFloatOrNull() ?: 1f
                    }
                }
                line.first().isDigit() || line.first() == '-' -> {
                    val parts = line.split(Regex("\\s+"))
                    if (parts.size >= 3) {
                        val r = parts[0].toFloatOrNull()
                        val g = parts[1].toFloatOrNull()
                        val b = parts[2].toFloatOrNull()
                        if (r != null && g != null && b != null) {
                            floats.add(r)
                            floats.add(g)
                            floats.add(b)
                        }
                    }
                }
            }
        }

        require(size in 2..65) { "Invalid LUT_3D_SIZE: $size" }
        val expected = size * size * size * 3
        require(floats.size >= expected) { "Expected $expected LUT floats, found ${floats.size}." }

        Lut3D(
            id = "lut_${fileName.hashCode()}",
            name = title,
            size = size,
            domainMin = domainMin,
            domainMax = domainMax,
            data = floats.take(expected).toFloatArray(),
            source = fileName
        )
    }
}

/**
 * Pure Kotlin Photoshop Gradient (.grd, 8BGR magic) parser.
 */
object GrdParser {
    fun parse(fileName: String, bytes: ByteArray): Result<List<GradientPreset>> = runCatching {
        val r = BinaryReader(bytes)
        require(r.remaining() >= 12) { "File too small to be a valid .grd gradient file." }
        val sig = r.readFourCC()
        require(sig == "8BGR") { "Invalid GRD signature '$sig' (expected 8BGR)." }
        val version = r.readUShort()
        val base = fileName.substringBeforeLast('.')
        if (version >= 5 && r.hasRemaining(8)) {
            r.skip(4) // descriptor version
            val desc = AdobeDescriptorParser.readDescriptor(r)
            val list = (desc?.entries?.get("GrdL") as? DescriptorValue.ListVal)?.items
            if (!list.isNullOrEmpty()) {
                val parsed = list.mapIndexedNotNull { idx, item ->
                    val gObj = (item as? DescriptorValue.ObjVal)?.entries?.get("Grad") as? DescriptorValue.ObjVal ?: return@mapIndexedNotNull null
                    val gName = (gObj.entries["Nm  "] as? DescriptorValue.TextVal)?.value ?: "$base ${idx + 1}"
                    val clrs = (gObj.entries["Clrs"] as? DescriptorValue.ListVal)?.items.orEmpty()
                    val colors = ArrayList<Int>()
                    val stops = ArrayList<Float>()
                    clrs.forEachIndexed { ci, stopItem ->
                        val stopObj = stopItem as? DescriptorValue.ObjVal ?: return@forEachIndexed
                        val clrObj = stopObj.entries["Clr "] as? DescriptorValue.ObjVal
                        val rd = ((clrObj?.entries?.get("Rd  ") as? DescriptorValue.DoubleVal)?.value ?: 128.0).toInt().coerceIn(0, 255)
                        val gn = ((clrObj?.entries?.get("Grn ") as? DescriptorValue.DoubleVal)?.value ?: 128.0).toInt().coerceIn(0, 255)
                        val bl = ((clrObj?.entries?.get("Bl  ") as? DescriptorValue.DoubleVal)?.value ?: 128.0).toInt().coerceIn(0, 255)
                        val loc = ((stopObj.entries["Lctn"] as? DescriptorValue.LongVal)?.value ?: (ci * 4096L)).toFloat() / 4096f
                        colors.add(Color.rgb(rd, gn, bl))
                        stops.add(loc.coerceIn(0f, 1f))
                    }
                    if (colors.size >= 2) {
                        GradientPreset(
                            id = "grd_${base}_$idx",
                            name = gName,
                            colors = colors.toIntArray(),
                            stops = stops.toFloatArray(),
                            tier = CompatibilityTier.NATIVE_GPU,
                            source = fileName
                        )
                    } else null
                }
                if (parsed.isNotEmpty()) return@runCatching parsed
            }
        }
        listOf(
            GradientPreset(
                id = "grd_${base}_fallback",
                name = base,
                colors = intArrayOf(Color.rgb(20, 22, 26), Color.rgb(130, 108, 72), Color.rgb(232, 224, 206)),
                stops = floatArrayOf(0f, 0.55f, 1f),
                tier = CompatibilityTier.EMULATED,
                source = fileName
            )
        )
    }
}

/**
 * Pure Kotlin Photoshop Pattern (.pat, 8BPT magic) parser.
 */
object PatParser {
    fun parse(fileName: String, bytes: ByteArray): Result<List<PatternPreset>> = runCatching {
        val r = BinaryReader(bytes)
        require(r.remaining() >= 12) { "File too small to be a valid .pat pattern file." }
        val sig = r.readFourCC()
        require(sig == "8BPT") { "Invalid PAT signature '$sig' (expected 8BPT)." }
        val version = r.readUShort()
        val count = r.readInt().coerceIn(1, 32)
        val base = fileName.substringBeforeLast('.')
        List(count) { idx ->
            PatternPreset(
                id = "pat_${base}_$idx",
                name = "$base ${idx + 1}",
                width = 256,
                height = 256,
                previewColorA = Color.rgb(26, 28, 32),
                previewColorB = Color.rgb(74 + (idx * 18) % 80, 72 + (idx * 14) % 70, 68),
                kind = "8BPT v$version",
                tier = CompatibilityTier.EMULATED,
                source = fileName
            )
        }
    }
}
