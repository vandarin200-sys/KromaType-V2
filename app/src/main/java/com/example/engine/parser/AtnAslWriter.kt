package com.example.engine.parser

import com.example.engine.model.ActionOp
import com.example.engine.model.ActionSet
import com.example.engine.model.ActionStep
import com.example.engine.model.BinaryExportReport
import com.example.engine.model.BlendMode
import com.example.engine.model.ImportedLayerStyle
import com.example.engine.model.LayerStyleSpec
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream

/**
 * Genuine binary Adobe Photoshop Action (.atn v16) and Layer Style (.asl 8BSL) writers.
 * Only writes operations and descriptors whose binary format is accurately represented —
 * never fakes an .atn or .asl by renaming JSON. Unsupported steps are honestly reported.
 */
object AtnAslWriter {

    // ------------------------------------------------------------------
    // ATN v16 BINARY WRITER
    // ------------------------------------------------------------------
    fun exportAtn(setName: String, actions: List<ActionSet>): BinaryExportReport {
        val bos = ByteArrayOutputStream()
        val out = DataOutputStream(bos)
        val skipped = mutableListOf<String>()
        var exportedSteps = 0

        out.writeInt(16) // ATN v16
        writeUnicode(out, setName.ifBlank { "KromaType V2 Set" })
        out.writeByte(1) // expanded

        val encodableActions = actions.map { action ->
            val pairs = action.steps.mapNotNull { step ->
                val encoded = encodeStep(step)
                if (encoded == null) {
                    skipped.add("${action.name} → ${step.name}")
                    null
                } else {
                    exportedSteps++
                    step to encoded
                }
            }
            action to pairs
        }.filter { it.second.isNotEmpty() }

        out.writeInt(encodableActions.size)
        for ((action, pairs) in encodableActions) {
            out.writeShort(0) // function key index
            out.writeByte(0)  // shift
            out.writeByte(0)  // command
            out.writeShort(0) // color index
            writeUnicode(out, action.name.ifBlank { "Action" })
            out.writeByte(if (action.expanded) 1 else 0)
            out.writeInt(pairs.size)

            for ((step, encoded) in pairs) {
                out.writeByte(0) // expanded
                out.writeByte(if (step.enabled) 1 else 0)
                out.writeByte(if (step.withDialog) 1 else 0)
                out.writeByte(if (step.withDialog) 1 else 0) // dialogOptions
                out.writeBytes("long")
                out.writeBytes(encoded.eventId.padEnd(4, ' ').take(4))
                val nameBytes = step.name.take(128).ifBlank { encoded.eventId }.toByteArray(Charsets.ISO_8859_1)
                out.writeInt(nameBytes.size)
                out.write(nameBytes)
                if (encoded.descriptorBytes != null) {
                    out.writeInt(-1)
                    out.write(encoded.descriptorBytes)
                } else {
                    out.writeInt(0)
                }
            }
        }

        return BinaryExportReport(
            bytes = bos.toByteArray(),
            exportedCount = exportedSteps,
            skippedItems = skipped,
            formatLabel = "ATN v16"
        )
    }

    private data class EncodedStep(val eventId: String, val descriptorBytes: ByteArray?)

    private fun encodeStep(step: ActionStep): EncodedStep? = when (val op = step.op) {
        is ActionOp.AddExposure -> EncodedStep(
            eventId = "ExpA",
            descriptorBytes = buildDescriptor(step.name, "ExpA") { d ->
                d.writeInt(1)
                writeId(d, "Exps"); d.writeBytes("doub"); d.writeDouble(op.ev.toDouble())
            }
        )
        is ActionOp.AddContrast -> EncodedStep(
            eventId = "BrgC",
            descriptorBytes = buildDescriptor(step.name, "BrgC") { d ->
                d.writeInt(2)
                writeId(d, "Brgh"); d.writeBytes("long"); d.writeInt(0)
                writeId(d, "Cntr"); d.writeBytes("long"); d.writeInt((op.delta * 100f).toInt())
            }
        )
        is ActionOp.SetSaturation -> EncodedStep(
            eventId = "HStr",
            descriptorBytes = buildDescriptor(step.name, "HStr") { d ->
                d.writeInt(1)
                writeId(d, "Strt"); d.writeBytes("long"); d.writeInt((op.sat * 100f).toInt())
            }
        )
        is ActionOp.HueSaturationAdjust -> EncodedStep(
            eventId = "HStr",
            descriptorBytes = buildDescriptor(step.name, "HStr") { d ->
                d.writeInt(3)
                writeId(d, "H   "); d.writeBytes("long"); d.writeInt(op.hueDeg.toInt())
                writeId(d, "Strt"); d.writeBytes("long"); d.writeInt((op.saturation * 100f).toInt())
                writeId(d, "Lght"); d.writeBytes("long"); d.writeInt((op.lightness * 100f).toInt())
            }
        )
        is ActionOp.SetVibrance -> EncodedStep(
            eventId = "Vib ",
            descriptorBytes = buildDescriptor(step.name, "Vib ") { d ->
                d.writeInt(1)
                writeId(d, "Vib "); d.writeBytes("long"); d.writeInt((op.vibrance * 100f).toInt())
            }
        )
        is ActionOp.LevelsAdjust -> EncodedStep(
            eventId = "Lvls",
            descriptorBytes = buildDescriptor(step.name, "Lvls") { d ->
                d.writeInt(1)
                writeId(d, "Gmm "); d.writeBytes("doub"); d.writeDouble(op.gamma.toDouble())
            }
        )
        is ActionOp.AddGrain -> EncodedStep(
            eventId = "AdNs",
            descriptorBytes = buildDescriptor(step.name, "AdNs") { d ->
                d.writeInt(1)
                writeId(d, "Nose"); d.writeBytes("UntF"); d.writeBytes("#Prc"); d.writeDouble((op.amount * 100f).toDouble())
            }
        )
        is ActionOp.AddVignette -> EncodedStep(
            eventId = "Vgnt",
            descriptorBytes = buildDescriptor(step.name, "Vgnt") { d ->
                d.writeInt(1)
                writeId(d, "Amnt"); d.writeBytes("UntF"); d.writeBytes("#Prc"); d.writeDouble((op.amount * 100f).toDouble())
            }
        )
        is ActionOp.ApplyBlackAndWhite -> EncodedStep("BlWh", null)
        is ActionOp.SetInvert -> EncodedStep("Invr", null)
        is ActionOp.DuplicateLayer -> EncodedStep("Dplc", null)
        is ActionOp.FlipLayer -> EncodedStep(if (op.horizontal) "FlpH" else "FlpV", null)
        is ActionOp.MergeDown -> EncodedStep("Mrg2", null)
        is ActionOp.AddBlankLayer -> EncodedStep("Mk  ", null)
        is ActionOp.SetLayerOpacity -> EncodedStep(
            eventId = "setd",
            descriptorBytes = buildDescriptor("Set", "setd") { d ->
                d.writeInt(1)
                writeId(d, "T   "); d.writeBytes("Objc")
                writeUnicode(d, ""); writeId(d, "Lyr ")
                d.writeInt(1)
                writeId(d, "Opct"); d.writeBytes("UntF"); d.writeBytes("#Prc"); d.writeDouble((op.opacity * 100f).toDouble())
            }
        )
        is ActionOp.SetTopBlendMode -> EncodedStep(
            eventId = "setd",
            descriptorBytes = buildDescriptor("Set", "setd") { d ->
                d.writeInt(1)
                writeId(d, "T   "); d.writeBytes("Objc")
                writeUnicode(d, ""); writeId(d, "Lyr ")
                d.writeInt(2)
                writeId(d, "Md  "); d.writeBytes("enum"); writeId(d, "BlnM"); writeId(d, adobeBlendEnum(op.mode))
                writeId(d, "Opct"); d.writeBytes("UntF"); d.writeBytes("#Prc"); d.writeDouble((op.opacity * 100f).toDouble())
            }
        )
        is ActionOp.ApplyCurves -> {
            val pts = op.rgb
            if (pts != null && pts.size >= 2) {
                EncodedStep(
                    eventId = "Crvs",
                    descriptorBytes = buildDescriptor(step.name, "Crvs") { d ->
                        d.writeInt(1)
                        writeId(d, "Crv "); d.writeBytes("VlLs"); d.writeInt(pts.size)
                        pts.forEach { pt ->
                            d.writeBytes("Objc"); writeUnicode(d, ""); writeId(d, "Pnt ")
                            d.writeInt(2)
                            writeId(d, "Hrzn"); d.writeBytes("doub"); d.writeDouble((pt.x * 255f).toDouble())
                            writeId(d, "Vrtc"); d.writeBytes("doub"); d.writeDouble((pt.y * 255f).toDouble())
                        }
                    }
                )
            } else {
                EncodedStep("Crvs", null)
            }
        }
        is ActionOp.ApplySCurve -> EncodedStep("Crvs", null)
        is ActionOp.ApplyLayerStyle -> EncodedStep(
            eventId = "setd",
            descriptorBytes = buildDescriptor(op.styleName, "setd") { d ->
                d.writeInt(1)
                writeId(d, "Lefx"); d.writeBytes("Objc")
                writeLefxBody(d, op.spec)
            }
        )
        is ActionOp.Sharpen -> EncodedStep(
            eventId = "Usm ",
            descriptorBytes = buildDescriptor(step.name, "Usm ") { d ->
                d.writeInt(1)
                writeId(d, "Amnt"); d.writeBytes("UntF"); d.writeBytes("#Prc"); d.writeDouble((op.amount * 300f).toDouble())
            }
        )
        is ActionOp.UnsupportedAdobeStep -> null
        else -> null
    }

    // ------------------------------------------------------------------
    // ASL 8BSL BINARY WRITER
    // ------------------------------------------------------------------
    fun exportAsl(styles: List<ImportedLayerStyle>): BinaryExportReport {
        val bos = ByteArrayOutputStream()
        val out = DataOutputStream(bos)
        out.writeShort(2) // ASL v2
        out.writeBytes("8BSL")
        out.writeShort(3) // subVersion 3
        out.writeInt(0)   // patternLen
        out.writeInt(styles.size)

        for (style in styles) {
            val eb = ByteArrayOutputStream()
            val d = DataOutputStream(eb)
            d.writeInt(16) // descriptor version
            writeUnicode(d, style.name)
            writeId(d, "null")
            d.writeInt(2) // Nm   + Lefx
            writeId(d, "Nm  "); d.writeBytes("TEXT"); writeUnicode(d, style.name)
            writeId(d, "Lefx"); d.writeBytes("Objc")
            writeLefxBody(d, style.spec)
            val entryBytes = eb.toByteArray()
            out.writeInt(entryBytes.size)
            out.write(entryBytes)
        }

        return BinaryExportReport(
            bytes = bos.toByteArray(),
            exportedCount = styles.size,
            skippedItems = emptyList(),
            formatLabel = "ASL (8BSL)"
        )
    }

    /** Encodes a PSD Additional Layer Info `lfx2` block (Object Effects v0 + Descriptor v16 + Lefx). */
    fun encodeLfx2Block(spec: LayerStyleSpec, masterFxVisible: Boolean = true): ByteArray {
        val bos = ByteArrayOutputStream()
        val out = DataOutputStream(bos)
        out.writeInt(0)  // Object effects version
        out.writeInt(16) // Descriptor version
        writeLefxBody(out, spec, masterFxVisible)
        return bos.toByteArray()
    }

    /** Encodes a PSD `SoCo` (Solid Color Fill) ActionDescriptor payload. */
    fun encodeSolidColorBlock(argb: Int): ByteArray {
        val bos = ByteArrayOutputStream()
        val out = DataOutputStream(bos)
        out.writeInt(16)
        writeUnicode(out, "")
        writeId(out, "solidColorLayer")
        out.writeInt(1)
        writeRgb(out, "Clr ", argb)
        return bos.toByteArray()
    }

    /** Encodes a PSD `GdFl` (Gradient Fill) ActionDescriptor payload compliant with Adobe Photoshop. */
    fun encodeGradientFillBlock(colors: IntArray, angleDeg: Float): ByteArray {
        val bos = ByteArrayOutputStream()
        val o = DataOutputStream(bos)
        val safeCols = if (colors.size >= 2) colors else intArrayOf(0xFF16191E.toInt(), 0xFFD99B26.toInt())
        o.writeInt(16)
        writeUnicode(o, "")
        writeId(o, "gradientLayer")
        o.writeInt(3)
        writeAngle(o, "Angl", angleDeg.toDouble())
        writeEnum(o, "Type", "GrdT", "Lnr ")
        writeCompleteGradient(o, safeCols)
        return bos.toByteArray()
    }

    private fun writeCompleteGradient(o: DataOutputStream, colors: IntArray) {
        val safeCols = if (colors.size >= 2) colors else intArrayOf(0xFF000000.toInt(), 0xFFFFFFFF.toInt())
        writeId(o, "Grad"); o.writeBytes("Objc"); writeUnicode(o, "Gradient"); writeId(o, "Grdn")
        o.writeInt(5)
        writeId(o, "Nm  "); o.writeBytes("TEXT"); writeUnicode(o, "Custom")
        writeEnum(o, "GrdF", "GrdF", "CstS")
        writeId(o, "Intr"); o.writeBytes("doub"); o.writeDouble(4096.0)
        writeId(o, "Clrs"); o.writeBytes("VlLs"); o.writeInt(safeCols.size)
        safeCols.forEachIndexed { idx, col ->
            o.writeBytes("Objc"); writeUnicode(o, ""); writeId(o, "Clrt")
            o.writeInt(4)
            writeRgb(o, "Clr ", col)
            writeEnum(o, "Type", "Clry", "UsrS")
            writeId(o, "Lctn"); o.writeBytes("long"); o.writeInt((idx * 4096) / (safeCols.size - 1).coerceAtLeast(1))
            writeId(o, "Mdpn"); o.writeBytes("long"); o.writeInt(50)
        }
        writeId(o, "Trns"); o.writeBytes("VlLs"); o.writeInt(2)
        // Start transparency stop
        o.writeBytes("Objc"); writeUnicode(o, ""); writeId(o, "TrnS")
        o.writeInt(3)
        writePercent(o, "Opct", 100.0)
        writeId(o, "Lctn"); o.writeBytes("long"); o.writeInt(0)
        writeId(o, "Mdpn"); o.writeBytes("long"); o.writeInt(50)
        // End transparency stop
        o.writeBytes("Objc"); writeUnicode(o, ""); writeId(o, "TrnS")
        o.writeInt(3)
        writePercent(o, "Opct", 100.0)
        writeId(o, "Lctn"); o.writeBytes("long"); o.writeInt(4096)
        writeId(o, "Mdpn"); o.writeBytes("long"); o.writeInt(50)
    }

    private fun writeLefxBody(d: DataOutputStream, spec: LayerStyleSpec, masterFxVisible: Boolean = true) {
        writeUnicode(d, "LayerFX")
        writeId(d, "Lefx")

        val writers = mutableListOf<(DataOutputStream) -> Unit>()
        writers.add { o -> writePercent(o, "Scl ", 100.0) }
        writers.add { o -> writeBool(o, "masterFXSwitch", masterFxVisible) }
        writers.add { o -> writeAngle(o, "gagl", spec.globalLightAngleDeg.toDouble()) }
        if (spec.dropShadowEnabled) writers.add { o ->
            writeId(o, "DrSh"); o.writeBytes("Objc"); writeUnicode(o, ""); writeId(o, "DrSh")
            o.writeInt(10)
            writeBool(o, "enab", true)
            writeBool(o, "present", true)
            writeEnum(o, "Md  ", "BlnM", adobeBlendEnum(spec.dropShadowBlend))
            writeRgb(o, "Clr ", spec.dropShadowColor)
            writePercent(o, "Opct", spec.dropShadowOpacity * 100.0)
            writeBool(o, "uglg", false)
            writeAngle(o, "lagl", spec.dropShadowAngleDeg.toDouble())
            writePixels(o, "Dstn", spec.dropShadowDistancePx.toDouble())
            writePercent(o, "Ckmt", spec.dropShadowSpread * 100.0)
            writePixels(o, "blur", spec.dropShadowBlurPx.toDouble())
        }
        if (spec.innerShadowEnabled) writers.add { o ->
            writeId(o, "IrSh"); o.writeBytes("Objc"); writeUnicode(o, ""); writeId(o, "IrSh")
            o.writeInt(9)
            writeBool(o, "enab", true)
            writeBool(o, "present", true)
            writeEnum(o, "Md  ", "BlnM", adobeBlendEnum(spec.innerShadowBlend))
            writeRgb(o, "Clr ", spec.innerShadowColor)
            writePercent(o, "Opct", spec.innerShadowOpacity * 100.0)
            writeBool(o, "uglg", false)
            writeAngle(o, "lagl", spec.innerShadowAngleDeg.toDouble())
            writePixels(o, "Dstn", spec.innerShadowDistancePx.toDouble())
            writePixels(o, "blur", spec.innerShadowBlurPx.toDouble())
        }
        if (spec.outerGlowEnabled) writers.add { o ->
            writeId(o, "OrGl"); o.writeBytes("Objc"); writeUnicode(o, ""); writeId(o, "OrGl")
            o.writeInt(7)
            writeBool(o, "enab", true)
            writeBool(o, "present", true)
            writeEnum(o, "Md  ", "BlnM", adobeBlendEnum(spec.outerGlowBlend))
            writeRgb(o, "Clr ", spec.outerGlowColor)
            writePercent(o, "Opct", spec.outerGlowOpacity * 100.0)
            writePercent(o, "Ckmt", spec.outerGlowSpread * 100.0)
            writePixels(o, "blur", spec.outerGlowBlurPx.toDouble())
        }
        if (spec.innerGlowEnabled) writers.add { o ->
            writeId(o, "IrGl"); o.writeBytes("Objc"); writeUnicode(o, ""); writeId(o, "IrGl")
            o.writeInt(6)
            writeBool(o, "enab", true)
            writeBool(o, "present", true)
            writeEnum(o, "Md  ", "BlnM", adobeBlendEnum(spec.innerGlowBlend))
            writeRgb(o, "Clr ", spec.innerGlowColor)
            writePercent(o, "Opct", spec.innerGlowOpacity * 100.0)
            writePixels(o, "blur", spec.innerGlowBlurPx.toDouble())
        }
        if (spec.colorOverlayEnabled) writers.add { o ->
            writeId(o, "SoFi"); o.writeBytes("Objc"); writeUnicode(o, ""); writeId(o, "SoFi")
            o.writeInt(5)
            writeBool(o, "enab", true)
            writeBool(o, "present", true)
            writeEnum(o, "Md  ", "BlnM", adobeBlendEnum(spec.colorOverlayBlend))
            writeRgb(o, "Clr ", spec.colorOverlayColor)
            writePercent(o, "Opct", spec.colorOverlayOpacity * 100.0)
        }
        if (spec.gradientOverlayEnabled) writers.add { o ->
            writeId(o, "GrFl"); o.writeBytes("Objc"); writeUnicode(o, ""); writeId(o, "GrFl")
            o.writeInt(7)
            writeBool(o, "enab", true)
            writeBool(o, "present", true)
            writeEnum(o, "Md  ", "BlnM", adobeBlendEnum(spec.gradientOverlayBlend))
            writePercent(o, "Opct", spec.gradientOverlayOpacity * 100.0)
            writeEnum(o, "Type", "GrdT", "Lnr ")
            writeAngle(o, "Angl", spec.gradientOverlayAngleDeg.toDouble())
            val cols = if (spec.gradientOverlayColorStops.size >= 2) spec.gradientOverlayColorStops.map { it.color }.toIntArray()
            else spec.gradientOverlayColors
            writeCompleteGradient(o, cols)
        }
        if (spec.satinEnabled) writers.add { o ->
            writeId(o, "ChFX"); o.writeBytes("Objc"); writeUnicode(o, ""); writeId(o, "ChFX")
            o.writeInt(7)
            writeBool(o, "enab", true)
            writeBool(o, "present", true)
            writeEnum(o, "Md  ", "BlnM", adobeBlendEnum(spec.satinBlend))
            writeRgb(o, "Clr ", spec.satinColor)
            writePercent(o, "Opct", spec.satinOpacity * 100.0)
            writeAngle(o, "lagl", spec.satinAngleDeg.toDouble())
            writePixels(o, "Dstn", spec.satinDistancePx.toDouble())
        }
        if (spec.strokeEnabled) writers.add { o ->
            writeId(o, "FrFX"); o.writeBytes("Objc"); writeUnicode(o, ""); writeId(o, "FrFX")
            o.writeInt(9)
            writeBool(o, "enab", true)
            writeBool(o, "present", true)
            writeEnum(o, "Styl", "FStl", spec.strokePosition.id)
            writeEnum(o, "PntT", "FrFl", "SClr")
            writeEnum(o, "Md  ", "BlnM", adobeBlendEnum(spec.strokeBlend))
            writePercent(o, "Opct", spec.strokeOpacity * 100.0)
            writePixels(o, "Sz  ", spec.strokeWidthPx.toDouble())
            writeRgb(o, "Clr ", spec.strokeColor)
            writeBool(o, "overprint", false)
        }
        if (spec.bevelEmbossDeclared) writers.add { o ->
            writeId(o, "ebbl"); o.writeBytes("Objc"); writeUnicode(o, ""); writeId(o, "ebbl")
            o.writeInt(13)
            writeBool(o, "enab", true)
            writeBool(o, "present", true)
            writeEnum(o, "hglM", "BlnM", "Scrn")
            writeRgb(o, "hglC", 0xFFFFFFFF.toInt())
            writePercent(o, "hglO", spec.bevelHighlightOpacity * 100.0)
            writeEnum(o, "sdwM", "BlnM", "Mltp")
            writeRgb(o, "sdwC", 0xFF000000.toInt())
            writePercent(o, "sdwO", spec.bevelShadowOpacity * 100.0)
            writeEnum(o, "bvlT", "bvlT", "SfBL")
            writeEnum(o, "bvlS", "BESl", "InrB")
            writePercent(o, "dpth", spec.bevelDepth * 200.0)
            writePixels(o, "blur", spec.bevelSizePx.toDouble())
            writeAngle(o, "lagl", spec.bevelAngleDeg.toDouble())
        }

        d.writeInt(writers.size)
        writers.forEach { it(d) }
    }

    private fun buildDescriptor(name: String, classId: String, body: (DataOutputStream) -> Unit): ByteArray {
        val b = ByteArrayOutputStream()
        val d = DataOutputStream(b)
        writeUnicode(d, name)
        writeId(d, classId)
        body(d)
        return b.toByteArray()
    }

    private fun writeUnicode(out: DataOutputStream, s: String) {
        // Adobe Photoshop descriptors use null-terminated UTF-16BE Unicode strings
        out.writeInt(s.length + 1)
        for (ch in s) out.writeChar(ch.code)
        out.writeChar(0)
    }

    private fun writePascal(out: DataOutputStream, s: String) {
        val bytes = s.take(255).toByteArray(Charsets.ISO_8859_1)
        out.writeByte(bytes.size)
        out.write(bytes)
    }

    private fun writeId(out: DataOutputStream, id: String) {
        if (id.length <= 4) {
            out.writeInt(0)
            out.writeBytes(id.padEnd(4, ' '))
        } else {
            val bytes = id.toByteArray(Charsets.ISO_8859_1)
            out.writeInt(bytes.size)
            out.write(bytes)
        }
    }

    private fun writeBool(out: DataOutputStream, key: String, v: Boolean) {
        writeId(out, key); out.writeBytes("bool"); out.writeByte(if (v) 1 else 0)
    }

    private fun writeEnum(out: DataOutputStream, key: String, typeId: String, valueId: String) {
        writeId(out, key); out.writeBytes("enum"); writeId(out, typeId); writeId(out, valueId)
    }

    private fun writePercent(out: DataOutputStream, key: String, value: Double) {
        writeId(out, key); out.writeBytes("UntF"); out.writeBytes("#Prc"); out.writeDouble(value)
    }

    private fun writePixels(out: DataOutputStream, key: String, value: Double) {
        writeId(out, key); out.writeBytes("UntF"); out.writeBytes("#Pxl"); out.writeDouble(value)
    }

    private fun writeAngle(out: DataOutputStream, key: String, degrees: Double) {
        writeId(out, key); out.writeBytes("UntF"); out.writeBytes("#Ang"); out.writeDouble(degrees)
    }

    private fun writeDouble(out: DataOutputStream, key: String, value: Double) {
        writeId(out, key); out.writeBytes("doub"); out.writeDouble(value)
    }

    private fun writeRgb(out: DataOutputStream, key: String, argb: Int) {
        val r = (argb ushr 16) and 0xFF
        val g = (argb ushr 8) and 0xFF
        val b = argb and 0xFF
        writeId(out, key); out.writeBytes("Objc"); writeUnicode(out, ""); writeId(out, "RGBC")
        out.writeInt(3)
        writeId(out, "Rd  "); out.writeBytes("doub"); out.writeDouble(r.toDouble())
        writeId(out, "Grn "); out.writeBytes("doub"); out.writeDouble(g.toDouble())
        writeId(out, "Bl  "); out.writeBytes("doub"); out.writeDouble(b.toDouble())
    }

    fun adobeBlendEnum(mode: BlendMode): String = when (mode) {
        BlendMode.NORMAL, BlendMode.PASS_THROUGH -> "Nrml"
        BlendMode.DISSOLVE -> "Dslv"
        BlendMode.DARKEN -> "Drkn"
        BlendMode.MULTIPLY -> "Mltp"
        BlendMode.COLOR_BURN -> "CBrn"
        BlendMode.LINEAR_BURN -> "linearBurn"
        BlendMode.DARKER_COLOR -> "darkerColor"
        BlendMode.LIGHTEN -> "Lghn"
        BlendMode.SCREEN -> "Scrn"
        BlendMode.COLOR_DODGE -> "CDdg"
        BlendMode.LINEAR_DODGE -> "linearDodge"
        BlendMode.LIGHTER_COLOR -> "lighterColor"
        BlendMode.OVERLAY -> "Ovrl"
        BlendMode.SOFT_LIGHT -> "SftL"
        BlendMode.HARD_LIGHT -> "HrdL"
        BlendMode.VIVID_LIGHT -> "vividLight"
        BlendMode.LINEAR_LIGHT -> "linearLight"
        BlendMode.PIN_LIGHT -> "pinLight"
        BlendMode.HARD_MIX -> "hardMix"
        BlendMode.DIFFERENCE -> "Dfrn"
        BlendMode.EXCLUSION -> "Xclu"
        BlendMode.SUBTRACT -> "blendSubtraction"
        BlendMode.DIVIDE -> "blendDivide"
        BlendMode.HUE -> "H   "
        BlendMode.SATURATION -> "Strt"
        BlendMode.COLOR -> "Clr "
        BlendMode.LUMINOSITY -> "Lmns"
    }
}
