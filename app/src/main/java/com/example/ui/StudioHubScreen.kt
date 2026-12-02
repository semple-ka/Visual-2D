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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.MovieCreation
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.ProjectSummary
import com.example.model.ExportTarget
import com.example.model.PresetCatalog
import com.example.model.StudioPreset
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StudioHubScreen(
    projects: List<ProjectSummary>,
    onStartPreset: (StudioPreset, ExportTarget) -> Unit,
    onOpenProject: (String) -> Unit,
    onRenameProject: (String, String) -> Unit,
    onDuplicateProject: (String) -> Unit,
    onDeleteProject: (String) -> Unit,
    onImportPackageClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedCategory by remember { mutableStateOf("Semua") }
    var renameTarget by remember { mutableStateOf<ProjectSummary?>(null) }
    var renameInput by remember { mutableStateOf("") }

    val categories = remember {
        listOf("Semua") + PresetCatalog.starterPresets.map { it.category }.distinct()
    }
    val filteredPresets = remember(selectedCategory) {
        if (selectedCategory == "Semua") PresetCatalog.starterPresets
        else PresetCatalog.starterPresets.filter { it.category == selectedCategory }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBg),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        // Brand Header & Quick Workflows
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(StudioSurfaceContainer, StudioSurface)
                        )
                    )
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "PULSECANVAS STUDIO",
                            style = MaterialTheme.typography.headlineMedium,
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Studio Gerak & Audio Reaktif 2D/2.5D Offline",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                    OutlinedButton(
                        onClick = onImportPackageClick,
                        border = BorderStroke(1.dp, StudioOutline),
                        modifier = Modifier.testTag("import_package_button")
                    ) {
                        Icon(Icons.Default.FolderOpen, contentDescription = "Impor Paket", tint = NeonCyan, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Impor .pulsecanvas", color = TextPrimary, style = MaterialTheme.typography.labelMedium)
                    }
                }

                StudioSectionHeader("Alur Kerja Cepat", "Mulai alur produksi secara langsung")

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    maxItemsInEachRow = 4
                ) {
                    WorkflowCard(
                        title = "Musik ke Video",
                        subtitle = "Audio -> Video Visualizer MP4",
                        icon = Icons.Default.MovieCreation,
                        accent = NeonCyan,
                        tag = "workflow_music_to_video",
                        onClick = { onStartPreset(PresetCatalog.starterPresets[0], ExportTarget.VIDEO_WITH_AUDIO) }
                    )
                    WorkflowCard(
                        title = "Percantik Video",
                        subtitle = "Lapisan Efek Reaktif & Spektrum",
                        icon = Icons.Default.Videocam,
                        accent = ElectricViolet,
                        tag = "workflow_enhance_video",
                        onClick = { onStartPreset(PresetCatalog.starterPresets[1], ExportTarget.VIDEO_WITH_AUDIO) }
                    )
                    WorkflowCard(
                        title = "Video ke Audio",
                        subtitle = "Ekstrak & Ekspor MP3 / WAV",
                        icon = Icons.Default.AudioFile,
                        accent = NeonCyan,
                        tag = "workflow_video_to_audio",
                        onClick = { onStartPreset(PresetCatalog.starterPresets[14], ExportTarget.AUDIO_ONLY) }
                    )
                    WorkflowCard(
                        title = "Studio Audio",
                        subtitle = "DSP EQ, BPM & MP3 320kbps",
                        icon = Icons.Default.MusicNote,
                        accent = ElectricViolet,
                        tag = "workflow_audio_studio",
                        onClick = { onStartPreset(PresetCatalog.starterPresets[14], ExportTarget.AUDIO_ONLY) }
                    )
                }
            }
        }

        // Saved Local Projects (Room Persistence)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                StudioSectionHeader(
                    title = "Proyek Studio Lokal",
                    subtitle = "${projects.size} tersimpan lokal di perangkat ini"
                )
                if (projects.isEmpty()) {
                    Surface(
                        color = StudioSurface,
                        border = BorderStroke(1.dp, StudioOutline),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(Icons.Default.GraphicEq, contentDescription = null, tint = NeonCyan)
                            Text(
                                text = "Belum ada proyek tersimpan. Pilih alur kerja atau preset pemula di bawah untuk memulai.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary
                            )
                        }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        projects.forEach { proj ->
                            SavedProjectRow(
                                summary = proj,
                                onOpen = { onOpenProject(proj.id) },
                                onRename = {
                                    renameInput = proj.name
                                    renameTarget = proj
                                },
                                onDuplicate = { onDuplicateProject(proj.id) },
                                onDelete = { onDeleteProject(proj.id) }
                            )
                        }
                    }
                }
            }
        }

        // Editable Starter Presets (16)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                StudioSectionHeader(
                    title = "Preset Pemula (Dapat Diedit)",
                    subtitle = "16 templat multi-layer 2D/2.5D dengan pemetaan audio"
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(categories) { cat ->
                        StudioChip(
                            label = cat,
                            selected = selectedCategory == cat,
                            onClick = { selectedCategory = cat }
                        )
                    }
                }
            }
        }

        items(filteredPresets) { preset ->
            PresetStarterCard(
                preset = preset,
                onSelect = { onStartPreset(preset, ExportTarget.VIDEO_WITH_AUDIO) }
            )
        }
    }

    renameTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            containerColor = StudioSurfaceContainer,
            title = { Text("Ubah Nama Proyek", color = TextPrimary) },
            text = {
                OutlinedTextField(
                    value = renameInput,
                    onValueChange = { renameInput = it },
                    singleLine = true,
                    label = { Text("Nama Proyek") }
                )
            },
            confirmButton = {
                Button(onClick = {
                    onRenameProject(target.id, renameInput)
                    renameTarget = null
                }) { Text("Simpan") }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("Batal") }
            }
        )
    }
}

@Composable
private fun WorkflowCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    tag: String,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .widthIn(min = 152.dp, max = 240.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .testTag(tag),
        color = StudioSurfaceHigh,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
        shape = RoundedCornerShape(10.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(icon, contentDescription = title, tint = accent, modifier = Modifier.size(22.dp))
            Text(title, style = MaterialTheme.typography.titleSmall, color = TextPrimary, fontWeight = FontWeight.SemiBold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = TextSecondary, maxLines = 2)
        }
    }
}

@Composable
private fun SavedProjectRow(
    summary: ProjectSummary,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit
) {
    val dateStr = remember(summary.updatedAt) {
        SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(summary.updatedAt))
    }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onOpen)
            .testTag("saved_project_${summary.id}"),
        color = StudioSurface,
        border = BorderStroke(1.dp, StudioOutline),
        shape = RoundedCornerShape(10.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(summary.name, style = MaterialTheme.typography.titleSmall, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "${summary.presetName} · ${summary.layerCount} layer · ${summary.assetCount} aset · ${formatTimecodeMs(summary.durationMs)} · $dateStr",
                    style = MonoReadoutStyle,
                    color = TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onRename) {
                Icon(Icons.Default.Edit, contentDescription = "Ubah nama proyek", tint = TextSecondary)
            }
            IconButton(onClick = onDuplicate) {
                Icon(Icons.Default.ContentCopy, contentDescription = "Duplikat proyek", tint = TextSecondary)
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Default.DeleteOutline, contentDescription = "Hapus proyek", tint = ClipCoral)
            }
        }
    }
}

@Composable
private fun PresetStarterCard(
    preset: StudioPreset,
    onSelect: () -> Unit
) {
    val c1 = Color(preset.accentHex)
    val c2 = Color(preset.secondaryHex)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onSelect)
            .testTag("preset_${preset.id}"),
        color = StudioSurface,
        border = BorderStroke(1.dp, StudioOutline),
        shape = RoundedCornerShape(10.dp)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Brush.linearGradient(listOf(c1, c2))),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.GraphicEq, contentDescription = null, tint = ObsidianBg)
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(preset.name, style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                    Text(preset.category.uppercase(), style = MaterialTheme.typography.labelSmall, color = c1)
                }
                Text(preset.description, style = MaterialTheme.typography.bodySmall, color = TextSecondary, maxLines = 2)
            }
            Button(
                onClick = onSelect,
                colors = ButtonDefaults.buttonColors(containerColor = c1.copy(alpha = 0.16f), contentColor = c1),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Icon(Icons.Default.Add, contentDescription = "Gunakan preset", modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Buka", style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}
