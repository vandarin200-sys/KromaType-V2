package com.example.engine.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.example.engine.model.BlendMode
import com.example.engine.model.KromaDocument
import com.example.engine.model.LayerKind
import com.example.engine.model.LayerNode
import com.example.engine.model.TextAlignMode
import com.example.engine.model.TextBoxState
import com.example.engine.model.TextFontOption
import com.example.engine.model.TextOrientation
import com.example.engine.model.TextWarpStyle
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream

data class ProjectGroup(
    val id: String,
    val name: String,
    val colorArgb: Int = 0xFFE86E50.toInt(),
    val createdAtMs: Long = System.currentTimeMillis()
)

data class ProjectRecord(
    val id: String,
    val name: String,
    val width: Int,
    val height: Int,
    val layerCount: Int,
    val updatedAtMs: Long,
    val thumbnailPath: String? = null,
    val samplePlate: String? = null,
    val groupId: String? = null
)

/**
 * Persists recent project metadata, thumbnails, flattened snapshots, AND non-destructive
 * layer manifests (preserving TYPE_LAYER TextBoxState, transform matrices, styles, and raster layers)
 * locally in app storage so reopening a project restores editable text layers without duplication.
 */
object ProjectRepository {

    private const val DIR_NAME = "kroma_projects"
    private const val INDEX_FILE = "index.json"
    private const val GROUPS_FILE = "groups.json"

    private fun projectDir(context: Context): File =
        File(context.filesDir, DIR_NAME).apply { if (!exists()) mkdirs() }

    private fun indexFile(context: Context): File =
        File(projectDir(context), INDEX_FILE)

    private fun groupsFile(context: Context): File =
        File(projectDir(context), GROUPS_FILE)

    private fun manifestFile(dir: File, docId: String): File =
        File(dir, "${docId}_manifest.json")

    private fun layerPngFile(dir: File, docId: String, layerId: String): File =
        File(dir, "${docId}_layer_${layerId}.png")

    fun loadProjects(context: Context): List<ProjectRecord> {
        val file = indexFile(context)
        if (!file.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(file.readText())
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val thumb = o.optString("thumb", "").takeIf { it.isNotBlank() && File(it).exists() }
                    add(
                        ProjectRecord(
                            id = o.getString("id"),
                            name = o.getString("name"),
                            width = o.optInt("width", 1080),
                            height = o.optInt("height", 1440),
                            layerCount = o.optInt("layerCount", 1),
                            updatedAtMs = o.optLong("updatedAt", System.currentTimeMillis()),
                            thumbnailPath = thumb,
                            samplePlate = o.optString("samplePlate", "").takeIf { it.isNotBlank() },
                            groupId = o.optString("groupId", "").takeIf { it.isNotBlank() }
                        )
                    )
                }
            }.sortedByDescending { it.updatedAtMs }
        }.getOrDefault(emptyList())
    }

    private fun writeIndex(context: Context, list: List<ProjectRecord>) {
        val arr = JSONArray()
        list.forEach { rec ->
            arr.put(
                JSONObject().apply {
                    put("id", rec.id)
                    put("name", rec.name)
                    put("width", rec.width)
                    put("height", rec.height)
                    put("layerCount", rec.layerCount)
                    put("updatedAt", rec.updatedAtMs)
                    if (rec.thumbnailPath != null) put("thumb", rec.thumbnailPath)
                    if (rec.samplePlate != null) put("samplePlate", rec.samplePlate)
                    if (rec.groupId != null) put("groupId", rec.groupId)
                }
            )
        }
        indexFile(context).writeText(arr.toString())
    }

    fun loadGroups(context: Context): List<ProjectGroup> {
        val file = groupsFile(context)
        if (!file.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(file.readText())
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val id = o.optString("id", "").takeIf { it.isNotBlank() } ?: continue
                    val name = o.optString("name", "").trim().takeIf { it.isNotBlank() } ?: continue
                    add(
                        ProjectGroup(
                            id = id,
                            name = name,
                            colorArgb = o.optInt("color", 0xFFE86E50.toInt()),
                            createdAtMs = o.optLong("createdAt", 0L)
                        )
                    )
                }
            }.sortedBy { it.createdAtMs }
        }.getOrDefault(emptyList())
    }

    private fun writeGroups(context: Context, groups: List<ProjectGroup>) {
        val arr = JSONArray()
        groups.forEach { g ->
            arr.put(
                JSONObject().apply {
                    put("id", g.id)
                    put("name", g.name)
                    put("color", g.colorArgb)
                    put("createdAt", g.createdAtMs)
                }
            )
        }
        groupsFile(context).writeText(arr.toString())
    }

    fun createGroup(context: Context, name: String, colorArgb: Int): Pair<List<ProjectGroup>, ProjectGroup> {
        val trimmed = name.trim().ifBlank { "Grup Baru" }
        val created = ProjectGroup(
            id = java.util.UUID.randomUUID().toString(),
            name = trimmed,
            colorArgb = colorArgb,
            createdAtMs = System.currentTimeMillis()
        )
        val updated = loadGroups(context) + created
        writeGroups(context, updated)
        return updated to created
    }

    fun updateGroup(context: Context, groupId: String, newName: String, newColorArgb: Int): List<ProjectGroup> {
        val trimmed = newName.trim()
        if (trimmed.isBlank()) return loadGroups(context)
        val updated = loadGroups(context).map { g ->
            if (g.id == groupId) g.copy(name = trimmed, colorArgb = newColorArgb) else g
        }
        writeGroups(context, updated)
        return updated
    }

    fun deleteGroup(context: Context, groupId: String): Pair<List<ProjectGroup>, List<ProjectRecord>> {
        val updatedGroups = loadGroups(context).filterNot { it.id == groupId }
        writeGroups(context, updatedGroups)
        val updatedProjects = loadProjects(context).map { p ->
            if (p.groupId == groupId) p.copy(groupId = null) else p
        }
        writeIndex(context, updatedProjects)
        return updatedGroups to updatedProjects
    }

    fun assignProjectToGroup(context: Context, projectId: String, groupId: String?): List<ProjectRecord> {
        val updated = loadProjects(context).map { p ->
            if (p.id == projectId) p.copy(groupId = groupId) else p
        }
        writeIndex(context, updated)
        return updated
    }

    fun renameProject(context: Context, projectId: String, newName: String): List<ProjectRecord> {
        val trimmed = newName.trim()
        if (trimmed.isBlank()) return loadProjects(context)
        val updated = loadProjects(context).map { p ->
            if (p.id == projectId) p.copy(name = trimmed) else p
        }
        writeIndex(context, updated)
        val manifest = manifestFile(projectDir(context), projectId)
        if (manifest.exists()) {
            runCatching {
                val root = JSONObject(manifest.readText())
                root.put("name", trimmed)
                manifest.writeText(root.toString())
            }
        }
        return updated
    }

    fun seedIfNeeded(context: Context): List<ProjectRecord> {
        val dir = projectDir(context)
        val existing = loadProjects(context)
        val sampleIds = setOf("sample_portrait", "sample_arch")
        val cleaned = existing.filterNot { it.id in sampleIds || it.samplePlate != null }
        if (cleaned.size != existing.size) {
            existing.filter { it.id in sampleIds || it.samplePlate != null }.forEach { rec ->
                deleteProjectFiles(dir, rec.id)
            }
            writeIndex(context, cleaned)
        }
        return cleaned
    }

    fun textStateToJson(ts: TextBoxState): JSONObject = JSONObject().apply {
        put("id", ts.id)
        if (ts.editingLayerId != null) put("editingLayerId", ts.editingLayerId)
        put("text", ts.text)
        put("centerNormX", ts.centerNormX.toDouble())
        put("centerNormY", ts.centerNormY.toDouble())
        put("boxWidthNorm", ts.boxWidthNorm.toDouble())
        put("boxHeightNorm", ts.boxHeightNorm.toDouble())
        put("rotationDeg", ts.rotationDeg.toDouble())
        put("scaleX", ts.scaleX.toDouble())
        put("scaleY", ts.scaleY.toDouble())
        put("lockAspectRatio", ts.lockAspectRatio)
        put("opacity", ts.opacity.toDouble())
        put("visible", ts.visible)
        put("fontOption", ts.fontOption.name)
        if (ts.customFontId != null) put("customFontId", ts.customFontId)
        if (ts.customFontName != null) put("customFontName", ts.customFontName)
        put("fontWeight", ts.fontWeight)
        put("bold", ts.bold)
        put("italic", ts.italic)
        put("underline", ts.underline)
        put("strikethrough", ts.strikethrough)
        put("allCaps", ts.allCaps)
        put("align", ts.align.name)
        put("orientation", ts.orientation.name)
        put("fontSizePx", ts.fontSizePx.toDouble())
        put("textColor", ts.textColor)
        put("strokeWidthPx", ts.strokeWidthPx.toDouble())
        put("strokeColor", ts.strokeColor)
        put("shadowEnabled", ts.shadowEnabled)
        put("shadowColor", ts.shadowColor)
        put("shadowBlurPx", ts.shadowBlurPx.toDouble())
        put("shadowOffsetX", ts.shadowOffsetX.toDouble())
        put("shadowOffsetY", ts.shadowOffsetY.toDouble())
        put("bgEnabled", ts.bgEnabled)
        put("bgColor", ts.bgColor)
        put("bgAlpha", ts.bgAlpha.toDouble())
        put("bgCornerRadiusPx", ts.bgCornerRadiusPx.toDouble())
        put("bgPaddingPx", ts.bgPaddingPx.toDouble())
        put("bgBorderWidthPx", ts.bgBorderWidthPx.toDouble())
        put("bgBorderColor", ts.bgBorderColor)
        put("letterSpacing", ts.letterSpacing.toDouble())
        put("lineHeightMul", ts.lineHeightMul.toDouble())
        put("paragraphSpacingPx", ts.paragraphSpacingPx.toDouble())
        put("warpStyle", ts.warpStyle.name)
        put("warpBend", ts.warpBend.toDouble())
        put("warpHorizontalDistort", ts.warpHorizontalDistort.toDouble())
        put("warpVerticalDistort", ts.warpVerticalDistort.toDouble())
        put("kerning", ts.kerning.toDouble())
        put("baselineShiftPx", ts.baselineShiftPx.toDouble())
        put("antiAlias", ts.antiAlias)
        put("ligatures", ts.ligatures)
    }

    fun textStateFromJson(o: JSONObject): TextBoxState = TextBoxState(
        id = o.optString("id", java.util.UUID.randomUUID().toString()),
        editingLayerId = o.optString("editingLayerId", "").takeIf { it.isNotBlank() },
        text = o.optString("text", ""),
        centerNormX = o.optDouble("centerNormX", 0.5).toFloat(),
        centerNormY = o.optDouble("centerNormY", 0.42).toFloat(),
        boxWidthNorm = o.optDouble("boxWidthNorm", 0.46).toFloat(),
        boxHeightNorm = o.optDouble("boxHeightNorm", 0.0).toFloat(),
        rotationDeg = o.optDouble("rotationDeg", 0.0).toFloat(),
        scaleX = o.optDouble("scaleX", 1.0).toFloat(),
        scaleY = o.optDouble("scaleY", 1.0).toFloat(),
        lockAspectRatio = o.optBoolean("lockAspectRatio", true),
        opacity = o.optDouble("opacity", 1.0).toFloat(),
        visible = o.optBoolean("visible", true),
        fontOption = runCatching { TextFontOption.valueOf(o.optString("fontOption", "SANS_BOLD")) }.getOrDefault(TextFontOption.SANS_BOLD),
        customFontId = o.optString("customFontId", "").takeIf { it.isNotBlank() },
        customFontName = o.optString("customFontName", "").takeIf { it.isNotBlank() },
        fontWeight = o.optInt("fontWeight", 700),
        bold = o.optBoolean("bold", false),
        italic = o.optBoolean("italic", false),
        underline = o.optBoolean("underline", false),
        strikethrough = o.optBoolean("strikethrough", false),
        allCaps = o.optBoolean("allCaps", false),
        align = runCatching { TextAlignMode.valueOf(o.optString("align", "CENTER")) }.getOrDefault(TextAlignMode.CENTER),
        orientation = runCatching { TextOrientation.valueOf(o.optString("orientation", "HORIZONTAL")) }.getOrDefault(TextOrientation.HORIZONTAL),
        fontSizePx = o.optDouble("fontSizePx", 64.0).toFloat(),
        textColor = o.optInt("textColor", 0xFF111214.toInt()),
        strokeWidthPx = o.optDouble("strokeWidthPx", 0.0).toFloat(),
        strokeColor = o.optInt("strokeColor", 0xFFFFFFFF.toInt()),
        shadowEnabled = o.optBoolean("shadowEnabled", false),
        shadowColor = o.optInt("shadowColor", 0x99000000.toInt()),
        shadowBlurPx = o.optDouble("shadowBlurPx", 8.0).toFloat(),
        shadowOffsetX = o.optDouble("shadowOffsetX", 4.0).toFloat(),
        shadowOffsetY = o.optDouble("shadowOffsetY", 5.0).toFloat(),
        bgEnabled = o.optBoolean("bgEnabled", false),
        bgColor = o.optInt("bgColor", 0xFFFFFFFF.toInt()),
        bgAlpha = o.optDouble("bgAlpha", 0.96).toFloat(),
        bgCornerRadiusPx = o.optDouble("bgCornerRadiusPx", 26.0).toFloat(),
        bgPaddingPx = o.optDouble("bgPaddingPx", 24.0).toFloat(),
        bgBorderWidthPx = o.optDouble("bgBorderWidthPx", 0.0).toFloat(),
        bgBorderColor = o.optInt("bgBorderColor", 0xFF111214.toInt()),
        letterSpacing = o.optDouble("letterSpacing", 0.0).toFloat(),
        lineHeightMul = o.optDouble("lineHeightMul", 1.15).toFloat(),
        paragraphSpacingPx = o.optDouble("paragraphSpacingPx", 0.0).toFloat(),
        warpStyle = runCatching { TextWarpStyle.valueOf(o.optString("warpStyle", "NONE")) }.getOrDefault(TextWarpStyle.NONE),
        warpBend = o.optDouble("warpBend", 0.45).toFloat(),
        warpHorizontalDistort = o.optDouble("warpHorizontalDistort", 0.0).toFloat(),
        warpVerticalDistort = o.optDouble("warpVerticalDistort", 0.0).toFloat(),
        kerning = o.optDouble("kerning", 0.0).toFloat(),
        baselineShiftPx = o.optDouble("baselineShiftPx", 0.0).toFloat(),
        antiAlias = o.optBoolean("antiAlias", true),
        ligatures = o.optBoolean("ligatures", true)
    )

    fun saveSnapshot(
        context: Context,
        doc: KromaDocument,
        renderedPreview: Bitmap?,
        samplePlate: String? = null
    ): List<ProjectRecord> {
        val dir = projectDir(context)
        val thumbFile = File(dir, "${doc.id}_thumb.jpg")
        val imageFile = File(dir, "${doc.id}_image.png")

        if (renderedPreview != null && !renderedPreview.isRecycled) {
            saveThumbnail(renderedPreview, thumbFile)
            runCatching {
                BufferedOutputStream(FileOutputStream(imageFile), 16 * 1024).use { out ->
                    renderedPreview.compress(Bitmap.CompressFormat.PNG, 95, out)
                }
            }
        }

        // Persist non-destructive layer manifest + raster layer PNGs
        runCatching {
            val activePngNames = mutableSetOf<String>()
            val layersArr = JSONArray()
            doc.layers.forEach { layer ->
                val obj = JSONObject().apply {
                    put("id", layer.id)
                    put("name", layer.name)
                    put("kind", layer.kind.name)
                    put("visible", layer.visible)
                    put("locked", layer.locked)
                    put("opacity", layer.opacity.toDouble())
                    put("fill", layer.fill.toDouble())
                    put("blendMode", layer.blendMode.name)
                    put("clippedToBelow", layer.clippedToBelow)
                    put("alphaLock", layer.alphaLock)
                    put("offsetX", layer.offsetX)
                    put("offsetY", layer.offsetY)
                    put("scaleX", layer.scaleX.toDouble())
                    put("scaleY", layer.scaleY.toDouble())
                    put("rotationDeg", layer.rotationDeg.toDouble())
                    put("solidColor", layer.solidColor)
                    if (layer.parentId != null) put("parentId", layer.parentId)
                    if (layer.textState != null) {
                        put("textState", textStateToJson(layer.textState))
                    } else if (layer.bitmap != null && !layer.bitmap.isRecycled) {
                        val f = layerPngFile(dir, doc.id, layer.id)
                        BufferedOutputStream(FileOutputStream(f), 16 * 1024).use { out ->
                            layer.bitmap.compress(Bitmap.CompressFormat.PNG, 95, out)
                        }
                        put("bitmapFile", f.name)
                        activePngNames.add(f.name)
                    }
                    put("style", ActionStyleLibraryRepository.styleSpecToJson(layer.style))
                }
                layersArr.put(obj)
            }

            // Clean up orphaned layer PNG files for deleted layers
            val prefix = "${doc.id}_layer_"
            dir.listFiles()?.forEach { f ->
                if (f.name.startsWith(prefix) && f.name !in activePngNames) f.delete()
            }

            val root = JSONObject().apply {
                put("id", doc.id)
                put("name", doc.name)
                put("width", doc.width)
                put("height", doc.height)
                put("layers", layersArr)
            }
            manifestFile(dir, doc.id).writeText(root.toString())
        }

        val current = loadProjects(context).toMutableList()
        val existingGroupId = current.firstOrNull { it.id == doc.id }?.groupId
        current.removeAll { it.id == doc.id }
        val cleanName = doc.name.substringBeforeLast('.').ifBlank { doc.name }
        current.add(
            0,
            ProjectRecord(
                id = doc.id,
                name = cleanName,
                width = doc.width,
                height = doc.height,
                layerCount = doc.layers.size,
                updatedAtMs = System.currentTimeMillis(),
                thumbnailPath = thumbFile.absolutePath.takeIf { thumbFile.exists() },
                samplePlate = samplePlate,
                groupId = existingGroupId
            )
        )
        val bounded = current.take(48)
        writeIndex(context, bounded)
        return bounded
    }

    fun loadSavedDocument(context: Context, record: ProjectRecord): KromaDocument? {
        val dir = projectDir(context)

        // 1. Prefer non-destructive manifest so TYPE_LAYER TextBoxState & transforms survive reload
        val manifest = manifestFile(dir, record.id)
        if (manifest.exists()) {
            val restored = runCatching {
                val root = JSONObject(manifest.readText())
                val arr = root.getJSONArray("layers")
                val layers = buildList {
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        val id = o.optString("id", java.util.UUID.randomUUID().toString())
                        val kind = runCatching { LayerKind.valueOf(o.optString("kind", "RASTER")) }.getOrDefault(LayerKind.RASTER)
                        val ts = o.optJSONObject("textState")?.let { textStateFromJson(it).copy(editingLayerId = id) }
                        val bmp = o.optString("bitmapFile", "").takeIf { it.isNotBlank() }?.let { fname ->
                            val f = File(dir, fname)
                            if (f.exists()) {
                                val opts = BitmapFactory.Options().apply {
                                    inPreferredConfig = Bitmap.Config.ARGB_8888
                                    inScaled = false
                                }
                                BitmapFactory.decodeFile(f.absolutePath, opts)
                            } else null
                        }
                        val style = o.optJSONObject("style")?.let { ActionStyleLibraryRepository.styleSpecFromJson(it) }
                            ?: com.example.engine.model.LayerStyleSpec()
                        add(
                            LayerNode(
                                id = id,
                                name = o.optString("name", "Layer ${i + 1}"),
                                kind = kind,
                                visible = o.optBoolean("visible", true),
                                locked = o.optBoolean("locked", false),
                                opacity = o.optDouble("opacity", 1.0).toFloat(),
                                fill = o.optDouble("fill", 1.0).toFloat(),
                                blendMode = runCatching { BlendMode.valueOf(o.optString("blendMode", "NORMAL")) }.getOrDefault(BlendMode.NORMAL),
                                clippedToBelow = o.optBoolean("clippedToBelow", false),
                                alphaLock = o.optBoolean("alphaLock", false),
                                offsetX = o.optInt("offsetX", 0),
                                offsetY = o.optInt("offsetY", 0),
                                scaleX = o.optDouble("scaleX", 1.0).toFloat(),
                                scaleY = o.optDouble("scaleY", 1.0).toFloat(),
                                rotationDeg = o.optDouble("rotationDeg", 0.0).toFloat(),
                                solidColor = o.optInt("solidColor", 0xFF1C1E22.toInt()),
                                parentId = o.optString("parentId", "").takeIf { it.isNotBlank() },
                                bitmap = bmp,
                                textState = ts,
                                style = style
                            )
                        )
                    }
                }
                if (layers.isEmpty()) null
                else KromaDocument(
                    id = record.id,
                    name = root.optString("name", record.name),
                    width = root.optInt("width", record.width),
                    height = root.optInt("height", record.height),
                    layers = layers
                )
            }.getOrNull()
            if (restored != null) return restored
        }

        record.samplePlate?.let { plateName ->
            runCatching { SamplePlate.valueOf(plateName) }.getOrNull()?.let { plate ->
                val sample = StudioPresets.loadSampleDocument(context, plate)
                val savedFile = File(dir, "${record.id}_image.png")
                if (!savedFile.exists()) {
                    return sample.copy(id = record.id, name = record.name)
                }
            }
        }
        val imageFile = File(dir, "${record.id}_image.png")
        if (!imageFile.exists()) return null
        val opts = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inScaled = false
        }
        val bmp = BitmapFactory.decodeFile(imageFile.absolutePath, opts) ?: return null
        return KromaDocument(
            id = record.id,
            name = record.name,
            width = bmp.width,
            height = bmp.height,
            layers = listOf(
                LayerNode(
                    name = "Main Layer",
                    kind = LayerKind.RASTER,
                    bitmap = bmp,
                    blendMode = BlendMode.NORMAL,
                    opacity = 1f
                )
            ),
            referenceComposite = bmp.copy(Bitmap.Config.ARGB_8888, false)
        )
    }

    fun deleteProject(context: Context, id: String): List<ProjectRecord> {
        val dir = projectDir(context)
        deleteProjectFiles(dir, id)
        val updated = loadProjects(context).filterNot { it.id == id }
        writeIndex(context, updated)
        return updated
    }

    private fun deleteProjectFiles(dir: File, id: String) {
        File(dir, "${id}_thumb.jpg").delete()
        File(dir, "${id}_image.png").delete()
        manifestFile(dir, id).delete()
        val prefix = "${id}_layer_"
        dir.listFiles()?.forEach { f ->
            if (f.name.startsWith(prefix)) f.delete()
        }
    }

    private fun saveThumbnail(source: Bitmap, outFile: File) {
        runCatching {
            val maxSide = 640
            val scale = if (maxOf(source.width, source.height) > maxSide) {
                maxSide.toFloat() / maxOf(source.width, source.height).toFloat()
            } else 1f
            val tw = (source.width * scale).toInt().coerceAtLeast(1)
            val th = (source.height * scale).toInt().coerceAtLeast(1)
            val thumb = if (scale < 0.99f) Bitmap.createScaledBitmap(source, tw, th, true) else source
            BufferedOutputStream(FileOutputStream(outFile), 16 * 1024).use { out ->
                thumb.compress(Bitmap.CompressFormat.JPEG, 92, out)
            }
            if (thumb !== source) thumb.recycle()
        }
    }
}
