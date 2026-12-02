package com.example.renderer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.media.MediaMetadataRetriever
import android.os.Build
import androidx.core.content.res.ResourcesCompat
import com.example.R
import com.example.audio.AudioAnalysisFrame
import com.example.captions.CaptionRenderer
import com.example.model.AssetType
import com.example.model.AtmosphericStyle
import com.example.model.BackgroundKind
import com.example.model.GeometricStyle
import com.example.model.LayerBlendMode
import com.example.model.LayerCategory
import com.example.model.LayerType
import com.example.model.MediaAsset
import com.example.model.ParticleStyle
import com.example.model.ProjectDocument
import com.example.model.SafeGuideMode
import com.example.model.SceneLayer
import com.example.model.SpectrumStyle
import com.example.model.TypographyFont
import com.example.model.TypographyStyle
import com.example.model.VisualTemplateId
import com.example.model.WaveformStyle
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

data class RenderTelemetry(
    val drawCalls: Int = 0,
    val activeLayers: Int = 0,
    val cachedTextures: Int = 0,
    val renderLoopCount: Int = 1,
    val renderTimeMs: Float = 0f
)

class CompositionRenderer(
    private val evaluator: AudioReactiveEvaluator = AudioReactiveEvaluator(),
    private val context: Context? = null
) {
    companion object {
        const val TEMPLATE_HIT_ID = "__active_template__"
    }

    private class ActiveLayerSlot(var index: Int = 0, var layer: SceneLayer? = null)
    private class LayerHitBox(var layer: SceneLayer, val rect: RectF = RectF())

    private val bitmapCache = object : LinkedHashMap<String, Bitmap>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap>?): Boolean {
            return size > 12
        }
    }
    private val videoRetrievers = object : LinkedHashMap<String, MediaMetadataRetriever>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, MediaMetadataRetriever>?): Boolean {
            if (size > 6) {
                eldest?.value?.let { runCatching { it.release() } }
                return true
            }
            return false
        }
    }
    private val failedVideoPaths = HashSet<String>(8)
    private val videoFrameCache = HashMap<String, Pair<Long, Bitmap>>(8)
    private val fontCache = HashMap<Int, Typeface>()
    private val renderedLayerHitBoxes = ArrayList<LayerHitBox>(16)
    private val stagingHitBoxes = ArrayList<LayerHitBox>(16)
    private val templateHitRect = RectF()
    private var hasActiveTemplateHitRect = false

    val templateRenderer = TemplateRenderer()
    private val captionRenderer = CaptionRenderer(::resolveTypeface)
    @Volatile
    private var lastTelemetry = RenderTelemetry()

    private val scratchPath = Path()
    private val scratchRect = RectF()
    private val scratchBounds = RectF()
    private val scratchTemplateBounds = RectF()
    private val scratchMatrix = Matrix()
    private val scratchColorMatrix = ColorMatrix()
    private val scratchContrastMatrix = ColorMatrix()
    private val scratchContrastValues = FloatArray(20)
    private var cachedBlurRadiusPx = -1f
    private var cachedBlurFilter: BlurMaskFilter? = null
    private var cachedSat = Float.NaN
    private var cachedContrast = Float.NaN
    private var cachedBrightness = Float.NaN
    private var cachedColorFilter: ColorMatrixColorFilter? = null
    private var particlePtsX = FloatArray(160)
    private var particlePtsY = FloatArray(160)
    private val cubeProjX = FloatArray(8)
    private val cubeProjY = FloatArray(8)
    private val cubeVertsX = floatArrayOf(-1f, 1f, 1f, -1f, -1f, 1f, 1f, -1f)
    private val cubeVertsY = floatArrayOf(-1f, -1f, 1f, 1f, -1f, -1f, 1f, 1f)
    private val cubeVertsZ = floatArrayOf(-1f, -1f, -1f, -1f, 1f, 1f, 1f, 1f)
    private val cubeEdgeA = intArrayOf(0, 1, 2, 3, 4, 5, 6, 7, 0, 1, 2, 3)
    private val cubeEdgeB = intArrayOf(1, 2, 3, 0, 5, 6, 7, 4, 4, 5, 6, 7)

    private val xferAdd = PorterDuffXfermode(PorterDuff.Mode.ADD)
    private val xferScreen = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
    private val xferMultiply = PorterDuffXfermode(PorterDuff.Mode.MULTIPLY)
    private val xferOverlay = PorterDuffXfermode(PorterDuff.Mode.OVERLAY)

    private val activeSlotPool = ArrayList<ActiveLayerSlot>(16)
    private val activeLayersBuffer = ArrayList<ActiveLayerSlot>(16)
    private val assetMapBuffer = HashMap<String, MediaAsset>(16)
    private val activeLayerComparator = Comparator<ActiveLayerSlot> { a, b ->
        val la = a.layer!!
        val lb = b.layer!!
        val zCmp = la.zDepth.compareTo(lb.zDepth)
        if (zCmp != 0) zCmp else a.index.compareTo(b.index)
    }

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }
    private val guidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f
    }

    fun getLastTelemetry(): RenderTelemetry = lastTelemetry

    fun renderComposition(
        canvas: Canvas,
        width: Int,
        height: Int,
        project: ProjectDocument,
        frame: AudioAnalysisFrame,
        timeMs: Long,
        selectedLayerId: String? = null,
        showSelectionOverlay: Boolean = false,
        isExportMode: Boolean = false,
        deltaMs: Float = 33.3f,
        beatTimestampsMs: List<Long> = emptyList()
    ) {
        if (width <= 0 || height <= 0) return
        val startNs = System.nanoTime()
        var drawOps = 1
        canvas.drawColor(Color.rgb(10, 11, 16))

        val perfMode = project.canvasConfig.performanceMode
        val particleMul = if (isExportMode) 1f else perfMode.particleMultiplier
        val reducedMotion = project.canvasConfig.reducedMotion
        val cam = evaluator.evaluateCamera(
            project.canvasConfig.camera,
            project.mappings,
            frame,
            reducedMotion,
            deltaMs
        )

        assetMapBuffer.clear()
        for (a in project.assets) {
            assetMapBuffer[a.id] = a
        }

        val tmplCfg = project.templateConfig
        val hasTemplate = tmplCfg.templateId != VisualTemplateId.NONE

        // Sort active layers by Z-depth while preserving list order for ties (zero per-frame Pair allocation)
        activeLayersBuffer.clear()
        val allLayers = project.layers
        var slotCursor = 0
        for (index in allLayers.indices) {
            val layer = allLayers[index]
            if (layer.visible && timeMs in layer.startMs..layer.endMs) {
                // Enforce hard rule: max 1 active visual. When template T1..T5 is active,
                // keep BACKGROUND (if LAYER_STACK) and TYPOGRAPHY, skip middle/overlay visualizers.
                if (hasTemplate) {
                    val keepForTemplate = (tmplCfg.backgroundKind == BackgroundKind.LAYER_STACK && layer.category == LayerCategory.BACKGROUND) ||
                        layer.type == LayerType.TYPOGRAPHY
                    if (!keepForTemplate) continue
                }
                val slot = if (slotCursor < activeSlotPool.size) {
                    activeSlotPool[slotCursor].also {
                        it.index = index
                        it.layer = layer
                    }
                } else {
                    ActiveLayerSlot(index, layer).also { activeSlotPool.add(it) }
                }
                slotCursor++
                activeLayersBuffer.add(slot)
            }
        }
        if (activeLayersBuffer.size > 1) {
            activeLayersBuffer.sortWith(activeLayerComparator)
        }

        val timeSec = timeMs / 1000f
        var stagingHitCount = 0
        val collectHitBoxes = !isExportMode
        val wf = width.toFloat()
        val hf = height.toFloat()

        // PASS 1: Background (either standalone TemplateConfig background OR LayerStack background)
        if (hasTemplate && tmplCfg.backgroundKind != BackgroundKind.LAYER_STACK) {
            val bgBmp = resolveBackgroundBitmap(tmplCfg.bgAssetId, tmplCfg.backgroundKind, timeMs, assetMapBuffer, width, height, isExportMode)
            drawOps += templateRenderer.renderTemplateBackground(canvas, wf, hf, tmplCfg, bgBmp, timeSec)
        }

        // Draw LayerStack BACKGROUND (+ full layers when no template is active)
        var templateDrawn = !hasTemplate
        for (idx in activeLayersBuffer.indices) {
            val layer = activeLayersBuffer[idx].layer ?: continue

            // When template is active, render template right after BACKGROUND layers and before TYPOGRAPHY layers
            if (hasTemplate && !templateDrawn && layer.category != LayerCategory.BACKGROUND) {
                drawDimScrimIfNeeded(canvas, wf, hf, tmplCfg.bgDimPercent)
                drawOps += renderTemplatePass(canvas, wf, hf, tmplCfg, frame, beatTimestampsMs, timeMs, assetMapBuffer, width, height)
                templateDrawn = true
            }

            val state = evaluator.evaluateLayer(
                layer = layer,
                mappings = project.mappings,
                frame = frame,
                timeMs = timeMs,
                reducedMotion = reducedMotion,
                deltaMs = deltaMs
            )

            // 2.5D perspective & parallax calculation
            val depthFactor = 1f + (state.zDepth * 0.28f * cam.depthStrength)
            val parallaxPxX = cam.panX * wf * 0.14f * layer.parallaxFactor * cam.depthStrength
            val parallaxPxY = cam.panY * hf * 0.14f * layer.parallaxFactor * cam.depthStrength

            val cx = wf * state.xNorm + parallaxPxX
            val cy = hf * state.yNorm + parallaxPxY

            canvas.save()
            // Apply camera zoom & subtle 2.5D tilt around composition center
            canvas.translate(wf * 0.5f, hf * 0.5f)
            canvas.scale(cam.zoom, cam.zoom)
            if (abs(cam.tiltDeg) > 0.05f) {
                canvas.rotate(cam.tiltDeg * layer.parallaxFactor * 0.35f)
            }
            canvas.translate(-wf * 0.5f, -hf * 0.5f)

            // Layer transform around its anchor
            canvas.translate(cx, cy)
            canvas.rotate(state.rotationDeg)
            canvas.scale(state.scaleX * depthFactor, state.scaleY * depthFactor)
            canvas.translate(-wf * 0.5f, -hf * 0.5f)

            val alpha = (state.opacity * 255f).toInt().coerceIn(0, 255)
            val blendXfer = blendModeToXfermode(layer.blendMode)

            drawLayerContent(
                canvas = canvas,
                w = wf,
                h = hf,
                layer = layer,
                state = state,
                frame = frame,
                timeMs = timeMs,
                timeSec = timeSec,
                alpha = alpha,
                blendXfer = blendXfer,
                particleMultiplier = particleMul,
                assetMap = assetMapBuffer,
                isExportMode = isExportMode,
                outBounds = scratchBounds
            )
            drawOps++

            if (collectHitBoxes) {
                val m = scratchMatrix
                m.reset()
                m.postTranslate(-wf * 0.5f, -hf * 0.5f)
                m.postScale(state.scaleX * depthFactor, state.scaleY * depthFactor)
                m.postRotate(state.rotationDeg)
                m.postTranslate(cx, cy)
                m.postTranslate(-wf * 0.5f, -hf * 0.5f)
                if (abs(cam.tiltDeg) > 0.05f) {
                    m.postRotate(cam.tiltDeg * layer.parallaxFactor * 0.35f)
                }
                m.postScale(cam.zoom, cam.zoom)
                m.postTranslate(wf * 0.5f, hf * 0.5f)
                val box = if (stagingHitCount < stagingHitBoxes.size) {
                    stagingHitBoxes[stagingHitCount].also { it.layer = layer }
                } else {
                    LayerHitBox(layer).also { stagingHitBoxes.add(it) }
                }
                stagingHitCount++
                box.rect.set(scratchBounds)
                m.mapRect(box.rect)
            }

            if (showSelectionOverlay && layer.id == selectedLayerId) {
                drawSelectionBoundingBox(canvas, scratchBounds)
            }

            canvas.restore()
        }

        // If template is active and there were no non-background layers, draw it now
        if (hasTemplate && !templateDrawn) {
            if (tmplCfg.backgroundKind == BackgroundKind.LAYER_STACK) {
                drawDimScrimIfNeeded(canvas, wf, hf, tmplCfg.bgDimPercent)
            }
            drawOps += renderTemplatePass(canvas, wf, hf, tmplCfg, frame, beatTimestampsMs, timeMs, assetMapBuffer, width, height)
        }
        hasActiveTemplateHitRect = hasTemplate
        if (showSelectionOverlay && hasTemplate && selectedLayerId == TEMPLATE_HIT_ID) {
            drawSelectionBoundingBox(canvas, templateHitRect)
        }

        if (collectHitBoxes) {
            synchronized(renderedLayerHitBoxes) {
                renderedLayerHitBoxes.clear()
                for (i in 0 until stagingHitCount) {
                    val src = stagingHitBoxes[i]
                    renderedLayerHitBoxes.add(LayerHitBox(src.layer, RectF(src.rect)))
                }
            }
        }

        // PASS 3 (ALWAYS LAST): Auto Captions Overlay
        val activeTrack = project.captionTracks.firstOrNull { it.id == project.activeCaptionTrackId }
        drawOps += captionRenderer.renderCaptions(
            canvas = canvas,
            width = width,
            height = height,
            track = activeTrack,
            globalStyle = project.captionStyle,
            timeMs = timeMs,
            reducedMotion = reducedMotion
        )

        if (showSelectionOverlay && project.canvasConfig.safeGuideMode != SafeGuideMode.NONE) {
            drawSafeAreaGuides(canvas, wf, hf, project.canvasConfig.safeGuideMode)
        }

        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000f
        lastTelemetry = RenderTelemetry(
            drawCalls = drawOps,
            activeLayers = activeLayersBuffer.size + (if (hasTemplate) 1 else 0) + (if (activeTrack != null) 1 else 0),
            cachedTextures = bitmapCache.size + videoFrameCache.size,
            renderLoopCount = 1,
            renderTimeMs = elapsedMs
        )
    }

    private fun drawDimScrimIfNeeded(canvas: Canvas, wf: Float, hf: Float, dimPercent: Float) {
        val alpha = (dimPercent.coerceIn(0f, 0.80f) * 255f).toInt()
        if (alpha > 0) {
            fillPaint.reset()
            fillPaint.color = Color.argb(alpha, 5, 7, 13)
            canvas.drawRect(0f, 0f, wf, hf, fillPaint)
        }
    }

    private fun renderTemplatePass(
        canvas: Canvas,
        wf: Float,
        hf: Float,
        tmplCfg: com.example.model.TemplateConfig,
        frame: AudioAnalysisFrame,
        beatTimestampsMs: List<Long>,
        timeMs: Long,
        assetMap: Map<String, MediaAsset>,
        width: Int,
        height: Int
    ): Int {
        val coverAsset = tmplCfg.coverAssetId?.let { assetMap[it] }
            ?: assetMap.values.firstOrNull { it.type == AssetType.IMAGE }
        val coverBmp = coverAsset?.let { getOrLoadBitmap(it.localPath, width / 2, height / 2) }
        val ops = templateRenderer.renderActiveTemplate(
            canvas = canvas,
            w = wf,
            h = hf,
            cfg = tmplCfg,
            frame = frame,
            beatTimestampsMs = beatTimestampsMs,
            timeMs = timeMs,
            coverBitmap = coverBmp,
            seed = 1337,
            outBounds = scratchTemplateBounds
        )
        templateHitRect.set(scratchTemplateBounds)
        return ops
    }

    private fun resolveBackgroundBitmap(
        assetId: String?,
        kind: BackgroundKind,
        timeMs: Long,
        assetMap: Map<String, MediaAsset>,
        reqW: Int,
        reqH: Int,
        exactFrame: Boolean
    ): Bitmap? {
        val asset = assetId?.let { assetMap[it] } ?: when (kind) {
            BackgroundKind.IMAGE -> assetMap.values.firstOrNull { it.type == AssetType.IMAGE }
            BackgroundKind.VIDEO -> assetMap.values.firstOrNull { it.type == AssetType.VIDEO }
            else -> null
        } ?: return null
        return when (asset.type) {
            AssetType.IMAGE -> getOrLoadBitmap(asset.localPath, reqW, reqH)
            AssetType.VIDEO -> getVideoFrameAtMs(asset.localPath, timeMs % (asset.durationMs ?: 10_000L).coerceAtLeast(500L), exactFrame, reqW, reqH)
            AssetType.AUDIO -> null
        }
    }

    fun hitTestLayer(tapX: Float, tapY: Float): String? {
        synchronized(renderedLayerHitBoxes) {
            val slop = 28f
            // 1. Prioritize foreground Text/Title and Album Art layers with generous tap target padding
            for (i in renderedLayerHitBoxes.indices.reversed()) {
                val item = renderedLayerHitBoxes[i]
                val layer = item.layer
                val rect = item.rect
                if (layer.type == LayerType.TYPOGRAPHY || layer.type == LayerType.ALBUM_ART) {
                    if (tapX in (rect.left - slop)..(rect.right + slop) &&
                        tapY in (rect.top - slop)..(rect.bottom + slop)
                    ) {
                        return layer.id
                    }
                }
            }
            // 2. Check active Template bounds
            if (hasActiveTemplateHitRect &&
                tapX in (templateHitRect.left - slop)..(templateHitRect.right + slop) &&
                tapY in (templateHitRect.top - slop)..(templateHitRect.bottom + slop)
            ) {
                return TEMPLATE_HIT_ID
            }
            if (renderedLayerHitBoxes.isEmpty()) return null
            // 3. Next check middle/foreground visualizer objects
            for (i in renderedLayerHitBoxes.indices.reversed()) {
                val item = renderedLayerHitBoxes[i]
                val layer = item.layer
                val rect = item.rect
                if (layer.category != LayerCategory.BACKGROUND &&
                    layer.type != LayerType.ATMOSPHERIC &&
                    layer.type != LayerType.PARTICLES
                ) {
                    if (tapX in (rect.left - 12f)..(rect.right + 12f) &&
                        tapY in (rect.top - 12f)..(rect.bottom + 12f)
                    ) {
                        return layer.id
                    }
                }
            }
            // 4. Fallback to any visible unlocked layer under tap
            for (i in renderedLayerHitBoxes.indices.reversed()) {
                val item = renderedLayerHitBoxes[i]
                val layer = item.layer
                val rect = item.rect
                if (!layer.locked && tapX in rect.left..rect.right && tapY in rect.top..rect.bottom) {
                    return layer.id
                }
            }
            return null
        }
    }

    private fun drawLayerContent(
        canvas: Canvas,
        w: Float,
        h: Float,
        layer: SceneLayer,
        state: EvaluatedLayerState,
        frame: AudioAnalysisFrame,
        timeMs: Long,
        timeSec: Float,
        alpha: Int,
        blendXfer: PorterDuffXfermode?,
        particleMultiplier: Float,
        assetMap: Map<String, MediaAsset>,
        isExportMode: Boolean,
        outBounds: RectF
    ) {
        val c1 = applyColorIntensity(layer.style.primaryColorHex.toInt(), state.colorIntensity, alpha)
        val c2 = applyColorIntensity(layer.style.secondaryColorHex.toInt(), state.colorIntensity, alpha)
        val c3 = applyColorIntensity(layer.style.tertiaryColorHex.toInt(), state.colorIntensity, alpha)
        val defaultMargin = min(w, h) * 0.08f
        outBounds.set(defaultMargin, defaultMargin, w - defaultMargin, h - defaultMargin)

        when (layer.type) {
            LayerType.SOLID_COLOR -> {
                fillPaint.reset()
                fillPaint.isAntiAlias = true
                fillPaint.color = c1
                fillPaint.xfermode = blendXfer
                canvas.drawRect(0f, 0f, w, h, fillPaint)
            }

            LayerType.GRADIENT, LayerType.ANIMATED_GRADIENT -> {
                val angle = Math.toRadians(
                    (layer.style.gradientAngleDeg + if (layer.type == LayerType.ANIMATED_GRADIENT) timeSec * 18f * layer.style.speed else 0f).toDouble()
                )
                val dx = cos(angle).toFloat() * w * 0.6f
                val dy = sin(angle).toFloat() * h * 0.6f
                fillPaint.reset()
                fillPaint.isAntiAlias = true
                fillPaint.xfermode = blendXfer
                fillPaint.shader = LinearGradient(
                    w * 0.5f - dx, h * 0.5f - dy,
                    w * 0.5f + dx, h * 0.5f + dy,
                    intArrayOf(c1, c2, c3),
                    floatArrayOf(0f, 0.55f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawRect(0f, 0f, w, h, fillPaint)
                fillPaint.shader = null
            }

            LayerType.IMAGE, LayerType.ALBUM_ART -> {
                val asset = layer.style.assetId?.let { assetMap[it] }
                val bmp = asset?.let { getOrLoadBitmap(it.localPath, w.toInt(), h.toInt()) }
                if (bmp != null) {
                    drawMediaBitmap(canvas, bmp, w, h, alpha, layer, blendXfer, isAlbumArt = layer.type == LayerType.ALBUM_ART)
                } else if (layer.type == LayerType.ALBUM_ART) {
                    drawDefaultAlbumArtCard(canvas, w, h, c1, c2, alpha)
                }
                if (layer.type == LayerType.ALBUM_ART) {
                    val side = min(w, h) * 0.34f
                    outBounds.set(w * 0.5f - side * 0.5f, h * 0.5f - side * 0.5f, w * 0.5f + side * 0.5f, h * 0.5f + side * 0.5f)
                }
            }

            LayerType.VIDEO -> {
                val asset = layer.style.assetId?.let { assetMap[it] }
                if (asset != null && asset.type == AssetType.VIDEO) {
                    val mediaTimeMs = computeLoopVideoTimeMs(timeMs, layer, asset.durationMs ?: 10_000L)
                    val bmp = getVideoFrameAtMs(asset.localPath, mediaTimeMs, isExportMode, w.toInt(), h.toInt())
                    if (bmp != null) {
                        drawMediaBitmap(canvas, bmp, w, h, alpha, layer, blendXfer, isAlbumArt = false)
                    }
                }
            }

            LayerType.PROCEDURAL_STARFIELD -> drawStarfield(canvas, w, h, timeSec, state, layer, c1, c2, alpha, particleMultiplier)
            LayerType.PROCEDURAL_GRID -> drawPerspectiveGrid(canvas, w, h, timeSec, frame, layer, c1, c2, alpha, blendXfer)
            LayerType.PROCEDURAL_PLASMA -> drawProceduralPlasma(canvas, w, h, timeSec, frame, layer, c1, c2, alpha, blendXfer)
            LayerType.PROCEDURAL_FOG -> drawProceduralFog(canvas, w, h, timeSec, frame, c1, c2, alpha, blendXfer)

            LayerType.WAVEFORM -> {
                drawWaveform(canvas, w, h, layer, state, frame, timeSec, c1, c2, alpha, blendXfer)
                outBounds.set(w * 0.08f, h * 0.28f, w * 0.92f, h * 0.72f)
            }
            LayerType.SPECTRUM -> {
                drawSpectrum(canvas, w, h, layer, state, frame, timeSec, c1, c2, alpha, blendXfer)
                outBounds.set(w * 0.14f, h * 0.18f, w * 0.86f, h * 0.82f)
            }
            LayerType.PARTICLES -> drawParticles(canvas, w, h, layer, state, frame, timeSec, c1, c2, alpha, blendXfer, particleMultiplier)
            LayerType.GEOMETRIC -> {
                drawGeometric(canvas, w, h, layer, state, frame, timeSec, c1, c2, alpha, blendXfer)
                val side = min(w, h) * 0.52f
                outBounds.set(w * 0.5f - side * 0.5f, h * 0.5f - side * 0.5f, w * 0.5f + side * 0.5f, h * 0.5f + side * 0.5f)
            }
            LayerType.ATMOSPHERIC -> drawAtmospheric(canvas, w, h, layer, state, frame, timeSec, c1, c2, alpha, blendXfer)
            LayerType.TYPOGRAPHY -> {
                drawTypography(canvas, w, h, layer, state, frame, c1, c2, alpha, outBounds)
            }
        }
    }

    private fun drawMediaBitmap(
        canvas: Canvas,
        bmp: Bitmap,
        w: Float,
        h: Float,
        alpha: Int,
        layer: SceneLayer,
        blendXfer: PorterDuffXfermode?,
        isAlbumArt: Boolean
    ) {
        fillPaint.reset()
        fillPaint.isAntiAlias = true
        fillPaint.isFilterBitmap = true
        fillPaint.alpha = alpha
        fillPaint.xfermode = blendXfer

        val needsColorFilter = abs(layer.style.saturation - 1f) > 0.01f ||
            abs(layer.style.contrast - 1f) > 0.01f ||
            abs(layer.style.brightness) > 0.01f
        if (needsColorFilter) {
            val sat = layer.style.saturation
            val c = layer.style.contrast
            val b = layer.style.brightness
            if (cachedColorFilter == null || cachedSat != sat || cachedContrast != c || cachedBrightness != b) {
                scratchColorMatrix.reset()
                scratchColorMatrix.setSaturation(sat)
                val bScaled = b * 255f
                val offset = bScaled + 128f * (1f - c)
                val arr = scratchContrastValues
                arr.fill(0f)
                arr[0] = c; arr[4] = offset
                arr[6] = c; arr[9] = offset
                arr[12] = c; arr[14] = offset
                arr[18] = 1f
                scratchContrastMatrix.set(arr)
                scratchColorMatrix.postConcat(scratchContrastMatrix)
                cachedColorFilter = ColorMatrixColorFilter(scratchColorMatrix)
                cachedSat = sat
                cachedContrast = c
                cachedBrightness = b
            }
            fillPaint.colorFilter = cachedColorFilter
        }

        if (isAlbumArt) {
            val side = min(w, h) * 0.34f
            scratchRect.set(w * 0.5f - side * 0.5f, h * 0.5f - side * 0.5f, w * 0.5f + side * 0.5f, h * 0.5f + side * 0.5f)
            canvas.drawBitmap(bmp, null, scratchRect, fillPaint)
        } else {
            // Cover / fill aspect ratio preserving geometry
            val scale = max(w / bmp.width.toFloat(), h / bmp.height.toFloat())
            val dw = bmp.width * scale
            val dh = bmp.height * scale
            scratchRect.set((w - dw) * 0.5f, (h - dh) * 0.5f, (w + dw) * 0.5f, (h + dh) * 0.5f)
            canvas.drawBitmap(bmp, null, scratchRect, fillPaint)
        }
        fillPaint.colorFilter = null
        fillPaint.xfermode = null
    }

    private fun drawDefaultAlbumArtCard(canvas: Canvas, w: Float, h: Float, c1: Int, c2: Int, alpha: Int) {
        val side = min(w, h) * 0.28f
        scratchRect.set(w * 0.5f - side * 0.5f, h * 0.5f - side * 0.5f, w * 0.5f + side * 0.5f, h * 0.5f + side * 0.5f)
        fillPaint.reset()
        fillPaint.isAntiAlias = true
        fillPaint.shader = LinearGradient(scratchRect.left, scratchRect.top, scratchRect.right, scratchRect.bottom, c1, c2, Shader.TileMode.CLAMP)
        fillPaint.alpha = alpha
        canvas.drawRoundRect(scratchRect, side * 0.1f, side * 0.1f, fillPaint)
        fillPaint.shader = null
    }

    private fun drawStarfield(
        canvas: Canvas,
        w: Float,
        h: Float,
        timeSec: Float,
        state: EvaluatedLayerState,
        layer: SceneLayer,
        c1: Int,
        c2: Int,
        alpha: Int,
        particleMul: Float
    ) {
        val count = (140 * layer.style.density * particleMul).toInt().coerceIn(20, 220)
        fillPaint.reset()
        fillPaint.isAntiAlias = true
        val speed = state.particleSpeed * 0.28f
        val cx = w * 0.5f
        val cy = h * 0.5f

        for (i in 0 until count) {
            val seedA = hashFloat(i * 17 + 3)
            val seedB = hashFloat(i * 31 + 11)
            val depth = ((hashFloat(i * 53 + 7) - timeSec * speed) % 1f + 1f) % 1f
            val invZ = (1f - depth).coerceIn(0.05f, 1f)
            val px = cx + (seedA - 0.5f) * w * 1.4f * (0.25f + invZ * 1.4f)
            val py = cy + (seedB - 0.5f) * h * 1.4f * (0.25f + invZ * 1.4f)
            if (px < -10f || px > w + 10f || py < -10f || py > h + 10f) continue

            val radius = (1.2f + invZ * 3.2f) * (min(w, h) / 1080f).coerceAtLeast(0.7f)
            fillPaint.color = if (i % 4 == 0) c2 else c1
            fillPaint.alpha = (alpha * invZ).toInt().coerceIn(10, 255)
            canvas.drawCircle(px, py, radius, fillPaint)
        }
    }

    private fun drawPerspectiveGrid(
        canvas: Canvas,
        w: Float,
        h: Float,
        timeSec: Float,
        frame: AudioAnalysisFrame,
        layer: SceneLayer,
        c1: Int,
        c2: Int,
        alpha: Int,
        blendXfer: PorterDuffXfermode?
    ) {
        val u = min(w, h) * 0.5f
        val horizonY = h * 0.52f
        val bassLift = frame.getBand("sub_bass") * h * 0.015f
        strokePaint.reset()
        strokePaint.isAntiAlias = true
        strokePaint.style = Paint.Style.STROKE
        strokePaint.strokeWidth = max(0.004f * u, layer.style.strokeWidthDp * 0.7f * (min(w, h) / 720f))
        strokePaint.xfermode = blendXfer

        // Horizon glow line
        strokePaint.color = c2
        strokePaint.alpha = alpha
        canvas.drawLine(0f, horizonY + bassLift, w, horizonY + bassLift, strokePaint)

        // Perspective radiating vertical lines
        val cols = (12 + (layer.style.density * 16).toInt()).coerceIn(8, 28)
        strokePaint.color = c1
        for (i in -cols..cols) {
            val ratio = i.toFloat() / cols.toFloat()
            val topX = w * 0.5f + ratio * w * 0.14f
            val botX = w * 0.5f + ratio * w * 1.45f
            strokePaint.alpha = (alpha * (1f - abs(ratio) * 0.55f)).toInt().coerceIn(15, 255)
            canvas.drawLine(topX, horizonY + bassLift, botX, h, strokePaint)
        }

        // Scrolling horizontal depth lines (speed capped <= 0.45/s for anti-shimmer safety)
        val rows = 14
        val cappedSpeed = min(layer.style.speed, 0.45f)
        val scroll = (timeSec * cappedSpeed * 0.85f) % 1f
        for (r in 0 until rows) {
            val t = ((r + scroll) / rows.toFloat()).coerceIn(0f, 1f)
            val persp = t * t
            val y = horizonY + bassLift + persp * (h - horizonY)
            strokePaint.alpha = (alpha * (0.25f + persp * 0.75f)).toInt().coerceIn(15, 255)
            canvas.drawLine(0f, y, w, y, strokePaint)
        }
        strokePaint.xfermode = null
    }

    private fun drawProceduralPlasma(
        canvas: Canvas,
        w: Float,
        h: Float,
        timeSec: Float,
        frame: AudioAnalysisFrame,
        layer: SceneLayer,
        c1: Int,
        c2: Int,
        alpha: Int,
        blendXfer: PorterDuffXfermode?
    ) {
        val bass = frame.getBand("bass")
        val mid = frame.getBand("mid")
        val blobs = 3
        fillPaint.reset()
        fillPaint.isAntiAlias = true
        fillPaint.xfermode = blendXfer

        for (i in 0 until blobs) {
            val phase = timeSec * layer.style.speed * (0.4f + i * 0.17f) + i * 2.1f
            val bx = w * (0.5f + 0.28f * cos(phase))
            val by = h * (0.48f + 0.22f * sin(phase * 1.3f))
            val radius = min(w, h) * (0.38f + 0.15f * bass + 0.08f * mid)
            val color = if (i % 2 == 0) c1 else c2
            val centerColor = Color.argb((alpha * 0.55f).toInt().coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))
            fillPaint.shader = RadialGradient(bx, by, radius.coerceAtLeast(10f), centerColor, Color.TRANSPARENT, Shader.TileMode.CLAMP)
            canvas.drawCircle(bx, by, radius, fillPaint)
        }
        fillPaint.shader = null
        fillPaint.xfermode = null
    }

    private fun drawProceduralFog(
        canvas: Canvas,
        w: Float,
        h: Float,
        timeSec: Float,
        frame: AudioAnalysisFrame,
        c1: Int,
        c2: Int,
        alpha: Int,
        blendXfer: PorterDuffXfermode?
    ) {
        fillPaint.reset()
        fillPaint.isAntiAlias = true
        fillPaint.xfermode = blendXfer
        val energy = frame.rms
        for (i in 0 until 4) {
            val y = h * (0.25f + i * 0.2f) + sin(timeSec * 0.6f + i) * h * 0.04f
            val col = if (i % 2 == 0) c1 else c2
            val a = (alpha * (0.2f + energy * 0.25f)).toInt().coerceIn(0, 255)
            val centerCol = Color.argb(a, Color.red(col), Color.green(col), Color.blue(col))
            fillPaint.shader = RadialGradient(w * 0.5f, y, w * 0.65f, centerCol, Color.TRANSPARENT, Shader.TileMode.CLAMP)
            canvas.drawRect(0f, y - h * 0.3f, w, y + h * 0.3f, fillPaint)
        }
        fillPaint.shader = null
        fillPaint.xfermode = null
    }

    private fun drawWaveform(
        canvas: Canvas,
        w: Float,
        h: Float,
        layer: SceneLayer,
        state: EvaluatedLayerState,
        frame: AudioAnalysisFrame,
        timeSec: Float,
        c1: Int,
        c2: Int,
        alpha: Int,
        blendXfer: PorterDuffXfermode?
    ) {
        val samples = frame.waveformSamples
        if (samples.isEmpty()) return

        val u = min(w, h) * 0.5f
        val scaleFactor = min(w, h) / 720f
        strokePaint.reset()
        strokePaint.isAntiAlias = true
        strokePaint.style = Paint.Style.STROKE
        strokePaint.strokeCap = Paint.Cap.ROUND
        strokePaint.strokeWidth = max(0.004f * u, layer.style.strokeWidthDp * scaleFactor)
        strokePaint.xfermode = blendXfer
        strokePaint.shader = LinearGradient(0f, 0f, w, 0f, c1, c2, Shader.TileMode.CLAMP)
        strokePaint.alpha = alpha
        if (state.glowIntensity > 0.1f && layer.style.blurRadius >= 0f) {
            val targetBlur = max(1f, state.glowIntensity * 8f * scaleFactor)
            if (cachedBlurFilter == null || abs(cachedBlurRadiusPx - targetBlur) > 0.5f) {
                cachedBlurRadiusPx = targetBlur
                cachedBlurFilter = BlurMaskFilter(targetBlur, BlurMaskFilter.Blur.SOLID)
            }
            strokePaint.maskFilter = cachedBlurFilter
        }

        val amp = h * 0.16f * state.waveAmplitude
        val cy = h * 0.5f
        val path = scratchPath
        path.reset()

        when (layer.style.waveformStyle) {
            WaveformStyle.CIRCULAR, WaveformStyle.RADIAL -> {
                val baseR = min(w, h) * 0.24f
                for (i in samples.indices) {
                    val angle = (i.toFloat() / samples.size) * 2.0 * PI
                    val r = baseR + samples[i] * amp * 0.7f
                    val px = w * 0.5f + cos(angle).toFloat() * r
                    val py = cy + sin(angle).toFloat() * r
                    if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                }
                path.close()
                canvas.drawPath(path, strokePaint)
            }
            WaveformStyle.MIRRORED, WaveformStyle.FILLED -> {
                val stepX = w / (samples.size - 1).coerceAtLeast(1)
                path.moveTo(0f, cy)
                for (i in samples.indices) {
                    val yOff = abs(samples[i]) * amp
                    path.lineTo(i * stepX, cy - yOff)
                }
                for (i in samples.indices.reversed()) {
                    val yOff = abs(samples[i]) * amp
                    path.lineTo(i * stepX, cy + yOff)
                }
                path.close()
                if (layer.style.waveformStyle == WaveformStyle.FILLED) {
                    fillPaint.reset()
                    fillPaint.isAntiAlias = true
                    fillPaint.shader = LinearGradient(0f, cy - amp, 0f, cy + amp, c1, c2, Shader.TileMode.CLAMP)
                    fillPaint.alpha = (alpha * 0.55f).toInt()
                    canvas.drawPath(path, fillPaint)
                    fillPaint.shader = null
                }
                canvas.drawPath(path, strokePaint)
            }
            WaveformStyle.MULTI_LINE, WaveformStyle.RIBBON -> {
                val lines = if (layer.style.waveformStyle == WaveformStyle.RIBBON) 4 else 3
                val stepX = w / (samples.size - 1).coerceAtLeast(1)
                for (l in 0 until lines) {
                    path.reset()
                    val offset = (l - lines / 2f) * amp * 0.25f
                    for (i in samples.indices) {
                        val mod = sin(timeSec * 3f + i * 0.15f + l) * amp * 0.12f
                        val py = cy + offset + samples[i] * amp * (1f - l * 0.15f) + mod
                        if (i == 0) path.moveTo(0f, py) else path.lineTo(i * stepX, py)
                    }
                    strokePaint.alpha = (alpha * (1f - l * 0.22f)).toInt().coerceIn(20, 255)
                    canvas.drawPath(path, strokePaint)
                }
            }
            else -> {
                val stepX = w / (samples.size - 1).coerceAtLeast(1)
                for (i in samples.indices) {
                    val py = cy + samples[i] * amp
                    if (i == 0) path.moveTo(0f, py) else path.lineTo(i * stepX, py)
                }
                canvas.drawPath(path, strokePaint)
            }
        }
        strokePaint.shader = null
        strokePaint.maskFilter = null
        strokePaint.xfermode = null
    }

    private fun drawSpectrum(
        canvas: Canvas,
        w: Float,
        h: Float,
        layer: SceneLayer,
        state: EvaluatedLayerState,
        frame: AudioAnalysisFrame,
        timeSec: Float,
        c1: Int,
        c2: Int,
        alpha: Int,
        blendXfer: PorterDuffXfermode?
    ) {
        val bins = frame.spectrumBins
        if (bins.isEmpty()) return

        val barCount = (24 + (layer.style.density * 40).toInt()).coerceIn(16, bins.size)
        val scaleFactor = min(w, h) / 720f
        val maxBarH = min(w, h) * 0.26f * state.spectrumHeight

        fillPaint.reset()
        fillPaint.isAntiAlias = true
        fillPaint.xfermode = blendXfer
        strokePaint.reset()
        strokePaint.isAntiAlias = true
        strokePaint.style = Paint.Style.STROKE
        strokePaint.strokeCap = Paint.Cap.ROUND
        strokePaint.xfermode = blendXfer

        when (layer.style.spectrumStyle) {
            SpectrumStyle.CIRCULAR, SpectrumStyle.RADIAL -> {
                val u = min(w, h) * 0.5f
                val baseR = min(w, h) * 0.22f * state.ringRadius
                val cx = w * 0.5f
                val cy = h * 0.5f
                strokePaint.strokeWidth = max(0.004f * u, (min(w, h) * 0.008f) * (layer.style.strokeWidthDp / 2.5f))
                for (i in 0 until barCount) {
                    val binVal = bins[(i * bins.size) / barCount].coerceIn(0.02f, 1f)
                    val angle = (i.toFloat() / barCount) * 2.0 * PI - PI / 2.0 + timeSec * 0.15f
                    val len = binVal * maxBarH * 0.72f
                    val innerR = if (layer.style.spectrumStyle == SpectrumStyle.RADIAL) baseR * 0.85f else baseR
                    val x0 = cx + cos(angle).toFloat() * innerR
                    val y0 = cy + sin(angle).toFloat() * innerR
                    val x1 = cx + cos(angle).toFloat() * (baseR + len)
                    val y1 = cy + sin(angle).toFloat() * (baseR + len)
                    strokePaint.color = lerpColor(c1, c2, i.toFloat() / barCount)
                    strokePaint.alpha = alpha
                    canvas.drawLine(x0, y0, x1, y1, strokePaint)
                }
            }
            SpectrumStyle.SMOOTH_CURVE -> {
                val path = scratchPath
                path.reset()
                val baseY = h * 0.68f
                val stepX = w / (barCount - 1).coerceAtLeast(1)
                path.moveTo(0f, baseY)
                for (i in 0 until barCount) {
                    val v = bins[(i * bins.size) / barCount].coerceIn(0f, 1f)
                    path.lineTo(i * stepX, baseY - v * maxBarH)
                }
                path.lineTo(w, baseY)
                path.close()
                fillPaint.shader = LinearGradient(0f, baseY - maxBarH, 0f, baseY, c1, Color.TRANSPARENT, Shader.TileMode.CLAMP)
                fillPaint.alpha = (alpha * 0.7f).toInt()
                canvas.drawPath(path, fillPaint)
                fillPaint.shader = null
                strokePaint.strokeWidth = 3f * scaleFactor
                strokePaint.color = c1
                strokePaint.alpha = alpha
                canvas.drawPath(path, strokePaint)
            }
            SpectrumStyle.COLUMNS_25D -> {
                val totalW = w * 0.78f
                val startX = (w - totalW) * 0.5f
                val slotW = totalW / barCount
                val barW = slotW * 0.62f
                val baseY = h * 0.72f
                val depthOffset = barW * 0.45f
                val sidePath = scratchPath
                for (i in 0 until barCount) {
                    val v = bins[(i * bins.size) / barCount].coerceIn(0.03f, 1f)
                    val bh = v * maxBarH
                    val x = startX + i * slotW
                    val topY = baseY - bh
                    val col = lerpColor(c1, c2, i.toFloat() / barCount)
                    // Front face
                    fillPaint.color = col
                    fillPaint.alpha = alpha
                    canvas.drawRect(x, topY, x + barW, baseY, fillPaint)
                    // Side 2.5D bevel
                    fillPaint.color = darkenColor(col, 0.55f)
                    fillPaint.alpha = alpha
                    sidePath.reset()
                    sidePath.moveTo(x + barW, topY)
                    sidePath.lineTo(x + barW + depthOffset, topY - depthOffset * 0.6f)
                    sidePath.lineTo(x + barW + depthOffset, baseY - depthOffset * 0.6f)
                    sidePath.lineTo(x + barW, baseY)
                    sidePath.close()
                    canvas.drawPath(sidePath, fillPaint)
                }
            }
            else -> {
                val totalW = w * 0.82f
                val startX = (w - totalW) * 0.5f
                val slotW = totalW / barCount
                val barW = slotW * 0.68f
                val isMirrored = layer.style.spectrumStyle == SpectrumStyle.MIRRORED_BARS
                val isSegmented = layer.style.spectrumStyle == SpectrumStyle.SEGMENTED_EQ ||
                    layer.style.spectrumStyle == SpectrumStyle.FREQUENCY_BLOCKS
                val baseY = if (isMirrored) h * 0.5f else h * 0.76f

                for (i in 0 until barCount) {
                    val v = bins[(i * bins.size) / barCount].coerceIn(0.03f, 1f)
                    val bh = v * maxBarH
                    val x = startX + i * slotW
                    fillPaint.color = lerpColor(c1, c2, i.toFloat() / barCount)
                    fillPaint.alpha = alpha

                    if (isSegmented) {
                        val segH = max(5f, 8f * scaleFactor)
                        val gap = segH * 0.4f
                        val segs = (bh / (segH + gap)).toInt().coerceAtLeast(1)
                        for (s in 0 until segs) {
                            val sy = baseY - (s + 1) * (segH + gap)
                            scratchRect.set(x, sy, x + barW, sy + segH)
                            canvas.drawRoundRect(scratchRect, 2f, 2f, fillPaint)
                        }
                    } else if (isMirrored) {
                        scratchRect.set(x, baseY - bh * 0.65f, x + barW, baseY + bh * 0.65f)
                        canvas.drawRoundRect(scratchRect, barW * 0.4f, barW * 0.4f, fillPaint)
                    } else {
                        scratchRect.set(x, baseY - bh, x + barW, baseY)
                        canvas.drawRoundRect(scratchRect, barW * 0.35f, barW * 0.35f, fillPaint)
                    }
                }
            }
        }
        fillPaint.xfermode = null
        strokePaint.xfermode = null
    }

    private fun drawParticles(
        canvas: Canvas,
        w: Float,
        h: Float,
        layer: SceneLayer,
        state: EvaluatedLayerState,
        frame: AudioAnalysisFrame,
        timeSec: Float,
        c1: Int,
        c2: Int,
        alpha: Int,
        blendXfer: PorterDuffXfermode?,
        particleMul: Float
    ) {
        val count = (95 * layer.style.density * state.particleEmission * particleMul).toInt().coerceIn(12, 160)
        val cx = w * 0.5f
        val cy = h * 0.5f
        val treble = frame.getBand("treble")
        val beatBoost = 1f + frame.beatEvent * 0.8f
        val scaleFactor = min(w, h) / 720f

        fillPaint.reset()
        fillPaint.isAntiAlias = true
        fillPaint.xfermode = blendXfer
        strokePaint.reset()
        strokePaint.isAntiAlias = true
        strokePaint.strokeWidth = 1.4f * scaleFactor
        strokePaint.xfermode = blendXfer

        if (particlePtsX.size < count) {
            particlePtsX = FloatArray(count)
            particlePtsY = FloatArray(count)
        }
        val ptsX = particlePtsX
        val ptsY = particlePtsY

        for (i in 0 until count) {
            val s1 = hashFloat(i * 19 + 5)
            val s2 = hashFloat(i * 37 + 13)
            val s3 = hashFloat(i * 61 + 29)
            val speed = state.particleSpeed * (0.35f + s3 * 0.8f)

            val px: Float
            val py: Float
            when (layer.style.particleStyle) {
                ParticleStyle.CIRCULAR_EMISSION, ParticleStyle.EXPLOSIVE_BEAT -> {
                    val angle = s1 * 2f * PI.toFloat() + timeSec * 0.2f * speed
                    val life = ((timeSec * 0.45f * speed + s2) % 1f)
                    val radius = life * min(w, h) * 0.58f * beatBoost
                    px = cx + cos(angle) * radius
                    py = cy + sin(angle) * radius
                }
                ParticleStyle.ORBITING -> {
                    val angle = s1 * 2f * PI.toFloat() + timeSec * speed * (0.6f + s3)
                    val rx = w * (0.14f + s2 * 0.34f)
                    val ry = h * (0.12f + s2 * 0.28f)
                    px = cx + cos(angle) * rx
                    py = cy + sin(angle) * ry
                }
                else -> {
                    px = ((s1 + timeSec * 0.08f * speed * (if (i % 2 == 0) 1 else -1)) % 1f + 1f) % 1f * w
                    py = ((s2 - timeSec * 0.14f * speed) % 1f + 1f) % 1f * h
                }
            }

            ptsX[i] = px
            ptsY[i] = py

            val rad = (1.8f + s3 * 3.8f + treble * 3.2f) * scaleFactor
            fillPaint.color = if (i % 3 == 0) c2 else c1
            fillPaint.alpha = (alpha * (0.4f + 0.6f * s3)).toInt().coerceIn(10, 255)
            canvas.drawCircle(px, py, rad, fillPaint)

            if (layer.style.particleStyle == ParticleStyle.TRAILS) {
                strokePaint.color = fillPaint.color
                strokePaint.alpha = (fillPaint.alpha * 0.5f).toInt()
                canvas.drawLine(px, py, px - (px - cx) * 0.06f, py - (py - cy) * 0.06f, strokePaint)
            }
        }

        if (layer.style.particleStyle == ParticleStyle.CONNECTING) {
            val maxDist = min(w, h) * 0.16f
            val limit = min(count, 55)
            for (i in 0 until limit) {
                for (j in i + 1 until limit) {
                    val dx = ptsX[i] - ptsX[j]
                    val dy = ptsY[i] - ptsY[j]
                    val d = sqrt(dx * dx + dy * dy)
                    if (d < maxDist) {
                        strokePaint.color = c1
                        strokePaint.alpha = (alpha * (1f - d / maxDist) * 0.45f).toInt()
                        canvas.drawLine(ptsX[i], ptsY[i], ptsX[j], ptsY[j], strokePaint)
                    }
                }
            }
        }
        fillPaint.xfermode = null
        strokePaint.xfermode = null
    }

    private fun drawGeometric(
        canvas: Canvas,
        w: Float,
        h: Float,
        layer: SceneLayer,
        state: EvaluatedLayerState,
        frame: AudioAnalysisFrame,
        timeSec: Float,
        c1: Int,
        c2: Int,
        alpha: Int,
        blendXfer: PorterDuffXfermode?
    ) {
        val u = min(w, h) * 0.5f
        val cx = w * 0.5f
        val cy = h * 0.5f
        val baseR = min(w, h) * 0.22f * state.ringRadius
        val scaleFactor = min(w, h) / 720f
        strokePaint.reset()
        strokePaint.isAntiAlias = true
        strokePaint.style = Paint.Style.STROKE
        strokePaint.strokeWidth = max(0.004f * u, layer.style.strokeWidthDp * scaleFactor)
        strokePaint.xfermode = blendXfer

        when (layer.style.geometricStyle) {
            GeometricStyle.FLOATING_CUBES_25D -> {
                val cubeSize = baseR * 0.65f * (1f + frame.getBand("sub_bass") * 0.3f)
                val rotY = timeSec * 0.9f * layer.style.speed
                val rotX = timeSec * 0.55f * layer.style.speed
                val cosY = cos(rotY)
                val sinY = sin(rotY)
                val cosX = cos(rotX)
                val sinX = sin(rotX)
                for (idx in 0 until 8) {
                    val vx = cubeVertsX[idx]
                    val vy = cubeVertsY[idx]
                    val vz = cubeVertsZ[idx]
                    val x1 = vx * cosY - vz * sinY
                    val z1 = vx * sinY + vz * cosY
                    val y2 = vy * cosX - z1 * sinX
                    val z2 = vy * sinX + z1 * cosX
                    val persp = 3.2f / (3.2f + z2)
                    cubeProjX[idx] = cx + x1 * cubeSize * persp
                    cubeProjY[idx] = cy + y2 * cubeSize * persp
                }
                strokePaint.color = c1
                strokePaint.alpha = alpha
                for (e in cubeEdgeA.indices) {
                    val a = cubeEdgeA[e]
                    val b = cubeEdgeB[e]
                    canvas.drawLine(cubeProjX[a], cubeProjY[a], cubeProjX[b], cubeProjY[b], strokePaint)
                }
            }
            GeometricStyle.LASER_TUNNEL -> {
                val rings = 8
                for (i in 0 until rings) {
                    val phase = ((i.toFloat() / rings + timeSec * 0.45f * layer.style.speed) % 1f)
                    val r = phase * min(w, h) * 0.55f
                    strokePaint.color = lerpColor(c1, c2, phase)
                    strokePaint.alpha = (alpha * (1f - phase * 0.65f)).toInt()
                    drawPolygonPath(canvas, cx, cy, r, 6, timeSec * 0.4f + i * 0.2f)
                }
            }
            GeometricStyle.ROTATING_POLYGONS -> {
                for (i in 0 until 3) {
                    val r = baseR * (0.75f + i * 0.32f)
                    strokePaint.color = if (i % 2 == 0) c1 else c2
                    strokePaint.alpha = (alpha * (1f - i * 0.2f)).toInt()
                    drawPolygonPath(canvas, cx, cy, r, 5 + i, timeSec * (0.4f + i * 0.2f) * (if (i % 2 == 0) 1f else -1f))
                }
            }
            GeometricStyle.SPHERE_MESH_25D -> {
                val rings = 5
                for (i in 1..rings) {
                    val t = i.toFloat() / (rings + 1)
                    val rx = baseR * sin(t * PI).toFloat()
                    val ry = rx * 0.35f
                    val yOff = (t - 0.5f) * baseR * 1.6f
                    strokePaint.color = lerpColor(c1, c2, t)
                    strokePaint.alpha = alpha
                    scratchRect.set(cx - rx, cy + yOff - ry, cx + rx, cy + yOff + ry)
                    canvas.drawOval(scratchRect, strokePaint)
                }
                canvas.drawCircle(cx, cy, baseR, strokePaint)
            }
            else -> {
                val rings = 4
                for (i in 0 until rings) {
                    val pulse = if (layer.style.geometricStyle == GeometricStyle.EXPANDING_CIRCLES) {
                        ((timeSec * 0.5f + i.toFloat() / rings) % 1f) * baseR * 1.8f
                    } else {
                        baseR * (0.78f + i * 0.22f + frame.getBand("bass") * 0.16f)
                    }
                    strokePaint.color = lerpColor(c1, c2, i.toFloat() / rings)
                    strokePaint.alpha = (alpha * (1f - i * 0.18f)).toInt()
                    canvas.drawCircle(cx, cy, pulse, strokePaint)
                }
            }
        }
        strokePaint.xfermode = null
    }

    private fun drawPolygonPath(canvas: Canvas, cx: Float, cy: Float, radius: Float, sides: Int, rotRad: Float) {
        val path = scratchPath
        path.reset()
        for (i in 0 until sides) {
            val a = rotRad + (i.toFloat() / sides) * 2f * PI.toFloat()
            val px = cx + cos(a) * radius
            val py = cy + sin(a) * radius
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        path.close()
        canvas.drawPath(path, strokePaint)
    }

    private fun drawAtmospheric(
        canvas: Canvas,
        w: Float,
        h: Float,
        layer: SceneLayer,
        state: EvaluatedLayerState,
        frame: AudioAnalysisFrame,
        timeSec: Float,
        c1: Int,
        c2: Int,
        alpha: Int,
        blendXfer: PorterDuffXfermode?
    ) {
        fillPaint.reset()
        fillPaint.isAntiAlias = true
        fillPaint.xfermode = blendXfer

        when (layer.style.atmosphericStyle) {
            AtmosphericStyle.BEAT_FLASH -> {
                // Flash-safety cap: <= 2 pulses/sec, smoothed envelope, avoid pure red flashing
                val safeGate = if (((timeSec * 2f).toInt() % 2) == 0) frame.beatEvent * 0.55f else 0f
                val flashAlpha = (alpha * safeGate * 0.55f).toInt().coerceIn(0, 140)
                val r = Color.red(c1)
                val g = Color.green(c1)
                val b = Color.blue(c1)
                val safeCol = if (r > 190 && g < 60 && b < 60) Color.argb(flashAlpha, 210, 140, 255) else Color.argb(flashAlpha, r, g, b)
                fillPaint.color = safeCol
                canvas.drawRect(0f, 0f, w, h, fillPaint)
            }
            AtmosphericStyle.VIGNETTE_PULSE -> {
                val innerR = min(w, h) * (0.35f + frame.beatEvent * 0.08f)
                val outerR = max(w, h) * 0.78f
                fillPaint.shader = RadialGradient(
                    w * 0.5f, h * 0.5f, outerR,
                    intArrayOf(Color.TRANSPARENT, Color.argb(alpha, Color.red(c1), Color.green(c1), Color.blue(c1))),
                    floatArrayOf((innerR / outerR).coerceIn(0.1f, 0.85f), 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawRect(0f, 0f, w, h, fillPaint)
                fillPaint.shader = null
            }
            AtmosphericStyle.LIGHT_RAYS -> {
                val rays = 8
                val cx = w * 0.5f
                val cy = h * 0.45f
                val maxR = max(w, h) * 0.85f
                val path = scratchPath
                for (i in 0 until rays) {
                    val baseAngle = timeSec * 0.25f + (i.toFloat() / rays) * 2f * PI.toFloat()
                    val spread = 0.11f
                    path.reset()
                    path.moveTo(cx, cy)
                    path.lineTo(cx + cos(baseAngle - spread) * maxR, cy + sin(baseAngle - spread) * maxR)
                    path.lineTo(cx + cos(baseAngle + spread) * maxR, cy + sin(baseAngle + spread) * maxR)
                    path.close()
                    val col = if (i % 2 == 0) c1 else c2
                    fillPaint.color = Color.argb((alpha * (0.35f + frame.rms * 0.5f)).toInt().coerceIn(0, 255), Color.red(col), Color.green(col), Color.blue(col))
                    canvas.drawPath(path, fillPaint)
                }
            }
            else -> {
                val r = min(w, h) * (0.38f + frame.rms * 0.22f)
                val centerCol = Color.argb(alpha, Color.red(c1), Color.green(c1), Color.blue(c1))
                fillPaint.shader = RadialGradient(w * 0.5f, h * 0.5f, r.coerceAtLeast(10f), centerCol, Color.TRANSPARENT, Shader.TileMode.CLAMP)
                canvas.drawCircle(w * 0.5f, h * 0.5f, r, fillPaint)
                fillPaint.shader = null
            }
        }
        fillPaint.xfermode = null
    }

    fun resolveTypeface(font: TypographyFont, bold: Boolean = true): Typeface {
        val cacheKey = font.ordinal * 2 + if (bold) 1 else 0
        return fontCache.getOrPut(cacheKey) {
            val ctx = context
            val style = if (bold) Typeface.BOLD else Typeface.NORMAL
            fun loadRes(resId: Int, fallback: Typeface): Typeface {
                val base = ctx?.let { runCatching { ResourcesCompat.getFont(it, resId) }.getOrNull() }
                return if (base != null) Typeface.create(base, style) else Typeface.create(fallback, style)
            }
            when (font) {
                TypographyFont.INTER -> loadRes(R.font.inter, Typeface.SANS_SERIF)
                TypographyFont.POPPINS -> loadRes(R.font.poppins, Typeface.SANS_SERIF)
                TypographyFont.MONTSERRAT -> loadRes(R.font.montserrat, Typeface.SANS_SERIF)
                TypographyFont.BEBAS_NEUE -> loadRes(R.font.bebas_neue, Typeface.SANS_SERIF)
                TypographyFont.SPACE_MONO -> loadRes(R.font.space_mono, Typeface.MONOSPACE)
                TypographyFont.SPACE_GROTESK -> loadRes(R.font.space_grotesk, Typeface.SANS_SERIF)
                TypographyFont.JETBRAINS_MONO -> loadRes(R.font.jetbrains_mono, Typeface.MONOSPACE)
                TypographyFont.SERIF_EDITORIAL -> Typeface.create(Typeface.SERIF, style)
                TypographyFont.CONDENSED_IMPACT -> Typeface.create("sans-serif-condensed", style)
            }
        }
    }

    private fun drawTypography(
        canvas: Canvas,
        w: Float,
        h: Float,
        layer: SceneLayer,
        state: EvaluatedLayerState,
        frame: AudioAnalysisFrame,
        c1: Int,
        c2: Int,
        alpha: Int,
        outBounds: RectF
    ) {
        val rawText = layer.style.textContent
        if (rawText.isBlank()) {
            outBounds.set(w * 0.35f, h * 0.42f, w * 0.65f, h * 0.58f)
            return
        }
        val scaleFactor = min(w, h) / 720f
        val beatPulse = when (layer.style.typographyStyle) {
            TypographyStyle.BEAT_BOUNCE -> 1f + frame.beatEvent * 0.10f
            TypographyStyle.REACTIVE_GLOW -> 1f + frame.rms * 0.04f
            else -> 1f
        }

        textPaint.reset()
        textPaint.isAntiAlias = true
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.typeface = resolveTypeface(layer.style.fontFamily)
        val baseTextSize = layer.style.fontSizeSp * scaleFactor * 1.45f * beatPulse
        textPaint.textSize = baseTextSize
        textPaint.letterSpacing = if (layer.style.typographyStyle == TypographyStyle.ARTIST_SUBTITLE) 0.16f else 0.08f
        textPaint.color = c1
        textPaint.alpha = alpha

        val maxAllowedWidth = w * 0.88f
        val wrappedLines = wrapAndFitText(rawText, maxAllowedWidth, baseTextSize)

        val extraGlow = if (layer.style.typographyStyle == TypographyStyle.REACTIVE_GLOW) {
            1f + frame.rms * 0.8f + frame.beatEvent * 0.6f
        } else 1f
        if (state.glowIntensity > 0.05f) {
            textPaint.setShadowLayer(state.glowIntensity * 18f * scaleFactor * extraGlow, 0f, 0f, c2)
        }

        val fm = textPaint.fontMetrics
        val lineHeight = (fm.descent - fm.ascent) * 1.15f
        val totalHeight = lineHeight * wrappedLines.size
        val firstBaseline = h * 0.5f - totalHeight * 0.5f - fm.ascent
        var maxLineWidth = 0f

        for (idx in wrappedLines.indices) {
            val line = wrappedLines[idx]
            val measured = textPaint.measureText(line)
            if (measured > maxLineWidth) maxLineWidth = measured
            canvas.drawText(line, w * 0.5f, firstBaseline + idx * lineHeight, textPaint)
        }
        textPaint.clearShadowLayer()

        val padX = max(24f * scaleFactor, 18f)
        val padY = max(16f * scaleFactor, 12f)
        val halfW = (maxLineWidth * 0.5f).coerceAtLeast(36f * scaleFactor) + padX
        val halfH = (totalHeight * 0.5f).coerceAtLeast(18f * scaleFactor) + padY
        outBounds.set(w * 0.5f - halfW, h * 0.5f - halfH, w * 0.5f + halfW, h * 0.5f + halfH)
    }

    private fun wrapAndFitText(rawText: String, maxWidthPx: Float, baseTextSize: Float): List<String> {
        val explicitLines = rawText.split('\n')
        val out = ArrayList<String>(explicitLines.size + 2)
        for (rawLine in explicitLines) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty() || textPaint.measureText(trimmed) <= maxWidthPx) {
                out.add(trimmed)
                continue
            }
            // Word-wrap lines exceeding safe canvas width
            val words = trimmed.split(Regex("\\s+"))
            var current = StringBuilder()
            for (word in words) {
                val candidate = if (current.isEmpty()) word else "${current} $word"
                if (textPaint.measureText(candidate) <= maxWidthPx) {
                    current.setLength(0)
                    current.append(candidate)
                } else {
                    if (current.isNotEmpty()) out.add(current.toString())
                    current.setLength(0)
                    current.append(word)
                }
            }
            if (current.isNotEmpty()) out.add(current.toString())
        }
        // If any single unbreakable word/line still exceeds width, scale textSize down cleanly
        var widest = 0f
        for (line in out) {
            val m = textPaint.measureText(line)
            if (m > widest) widest = m
        }
        if (widest > maxWidthPx && widest > 1f) {
            val ratio = (maxWidthPx / widest).coerceIn(0.45f, 1f)
            textPaint.textSize = baseTextSize * ratio
        }
        return out
    }

    private fun drawSelectionBoundingBox(canvas: Canvas, bounds: RectF) {
        guidePaint.color = Color.argb(215, 0, 229, 255)
        guidePaint.strokeWidth = 2.5f
        canvas.drawRoundRect(bounds, 12f, 12f, guidePaint)
        // Corner handles
        val handleR = 7f
        fillPaint.reset()
        fillPaint.color = Color.rgb(0, 229, 255)
        canvas.drawCircle(bounds.left, bounds.top, handleR, fillPaint)
        canvas.drawCircle(bounds.right, bounds.top, handleR, fillPaint)
        canvas.drawCircle(bounds.left, bounds.bottom, handleR, fillPaint)
        canvas.drawCircle(bounds.right, bounds.bottom, handleR, fillPaint)
    }

    private fun drawSafeAreaGuides(canvas: Canvas, w: Float, h: Float, mode: SafeGuideMode) {
        guidePaint.color = Color.argb(120, 241, 245, 249)
        guidePaint.strokeWidth = 1.5f
        when (mode) {
            SafeGuideMode.TITLE_ACTION -> {
                canvas.drawRect(w * 0.05f, h * 0.05f, w * 0.95f, h * 0.95f, guidePaint)
                canvas.drawRect(w * 0.10f, h * 0.10f, w * 0.90f, h * 0.90f, guidePaint)
            }
            SafeGuideMode.YOUTUBE_SHORTS, SafeGuideMode.TIKTOK -> {
                // Safe zone accounting for right-side action buttons & bottom caption overlay
                canvas.drawRect(w * 0.06f, h * 0.12f, w * 0.84f, h * 0.78f, guidePaint)
            }
            SafeGuideMode.NONE -> Unit
        }
    }

    private fun computeLoopVideoTimeMs(timelineMs: Long, layer: SceneLayer, assetDurationMs: Long): Long {
        val dur = assetDurationMs.coerceAtLeast(100L)
        val elapsed = ((timelineMs - layer.startMs).coerceAtLeast(0L) * layer.playbackSpeed).toLong() + layer.trimStartMs
        return if (layer.loopMedia) elapsed % dur else elapsed.coerceAtMost(dur - 1L)
    }

    private fun getOrLoadBitmap(path: String, reqW: Int, reqH: Int): Bitmap? {
        bitmapCache[path]?.let { if (!it.isRecycled) return it }
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, opts)
        if (opts.outWidth <= 0 || opts.outHeight <= 0) return null
        var inSample = 1
        while ((opts.outWidth / inSample) > reqW.coerceAtLeast(512) * 2 &&
            (opts.outHeight / inSample) > reqH.coerceAtLeast(512) * 2
        ) {
            inSample *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = inSample }
        val bmp = BitmapFactory.decodeFile(path, decodeOpts) ?: return null
        bitmapCache[path] = bmp
        return bmp
    }

    private fun getVideoFrameAtMs(
        path: String,
        timeMs: Long,
        exactFrame: Boolean,
        reqW: Int,
        reqH: Int
    ): Bitmap? {
        if (path in failedVideoPaths) return null
        val quantMs = if (exactFrame) timeMs else (timeMs / 150L) * 150L
        val cached = videoFrameCache[path]
        if (cached != null && cached.first == quantMs && !cached.second.isRecycled) {
            return cached.second
        }
        val retriever = videoRetrievers[path] ?: run {
            val r = MediaMetadataRetriever()
            val ok = runCatching { r.setDataSource(path) }.isSuccess
            if (!ok) {
                runCatching { r.release() }
                failedVideoPaths.add(path)
                return null
            }
            videoRetrievers[path] = r
            r
        }
        val frameBmp = runCatching {
            val opt = if (exactFrame) MediaMetadataRetriever.OPTION_CLOSEST else MediaMetadataRetriever.OPTION_CLOSEST_SYNC
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1 && reqW > 0 && reqH > 0) {
                retriever.getScaledFrameAtTime(quantMs * 1000L, opt, reqW.coerceIn(64, 1920), reqH.coerceIn(64, 1920))
            } else {
                retriever.getFrameAtTime(quantMs * 1000L, opt)
            }
        }.getOrNull()
        if (frameBmp != null) {
            val previous = videoFrameCache.put(path, quantMs to frameBmp)
            if (previous != null && previous.second !== frameBmp && !previous.second.isRecycled) {
                previous.second.recycle()
            }
        }
        return frameBmp ?: cached?.second
    }

    private fun blendModeToXfermode(mode: LayerBlendMode): PorterDuffXfermode? {
        return when (mode) {
            LayerBlendMode.NORMAL -> null
            LayerBlendMode.ADD -> xferAdd
            LayerBlendMode.SCREEN -> xferScreen
            LayerBlendMode.MULTIPLY -> xferMultiply
            LayerBlendMode.OVERLAY -> xferOverlay
        }
    }

    private fun applyColorIntensity(argb: Int, intensity: Float, alpha: Int): Int {
        val r = (Color.red(argb) * intensity).toInt().coerceIn(0, 255)
        val g = (Color.green(argb) * intensity).toInt().coerceIn(0, 255)
        val b = (Color.blue(argb) * intensity).toInt().coerceIn(0, 255)
        return Color.argb(alpha, r, g, b)
    }

    private fun lerpColor(c1: Int, c2: Int, t: Float): Int {
        val f = t.coerceIn(0f, 1f)
        val a = (Color.alpha(c1) + (Color.alpha(c2) - Color.alpha(c1)) * f).toInt()
        val r = (Color.red(c1) + (Color.red(c2) - Color.red(c1)) * f).toInt()
        val g = (Color.green(c1) + (Color.green(c2) - Color.green(c1)) * f).toInt()
        val b = (Color.blue(c1) + (Color.blue(c2) - Color.blue(c1)) * f).toInt()
        return Color.argb(a, r, g, b)
    }

    private fun darkenColor(color: Int, factor: Float): Int {
        return Color.argb(
            Color.alpha(color),
            (Color.red(color) * factor).toInt().coerceIn(0, 255),
            (Color.green(color) * factor).toInt().coerceIn(0, 255),
            (Color.blue(color) * factor).toInt().coerceIn(0, 255)
        )
    }

    private fun hashFloat(seed: Int): Float {
        var x = seed
        x = (x xor (x shl 13))
        x = (x xor (x ushr 17))
        x = (x xor (x shl 5))
        return ((x and 0x7FFFFFFF) % 10000) / 10000f
    }

    fun retainAssets(assets: List<MediaAsset>) {
        val activePaths = HashSet<String>(assets.size)
        for (a in assets) activePaths.add(a.localPath)
        failedVideoPaths.clear()

        val bmpIt = bitmapCache.entries.iterator()
        while (bmpIt.hasNext()) {
            val e = bmpIt.next()
            if (e.key !in activePaths) {
                bmpIt.remove()
            }
        }
        val frameIt = videoFrameCache.entries.iterator()
        while (frameIt.hasNext()) {
            val e = frameIt.next()
            if (e.key !in activePaths) {
                if (!e.value.second.isRecycled) e.value.second.recycle()
                frameIt.remove()
            }
        }
        val retIt = videoRetrievers.entries.iterator()
        while (retIt.hasNext()) {
            val e = retIt.next()
            if (e.key !in activePaths) {
                runCatching { e.value.release() }
                retIt.remove()
            }
        }
    }

    fun release() {
        captionRenderer.clearCache()
        bitmapCache.values.forEach { if (!it.isRecycled) it.recycle() }
        bitmapCache.clear()
        videoFrameCache.values.forEach { if (!it.second.isRecycled) it.second.recycle() }
        videoFrameCache.clear()
        videoRetrievers.values.forEach { runCatching { it.release() } }
        videoRetrievers.clear()
        failedVideoPaths.clear()
    }
}
