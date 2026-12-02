package com.example.ui

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.captions.FirebaseDeclinedCaptionAiRepository
import com.example.captions.InstalledLocalAiModel
import com.example.captions.LocalAiCaptionEngine
import com.example.captions.LocalVoskModelSpec
import com.example.captions.SubtitleFileFormat
import com.example.captions.VerifiedWhisperCatalog
import com.example.model.CaptionEngineKind
import com.example.model.CaptionHighlightMode
import com.example.model.CaptionInAnimation
import com.example.model.CaptionLoopAnimation
import com.example.model.CaptionOutAnimation
import com.example.model.CaptionPositionPreset
import com.example.model.CaptionSegmentMode
import com.example.model.CaptionSourceKind
import com.example.model.CaptionStyleConfig
import com.example.model.CaptionStylePreset
import com.example.model.ProjectDocument
import com.example.model.TypographyFont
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
import java.util.Locale
import kotlin.math.roundToInt

private enum class AutoCaptionTab(val label: String) {
    GENERATE("Buat Otomatis"),
    EDITOR("Editor & Sinkron"),
    STYLE("Gaya & Animasi")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AutoCaptionSheet(
    project: ProjectDocument,
    genState: CaptionGenUiState,
    positionMs: Long,
    onSeekMs: (Long) -> Unit,
    onGenerateCaptions: (
        language: String,
        source: CaptionSourceKind,
        engine: CaptionEngineKind,
        pastedLyrics: String,
        segmentMode: CaptionSegmentMode
    ) -> Unit,
    onCancelGeneration: () -> Unit,
    onSelectTrack: (String?) -> Unit,
    onDeleteTrack: (String) -> Unit,
    onApplyStylePreset: (CaptionStylePreset) -> Unit,
    onUpdateStyle: ((CaptionStyleConfig) -> CaptionStyleConfig) -> Unit,
    onSetOffsetMs: (Int) -> Unit,
    onUpdateSegmentText: (String, String) -> Unit,
    onNudgeSegment: (String, Float, Float) -> Unit,
    onSplitSegment: (String) -> Unit,
    onMergeSegmentWithNext: (String) -> Unit,
    onDeleteSegment: (String) -> Unit,
    onRealignSelection: (Int, Int, String) -> Unit,
    onRecordTapSync: (String, Float, Float) -> Unit,
    onImportSubtitlesClick: () -> Unit,
    onExportSubtitlesClick: (SubtitleFileFormat) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    localAiModels: List<InstalledLocalAiModel> = emptyList(),
    localModelInstallState: CaptionGenUiState = CaptionGenUiState(),
    onDownloadLocalModel: (LocalVoskModelSpec) -> Unit = {},
    onImportLocalModelZipClick: () -> Unit = {},
    onDeleteLocalModel: (String) -> Unit = {},
    onCancelLocalModelInstall: () -> Unit = {}
) {
    val context = LocalContext.current
    val activeTrack = remember(project.captionTracks, project.activeCaptionTrackId) {
        project.captionTracks.firstOrNull { it.id == project.activeCaptionTrackId }
    }
    var selectedTab by remember(activeTrack?.id) {
        mutableStateOf(if (activeTrack != null && activeTrack.segments.isNotEmpty()) AutoCaptionTab.EDITOR else AutoCaptionTab.GENERATE)
    }

    // Generate state
    var language by remember { mutableStateOf("en") }
    var sourceKind by remember { mutableStateOf(CaptionSourceKind.MIX) }
    var engineKind by remember { mutableStateOf(CaptionEngineKind.LOCAL_VOSK_AI) }
    var segmentMode by remember(project.captionStyle.segmentMode) { mutableStateOf(project.captionStyle.segmentMode) }
    var pastedLyrics by remember { mutableStateOf("") }
    var speechNotice by remember { mutableStateOf<String?>(null) }
    var hasMicPermission by remember { mutableStateOf(LocalAiCaptionEngine.hasRecordAudioPermission(context)) }

    // Tap-Sync & Re-align state
    var tapSyncLineText by remember { mutableStateOf("") }
    var realignDialogRange by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var realignText by remember { mutableStateOf("") }

    val speechLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            val matches = res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            val heard = matches?.firstOrNull()?.trim().orEmpty()
            if (heard.isNotEmpty()) {
                pastedLyrics = if (pastedLyrics.isBlank()) heard else "$pastedLyrics\n$heard"
                speechNotice = "Dikte ditambahkan. Klik 'Mulai Buat Caption' untuk menyelaraskan ke audio."
            }
        }
    }

    val recordAudioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasMicPermission = granted
        if (granted) {
            speechNotice = "Izin mikrofon aktif. Menjalankan pengenalan suara on-device..."
            onGenerateCaptions(language, sourceKind, engineKind, pastedLyrics, segmentMode)
        } else {
            speechNotice = "Izin mikrofon ditolak. Gunakan 'AI Lokal Vosk (Offline)' atau 'Dikte Suara Perangkat' tanpa izin."
        }
    }

    val primaryAudio = remember(project.assets, project.primaryAudioAssetId) {
        project.assets.firstOrNull { it.id == project.primaryAudioAssetId }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.48f))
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
                .heightIn(max = 700.dp)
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
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.ClosedCaption, contentDescription = null, tint = NeonCyan)
                        Column {
                            Text("Auto Caption & Subtitle", style = MaterialTheme.typography.titleMedium, color = TextPrimary, fontWeight = FontWeight.SemiBold)
                            Text(
                                text = activeTrack?.let { "${it.segments.size} segmen · ${it.language.uppercase()}" } ?: "Belum ada track caption aktif",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        }
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.testTag("autocaption_close_button")) {
                        Icon(Icons.Default.Close, contentDescription = "Tutup", tint = TextSecondary)
                    }
                }

                // Navigation Chips
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AutoCaptionTab.entries.forEach { tab ->
                        StudioChip(
                            label = tab.label,
                            selected = selectedTab == tab,
                            onClick = { selectedTab = tab },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("autocaption_tab_${tab.name}")
                        )
                    }
                }

                // Body
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    when (selectedTab) {
                        AutoCaptionTab.GENERATE -> {
                            Surface(
                                color = StudioSurface,
                                border = BorderStroke(1.dp, StudioOutline),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("Bahasa & Sumber Audio", style = MaterialTheme.typography.labelSmall, color = NeonCyan)
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        StudioChip("Indonesia (id)", language == "id") { language = "id" }
                                        StudioChip("Inggris (en)", language == "en") { language = "en" }
                                        StudioChip("Spanyol (es)", language == "es") { language = "es" }
                                        StudioChip("Prancis (fr)", language == "fr") { language = "fr" }
                                        StudioChip("Jerman (de)", language == "de") { language = "de" }
                                        StudioChip("Mandarin (zh)", language == "zh") { language = "zh" }
                                    }
                                    Text(
                                        "Mendukung transkripsi AI Lokal 100% offline di perangkat & penyelarasan lirik alfabet Latin.",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TextMuted
                                    )

                                    Text("Sumber Audio", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        CaptionSourceKind.entries.forEach { src ->
                                            StudioChip(src.label, sourceKind == src) { sourceKind = src }
                                        }
                                    }

                                    Text("Mesin AI / Penyelaras ASR", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        CaptionEngineKind.entries.forEach { eng ->
                                            StudioChip(eng.label, engineKind == eng, accentColor = ElectricViolet) { engineKind = eng }
                                        }
                                    }

                                    if (engineKind == CaptionEngineKind.LOCAL_VOSK_AI) {
                                        val installedCount = localAiModels.count { it.isInstalled }
                                        Surface(
                                            color = StudioSurfaceContainer,
                                            border = BorderStroke(1.dp, if (installedCount > 0) EmeraldSuccess.copy(alpha = 0.7f) else NeonCyan.copy(alpha = 0.6f)),
                                            shape = RoundedCornerShape(8.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text(
                                                        "Model AI Lokal Vosk (Offline Neural ASR)",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = if (installedCount > 0) EmeraldSuccess else NeonCyan,
                                                        fontWeight = FontWeight.SemiBold
                                                    )
                                                    Text(
                                                        if (installedCount > 0) "$installedCount Siap" else "Belum Terpasang",
                                                        style = MonoReadoutStyle,
                                                        color = if (installedCount > 0) EmeraldSuccess else AmberMeter
                                                    )
                                                }
                                                Text(
                                                    "Membaca audio PCM proyek secara lokal (tanpa internet/API key) dan menghasilkan timestamp kata otomatis. Unduh model resmi (~40 MB) atau impor .ZIP model Vosk Anda (termasuk model Indonesia kustom).",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = TextSecondary
                                                )

                                                if (localModelInstallState.running) {
                                                    Text(
                                                        "${localModelInstallState.stage} (${(localModelInstallState.progress * 100).roundToInt()}%)",
                                                        style = MonoReadoutStyle,
                                                        color = NeonCyan
                                                    )
                                                    LinearProgressIndicator(
                                                        progress = { localModelInstallState.progress.coerceIn(0f, 1f) },
                                                        color = NeonCyan,
                                                        trackColor = StudioSurfaceHigh,
                                                        modifier = Modifier.fillMaxWidth()
                                                    )
                                                    OutlinedButton(onClick = onCancelLocalModelInstall, border = BorderStroke(1.dp, ClipCoral)) {
                                                        Text("Batalkan Unduhan", color = ClipCoral)
                                                    }
                                                } else {
                                                    localAiModels.forEach { item ->
                                                        Row(
                                                            modifier = Modifier.fillMaxWidth(),
                                                            horizontalArrangement = Arrangement.SpaceBetween,
                                                            verticalAlignment = Alignment.CenterVertically
                                                        ) {
                                                            Column(modifier = Modifier.weight(1f)) {
                                                                Text(
                                                                    item.spec.displayName,
                                                                    style = MaterialTheme.typography.labelSmall,
                                                                    color = TextPrimary,
                                                                    fontWeight = FontWeight.Medium
                                                                )
                                                                Text(
                                                                    text = if (item.isInstalled) {
                                                                        val mb = item.installedSizeBytes / (1024f * 1024f)
                                                                        String.format(Locale.US, "Siap Offline · %.1f MB · %s", mb, item.spec.license)
                                                                    } else {
                                                                        "~${item.spec.sizeMb} MB · ${item.spec.license}"
                                                                    },
                                                                    style = MaterialTheme.typography.labelSmall,
                                                                    color = if (item.isInstalled) EmeraldSuccess else TextMuted
                                                                )
                                                            }
                                                            if (item.isInstalled) {
                                                                TextButton(onClick = { onDeleteLocalModel(item.spec.id) }) {
                                                                    Text("Hapus", color = ClipCoral)
                                                                }
                                                            } else {
                                                                OutlinedButton(
                                                                    onClick = { onDownloadLocalModel(item.spec) },
                                                                    border = BorderStroke(1.dp, NeonCyan),
                                                                    modifier = Modifier.testTag("download_local_model_${item.spec.languageCode}")
                                                                ) {
                                                                    Text("Unduh ${item.spec.sizeMb}MB", color = NeonCyan)
                                                                }
                                                            }
                                                        }
                                                    }
                                                    OutlinedButton(
                                                        onClick = onImportLocalModelZipClick,
                                                        border = BorderStroke(1.dp, ElectricViolet),
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .testTag("import_local_model_zip_button")
                                                    ) {
                                                        Text("Impor Model Vosk (.ZIP) dari Penyimpanan", color = ElectricViolet)
                                                    }
                                                    localModelInstallState.error?.let { err ->
                                                        Text(err, style = MaterialTheme.typography.labelSmall, color = ClipCoral)
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    if (engineKind == CaptionEngineKind.CLOUD_GEMINI_AI) {
                                        Surface(
                                            color = AmberMeter.copy(alpha = 0.12f),
                                            border = BorderStroke(1.dp, AmberMeter),
                                            shape = RoundedCornerShape(6.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(
                                                text = FirebaseDeclinedCaptionAiRepository().unavailableNotice,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = AmberMeter,
                                                modifier = Modifier.padding(8.dp)
                                            )
                                        }
                                    }

                                    if (engineKind == CaptionEngineKind.WHISPER_ONNX) {
                                        Surface(
                                            color = AmberMeter.copy(alpha = 0.12f),
                                            border = BorderStroke(1.dp, AmberMeter),
                                            shape = RoundedCornerShape(6.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                Text(
                                                    "Spesifikasi Model Whisper ONNX (referensi ukuran unduhan nyata):",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = AmberMeter,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                                VerifiedWhisperCatalog.models.forEach { m ->
                                                    Text(
                                                        "• ${m.repoName} (~${m.downloadSizeMb} MB, ${m.license}): ${m.notes}",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = TextSecondary
                                                    )
                                                }
                                                Text(
                                                    "Gunakan 'AI Lokal Vosk (Offline ASR)' di atas untuk transkripsi AI offline nyata, atau lanjutkan dengan VAD Energi Lokal + Penyelaras Lirik DP.",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = AmberMeter
                                                )
                                            }
                                        }
                                    }

                                    if (engineKind == CaptionEngineKind.ANDROID_SPEECH_RECOGNIZER) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                            OutlinedButton(
                                                onClick = {
                                                    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                                        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                                        putExtra(RecognizerIntent.EXTRA_LANGUAGE, if (language == "id") "id-ID" else "en-US")
                                                        putExtra(RecognizerIntent.EXTRA_PROMPT, "Ucapkan teks lirik atau narasi...")
                                                    }
                                                    val pm = context.packageManager
                                                    if (intent.resolveActivity(pm) != null) {
                                                        speechLauncher.launch(intent)
                                                    } else {
                                                        speechNotice = "Layanan Pengenalan Suara Android tidak tersedia di perangkat ini; gunakan AI Lokal Vosk atau input lirik."
                                                    }
                                                },
                                                border = BorderStroke(1.dp, ElectricViolet),
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Icon(Icons.Default.Mic, contentDescription = null, tint = ElectricViolet, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text("Dikte Suara", color = TextPrimary)
                                            }
                                        }
                                    }

                                    speechNotice?.let {
                                        Text(it, style = MaterialTheme.typography.bodySmall, color = NeonCyan)
                                    }

                                    Text("Mode Segmentasi", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        CaptionSegmentMode.entries.forEach { sm ->
                                            StudioChip(sm.label, segmentMode == sm) { segmentMode = sm }
                                        }
                                    }

                                    OutlinedTextField(
                                        value = pastedLyrics,
                                        onValueChange = { pastedLyrics = it },
                                        label = { Text("Tempel Lirik / Naskah (Opsional)") },
                                        placeholder = { Text("Opsional untuk AI Lokal Vosk; isi bila ingin penyelarasan ejaan lirik tepat...") },
                                        minLines = 3,
                                        maxLines = 6,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("autocaption_lyrics_input")
                                    )

                                    genState.error?.let { errMsg ->
                                        Surface(
                                            color = ClipCoral.copy(alpha = 0.14f),
                                            border = BorderStroke(1.dp, ClipCoral),
                                            shape = RoundedCornerShape(6.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(
                                                text = errMsg,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = ClipCoral,
                                                modifier = Modifier.padding(8.dp)
                                            )
                                        }
                                    }

                                    if (genState.running) {
                                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text("${genState.stage} (${(genState.progress * 100).roundToInt()}%)", style = MonoReadoutStyle, color = NeonCyan)
                                            LinearProgressIndicator(
                                                progress = { genState.progress.coerceIn(0f, 1f) },
                                                color = NeonCyan,
                                                trackColor = StudioSurfaceHigh,
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                            OutlinedButton(onClick = onCancelGeneration, border = BorderStroke(1.dp, ClipCoral)) {
                                                Text("Batalkan", color = ClipCoral)
                                            }
                                        }
                                    } else {
                                        Button(
                                            onClick = {
                                                if (engineKind == CaptionEngineKind.ANDROID_SPEECH_RECOGNIZER && !hasMicPermission && pastedLyrics.isBlank()) {
                                                    recordAudioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                                } else {
                                                    onGenerateCaptions(language, sourceKind, engineKind, pastedLyrics, segmentMode)
                                                }
                                            },
                                            colors = ButtonDefaults.buttonColors(containerColor = NeonCyan, contentColor = ObsidianBg),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(46.dp)
                                                .testTag("autocaption_start_button")
                                        ) {
                                            Text("Mulai Buat Caption", fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                }
                            }
                        }

                        AutoCaptionTab.EDITOR -> {
                            // Track selector & Subtitle I/O
                            Surface(
                                color = StudioSurface,
                                border = BorderStroke(1.dp, StudioOutline),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("Track & Impor / Ekspor Subtitle", style = MaterialTheme.typography.labelSmall, color = NeonCyan)
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        project.captionTracks.forEachIndexed { idx, tr ->
                                            StudioChip(
                                                label = "#${idx + 1} (${tr.segments.size})",
                                                selected = tr.id == project.activeCaptionTrackId,
                                                onClick = { onSelectTrack(tr.id) }
                                            )
                                        }
                                        StudioChip("Sembunyikan", project.activeCaptionTrackId == null, accentColor = TextSecondary) {
                                            onSelectTrack(null)
                                        }
                                        StudioChip("Impor SRT/VTT/LRC", false, accentColor = ElectricViolet, onClick = onImportSubtitlesClick)
                                    }

                                    if (activeTrack != null) {
                                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            SubtitleFileFormat.entries.forEach { fmt ->
                                                StudioChip("Ekspor .${fmt.extension.uppercase()}", false) {
                                                    onExportSubtitlesClick(fmt)
                                                }
                                            }
                                            StudioChip("Hapus Track", false, accentColor = ClipCoral) {
                                                onDeleteTrack(activeTrack.id)
                                            }
                                        }
                                    }
                                }
                            }

                            // Waveform + Segment Energy Strip (Tap to seek)
                            Surface(
                                color = StudioSurface,
                                border = BorderStroke(1.dp, StudioOutline),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text("Strip Gelombang & Segmen (Ketuk untuk Seek)", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                                        Text(formatTimecodeMs(positionMs), style = MonoReadoutStyle, color = NeonCyan)
                                    }
                                    val durationSec = (project.durationMs.coerceAtLeast(1000L)) / 1000f
                                    Canvas(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(54.dp)
                                            .background(ObsidianBg, RoundedCornerShape(6.dp))
                                            .pointerInput(project.durationMs) {
                                                detectTapGestures { offset ->
                                                    val frac = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                                    onSeekMs((frac * project.durationMs).toLong())
                                                }
                                            }
                                    ) {
                                        val peaks = primaryAudio?.waveformPeaks.orEmpty()
                                        if (peaks.isNotEmpty()) {
                                            val step = size.width / peaks.size
                                            for (i in peaks.indices) {
                                                val bh = peaks[i].coerceIn(0.05f, 1f) * size.height * 0.72f
                                                drawRect(
                                                    color = Color(0xFF334155),
                                                    topLeft = Offset(i * step, (size.height - bh) * 0.5f),
                                                    size = Size((step - 1f).coerceAtLeast(1f), bh)
                                                )
                                            }
                                        }
                                        activeTrack?.segments?.forEach { seg ->
                                            val sx = (seg.start / durationSec).coerceIn(0f, 1f) * size.width
                                            val ex = (seg.end / durationSec).coerceIn(0f, 1f) * size.width
                                            val hasLowConf = seg.words.any { it.confidence < 0.45f }
                                            drawRect(
                                                color = if (hasLowConf) AmberMeter.copy(alpha = 0.42f) else ElectricViolet.copy(alpha = 0.35f),
                                                topLeft = Offset(sx, 2f),
                                                size = Size((ex - sx).coerceAtLeast(3f), size.height - 4f)
                                            )
                                        }
                                        val playX = ((positionMs / 1000f) / durationSec).coerceIn(0f, 1f) * size.width
                                        drawLine(
                                            color = NeonCyan,
                                            start = Offset(playX, 0f),
                                            end = Offset(playX, size.height),
                                            strokeWidth = 3f
                                        )
                                    }

                                    if (activeTrack != null) {
                                        StudioSliderRow(
                                            label = "Offset Sinkron Global",
                                            valueText = "${activeTrack.offsetMs} ms",
                                            value = activeTrack.offsetMs.toFloat(),
                                            valueRange = -500f..500f,
                                            onValueChange = { onSetOffsetMs(it.roundToInt()) }
                                        )
                                    }
                                }
                            }

                            // Tap-Sync Manual Strip
                            Surface(
                                color = StudioSurface,
                                border = BorderStroke(1.dp, ElectricViolet.copy(alpha = 0.5f)),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedTextField(
                                        value = tapSyncLineText,
                                        onValueChange = { tapSyncLineText = it },
                                        label = { Text("Baris Tap-Sync Manual") },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Button(
                                        onClick = {
                                            val startSec = positionMs / 1000f
                                            onRecordTapSync(tapSyncLineText, startSec, startSec + 1.25f)
                                            tapSyncLineText = ""
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = ElectricViolet, contentColor = TextPrimary),
                                        modifier = Modifier.testTag("autocaption_tapsync_button")
                                    ) {
                                        Icon(Icons.Default.TouchApp, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Ketuk")
                                    }
                                }
                            }

                            // Segment List
                            val segments = activeTrack?.segments.orEmpty()
                            if (segments.isEmpty()) {
                                Text(
                                    "Belum ada segmen pada track aktif. Buat otomatis di tab 'Buat Otomatis', impor SRT/VTT/LRC, atau gunakan Tap-Sync di atas.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary,
                                    modifier = Modifier.padding(vertical = 8.dp)
                                )
                            } else {
                                segments.forEachIndexed { idx, seg ->
                                    val lowConf = seg.words.any { it.confidence < 0.45f }
                                    Surface(
                                        color = StudioSurface,
                                        border = BorderStroke(1.dp, if (lowConf) AmberMeter else StudioOutline),
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = "${formatTimecodeMs((seg.start * 1000f).toLong())} → ${formatTimecodeMs((seg.end * 1000f).toLong())}" +
                                                        if (lowConf) " · Keyakinan Rendah" else "",
                                                    style = MonoReadoutStyle,
                                                    color = if (lowConf) AmberMeter else NeonCyan,
                                                    modifier = Modifier.clickable { onSeekMs((seg.start * 1000f).toLong()) }
                                                )
                                                IconButton(onClick = { onDeleteSegment(seg.id) }) {
                                                    Icon(Icons.Default.DeleteOutline, contentDescription = "Hapus Segmen", tint = ClipCoral, modifier = Modifier.size(18.dp))
                                                }
                                            }
                                            OutlinedTextField(
                                                value = seg.text,
                                                onValueChange = { txt -> onUpdateSegmentText(seg.id, txt) },
                                                maxLines = 2,
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                StudioChip("-100ms", false) { onNudgeSegment(seg.id, -0.1f, -0.1f) }
                                                StudioChip("+100ms", false) { onNudgeSegment(seg.id, 0.1f, 0.1f) }
                                                StudioChip("Pisah", false) { onSplitSegment(seg.id) }
                                                if (idx < segments.lastIndex) {
                                                    StudioChip("Gabung", false) { onMergeSegmentWithNext(seg.id) }
                                                }
                                                StudioChip("Selaraskan Ulang", false, accentColor = ElectricViolet) {
                                                    val endIdx = (idx + 1).coerceAtMost(segments.lastIndex)
                                                    realignText = segments.subList(idx, endIdx + 1).joinToString(" ") { it.text }
                                                    realignDialogRange = idx to endIdx
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        AutoCaptionTab.STYLE -> {
                            val st = project.captionStyle
                            Surface(
                                color = StudioSurface,
                                border = BorderStroke(1.dp, StudioOutline),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("Preset Gaya Cepat (6)", style = MaterialTheme.typography.labelSmall, color = NeonCyan)
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        CaptionStylePreset.entries.forEach { preset ->
                                            StudioChip(
                                                label = preset.label,
                                                selected = st.preset == preset,
                                                accentColor = ElectricViolet,
                                                onClick = { onApplyStylePreset(preset) },
                                                modifier = Modifier.testTag("caption_preset_${preset.name}")
                                            )
                                        }
                                    }

                                    Text("Font (SIL OFL Bundel)", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        TypographyFont.entries.filter { it.licenseName.contains("SIL") }.forEach { font ->
                                            StudioChip(font.label, st.fontFamily == font) {
                                                onUpdateStyle { it.copy(fontFamily = font) }
                                            }
                                        }
                                    }

                                    StudioSliderRow(
                                        label = "Ukuran Teks (unit u)",
                                        valueText = String.format(Locale.US, "%.3fu", st.sizeU),
                                        value = st.sizeU,
                                        valueRange = 0.04f..0.14f,
                                        onValueChange = { s -> onUpdateStyle { it.copy(sizeU = s) } }
                                    )

                                    Text("Posisi Kanvas", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        CaptionPositionPreset.entries.forEach { pos ->
                                            val posYVal = when (pos) {
                                                CaptionPositionPreset.TOP -> 0.16f
                                                CaptionPositionPreset.CENTER -> 0.52f
                                                CaptionPositionPreset.BOTTOM -> 0.80f
                                            }
                                            StudioChip(pos.label, st.positionPreset == pos) {
                                                onUpdateStyle { it.copy(positionPreset = pos, posY = posYVal) }
                                            }
                                        }
                                    }

                                    ColorSwatchPickerRow("Warna Teks Utama", st.fillColorHex) { hex ->
                                        onUpdateStyle { it.copy(fillColorHex = hex) }
                                    }
                                    ColorSwatchPickerRow("Warna Sorotan Kata", st.highlightColorHex) { hex ->
                                        onUpdateStyle { it.copy(highlightColorHex = hex) }
                                    }

                                    Text("Animasi Masuk (13)", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        CaptionInAnimation.entries.forEach { anim ->
                                            StudioChip(anim.label, st.inAnimation == anim) {
                                                onUpdateStyle { it.copy(inAnimation = anim) }
                                            }
                                        }
                                    }

                                    Text("Animasi Keluar (6)", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        CaptionOutAnimation.entries.forEach { anim ->
                                            StudioChip(anim.label, st.outAnimation == anim) {
                                                onUpdateStyle { it.copy(outAnimation = anim) }
                                            }
                                        }
                                    }

                                    Text("Mode Sorotan Kata (5)", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        CaptionHighlightMode.entries.forEach { hm ->
                                            StudioChip(hm.label, st.highlightMode == hm, accentColor = ElectricViolet) {
                                                onUpdateStyle { it.copy(highlightMode = hm) }
                                            }
                                        }
                                    }

                                    Text("Loop", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        CaptionLoopAnimation.entries.forEach { lp ->
                                            StudioChip(lp.label, st.loopAnimation == lp) {
                                                onUpdateStyle { it.copy(loopAnimation = lp) }
                                            }
                                        }
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("Kotak Latar Caption", style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                                        Switch(checked = st.boxEnabled, onCheckedChange = { b -> onUpdateStyle { it.copy(boxEnabled = b) } })
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("Huruf Kapital (ALL CAPS)", style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                                        Switch(checked = st.uppercase, onCheckedChange = { u -> onUpdateStyle { it.copy(uppercase = u) } })
                                    }

                                    if (project.licenses.isNotEmpty()) {
                                        Text(
                                            text = "Lisensi Font: ${project.licenses.joinToString(" · ") { "${it.fontFamily} (${it.license})" }}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = TextMuted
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

    realignDialogRange?.let { (startIdx, endIdx) ->
        AlertDialog(
            onDismissRequest = { realignDialogRange = null },
            containerColor = StudioSurfaceContainer,
            title = { Text("Selaraskan Ulang ke Jangkar", color = TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Teks yang diedit akan didistribusikan dan dicocokkan ulang di antara waktu jangkar segmen #${startIdx + 1}..#${endIdx + 1}.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    OutlinedTextField(
                        value = realignText,
                        onValueChange = { realignText = it },
                        minLines = 2,
                        maxLines = 5
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    onRealignSelection(startIdx, endIdx, realignText)
                    realignDialogRange = null
                }) { Text("Selaraskan") }
            },
            dismissButton = {
                TextButton(onClick = { realignDialogRange = null }) { Text("Batal") }
            }
        )
    }
}
