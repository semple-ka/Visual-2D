package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.audio.AudioAnalysisFrame
import com.example.model.LayerType
import com.example.model.PerformanceMode
import com.example.model.ProjectDocument
import com.example.model.VisualTemplateId
import com.example.renderer.AudioReactiveEvaluator
import com.example.renderer.CompositionRenderer
import com.example.renderer.RenderTelemetry
import com.example.ui.theme.ElectricViolet
import com.example.ui.theme.MonoReadoutStyle
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.StudioOutline
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioSurfaceContainer
import com.example.ui.theme.StudioSurfaceHigh
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlin.math.abs
import kotlin.math.roundToInt
import java.util.Locale

@Composable
fun PreviewCanvasSection(
    project: ProjectDocument,
    analysisFrame: AudioAnalysisFrame,
    positionMs: Long,
    isPlaying: Boolean,
    loopEnabled: Boolean,
    playbackSpeed: Float,
    selectedLayerId: String?,
    showGuides: Boolean,
    isFullscreen: Boolean,
    onTogglePlayPause: () -> Unit,
    onStop: () -> Unit,
    onToggleLoop: () -> Unit,
    onCycleSpeed: () -> Unit,
    onToggleGuides: () -> Unit,
    onCyclePerformanceMode: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onSelectLayer: (String) -> Unit = {},
    onEditSelectedLayer: (() -> Unit)? = null,
    onTransformSelectedLayer: (dxNorm: Float, dyNorm: Float, zoom: Float, rotDeg: Float) -> Unit,
    modifier: Modifier = Modifier,
    beatTimestampsMs: List<Long> = emptyList(),
    onFpsMeasured: (Float) -> Unit = {}
) {
    val context = LocalContext.current
    val renderer = remember { CompositionRenderer(AudioReactiveEvaluator(), context.applicationContext) }
    LaunchedEffect(project.id, project.assets) {
        renderer.retainAssets(project.assets)
    }
    DisposableEffect(Unit) {
        onDispose { renderer.release() }
    }

    val currentLayerId by rememberUpdatedState(selectedLayerId)
    val currentTransformCallback by rememberUpdatedState(onTransformSelectedLayer)
    val currentSelectLayerCallback by rememberUpdatedState(onSelectLayer)
    val currentFpsCallback by rememberUpdatedState(onFpsMeasured)
    val selectedLayer = remember(project.layers, selectedLayerId) {
        project.layers.firstOrNull { it.id == selectedLayerId }
    }
    val isTemplateSelected = selectedLayerId == CompositionRenderer.TEMPLATE_HIT_ID &&
        project.templateConfig.templateId != VisualTemplateId.NONE

    val (targetW, targetH) = remember(project.canvasConfig) { project.canvasConfig.resolvedDimensions() }
    val aspect = (targetW.toFloat() / targetH.coerceAtLeast(1).toFloat()).coerceIn(0.35f, 3.0f)

    var telemetrySnapshot by remember { mutableStateOf(RenderTelemetry()) }
    var measuredFps by remember { mutableFloatStateOf(30f) }
    val fpsTracker = remember {
        object {
            var lastNs = 0L
            var lastPublishNs = 0L
            var emaFps = 30f
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(ObsidianBg),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // Canvas Stage
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = true)
                .background(Color(0xFF06070B))
                .padding(6.dp),
            contentAlignment = Alignment.Center
        ) {
            val maxW = constraints.maxWidth.toFloat().coerceAtLeast(100f)
            val maxH = constraints.maxHeight.toFloat().coerceAtLeast(100f)
            val canvasModifier = if (maxW / maxH > aspect) {
                Modifier
                    .height(maxHeight)
                    .aspectRatio(aspect)
            } else {
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(aspect)
            }

            Surface(
                modifier = canvasModifier
                    .clip(RoundedCornerShape(8.dp))
                    .pointerInput(Unit) {
                        detectTapGestures { tapOffset ->
                            renderer.hitTestLayer(tapOffset.x, tapOffset.y)?.let { hitId ->
                                currentSelectLayerCallback(hitId)
                            }
                        }
                    }
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, rotation ->
                            if (currentLayerId == null) return@detectTransformGestures
                            val dx = pan.x / size.width.coerceAtLeast(1)
                            val dy = pan.y / size.height.coerceAtLeast(1)
                            currentTransformCallback(dx, dy, zoom, rotation)
                        }
                    }
                    .testTag("live_preview_canvas"),
                color = ObsidianBg,
                border = BorderStroke(1.dp, StudioOutline),
                shape = RoundedCornerShape(8.dp)
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val cw = size.width.toInt().coerceAtLeast(2)
                        val ch = size.height.toInt().coerceAtLeast(2)
                        val nowNs = System.nanoTime()
                        val deltaMs = if (fpsTracker.lastNs > 0L) {
                            ((nowNs - fpsTracker.lastNs) / 1_000_000f).coerceIn(4f, 200f)
                        } else 33.3f
                        if (fpsTracker.lastNs > 0L && isPlaying) {
                            val instFps = (1000f / deltaMs).coerceIn(1f, 120f)
                            fpsTracker.emaFps = fpsTracker.emaFps * 0.85f + instFps * 0.15f
                        }
                        fpsTracker.lastNs = nowNs

                        drawIntoCanvas { canvas ->
                            renderer.renderComposition(
                                canvas = canvas.nativeCanvas,
                                width = cw,
                                height = ch,
                                project = project,
                                frame = analysisFrame,
                                timeMs = positionMs,
                                selectedLayerId = selectedLayerId,
                                showSelectionOverlay = showGuides,
                                isExportMode = false,
                                deltaMs = deltaMs,
                                beatTimestampsMs = beatTimestampsMs
                            )
                        }

                        if (nowNs - fpsTracker.lastPublishNs > 350_000_000L) {
                            fpsTracker.lastPublishNs = nowNs
                            telemetrySnapshot = renderer.getLastTelemetry()
                            measuredFps = fpsTracker.emaFps
                            currentFpsCallback(fpsTracker.emaFps)
                        }
                    }

                    // Compact Resolution & Beat Telemetry Overlay
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(8.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(ObsidianBg.copy(alpha = 0.68f))
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${targetW}×${targetH} · ${project.canvasConfig.fps}fps",
                            style = MonoReadoutStyle,
                            color = TextSecondary
                        )
                        Text(
                            text = "${String.format(Locale.US, "%.1f", project.bpmConfig.activeBpm)} BPM",
                            style = MonoReadoutStyle,
                            color = if (analysisFrame.beatEvent > 0.55f) NeonCyan else ElectricViolet
                        )
                    }

                    // Toggleable Dev HUD
                    if (project.templateConfig.showDevHud) {
                        Surface(
                            color = ObsidianBg.copy(alpha = 0.82f),
                            border = BorderStroke(1.dp, NeonCyan.copy(alpha = 0.55f)),
                            shape = RoundedCornerShape(6.dp),
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(8.dp)
                                .testTag("dev_hud_overlay")
                        ) {
                            Text(
                                text = "FPS:${measuredFps.roundToInt()} · Draw:${telemetrySnapshot.drawCalls} · Layer:${telemetrySnapshot.activeLayers} · Tex:${telemetrySnapshot.cachedTextures} · Loop:${telemetrySnapshot.renderLoopCount}",
                                style = MonoReadoutStyle,
                                color = NeonCyan,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }

                    if ((selectedLayer != null || isTemplateSelected) && showGuides) {
                        Row(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(8.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(ObsidianBg.copy(alpha = 0.72f))
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (isTemplateSelected) {
                                Text(
                                    text = "${project.templateConfig.templateId.shortCode}·${project.templateConfig.variantId.shortCode}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = NeonCyan
                                )
                                Text(
                                    text = "Tarik: geser · Cubit: skala",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextSecondary
                                )
                            } else if (selectedLayer != null) {
                                Text(
                                    text = selectedLayer.name,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = NeonCyan
                                )
                                if (selectedLayer.type == LayerType.TYPOGRAPHY && onEditSelectedLayer != null) {
                                    Text(
                                        text = "Edit Teks",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ElectricViolet,
                                        modifier = Modifier
                                            .clickable { onEditSelectedLayer() }
                                            .testTag("canvas_edit_text_badge")
                                    )
                                }
                            }
                        }
                    }

                    IconButton(
                        onClick = onToggleFullscreen,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(4.dp)
                            .testTag("fullscreen_preview_button")
                    ) {
                        Icon(
                            imageVector = if (isFullscreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                            contentDescription = "Layar Penuh",
                            tint = TextPrimary
                        )
                    }
                }
            }
        }

        // Transport Controls Bar
        Surface(
            color = StudioSurface,
            border = BorderStroke(1.dp, StudioOutline),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        color = NeonCyan,
                        shape = CircleShape,
                        modifier = Modifier.size(40.dp)
                    ) {
                        IconButton(
                            onClick = onTogglePlayPause,
                            modifier = Modifier.testTag("transport_play_pause")
                        ) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = if (isPlaying) "Jeda" else "Putar",
                                tint = ObsidianBg
                            )
                        }
                    }
                    IconButton(
                        onClick = onStop,
                        modifier = Modifier.testTag("transport_stop")
                    ) {
                        Icon(Icons.Default.Stop, contentDescription = "Berhenti", tint = TextPrimary)
                    }
                    IconButton(
                        onClick = onToggleLoop,
                        modifier = Modifier.testTag("transport_loop")
                    ) {
                        Icon(
                            Icons.Default.Repeat,
                            contentDescription = "Ulang",
                            tint = if (loopEnabled) NeonCyan else TextMuted
                        )
                    }
                }

                // Timecode Readout
                Text(
                    text = "${formatTimecodeMs(positionMs)} / ${formatTimecodeMs(project.durationMs)}",
                    style = MonoReadoutStyle,
                    color = TextPrimary,
                    modifier = Modifier.testTag("transport_timecode")
                )

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    StudioChip(
                        label = "${playbackSpeed}x",
                        selected = abs(playbackSpeed - 1f) > 0.05f,
                        onClick = onCycleSpeed,
                        modifier = Modifier.testTag("transport_speed")
                    )
                    StudioChip(
                        label = when (project.canvasConfig.performanceMode) {
                            PerformanceMode.PERFORMANCE -> "Perf"
                            PerformanceMode.BALANCED -> "Seimbang"
                            PerformanceMode.QUALITY -> "HQ"
                        },
                        selected = project.canvasConfig.performanceMode == PerformanceMode.QUALITY,
                        accentColor = ElectricViolet,
                        onClick = onCyclePerformanceMode,
                        modifier = Modifier.testTag("preview_quality_button")
                    )
                    IconButton(onClick = onToggleGuides) {
                        Icon(
                            Icons.Default.GridOn,
                            contentDescription = "Panduan Area Aman",
                            tint = if (showGuides) NeonCyan else TextMuted
                        )
                    }
                }
            }
        }
    }
}
