package com.example.renderer

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import com.example.audio.AudioAnalysisFrame
import com.example.model.BackgroundKind
import com.example.model.TemplateConfig
import com.example.model.TemplateVariantId
import com.example.model.VisualTemplateId
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure-function stateless renderer for visual templates T1..T5 x variants V1..V4,
 * background layer + dim scrim, and the 4-column live picker on one shared Canvas.
 * Zero per-frame allocations and deterministic seeded math only.
 */
class TemplateRenderer {

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.LEFT
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }

    private val scratchPath = Path()
    private val scratchHaloPath = Path()
    private val scratchRect = RectF()
    private val coverRect = RectF()
    private val cellRect = RectF()

    // Preallocated geometry arrays (zero per-frame allocation)
    private val blobPtsX = FloatArray(128)
    private val blobPtsY = FloatArray(128)
    private val radialVals = FloatArray(128)
    private val triVx = FloatArray(3)
    private val triVy = FloatArray(3)

    // Cached gradients & local matrices
    private val shaderMatrix = Matrix()
    private var cachedBgW = -1f
    private var cachedBgH = -1f
    private var cachedBgC1 = 0
    private var cachedBgC2 = 0
    private var cachedBgGradient: LinearGradient? = null

    private val t1GlowStops = floatArrayOf(0.45f, 0.78f, 1f)
    private val t1GlowShaders = arrayOfNulls<RadialGradient>(TemplateVariantId.entries.size)
    private val t1GlowKeys = LongArray(TemplateVariantId.entries.size)
    private val fallbackCoverShaders = arrayOfNulls<LinearGradient>(TemplateVariantId.entries.size)
    private val fallbackCoverKeys = LongArray(TemplateVariantId.entries.size)

    private var lastVariantPalette: TemplatePalette = TemplatePalette(0, 0, 0, 0, false)

    private data class TemplatePalette(
        var primary: Int,
        var secondary: Int,
        var rim: Int,
        var halo: Int,
        var whiteCore: Boolean
    )

    fun resolveVariantColors(variant: TemplateVariantId): Triple<Int, Int, Int> {
        return when (variant) {
            TemplateVariantId.V1_FRINGE -> Triple(0xFF00E5FF.toInt(), 0xFF9D4EDD.toInt(), 0xFFFFFFFF.toInt())
            TemplateVariantId.V2_WHITE_RIM -> Triple(0xFFF8FAFC.toInt(), 0xFF94A3B8.toInt(), 0xFFFFFFFF.toInt())
            TemplateVariantId.V3_CYAN_ACCENT -> Triple(0xFF00E5FF.toInt(), 0xFF38BDF8.toInt(), 0xFF7CF2E8.toInt())
            TemplateVariantId.V4_WARM -> Triple(0xFFF59E0B.toInt(), 0xFFFB7185.toInt(), 0xFFFDE68A.toInt())
        }
    }

    /**
     * Renders standalone Background kind (Solid / Gradient / Image / Video) with configurable dim scrim.
     * Returns number of draw ops executed.
     */
    fun renderTemplateBackground(
        canvas: Canvas,
        w: Float,
        h: Float,
        cfg: TemplateConfig,
        bgBitmap: Bitmap?,
        timeSec: Float
    ): Int {
        var ops = 0
        when (cfg.backgroundKind) {
            BackgroundKind.LAYER_STACK -> {
                // Handled by CompositionRenderer layer loop; apply optional dim scrim if needed
                if (cfg.bgDimPercent > 0.01f) {
                    fillPaint.reset()
                    fillPaint.style = Paint.Style.FILL
                    fillPaint.color = Color.argb((cfg.bgDimPercent.coerceIn(0f, 0.80f) * 255f).toInt(), 6, 8, 14)
                    canvas.drawRect(0f, 0f, w, h, fillPaint)
                    ops++
                }
            }
            BackgroundKind.SOLID -> {
                fillPaint.reset()
                fillPaint.style = Paint.Style.FILL
                fillPaint.color = cfg.bgPrimaryHex.toInt()
                canvas.drawRect(0f, 0f, w, h, fillPaint)
                ops++
            }
            BackgroundKind.GRADIENT -> {
                val c1 = cfg.bgPrimaryHex.toInt()
                val c2 = cfg.bgSecondaryHex.toInt()
                val drift = sin(timeSec * 0.25f) * w * 0.08f
                val baseShader = if (cachedBgGradient != null && cachedBgW == w && cachedBgH == h && cachedBgC1 == c1 && cachedBgC2 == c2) {
                    cachedBgGradient!!
                } else {
                    LinearGradient(0f, 0f, w, h, c1, c2, Shader.TileMode.CLAMP).also {
                        cachedBgGradient = it
                        cachedBgW = w
                        cachedBgH = h
                        cachedBgC1 = c1
                        cachedBgC2 = c2
                    }
                }
                shaderMatrix.setTranslate(drift, 0f)
                baseShader.setLocalMatrix(shaderMatrix)
                fillPaint.reset()
                fillPaint.style = Paint.Style.FILL
                fillPaint.shader = baseShader
                canvas.drawRect(0f, 0f, w, h, fillPaint)
                fillPaint.shader = null
                ops++
            }
            BackgroundKind.IMAGE, BackgroundKind.VIDEO -> {
                if (bgBitmap != null && !bgBitmap.isRecycled) {
                    fillPaint.reset()
                    fillPaint.isAntiAlias = true
                    fillPaint.isFilterBitmap = true
                    val scale = max(w / bgBitmap.width.toFloat(), h / bgBitmap.height.toFloat())
                    val dw = bgBitmap.width * scale
                    val dh = bgBitmap.height * scale
                    scratchRect.set((w - dw) * 0.5f, (h - dh) * 0.5f, (w + dw) * 0.5f, (h + dh) * 0.5f)
                    canvas.drawBitmap(bgBitmap, null, scratchRect, fillPaint)
                    ops++
                } else {
                    fillPaint.reset()
                    fillPaint.color = cfg.bgPrimaryHex.toInt()
                    canvas.drawRect(0f, 0f, w, h, fillPaint)
                    ops++
                }
                val dimAlpha = (cfg.bgDimPercent.coerceIn(0f, 0.80f) * 255f).toInt()
                if (dimAlpha > 0) {
                    fillPaint.reset()
                    fillPaint.color = Color.argb(dimAlpha, 4, 6, 12)
                    canvas.drawRect(0f, 0f, w, h, fillPaint)
                    ops++
                }
            }
        }
        return ops
    }

    /**
     * Renders the active visual template T1..T5 as a pure function of (frame, beatTimestampsMs, timeMs, seed).
     * Returns (drawOps, boundingBox).
     */
    fun renderActiveTemplate(
        canvas: Canvas,
        w: Float,
        h: Float,
        cfg: TemplateConfig,
        frame: AudioAnalysisFrame,
        beatTimestampsMs: List<Long>,
        timeMs: Long,
        coverBitmap: Bitmap?,
        seed: Int = 1337,
        outBounds: RectF? = null
    ): Int {
        if (cfg.templateId == VisualTemplateId.NONE || w <= 2f || h <= 2f) return 0

        val u = min(w, h) * 0.5f
        val timeSec = timeMs / 1000f
        val kickPunch = computeKickPunch(timeMs, beatTimestampsMs, frame)
        val snareAccent = computeSnareAccent(frame)

        val cx = w * cfg.posX.coerceIn(0.15f, 0.85f)
        val cy = h * cfg.posY.coerceIn(0.15f, 0.85f)
        val scale = cfg.scale.coerceIn(0.5f, 2.0f)

        canvas.save()
        canvas.translate(cx, cy)
        canvas.scale(scale, scale)

        val ops = drawTemplateCore(
            canvas = canvas,
            u = u,
            templateId = cfg.templateId,
            variantId = cfg.variantId,
            frame = frame,
            timeSec = timeSec,
            kickPunch = kickPunch,
            snareAccent = snareAccent,
            stringArtKSpeed = cfg.stringArtKSpeed.coerceIn(0.05f, 0.45f),
            coverBitmap = coverBitmap,
            seed = seed
        )

        canvas.restore()

        val hitRadius = u * 0.58f * scale
        outBounds?.set(cx - hitRadius, cy - hitRadius, cx + hitRadius, cy + hitRadius)
        return ops
    }

    /**
     * Renders all 20 (5 templates x 4 variants) cells in a single shared Canvas for the live Picker sheet.
     * [selectedTemplate] and [selectedVariant] highlight the currently active cell.
     */
    fun renderTemplatePickerGrid(
        canvas: Canvas,
        width: Float,
        height: Float,
        columns: Int = 4,
        frame: AudioAnalysisFrame,
        beatTimestampsMs: List<Long>,
        timeMs: Long,
        coverBitmap: Bitmap?,
        selectedTemplate: VisualTemplateId,
        selectedVariant: TemplateVariantId,
        seed: Int = 1337
    ): Int {
        val templates = listOf(
            VisualTemplateId.T1_BLOB,
            VisualTemplateId.T2_HORNS,
            VisualTemplateId.T3_LINE_DISCS,
            VisualTemplateId.T4_SQUARE_SLIVERS,
            VisualTemplateId.T5_TRIANGLE
        )
        val variants = TemplateVariantId.entries
        val rows = templates.size
        val cols = min(columns, variants.size).coerceAtLeast(1)

        val gap = min(width, height) * 0.022f
        val cellW = (width - gap * (cols + 1)) / cols
        val cellH = (height - gap * (rows + 1)) / rows
        val cellU = min(cellW, cellH) * 0.44f
        val timeSec = timeMs / 1000f
        val kickPunch = computeKickPunch(timeMs, beatTimestampsMs, frame)
        val snareAccent = computeSnareAccent(frame)

        var totalOps = 0
        for (r in 0 until rows) {
            val tmpl = templates[r]
            for (c in 0 until cols) {
                val variant = variants[c]
                val left = gap + c * (cellW + gap)
                val top = gap + r * (cellH + gap)
                cellRect.set(left, top, left + cellW, top + cellH)
                val isSelected = tmpl == selectedTemplate && variant == selectedVariant

                // Card background
                fillPaint.reset()
                fillPaint.isAntiAlias = true
                fillPaint.color = if (isSelected) Color.rgb(18, 25, 40) else Color.rgb(12, 15, 24)
                canvas.drawRoundRect(cellRect, 14f, 14f, fillPaint)
                totalOps++

                // Border highlight
                strokePaint.reset()
                strokePaint.isAntiAlias = true
                strokePaint.style = Paint.Style.STROKE
                strokePaint.strokeWidth = if (isSelected) 3.5f else 1.5f
                strokePaint.color = if (isSelected) 0xFF00E5FF.toInt() else Color.argb(120, 60, 74, 98)
                canvas.drawRoundRect(cellRect, 14f, 14f, strokePaint)

                // Clip & draw live template miniature
                canvas.save()
                canvas.clipRect(cellRect)
                canvas.translate(cellRect.centerX(), cellRect.centerY() - cellH * 0.05f)
                totalOps += drawTemplateCore(
                    canvas = canvas,
                    u = cellU,
                    templateId = tmpl,
                    variantId = variant,
                    frame = frame,
                    timeSec = timeSec,
                    kickPunch = kickPunch,
                    snareAccent = snareAccent,
                    stringArtKSpeed = 0.32f,
                    coverBitmap = coverBitmap,
                    seed = seed + r * 31 + c * 7
                )
                canvas.restore()

                // Compact code badge (e.g. T1·V2)
                labelPaint.textSize = (cellH * 0.14f).coerceIn(18f, 30f)
                labelPaint.color = if (isSelected) 0xFF00E5FF.toInt() else Color.argb(215, 226, 232, 240)
                canvas.drawText(
                    "${tmpl.shortCode} · ${variant.shortCode}",
                    cellRect.left + cellW * 0.09f,
                    cellRect.bottom - cellH * 0.09f,
                    labelPaint
                )
                totalOps++
            }
        }
        return totalOps
    }

    /** Maps tap coordinates inside the picker Canvas back to (TemplateId, VariantId). */
    fun hitTestPickerCell(
        tapX: Float,
        tapY: Float,
        width: Float,
        height: Float,
        columns: Int = 4
    ): Pair<VisualTemplateId, TemplateVariantId>? {
        if (width <= 0f || height <= 0f) return null
        val templates = listOf(
            VisualTemplateId.T1_BLOB,
            VisualTemplateId.T2_HORNS,
            VisualTemplateId.T3_LINE_DISCS,
            VisualTemplateId.T4_SQUARE_SLIVERS,
            VisualTemplateId.T5_TRIANGLE
        )
        val variants = TemplateVariantId.entries
        val rows = templates.size
        val cols = min(columns, variants.size).coerceAtLeast(1)
        val gap = min(width, height) * 0.022f
        val cellW = (width - gap * (cols + 1)) / cols
        val cellH = (height - gap * (rows + 1)) / rows

        val col = ((tapX - gap) / (cellW + gap)).toInt()
        val row = ((tapY - gap) / (cellH + gap)).toInt()
        if (row !in 0 until rows || col !in 0 until cols) return null
        return templates[row] to variants[col]
    }

    private fun drawTemplateCore(
        canvas: Canvas,
        u: Float,
        templateId: VisualTemplateId,
        variantId: TemplateVariantId,
        frame: AudioAnalysisFrame,
        timeSec: Float,
        kickPunch: Float,
        snareAccent: Float,
        stringArtKSpeed: Float,
        coverBitmap: Bitmap?,
        seed: Int
    ): Int {
        var ops = 0
        val (c1, c2, rim) = resolveVariantColors(variantId)
        val palette = lastVariantPalette
        palette.primary = c1
        palette.secondary = c2
        palette.rim = rim
        palette.halo = Color.argb(220, 6, 8, 14)
        palette.whiteCore = variantId == TemplateVariantId.V2_WHITE_RIM

        // Cover dimensions: contain inside max 0.40u x 0.58u
        val maxCovW = 0.40f * u
        val maxCovH = 0.58f * u
        val covW: Float
        val covH: Float
        if (coverBitmap != null && !coverBitmap.isRecycled && coverBitmap.width > 0 && coverBitmap.height > 0) {
            val scale = min(maxCovW / coverBitmap.width.toFloat(), maxCovH / coverBitmap.height.toFloat())
            covW = coverBitmap.width * scale
            covH = coverBitmap.height * scale
        } else {
            covW = 0.38f * u
            covH = 0.38f * u
        }
        val coverDiagonal = hypot(covW, covH)
        val baseRadius = max(0.30f * u, 0.54f * coverDiagonal) * (1f + kickPunch * 0.06f)
        val minStroke = max(1.6f, 0.004f * u)
        val haloExtra = max(2.2f, 0.010f * u)

        when (templateId) {
            VisualTemplateId.T1_BLOB -> {
                ops += drawT1Blob(canvas, u, baseRadius, frame, timeSec, kickPunch, snareAccent, palette, variantId.ordinal, minStroke, haloExtra, seed)
            }
            VisualTemplateId.T2_HORNS -> {
                ops += drawT2Horns(canvas, u, baseRadius, frame, timeSec, kickPunch, snareAccent, palette, minStroke, haloExtra, seed)
            }
            VisualTemplateId.T3_LINE_DISCS -> {
                ops += drawT3LineDiscs(canvas, u, baseRadius, frame, timeSec, kickPunch, snareAccent, stringArtKSpeed, palette, minStroke, haloExtra, seed)
            }
            VisualTemplateId.T4_SQUARE_SLIVERS -> {
                ops += drawT4SquareSlivers(canvas, u, baseRadius, frame, timeSec, kickPunch, snareAccent, palette, minStroke, haloExtra)
            }
            VisualTemplateId.T5_TRIANGLE -> {
                ops += drawT5Triangle(canvas, u, baseRadius, frame, timeSec, kickPunch, snareAccent, palette, minStroke, haloExtra)
            }
            VisualTemplateId.NONE -> Unit
        }

        // Draw black backplate (alpha 0.92) + centered cover image / sleek plate
        val plateW = covW * 1.08f
        val plateH = covH * 1.08f
        coverRect.set(-plateW * 0.5f, -plateH * 0.5f, plateW * 0.5f, plateH * 0.5f)
        fillPaint.reset()
        fillPaint.isAntiAlias = true
        fillPaint.color = Color.argb(235, 8, 10, 16) // ~0.92 alpha
        canvas.drawRoundRect(coverRect, 0.025f * u, 0.025f * u, fillPaint)
        ops++

        coverRect.set(-covW * 0.5f, -covH * 0.5f, covW * 0.5f, covH * 0.5f)
        if (coverBitmap != null && !coverBitmap.isRecycled) {
            fillPaint.reset()
            fillPaint.isAntiAlias = true
            fillPaint.isFilterBitmap = true
            canvas.drawBitmap(coverBitmap, null, coverRect, fillPaint)
            ops++
        } else {
            val slot = variantId.ordinal.coerceIn(0, fallbackCoverShaders.lastIndex)
            val key = (c1.toLong() shl 32) xor (c2.toLong() and 0xFFFFFFFFL)
            val baseGrad = if (fallbackCoverShaders[slot] != null && fallbackCoverKeys[slot] == key) {
                fallbackCoverShaders[slot]!!
            } else {
                LinearGradient(-0.5f, -0.5f, 0.5f, 0.5f, c1, c2, Shader.TileMode.CLAMP).also {
                    fallbackCoverShaders[slot] = it
                    fallbackCoverKeys[slot] = key
                }
            }
            shaderMatrix.setScale(covW.coerceAtLeast(1f), covH.coerceAtLeast(1f))
            baseGrad.setLocalMatrix(shaderMatrix)
            fillPaint.reset()
            fillPaint.isAntiAlias = true
            fillPaint.shader = baseGrad
            fillPaint.alpha = 52
            canvas.drawRoundRect(coverRect, 0.02f * u, 0.02f * u, fillPaint)
            fillPaint.shader = null
            strokePaint.reset()
            strokePaint.isAntiAlias = true
            strokePaint.style = Paint.Style.STROKE
            strokePaint.strokeWidth = minStroke
            strokePaint.color = rim
            strokePaint.alpha = 175
            canvas.drawRoundRect(coverRect, 0.02f * u, 0.02f * u, strokePaint)
            ops += 2
        }
        return ops
    }

    private fun drawT1Blob(
        canvas: Canvas,
        u: Float,
        baseR: Float,
        frame: AudioAnalysisFrame,
        timeSec: Float,
        kickPunch: Float,
        snareAccent: Float,
        p: TemplatePalette,
        variantOrdinal: Int,
        minStroke: Float,
        haloExtra: Float,
        seed: Int
    ): Int {
        val bins = frame.spectrumBins
        val count = 72
        val phaseShift = hashFloat(seed) * 6.283f
        val path = scratchPath
        path.reset()

        for (i in 0 until count) {
            val theta = (i.toFloat() / count) * 2f * PI.toFloat()
            val binIdx = (i * bins.size / count).coerceIn(0, bins.lastIndex.coerceAtLeast(0))
            val spec = if (bins.isNotEmpty()) bins[binIdx] else 0f
            val h1 = sin(theta * 3f + timeSec * 1.4f + phaseShift) * 0.055f * u
            val h2 = cos(theta * 5f - timeSec * 1.1f) * (0.035f + snareAccent * 0.04f) * u
            val r = baseR * (1.06f + kickPunch * 0.09f) + h1 + h2 + spec * 0.16f * u
            val px = cos(theta) * r
            val py = sin(theta) * r
            blobPtsX[i] = px
            blobPtsY[i] = py
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        path.close()

        // Soft fringe glow (unit RadialGradient scaled via localMatrix -> zero per-frame allocation)
        val glowR = (baseR * 1.55f).coerceAtLeast(8f)
        val slot = variantOrdinal.coerceIn(0, t1GlowShaders.lastIndex)
        val glowKey = (p.primary.toLong() shl 32) xor (p.secondary.toLong() and 0xFFFFFFFFL)
        val glowShader = if (t1GlowShaders[slot] != null && t1GlowKeys[slot] == glowKey) {
            t1GlowShaders[slot]!!
        } else {
            RadialGradient(
                0f, 0f, 1f,
                intArrayOf(withAlpha(p.primary, 115), withAlpha(p.secondary, 45), Color.TRANSPARENT),
                t1GlowStops,
                Shader.TileMode.CLAMP
            ).also {
                t1GlowShaders[slot] = it
                t1GlowKeys[slot] = glowKey
            }
        }
        shaderMatrix.setScale(glowR, glowR)
        glowShader.setLocalMatrix(shaderMatrix)
        fillPaint.reset()
        fillPaint.isAntiAlias = true
        fillPaint.shader = glowShader
        canvas.drawCircle(0f, 0f, glowR, fillPaint)
        fillPaint.shader = null

        // Dark 0.01u halo under crisp rim
        haloPaint.strokeWidth = minStroke * 1.6f + haloExtra
        haloPaint.color = p.halo
        canvas.drawPath(path, haloPaint)

        strokePaint.reset()
        strokePaint.isAntiAlias = true
        strokePaint.style = Paint.Style.STROKE
        strokePaint.strokeWidth = max(minStroke, 0.008f * u)
        strokePaint.color = if (p.whiteCore) p.rim else p.primary
        canvas.drawPath(path, strokePaint)

        // Inner accent contour
        strokePaint.strokeWidth = minStroke
        strokePaint.color = p.secondary
        strokePaint.alpha = 185
        canvas.save()
        canvas.scale(0.92f, 0.92f)
        canvas.drawPath(path, strokePaint)
        canvas.restore()
        return 4
    }

    private fun drawT2Horns(
        canvas: Canvas,
        u: Float,
        baseR: Float,
        frame: AudioAnalysisFrame,
        timeSec: Float,
        kickPunch: Float,
        snareAccent: Float,
        p: TemplatePalette,
        minStroke: Float,
        haloExtra: Float,
        seed: Int
    ): Int {
        val bins = frame.spectrumBins
        val steps = 36
        val path = scratchPath
        var ops = 0

        for (side in -1..1 step 2) {
            path.reset()
            for (i in 0 until steps) {
                val frac = i.toFloat() / (steps - 1)
                val binIdx = (frac * (bins.size - 1).coerceAtLeast(0)).toInt()
                val spec = if (bins.isNotEmpty()) bins[binIdx] else 0f
                val angle = (-PI.toFloat() * 0.48f) + frac * PI.toFloat() * 0.96f
                val flare = sin(frac * PI.toFloat()) * (0.14f * u + spec * 0.20f * u + snareAccent * 0.08f * u)
                val wave = sin(frac * 7f + timeSec * 1.8f + hashFloat(seed)) * 0.018f * u
                val r = baseR * (1.04f + kickPunch * 0.06f) + flare + wave
                val x = side * cos(angle) * r
                val y = sin(angle) * r
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            // Outer stroke with halo
            haloPaint.strokeWidth = minStroke * 1.8f + haloExtra
            haloPaint.color = p.halo
            canvas.drawPath(path, haloPaint)

            strokePaint.reset()
            strokePaint.isAntiAlias = true
            strokePaint.style = Paint.Style.STROKE
            strokePaint.strokeCap = Paint.Cap.ROUND
            strokePaint.strokeWidth = max(minStroke, 0.011f * u)
            strokePaint.color = if (side < 0) p.primary else p.secondary
            canvas.drawPath(path, strokePaint)

            // Crisp white rim overlay
            strokePaint.strokeWidth = minStroke
            strokePaint.color = p.rim
            strokePaint.alpha = if (p.whiteCore) 245 else 170
            canvas.drawPath(path, strokePaint)
            ops += 3
        }
        return ops
    }

    private fun drawT3LineDiscs(
        canvas: Canvas,
        u: Float,
        baseR: Float,
        frame: AudioAnalysisFrame,
        timeSec: Float,
        kickPunch: Float,
        snareAccent: Float,
        stringArtKSpeed: Float,
        p: TemplatePalette,
        minStroke: Float,
        haloExtra: Float,
        seed: Int
    ): Int {
        // String-art lines (speed strictly <= 0.45/s) + pulsing discs
        val cappedSpeed = min(stringArtKSpeed, 0.45f)
        val chordCount = 24
        val twist = timeSec * cappedSpeed * 2.0f + hashFloat(seed)

        strokePaint.reset()
        strokePaint.isAntiAlias = true
        strokePaint.style = Paint.Style.STROKE
        strokePaint.strokeWidth = minStroke
        val outerR = baseR * (1.28f + kickPunch * 0.07f)

        for (i in 0 until chordCount) {
            val a1 = (i.toFloat() / chordCount) * 2f * PI.toFloat()
            val a2 = a1 + 2.15f + 0.35f * sin(twist + i * 0.25f)
            val x1 = cos(a1) * outerR
            val y1 = sin(a1) * outerR
            val x2 = cos(a2) * outerR
            val y2 = sin(a2) * outerR
            strokePaint.color = if (i % 2 == 0) withAlpha(p.primary, 130) else withAlpha(p.secondary, 130)
            canvas.drawLine(x1, y1, x2, y2, strokePaint)
        }

        // Concentric pulsing vinyl discs with 0.01u dark halo
        for (ring in 0 until 3) {
            val rr = baseR * (0.98f + ring * 0.14f + kickPunch * 0.04f + snareAccent * 0.02f)
            haloPaint.strokeWidth = minStroke * 1.4f + haloExtra
            haloPaint.color = p.halo
            canvas.drawCircle(0f, 0f, rr, haloPaint)

            strokePaint.strokeWidth = if (ring == 0) max(minStroke, 0.008f * u) else minStroke
            strokePaint.color = when (ring) {
                0 -> p.rim
                1 -> p.primary
                else -> p.secondary
            }
            strokePaint.alpha = 230 - ring * 45
            canvas.drawCircle(0f, 0f, rr, strokePaint)
        }
        return 4
    }

    private fun drawT4SquareSlivers(
        canvas: Canvas,
        u: Float,
        baseR: Float,
        frame: AudioAnalysisFrame,
        timeSec: Float,
        kickPunch: Float,
        snareAccent: Float,
        p: TemplatePalette,
        minStroke: Float,
        haloExtra: Float
    ): Int {
        val bins = frame.spectrumBins
        val halfSide = baseR * (0.92f + kickPunch * 0.05f)
        val sliversPerEdge = 12
        val rotDeg = (timeSec * 8f) % 360f

        canvas.save()
        canvas.rotate(rotDeg)

        // Base square frame halo + rim
        scratchRect.set(-halfSide, -halfSide, halfSide, halfSide)
        haloPaint.strokeWidth = minStroke * 1.5f + haloExtra
        haloPaint.color = p.halo
        canvas.drawRect(scratchRect, haloPaint)

        strokePaint.reset()
        strokePaint.isAntiAlias = true
        strokePaint.style = Paint.Style.STROKE
        strokePaint.strokeCap = Paint.Cap.ROUND
        strokePaint.strokeWidth = max(minStroke, 0.007f * u)
        strokePaint.color = p.rim
        canvas.drawRect(scratchRect, strokePaint)

        // Slivers perpendicular to the 4 edges
        val barThickness = max(minStroke, 0.007f * u)
        for (edge in 0 until 4) {
            canvas.save()
            canvas.rotate(edge * 90f)
            for (s in 0 until sliversPerEdge) {
                val frac = (s + 0.5f) / sliversPerEdge
                val binIdx = ((edge * sliversPerEdge + s) * bins.size / (4 * sliversPerEdge))
                    .coerceIn(0, bins.lastIndex.coerceAtLeast(0))
                val energy = if (bins.isNotEmpty()) bins[binIdx] else 0.1f
                val len = (0.04f + energy * 0.22f + snareAccent * 0.05f) * u
                val x = -halfSide + frac * (halfSide * 2f)
                val y0 = -halfSide - 0.015f * u
                val y1 = y0 - len

                haloPaint.strokeWidth = barThickness + haloExtra
                haloPaint.color = p.halo
                canvas.drawLine(x, y0, x, y1, haloPaint)

                strokePaint.strokeWidth = barThickness
                strokePaint.color = if (p.whiteCore) p.rim else lerpColor(p.primary, p.secondary, frac)
                canvas.drawLine(x, y0, x, y1, strokePaint)
            }
            canvas.restore()
        }
        canvas.restore()
        return 6
    }

    private fun drawT5Triangle(
        canvas: Canvas,
        u: Float,
        baseR: Float,
        frame: AudioAnalysisFrame,
        timeSec: Float,
        kickPunch: Float,
        snareAccent: Float,
        p: TemplatePalette,
        minStroke: Float,
        haloExtra: Float
    ): Int {
        val bins = frame.spectrumBins
        val r = baseR * (1.16f + kickPunch * 0.08f)
        val rot = -PI.toFloat() * 0.5f + sin(timeSec * 0.4f) * 0.08f
        val vx = triVx
        val vy = triVy
        val path = scratchPath
        path.reset()
        for (k in 0 until 3) {
            val a = rot + k * (2f * PI.toFloat() / 3f)
            vx[k] = cos(a) * r
            vy[k] = sin(a) * r
            if (k == 0) path.moveTo(vx[k], vy[k]) else path.lineTo(vx[k], vy[k])
        }
        path.close()

        haloPaint.strokeWidth = minStroke * 1.6f + haloExtra
        haloPaint.color = p.halo
        canvas.drawPath(path, haloPaint)

        strokePaint.reset()
        strokePaint.isAntiAlias = true
        strokePaint.style = Paint.Style.STROKE
        strokePaint.strokeCap = Paint.Cap.ROUND
        strokePaint.strokeWidth = max(minStroke, 0.008f * u)
        strokePaint.color = p.rim
        canvas.drawPath(path, strokePaint)

        // Normal bars along the 3 triangle faces
        val barsPerSide = 12
        for (edge in 0 until 3) {
            val xA = vx[edge]
            val yA = vy[edge]
            val xB = vx[(edge + 1) % 3]
            val yB = vy[(edge + 1) % 3]
            val dx = xB - xA
            val dy = yB - yA
            val edgeLen = hypot(dx, dy).coerceAtLeast(1f)
            // Outward normal
            var nx = dy / edgeLen
            var ny = -dx / edgeLen
            val midX = (xA + xB) * 0.5f
            val midY = (yA + yB) * 0.5f
            if (nx * midX + ny * midY < 0f) {
                nx = -nx
                ny = -ny
            }
            for (s in 1 until barsPerSide) {
                val frac = s.toFloat() / barsPerSide
                val binIdx = ((edge * barsPerSide + s) * bins.size / (3 * barsPerSide))
                    .coerceIn(0, bins.lastIndex.coerceAtLeast(0))
                val energy = if (bins.isNotEmpty()) bins[binIdx] else 0.1f
                val len = (0.035f + energy * 0.19f + snareAccent * 0.05f) * u
                val bx = xA + dx * frac
                val by = yA + dy * frac
                val ex = bx + nx * len
                val ey = by + ny * len

                haloPaint.strokeWidth = max(minStroke, 0.006f * u) + haloExtra
                haloPaint.color = p.halo
                canvas.drawLine(bx, by, ex, ey, haloPaint)

                strokePaint.strokeWidth = max(minStroke, 0.006f * u)
                strokePaint.color = if (p.whiteCore) p.rim else lerpColor(p.primary, p.secondary, frac)
                canvas.drawLine(bx, by, ex, ey, strokePaint)
            }
        }
        return 5
    }

    /**
     * Exact kickPunch curve: a < 0.04 -> a/0.04; else exp(-(a - 0.04)/0.20),
     * accumulated cleanly across the most recent 3 beats with flash-safety cap (<= 2 flashes/sec).
     */
    private fun computeKickPunch(timeMs: Long, beats: List<Long>, frame: AudioAnalysisFrame): Float {
        if (beats.isEmpty()) {
            return (frame.beatEvent * 0.65f).coerceIn(0f, 1f)
        }
        var sum = 0f
        var count = 0
        // Scan backward for last <= 3 beats before or at timeMs
        val idx = beats.binarySearch(timeMs).let { if (it >= 0) it else (-it - 2) }
        var cur = idx
        var prevUsedBeatMs = Long.MAX_VALUE
        while (cur >= 0 && count < 3) {
            val beatMs = beats[cur]
            if (prevUsedBeatMs - beatMs >= 450L) { // Enforce <= 2 flashes/sec safety spacing
                val a = ((timeMs - beatMs) / 1000f).coerceAtLeast(0f)
                if (a <= 0.85f) {
                    val v = if (a < 0.04f) a / 0.04f else exp(-(a - 0.04f) / 0.20f)
                    sum += v
                    prevUsedBeatMs = beatMs
                    count++
                }
            }
            cur--
        }
        return sum.coerceIn(0f, 1.15f)
    }

    private fun computeSnareAccent(frame: AudioAnalysisFrame): Float {
        val hi = (frame.getBand("high_mid") + frame.getBand("presence")) * 0.5f
        return (frame.spectralFlux * 0.6f + hi * 0.4f).coerceIn(0f, 1f)
    }

    private fun withAlpha(argb: Int, alpha: Int): Int =
        Color.argb(alpha.coerceIn(0, 255), Color.red(argb), Color.green(argb), Color.blue(argb))

    private fun lerpColor(c1: Int, c2: Int, t: Float): Int {
        val f = t.coerceIn(0f, 1f)
        val r = (Color.red(c1) + (Color.red(c2) - Color.red(c1)) * f).toInt()
        val g = (Color.green(c1) + (Color.green(c2) - Color.green(c1)) * f).toInt()
        val b = (Color.blue(c1) + (Color.blue(c2) - Color.blue(c1)) * f).toInt()
        return Color.argb(255, r, g, b)
    }

    private fun hashFloat(seed: Int): Float {
        var x = seed
        x = (x xor (x shl 13))
        x = (x xor (x ushr 17))
        x = (x xor (x shl 5))
        return ((x and 0x7FFFFFFF) % 10000) / 10000f
    }
}
