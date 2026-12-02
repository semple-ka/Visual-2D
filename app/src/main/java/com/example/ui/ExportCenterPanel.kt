package com.example.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.widget.MediaController
import android.widget.VideoView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.MovieCreation
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.export.DeviceExportCapabilities
import com.example.export.ExportJobUiState
import com.example.export.ExportRunStatus
import com.example.model.AspectRatioPreset
import com.example.model.AudioExportFormat
import com.example.model.ExportConfig
import com.example.model.ExportTarget
import com.example.model.ProjectDocument
import com.example.model.ResolutionPreset
import com.example.model.VideoCodecOption
import com.example.model.VideoContainer
import com.example.model.VideoQualityPreset
import com.example.ui.theme.AmberMeter
import com.example.ui.theme.ClipCoral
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import java.io.File
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExportCenterPanel(
    project: ProjectDocument,
    capabilities: DeviceExportCapabilities,
    exportJobState: ExportJobUiState,
    onUpdateExportConfig: ((ExportConfig) -> ExportConfig) -> Unit,
    onStartExport: (Context) -> Unit,
    onCancelExport: () -> Unit,
    onSaveExportedFile: (File, String) -> Unit,
    onShareExportedFile: (File, String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val lifecycleOwner = LocalLifecycleOwner.current
    val cfg = project.exportConfig
    val primaryAudio = remember(project.assets, project.primaryAudioAssetId) {
        project.assets.firstOrNull { it.id == project.primaryAudioAssetId }
    }
    var previewFile by remember { mutableStateOf<Pair<File, Boolean>?>(null) }
    var pendingStartAfterPermission by remember { mutableStateOf(false) }
    var showLowMemoryWarningDialog by remember { mutableStateOf(false) }

    val launchContext: Context = activity ?: context

    LaunchedEffect(pendingStartAfterPermission, lifecycleOwner) {
        if (pendingStartAfterPermission) {
            lifecycleOwner.lifecycle.currentStateFlow.first { it.isAtLeast(Lifecycle.State.RESUMED) }
            if (pendingStartAfterPermission) {
                pendingStartAfterPermission = false
                onStartExport(launchContext)
            }
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        // Wait until Activity returns to RESUMED before starting ForegroundService
        pendingStartAfterPermission = true
    }

    fun startWithPermissionCheck() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                launchContext,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                return
            }
        }
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            onStartExport(launchContext)
        } else {
            pendingStartAfterPermission = true
        }
    }

    val estimatedSizeBytes = remember(cfg, project.durationMs) {
        cfg.estimatedFileSizeBytes(project.durationMs)
    }
    val (resolvedW, resolvedH) = remember(cfg) { cfg.resolvedVideoDimensions() }

    fun triggerExportWithSafetyChecks() {
        val highMemRisk = cfg.target != ExportTarget.AUDIO_ONLY &&
            capabilities.isLowMemoryDevice &&
            (resolvedW.toLong() * resolvedH.toLong() > 1280L * 720L)
        if (highMemRisk) {
            showLowMemoryWarningDialog = true
            return
        }
        startWithPermissionCheck()
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(StudioSurface),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Export Target Selector
        item {
            Surface(
                color = StudioSurfaceContainer,
                border = BorderStroke(1.dp, StudioOutline),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    StudioSectionHeader(
                        title = "Pusat Ekspor",
                        subtitle = "Render layanan latar depan · keluaran lokal terverifikasi"
                    )
                    Text("Mode Keluaran", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        ExportTarget.entries.forEach { tgt ->
                            StudioChip(
                                label = tgt.label,
                                selected = cfg.target == tgt,
                                onClick = { onUpdateExportConfig { it.copy(target = tgt) } },
                                modifier = Modifier.testTag("export_target_${tgt.name}")
                            )
                        }
                    }

                    OutlinedTextField(
                        value = cfg.outputFilename,
                        onValueChange = { txt -> onUpdateExportConfig { it.copy(outputFilename = txt) } },
                        label = { Text("Nama Berkas Keluaran") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("export_filename_input")
                    )
                }
            }
        }

        // Advanced Video Quality Settings
        if (cfg.target != ExportTarget.AUDIO_ONLY) {
            item {
                Surface(
                    color = StudioSurfaceContainer,
                    border = BorderStroke(1.dp, StudioOutline),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        val ssTag = if (cfg.supersampleFactor() > 1) " · 2× SSAA" else ""
                        StudioSectionHeader(
                            title = "Kualitas Video & Resolusi",
                            subtitle = "${resolvedW}×${resolvedH} @ ${cfg.fps} FPS · ${String.format(Locale.US, "%.1f", cfg.targetVideoBitrateBps() / 1_000_000f)} Mbps · BT.709$ssTag"
                        )

                        Text("Resolusi", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            ResolutionPreset.entries.forEach { res ->
                                val is4K = res == ResolutionPreset.P2160_4K
                                val exceedsSafeCap = capabilities.isLowMemoryDevice &&
                                    res != ResolutionPreset.CUSTOM &&
                                    res.shortSidePx > minOf(capabilities.safeMaxWidth, capabilities.safeMaxHeight)
                                StudioChip(
                                    label = if (exceedsSafeCap) "${res.label} (OOM Cap)" else res.label,
                                    selected = cfg.resolutionPreset == res,
                                    accentColor = when {
                                        exceedsSafeCap -> ClipCoral
                                        is4K -> ElectricViolet
                                        else -> NeonCyan
                                    },
                                    onClick = { onUpdateExportConfig { it.copy(resolutionPreset = res) } },
                                    modifier = Modifier.testTag("export_res_${res.name}")
                                )
                            }
                        }

                        if (cfg.resolutionPreset == ResolutionPreset.CUSTOM || cfg.aspectRatio == AspectRatioPreset.CUSTOM) {
                            var widthText by remember(cfg.customWidth) { mutableStateOf(cfg.customWidth.toString()) }
                            var heightText by remember(cfg.customHeight) { mutableStateOf(cfg.customHeight.toString()) }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = widthText,
                                    onValueChange = { raw ->
                                        widthText = raw
                                        raw.toIntOrNull()?.let { v ->
                                            onUpdateExportConfig { it.copy(customWidth = v.coerceIn(256, 3840)) }
                                        }
                                    },
                                    label = { Text("Lebar (px)") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedTextField(
                                    value = heightText,
                                    onValueChange = { raw ->
                                        heightText = raw
                                        raw.toIntOrNull()?.let { v ->
                                            onUpdateExportConfig { it.copy(customHeight = v.coerceIn(256, 3840)) }
                                        }
                                    },
                                    label = { Text("Tinggi (px)") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        Text("Rasio Aspek", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            AspectRatioPreset.entries.forEach { ar ->
                                StudioChip(
                                    label = ar.label,
                                    selected = cfg.aspectRatio == ar,
                                    onClick = { onUpdateExportConfig { it.copy(aspectRatio = ar) } }
                                )
                            }
                        }

                        Text("Laju Bingkai (FPS)", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(24, 25, 30, 50, 60).forEach { fps ->
                                StudioChip(
                                    label = "$fps FPS",
                                    selected = cfg.fps == fps,
                                    onClick = { onUpdateExportConfig { it.copy(fps = fps) } },
                                    modifier = Modifier.testTag("export_fps_$fps")
                                )
                            }
                        }

                        Text("Preset Kualitas / Bitrate", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(
                                VideoQualityPreset.DRAFT,
                                VideoQualityPreset.STANDARD,
                                VideoQualityPreset.HIGH,
                                VideoQualityPreset.ULTRA,
                                VideoQualityPreset.CUSTOM
                            ).forEach { qp ->
                                StudioChip(
                                    label = qp.label,
                                    selected = cfg.qualityPreset == qp,
                                    accentColor = ElectricViolet,
                                    onClick = { onUpdateExportConfig { it.copy(qualityPreset = qp) } },
                                    modifier = Modifier.testTag("export_quality_${qp.name}")
                                )
                            }
                        }

                        if (cfg.qualityPreset == VideoQualityPreset.CUSTOM) {
                            StudioSliderRow(
                                label = "Bitrate Video Kustom",
                                valueText = "${String.format(Locale.US, "%.1f", cfg.customVideoBitrateMbps)} Mbps",
                                value = cfg.customVideoBitrateMbps,
                                valueRange = 1f..60f,
                                onValueChange = { mbps ->
                                    onUpdateExportConfig { it.copy(customVideoBitrateMbps = mbps) }
                                },
                                accentColor = ElectricViolet
                            )
                        }

                        Text("Kontainer & Codec Video", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            VideoContainer.entries.forEach { cont ->
                                StudioChip(
                                    label = cont.label,
                                    selected = cfg.container == cont,
                                    onClick = {
                                        onUpdateExportConfig {
                                            val pairedCodec = if (cont == VideoContainer.WEBM) VideoCodecOption.VP9
                                            else if (it.videoCodec == VideoCodecOption.VP9) VideoCodecOption.H264 else it.videoCodec
                                            it.copy(container = cont, videoCodec = pairedCodec)
                                        }
                                    }
                                )
                            }
                            VideoCodecOption.entries.forEach { codec ->
                                val st = capabilities.videoCodecSupport[codec]
                                val hwBadge = when {
                                    st == null || !st.supported -> "N/A"
                                    st.hardwareAccelerated -> "HW"
                                    else -> "SW"
                                }
                                StudioChip(
                                    label = "${codec.label} ($hwBadge)",
                                    selected = cfg.videoCodec == codec,
                                    accentColor = if (st?.supported == true) NeonCyan else ClipCoral,
                                    onClick = {
                                        onUpdateExportConfig {
                                            val pairedCont = if (codec == VideoCodecOption.VP9) VideoContainer.WEBM else VideoContainer.MP4
                                            it.copy(videoCodec = codec, container = pairedCont)
                                        }
                                    }
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Prioritaskan Encoder Software", style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                                Text("Aktifkan jika encoder perangkat keras bergaris/lunak", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                            }
                            Switch(
                                checked = cfg.preferSoftwareEncoder,
                                onCheckedChange = { sw -> onUpdateExportConfig { it.copy(preferSoftwareEncoder = sw) } }
                            )
                        }

                        if (cfg.target == ExportTarget.VIDEO_WITH_AUDIO) {
                            StudioSliderRow(
                                label = "Bitrate Audio (AAC)",
                                valueText = "${cfg.aacBitrateKbps} kbps",
                                value = cfg.aacBitrateKbps.toFloat(),
                                valueRange = 128f..320f,
                                onValueChange = { kbps ->
                                    onUpdateExportConfig { it.copy(aacBitrateKbps = ((kbps.toInt() + 16) / 32) * 32) }
                                }
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Sertakan Pemrosesan DSP Audio Lab", style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                                Switch(
                                    checked = cfg.includeProcessedAudio,
                                    onCheckedChange = { en -> onUpdateExportConfig { it.copy(includeProcessedAudio = en) } }
                                )
                            }
                        }
                    }
                }
            }
        }

        // Audio-Only Export Settings (Guaranteed MP3 320kbps + WAV PCM)
        if (cfg.target == ExportTarget.AUDIO_ONLY) {
            item {
                Surface(
                    color = StudioSurfaceContainer,
                    border = BorderStroke(1.dp, StudioOutline),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        StudioSectionHeader(
                            title = "Format Master Audio",
                            subtitle = "MP3 LAME murni (64-320 kbps) & WAV RIFF tak terkompresi"
                        )

                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            AudioExportFormat.entries.forEach { fmt ->
                                val status = capabilities.audioFormatSupport[fmt]
                                val isSupported = status?.supported == true
                                val badge = when (fmt) {
                                    AudioExportFormat.MP3 -> "LAME"
                                    AudioExportFormat.WAV -> "PCM"
                                    else -> if (isSupported) "OK" else "N/A"
                                }
                                StudioChip(
                                    label = "${fmt.label} [$badge]",
                                    selected = cfg.audioFormat == fmt,
                                    enabled = isSupported,
                                    onClick = { onUpdateExportConfig { it.copy(audioFormat = fmt) } },
                                    modifier = Modifier.testTag("export_audio_fmt_${fmt.name}")
                                )
                            }
                        }

                        if (cfg.audioFormat == AudioExportFormat.MP3) {
                            Text("Bitrate MP3 (CBR / VBR)", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(64, 96, 128, 160, 192, 224, 256, 320).forEach { kbps ->
                                    StudioChip(
                                        label = "$kbps kbps",
                                        selected = cfg.mp3BitrateKbps == kbps,
                                        accentColor = ElectricViolet,
                                        onClick = { onUpdateExportConfig { it.copy(mp3BitrateKbps = kbps) } },
                                        modifier = Modifier.testTag("export_mp3_kbps_$kbps")
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Bitrate Variabel (VBR)", style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                                Switch(
                                    checked = cfg.mp3VbrMode,
                                    onCheckedChange = { vbr -> onUpdateExportConfig { it.copy(mp3VbrMode = vbr) } }
                                )
                            }
                        } else if (cfg.audioFormat == AudioExportFormat.WAV) {
                            Text("Kedalaman Bit PCM", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(16 to "16-bit", 24 to "24-bit", 32 to "32-bit Float").forEach { (depth, lbl) ->
                                    StudioChip(lbl, cfg.wavBitDepth == depth) {
                                        onUpdateExportConfig { it.copy(wavBitDepth = depth) }
                                    }
                                }
                            }
                            Text("Frekuensi Sampel", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(22050, 44100, 48000, 88200, 96000).forEach { sr ->
                                    StudioChip("${sr / 1000.0} kHz", cfg.wavSampleRate == sr, accentColor = ElectricViolet) {
                                        onUpdateExportConfig { it.copy(wavSampleRate = sr) }
                                    }
                                }
                            }
                            Text("Saluran", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                StudioChip("Stereo (2ch)", cfg.wavChannels == 2) {
                                    onUpdateExportConfig { it.copy(wavChannels = 2) }
                                }
                                StudioChip("Mono (1ch)", cfg.wavChannels == 1) {
                                    onUpdateExportConfig { it.copy(wavChannels = 1) }
                                }
                            }
                        } else {
                            StudioSliderRow(
                                label = "Bitrate Terenkode",
                                valueText = "${cfg.aacBitrateKbps} kbps",
                                value = cfg.aacBitrateKbps.toFloat(),
                                valueRange = 96f..320f,
                                onValueChange = { kbps ->
                                    onUpdateExportConfig { it.copy(aacBitrateKbps = ((kbps.toInt() + 16) / 32) * 32) }
                                }
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Terapkan DSP Audio Lab (EQ, Gain, Normalisasi)", style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                            Switch(
                                checked = cfg.includeProcessedAudio,
                                onCheckedChange = { en -> onUpdateExportConfig { it.copy(includeProcessedAudio = en) } }
                            )
                        }

                        StudioSliderRow(
                            label = "Fade Out Akhir",
                            valueText = "${cfg.endingFadeMs} ms",
                            value = cfg.endingFadeMs.toFloat(),
                            valueRange = 0f..5000f,
                            onValueChange = { ms -> onUpdateExportConfig { it.copy(endingFadeMs = ms.toLong()) } }
                        )

                        // Explicit Lossy-to-Lossless / Higher-Bitrate Transparency Warning
                        if (primaryAudio != null && primaryAudio.isLossySource && (
                                !cfg.audioFormat.isLossy ||
                                    (cfg.audioFormat == AudioExportFormat.MP3 && (primaryAudio.bitrateKbps ?: 0) in 1 until cfg.mp3BitrateKbps)
                                )
                        ) {
                            Surface(
                                color = AmberMeter.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, AmberMeter),
                                shape = RoundedCornerShape(6.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("lossy_upscale_warning")
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Icon(Icons.Default.WarningAmber, contentDescription = null, tint = AmberMeter, modifier = Modifier.size(18.dp))
                                    Text(
                                        text = "Sumber audio (${primaryAudio.audioCodec ?: "lossy"}${primaryAudio.bitrateKbps?.let { " @ ${it} kbps" } ?: ""}) terkompresi (lossy). Ekspor ke ${cfg.audioFormat.label} menjaga dinamika hasil DSP namun tidak memulihkan detail frekuensi yang sudah hilang.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = AmberMeter
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Device Capability Check & Dynamic File Size + Time Estimate
        item {
            val estRenderSec = remember(cfg, project.durationMs) {
                cfg.estimatedRenderTimeSec(project.durationMs)
            }
            Surface(
                color = StudioSurfaceContainer,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (!capabilities.selectedConfigSupported) ClipCoral else if (capabilities.resolutionWarnings.isNotEmpty()) AmberMeter else StudioOutline
                ),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("export_capability_card")
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    StudioSectionHeader(
                        title = "Cek Perangkat & Estimasi Berkas",
                        subtitle = "Maks perangkat ${capabilities.maxSupportedWidth}×${capabilities.maxSupportedHeight} · Heap dasar ${capabilities.deviceMemoryMb} MB (Maks ${capabilities.effectiveHeapMb} MB)"
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(ObsidianBg, RoundedCornerShape(6.dp))
                            .padding(10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("Estimasi Ukuran", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                            Text(
                                text = formatBytes(estimatedSizeBytes),
                                style = MaterialTheme.typography.titleMedium,
                                color = NeonCyan,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.testTag("estimated_file_size")
                            )
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("Perkiraan Render", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                            Text("~${estRenderSec} dtk", style = MonoReadoutStyle, color = ElectricViolet)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("Durasi", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                            Text(formatTimecodeMs(project.durationMs), style = MonoReadoutStyle, color = TextPrimary)
                        }
                    }

                    capabilities.resolutionWarnings.forEach { warn ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
                            Icon(Icons.Default.WarningAmber, contentDescription = null, tint = AmberMeter, modifier = Modifier.size(16.dp))
                            Text(warn, style = MaterialTheme.typography.bodySmall, color = AmberMeter)
                        }
                    }

                    capabilities.blockingReason?.let { block ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
                            Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = ClipCoral, modifier = Modifier.size(16.dp))
                            Text(block, style = MaterialTheme.typography.bodySmall, color = ClipCoral)
                        }
                    }

                    if (cfg.target != ExportTarget.AUDIO_ONLY && capabilities.isLowMemoryDevice &&
                        (resolvedW > 1280 || !capabilities.selectedConfigSupported)
                    ) {
                        OutlinedButton(
                            onClick = {
                                onUpdateExportConfig {
                                    it.copy(
                                        resolutionPreset = capabilities.recommendedResolution,
                                        fps = minOf(it.fps, 30)
                                    )
                                }
                            },
                            border = BorderStroke(1.dp, AmberMeter),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("apply_safe_resolution_button")
                        ) {
                            Text(
                                text = "Terapkan Aman OOM ${capabilities.recommendedResolution.label} @ 30 FPS",
                                color = AmberMeter
                            )
                        }
                    }
                }
            }
        }

        // Foreground Export Trigger, Live Progress & Post-Export Verification
        item {
            Surface(
                color = StudioSurfaceContainer,
                border = BorderStroke(1.dp, StudioOutline),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    val isRunning = exportJobState.status == ExportRunStatus.RUNNING

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { triggerExportWithSafetyChecks() },
                            enabled = capabilities.selectedConfigSupported && !isRunning,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = NeonCyan,
                                contentColor = ObsidianBg,
                                disabledContainerColor = StudioSurfaceHigh,
                                disabledContentColor = TextMuted
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("start_export_button")
                        ) {
                            Icon(Icons.Default.MovieCreation, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (isRunning) "Merender di Latar Belakang..." else "Render & Ekspor",
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        if (isRunning) {
                            OutlinedButton(
                                onClick = onCancelExport,
                                border = BorderStroke(1.dp, ClipCoral),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("cancel_export_button")
                            ) {
                                Icon(Icons.Default.Cancel, contentDescription = "Batalkan Ekspor", tint = ClipCoral)
                                Spacer(Modifier.width(4.dp))
                                Text("Batal", color = ClipCoral)
                            }
                        }
                    }

                    if (exportJobState.status != ExportRunStatus.IDLE) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(ObsidianBg, RoundedCornerShape(6.dp))
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = exportJobState.stage,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = when (exportJobState.status) {
                                        ExportRunStatus.SUCCEEDED -> EmeraldSuccess
                                        ExportRunStatus.FAILED, ExportRunStatus.CANCELLED -> ClipCoral
                                        else -> NeonCyan
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "${(exportJobState.progress * 100).toInt()}% · ${formatTimecodeMs(exportJobState.elapsedMs)}",
                                    style = MonoReadoutStyle,
                                    color = TextPrimary
                                )
                            }
                            LinearProgressIndicator(
                                progress = { exportJobState.progress.coerceIn(0f, 1f) },
                                color = when (exportJobState.status) {
                                    ExportRunStatus.SUCCEEDED -> EmeraldSuccess
                                    ExportRunStatus.FAILED -> ClipCoral
                                    else -> NeonCyan
                                },
                                trackColor = StudioSurfaceHigh,
                                modifier = Modifier.fillMaxWidth()
                            )

                            exportJobState.errorMessage?.let { err ->
                                Text(err, style = MaterialTheme.typography.bodySmall, color = ClipCoral)
                            }

                            exportJobState.verification?.let { report ->
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = if (report.valid) Icons.Default.CheckCircle else Icons.Default.WarningAmber,
                                        contentDescription = null,
                                        tint = if (report.valid) EmeraldSuccess else AmberMeter,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = "${report.summary} (${formatBytes(report.fileSizeBytes)})",
                                        style = MonoReadoutStyle,
                                        color = if (report.valid) EmeraldSuccess else AmberMeter
                                    )
                                }
                            }

                            val outFile = exportJobState.outputFile
                            if (exportJobState.status == ExportRunStatus.SUCCEEDED && outFile != null && outFile.exists()) {
                                val mime = if (cfg.target == ExportTarget.AUDIO_ONLY) cfg.audioFormat.mimeType else cfg.container.mimeType
                                val isVideo = cfg.target != ExportTarget.AUDIO_ONLY
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = { previewFile = outFile to isVideo },
                                        border = BorderStroke(1.dp, ElectricViolet),
                                        modifier = Modifier.testTag("preview_exported_button")
                                    ) {
                                        Icon(Icons.Default.PlayArrow, contentDescription = null, tint = ElectricViolet, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Pratinjau", color = TextPrimary)
                                    }
                                    Button(
                                        onClick = { onSaveExportedFile(outFile, mime) },
                                        colors = ButtonDefaults.buttonColors(containerColor = NeonCyan, contentColor = ObsidianBg),
                                        modifier = Modifier.testTag("save_exported_button")
                                    ) {
                                        Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Simpan Sebagai")
                                    }
                                    OutlinedButton(
                                        onClick = { onShareExportedFile(outFile, mime) },
                                        border = BorderStroke(1.dp, StudioOutline),
                                        modifier = Modifier.testTag("share_exported_button")
                                    ) {
                                        Icon(Icons.Default.Share, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Bagikan", color = TextPrimary)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    previewFile?.let { (file, isVideo) ->
        ExportPlaybackPreviewDialog(
            file = file,
            isVideo = isVideo,
            onDismiss = { previewFile = null }
        )
    }

    if (showLowMemoryWarningDialog) {
        AlertDialog(
            onDismissRequest = { showLowMemoryWarningDialog = false },
            containerColor = StudioSurfaceContainer,
            title = {
                Text("Peringatan Ekspor Memori Rendah", color = AmberMeter)
            },
            text = {
                Text(
                    text = "Perangkat ini memiliki heap dasar ${capabilities.deviceMemoryMb} MB (maks ${capabilities.effectiveHeapMb} MB). Merender frame ${resolvedW}×${resolvedH} berisiko kehabisan memori pada durasi panjang. Turunkan ke 720p HD atau tetap lanjutkan?",
                    color = TextPrimary,
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showLowMemoryWarningDialog = false
                        startWithPermissionCheck()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = NeonCyan, contentColor = ObsidianBg)
                ) {
                    Text("Ekspor ${resolvedW}×${resolvedH}")
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(onClick = { showLowMemoryWarningDialog = false }) {
                        Text("Batal")
                    }
                    OutlinedButton(
                        onClick = {
                            showLowMemoryWarningDialog = false
                            onUpdateExportConfig {
                                it.copy(resolutionPreset = ResolutionPreset.P720, fps = minOf(it.fps, 30))
                            }
                            startWithPermissionCheck()
                        },
                        border = BorderStroke(1.dp, AmberMeter)
                    ) {
                        Text("Batasi ke 720p", color = AmberMeter)
                    }
                }
            }
        )
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
private fun ExportPlaybackPreviewDialog(
    file: File,
    isVideo: Boolean,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StudioSurfaceContainer,
        title = { Text("Pratinjau Hasil Ekspor", color = TextPrimary) },
        text = {
            if (isVideo) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(file.name, style = MonoReadoutStyle, color = TextSecondary)
                    AndroidView(
                        factory = { ctx ->
                            VideoView(ctx).apply {
                                val controller = MediaController(ctx)
                                controller.setAnchorView(this)
                                setMediaController(controller)
                                setVideoURI(Uri.fromFile(file))
                                setOnPreparedListener { mp ->
                                    mp.isLooping = false
                                    start()
                                }
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp)
                    )
                }
            } else {
                var isPlaying by remember { mutableStateOf(false) }
                var progress by remember { mutableFloatStateOf(0f) }
                var posLabel by remember { mutableStateOf("00:00.00") }
                val player = remember(file.absolutePath) {
                    MediaPlayer().apply {
                        setDataSource(file.absolutePath)
                        prepare()
                        setOnCompletionListener {
                            isPlaying = false
                            progress = 1f
                        }
                    }
                }
                DisposableEffect(player) {
                    onDispose {
                        runCatching {
                            if (player.isPlaying) player.stop()
                            player.release()
                        }
                    }
                }
                LaunchedEffect(isPlaying) {
                    while (isPlaying) {
                        val dur = player.duration.coerceAtLeast(1)
                        val cur = player.currentPosition.coerceAtLeast(0)
                        progress = (cur.toFloat() / dur).coerceIn(0f, 1f)
                        posLabel = "${formatTimecodeMs(cur.toLong())} / ${formatTimecodeMs(dur.toLong())}"
                        delay(80L)
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(file.name, style = MonoReadoutStyle, color = TextSecondary)
                    LinearProgressIndicator(
                        progress = { progress },
                        color = NeonCyan,
                        trackColor = StudioSurfaceHigh,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(posLabel, style = MonoReadoutStyle, color = TextPrimary)
                        Button(
                            onClick = {
                                if (player.isPlaying) {
                                    player.pause()
                                    isPlaying = false
                                } else {
                                    player.start()
                                    isPlaying = true
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = NeonCyan, contentColor = ObsidianBg)
                        ) {
                            Icon(if (isPlaying) Icons.Default.Stop else Icons.Default.PlayArrow, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text(if (isPlaying) "Jeda" else "Putar")
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Tutup") }
        }
    )
}
