package com.example.ui

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.DeveloperMode
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.MovieCreation
import androidx.compose.material.icons.filled.PermMedia
import androidx.compose.material.icons.filled.Style
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.captions.SubtitleFileFormat
import com.example.model.AssetType
import com.example.model.PerformanceMode
import com.example.model.VisualTemplateId
import com.example.renderer.CompositionRenderer
import com.example.ui.theme.ElectricViolet
import com.example.ui.theme.EmeraldSuccess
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
import java.util.Locale

@Composable
fun StudioWorkspaceScreen(
    viewModel: StudioViewModel,
    onExportPackageClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val project by viewModel.project.collectAsStateWithLifecycle()
    val selectedLayerId by viewModel.selectedLayerId.collectAsStateWithLifecycle()
    val activeTab by viewModel.activeToolTab.collectAsStateWithLifecycle()
    val timelineExpanded by viewModel.timelineExpanded.collectAsStateWithLifecycle()
    val loopEnabled by viewModel.loopPlayback.collectAsStateWithLifecycle()
    val playbackSpeed by viewModel.playbackSpeed.collectAsStateWithLifecycle()
    val showGuides by viewModel.showOverlayGuides.collectAsStateWithLifecycle()
    val isImporting by viewModel.isImporting.collectAsStateWithLifecycle()
    val saveIndicator by viewModel.saveIndicator.collectAsStateWithLifecycle()
    val analysisFrame by viewModel.analysisFrame.collectAsStateWithLifecycle()
    val beatMarkersMs by viewModel.beatMarkersMs.collectAsStateWithLifecycle()
    val capabilities by viewModel.capabilities.collectAsStateWithLifecycle()
    val exportJobState by viewModel.exportJobState.collectAsStateWithLifecycle()
    val isPlaying by viewModel.isPlaying.collectAsStateWithLifecycle()
    val positionMs by viewModel.playbackPositionMs.collectAsStateWithLifecycle()
    val canUndo by viewModel.canUndo.collectAsStateWithLifecycle()
    val canRedo by viewModel.canRedo.collectAsStateWithLifecycle()
    val captionGenState by viewModel.captionGenState.collectAsStateWithLifecycle()
    val localAiModels by viewModel.localAiModels.collectAsStateWithLifecycle()
    val localModelInstallState by viewModel.localModelInstallState.collectAsStateWithLifecycle()

    var isFullscreen by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var renameText by remember { mutableStateOf(project.name) }
    var pendingSaveFile by remember { mutableStateOf<File?>(null) }
    var showTemplatePicker by remember { mutableStateOf(false) }
    var showAutoCaptionSheet by remember { mutableStateOf(false) }
    var measuredFps by remember { mutableFloatStateOf(30f) }
    var pendingSubtitleExportFormat by remember { mutableStateOf<SubtitleFileFormat?>(null) }

    // Tablet pane tabs
    var leftPaneTab by remember { mutableStateOf(StudioToolTab.LAYERS) }
    var rightPaneTab by remember { mutableStateOf(StudioToolTab.INSPECTOR) }

    // Zero-permission Photo Picker for images & videos + SAF for audio
    val visualPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(5)
    ) { uris ->
        if (uris.isNotEmpty()) viewModel.importMediaUris(uris, expectedCategory = null)
    }

    val audioPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) viewModel.importMediaUris(uris, expectedCategory = AssetType.AUDIO)
    }

    val saveExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { uri ->
        val file = pendingSaveFile
        pendingSaveFile = null
        if (uri != null && file != null) {
            viewModel.saveExportedFileToUri(file, uri)
        }
    }

    val importSubtitleLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importSubtitlesFromUri(uri, uri.lastPathSegment.orEmpty())
        }
    }

    val exportSubtitleLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        val fmt = pendingSubtitleExportFormat
        pendingSubtitleExportFormat = null
        if (uri != null && fmt != null) {
            viewModel.exportSubtitlesToUri(uri, fmt)
        }
    }

    val importLocalModelLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importLocalAiModelZip(uri)
        }
    }

    BackHandler {
        when {
            showTemplatePicker -> showTemplatePicker = false
            showAutoCaptionSheet -> showAutoCaptionSheet = false
            isFullscreen -> isFullscreen = false
            else -> viewModel.navigateToHub()
        }
    }

    val handleTransformSelection: (Float, Float, Float, Float) -> Unit = { dx, dy, zoom, rot ->
        val lid = selectedLayerId
        if (lid == CompositionRenderer.TEMPLATE_HIT_ID) {
            viewModel.transformActiveTemplate(dx, dy, zoom)
        } else if (lid != null) {
            viewModel.updateLayer(lid, recordUndo = false) { layer ->
                if (layer.locked) layer else layer.copy(
                    transform = layer.transform.copy(
                        x = (layer.transform.x + dx).coerceIn(0f, 1f),
                        y = (layer.transform.y + dy).coerceIn(0f, 1f),
                        scaleX = (layer.transform.scaleX * zoom).coerceIn(0.2f, 3f),
                        scaleY = (layer.transform.scaleY * zoom).coerceIn(0.2f, 3f),
                        rotationDeg = ((layer.transform.rotationDeg + rot + 180f) % 360f) - 180f
                    )
                )
            }
        }
    }

    val launchVisualImport = {
        visualPickerLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
    }
    val launchAudioImport = {
        audioPickerLauncher.launch(arrayOf("audio/*"))
    }
    val cycleSpeed = {
        val speeds = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
        val idx = speeds.indexOfFirst { kotlin.math.abs(it - playbackSpeed) < 0.05f }
        val next = speeds[(idx + 1) % speeds.size]
        viewModel.setPlaybackSpeed(next)
    }
    val cyclePerformanceMode = {
        val modes = PerformanceMode.entries
        val next = modes[(modes.indexOf(project.canvasConfig.performanceMode) + 1) % modes.size]
        viewModel.updateCanvasConfig(performanceMode = next)
    }
    val cycleSubdivision = {
        val subs = listOf(1, 2, 4)
        val next = subs[(subs.indexOf(project.bpmConfig.beatSubdivision) + 1) % subs.size]
        viewModel.updateBpmConfig { it.copy(beatSubdivision = next) }
    }

    if (isFullscreen) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(ObsidianBg)
                .windowInsetsPadding(WindowInsets.statusBars)
                .navigationBarsPadding()
        ) {
            PreviewCanvasSection(
                project = project,
                analysisFrame = analysisFrame,
                positionMs = positionMs,
                isPlaying = isPlaying,
                loopEnabled = loopEnabled,
                playbackSpeed = playbackSpeed,
                selectedLayerId = selectedLayerId,
                showGuides = showGuides,
                isFullscreen = true,
                onTogglePlayPause = viewModel::togglePlayPause,
                onStop = viewModel::stopPlayback,
                onToggleLoop = viewModel::toggleLoop,
                onCycleSpeed = cycleSpeed,
                onToggleGuides = viewModel::toggleOverlayGuides,
                onCyclePerformanceMode = cyclePerformanceMode,
                onToggleFullscreen = { isFullscreen = false },
                onSelectLayer = viewModel::selectLayer,
                onTransformSelectedLayer = handleTransformSelection,
                beatTimestampsMs = beatMarkersMs,
                onFpsMeasured = { measuredFps = it },
                modifier = Modifier.fillMaxSize()
            )
        }
        return
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBg)
            .windowInsetsPadding(WindowInsets.statusBars)
    ) {
        // Top Studio Toolbar
        Surface(
            color = StudioSurface,
            border = BorderStroke(1.dp, StudioOutline),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = viewModel::navigateToHub,
                    modifier = Modifier.testTag("workspace_back_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Kembali ke Hub Studio", tint = TextPrimary)
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clickable {
                            renameText = project.name
                            showRenameDialog = true
                        }
                        .padding(horizontal = 4.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = project.name,
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Icon(Icons.Default.Edit, contentDescription = "Ubah Nama Proyek", tint = TextMuted, modifier = Modifier.size(13.dp))
                    }
                    Text(
                        text = "$saveIndicator · ${project.presetName}",
                        style = MonoReadoutStyle,
                        color = if (saveIndicator == "Tersimpan") EmeraldSuccess else NeonCyan,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                IconButton(
                    onClick = { showTemplatePicker = true },
                    modifier = Modifier.testTag("workspace_template_button")
                ) {
                    Icon(
                        Icons.Default.Style,
                        contentDescription = "Template Visual",
                        tint = if (project.templateConfig.templateId != VisualTemplateId.NONE) NeonCyan else TextSecondary
                    )
                }
                IconButton(
                    onClick = { showAutoCaptionSheet = true },
                    modifier = Modifier.testTag("workspace_autocaption_button")
                ) {
                    Icon(
                        Icons.Default.ClosedCaption,
                        contentDescription = "Auto Caption",
                        tint = if (project.activeCaptionTrackId != null) ElectricViolet else TextSecondary
                    )
                }
                IconButton(
                    onClick = viewModel::toggleDevHud,
                    modifier = Modifier.testTag("workspace_devhud_button")
                ) {
                    Icon(
                        Icons.Default.DeveloperMode,
                        contentDescription = "Dev HUD",
                        tint = if (project.templateConfig.showDevHud) NeonCyan else TextMuted
                    )
                }
                IconButton(
                    onClick = viewModel::undo,
                    enabled = canUndo,
                    modifier = Modifier.testTag("workspace_undo_button")
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.Undo,
                        contentDescription = "Urungkan",
                        tint = if (canUndo) TextPrimary else TextMuted
                    )
                }
                IconButton(
                    onClick = viewModel::redo,
                    enabled = canRedo,
                    modifier = Modifier.testTag("workspace_redo_button")
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.Redo,
                        contentDescription = "Ulangi",
                        tint = if (canRedo) TextPrimary else TextMuted
                    )
                }
                IconButton(
                    onClick = onExportPackageClick,
                    modifier = Modifier.testTag("workspace_export_package_button")
                ) {
                    Icon(Icons.Default.Archive, contentDescription = "Ekspor Paket .pulsecanvas", tint = ElectricViolet)
                }
            }
        }

        // Responsive Split-Screen (Tablet >= 840dp) vs Compact Tabs + Drawer (Phone)
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            val isWideWorkstation = maxWidth >= 840.dp

            @Composable
            fun renderToolPanel(tab: StudioToolTab, mod: Modifier = Modifier) {
                when (tab) {
                    StudioToolTab.ASSETS -> AssetsPanel(
                        project = project,
                        isImporting = isImporting,
                        selectedLayerId = selectedLayerId,
                        onImportAudioClick = launchAudioImport,
                        onImportVisualMediaClick = launchVisualImport,
                        onSetPrimaryAudio = viewModel::setPrimaryAudioAsset,
                        onAssignAssetToLayer = viewModel::assignAssetToLayer,
                        onRenameAsset = viewModel::renameAsset,
                        onRemoveAsset = viewModel::removeAsset,
                        modifier = mod
                    )
                    StudioToolTab.LAYERS -> LayersPanel(
                        project = project,
                        selectedLayerId = selectedLayerId,
                        onSelectLayer = { viewModel.selectLayer(it) },
                        onAddLayer = viewModel::addLayer,
                        onDuplicateLayer = viewModel::duplicateLayer,
                        onRemoveLayer = viewModel::removeLayer,
                        onMoveLayer = viewModel::moveLayerOrder,
                        onToggleVisible = { lid -> viewModel.updateLayer(lid) { it.copy(visible = !it.visible) } },
                        onToggleLocked = { lid -> viewModel.updateLayer(lid) { it.copy(locked = !it.locked) } },
                        onUpdateCamera = viewModel::updateCamera25D,
                        modifier = mod
                    )
                    StudioToolTab.INSPECTOR -> InspectorPanel(
                        project = project,
                        selectedLayerId = selectedLayerId,
                        onUpdateLayer = { lid, fn -> viewModel.updateLayer(lid, recordUndo = true, transform = fn) },
                        onUpdateLayerLive = { lid, fn -> viewModel.updateLayer(lid, recordUndo = false, transform = fn) },
                        onAddKeyframe = viewModel::addKeyframeAtCurrentTime,
                        onRemoveKeyframe = viewModel::removeKeyframe,
                        onAddMapping = viewModel::addAudioMapping,
                        onAddCustomMapping = viewModel::addCustomAudioMapping,
                        onUpdateMapping = viewModel::updateAudioMapping,
                        onRemoveMapping = viewModel::removeAudioMapping,
                        onUpdateTemplateConfig = { fn -> viewModel.updateTemplateConfig(recordUndo = true, transform = fn) },
                        onOpenTemplatePicker = { showTemplatePicker = true },
                        modifier = mod
                    )
                    StudioToolTab.AUDIO -> AudioLabPanel(
                        project = project,
                        analysisFrame = analysisFrame,
                        onSetManualBpm = viewModel::setManualBpm,
                        onTapTempo = viewModel::tapTempo,
                        onHalfTime = viewModel::applyHalfTime,
                        onDoubleTime = viewModel::applyDoubleTime,
                        onUpdateAnalysisSettings = viewModel::updateAnalysisSettings,
                        onUpdateAudioProcessing = viewModel::updateAudioProcessing,
                        modifier = mod
                    )
                    StudioToolTab.EXPORT -> ExportCenterPanel(
                        project = project,
                        capabilities = capabilities,
                        exportJobState = exportJobState,
                        onUpdateExportConfig = viewModel::updateExportConfig,
                        onStartExport = viewModel::startForegroundExport,
                        onCancelExport = viewModel::cancelForegroundExport,
                        onSaveExportedFile = { file, _ ->
                            pendingSaveFile = file
                            saveExportLauncher.launch(file.name)
                        },
                        onShareExportedFile = { file, mime ->
                            runCatching {
                                val shareIntent = viewModel.createShareIntent(file, mime)
                                context.startActivity(Intent.createChooser(shareIntent, "Bagikan ${file.name}"))
                            }.onFailure { err ->
                                viewModel.reportStatusMessage("Tidak dapat membagikan file: ${err.localizedMessage ?: "tidak ada aplikasi yang mendukung"}")
                            }
                        },
                        modifier = mod
                    )
                }
            }

            if (isWideWorkstation) {
                // 3-Pane Split-Screen Landscape Workstation for Tablets / Foldables
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .navigationBarsPadding()
                ) {
                    // Left Pane: Assets / Layers
                    Column(
                        modifier = Modifier
                            .width(276.dp)
                            .fillMaxHeight()
                            .background(StudioSurface)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(8.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            StudioChip(
                                label = "Aset",
                                selected = leftPaneTab == StudioToolTab.ASSETS,
                                onClick = { leftPaneTab = StudioToolTab.ASSETS },
                                modifier = Modifier.weight(1f)
                            )
                            StudioChip(
                                label = "Layer",
                                selected = leftPaneTab == StudioToolTab.LAYERS,
                                onClick = { leftPaneTab = StudioToolTab.LAYERS },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        renderToolPanel(leftPaneTab, Modifier.weight(1f))
                    }

                    // Center Pane: Preview Stage + Docked Timeline
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    ) {
                        PreviewCanvasSection(
                            project = project,
                            analysisFrame = analysisFrame,
                            positionMs = positionMs,
                            isPlaying = isPlaying,
                            loopEnabled = loopEnabled,
                            playbackSpeed = playbackSpeed,
                            selectedLayerId = selectedLayerId,
                            showGuides = showGuides,
                            isFullscreen = false,
                            onTogglePlayPause = viewModel::togglePlayPause,
                            onStop = viewModel::stopPlayback,
                            onToggleLoop = viewModel::toggleLoop,
                            onCycleSpeed = cycleSpeed,
                            onToggleGuides = viewModel::toggleOverlayGuides,
                            onCyclePerformanceMode = cyclePerformanceMode,
                            onToggleFullscreen = { isFullscreen = true },
                            onSelectLayer = viewModel::selectLayer,
                            onEditSelectedLayer = { rightPaneTab = StudioToolTab.INSPECTOR },
                            onTransformSelectedLayer = handleTransformSelection,
                            beatTimestampsMs = beatMarkersMs,
                            onFpsMeasured = { measuredFps = it },
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                        )

                        TimelineSection(
                            project = project,
                            positionMs = positionMs,
                            beatMarkersMs = beatMarkersMs,
                            selectedLayerId = selectedLayerId,
                            onSeekMs = viewModel::seekToMs,
                            onSelectLayer = { viewModel.selectLayer(it) },
                            onToggleBeatSnap = { snap -> viewModel.updateBpmConfig { it.copy(snapToBeat = snap) } },
                            onCycleSubdivision = cycleSubdivision,
                            onAddKeyframe = { lid, prop -> viewModel.addKeyframeAtCurrentTime(lid, prop) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(176.dp)
                        )
                    }

                    // Right Pane: Inspector / Audio Lab / Export Center
                    Column(
                        modifier = Modifier
                            .width(340.dp)
                            .fillMaxHeight()
                            .background(StudioSurface)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(8.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(StudioToolTab.INSPECTOR, StudioToolTab.AUDIO, StudioToolTab.EXPORT).forEach { tab ->
                                StudioChip(
                                    label = tab.label,
                                    selected = rightPaneTab == tab,
                                    onClick = { rightPaneTab = tab },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                        renderToolPanel(rightPaneTab, Modifier.weight(1f))
                    }
                }
            } else {
                // Phone Compact Tabs + Expandable Timeline Drawer
                Column(modifier = Modifier.fillMaxSize()) {
                    PreviewCanvasSection(
                        project = project,
                        analysisFrame = analysisFrame,
                        positionMs = positionMs,
                        isPlaying = isPlaying,
                        loopEnabled = loopEnabled,
                        playbackSpeed = playbackSpeed,
                        selectedLayerId = selectedLayerId,
                        showGuides = showGuides,
                        isFullscreen = false,
                        onTogglePlayPause = viewModel::togglePlayPause,
                        onStop = viewModel::stopPlayback,
                        onToggleLoop = viewModel::toggleLoop,
                        onCycleSpeed = cycleSpeed,
                        onToggleGuides = viewModel::toggleOverlayGuides,
                        onCyclePerformanceMode = cyclePerformanceMode,
                        onToggleFullscreen = { isFullscreen = true },
                        onSelectLayer = viewModel::selectLayer,
                            onEditSelectedLayer = { viewModel.selectToolTab(StudioToolTab.INSPECTOR) },
                            onTransformSelectedLayer = handleTransformSelection,
                            beatTimestampsMs = beatMarkersMs,
                            onFpsMeasured = { measuredFps = it },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(if (timelineExpanded) 196.dp else 238.dp)
                    )

                    // Expandable Timeline Drawer Handle
                    Surface(
                        color = StudioSurfaceContainer,
                        border = BorderStroke(1.dp, StudioOutline),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(40.dp)
                            .clickable(onClick = viewModel::toggleTimelineExpanded)
                            .testTag("timeline_drawer_toggle")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(
                                    imageVector = if (timelineExpanded) Icons.Default.ExpandMore else Icons.Default.ExpandLess,
                                    contentDescription = "Buka/Tutup Laci Linimasa",
                                    tint = NeonCyan,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text("LINIMASA & GELOMBANG", style = MaterialTheme.typography.labelMedium, color = TextPrimary)
                            }
                            Text(
                                text = "${project.layers.size} layer · ${String.format(Locale.US, "%.0f", project.bpmConfig.activeBpm)} BPM",
                                style = MonoReadoutStyle,
                                color = TextSecondary
                            )
                        }
                    }

                    AnimatedVisibility(visible = timelineExpanded) {
                        TimelineSection(
                            project = project,
                            positionMs = positionMs,
                            beatMarkersMs = beatMarkersMs,
                            selectedLayerId = selectedLayerId,
                            onSeekMs = viewModel::seekToMs,
                            onSelectLayer = { viewModel.selectLayer(it) },
                            onToggleBeatSnap = { snap -> viewModel.updateBpmConfig { it.copy(snapToBeat = snap) } },
                            onCycleSubdivision = cycleSubdivision,
                            onAddKeyframe = { lid, prop -> viewModel.addKeyframeAtCurrentTime(lid, prop) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(174.dp)
                        )
                    }

                    // Active Studio Tool Panel
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    ) {
                        renderToolPanel(activeTab, Modifier.fillMaxSize())
                    }

                    // Compact Bottom Tabs (Zero Horizontal Overflow)
                    Surface(
                        color = StudioSurfaceContainer,
                        border = BorderStroke(1.dp, StudioOutline),
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            StudioToolTab.entries.forEach { tab ->
                                val selected = activeTab == tab
                                val icon = tabIcon(tab)
                                Surface(
                                    color = if (selected) StudioSurfaceHigh else StudioSurfaceContainer,
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .minimumInteractiveComponentSize()
                                        .clickable { viewModel.selectToolTab(tab) }
                                        .testTag("studio_tab_${tab.name}")
                                ) {
                                    Column(
                                        modifier = Modifier.padding(vertical = 6.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Icon(
                                            imageVector = icon,
                                            contentDescription = tab.label,
                                            tint = if (selected) NeonCyan else TextSecondary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = tab.label,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (selected) NeonCyan else TextSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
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

    if (showTemplatePicker) {
        TemplatePickerSheet(
            project = project,
            analysisFrame = analysisFrame,
            beatMarkersMs = beatMarkersMs,
            positionMs = positionMs,
            isPlaying = isPlaying,
            measuredFps = measuredFps,
            onTogglePlayPause = viewModel::togglePlayPause,
            onApplyTemplate = viewModel::applyTemplateSelection,
            onUpdateTemplateConfig = { fn -> viewModel.updateTemplateConfig(recordUndo = true, transform = fn) },
            onDismiss = { showTemplatePicker = false }
        )
    }

    if (showAutoCaptionSheet) {
        AutoCaptionSheet(
            project = project,
            genState = captionGenState,
            positionMs = positionMs,
            onSeekMs = viewModel::seekToMs,
            onGenerateCaptions = viewModel::generateAutoCaptions,
            onCancelGeneration = viewModel::cancelCaptionGeneration,
            onSelectTrack = viewModel::selectCaptionTrack,
            onDeleteTrack = viewModel::deleteCaptionTrack,
            onApplyStylePreset = viewModel::applyCaptionStylePreset,
            onUpdateStyle = { fn -> viewModel.updateCaptionStyle(recordUndo = true, transform = fn) },
            onSetOffsetMs = viewModel::setCaptionOffsetMs,
            onUpdateSegmentText = viewModel::updateCaptionSegmentText,
            onNudgeSegment = viewModel::nudgeCaptionSegment,
            onSplitSegment = viewModel::splitCaptionSegment,
            onMergeSegmentWithNext = viewModel::mergeCaptionSegmentWithNext,
            onDeleteSegment = viewModel::deleteCaptionSegment,
            onRealignSelection = viewModel::realignCaptionSelection,
            onRecordTapSync = viewModel::recordTapSyncSegment,
            onImportSubtitlesClick = {
                importSubtitleLauncher.launch(arrayOf("text/*", "application/x-subrip", "*/*"))
            },
            onExportSubtitlesClick = { fmt ->
                pendingSubtitleExportFormat = fmt
                val base = project.name.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { "caption" }
                exportSubtitleLauncher.launch("${base}.${fmt.extension}")
            },
            onDismiss = { showAutoCaptionSheet = false },
            localAiModels = localAiModels,
            localModelInstallState = localModelInstallState,
            onDownloadLocalModel = viewModel::downloadLocalAiModel,
            onImportLocalModelZipClick = {
                importLocalModelLauncher.launch(arrayOf("application/zip", "application/octet-stream", "*/*"))
            },
            onDeleteLocalModel = viewModel::deleteLocalAiModel,
            onCancelLocalModelInstall = viewModel::cancelLocalModelInstall
        )
    }

    if (showRenameDialog) {
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            containerColor = StudioSurfaceContainer,
            title = { Text("Ubah Nama Komposisi", color = TextPrimary) },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    singleLine = true,
                    label = { Text("Nama Proyek") }
                )
            },
            confirmButton = {
                Button(onClick = {
                    val clean = renameText.trim()
                    if (clean.isNotEmpty()) viewModel.updateProjectName(clean)
                    showRenameDialog = false
                }) { Text("Simpan") }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) { Text("Batal") }
            }
        )
    }
}

private fun tabIcon(tab: StudioToolTab): ImageVector = when (tab) {
    StudioToolTab.ASSETS -> Icons.Default.PermMedia
    StudioToolTab.LAYERS -> Icons.Default.Layers
    StudioToolTab.INSPECTOR -> Icons.Default.Tune
    StudioToolTab.AUDIO -> Icons.Default.GraphicEq
    StudioToolTab.EXPORT -> Icons.Default.MovieCreation
}
