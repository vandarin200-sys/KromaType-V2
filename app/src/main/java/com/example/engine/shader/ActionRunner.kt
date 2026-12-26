package com.example.engine.shader

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import com.example.engine.model.ActionOp
import com.example.engine.model.ActionPlaybackReport
import com.example.engine.model.ActionSet
import com.example.engine.model.ActionStep
import com.example.engine.model.ActionStepStatus
import com.example.engine.model.AdjustmentParams
import com.example.engine.model.CanvasSelection
import com.example.engine.model.CompatibilityTier
import com.example.engine.model.CurvePoint
import com.example.engine.model.FallbackNotice
import com.example.engine.model.KromaDocument
import com.example.engine.model.LayerKind
import com.example.engine.model.LayerNode
import com.example.engine.model.SelectionShape
import com.example.engine.model.TextBoxState
import com.example.engine.retouch.PatchRemoveEngine
import com.example.engine.retouch.SelectionEngine
import java.util.ArrayDeque
import java.util.UUID
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Deterministic Photoshop Action (.atn) execution engine.
 * Supports Play Step, Play From Selected Step, Play Action, Play Entire Set,
 * Stop/Cancel signaling, safe target layer resolution, non-silent error reporting,
 * and complete execution diagnostics via ActionPlaybackReport.
 */
object ActionRunner {

    @Volatile
    var cancelRequested: Boolean = false

    data class RunResult(
        val document: KromaDocument,
        val updatedSet: ActionSet,
        val report: ActionPlaybackReport,
        val updatedSelection: CanvasSelection? = null,
        val selectionChanged: Boolean = false
    )

    fun executeSingleStep(
        doc: KromaDocument,
        set: ActionSet,
        stepId: String,
        activeLayerId: String? = null,
        initialSelection: CanvasSelection? = null
    ): RunResult {
        cancelRequested = false
        val targetStep = set.steps.firstOrNull { it.id == stepId }
            ?: return RunResult(
                doc, set,
                ActionPlaybackReport(
                    actionName = set.name,
                    totalSteps = set.steps.size,
                    executedSteps = emptyList(),
                    skippedSteps = emptyList(),
                    pendingSteps = emptyList(),
                    failedStepName = "Langkah tidak ditemukan",
                    failureReason = "ID langkah tidak tersedia pada action '${set.name}'."
                )
            )
        var currentDoc = doc
        var sel: CanvasSelection? = initialSelection
        var selChanged = false
        val executed = mutableListOf<String>()
        val skipped = mutableListOf<String>()
        var failName: String? = null
        var failReason: String? = null
        var totalMs = 0L
        val ctx = buildExecutionContext(doc, activeLayerId, initialSelection)

        val updatedSteps = set.steps.map { step ->
            if (step.id != stepId) step else {
                val res = runStepSafe(currentDoc, step, activeLayerId, ctx)
                currentDoc = res.doc
                totalMs += res.step.lastDurationMs
                if (res.selectionChanged) {
                    sel = res.selection
                    selChanged = true
                }
                when (res.step.status) {
                    ActionStepStatus.EXECUTED, ActionStepStatus.EMULATED -> executed.add(res.step.name)
                    ActionStepStatus.SKIPPED_FALLBACK -> skipped.add(res.step.name)
                    ActionStepStatus.ERROR -> {
                        failName = res.step.name
                        failReason = res.step.lastError ?: "Gagal menjalankan langkah."
                    }
                    else -> Unit
                }
                res.step
            }
        }
        return RunResult(
            document = currentDoc,
            updatedSet = set.copy(steps = updatedSteps),
            report = ActionPlaybackReport(
                actionName = set.name,
                totalSteps = 1,
                executedSteps = executed,
                skippedSteps = skipped,
                pendingSteps = emptyList(),
                failedStepName = failName,
                failureReason = failReason,
                totalDurationMs = totalMs
            ),
            updatedSelection = sel,
            selectionChanged = selChanged
        )
    }

    fun executeSet(
        doc: KromaDocument,
        set: ActionSet,
        fromStepId: String? = null,
        activeLayerId: String? = null,
        initialSelection: CanvasSelection? = null,
        onProgress: ((currentIdx: Int, total: Int, stepName: String) -> Unit)? = null
    ): RunResult {
        cancelRequested = false
        val startIndex = if (fromStepId != null) set.steps.indexOfFirst { it.id == fromStepId }.coerceAtLeast(0) else 0
        var currentDoc = doc
        var sel: CanvasSelection? = initialSelection
        var selChanged = false
        val executed = mutableListOf<String>()
        val skipped = mutableListOf<String>()
        val pending = mutableListOf<String>()
        var failName: String? = null
        var failReason: String? = null
        var stoppedEarly = false
        var totalMs = 0L
        val ctx = buildExecutionContext(doc, activeLayerId, initialSelection)

        val updatedSteps = set.steps.mapIndexed { idx, step ->
            when {
                idx < startIndex -> step
                !step.enabled -> step.copy(status = ActionStepStatus.IDLE, lastDurationMs = 0L, lastError = null)
                stoppedEarly || failName != null -> {
                    pending.add(step.name)
                    step.copy(status = ActionStepStatus.IDLE)
                }
                cancelRequested -> {
                    stoppedEarly = true
                    pending.add(step.name)
                    step.copy(status = ActionStepStatus.IDLE)
                }
                else -> {
                    onProgress?.invoke(idx + 1, set.steps.size, step.name)
                    val res = runStepSafe(currentDoc, step, activeLayerId, ctx)
                    currentDoc = res.doc
                    totalMs += res.step.lastDurationMs
                    if (res.selectionChanged) {
                        sel = res.selection
                        selChanged = true
                    }
                    when (res.step.status) {
                        ActionStepStatus.EXECUTED, ActionStepStatus.EMULATED -> executed.add(res.step.name)
                        ActionStepStatus.SKIPPED_FALLBACK -> skipped.add(res.step.name)
                        ActionStepStatus.ERROR -> {
                            failName = res.step.name
                            failReason = res.step.lastError ?: "Operasi gagal."
                        }
                        else -> Unit
                    }
                    res.step
                }
            }
        }

        return RunResult(
            document = currentDoc,
            updatedSet = set.copy(steps = updatedSteps),
            report = ActionPlaybackReport(
                actionName = set.name,
                totalSteps = (set.steps.size - startIndex).coerceAtLeast(0),
                executedSteps = executed,
                skippedSteps = skipped,
                pendingSteps = pending,
                failedStepName = failName,
                failureReason = failReason,
                totalDurationMs = totalMs,
                stoppedEarly = stoppedEarly
            ),
            updatedSelection = sel,
            selectionChanged = selChanged
        )
    }

    private fun buildExecutionContext(
        doc: KromaDocument,
        activeLayerId: String?,
        initialSelection: CanvasSelection?
    ): ExecutionContext {
        val ctx = ExecutionContext(activeLayerName = doc.layers.firstOrNull { it.id == activeLayerId }?.name)
        if (initialSelection != null) {
            val (mw, mh) = workingMaskSize(doc.width, doc.height)
            val mask = rasterizeSelectionToMask(initialSelection, mw, mh, doc.width, doc.height)
            if (mask.any { it }) {
                ctx.mask = mask
                ctx.maskW = mw
                ctx.maskH = mh
                ctx.sourceSelection = initialSelection
            }
        }
        return ctx
    }

    private fun rasterizeSelectionToMask(
        selection: CanvasSelection,
        targetW: Int,
        targetH: Int,
        docW: Int,
        docH: Int
    ): BooleanArray {
        val w = targetW.coerceAtLeast(1)
        val h = targetH.coerceAtLeast(1)
        val out = BooleanArray(w * h)
        if (selection.shape == SelectionShape.ALL && !selection.inverted) {
            out.fill(true)
            return out
        }
        if (selection.shape == SelectionShape.RECT && !selection.inverted) {
            val exNormX = selection.expandPx / docW.coerceAtLeast(1).toFloat()
            val exNormY = selection.expandPx / docH.coerceAtLeast(1).toFloat()
            val l = (minOf(selection.leftNorm, selection.rightNorm) - exNormX).coerceIn(0f, 1f)
            val r = (maxOf(selection.leftNorm, selection.rightNorm) + exNormX).coerceIn(0f, 1f)
            val t = (minOf(selection.topNorm, selection.bottomNorm) - exNormY).coerceIn(0f, 1f)
            val b = (maxOf(selection.topNorm, selection.bottomNorm) + exNormY).coerceIn(0f, 1f)
            val x0 = (l * w).toInt().coerceIn(0, w - 1)
            val x1 = (r * w).roundToInt().coerceIn(x0, w)
            val y0 = (t * h).toInt().coerceIn(0, h - 1)
            val y1 = (b * h).roundToInt().coerceIn(y0, h)
            for (y in y0 until y1) {
                val row = y * w
                for (x in x0 until x1) {
                    out[row + x] = true
                }
            }
            return out
        }
        for (y in 0 until h) {
            val ny = (y + 0.5f) / h
            val row = y * w
            for (x in 0 until w) {
                val nx = (x + 0.5f) / w
                out[row + x] = SelectionEngine.contains(selection, nx, ny, docW, docH)
            }
        }
        return out
    }

    private class ExecutionContext(
        var activeLayerName: String? = null,
        val selectedLayerNames: MutableSet<String> = mutableSetOf(),
        var mask: BooleanArray? = null,
        var maskW: Int = 0,
        var maskH: Int = 0,
        var sourceSelection: CanvasSelection? = null
    ) {
        fun clearMask() {
            mask = null
            maskW = 0
            maskH = 0
            sourceSelection = null
        }

        fun hasMaskSelection(): Boolean = mask?.any { it } == true

        fun sampleAt(docX: Int, docY: Int, docW: Int, docH: Int): Boolean {
            val m = mask ?: return false
            if (maskW <= 0 || maskH <= 0 || docW <= 0 || docH <= 0) return false
            val mx = (docX.toLong() * maskW / docW).toInt().coerceIn(0, maskW - 1)
            val my = (docY.toLong() * maskH / docH).toInt().coerceIn(0, maskH - 1)
            return m[my * maskW + mx]
        }

        fun toFullMask(targetW: Int, targetH: Int, docW: Int = targetW, docH: Int = targetH): BooleanArray? {
            sourceSelection?.let { srcSel ->
                return rasterizeSelectionToMask(srcSel, targetW, targetH, docW, docH).takeIf { it.any { hit -> hit } }
            }
            val m = mask ?: return null
            if (maskW <= 0 || maskH <= 0) return null
            if (maskW == targetW && maskH == targetH) return m.copyOf()
            val out = BooleanArray(targetW * targetH)
            for (y in 0 until targetH) {
                val my = (y.toLong() * maskH / targetH).toInt().coerceIn(0, maskH - 1)
                val srcRow = my * maskW
                val dstRow = y * targetW
                for (x in 0 until targetW) {
                    val mx = (x.toLong() * maskW / targetW).toInt().coerceIn(0, maskW - 1)
                    out[dstRow + x] = m[srcRow + mx]
                }
            }
            return out
        }
    }

    private data class StepExecutionResult(
        val doc: KromaDocument,
        val step: ActionStep,
        val selection: CanvasSelection? = null,
        val selectionChanged: Boolean = false
    )

    private fun runStepSafe(
        doc: KromaDocument,
        step: ActionStep,
        activeLayerId: String?,
        ctx: ExecutionContext
    ): StepExecutionResult {
        val startNs = System.nanoTime()
        return try {
            runStepInternal(doc, step, activeLayerId, ctx, startNs)
        } catch (t: Throwable) {
            StepExecutionResult(
                doc = doc,
                step = step.copy(
                    status = ActionStepStatus.ERROR,
                    lastDurationMs = elapsedMs(startNs),
                    lastError = t.message ?: t.javaClass.simpleName
                )
            )
        }
    }

    private fun resolveTargetIndex(
        doc: KromaDocument,
        step: ActionStep,
        activeLayerId: String?,
        ctx: ExecutionContext? = null,
        preferRaster: Boolean = false
    ): Int {
        if (!step.targetLayerName.isNullOrBlank()) {
            val byName = doc.layers.indexOfLast { it.name.equals(step.targetLayerName, ignoreCase = true) }
            if (byName >= 0) return byName
        }
        val ctxName = ctx?.activeLayerName
        if (!ctxName.isNullOrBlank()) {
            val byCtx = doc.layers.indexOfLast { it.name.equals(ctxName, ignoreCase = true) }
            if (byCtx >= 0 && (!preferRaster || doc.layers[byCtx].kind == LayerKind.RASTER)) return byCtx
        }
        if (activeLayerId != null) {
            val byId = doc.layers.indexOfFirst { it.id == activeLayerId && (!preferRaster || it.kind == LayerKind.RASTER) }
            if (byId >= 0) return byId
        }
        return if (preferRaster) doc.layers.indexOfLast { it.kind == LayerKind.RASTER }
        else doc.layers.indexOfLast { it.kind != LayerKind.ADJUSTMENT && it.kind != LayerKind.GROUP }.takeIf { it >= 0 }
            ?: doc.layers.lastIndex
    }

    private fun runStepInternal(
        doc: KromaDocument,
        step: ActionStep,
        activeLayerId: String?,
        ctx: ExecutionContext,
        startNs: Long
    ): StepExecutionResult {
        return when (val op = step.op) {
            is ActionOp.UnsupportedAdobeStep -> {
                val notice = FallbackNotice(
                    id = "atn_${step.eventId}_${step.id.take(4)}",
                    sourceFormat = "ATN/${step.eventId}",
                    featureTag = step.eventId,
                    title = "Skipped: ${step.name}",
                    detail = op.reason,
                    tier = CompatibilityTier.FALLBACK
                )
                val updatedDoc = doc.copy(fallbackNotices = (doc.fallbackNotices + notice).distinctBy { it.id })
                StepExecutionResult(updatedDoc, step.copy(status = ActionStepStatus.SKIPPED_FALLBACK, lastDurationMs = elapsedMs(startNs), lastError = null))
            }

            is ActionOp.AddExposure -> mutateGrade(doc, step, startNs) { it.copy(exposure = (it.exposure + op.ev).coerceIn(-2f, 2f)) }
            is ActionOp.AddContrast -> mutateGrade(doc, step, startNs) { it.copy(contrast = (it.contrast + op.delta).coerceIn(-1f, 1f)) }
            is ActionOp.AddHighlightsShadows -> mutateGrade(doc, step, startNs) {
                it.copy(
                    highlights = (it.highlights + op.highlights).coerceIn(-1f, 1f),
                    shadows = (it.shadows + op.shadows).coerceIn(-1f, 1f)
                )
            }
            is ActionOp.SetSaturation -> mutateGrade(doc, step, startNs) { it.copy(saturation = op.sat.coerceIn(-1f, 1f)) }
            is ActionOp.SetVibrance -> mutateGrade(doc, step, startNs) { it.copy(vibrance = op.vibrance.coerceIn(-1f, 1f)) }
            is ActionOp.SetTemperature -> mutateGrade(doc, step, startNs) { it.copy(temperature = op.temp.coerceIn(-1f, 1f), tint = op.tint.coerceIn(-1f, 1f)) }
            is ActionOp.AddGrain -> mutateGrade(doc, step, startNs) { it.copy(grain = (it.grain + op.amount).coerceIn(0f, 1f)) }
            is ActionOp.AddVignette -> mutateGrade(doc, step, startNs) { it.copy(vignette = (it.vignette + op.amount).coerceIn(0f, 1f)) }
            is ActionOp.ApplyBlackAndWhite -> mutateGrade(doc, step, startNs) { it.copy(blackAndWhite = op.enabled) }
            is ActionOp.SetInvert -> mutateGrade(doc, step, startNs) { it.copy(invert = op.enabled) }
            is ActionOp.ApplyLut -> mutateGrade(doc, step, startNs) { it.copy(lutId = op.lutId, lutIntensity = op.intensity) }
            is ActionOp.LevelsAdjust -> mutateGrade(doc, step, startNs) {
                val ev = ((op.gamma - 1f) * 0.65f).coerceIn(-1.5f, 1.5f)
                val ct = ((op.whitePoint - op.blackPoint).let { span -> if (span < 0.99f) (1f - span) * 0.6f else 0f }).coerceIn(-0.5f, 0.8f)
                it.copy(exposure = (it.exposure + ev).coerceIn(-2f, 2f), contrast = (it.contrast + ct).coerceIn(-1f, 1f))
            }
            is ActionOp.ColorBalanceAdjust -> mutateGrade(doc, step, startNs) {
                val temp = ((op.cyanRed - op.yellowBlue) * 0.6f).coerceIn(-1f, 1f)
                val tint = (-op.magentaGreen * 0.5f).coerceIn(-1f, 1f)
                it.copy(temperature = temp, tint = tint)
            }
            is ActionOp.HueSaturationAdjust -> mutateGrade(doc, step, startNs) {
                it.copy(
                    saturation = op.saturation.coerceIn(-1f, 1f),
                    exposure = (it.exposure + op.lightness * 0.8f).coerceIn(-2f, 2f),
                    temperature = (it.temperature + op.hueDeg / 360f).coerceIn(-1f, 1f)
                )
            }
            is ActionOp.ApplySCurve -> mutateGrade(doc, step, startNs) {
                val s = op.strength.coerceIn(-0.25f, 0.25f)
                it.copy(
                    rgbCurve = listOf(
                        CurvePoint(0f, 0f),
                        CurvePoint(0.25f, (0.25f - s * 0.45f).coerceIn(0f, 1f)),
                        CurvePoint(0.5f, 0.5f),
                        CurvePoint(0.75f, (0.75f + s * 0.45f).coerceIn(0f, 1f)),
                        CurvePoint(1f, 1f)
                    )
                )
            }
            is ActionOp.ApplyCurves -> mutateGrade(doc, step, startNs) {
                it.copy(
                    rgbCurve = op.rgb ?: it.rgbCurve,
                    redCurve = op.red ?: it.redCurve,
                    greenCurve = op.green ?: it.greenCurve,
                    blueCurve = op.blue ?: it.blueCurve
                )
            }

            is ActionOp.ApplyLayerStyle -> {
                val idx = resolveTargetIndex(doc, step, activeLayerId, preferRaster = true)
                    .takeIf { it >= 0 } ?: doc.layers.indexOfLast { it.kind == LayerKind.TYPE_LAYER }
                if (idx < 0) {
                    return errorResult(doc, step, startNs, "Tidak ada layer raster/teks untuk menerapkan Layer Style.")
                }
                val layers = doc.layers.mapIndexed { i, l -> if (i == idx) l.copy(style = op.spec) else l }
                val status = if (step.tier == CompatibilityTier.NATIVE_GPU) ActionStepStatus.EXECUTED else ActionStepStatus.EMULATED
                StepExecutionResult(doc.copy(layers = layers), step.copy(status = status, lastDurationMs = elapsedMs(startNs), lastError = null))
            }

            is ActionOp.SetTopBlendMode -> {
                val idx = resolveTargetIndex(doc, step, activeLayerId)
                if (idx < 0) return errorResult(doc, step, startNs, "Dokumen tidak memiliki layer target.")
                val layers = doc.layers.mapIndexed { i, l ->
                    if (i == idx) l.copy(blendMode = op.mode, opacity = op.opacity.coerceIn(0f, 1f)) else l
                }
                StepExecutionResult(doc.copy(layers = layers), step.copy(status = ActionStepStatus.EXECUTED, lastDurationMs = elapsedMs(startNs), lastError = null))
            }

            is ActionOp.SetLayerOpacity -> {
                val idx = resolveTargetIndex(doc, step, activeLayerId)
                if (idx < 0) return errorResult(doc, step, startNs, "Dokumen tidak memiliki layer target.")
                val layers = doc.layers.mapIndexed { i, l ->
                    if (i == idx) l.copy(opacity = op.opacity.coerceIn(0f, 1f)) else l
                }
                StepExecutionResult(doc.copy(layers = layers), step.copy(status = ActionStepStatus.EXECUTED, lastDurationMs = elapsedMs(startNs), lastError = null))
            }

            is ActionOp.AddSolidColorLayer -> {
                val added = LayerNode(
                    name = step.name.ifBlank { "Solid Fill" },
                    kind = LayerKind.SOLID_COLOR,
                    solidColor = op.color,
                    opacity = op.opacity.coerceIn(0f, 1f),
                    blendMode = op.mode
                )
                StepExecutionResult(doc.copy(layers = doc.layers + added), step.copy(status = ActionStepStatus.EXECUTED, lastDurationMs = elapsedMs(startNs), lastError = null))
            }

            is ActionOp.AddBlankLayer -> {
                val bmp = runCatching { Bitmap.createBitmap(doc.width, doc.height, Bitmap.Config.ARGB_8888) }.getOrNull()
                val added = LayerNode(name = op.name, kind = LayerKind.RASTER, bitmap = bmp)
                ctx.activeLayerName = added.name
                ctx.selectedLayerNames.clear()
                ctx.selectedLayerNames.add(added.name)
                StepExecutionResult(doc.copy(layers = doc.layers + added), step.copy(status = ActionStepStatus.EXECUTED, lastDurationMs = elapsedMs(startNs), lastError = null))
            }

            is ActionOp.DuplicateLayer -> {
                val idx = resolveTargetIndex(doc, step, activeLayerId)
                val target = doc.layers.getOrNull(idx) ?: return errorResult(doc, step, startNs, "Tidak ada layer untuk diduplikat.")
                val dupBmp = target.bitmap?.takeIf { !it.isRecycled }?.copy(Bitmap.Config.ARGB_8888, true)
                val nextDoc = doc.copy(
                    layers = doc.layers + target.copy(
                        id = UUID.randomUUID().toString(),
                        name = "${target.name} ${op.suffix}",
                        bitmap = dupBmp
                    )
                )
                StepExecutionResult(nextDoc, step.copy(status = ActionStepStatus.EXECUTED, lastDurationMs = elapsedMs(startNs), lastError = null))
            }

            is ActionOp.RenameLayer -> {
                val idx = resolveTargetIndex(doc, step, activeLayerId)
                if (idx < 0) return errorResult(doc, step, startNs, "Layer target tidak ditemukan.")
                val layers = doc.layers.mapIndexed { i, l -> if (i == idx) l.copy(name = op.newName) else l }
                StepExecutionResult(doc.copy(layers = layers), step.copy(status = ActionStepStatus.EXECUTED, lastDurationMs = elapsedMs(startNs), lastError = null))
            }

            is ActionOp.DeleteLayer -> {
                if (doc.layers.size <= 1) return errorResult(doc, step, startNs, "Tidak bisa menghapus layer terakhir.")
                val idx = if (!op.layerName.isNullOrBlank()) {
                    doc.layers.indexOfLast { it.name.equals(op.layerName, ignoreCase = true) }
                } else resolveTargetIndex(doc, step, activeLayerId)
                if (idx < 0) return errorResult(doc, step, startNs, "Layer '${op.layerName ?: "target"}' tidak ditemukan.")
                val layers = doc.layers.filterIndexed { i, _ -> i != idx }
                StepExecutionResult(doc.copy(layers = layers), step.copy(status = ActionStepStatus.EXECUTED, lastDurationMs = elapsedMs(startNs), lastError = null))
            }

            is ActionOp.MoveLayerOrder -> {
                val idx = resolveTargetIndex(doc, step, activeLayerId)
                if (idx < 0) return errorResult(doc, step, startNs, "Layer target tidak ditemukan.")
                val targetIdx = (idx + op.delta).coerceIn(0, doc.layers.lastIndex)
                val list = doc.layers.toMutableList()
                val item = list.removeAt(idx)
                list.add(targetIdx, item)
                StepExecutionResult(doc.copy(layers = list), step.copy(status = ActionStepStatus.EXECUTED, lastDurationMs = elapsedMs(startNs), lastError = null))
            }

            is ActionOp.TransformLayer -> {
                val idx = resolveTargetIndex(doc, step, activeLayerId)
                if (idx < 0) return errorResult(doc, step, startNs, "Layer target tidak ditemukan.")
                val layers = doc.layers.mapIndexed { i, l ->
                    if (i != idx) l else l.copy(
                        offsetX = op.offsetX,
                        offsetY = op.offsetY,
                        scaleX = op.scaleX.coerceIn(0.05f, 8f),
                        scaleY = op.scaleY.coerceIn(0.05f, 8f),
                        rotationDeg = op.rotationDeg
                    )
                }
                StepExecutionResult(doc.copy(layers = layers), step.copy(status = ActionStepStatus.EXECUTED, lastDurationMs = elapsedMs(startNs), lastError = null))
            }

            is ActionOp.FlipLayer -> {
                val idx = resolveTargetIndex(doc, step, activeLayerId, preferRaster = true)
                val layer = doc.layers.getOrNull(idx)
                val src = layer?.bitmap?.takeIf { !it.isRecycled }
                if (layer == null || src == null) return errorResult(doc, step, startNs, "Layer target tidak memiliki bitmap untuk di-flip.")
                val m = Matrix().apply { if (op.horizontal) preScale(-1f, 1f) else preScale(1f, -1f) }
                val flipped = Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
                val nextDoc = doc.copy(layers = doc.layers.mapIndexed { i, l -> if (i == idx) l.copy(bitmap = flipped) else l })
                StepExecutionResult(nextDoc, step.copy(status = ActionStepStatus.EXECUTED, lastDurationMs = elapsedMs(startNs), lastError = null))
            }

            is ActionOp.MergeDown -> {
                if (doc.layers.size < 2) return errorResult(doc, step, startNs, "Butuh minimal 2 layer untuk Merge Down.")
                val selectedIndices = if (ctx.selectedLayerNames.size >= 2) {
                    doc.layers.mapIndexedNotNull { i, l ->
                        if (ctx.selectedLayerNames.any { n -> n.equals(l.name, ignoreCase = true) }) i else null
                    }.sorted()
                } else emptyList()

                if (selectedIndices.size >= 2) {
                    val merged = Bitmap.createBitmap(doc.width, doc.height, Bitmap.Config.ARGB_8888)
                    val c = Canvas(merged)
                    val rect = Rect(0, 0, doc.width, doc.height)
                    for (i in selectedIndices) {
                        val layer = doc.layers[i]
                        val b = layer.bitmap?.takeIf { !it.isRecycled } ?: continue
                        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                            alpha = ((layer.opacity * layer.fill).coerceIn(0f, 1f) * 255f).toInt()
                        }
                        c.drawBitmap(b, null, rect, p)
                    }
                    val topLayer = doc.layers[selectedIndices.last()]
                    val selectedSet = selectedIndices.toSet()
                    val mergedNode = topLayer.copy(id = UUID.randomUUID().toString(), bitmap = merged, opacity = 1f, fill = 1f)
                    val nextList = mutableListOf<LayerNode>()
                    for (i in doc.layers.indices) {
                        if (i == selectedIndices.last()) nextList.add(mergedNode)
                        else if (i !in selectedSet) nextList.add(doc.layers[i])
                    }
                    ctx.activeLayerName = mergedNode.name
                    ctx.selectedLayerNames.clear()
                    ctx.selectedLayerNames.add(mergedNode.name)
                    StepExecutionResult(doc.copy(layers = nextList), step.copy(status = ActionStepStatus.EXECUTED, lastDurationMs = elapsedMs(startNs), lastError = null))
                } else {
                    val top = doc.layers.last()
                    val bottom = doc.layers[doc.layers.lastIndex - 1]
                    val tb = top.bitmap?.takeIf { !it.isRecycled }
                    val bb = bottom.bitmap?.takeIf { !it.isRecycled }
                    if (tb == null || bb == null) return errorResult(doc, step, startNs, "Salah satu layer bukan bitmap raster.")
                    val merged = Bitmap.createBitmap(doc.width, doc.height, Bitmap.Config.ARGB_8888)
                    val c = Canvas(merged)
                    val rect = Rect(0, 0, doc.width, doc.height)
                    c.drawBitmap(bb, null, rect, null)
                    val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                        alpha = ((top.opacity * top.fill).coerceIn(0f, 1f) * 255f).toInt()
                    }
                    c.drawBitmap(tb, null, rect, p)
                    val list = doc.layers.dropLast(2) + bottom.copy(bitmap = merged)
                    ctx.activeLayerName = bottom.name
                    StepExecutionResult(doc.copy(layers = list), step.copy(status = ActionStepStatus.EXECUTED, lastDurationMs = elapsedMs(startNs), lastError = null))
                }
            }

            is ActionOp.ResizeDocument -> {
                val nw = op.width.coerceIn(32, 8192)
                val nh = op.height.coerceIn(32, 8192)
                val nextLayers = doc.layers.map { l ->
                    val src = l.bitmap ?: return@map l
                    if (src.isRecycled) return@map l
                    if (op.isCanvasResize) {
                        val canvasBmp = Bitmap.createBitmap(nw, nh, Bitmap.Config.ARGB_8888)
                        val c = Canvas(canvasBmp)
                        c.drawBitmap(src, (nw - src.width) * 0.5f, (nh - src.height) * 0.5f, null)
                        l.copy(bitmap = canvasBmp)
                    } else {
                        l.copy(bitmap = Bitmap.createScaledBitmap(src, nw, nh, true))
                    }
                }
                StepExecutionResult(doc.copy(width = nw, height = nh, layers = nextLayers), step.copy(status = ActionStepStatus.EXECUTED, lastDurationMs = elapsedMs(startNs), lastError = null))
            }

            is ActionOp.CropNormalized -> {
                val l = minOf(op.left, op.right).coerceIn(0f, 0.9f)
                val r = maxOf(op.left, op.right).coerceIn(l + 0.08f, 1f)
                val t = minOf(op.top, op.bottom).coerceIn(0f, 0.9f)
                val b = maxOf(op.top, op.bottom).coerceIn(t + 0.08f, 1f)
                val newW = ((r - l) * doc.width).toInt().coerceAtLeast(32)
                val newH = ((b - t) * doc.height).toInt().coerceAtLeast(32)
                val x0 = (l * doc.width).toInt()
                val y0 = (t * doc.height).toInt()
                val nextLayers = doc.layers.map { layer ->
                    val src = layer.bitmap?.takeIf { !it.isRecycled } ?: return@map layer
                    val sx = (x0 * src.width / doc.width.coerceAtLeast(1)).coerceIn(0, src.width - 1)
                    val sy = (y0 * src.height / doc.height.coerceAtLeast(1)).coerceIn(0, src.height - 1)
                    val sw = ((r - l) * src.width).toInt().coerceIn(1, src.width - sx)
                    val sh = ((b - t) * src.height).toInt().coerceIn(1, src.height - sy)
                    layer.copy(bitmap = Bitmap.createBitmap(src, sx, sy, sw, sh))
                }
                StepExecutionResult(doc.copy(width = newW, height = newH, layers = nextLayers), step.copy(status = ActionStepStatus.EXECUTED, lastDurationMs = elapsedMs(startNs), lastError = null))
            }

            is ActionOp.RotateDocument -> {
                val isQuarter = abs(op.angleDeg % 180f) in 89f..91f
                val nextW = if (isQuarter) doc.height else doc.width
                val nextH = if (isQuarter) doc.width else doc.height
                val nextLayers = doc.layers.map { layer ->
                    val src = layer.bitmap?.takeIf { !it.isRecycled } ?: return@map layer
                    val m = Matrix().apply { postRotate(op.angleDeg) }
                    layer.copy(bitmap = Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true))
                }
                StepExecutionResult(doc.copy(width = nextW, height = nextH, layers = nextLayers), step.copy(status = ActionStepStatus.EXECUTED, lastDurationMs = elapsedMs(startNs), lastError = null))
            }

            is ActionOp.GaussianBlur -> {
                val idx = resolveTargetIndex(doc, step, activeLayerId, preferRaster = true)
                val layer = doc.layers.getOrNull(idx)
                val src = layer?.bitmap?.takeIf { !it.isRecycled }
                if (layer == null || src == null) return errorResult(doc, step, startNs, "Layer target tidak memiliki bitmap untuk di-blur.")
                val blurred = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
                val c = Canvas(blurred)
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    maskFilter = BlurMaskFilter(op.radiusPx.coerceIn(1f, 60f), BlurMaskFilter.Blur.NORMAL)
                }
                c.drawBitmap(src, 0f, 0f, p)
                val nextDoc = doc.copy(layers = doc.layers.mapIndexed { i, l -> if (i == idx) l.copy(bitmap = blurred) else l })
                StepExecutionResult(nextDoc, step.copy(status = ActionStepStatus.EMULATED, lastDurationMs = elapsedMs(startNs), lastError = null))
            }

            is ActionOp.Sharpen -> mutateGrade(doc, step, startNs) {
                it.copy(contrast = (it.contrast + op.amount.coerceIn(0f, 0.6f)).coerceIn(-1f, 1f))
            }

            is ActionOp.FillColor -> {
                val idx = resolveTargetIndex(doc, step, activeLayerId, ctx, preferRaster = true)
                val layer = doc.layers.getOrNull(idx)
                val src = layer?.bitmap?.takeIf { !it.isRecycled }
                if (layer == null || src == null) {
                    val solid = LayerNode(name = "Fill Layer", kind = LayerKind.SOLID_COLOR, solidColor = op.color, opacity = op.opacity.coerceIn(0f, 1f))
                    return StepExecutionResult(doc.copy(layers = doc.layers + solid), step.copy(status = ActionStepStatus.EXECUTED, lastDurationMs = elapsedMs(startNs), lastError = null))
                }
                val copy = src.copy(Bitmap.Config.ARGB_8888, true)
                val opAlpha = op.opacity.coerceIn(0f, 1f)
                val fillRgb = op.color
                val m = ctx.mask
                if (m != null && ctx.maskW > 0 && ctx.maskH > 0) {
                    val w = copy.width
                    val h = copy.height
                    val px = IntArray(w * h)
                    copy.getPixels(px, 0, w, 0, 0, w, h)
                    val sr = Color.red(fillRgb)
                    val sg = Color.green(fillRgb)
                    val sb = Color.blue(fillRgb)
                    for (y in 0 until h) {
                        val row = y * w
                        for (x in 0 until w) {
                            if (!ctx.sampleAt(x, y, w, h)) continue
                            val dst = px[row + x]
                            val da = Color.alpha(dst) / 255f
                            val outA = opAlpha + da * (1f - opAlpha)
                            if (outA <= 1e-4f) {
                                px[row + x] = Color.TRANSPARENT
                            } else {
                                val r = ((sr * opAlpha + Color.red(dst) * da * (1f - opAlpha)) / outA).roundToInt().coerceIn(0, 255)
                                val g = ((sg * opAlpha + Color.green(dst) * da * (1f - opAlpha)) / outA).roundToInt().coerceIn(0, 255)
                                val b = ((sb * opAlpha + Color.blue(dst) * da * (1f - opAlpha)) / outA).roundToInt().coerceIn(0, 255)
                                px[row + x] = Color.argb((outA * 255f).roundToInt().coerceIn(0, 255), r, g, b)
                            }
                        }
                    }
                    copy.setPixels(px, 0, w, 0, 0, w, h)
                } else {
                    val c = Canvas(copy)
                    val p = Paint().apply {
                        color = Color.argb((opAlpha * 255).toInt(), Color.red(fillRgb), Color.green(fillRgb), Color.blue(fillRgb))
                    }
                    c.drawRect(0f, 0f, copy.width.toFloat(), copy.height.toFloat(), p)
                }
                val nextDoc = doc.copy(layers = doc.layers.mapIndexed { i, l -> if (i == idx) l.copy(bitmap = copy) else l })
                StepExecutionResult(nextDoc, step.copy(status = ActionStepStatus.EXECUTED, lastDurationMs = elapsedMs(startNs), lastError = null))
            }

            is ActionOp.SelectOp -> {
                if (op.clear) {
                    ctx.clearMask()
                } else if (op.shape == SelectionShape.ALL) {
                    val (mw, mh) = workingMaskSize(doc.width, doc.height)
                    ctx.maskW = mw
                    ctx.maskH = mh
                    ctx.mask = BooleanArray(mw * mh) { true }
                    ctx.sourceSelection = CanvasSelection(shape = SelectionShape.ALL)
                }
                val nextSel = if (op.clear) null else CanvasSelection(shape = op.shape)
                StepExecutionResult(doc, step.copy(status = ActionStepStatus.EXECUTED, lastDurationMs = elapsedMs(startNs), lastError = null), selection = nextSel, selectionChanged = true)
            }

            is ActionOp.AddTextOp -> {
                val ts = TextBoxState(text = op.text, fontSizePx = op.fontSizePx, textColor = op.color)
                val layerId = UUID.randomUUID().toString()
                val textLayer = LayerNode(
                    id = layerId,
                    name = ts.layerDisplayName("Teks"),
                    kind = LayerKind.TYPE_LAYER,
                    bitmap = null,
                    textState = ts.copy(editingLayerId = layerId)
                )
                ctx.activeLayerName = textLayer.name
                StepExecutionResult(doc.copy(layers = doc.layers + textLayer), step.copy(status = ActionStepStatus.EXECUTED, lastDurationMs = elapsedMs(startNs), lastError = null))
            }

            is ActionOp.ColorRangeSelect -> {
                val (mw, mh) = workingMaskSize(doc.width, doc.height)
                val sampleBmp = renderCompositeSample(doc, mw, mh, activeLayerId, ctx, preferActive = false)
                val px = IntArray(mw * mh)
                sampleBmp.getPixels(px, 0, mw, 0, 0, mw, mh)
                sampleBmp.recycle()
                val mask = BooleanArray(mw * mh)
                val limit = op.limit.coerceIn(0, 255)
                val fuzz = op.fuzziness.coerceIn(0, 128)
                var hitCount = 0
                for (i in px.indices) {
                    val c = px[i]
                    val a = Color.alpha(c)
                    val luma = if (a < 8) 255 else (0.2126f * Color.red(c) + 0.7152f * Color.green(c) + 0.0722f * Color.blue(c)).roundToInt()
                    val hit = when (op.tone) {
                        "Shdw" -> luma <= (limit + fuzz).coerceAtMost(255)
                        "Mdtn" -> abs(luma - 128) <= (limit / 2 + fuzz)
                        else -> luma >= (limit - fuzz).coerceAtLeast(0)
                    }
                    if (hit) {
                        mask[i] = true
                        hitCount++
                    }
                }
                ctx.mask = mask
                ctx.maskW = mw
                ctx.maskH = mh
                ctx.sourceSelection = null
                val sel = if (hitCount > 0) CanvasSelection(shape = SelectionShape.ALL) else null
                StepExecutionResult(doc, step.copy(status = ActionStepStatus.EMULATED, lastDurationMs = elapsedMs(startNs), lastError = null), selection = sel, selectionChanged = true)
            }

            is ActionOp.ModifySelection -> {
                val srcMask = ctx.mask
                if (srcMask == null || ctx.maskW <= 0 || ctx.maskH <= 0) {
                    return StepExecutionResult(
                        doc,
                        step.copy(status = ActionStepStatus.SKIPPED_FALLBACK, lastDurationMs = elapsedMs(startNs), lastError = "Belum ada seleksi aktif.")
                    )
                }
                val mw = ctx.maskW
                val mh = ctx.maskH
                val scale = mw.toFloat() / doc.width.coerceAtLeast(1)
                val radius = max(1, (abs(op.deltaPx) * scale).roundToInt()).coerceAtMost(32)
                val isExpand = op.deltaPx >= 0f
                ctx.mask = morphMask(srcMask, mw, mh, radius, dilate = isExpand)
                ctx.sourceSelection = null
                StepExecutionResult(doc, step.copy(status = ActionStepStatus.EXECUTED, lastDurationMs = elapsedMs(startNs), lastError = null))
            }

            is ActionOp.InvertSelection -> {
                val srcMask = ctx.mask
                if (srcMask != null && ctx.maskW > 0 && ctx.maskH > 0) {
                    val inv = BooleanArray(srcMask.size) { !srcMask[it] }
                    ctx.mask = inv
                    ctx.sourceSelection = ctx.sourceSelection?.copy(inverted = !ctx.sourceSelection!!.inverted)
                } else {
                    val (mw, mh) = workingMaskSize(doc.width, doc.height)
                    ctx.maskW = mw
                    ctx.maskH = mh
                    ctx.mask = BooleanArray(mw * mh) { true }
                    ctx.sourceSelection = CanvasSelection(shape = SelectionShape.ALL)
                }
                StepExecutionResult(doc, step.copy(status = ActionStepStatus.EXECUTED, lastDurationMs = elapsedMs(startNs), lastError = null))
            }

            is ActionOp.MagicWandSelect -> {
                val (mw, mh) = workingMaskSize(doc.width, doc.height)
                val sampleBmp = renderCompositeSample(doc, mw, mh, activeLayerId, ctx, preferActive = true)
                val px = IntArray(mw * mh)
                sampleBmp.getPixels(px, 0, mw, 0, 0, mw, mh)
                sampleBmp.recycle()
                val sx = (op.xPx * mw / doc.width.coerceAtLeast(1)).roundToInt().coerceIn(0, mw - 1)
                val sy = (op.yPx * mh / doc.height.coerceAtLeast(1)).roundToInt().coerceIn(0, mh - 1)
                val seed = px[sy * mw + sx]
                val sr = Color.red(seed)
                val sg = Color.green(seed)
                val sb = Color.blue(seed)
                val sa = Color.alpha(seed)
                val tol = op.tolerance.coerceIn(0, 255)

                val visited = BooleanArray(mw * mh)
                val queue = ArrayDeque<Int>(1024)
                val startIdx = sy * mw + sx
                visited[startIdx] = true
                queue.add(startIdx)
                while (queue.isNotEmpty()) {
                    val cur = queue.removeFirst()
                    val cx = cur % mw
                    val cy = cur / mw
                    val neighbors = intArrayOf(
                        if (cx > 0) cur - 1 else -1,
                        if (cx + 1 < mw) cur + 1 else -1,
                        if (cy > 0) cur - mw else -1,
                        if (cy + 1 < mh) cur + mw else -1
                    )
                    for (nb in neighbors) {
                        if (nb < 0 || visited[nb]) continue
                        val c = px[nb]
                        val match = if (sa < 16) {
                            Color.alpha(c) <= 16 + tol
                        } else {
                            abs(Color.red(c) - sr) <= tol &&
                                abs(Color.green(c) - sg) <= tol &&
                                abs(Color.blue(c) - sb) <= tol &&
                                abs(Color.alpha(c) - sa) <= tol.coerceAtLeast(32)
                        }
                        if (match) {
                            visited[nb] = true
                            queue.add(nb)
                        }
                    }
                }
                ctx.mask = visited
                ctx.maskW = mw
                ctx.maskH = mh
                ctx.sourceSelection = null
                StepExecutionResult(doc, step.copy(status = ActionStepStatus.EMULATED, lastDurationMs = elapsedMs(startNs), lastError = null), selection = CanvasSelection(shape = SelectionShape.ALL), selectionChanged = true)
            }

            is ActionOp.DeleteSelectionOrLayer -> {
                if (ctx.hasMaskSelection()) {
                    val idx = resolveTargetIndex(doc, step, activeLayerId, ctx, preferRaster = true)
                    val layer = doc.layers.getOrNull(idx)
                    val src = layer?.bitmap?.takeIf { !it.isRecycled }
                    if (layer == null || src == null) {
                        return StepExecutionResult(doc, step.copy(status = ActionStepStatus.SKIPPED_FALLBACK, lastDurationMs = elapsedMs(startNs), lastError = "Tidak ada layer raster untuk menghapus seleksi."))
                    }
                    val copy = src.copy(Bitmap.Config.ARGB_8888, true)
                    val w = copy.width
                    val h = copy.height
                    val px = IntArray(w * h)
                    copy.getPixels(px, 0, w, 0, 0, w, h)
                    for (y in 0 until h) {
                        val row = y * w
                        for (x in 0 until w) {
                            if (ctx.sampleAt(x, y, w, h)) px[row + x] = Color.TRANSPARENT
                        }
                    }
                    copy.setPixels(px, 0, w, 0, 0, w, h)
                    val nextDoc = doc.copy(layers = doc.layers.mapIndexed { i, l -> if (i == idx) l.copy(bitmap = copy) else l })
                    StepExecutionResult(nextDoc, step.copy(status = ActionStepStatus.EXECUTED, lastDurationMs = elapsedMs(startNs), lastError = null))
                } else {
                    if (doc.layers.size <= 1) return errorResult(doc, step, startNs, "Tidak bisa menghapus layer terakhir.")
                    val idx = resolveTargetIndex(doc, step, activeLayerId, ctx)
                    if (idx < 0) return errorResult(doc, step, startNs, "Layer target tidak ditemukan.")
                    val layers = doc.layers.filterIndexed { i, _ -> i != idx }
                    ctx.activeLayerName = layers.lastOrNull()?.name
                    StepExecutionResult(doc.copy(layers = layers), step.copy(status = ActionStepStatus.EXECUTED, lastDurationMs = elapsedMs(startNs), lastError = null))
                }
            }

            is ActionOp.ContentAwareFill -> {
                if (!ctx.hasMaskSelection()) {
                    return StepExecutionResult(
                        doc,
                        step.copy(status = ActionStepStatus.SKIPPED_FALLBACK, lastDurationMs = elapsedMs(startNs), lastError = "Belum ada area seleksi untuk Content-Aware Fill.")
                    )
                }
                val idx = resolveTargetIndex(doc, step, activeLayerId, ctx, preferRaster = true)
                val layer = doc.layers.getOrNull(idx)
                val src = layer?.bitmap?.takeIf { !it.isRecycled }
                    ?: return errorResult(doc, step, startNs, "Tidak ada layer raster untuk Content-Aware Fill.")
                val fullMask = ctx.toFullMask(src.width, src.height, doc.width, doc.height)
                    ?: return StepExecutionResult(doc, step.copy(status = ActionStepStatus.SKIPPED_FALLBACK, lastDurationMs = elapsedMs(startNs), lastError = "Masker seleksi kosong."))
                val ctxRef = if (op.sampleAllLayers) {
                    renderCompositeSample(doc, src.width, src.height, activeLayerId, ctx, preferActive = false)
                } else null
                val out = PatchRemoveEngine.removeMaskArrayWithReport(
                    source = src,
                    mask = fullMask,
                    featherPx = 2,
                    contextReference = ctxRef
                )
                ctxRef?.recycle()
                val nextDoc = doc.copy(layers = doc.layers.mapIndexed { i, l -> if (i == idx) l.copy(bitmap = out.bitmap) else l })
                StepExecutionResult(nextDoc, step.copy(status = ActionStepStatus.EMULATED, lastDurationMs = elapsedMs(startNs), lastError = null))
            }

            is ActionOp.CanvasSizeAdjust -> {
                val newW = (if (op.relative) doc.width + op.deltaWidthPx else if (op.deltaWidthPx > 0) op.deltaWidthPx else doc.width).coerceIn(32, 8192)
                val newH = (if (op.relative) doc.height + op.deltaHeightPx else if (op.deltaHeightPx > 0) op.deltaHeightPx else doc.height).coerceIn(32, 8192)
                val nextLayers = doc.layers.mapIndexed { idx, l ->
                    val src = l.bitmap?.takeIf { !it.isRecycled } ?: return@mapIndexed l
                    val canvasBmp = Bitmap.createBitmap(newW, newH, Bitmap.Config.ARGB_8888)
                    val c = Canvas(canvasBmp)
                    if (idx == 0 && Color.alpha(op.extensionColor) > 0) {
                        c.drawColor(op.extensionColor)
                    }
                    c.drawBitmap(src, (newW - src.width) * 0.5f, (newH - src.height) * 0.5f, null)
                    l.copy(bitmap = canvasBmp)
                }
                if (newW != doc.width || newH != doc.height) {
                    ctx.clearMask()
                }
                StepExecutionResult(doc.copy(width = newW, height = newH, layers = nextLayers), step.copy(status = ActionStepStatus.EXECUTED, lastDurationMs = elapsedMs(startNs), lastError = null))
            }

            is ActionOp.SelectLayerByName -> {
                val idx = doc.layers.indexOfLast { it.name.equals(op.layerName, ignoreCase = true) }
                    .takeIf { it >= 0 }
                    ?: if (op.layerName.equals("Background", ignoreCase = true)) 0.takeIf { doc.layers.isNotEmpty() } ?: -1 else -1
                if (idx >= 0) {
                    val foundName = doc.layers[idx].name
                    if (!op.addToSelection) {
                        ctx.selectedLayerNames.clear()
                    }
                    ctx.selectedLayerNames.add(foundName)
                    ctx.activeLayerName = foundName
                    StepExecutionResult(doc, step.copy(status = ActionStepStatus.EXECUTED, lastDurationMs = elapsedMs(startNs), lastError = null))
                } else {
                    StepExecutionResult(
                        doc,
                        step.copy(status = ActionStepStatus.SKIPPED_FALLBACK, lastDurationMs = elapsedMs(startNs), lastError = "Layer '${op.layerName}' tidak ditemukan.")
                    )
                }
            }

            is ActionOp.LayerViaCopy -> {
                val idx = resolveTargetIndex(doc, step, activeLayerId, ctx, preferRaster = true)
                val target = doc.layers.getOrNull(idx)
                    ?: return errorResult(doc, step, startNs, "Tidak ada layer sumber untuk Layer via Copy.")
                val src = target.bitmap?.takeIf { !it.isRecycled }
                val newBmp = if (src != null && ctx.hasMaskSelection()) {
                    val w = src.width
                    val h = src.height
                    val px = IntArray(w * h)
                    src.getPixels(px, 0, w, 0, 0, w, h)
                    for (y in 0 until h) {
                        val row = y * w
                        for (x in 0 until w) {
                            if (!ctx.sampleAt(x, y, w, h)) px[row + x] = Color.TRANSPARENT
                        }
                    }
                    Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { setPixels(px, 0, w, 0, 0, w, h) }
                } else {
                    src?.copy(Bitmap.Config.ARGB_8888, true)
                }
                val copied = target.copy(
                    id = UUID.randomUUID().toString(),
                    name = "${target.name} Copy",
                    bitmap = newBmp
                )
                val list = doc.layers.toMutableList()
                list.add((idx + 1).coerceAtMost(list.size), copied)
                ctx.activeLayerName = copied.name
                ctx.selectedLayerNames.clear()
                ctx.selectedLayerNames.add(copied.name)
                StepExecutionResult(doc.copy(layers = list), step.copy(status = ActionStepStatus.EXECUTED, lastDurationMs = elapsedMs(startNs), lastError = null))
            }

            is ActionOp.AlignLayer -> {
                val idx = resolveTargetIndex(doc, step, activeLayerId, ctx)
                val layer = doc.layers.getOrNull(idx)
                    ?: return errorResult(doc, step, startNs, "Layer target tidak ditemukan.")
                val bounds = computeOpaqueBounds(layer.bitmap, doc.width, doc.height)
                var nextOffX = layer.offsetX
                var nextOffY = layer.offsetY
                val contentW = (bounds.right - bounds.left).coerceAtLeast(1)
                val contentH = (bounds.bottom - bounds.top).coerceAtLeast(1)
                when (op.alignment) {
                    "AdLf" -> nextOffX = -bounds.left
                    "AdRg" -> nextOffX = doc.width - bounds.right
                    "AdCH" -> nextOffX = (doc.width - contentW) / 2 - bounds.left
                    "AdTp" -> nextOffY = -bounds.top
                    "AdBt" -> nextOffY = doc.height - bounds.bottom
                    "AdCV" -> nextOffY = (doc.height - contentH) / 2 - bounds.top
                }
                val layers = doc.layers.mapIndexed { i, l -> if (i == idx) l.copy(offsetX = nextOffX, offsetY = nextOffY) else l }
                StepExecutionResult(doc.copy(layers = layers), step.copy(status = ActionStepStatus.EXECUTED, lastDurationMs = elapsedMs(startNs), lastError = null))
            }
        }
    }

    private fun workingMaskSize(docW: Int, docH: Int): Pair<Int, Int> {
        val w = docW.coerceAtLeast(1)
        val h = docH.coerceAtLeast(1)
        val maxDim = max(w, h)
        return if (maxDim <= 1280) w to h
        else {
            val s = 1280f / maxDim
            max(1, (w * s).roundToInt()) to max(1, (h * s).roundToInt())
        }
    }

    private fun renderCompositeSample(
        doc: KromaDocument,
        targetW: Int,
        targetH: Int,
        activeLayerId: String?,
        ctx: ExecutionContext,
        preferActive: Boolean
    ): Bitmap {
        val out = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val rect = Rect(0, 0, targetW, targetH)
        if (preferActive) {
            val idx = resolveTargetIndex(doc, ActionStep(name = "", eventId = "", tier = CompatibilityTier.NATIVE_GPU, op = ActionOp.InvertSelection), activeLayerId, ctx, preferRaster = true)
            val bmp = doc.layers.getOrNull(idx)?.bitmap?.takeIf { !it.isRecycled }
            if (bmp != null) {
                c.drawBitmap(bmp, null, rect, Paint(Paint.FILTER_BITMAP_FLAG))
                return out
            }
        }
        c.drawColor(Color.WHITE)
        for (layer in doc.layers) {
            if (!layer.visible) continue
            val bmp = layer.bitmap?.takeIf { !it.isRecycled } ?: continue
            val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                alpha = ((layer.opacity * layer.fill).coerceIn(0f, 1f) * 255f).toInt()
            }
            c.drawBitmap(bmp, null, rect, p)
        }
        return out
    }

    private fun morphMask(src: BooleanArray, w: Int, h: Int, radius: Int, dilate: Boolean): BooleanArray {
        val r = radius.coerceIn(1, 32)
        val tmp = BooleanArray(w * h)
        val out = BooleanArray(w * h)
        // Separable horizontal pass
        for (y in 0 until h) {
            val row = y * w
            var count = 0
            for (x in 0 until min(w, r)) {
                if (src[row + x]) count++
            }
            for (x in 0 until w) {
                val addIdx = x + r
                if (addIdx < w && src[row + addIdx]) count++
                val subIdx = x - r - 1
                if (subIdx >= 0 && src[row + subIdx]) count--
                val winLen = min(w - 1, x + r) - max(0, x - r) + 1
                tmp[row + x] = if (dilate) count > 0 else count == winLen
            }
        }
        // Separable vertical pass
        for (x in 0 until w) {
            var count = 0
            for (y in 0 until min(h, r)) {
                if (tmp[y * w + x]) count++
            }
            for (y in 0 until h) {
                val addIdx = y + r
                if (addIdx < h && tmp[addIdx * w + x]) count++
                val subIdx = y - r - 1
                if (subIdx >= 0 && tmp[subIdx * w + x]) count--
                val winLen = min(h - 1, y + r) - max(0, y - r) + 1
                out[y * w + x] = if (dilate) count > 0 else count == winLen
            }
        }
        return out
    }

    private fun computeOpaqueBounds(bmp: Bitmap?, docW: Int, docH: Int): Rect {
        if (bmp == null || bmp.isRecycled) return Rect(0, 0, docW, docH)
        val w = bmp.width
        val h = bmp.height
        val px = IntArray(w * h)
        bmp.getPixels(px, 0, w, 0, 0, w, h)
        var minX = w
        var minY = h
        var maxX = -1
        var maxY = -1
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                if ((px[row + x] ushr 24) > 8) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }
        return if (maxX < minX) Rect(0, 0, w, h) else Rect(minX, minY, maxX + 1, maxY + 1)
    }

    private fun errorResult(doc: KromaDocument, step: ActionStep, startNs: Long, reason: String): StepExecutionResult =
        StepExecutionResult(
            doc = doc,
            step = step.copy(status = ActionStepStatus.ERROR, lastDurationMs = elapsedMs(startNs), lastError = reason)
        )

    private fun elapsedMs(startNs: Long): Long =
        ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)

    private fun mutateGrade(
        doc: KromaDocument,
        step: ActionStep,
        startNs: Long,
        transform: (AdjustmentParams) -> AdjustmentParams
    ): StepExecutionResult {
        val adjIdx = doc.layers.indexOfLast { it.kind == LayerKind.ADJUSTMENT }
        val layers = if (adjIdx >= 0) {
            doc.layers.mapIndexed { i, l ->
                if (i == adjIdx) l.copy(adjustment = transform(l.adjustment ?: AdjustmentParams()), visible = true)
                else l
            }
        } else {
            doc.layers + LayerNode(
                name = "ATN Grade Stack",
                kind = LayerKind.ADJUSTMENT,
                adjustment = transform(AdjustmentParams())
            )
        }
        val status = if (step.tier == CompatibilityTier.NATIVE_GPU) ActionStepStatus.EXECUTED else ActionStepStatus.EMULATED
        return StepExecutionResult(doc.copy(layers = layers), step.copy(status = status, lastDurationMs = elapsedMs(startNs), lastError = null))
    }
}
