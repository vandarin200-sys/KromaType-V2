package com.example.engine.export

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import com.example.engine.model.BlendMode
import com.example.engine.model.KromaDocument
import com.example.engine.model.LayerKind
import com.example.engine.model.LayerNode
import com.example.engine.model.LayerStyleSpec
import com.example.engine.model.TextAlignMode
import com.example.engine.model.TextBoxState
import com.example.engine.model.TextFontOption
import com.example.engine.model.TextOrientation
import com.example.engine.model.TextPanelTab
import com.example.engine.parser.AtnAslWriter
import com.example.engine.shader.CompositorEngine
import com.example.engine.shader.TextRenderer
import org.json.JSONObject
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.OutputStream
import java.util.UUID

enum class ExportFormat(val extension: String, val mimeType: String, val label: String) {
    PNG("png", "image/png", "PNG"),
    JPG("jpg", "image/jpeg", "JPG"),
    WEBP("webp", "image/webp", "WebP"),
    PDF("pdf", "application/pdf", "PDF"),
    GIF("gif", "image/gif", "GIF"),
    PSD("psd", "application/octet-stream", "PSD")
}

/**
 * Exports flattened PNG/JPEG, baseline PSD v1 (`writeBasicPsdV1`), and full layered
 * Adobe Photoshop PSD v1 (`writeLayeredPsdV1`) preserving layer order, groups (`lsct`),
 * Unicode names (`luni`), blend modes, opacity, fill (`iOpa`), clipping, lock flags (`lspf`),
 * user layer masks (channel -2), Solid Color (`SoCo`), Gradient Fill (`GdFl`), Layer Styles
 * (`lfx2` with `masterFXSwitch`), and editable KromaType V2 text/style metadata (`KrTx`, `KrSt`).
 */
object PsdExporter {

    private data class RenderedPixels(
        val top: Int,
        val left: Int,
        val bottom: Int,
        val right: Int,
        val argb: IntArray
    ) {
        val width: Int get() = (right - left).coerceAtLeast(0)
        val height: Int get() = (bottom - top).coerceAtLeast(0)
    }

    private data class PsdLayerEntry(
        val name: String,
        val kind: LayerKind,
        val blendMode: BlendMode,
        val opacity: Float,
        val fill: Float,
        val clipped: Boolean,
        val visible: Boolean,
        val alphaLock: Boolean,
        val locked: Boolean,
        val flags: Int,
        val sectionType: Int = 0, // 0=normal, 1=open folder, 2=closed folder, 3=bounding divider
        val pixels: RenderedPixels? = null,
        val maskWidth: Int = 0,
        val maskHeight: Int = 0,
        val maskPlane: ByteArray? = null,
        val maskEnabled: Boolean = true,
        val maskInverted: Boolean = false,
        val solidColor: Int? = null,
        val gradientColors: IntArray? = null,
        val gradientAngleDeg: Float? = null,
        val style: LayerStyleSpec = LayerStyleSpec(),
        val effectsVisible: Boolean = true,
        val appliedStyleId: String? = null,
        val appliedStyleName: String? = null,
        val stylesExpanded: Boolean = true,
        val textState: TextBoxState? = null
    )

    private fun isValidBitmap(bitmap: Bitmap): Boolean =
        !bitmap.isRecycled && bitmap.width > 0 && bitmap.height > 0

    fun writePng(bitmap: Bitmap, out: OutputStream): Boolean {
        if (!isValidBitmap(bitmap)) return false
        val ok = bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        out.flush()
        return ok
    }

    @Suppress("DEPRECATION")
    fun writeWebp(bitmap: Bitmap, out: OutputStream, quality: Int = 96): Boolean {
        if (!isValidBitmap(bitmap)) return false
        val format = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            if (bitmap.hasAlpha()) Bitmap.CompressFormat.WEBP_LOSSLESS else Bitmap.CompressFormat.WEBP_LOSSY
        } else {
            Bitmap.CompressFormat.WEBP
        }
        val ok = bitmap.compress(format, quality.coerceIn(10, 100), out)
        out.flush()
        return ok
    }

    fun writePdf(bitmap: Bitmap, out: OutputStream): Boolean {
        if (!isValidBitmap(bitmap)) return false
        val buf = ByteArrayOutputStream()
        val nativeOk = runCatching {
            val pdf = android.graphics.pdf.PdfDocument()
            try {
                val pageInfo = android.graphics.pdf.PdfDocument.PageInfo.Builder(
                    bitmap.width.coerceAtLeast(1),
                    bitmap.height.coerceAtLeast(1),
                    1
                ).create()
                val page = pdf.startPage(pageInfo)
                page.canvas.drawColor(Color.WHITE)
                page.canvas.drawBitmap(bitmap, 0f, 0f, null)
                pdf.finishPage(page)
                pdf.writeTo(buf)
                buf.size() > 0
            } finally {
                runCatching { pdf.close() }
            }
        }.getOrDefault(false)
        if (nativeOk) {
            out.write(buf.toByteArray())
            out.flush()
            return true
        }
        return writePdf14Fallback(bitmap, out)
    }

    /** Self-contained PDF 1.4 single-page RGB image writer (DCTDecode JPEG XObject). */
    private fun writePdf14Fallback(bitmap: Bitmap, out: OutputStream): Boolean {
        val w = bitmap.width.coerceAtLeast(1)
        val h = bitmap.height.coerceAtLeast(1)
        val jpgBos = ByteArrayOutputStream()
        if (!writeJpg(bitmap, jpgBos, quality = 98)) return false
        val jpgBytes = jpgBos.toByteArray()
        if (jpgBytes.isEmpty()) return false

        val pdf = ByteArrayOutputStream()
        val offsets = IntArray(6) // 1-based objects 1..5
        fun writeAscii(s: String) = pdf.write(s.toByteArray(Charsets.US_ASCII))

        writeAscii("%PDF-1.4\n%")
        pdf.write(byteArrayOf(0xE2.toByte(), 0xE3.toByte(), 0xCF.toByte(), 0xD3.toByte(), '\n'.code.toByte()))

        offsets[1] = pdf.size()
        writeAscii("1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n")

        offsets[2] = pdf.size()
        writeAscii("2 0 obj\n<< /Type /Pages /Kids [3 0 R] /Count 1 >>\nendobj\n")

        offsets[3] = pdf.size()
        writeAscii(
            "3 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 $w $h] " +
                "/Resources << /XObject << /Im0 4 0 R >> >> /Contents 5 0 R >>\nendobj\n"
        )

        offsets[4] = pdf.size()
        writeAscii(
            "4 0 obj\n<< /Type /XObject /Subtype /Image /Width $w /Height $h " +
                "/ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode /Length ${jpgBytes.size} >>\nstream\n"
        )
        pdf.write(jpgBytes)
        writeAscii("\nendstream\nendobj\n")

        val contentStream = "q\n$w 0 0 $h 0 0 cm\n/Im0 Do\nQ\n".toByteArray(Charsets.US_ASCII)
        offsets[5] = pdf.size()
        writeAscii("5 0 obj\n<< /Length ${contentStream.size} >>\nstream\n")
        pdf.write(contentStream)
        writeAscii("endstream\nendobj\n")

        val xrefOffset = pdf.size()
        writeAscii("xref\n0 6\n0000000000 65535 f \n")
        for (i in 1..5) {
            writeAscii(String.format(java.util.Locale.US, "%010d 00000 n \n", offsets[i]))
        }
        writeAscii("trailer\n<< /Size 6 /Root 1 0 R >>\nstartxref\n$xrefOffset\n%%EOF\n")
        out.write(pdf.toByteArray())
        out.flush()
        return true
    }

    fun writeGif(bitmap: Bitmap, out: OutputStream): Boolean {
        if (!isValidBitmap(bitmap)) return false
        val ok = GifEncoder.writeBitmapGif(bitmap, out)
        out.flush()
        return ok
    }

    fun writeJpg(bitmap: Bitmap, out: OutputStream, quality: Int = 98): Boolean {
        if (!isValidBitmap(bitmap)) return false
        val opaque = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
        return try {
            val canvas = Canvas(opaque)
            canvas.drawColor(Color.WHITE)
            canvas.drawBitmap(bitmap, 0f, 0f, null)
            val ok = opaque.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(10, 100), out)
            out.flush()
            ok
        } finally {
            opaque.recycle()
        }
    }

    fun writeBasicPsdV1(bitmap: Bitmap, out: OutputStream) {
        if (!isValidBitmap(bitmap)) return
        val w = bitmap.width.coerceIn(1, 30000)
        val h = bitmap.height.coerceIn(1, 30000)
        val src = if (bitmap.width != w || bitmap.height != h) {
            Bitmap.createScaledBitmap(bitmap, w, h, true)
        } else {
            bitmap
        }
        val pixels = IntArray(w * h)
        try {
            src.getPixels(pixels, 0, w, 0, 0, w, h)
        } finally {
            if (src !== bitmap) src.recycle()
        }

        val dos = DataOutputStream(BufferedOutputStream(out))
        writeHeader(dos, w, h, channels = 4)
        dos.writeInt(0) // Color Mode Data Section
        val resBytes = encodeResolutionInfoResource(dpi = 72)
        dos.writeInt(resBytes.size) // Image Resources Section
        dos.write(resBytes)
        dos.writeInt(0) // Layer & Mask Information Section

        dos.writeShort(0) // Compression 0: Raw planar
        val rPlane = ByteArray(pixels.size)
        val gPlane = ByteArray(pixels.size)
        val bPlane = ByteArray(pixels.size)
        val aPlane = ByteArray(pixels.size)
        for (i in pixels.indices) {
            val c = pixels[i]
            rPlane[i] = Color.red(c).toByte()
            gPlane[i] = Color.green(c).toByte()
            bPlane[i] = Color.blue(c).toByte()
            aPlane[i] = Color.alpha(c).toByte()
        }
        dos.write(rPlane)
        dos.write(gPlane)
        dos.write(bPlane)
        dos.write(aPlane)
        dos.flush()
    }

    /**
     * Writes a layered PSD v1 compatible with Adobe Photoshop and lossless inside KromaType V2.
     */
    fun writeLayeredPsdV1(doc: KromaDocument, mergedBitmap: Bitmap, out: OutputStream) {
        val docW = doc.width.coerceIn(1, 30000)
        val docH = doc.height.coerceIn(1, 30000)
        val entries = buildPsdEntries(doc, docW, docH)

        val dos = DataOutputStream(BufferedOutputStream(out))

        // File Header (26 bytes)
        writeHeader(dos, docW, docH, channels = 4)
        // Color Mode Data Section
        dos.writeInt(0)
        // Image Resources Section (standard 1005 ResolutionInfo 72x72 PPI)
        val resBytes = encodeResolutionInfoResource(dpi = 72)
        dos.writeInt(resBytes.size)
        dos.write(resBytes)

        // Layer & Mask Information Section (streamed after computing exact layerInfo length)
        val layerInfoBytes = encodeLayerInfo(entries)
        val layerMaskSectionLen = 4 + layerInfoBytes.size + 4 // layerInfoLen + data + globalLayerMaskLen
        dos.writeInt(layerMaskSectionLen)
        dos.writeInt(layerInfoBytes.size)
        dos.write(layerInfoBytes)
        dos.writeInt(0) // Global layer mask info length

        // Merged Image Data Section (PackBits RLE planar R, G, B, A matching docW x docH)
        // White-matte RGB when alpha < 255 so Photoshop/Finder previews have clean edges without dark halos
        val scaledMerged = if (!isValidBitmap(mergedBitmap)) {
            Bitmap.createBitmap(docW, docH, Bitmap.Config.ARGB_8888)
        } else if (mergedBitmap.width != docW || mergedBitmap.height != docH) {
            Bitmap.createScaledBitmap(mergedBitmap, docW, docH, true)
        } else {
            mergedBitmap
        }
        val mergedPixels = IntArray(docW * docH)
        try {
            scaledMerged.getPixels(mergedPixels, 0, docW, 0, 0, docW, docH)
        } finally {
            if (scaledMerged !== mergedBitmap) scaledMerged.recycle()
        }

        val rPlane = ByteArray(mergedPixels.size)
        val gPlane = ByteArray(mergedPixels.size)
        val bPlane = ByteArray(mergedPixels.size)
        val aPlane = ByteArray(mergedPixels.size)
        for (i in mergedPixels.indices) {
            val c = mergedPixels[i]
            val a = (c ushr 24) and 0xFF
            val r = (c ushr 16) and 0xFF
            val g = (c ushr 8) and 0xFF
            val b = c and 0xFF
            if (a < 255) {
                val invA = 255 - a
                rPlane[i] = ((r * a + 255 * invA + 127) / 255).toByte()
                gPlane[i] = ((g * a + 255 * invA + 127) / 255).toByte()
                bPlane[i] = ((b * a + 255 * invA + 127) / 255).toByte()
            } else {
                rPlane[i] = r.toByte()
                gPlane[i] = g.toByte()
                bPlane[i] = b.toByte()
            }
            aPlane[i] = a.toByte()
        }
        writePackBitsMergedImage(dos, listOf(rPlane, gPlane, bPlane, aPlane), docW, docH)
        dos.flush()
    }

    /** Encodes Photoshop Image Resource 1005 (0x03ED ResolutionInfo, fixed 16.16 PPI). */
    private fun encodeResolutionInfoResource(dpi: Int = 72): ByteArray {
        val bos = ByteArrayOutputStream(28)
        val dos = DataOutputStream(bos)
        val fixedDpi = dpi.coerceIn(1, 10000) shl 16
        dos.writeBytes("8BIM")
        dos.writeShort(0x03ED) // 1005: ResolutionInfo
        dos.writeShort(0)      // Empty Pascal name padded to even (2 bytes)
        dos.writeInt(16)       // Payload size
        dos.writeInt(fixedDpi) // hRes (fixed 16.16)
        dos.writeShort(1)      // hResUnit: pixels per inch
        dos.writeShort(1)      // widthUnit: inches
        dos.writeInt(fixedDpi) // vRes (fixed 16.16)
        dos.writeShort(1)      // vResUnit: pixels per inch
        dos.writeShort(1)      // heightUnit: inches
        dos.flush()
        return bos.toByteArray()
    }

    private fun writeHeader(dos: DataOutputStream, width: Int, height: Int, channels: Int) {
        dos.writeBytes("8BPS")
        dos.writeShort(1)          // Version 1 (PSD)
        dos.write(ByteArray(6))    // Reserved
        dos.writeShort(channels)   // R, G, B, A
        dos.writeInt(height)
        dos.writeInt(width)
        dos.writeShort(8)          // 8 bpc
        dos.writeShort(3)          // RGB
    }

    private fun buildPsdEntries(doc: KromaDocument, docW: Int, docH: Int): List<PsdLayerEntry> {
        val validGroupIds = doc.layers.filter { it.kind == LayerKind.GROUP }.map { it.id }.toSet()
        val childrenByParent = doc.layers.groupBy { it.parentId?.takeIf { pid -> pid in validGroupIds } }
        val result = mutableListOf<PsdLayerEntry>()
        val visitedGroups = HashSet<String>()

        fun appendLayer(layer: LayerNode) {
            if (layer.kind == LayerKind.GROUP) {
                if (!visitedGroups.add(layer.id)) return
                // PSD bottom-to-top: bounding section divider comes BEFORE children
                result.add(
                    PsdLayerEntry(
                        name = "</Layer group>",
                        kind = LayerKind.GROUP,
                        blendMode = BlendMode.NORMAL,
                        opacity = 1f,
                        fill = 1f,
                        clipped = false,
                        visible = true,
                        alphaLock = false,
                        locked = false,
                        flags = 0x18,
                        sectionType = 3
                    )
                )
                for (child in childrenByParent[layer.id].orEmpty()) {
                    appendLayer(child)
                }
                val grpFlags = (if (layer.alphaLock) 0x01 else 0) or
                    (if (!layer.visible) 0x02 else 0) or
                    0x18
                result.add(
                    PsdLayerEntry(
                        name = layer.name,
                        kind = LayerKind.GROUP,
                        blendMode = layer.blendMode,
                        opacity = layer.opacity,
                        fill = layer.fill,
                        clipped = layer.clippedToBelow,
                        visible = layer.visible,
                        alphaLock = layer.alphaLock,
                        locked = layer.locked,
                        flags = grpFlags,
                        sectionType = if (layer.expanded) 1 else 2,
                        style = layer.style,
                        effectsVisible = layer.effectsVisible,
                        appliedStyleId = layer.appliedStyleId,
                        appliedStyleName = layer.appliedStyleName,
                        stylesExpanded = layer.stylesExpanded
                    )
                )
                return
            }

            val rendered = renderLayerPixels(layer, docW, docH)
            val maskData = extractMaskPlane(layer, docW, docH)
            val baseFlags = (if (layer.alphaLock) 0x01 else 0) or
                (if (!layer.visible) 0x02 else 0) or
                (if (layer.kind == LayerKind.ADJUSTMENT) 0x18 else 0x08)

            result.add(
                PsdLayerEntry(
                    name = layer.name,
                    kind = layer.kind,
                    blendMode = layer.blendMode,
                    opacity = layer.opacity,
                    fill = layer.fill,
                    clipped = layer.clippedToBelow,
                    visible = layer.visible,
                    alphaLock = layer.alphaLock,
                    locked = layer.locked,
                    flags = baseFlags,
                    sectionType = 0,
                    pixels = rendered,
                    maskWidth = maskData?.first ?: 0,
                    maskHeight = maskData?.second ?: 0,
                    maskPlane = maskData?.third,
                    maskEnabled = layer.mask?.enabled ?: true,
                    maskInverted = layer.mask?.inverted ?: false,
                    solidColor = if (layer.kind == LayerKind.SOLID_COLOR) layer.solidColor else null,
                    gradientColors = if (layer.kind == LayerKind.GRADIENT_FILL) layer.gradientColors else null,
                    gradientAngleDeg = if (layer.kind == LayerKind.GRADIENT_FILL) layer.gradientAngleDeg else null,
                    style = layer.style,
                    effectsVisible = layer.effectsVisible,
                    appliedStyleId = layer.appliedStyleId,
                    appliedStyleName = layer.appliedStyleName,
                    stylesExpanded = layer.stylesExpanded,
                    textState = if (layer.kind == LayerKind.TYPE_LAYER) layer.textState else null
                )
            )
        }

        // Top-level layers in bottom-to-top document order
        for (layer in childrenByParent[null].orEmpty()) {
            appendLayer(layer)
        }
        return result
    }

    private fun renderLayerPixels(layer: LayerNode, docW: Int, docH: Int): RenderedPixels? {
        return when (layer.kind) {
            LayerKind.GROUP, LayerKind.ADJUSTMENT -> null
            LayerKind.SOLID_COLOR -> {
                val rgb = Color.rgb(
                    Color.red(layer.solidColor),
                    Color.green(layer.solidColor),
                    Color.blue(layer.solidColor)
                )
                val pixels = IntArray(docW * docH) { rgb }
                RenderedPixels(0, 0, docH, docW, pixels)
            }
            LayerKind.GRADIENT_FILL -> {
                val bmp = CompositorEngine.renderGradientLayer(docW, docH, layer.gradientColors, layer.gradientAngleDeg)
                val pixels = IntArray(docW * docH)
                bmp.getPixels(pixels, 0, docW, 0, 0, docW, docH)
                bmp.recycle()
                RenderedPixels(0, 0, docH, docW, pixels)
            }
            LayerKind.TYPE_LAYER -> {
                val ts = layer.textState
                if (ts != null && ts.text.isNotEmpty()) {
                    // Export un-styled text pixels so Photoshop applies lfx2 live without double-applying
                    val bmp = TextRenderer.renderLayerBitmap(
                        docWidth = docW,
                        docHeight = docH,
                        state = ts.copy(visible = true),
                        includeBackground = true,
                        includeGlyphs = true
                    )
                    val trimmed = trimBitmap(bmp, offsetX = 0, offsetY = 0)
                    bmp.recycle()
                    trimmed
                } else {
                    layer.bitmap?.takeIf { !it.isRecycled }?.let { trimBitmap(it, layer.offsetX, layer.offsetY) }
                }
            }
            LayerKind.RASTER, LayerKind.SMART_OBJECT -> {
                val bmp = layer.bitmap?.takeIf { !it.isRecycled } ?: return null
                trimBitmap(bmp, layer.offsetX, layer.offsetY)
            }
        }
    }

    private fun trimBitmap(bmp: Bitmap, offsetX: Int, offsetY: Int): RenderedPixels? {
        val w = bmp.width
        val h = bmp.height
        if (w <= 0 || h <= 0) return null
        val full = IntArray(w * h)
        bmp.getPixels(full, 0, w, 0, 0, w, h)
        var minX = w
        var minY = h
        var maxX = -1
        var maxY = -1
        for (y in 0 until h) {
            val rowOff = y * w
            for (x in 0 until w) {
                if (((full[rowOff + x] ushr 24) and 0xFF) != 0) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }
        if (maxX < minX || maxY < minY) return null
        val tw = maxX - minX + 1
        val th = maxY - minY + 1
        val cropped = if (tw == w && th == h) {
            full
        } else {
            IntArray(tw * th).also { out ->
                for (y in 0 until th) {
                    System.arraycopy(full, (minY + y) * w + minX, out, y * tw, tw)
                }
            }
        }
        return RenderedPixels(
            top = offsetY + minY,
            left = offsetX + minX,
            bottom = offsetY + minY + th,
            right = offsetX + minX + tw,
            argb = cropped
        )
    }

    private fun extractMaskPlane(layer: LayerNode, docW: Int, docH: Int): Triple<Int, Int, ByteArray>? {
        val maskBmp = layer.mask?.bitmap?.takeIf { !it.isRecycled } ?: return null
        val scaled = if (maskBmp.width != docW || maskBmp.height != docH) {
            Bitmap.createScaledBitmap(maskBmp, docW, docH, true)
        } else {
            maskBmp
        }
        val raw = IntArray(docW * docH)
        scaled.getPixels(raw, 0, docW, 0, 0, docW, docH)
        if (scaled !== maskBmp) scaled.recycle()
        val plane = ByteArray(raw.size) { i -> Color.red(raw[i]).toByte() }
        return Triple(docW, docH, plane)
    }

    private fun encodeLayerInfo(entries: List<PsdLayerEntry>): ByteArray {
        val bos = ByteArrayOutputStream()
        val out = DataOutputStream(bos)

        // Negative layer count indicates first alpha channel in merged composite contains transparency data
        out.writeShort(-entries.size)

        // Pre-encode every layer's channel planes so header lengths are exact
        val encodedChannelsPerLayer = entries.map { entry ->
            val channels = mutableListOf<Pair<Int, ByteArray>>()
            val px = entry.pixels
            val pw = px?.width ?: 0
            val ph = px?.height ?: 0
            if (px != null && pw > 0 && ph > 0) {
                val r = ByteArray(px.argb.size)
                val g = ByteArray(px.argb.size)
                val b = ByteArray(px.argb.size)
                val a = ByteArray(px.argb.size)
                for (i in px.argb.indices) {
                    val c = px.argb[i]
                    a[i] = ((c ushr 24) and 0xFF).toByte()
                    r[i] = ((c ushr 16) and 0xFF).toByte()
                    g[i] = ((c ushr 8) and 0xFF).toByte()
                    b[i] = (c and 0xFF).toByte()
                }
                channels.add(-1 to encodePackBitsPlane(a, pw, ph))
                channels.add(0 to encodePackBitsPlane(r, pw, ph))
                channels.add(1 to encodePackBitsPlane(g, pw, ph))
                channels.add(2 to encodePackBitsPlane(b, pw, ph))
            } else {
                val empty = byteArrayOf(0, 0) // compression=0, 0 bytes
                channels.add(-1 to empty)
                channels.add(0 to empty)
                channels.add(1 to empty)
                channels.add(2 to empty)
            }
            val maskPlane = entry.maskPlane
            if (maskPlane != null && entry.maskWidth > 0 && entry.maskHeight > 0) {
                channels.add(-2 to encodePackBitsPlane(maskPlane, entry.maskWidth, entry.maskHeight))
            }
            channels
        }

        // Write Layer Records
        entries.forEachIndexed { idx, entry ->
            val chList = encodedChannelsPerLayer[idx]
            val px = entry.pixels
            out.writeInt(px?.top ?: 0)
            out.writeInt(px?.left ?: 0)
            out.writeInt(px?.bottom ?: 0)
            out.writeInt(px?.right ?: 0)
            out.writeShort(chList.size)
            for ((cid, payload) in chList) {
                out.writeShort(cid)
                out.writeInt(payload.size)
            }
            out.writeBytes("8BIM")
            // Adobe Photoshop requires "norm" in the Layer Record itself; "pass" belongs only inside lsct
            val recordBlendKey = if (entry.blendMode == BlendMode.PASS_THROUGH) "norm" else entry.blendMode.psdKey
            out.writeBytes(recordBlendKey.padEnd(4, ' ').take(4))
            out.writeByte((entry.opacity.coerceIn(0f, 1f) * 255f + 0.5f).toInt().coerceIn(0, 255))
            out.writeByte(if (entry.clipped) 1 else 0)
            out.writeByte(entry.flags)
            out.writeByte(0) // Filler

            val extraBytes = encodeExtraData(entry)
            out.writeInt(extraBytes.size)
            out.write(extraBytes)
        }

        // Write Layer Channel Image Data
        for (chList in encodedChannelsPerLayer) {
            for ((_, payload) in chList) {
                out.write(payload)
            }
        }

        // Pad Layer Info section to 4-byte boundary (satisfies both 2-byte and 4-byte PSD alignment rules)
        val alignPad = (4 - (bos.size() % 4)) % 4
        if (alignPad > 0) {
            out.write(ByteArray(alignPad))
        }
        out.flush()
        return bos.toByteArray()
    }

    private fun encodeExtraData(entry: PsdLayerEntry): ByteArray {
        val bos = ByteArrayOutputStream()
        val out = DataOutputStream(bos)

        // Layer Mask Data
        if (entry.maskPlane != null && entry.maskWidth > 0 && entry.maskHeight > 0) {
            out.writeInt(20)
            out.writeInt(0) // top
            out.writeInt(0) // left
            out.writeInt(entry.maskHeight) // bottom
            out.writeInt(entry.maskWidth)  // right
            out.writeByte(0) // default color (0 = black outside bounds)
            val maskFlags = (if (!entry.maskEnabled) 0x02 else 0) or
                (if (entry.maskInverted) 0x04 else 0)
            out.writeByte(maskFlags)
            out.writeShort(0) // padding
        } else {
            out.writeInt(0)
        }

        // Layer Blending Ranges (empty)
        out.writeInt(0)

        // Pascal layer name (sanitized printable ASCII) padded to multiple of 4 bytes; full Unicode is in luni
        val sanitized = entry.name.take(255).map { ch ->
            if (ch.code in 0x20..0x7E) ch else '?'
        }.joinToString("")
        val asciiName = sanitized.toByteArray(Charsets.US_ASCII)
        out.writeByte(asciiName.size)
        out.write(asciiName)
        val totalNameBytes = 1 + asciiName.size
        val pad = (4 - (totalNameBytes % 4)) % 4
        if (pad > 0) out.write(ByteArray(pad))

        // Additional Layer Information (ALI) 8BIM blocks
        writeAliBlock(out, "luni", encodeUnicodeString(entry.name))

        // Fill opacity (iOpa)
        val fillByte = (entry.fill.coerceIn(0f, 1f) * 255f + 0.5f).toInt().coerceIn(0, 255)
        writeAliBlock(out, "iOpa", byteArrayOf(fillByte.toByte(), 0, 0, 0))

        // Layer protection flags (lspf): bit 0 = alpha lock, bit 1/2/31 = all lock
        var lspf = 0
        if (entry.alphaLock) lspf = lspf or 0x01
        if (entry.locked) lspf = lspf or 0x80000000.toInt() or 0x06
        if (lspf != 0) {
            val lspfBos = ByteArrayOutputStream()
            DataOutputStream(lspfBos).writeInt(lspf)
            writeAliBlock(out, "lspf", lspfBos.toByteArray())
        }

        // Section divider for Groups (lsct)
        if (entry.sectionType in 1..3) {
            val lsctBos = ByteArrayOutputStream()
            val lsctOut = DataOutputStream(lsctBos)
            lsctOut.writeInt(entry.sectionType)
            if (entry.sectionType == 1 || entry.sectionType == 2) {
                lsctOut.writeBytes("8BIM")
                lsctOut.writeBytes(entry.blendMode.psdKey.padEnd(4, ' ').take(4))
                lsctOut.writeInt(0) // subType normal
            }
            writeAliBlock(out, "lsct", lsctBos.toByteArray())
        }

        // Solid Color Fill (SoCo)
        entry.solidColor?.let { argb ->
            writeAliBlock(out, "SoCo", AtnAslWriter.encodeSolidColorBlock(argb))
        }

        // Gradient Fill (GdFl)
        if (entry.gradientColors != null && entry.gradientAngleDeg != null) {
            writeAliBlock(out, "GdFl", AtnAslWriter.encodeGradientFillBlock(entry.gradientColors, entry.gradientAngleDeg))
        }

        // Layer Styles (lfx2)
        if (entry.style.hasAnyActive()) {
            writeAliBlock(out, "lfx2", AtnAslWriter.encodeLfx2Block(entry.style, entry.effectsVisible))
        }

        // KromaType V2 lossless editable text metadata (safe unknown 8BIM tag ignored by Photoshop)
        entry.textState?.let { ts ->
            val jsonBytes = textStateToJson(ts).toString().toByteArray(Charsets.UTF_8)
            writeAliBlock(out, "KrTx", jsonBytes)
        }

        // KromaType V2 layer style metadata (name, id, children expanded state)
        if (entry.appliedStyleName != null || entry.appliedStyleId != null || entry.style.hasAnyActive()) {
            val meta = JSONObject().apply {
                if (entry.appliedStyleId != null) put("appliedStyleId", entry.appliedStyleId)
                if (entry.appliedStyleName != null) put("appliedStyleName", entry.appliedStyleName)
                put("stylesExpanded", entry.stylesExpanded)
            }
            writeAliBlock(out, "KrSt", meta.toString().toByteArray(Charsets.UTF_8))
        }

        out.flush()
        return bos.toByteArray()
    }

    private fun writeAliBlock(out: DataOutputStream, key: String, payload: ByteArray) {
        out.writeBytes("8BIM")
        out.writeBytes(key.padEnd(4, ' ').take(4))
        out.writeInt(payload.size)
        out.write(payload)
        if (payload.size % 2 != 0) {
            out.writeByte(0)
        }
    }

    private fun encodeUnicodeString(s: String): ByteArray {
        val bos = ByteArrayOutputStream()
        val out = DataOutputStream(bos)
        out.writeInt(s.length)
        for (ch in s) out.writeChar(ch.code)
        // Pad to 4-byte boundary (common Photoshop convention for luni)
        val rem = (4 - (bos.size() % 4)) % 4
        if (rem > 0) out.write(ByteArray(rem))
        return bos.toByteArray()
    }

    private fun encodePackBitsPlane(plane: ByteArray, width: Int, height: Int): ByteArray {
        val bos = ByteArrayOutputStream()
        val out = DataOutputStream(bos)
        if (width <= 0 || height <= 0 || plane.isEmpty()) {
            out.writeShort(0)
            out.flush()
            return bos.toByteArray()
        }
        val encodedRows = ArrayList<ByteArray>(height)
        var overflow = false
        for (y in 0 until height) {
            val row = plane.copyOfRange(y * width, (y + 1) * width)
            val enc = encodePackBitsScanline(row)
            if (enc.size > 0xFFFF) {
                overflow = true
                break
            }
            encodedRows.add(enc)
        }
        if (overflow) {
            out.writeShort(0) // Fall back to Raw uncompressed when a scanline exceeds 16-bit byte count
            out.write(plane)
        } else {
            out.writeShort(1) // PackBits RLE
            for (row in encodedRows) {
                out.writeShort(row.size)
            }
            for (row in encodedRows) {
                out.write(row)
            }
        }
        out.flush()
        return bos.toByteArray()
    }

    private fun writePackBitsMergedImage(out: DataOutputStream, planes: List<ByteArray>, width: Int, height: Int) {
        if (width <= 0 || height <= 0 || planes.isEmpty()) {
            out.writeShort(0)
            return
        }
        val allRows = ArrayList<ByteArray>(planes.size * height)
        var overflow = false
        outer@ for (plane in planes) {
            for (y in 0 until height) {
                val row = plane.copyOfRange(y * width, (y + 1) * width)
                val enc = encodePackBitsScanline(row)
                if (enc.size > 0xFFFF) {
                    overflow = true
                    break@outer
                }
                allRows.add(enc)
            }
        }
        if (overflow) {
            out.writeShort(0) // Fall back to Raw uncompressed when a scanline exceeds 16-bit byte count
            for (plane in planes) {
                out.write(plane)
            }
        } else {
            out.writeShort(1) // PackBits RLE
            for (row in allRows) {
                out.writeShort(row.size)
            }
            for (row in allRows) {
                out.write(row)
            }
        }
    }

    private fun encodePackBitsScanline(row: ByteArray): ByteArray {
        if (row.isEmpty()) return ByteArray(0)
        val out = ByteArrayOutputStream(row.size + (row.size / 128) + 2)
        var i = 0
        while (i < row.size) {
            // Count run of identical bytes
            var runLen = 1
            while (i + runLen < row.size && runLen < 128 && row[i + runLen] == row[i]) {
                runLen++
            }
            if (runLen >= 3) {
                out.write((257 - runLen) and 0xFF) // -(runLen - 1) as unsigned byte
                out.write(row[i].toInt() and 0xFF)
                i += runLen
            } else {
                val litStart = i
                var litLen = 0
                while (i < row.size && litLen < 128) {
                    var aheadRun = 1
                    while (i + aheadRun < row.size && aheadRun < 3 && row[i + aheadRun] == row[i]) {
                        aheadRun++
                    }
                    if (aheadRun >= 3 && litLen > 0) break
                    i++
                    litLen++
                }
                out.write((litLen - 1) and 0xFF)
                out.write(row, litStart, litLen)
            }
        }
        return out.toByteArray()
    }

    fun textStateToJson(ts: TextBoxState): JSONObject = JSONObject().apply {
        put("id", ts.id)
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
        put("activeTab", ts.activeTab.name)
    }

    fun textStateFromJson(obj: JSONObject): TextBoxState = TextBoxState(
        id = obj.optString("id", UUID.randomUUID().toString()),
        text = obj.optString("text", ""),
        centerNormX = obj.optDouble("centerNormX", 0.5).toFloat(),
        centerNormY = obj.optDouble("centerNormY", 0.42).toFloat(),
        boxWidthNorm = obj.optDouble("boxWidthNorm", 0.46).toFloat(),
        boxHeightNorm = obj.optDouble("boxHeightNorm", 0.0).toFloat(),
        rotationDeg = obj.optDouble("rotationDeg", 0.0).toFloat(),
        scaleX = obj.optDouble("scaleX", 1.0).toFloat(),
        scaleY = obj.optDouble("scaleY", 1.0).toFloat(),
        lockAspectRatio = obj.optBoolean("lockAspectRatio", true),
        opacity = obj.optDouble("opacity", 1.0).toFloat(),
        visible = obj.optBoolean("visible", true),
        fontOption = runCatching { TextFontOption.valueOf(obj.optString("fontOption", "SANS_BOLD")) }
            .getOrDefault(TextFontOption.SANS_BOLD),
        customFontId = obj.optString("customFontId", "").ifBlank { null },
        customFontName = obj.optString("customFontName", "").ifBlank { null },
        fontWeight = obj.optInt("fontWeight", 700),
        bold = obj.optBoolean("bold", false),
        italic = obj.optBoolean("italic", false),
        underline = obj.optBoolean("underline", false),
        strikethrough = obj.optBoolean("strikethrough", false),
        align = runCatching { TextAlignMode.valueOf(obj.optString("align", "CENTER")) }
            .getOrDefault(TextAlignMode.CENTER),
        orientation = runCatching { TextOrientation.valueOf(obj.optString("orientation", "HORIZONTAL")) }
            .getOrDefault(TextOrientation.HORIZONTAL),
        fontSizePx = obj.optDouble("fontSizePx", 64.0).toFloat(),
        textColor = obj.optInt("textColor", 0xFF111214.toInt()),
        strokeWidthPx = obj.optDouble("strokeWidthPx", 0.0).toFloat(),
        strokeColor = obj.optInt("strokeColor", 0xFFFFFFFF.toInt()),
        shadowEnabled = obj.optBoolean("shadowEnabled", false),
        shadowColor = obj.optInt("shadowColor", 0x99000000.toInt()),
        shadowBlurPx = obj.optDouble("shadowBlurPx", 8.0).toFloat(),
        shadowOffsetX = obj.optDouble("shadowOffsetX", 4.0).toFloat(),
        shadowOffsetY = obj.optDouble("shadowOffsetY", 5.0).toFloat(),
        bgEnabled = obj.optBoolean("bgEnabled", false),
        bgColor = obj.optInt("bgColor", 0xFFFFFFFF.toInt()),
        bgAlpha = obj.optDouble("bgAlpha", 0.96).toFloat(),
        bgCornerRadiusPx = obj.optDouble("bgCornerRadiusPx", 26.0).toFloat(),
        bgPaddingPx = obj.optDouble("bgPaddingPx", 24.0).toFloat(),
        bgBorderWidthPx = obj.optDouble("bgBorderWidthPx", 0.0).toFloat(),
        bgBorderColor = obj.optInt("bgBorderColor", 0xFF111214.toInt()),
        letterSpacing = obj.optDouble("letterSpacing", 0.0).toFloat(),
        lineHeightMul = obj.optDouble("lineHeightMul", 1.15).toFloat(),
        paragraphSpacingPx = obj.optDouble("paragraphSpacingPx", 0.0).toFloat(),
        activeTab = runCatching { TextPanelTab.valueOf(obj.optString("activeTab", "TEXT")) }
            .getOrDefault(TextPanelTab.TEXT)
    )
}
