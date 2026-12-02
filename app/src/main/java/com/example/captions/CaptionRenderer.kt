package com.example.captions

import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import com.example.model.CaptionHighlightMode
import java.util.Locale
import com.example.model.CaptionInAnimation
import com.example.model.CaptionLoopAnimation
import com.example.model.CaptionOutAnimation
import com.example.model.CaptionPositionPreset
import com.example.model.CaptionSegment
import com.example.model.CaptionStyleConfig
import com.example.model.CaptionTrack
import com.example.model.CaptionWord
import com.example.model.TypographyFont
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

private data class PreparedWordBox(
    val word: CaptionWord,
    val displayText: String,
    val lineIndex: Int,
    val xLeftRel: Float, // relative to block horizontal center
    val width: Float
)

private data class PreparedCaptionLayout(
    val cacheKey: String,
    val lines: List<String>,
    val lineWidths: FloatArray,
    val words: List<PreparedWordBox>,
    val textSizePx: Float,
    val lineHeightPx: Float,
    val totalHeightPx: Float,
    val blockWidthPx: Float,
    val ascent: Float,
    val descent: Float
)

/**
 * Deterministic, pure-function-of-t caption overlay renderer.
 * Layout is cached per caption+style+dimensions on CPU (zero per-frame text wrapping allocations);
 * all timing, easing, highlight sweep, and safe-area clamping are evaluated per frame from audio clock t.
 */
class CaptionRenderer(
    private val typefaceProvider: (TypographyFont, Boolean) -> Typeface
) {
    private val layoutCache = object : LinkedHashMap<String, PreparedCaptionLayout>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, PreparedCaptionLayout>?): Boolean {
            return size > 64
        }
    }
    private val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.LEFT }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
        textAlign = Paint.Align.LEFT
    }
    private val scratchRect = RectF()
    private val scratchWordRect = RectF()

    fun clearCache() {
        layoutCache.clear()
    }

    /**
     * Renders the active caption track at audio clock time [timeMs] as the final overlay pass.
     * Returns the number of draw operations executed (for Dev HUD telemetry).
     */
    fun renderCaptions(
        canvas: Canvas,
        width: Int,
        height: Int,
        track: CaptionTrack?,
        globalStyle: CaptionStyleConfig,
        timeMs: Long,
        reducedMotion: Boolean = false
    ): Int {
        if (track == null || track.segments.isEmpty() || width <= 0 || height <= 0) return 0
        val tSec = (timeMs - track.offsetMs - track.leadInMs) / 1000f

        // Binary search / linear scan for active segment(s) on audio clock
        var activeSeg: CaptionSegment? = null
        var activeIndex = -1
        for (i in track.segments.indices) {
            val s = track.segments[i]
            if (tSec in s.start..s.end) {
                activeSeg = s
                activeIndex = i
                break
            }
        }
        val seg = activeSeg ?: return 0
        val style = seg.styleOverride ?: globalStyle
        val u = min(width, height) * 0.5f

        // Conservative safe area (proportional to 870x1186 on 1080x1920)
        val safeLeft = width * (105f / 1080f)
        val safeRight = width * (1f - 105f / 1080f)
        val safeTop = height * (367f / 1920f).coerceAtMost(0.14f)
        val safeBottom = height * (1f - 0.12f)
        val safeWidth = (safeRight - safeLeft).coerceAtLeast(width * 0.70f)

        val layout = getOrPrepareLayout(seg, style, width, height, u, safeWidth)
        if (layout.lines.isEmpty()) return 0

        val dur = (seg.end - seg.start).coerceAtLeast(0.05f)
        var dIn = style.inAnimation.defaultDurationMs / 1000f
        var dOut = style.outAnimation.defaultDurationMs / 1000f
        if (dIn + dOut > 0.6f * dur && (dIn + dOut) > 0f) {
            val scale = (0.6f * dur) / (dIn + dOut)
            dIn *= scale
            dOut *= scale
        }

        val pIn = if (dIn > 0.001f) ((tSec - seg.start) / dIn).coerceIn(0f, 1f) else 1f
        val pOut = if (dOut > 0.001f) ((tSec - (seg.end - dOut)) / dOut).coerceIn(0f, 1f) else 0f

        val padPx = style.boxPaddingU * u
        val cornerPx = style.boxCornerU * u

        val targetY = when (style.positionPreset) {
            CaptionPositionPreset.TOP -> max(safeTop + layout.totalHeightPx * 0.5f + padPx, height * 0.22f)
            CaptionPositionPreset.CENTER -> height * 0.5f
            CaptionPositionPreset.BOTTOM -> min(safeBottom - layout.totalHeightPx * 0.5f - padPx, height * style.posY)
        }
        val targetX = (width * style.posX).coerceIn(
            safeLeft + layout.blockWidthPx * 0.5f + padPx,
            safeRight - layout.blockWidthPx * 0.5f - padPx
        )

        var captionAlpha = 1f
        var offsetX = 0f
        var offsetY = 0f
        var scaleX = 1f
        var scaleY = 1f
        var rotDeg = 0f
        var boxScaleX = 1f

        if (!reducedMotion) {
            when (style.inAnimation) {
                CaptionInAnimation.FADE -> {
                    captionAlpha *= easeOutCubic(pIn)
                }
                CaptionInAnimation.SLIDE_UP -> {
                    val e = easeOutCubic(pIn)
                    captionAlpha *= e
                    offsetY += 0.06f * u * (1f - e)
                }
                CaptionInAnimation.SLIDE_DOWN -> {
                    val e = easeOutCubic(pIn)
                    captionAlpha *= e
                    offsetY -= 0.06f * u * (1f - e)
                }
                CaptionInAnimation.SLIDE_LEFT -> {
                    val e = easeOutCubic(pIn)
                    captionAlpha *= e
                    offsetX += 0.08f * u * (1f - e)
                }
                CaptionInAnimation.SLIDE_RIGHT -> {
                    val e = easeOutCubic(pIn)
                    captionAlpha *= e
                    offsetX -= 0.08f * u * (1f - e)
                }
                CaptionInAnimation.POP -> {
                    val s = 0.6f + 0.4f * easeOutBack(pIn)
                    scaleX *= s
                    scaleY *= s
                    captionAlpha *= (pIn / 0.4f).coerceIn(0f, 1f)
                }
                CaptionInAnimation.ROTATE_IN -> {
                    val e = easeOutBack(pIn)
                    rotDeg += -8f * (1f - e)
                    val s = 0.9f + 0.1f * e
                    scaleX *= s
                    scaleY *= s
                    captionAlpha *= (pIn / 0.5f).coerceIn(0f, 1f)
                }
                CaptionInAnimation.BOX_WIPE -> {
                    val boxT = if (dIn > 0.001f) ((tSec - seg.start) / (dIn * 0.62f)).coerceIn(0f, 1f) else 1f
                    boxScaleX = easeOutCubic(boxT)
                    val textT = if (dIn > 0.001f) ((tSec - (seg.start + dIn * 0.5f)) / (dIn * 0.5f)).coerceIn(0f, 1f) else 1f
                    captionAlpha *= easeOutCubic(textT)
                }
                CaptionInAnimation.GLITCH_IN -> {
                    // Capped at 120ms, once per caption
                    val glitchT = ((tSec - seg.start) / 0.12f).coerceIn(0f, 1f)
                    if (glitchT < 1f) {
                        val h = seededRand(activeIndex, (glitchT * 12f).toInt(), 7)
                        offsetX += (h - 0.5f) * 0.008f * u
                    }
                    captionAlpha *= (glitchT * 2.5f).coerceIn(0f, 1f)
                }
                else -> Unit
            }

            when (style.outAnimation) {
                CaptionOutAnimation.FADE_OUT -> {
                    captionAlpha *= (1f - easeInCubic(pOut))
                }
                CaptionOutAnimation.SLIDE_DOWN_OUT -> {
                    val e = easeInCubic(pOut)
                    captionAlpha *= (1f - e)
                    offsetY += 0.04f * u * e
                }
                CaptionOutAnimation.POP_OUT -> {
                    val e = easeInCubic(pOut)
                    val s = 1f - 0.2f * e
                    scaleX *= s
                    scaleY *= s
                    captionAlpha *= (1f - e)
                }
                CaptionOutAnimation.CUT -> Unit
                else -> Unit
            }

            if (style.loopAnimation == CaptionLoopAnimation.BREATHE) {
                val breathe = 1.0f + 0.015f * (1f - cos(2f * PI.toFloat() * (tSec / 1.6f)))
                scaleX *= breathe
                scaleY *= breathe
            }
        }

        if (captionAlpha <= 0.01f) return 0

        var drawOps = 0
        canvas.save()
        canvas.translate(targetX + offsetX, targetY + offsetY)
        if (abs(rotDeg) > 0.01f) canvas.rotate(rotDeg)
        if (abs(scaleX - 1f) > 0.001f || abs(scaleY - 1f) > 0.001f) canvas.scale(scaleX, scaleY)

        val topY = -layout.totalHeightPx * 0.5f
        val halfBlockW = layout.blockWidthPx * 0.5f

        // 1. Optional rounded background box (ensures >= 4.5:1 contrast over busy video)
        val effectiveBox = style.boxEnabled
        if (style.boxEnabled) {
            scratchRect.set(-halfBlockW - padPx, topY - padPx, halfBlockW + padPx, -topY + padPx)
            if (boxScaleX < 0.999f) {
                scratchRect.right = scratchRect.left + scratchRect.width() * boxScaleX
            }
            val boxCol = style.boxColorHex.toInt()
            boxPaint.color = Color.argb(
                (255f * style.boxAlpha * captionAlpha).toInt().coerceIn(0, 255),
                Color.red(boxCol),
                Color.green(boxCol),
                Color.blue(boxCol)
            )
            canvas.drawRoundRect(scratchRect, cornerPx, cornerPx, boxPaint)
            drawOps++
        }

        // Configure shared text & stroke paints
        val typeface = typefaceProvider(style.fontFamily, style.bold)
        textPaint.typeface = typeface
        textPaint.textSize = layout.textSizePx
        textPaint.letterSpacing = style.letterSpacing

        val minStrokePx = max(0.004f * u, style.outlineWidthU * u)
        strokePaint.typeface = typeface
        strokePaint.textSize = layout.textSizePx
        strokePaint.letterSpacing = style.letterSpacing
        strokePaint.strokeWidth = minStrokePx

        // Determine active word index for highlights
        val activeWordIdx = findActiveWordIndex(layout.words, tSec)

        // 2. Active Word Box background pass (smooth 80ms interpolation between words)
        if (style.highlightMode == CaptionHighlightMode.ACTIVE_WORD_BOX && activeWordIdx >= 0 && layout.words.isNotEmpty()) {
            val aw = layout.words[activeWordIdx]
            val prevIdx = (activeWordIdx - 1).coerceAtLeast(0)
            val prevW = layout.words[prevIdx]
            val glideT = if (activeWordIdx > 0) ((tSec - aw.word.start) / 0.08f).coerceIn(0f, 1f) else 1f
            val ge = easeOutCubic(glideT)
            val prevLineY = topY + prevW.lineIndex * layout.lineHeightPx
            val curLineY = topY + aw.lineIndex * layout.lineHeightPx
            val bx = prevW.xLeftRel + (aw.xLeftRel - prevW.xLeftRel) * ge
            val bw = prevW.width + (aw.width - prevW.width) * ge
            val by = prevLineY + (curLineY - prevLineY) * ge
            val wPad = padPx * 0.55f
            scratchWordRect.set(bx - wPad, by - wPad * 0.25f, bx + bw + wPad, by + layout.lineHeightPx + wPad * 0.1f)
            val hl = style.highlightColorHex.toInt()
            boxPaint.color = Color.argb(
                (255f * captionAlpha).toInt().coerceIn(0, 255),
                Color.red(hl),
                Color.green(hl),
                Color.blue(hl)
            )
            canvas.drawRoundRect(scratchWordRect, cornerPx * 0.7f, cornerPx * 0.7f, boxPaint)
            drawOps++
        }

        // 3. Render words/characters with deterministic shader-style per-frame timing
        val totalChars = layout.words.sumOf { it.displayText.length }.coerceAtLeast(1)
        val twRevealDur = min(0.7f * dur, totalChars * 0.035f).coerceAtLeast(0.05f)
        val visibleCharsCount = when {
            style.inAnimation == CaptionInAnimation.TYPEWRITER && tSec < seg.start + twRevealDur ->
                (((tSec - seg.start) / twRevealDur).coerceIn(0f, 1f) * totalChars).toInt()
            style.outAnimation == CaptionOutAnimation.TYPEWRITER_OUT && pOut > 0f ->
                ((1f - pOut) * totalChars).toInt()
            else -> Int.MAX_VALUE
        }

        val fillCol = style.fillColorHex.toInt()
        val hlCol = style.highlightColorHex.toInt()
        val boxTextCol = style.activeBoxTextColorHex.toInt()
        val outlineCol = ensureContrastOutlineColor(fillCol, style.outlineColorHex.toInt(), effectiveBox)
        var charCursor = 0
        var caretX = 0f
        var caretY = topY - layout.ascent
        var caretShown = false

        for (wi in layout.words.indices) {
            val wb = layout.words[wi]
            val wStart = wb.word.start
            val wEnd = wb.word.end.coerceAtLeast(wStart + 0.04f)
            val lineBaselineY = topY + wb.lineIndex * layout.lineHeightPx - layout.ascent

            // Word-level alpha & offset
            var wordAlpha = captionAlpha
            var wordOffsetY = 0f
            var wordScale = 1f

            if (!reducedMotion) {
                when (style.inAnimation) {
                    CaptionInAnimation.WORD_REVEAL -> {
                        val wt = ((tSec - wStart) / 0.12f).coerceIn(0f, 1f)
                        val e = easeOutCubic(wt)
                        wordAlpha *= e
                        wordOffsetY += 0.02f * u * (1f - e)
                    }
                    CaptionInAnimation.BOUNCE -> {
                        val wt = ((tSec - wStart) / 0.18f).coerceIn(0f, 1f)
                        val e = easeOutBack(wt)
                        wordOffsetY += -0.03f * u * (1f - e)
                        wordAlpha *= (wt / 0.25f).coerceIn(0f, 1f)
                    }
                    else -> Unit
                }
                if (style.outAnimation == CaptionOutAnimation.WORD_FADE && pOut > 0f) {
                    val wordOutT = ((tSec - (seg.end - dOut + wi * 0.08f)) / 0.12f).coerceIn(0f, 1f)
                    wordAlpha *= (1f - easeInCubic(wordOutT))
                }
            }

            if (style.highlightMode == CaptionHighlightMode.ACTIVE_WORD_POP && wi == activeWordIdx && !reducedMotion) {
                val p = ((tSec - wStart) / (wEnd - wStart)).coerceIn(0f, 1f)
                val bump = sin(p * PI.toFloat())
                wordScale *= (1f + 0.12f * bump)
            }

            // Typewriter clipping per word
            val wordText = wb.displayText
            val remainingChars = (visibleCharsCount - charCursor).coerceAtLeast(0)
            val drawnText = if (remainingChars >= wordText.length) wordText else wordText.substring(0, remainingChars)
            if (!caretShown && remainingChars < wordText.length && style.inAnimation == CaptionInAnimation.TYPEWRITER) {
                caretX = wb.xLeftRel + textPaint.measureText(drawnText)
                caretY = lineBaselineY
                caretShown = true
            }
            charCursor += wordText.length
            if (drawnText.isEmpty() || wordAlpha <= 0.01f) continue

            val wxCenter = wb.xLeftRel + wb.width * 0.5f
            canvas.save()
            canvas.translate(wxCenter, lineBaselineY + wordOffsetY)
            if (abs(wordScale - 1f) > 0.001f) {
                canvas.scale(wordScale, wordScale)
            }
            val drawX = -wb.width * 0.5f

            // Stagger Rise per character
            if (style.inAnimation == CaptionInAnimation.STAGGER_RISE && pIn < 1f && !reducedMotion) {
                var cx = drawX
                val baseWordCharIdx = charCursor - wordText.length
                for (ci in drawnText.indices) {
                    val chStr = drawnText.substring(ci, ci + 1)
                    val chStart = seg.start + (baseWordCharIdx + ci) * 0.025f
                    val ct = ((tSec - chStart) / 0.20f).coerceIn(0f, 1f)
                    val ce = easeOutCubic(ct)
                    val cyOff = 0.04f * u * (1f - ce)
                    val ca = (wordAlpha * ce).coerceIn(0f, 1f)
                    drawWordGlyphs(canvas, chStr, cx, cyOff, fillCol, outlineCol, style, ca, u)
                    cx += textPaint.measureText(chStr)
                }
            } else {
                // Glitch RGB split (max 120ms, once per caption)
                if (style.inAnimation == CaptionInAnimation.GLITCH_IN && (tSec - seg.start) < 0.12f && !reducedMotion) {
                    val gOff = 0.004f * u
                    drawWordGlyphs(canvas, drawnText, drawX - gOff, 0f, Color.CYAN, outlineCol, style, wordAlpha * 0.55f, u)
                    drawWordGlyphs(canvas, drawnText, drawX + gOff, 0f, Color.MAGENTA, outlineCol, style, wordAlpha * 0.55f, u)
                }

                val wordFillColor = when {
                    style.highlightMode == CaptionHighlightMode.ACTIVE_WORD_BOX && wi == activeWordIdx -> boxTextCol
                    style.highlightMode == CaptionHighlightMode.ACTIVE_WORD_POP && wi == activeWordIdx -> hlCol
                    else -> fillCol
                }

                drawWordGlyphs(canvas, drawnText, drawX, 0f, wordFillColor, outlineCol, style, wordAlpha, u)

                // Karaoke sweep highlight pass
                if (style.highlightMode == CaptionHighlightMode.KARAOKE_SWEEP && tSec >= wStart) {
                    val sweepFrac = ((tSec - wStart) / (wEnd - wStart)).coerceIn(0f, 1f)
                    canvas.save()
                    canvas.clipRect(drawX, layout.ascent - 6f, drawX + wb.width * sweepFrac, layout.descent + 6f)
                    drawWordGlyphs(canvas, drawnText, drawX, 0f, hlCol, outlineCol, style, captionAlpha, u, drawOutline = false)
                    canvas.restore()
                }

                // Underline Grow highlight pass
                if (style.highlightMode == CaptionHighlightMode.UNDERLINE_GROW && wi == activeWordIdx) {
                    val prog = ((tSec - wStart) / (wEnd - wStart)).coerceIn(0f, 1f)
                    val lineThick = max(0.004f * u, layout.textSizePx * 0.09f)
                    boxPaint.color = Color.argb(
                        (255f * wordAlpha).toInt().coerceIn(0, 255),
                        Color.red(hlCol),
                        Color.green(hlCol),
                        Color.blue(hlCol)
                    )
                    val ulY = layout.descent * 0.55f
                    canvas.drawRect(drawX, ulY, drawX + wb.width * easeOutCubic(prog), ulY + lineThick, boxPaint)
                }
            }
            canvas.restore()
            drawOps++
        }

        // Typewriter optional caret (width 0.004u)
        if (style.inAnimation == CaptionInAnimation.TYPEWRITER && caretShown) {
            val blink = ((tSec * 2.5f).toInt() % 2 == 0)
            if (blink) {
                val caretW = max(0.004f * u, 2f)
                boxPaint.color = Color.argb((255f * captionAlpha).toInt().coerceIn(0, 255), Color.red(fillCol), Color.green(fillCol), Color.blue(fillCol))
                canvas.drawRect(caretX + 2f, caretY + layout.ascent, caretX + 2f + caretW, caretY + layout.descent, boxPaint)
            }
        }

        canvas.restore()
        return drawOps.coerceAtLeast(1)
    }

    private fun drawWordGlyphs(
        canvas: Canvas,
        text: String,
        x: Float,
        y: Float,
        fillColor: Int,
        outlineColor: Int,
        style: CaptionStyleConfig,
        alpha: Float,
        u: Float,
        drawOutline: Boolean = true
    ) {
        val fillAlphaInt = ((Color.alpha(fillColor) / 255f) * alpha * 255f).toInt().coerceIn(0, 255)
        if (drawOutline && style.outlineAlpha > 0.02f) {
            strokePaint.color = Color.argb(
                (style.outlineAlpha * alpha * 255f).toInt().coerceIn(0, 255),
                Color.red(outlineColor),
                Color.green(outlineColor),
                Color.blue(outlineColor)
            )
            if (style.shadowAlpha > 0.05f) {
                strokePaint.setShadowLayer(
                    style.shadowBlurU * u,
                    style.shadowOffsetU * u,
                    style.shadowOffsetU * u,
                    Color.argb((style.shadowAlpha * alpha * 255f).toInt().coerceIn(0, 255), 0, 0, 0)
                )
            }
            canvas.drawText(text, x, y, strokePaint)
            strokePaint.clearShadowLayer()
        }
        textPaint.color = Color.argb(fillAlphaInt, Color.red(fillColor), Color.green(fillColor), Color.blue(fillColor))
        canvas.drawText(text, x, y, textPaint)
    }

    private fun getOrPrepareLayout(
        seg: CaptionSegment,
        style: CaptionStyleConfig,
        width: Int,
        height: Int,
        u: Float,
        safeWidth: Float
    ): PreparedCaptionLayout {
        val key = "${seg.id}|${seg.text}|${seg.start}|${seg.end}|${seg.words.hashCode()}|${style.fontFamily.name}|${style.bold}|${style.sizeU}|${style.lineHeight}|${style.uppercase}|${style.letterSpacing}|${width}x${height}"
        layoutCache[key]?.let { return it }

        val typeface = typefaceProvider(style.fontFamily, style.bold)
        textPaint.typeface = typeface
        textPaint.letterSpacing = style.letterSpacing

        val maxAllowedWidth = safeWidth * 0.90f
        val baseSizePx = (style.sizeU.coerceIn(0.04f, 0.14f) * u)
        var chosenSizePx = baseSizePx
        textPaint.textSize = chosenSizePx

        val displayStr = if (style.uppercase) seg.text.uppercase(Locale.US) else seg.text
        var lines = wrapToMaxWidth(displayStr, maxAllowedWidth)
        // Shrink down to 70% before wrapping to a 3rd line
        if (lines.size > 2) {
            chosenSizePx = baseSizePx * 0.70f
            textPaint.textSize = chosenSizePx
            lines = wrapToMaxWidth(displayStr, maxAllowedWidth)
        } else if (lines.isNotEmpty()) {
            val widest = lines.maxOf { textPaint.measureText(it) }
            if (widest > maxAllowedWidth && widest > 1f) {
                val ratio = (maxAllowedWidth / widest).coerceIn(0.70f, 1f)
                chosenSizePx = baseSizePx * ratio
                textPaint.textSize = chosenSizePx
                lines = wrapToMaxWidth(displayStr, maxAllowedWidth)
            }
        }

        val fm = textPaint.fontMetrics
        val lineHeightPx = (fm.descent - fm.ascent) * style.lineHeight
        val lineWidths = FloatArray(lines.size) { idx -> textPaint.measureText(lines[idx]) }
        val blockW = lineWidths.maxOrNull() ?: 0f
        val spaceW = textPaint.measureText(" ")

        // Map CaptionWords into prepared positioned word boxes matching wrapped lines
        val sourceWords = if (seg.words.isNotEmpty()) {
            seg.words
        } else {
            CaptionFormats.buildSegmentWithUniformWords(seg.start, seg.end, seg.text).words
        }
        val preparedWords = ArrayList<PreparedWordBox>(sourceWords.size)
        var wordIdx = 0

        for (li in lines.indices) {
            val tokens = lines[li].split(Regex("""\s+""")).filter { it.isNotEmpty() }
            var xCursor = -lineWidths[li] * 0.5f
            for (tok in tokens) {
                val wPx = textPaint.measureText(tok)
                val wordObj = sourceWords.getOrElse(wordIdx) {
                    val frac = wordIdx.toFloat() / max(1, sourceWords.size)
                    val d = (seg.end - seg.start) / max(1, tokens.size)
                    CaptionWord(tok, seg.start + frac * (seg.end - seg.start), seg.start + frac * (seg.end - seg.start) + d)
                }
                preparedWords.add(
                    PreparedWordBox(
                        word = wordObj,
                        displayText = tok,
                        lineIndex = li,
                        xLeftRel = xCursor,
                        width = wPx
                    )
                )
                xCursor += wPx + spaceW
                wordIdx++
            }
        }

        val prepared = PreparedCaptionLayout(
            cacheKey = key,
            lines = lines,
            lineWidths = lineWidths,
            words = preparedWords,
            textSizePx = chosenSizePx,
            lineHeightPx = lineHeightPx,
            totalHeightPx = lineHeightPx * lines.size,
            blockWidthPx = blockW,
            ascent = fm.ascent,
            descent = fm.descent
        )
        layoutCache[key] = prepared
        return prepared
    }

    private fun wrapToMaxWidth(text: String, maxWidthPx: Float): List<String> {
        val explicit = text.split('\n')
        val out = ArrayList<String>(explicit.size + 2)
        for (raw in explicit) {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) continue
            if (textPaint.measureText(trimmed) <= maxWidthPx) {
                out.add(trimmed)
                continue
            }
            val words = trimmed.split(Regex("""\s+"""))
            val sb = StringBuilder()
            for (w in words) {
                val cand = if (sb.isEmpty()) w else "$sb $w"
                if (textPaint.measureText(cand) <= maxWidthPx) {
                    sb.setLength(0)
                    sb.append(cand)
                } else {
                    if (sb.isNotEmpty()) out.add(sb.toString())
                    sb.setLength(0)
                    sb.append(w)
                }
            }
            if (sb.isNotEmpty()) out.add(sb.toString())
        }
        return out
    }

    private fun findActiveWordIndex(words: List<PreparedWordBox>, tSec: Float): Int {
        for (i in words.indices) {
            val w = words[i].word
            if (tSec in w.start..w.end) return i
        }
        return -1
    }

    /** Ensures >= 4.5:1 relative luminance contrast between fill text and its outline/shadow backing. */
    private fun ensureContrastOutlineColor(fillColor: Int, outlineColor: Int, hasBox: Boolean): Int {
        if (hasBox) return outlineColor
        val fillLum = relativeLuminance(fillColor)
        val outLum = relativeLuminance(outlineColor)
        val contrast = (max(fillLum, outLum) + 0.05f) / (min(fillLum, outLum) + 0.05f)
        return if (contrast >= 4.5f) outlineColor else if (fillLum > 0.5f) Color.BLACK else Color.WHITE
    }

    private fun relativeLuminance(c: Int): Float {
        fun lin(v: Int): Float {
            val s = v / 255f
            return if (s <= 0.03928f) s / 12.92f else ((s + 0.055f) / 1.055f).toDouble().pow(2.4).toFloat()
        }
        return 0.2126f * lin(Color.red(c)) + 0.7152f * lin(Color.green(c)) + 0.0722f * lin(Color.blue(c))
    }

    private fun easeOutCubic(x: Float): Float {
        val inv = 1f - x.coerceIn(0f, 1f)
        return 1f - inv * inv * inv
    }

    private fun easeInCubic(x: Float): Float {
        val t = x.coerceIn(0f, 1f)
        return t * t * t
    }

    private fun easeOutBack(x: Float): Float {
        val t = x.coerceIn(0f, 1f)
        val c1 = 1.70158f
        val c3 = c1 + 1f
        val xm1 = t - 1f
        return 1f + c3 * xm1 * xm1 * xm1 + c1 * xm1 * xm1
    }

    private fun seededRand(seed: Int, i: Int, j: Int): Float {
        var h = seed * 374761393 + i * 668265263 + j * 1274126177
        h = (h xor (h ushr 13)) * 1274126177
        h = h xor (h ushr 16)
        return ((h and 0x7FFFFFFF) % 10000) / 10000f
    }
}
