package com.example.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.audio.AudioAnalysisFrame
import com.example.model.AssetType
import com.example.model.BackgroundKind
import com.example.model.ProjectDocument
import com.example.model.TemplateConfig
import com.example.model.TemplateVariantId
import com.example.model.VisualTemplateId
import com.example.renderer.TemplateRenderer
import com.example.ui.theme.AmberMeter
import com.example.ui.theme.ClipCoral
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
import java.io.File
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TemplatePickerSheet(
    project: ProjectDocument,
    analysisFrame: AudioAnalysisFrame,
    beatMarkersMs: List<Long>,
    positionMs: Long,
    isPlaying: Boolean,
    measuredFps: Float,
    onTogglePlayPause: () -> Unit,
    onApplyTemplate: (VisualTemplateId, TemplateVariantId) -> Unit,
    onUpdateTemplateConfig: ((TemplateConfig) -> TemplateConfig) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cfg = project.templateConfig
    var draftTemplate by remember(cfg.templateId) {
        mutableStateOf(if (cfg.templateId == VisualTemplateId.NONE) VisualTemplateId.T1_BLOB else cfg.templateId)
    }
    var draftVariant by remember(cfg.variantId) { mutableStateOf(cfg.variantId) }
    var freezeThumbnails by remember { mutableStateOf(false) }
    var frozenTimeMs by remember { mutableLongStateOf(positionMs) }
    var frozenFrame by remember { mutableStateOf(analysisFrame) }

    // Auto-freeze live thumbnails if device preview drops below 28 FPS while playing
    LaunchedEffect(measuredFps, isPlaying) {
        if (isPlaying && measuredFps in 1f..27.5f && !freezeThumbnails) {
            freezeThumbnails = true
            frozenTimeMs = positionMs
            frozenFrame = analysisFrame
        }
    }

    val templateRenderer = remember { TemplateRenderer() }
    val imageAssets = remember(project.assets) {
        project.assets.filter { it.type == AssetType.IMAGE }
    }
    val visualAssets = remember(project.assets) {
        project.assets.filter { it.type == AssetType.IMAGE || it.type == AssetType.VIDEO }
    }
    val coverAsset = remember(project.assets, cfg.coverAssetId) {
        project.assets.firstOrNull { it.id == cfg.coverAssetId && it.type == AssetType.IMAGE }
            ?: project.assets.firstOrNull { it.type == AssetType.IMAGE }
    }
    val coverBitmap = remember(coverAsset?.localPath) {
        val path = coverAsset?.localPath
        if (path != null && File(path).exists()) {
            runCatching {
                val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
                BitmapFactory.decodeFile(path, opts)
            }.getOrNull()
        } else null
    }
    DisposableEffect(coverBitmap) {
        onDispose { coverBitmap?.recycle() }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.45f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentAlignment = Alignment.BottomCenter
    ) {
        Surface(
            color = StudioSurfaceContainer,
            border = BorderStroke(1.dp, StudioOutline),
            shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 680.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Header + Mini Player Bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Pilih Template Visual (20 Variasi)",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "${draftTemplate.label} · ${draftVariant.label}",
                            style = MaterialTheme.typography.bodySmall,
                            color = NeonCyan
                        )
                    }
                    Surface(
                        color = StudioSurface,
                        border = BorderStroke(1.dp, StudioOutline),
                        shape = RoundedCornerShape(20.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Surface(
                                color = NeonCyan,
                                shape = CircleShape,
                                modifier = Modifier.size(30.dp)
                            ) {
                                IconButton(
                                    onClick = onTogglePlayPause,
                                    modifier = Modifier.testTag("picker_mini_play_pause")
                                ) {
                                    Icon(
                                        imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                        contentDescription = if (isPlaying) "Jeda" else "Putar",
                                        tint = ObsidianBg,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                            Text(
                                text = formatTimecodeMs(positionMs),
                                style = MonoReadoutStyle,
                                color = TextPrimary
                            )
                            Text(
                                text = "${measuredFps.roundToInt()} FPS",
                                style = MonoReadoutStyle,
                                color = if (measuredFps in 1f..27.5f) AmberMeter else ElectricViolet
                            )
                        }
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.testTag("picker_close_button")) {
                        Icon(Icons.Default.Close, contentDescription = "Tutup", tint = TextSecondary)
                    }
                }

                // Scrollable body: 4-col shared live canvas + Background / Dim / Cover controls
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (freezeThumbnails) "Mode Beku Aktif (hemat GPU)" else "Pratinjau Live 4×5 (Satu Kanvas Bersama)",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (freezeThumbnails) AmberMeter else TextSecondary
                        )
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Bekukan", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                            Switch(
                                checked = freezeThumbnails,
                                onCheckedChange = { checked ->
                                    freezeThumbnails = checked
                                    if (checked) {
                                        frozenTimeMs = positionMs
                                        frozenFrame = analysisFrame
                                    }
                                }
                            )
                        }
                    }

                    // ONE shared Canvas rendering all 20 cells (T1..T5 x V1..V4)
                    val renderFrame = if (freezeThumbnails) frozenFrame else analysisFrame
                    val renderTime = if (freezeThumbnails) frozenTimeMs else positionMs
                    Surface(
                        color = ObsidianBg,
                        border = BorderStroke(1.dp, StudioOutline),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(320.dp)
                            .testTag("template_picker_shared_canvas")
                    ) {
                        Canvas(
                            modifier = Modifier
                                .fillMaxSize()
                                .pointerInput(Unit) {
                                    detectTapGestures { offset ->
                                        templateRenderer.hitTestPickerCell(
                                            tapX = offset.x,
                                            tapY = offset.y,
                                            width = size.width.toFloat(),
                                            height = size.height.toFloat(),
                                            columns = 4
                                        )?.let { (t, v) ->
                                            draftTemplate = t
                                            draftVariant = v
                                        }
                                    }
                                }
                        ) {
                            drawIntoCanvas { canvas ->
                                templateRenderer.renderTemplatePickerGrid(
                                    canvas = canvas.nativeCanvas,
                                    width = size.width,
                                    height = size.height,
                                    columns = 4,
                                    frame = renderFrame,
                                    beatTimestampsMs = beatMarkersMs,
                                    timeMs = renderTime,
                                    coverBitmap = coverBitmap,
                                    selectedTemplate = draftTemplate,
                                    selectedVariant = draftVariant
                                )
                            }
                        }
                    }

                    // Background & Scrim Controls
                    Surface(
                        color = StudioSurface,
                        border = BorderStroke(1.dp, StudioOutline),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Latar Belakang & Redup", style = MaterialTheme.typography.labelSmall, color = NeonCyan)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                BackgroundKind.entries.forEach { bg ->
                                    StudioChip(
                                        label = bg.label,
                                        selected = cfg.backgroundKind == bg,
                                        onClick = { onUpdateTemplateConfig { it.copy(backgroundKind = bg) } },
                                        modifier = Modifier.testTag("template_bg_${bg.name}")
                                    )
                                }
                            }
                            StudioSliderRow(
                                label = "Redup Latar (Dim)",
                                valueText = "${(cfg.bgDimPercent * 100).roundToInt()}%",
                                value = cfg.bgDimPercent,
                                valueRange = 0f..0.80f,
                                onValueChange = { d -> onUpdateTemplateConfig { it.copy(bgDimPercent = d) } }
                            )
                            if (draftTemplate == VisualTemplateId.T3_LINE_DISCS) {
                                StudioSliderRow(
                                    label = "Kecepatan String-Art (Maks 0.45/dtk)",
                                    valueText = String.format(java.util.Locale.US, "%.2f/dtk", cfg.stringArtKSpeed),
                                    value = cfg.stringArtKSpeed,
                                    valueRange = 0.05f..0.45f,
                                    accentColor = ElectricViolet,
                                    onValueChange = { k -> onUpdateTemplateConfig { it.copy(stringArtKSpeed = k) } }
                                )
                            }
                            if (imageAssets.isNotEmpty()) {
                                Text("Sampul Tengah (Cover)", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    StudioChip("Otomatis", cfg.coverAssetId == null) {
                                        onUpdateTemplateConfig { it.copy(coverAssetId = null) }
                                    }
                                    imageAssets.forEach { asset ->
                                        StudioChip(
                                            label = asset.displayName,
                                            selected = cfg.coverAssetId == asset.id,
                                            accentColor = ElectricViolet
                                        ) {
                                            onUpdateTemplateConfig { it.copy(coverAssetId = asset.id) }
                                        }
                                    }
                                }
                            }
                            if ((cfg.backgroundKind == BackgroundKind.IMAGE || cfg.backgroundKind == BackgroundKind.VIDEO) && visualAssets.isNotEmpty()) {
                                Text("Media Latar", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    visualAssets.forEach { asset ->
                                        StudioChip(
                                            label = asset.displayName,
                                            selected = cfg.bgAssetId == asset.id
                                        ) {
                                            onUpdateTemplateConfig { it.copy(bgAssetId = asset.id) }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Bottom Action Bar: Batal / Tanpa Template / Terapkan
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("picker_cancel_button")
                    ) {
                        Text("Batal", color = TextSecondary)
                    }
                    OutlinedButton(
                        onClick = {
                            onApplyTemplate(VisualTemplateId.NONE, draftVariant)
                            onDismiss()
                        },
                        border = BorderStroke(1.dp, ClipCoral),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("picker_none_button")
                    ) {
                        Text("Tanpa Template", color = ClipCoral)
                    }
                    Button(
                        onClick = {
                            onApplyTemplate(draftTemplate, draftVariant)
                            onDismiss()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = NeonCyan, contentColor = ObsidianBg),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("picker_apply_button")
                    ) {
                        Text("Terapkan", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}
