package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.model.AssetType
import com.example.model.Camera25DConfig
import com.example.model.LayerType
import com.example.model.MediaAsset
import com.example.model.ProjectDocument
import com.example.model.SceneLayer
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
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AssetsPanel(
    project: ProjectDocument,
    isImporting: Boolean,
    selectedLayerId: String?,
    onImportAudioClick: () -> Unit,
    onImportVisualMediaClick: () -> Unit,
    onSetPrimaryAudio: (String) -> Unit,
    onAssignAssetToLayer: (String, String) -> Unit,
    onRenameAsset: (String, String) -> Unit,
    onRemoveAsset: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var renameAsset by remember { mutableStateOf<MediaAsset?>(null) }
    var renameText by remember { mutableStateOf("") }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(StudioSurface),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            StudioSectionHeader(
                title = "Pustaka Media",
                subtitle = "Impor aset audio, video, atau gambar secara lokal"
            )
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onImportAudioClick,
                    colors = ButtonDefaults.buttonColors(containerColor = NeonCyan, contentColor = ObsidianBg),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("import_audio_button")
                ) {
                    Icon(Icons.Default.AudioFile, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Impor Audio", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                OutlinedButton(
                    onClick = onImportVisualMediaClick,
                    border = BorderStroke(1.dp, ElectricViolet),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("import_visual_button")
                ) {
                    Icon(Icons.Default.VideoFile, contentDescription = null, tint = ElectricViolet, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Foto / Video", color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }

            if (isImporting) {
                Row(
                    modifier = Modifier.padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), color = NeonCyan, strokeWidth = 2.dp)
                    Text("Memeriksa & mendekode media...", style = MaterialTheme.typography.bodySmall, color = NeonCyan)
                }
            }
        }

        if (project.assets.isEmpty()) {
            item {
                Surface(
                    color = StudioSurfaceContainer,
                    border = BorderStroke(1.dp, StudioOutline),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Belum ada aset yang diimpor. Impor lagu MP3/WAV/M4A atau latar MP4/PNG/JPG untuk menggerakkan analisis audio dan layer visual.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        } else {
            items(project.assets, key = { it.id }) { asset ->
                val isPrimary = asset.id == project.primaryAudioAssetId
                AssetMetadataCard(
                    asset = asset,
                    isPrimaryAudio = isPrimary,
                    canAssignToLayer = selectedLayerId != null && asset.type != AssetType.AUDIO,
                    onSetPrimaryAudio = { onSetPrimaryAudio(asset.id) },
                    onAssignToSelectedLayer = {
                        selectedLayerId?.let { onAssignAssetToLayer(it, asset.id) }
                    },
                    onRename = {
                        renameText = asset.displayName
                        renameAsset = asset
                    },
                    onDelete = { onRemoveAsset(asset.id) }
                )
            }
        }
    }

    renameAsset?.let { target ->
        AlertDialog(
            onDismissRequest = { renameAsset = null },
            containerColor = StudioSurfaceContainer,
            title = { Text("Ubah Nama Aset", color = TextPrimary) },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    singleLine = true,
                    label = { Text("Nama Tampilan") }
                )
            },
            confirmButton = {
                Button(onClick = {
                    onRenameAsset(target.id, renameText)
                    renameAsset = null
                }) { Text("Simpan") }
            },
            dismissButton = {
                TextButton(onClick = { renameAsset = null }) { Text("Batal") }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AssetMetadataCard(
    asset: MediaAsset,
    isPrimaryAudio: Boolean,
    canAssignToLayer: Boolean,
    onSetPrimaryAudio: () -> Unit,
    onAssignToSelectedLayer: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        color = StudioSurfaceContainer,
        border = BorderStroke(1.dp, if (isPrimaryAudio) NeonCyan else StudioOutline),
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("asset_card_${asset.id}")
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (asset.type == AssetType.IMAGE && File(asset.localPath).exists()) {
                    AsyncImage(
                        model = File(asset.localPath),
                        contentDescription = asset.displayName,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(6.dp))
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(StudioSurfaceHigh),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = when (asset.type) {
                                AssetType.AUDIO -> Icons.Default.AudioFile
                                AssetType.VIDEO -> Icons.Default.VideoFile
                                AssetType.IMAGE -> Icons.Default.Image
                            },
                            contentDescription = null,
                            tint = if (isPrimaryAudio) NeonCyan else ElectricViolet
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(asset.displayName, style = MaterialTheme.typography.titleSmall, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        "${asset.type.name} · ${formatBytes(asset.sizeBytes)} · ${asset.durationMs?.let { formatTimecodeMs(it) } ?: "Tidak tersedia"}",
                        style = MonoReadoutStyle,
                        color = TextSecondary
                    )
                }
                IconButton(onClick = onRename) {
                    Icon(Icons.Default.Edit, contentDescription = "Ubah Nama Aset", tint = TextSecondary, modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Default.DeleteOutline, contentDescription = "Hapus Aset", tint = ClipCoral, modifier = Modifier.size(18.dp))
                }
            }

            // Explicit real metadata readout (never fabricated!)
            val metaLine = buildString {
                if (asset.width != null && asset.height != null) {
                    append("${asset.width}×${asset.height} ")
                    asset.fps?.let { append("@ ${it.toInt()}fps ") }
                }
                append("Codec: ${asset.videoCodec ?: asset.audioCodec ?: "Tidak tersedia"}")
                if (asset.sampleRate != null) append(" · ${asset.sampleRate} Hz")
                if (asset.channelCount != null) append(" · ${asset.channelCount}ch")
                if (asset.bitrateKbps != null) append(" · ${asset.bitrateKbps} kbps")
                if (asset.bitDepth != null) append(" · ${asset.bitDepth}-bit")
            }
            Text(metaLine, style = MaterialTheme.typography.labelSmall, color = TextMuted)

            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (asset.type == AssetType.AUDIO || asset.audioCodec != null) {
                    StudioChip(
                        label = if (isPrimaryAudio) "Trek Audio Aktif" else "Jadikan Trek Audio",
                        selected = isPrimaryAudio,
                        onClick = onSetPrimaryAudio
                    )
                }
                if (canAssignToLayer) {
                    StudioChip(
                        label = "Pasang ke Layer Terpilih",
                        selected = false,
                        accentColor = ElectricViolet,
                        onClick = onAssignToSelectedLayer
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LayersPanel(
    project: ProjectDocument,
    selectedLayerId: String?,
    onSelectLayer: (String) -> Unit,
    onAddLayer: (LayerType) -> Unit,
    onDuplicateLayer: (String) -> Unit,
    onRemoveLayer: (String) -> Unit,
    onMoveLayer: (String, Int) -> Unit,
    onToggleVisible: (String) -> Unit,
    onToggleLocked: (String) -> Unit,
    onUpdateCamera: ((Camera25DConfig) -> Camera25DConfig) -> Unit,
    modifier: Modifier = Modifier
) {
    var showAddDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(StudioSurface),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            StudioSectionHeader(
                title = "Layer Adegan (${project.layers.size})",
                subtitle = "Multi-latar, kedalaman 2.5D & tumpukan visualizer",
                trailing = {
                    StudioChip(
                        label = "+ Layer",
                        selected = true,
                        onClick = { showAddDialog = true },
                        modifier = Modifier.testTag("add_layer_button")
                    )
                }
            )
        }

        items(project.layers, key = { it.id }) { layer ->
            val isSelected = layer.id == selectedLayerId
            Surface(
                color = if (isSelected) StudioSurfaceHigh else StudioSurfaceContainer,
                border = BorderStroke(1.dp, if (isSelected) NeonCyan else StudioOutline),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onSelectLayer(layer.id) }
                    .testTag("layer_row_${layer.id}")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(Color(layer.style.primaryColorHex))
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(layer.name, style = MaterialTheme.typography.titleSmall, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val subtitle = if (layer.type == LayerType.TYPOGRAPHY) {
                            "${layer.type.label} · \"${layer.style.textContent.ifBlank { "(kosong)" }}\""
                        } else {
                            "${layer.category.label} · ${layer.type.label} · Z:${String.format(Locale.US, "%.2f", layer.zDepth)}"
                        }
                        Text(
                            subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = { onToggleVisible(layer.id) }) {
                        Icon(
                            if (layer.visible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                            contentDescription = "Tampilkan/Sembunyikan",
                            tint = if (layer.visible) NeonCyan else TextMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(onClick = { onToggleLocked(layer.id) }) {
                        Icon(
                            if (layer.locked) Icons.Default.Lock else Icons.Default.LockOpen,
                            contentDescription = "Kunci/Buka Kunci",
                            tint = if (layer.locked) ElectricViolet else TextMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(onClick = { onMoveLayer(layer.id, -1) }) {
                        Icon(Icons.Default.ArrowUpward, contentDescription = "Naikkan Layer", tint = TextSecondary, modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = { onMoveLayer(layer.id, 1) }) {
                        Icon(Icons.Default.ArrowDownward, contentDescription = "Turunkan Layer", tint = TextSecondary, modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = { onDuplicateLayer(layer.id) }) {
                        Icon(Icons.Default.ContentCopy, contentDescription = "Duplikat Layer", tint = TextSecondary, modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = { onRemoveLayer(layer.id) }) {
                        Icon(Icons.Default.DeleteOutline, contentDescription = "Hapus Layer", tint = ClipCoral, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }

        // 2.5D Camera Depth Controls
        item {
            val cam = project.canvasConfig.camera
            Surface(
                color = StudioSurfaceContainer,
                border = BorderStroke(1.dp, StudioOutline),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    StudioSectionHeader("Kamera & Kedalaman 2.5D", "Paralaks perspektif antar layer Z")
                    StudioSliderRow("Kekuatan Kedalaman", String.format(Locale.US, "%.2f", cam.depthStrength), cam.depthStrength, 0f..1.5f, { v ->
                        onUpdateCamera { it.copy(depthStrength = v) }
                    })
                    StudioSliderRow("Zoom Kamera", String.format(Locale.US, "%.2fx", cam.zoom), cam.zoom, 0.6f..1.8f, { v ->
                        onUpdateCamera { it.copy(zoom = v) }
                    })
                    StudioSliderRow("Geser Paralaks X", String.format(Locale.US, "%.2f", cam.panX), cam.panX, -1f..1f, { v ->
                        onUpdateCamera { it.copy(panX = v) }
                    })
                    StudioSliderRow("Kemiringan Kamera", "${cam.tiltDeg.toInt()}°", cam.tiltDeg, -25f..25f, { v ->
                        onUpdateCamera { it.copy(tiltDeg = v) }
                    })
                }
            }
        }
    }

    if (showAddDialog) {
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            containerColor = StudioSurfaceContainer,
            title = { Text("Tambah Layer Visual atau Latar", color = TextPrimary) },
            text = {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LayerType.entries.forEach { lt ->
                        StudioChip(
                            label = lt.label,
                            selected = false,
                            onClick = {
                                onAddLayer(lt)
                                showAddDialog = false
                            }
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAddDialog = false }) { Text("Tutup") }
            }
        )
    }
}
