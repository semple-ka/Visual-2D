package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.KeyframeProperty
import com.example.model.ProjectDocument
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

@Composable
fun TimelineSection(
    project: ProjectDocument,
    positionMs: Long,
    beatMarkersMs: List<Long>,
    selectedLayerId: String?,
    onSeekMs: (Long) -> Unit,
    onSelectLayer: (String) -> Unit,
    onToggleBeatSnap: (Boolean) -> Unit,
    onCycleSubdivision: () -> Unit,
    onAddKeyframe: (String, KeyframeProperty) -> Unit,
    modifier: Modifier = Modifier
) {
    var zoomFactor by remember { mutableFloatStateOf(1.0f) }
    val scrollState = rememberScrollState()
    val keyframePath = remember { Path() }
    val durationMs = project.durationMs.coerceAtLeast(3000L)
    val trackWidthDp = (340f * zoomFactor).coerceIn(320f, 1800f).dp
    val primaryAudio = remember(project.assets, project.primaryAudioAssetId) {
        project.assets.firstOrNull { it.id == project.primaryAudioAssetId }
            ?: project.assets.firstOrNull { it.waveformPeaks.isNotEmpty() }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(StudioSurface)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // Timeline Toolbar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("LINIMASA", style = MaterialTheme.typography.labelMedium, color = NeonCyan)
                StudioChip(
                    label = if (project.bpmConfig.snapToBeat) "Snap: Ketukan" else "Snap: Mati",
                    selected = project.bpmConfig.snapToBeat,
                    accentColor = ElectricViolet,
                    onClick = { onToggleBeatSnap(!project.bpmConfig.snapToBeat) },
                    modifier = Modifier.testTag("timeline_snap_toggle")
                )
                StudioChip(
                    label = "1/${project.bpmConfig.beatSubdivision}",
                    selected = project.bpmConfig.beatSubdivision > 1,
                    onClick = onCycleSubdivision
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (selectedLayerId != null && selectedLayerId != com.example.renderer.CompositionRenderer.TEMPLATE_HIT_ID) {
                    StudioChip(
                        label = "+ Keyframe",
                        selected = true,
                        accentColor = ElectricViolet,
                        onClick = { onAddKeyframe(selectedLayerId, KeyframeProperty.OPACITY) },
                        modifier = Modifier.testTag("timeline_add_keyframe")
                    )
                }
                IconButton(onClick = { zoomFactor = (zoomFactor - 0.35f).coerceAtLeast(1f) }) {
                    Icon(Icons.Default.ZoomOut, contentDescription = "Perkecil Linimasa", tint = TextSecondary)
                }
                IconButton(onClick = { zoomFactor = (zoomFactor + 0.35f).coerceAtMost(5f) }) {
                    Icon(Icons.Default.ZoomIn, contentDescription = "Perbesar Linimasa", tint = TextSecondary)
                }
            }
        }

        // Scrollable Waveform + Beat Grid + Layer Tracks
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = true)
                .clip(RoundedCornerShape(8.dp))
                .background(ObsidianBg)
                .horizontalScroll(scrollState)
        ) {
            Column(
                modifier = Modifier
                    .width(trackWidthDp)
                    .padding(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // Ruler + Waveform Strip
                Surface(
                    color = StudioSurfaceContainer,
                    border = BorderStroke(1.dp, StudioOutline),
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(58.dp)
                        .pointerInput(durationMs) {
                            detectTapGestures { offset ->
                                val frac = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                onSeekMs((frac * durationMs).toLong())
                            }
                        }
                        .testTag("timeline_waveform_scrub")
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val w = size.width
                        val h = size.height
                        val midY = h * 0.55f

                        // Beat grid lines
                        for (beatMs in beatMarkersMs) {
                            val bx = (beatMs.toFloat() / durationMs) * w
                            drawLine(
                                color = ElectricViolet.copy(alpha = 0.35f),
                                start = Offset(bx, 0f),
                                end = Offset(bx, h),
                                strokeWidth = 1.5f
                            )
                        }

                        // Real decoded audio waveform peaks
                        val peaks = primaryAudio?.waveformPeaks.orEmpty()
                        if (peaks.isNotEmpty()) {
                            val barW = w / peaks.size
                            for (i in peaks.indices) {
                                val amp = peaks[i].coerceIn(0.03f, 1f) * (h * 0.38f)
                                val x = i * barW
                                drawLine(
                                    color = NeonCyan.copy(alpha = 0.78f),
                                    start = Offset(x, midY - amp),
                                    end = Offset(x, midY + amp),
                                    strokeWidth = maxOf(1.2f, barW * 0.7f)
                                )
                            }
                        } else {
                            drawLine(
                                color = TextMuted.copy(alpha = 0.4f),
                                start = Offset(0f, midY),
                                end = Offset(w, midY),
                                strokeWidth = 1.5f
                            )
                        }

                        // Playhead
                        val px = ((positionMs.toFloat() / durationMs).coerceIn(0f, 1f)) * w
                        drawLine(
                            color = Color.White,
                            start = Offset(px, 0f),
                            end = Offset(px, h),
                            strokeWidth = 3f
                        )
                    }
                }

                // Layer Tracks + Keyframe Diamonds
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(project.layers, key = { it.id }) { layer ->
                        val isSelected = layer.id == selectedLayerId
                        Surface(
                            color = if (isSelected) StudioSurfaceHigh else StudioSurfaceContainer,
                            border = BorderStroke(1.dp, if (isSelected) NeonCyan else StudioOutline),
                            shape = RoundedCornerShape(5.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(30.dp)
                                .clickable { onSelectLayer(layer.id) }
                        ) {
                            Box(modifier = Modifier.fillMaxSize()) {
                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    val w = size.width
                                    val h = size.height
                                    val startX = (layer.startMs.toFloat() / durationMs).coerceIn(0f, 1f) * w
                                    val endX = (layer.endMs.toFloat() / durationMs).coerceIn(0f, 1f) * w
                                    val barColor = Color(layer.style.primaryColorHex).copy(alpha = if (layer.visible) 0.35f else 0.12f)
                                    drawRect(
                                        color = barColor,
                                        topLeft = Offset(startX, 3f),
                                        size = androidx.compose.ui.geometry.Size((endX - startX).coerceAtLeast(8f), h - 6f)
                                    )
                                    // Keyframe diamonds
                                    for (kf in layer.keyframes) {
                                        val kx = (kf.timeMs.toFloat() / durationMs).coerceIn(0f, 1f) * w
                                        val ky = h * 0.5f
                                        keyframePath.reset()
                                        keyframePath.moveTo(kx, ky - 5f)
                                        keyframePath.lineTo(kx + 5f, ky)
                                        keyframePath.lineTo(kx, ky + 5f)
                                        keyframePath.lineTo(kx - 5f, ky)
                                        keyframePath.close()
                                        drawPath(keyframePath, ElectricViolet)
                                    }
                                    // Playhead cursor
                                    val px = ((positionMs.toFloat() / durationMs).coerceIn(0f, 1f)) * w
                                    drawLine(Color.White.copy(alpha = 0.8f), Offset(px, 0f), Offset(px, h), 2f)
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "${layer.category.label.take(3).uppercase()} · ${layer.name}",
                                        style = MonoReadoutStyle,
                                        color = if (layer.visible) TextPrimary else TextMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (layer.keyframes.isNotEmpty()) {
                                        Text(
                                            text = "${layer.keyframes.size} kf",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = ElectricViolet
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
