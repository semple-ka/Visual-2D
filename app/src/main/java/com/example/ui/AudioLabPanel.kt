package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.audio.AudioAnalysisFrame
import com.example.model.AudioAnalysisSettings
import com.example.model.AudioProcessingConfig
import com.example.model.NormalizeMode
import com.example.model.ProjectDocument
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
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AudioLabPanel(
    project: ProjectDocument,
    analysisFrame: AudioAnalysisFrame,
    onSetManualBpm: (Float, Boolean) -> Unit,
    onTapTempo: () -> Unit,
    onHalfTime: () -> Unit,
    onDoubleTime: () -> Unit,
    onUpdateAnalysisSettings: ((AudioAnalysisSettings) -> AudioAnalysisSettings) -> Unit,
    onUpdateAudioProcessing: ((AudioProcessingConfig) -> AudioProcessingConfig) -> Unit,
    modifier: Modifier = Modifier
) {
    val bpmCfg = project.bpmConfig
    var bpmText by remember { mutableStateOf(String.format(Locale.US, "%.1f", bpmCfg.activeBpm)) }
    LaunchedEffect(bpmCfg.activeBpm) {
        val currentParsed = bpmText.toFloatOrNull()
        if (currentParsed == null || kotlin.math.abs(currentParsed - bpmCfg.activeBpm) > 0.2f) {
            bpmText = String.format(Locale.US, "%.1f", bpmCfg.activeBpm)
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(StudioSurface),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Real-Time FFT Spectrum & 8 Band Meters
        item {
            Surface(
                color = StudioSurfaceContainer,
                border = BorderStroke(1.dp, StudioOutline),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    StudioSectionHeader(
                        title = "Spektrum FFT Real-Time",
                        subtitle = "FFT ${project.analysisSettings.fftSize} · RMS ${String.format(Locale.US, "%.2f", analysisFrame.rms)} · Puncak ${String.format(Locale.US, "%.2f", analysisFrame.peak)}"
                    )

                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(82.dp)
                            .background(ObsidianBg, RoundedCornerShape(6.dp))
                    ) {
                        val bins = analysisFrame.spectrumBins
                        if (bins.isNotEmpty()) {
                            val slotW = size.width / bins.size
                            for (i in bins.indices) {
                                val v = bins[i].coerceIn(0.02f, 1f)
                                val bh = v * size.height * 0.9f
                                val col = if (i < bins.size / 3) NeonCyan else if (i < (bins.size * 2) / 3) ElectricViolet else AmberMeter
                                drawRect(
                                    color = col,
                                    topLeft = Offset(i * slotW + 1f, size.height - bh),
                                    size = Size((slotW - 2f).coerceAtLeast(1f), bh)
                                )
                            }
                        }
                    }

                    // 8 Frequency Band Bars
                    project.analysisSettings.bands.forEach { band ->
                        val energy = analysisFrame.getBand(band.id)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                "${band.name} (${band.minHz.toInt()}-${band.maxHz.toInt()}Hz)",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary,
                                modifier = Modifier.weight(0.45f)
                            )
                            Canvas(
                                modifier = Modifier
                                    .weight(0.45f)
                                    .height(8.dp)
                                    .background(ObsidianBg, RoundedCornerShape(4.dp))
                            ) {
                                drawRect(
                                    color = NeonCyan,
                                    size = Size(size.width * energy.coerceIn(0f, 1f), size.height)
                                )
                            }
                            Text(
                                String.format(Locale.US, "%.2f", energy),
                                style = MonoReadoutStyle,
                                color = TextPrimary,
                                modifier = Modifier.weight(0.14f)
                            )
                        }
                    }

                    Text("Ukuran FFT", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(512, 1024, 2048, 4096).forEach { sz ->
                            StudioChip("$sz", project.analysisSettings.fftSize == sz) {
                                onUpdateAnalysisSettings { it.copy(fftSize = sz) }
                            }
                        }
                    }
                    StudioSliderRow("Sensitivitas Analisis", String.format(Locale.US, "%.2fx", project.analysisSettings.sensitivity), project.analysisSettings.sensitivity, 0.3f..3f, { v ->
                        onUpdateAnalysisSettings { it.copy(sensitivity = v) }
                    })
                    StudioSliderRow("Kehalusan FFT", String.format(Locale.US, "%.2f", project.analysisSettings.smoothing), project.analysisSettings.smoothing, 0f..0.92f, { v ->
                        onUpdateAnalysisSettings { it.copy(smoothing = v) }
                    })
                }
            }
        }

        // BPM & Beat Detection Lab (20..400 BPM including 193 BPM)
        item {
            Surface(
                color = StudioSurfaceContainer,
                border = BorderStroke(1.dp, StudioOutline),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val confPct = (bpmCfg.confidence * 100).toInt()
                    val detectedText = bpmCfg.detectedBpm?.let { "${String.format(Locale.US, "%.1f", it)} BPM (Keyakinan: $confPct%)" }
                        ?: "Belum ada audio didekode"
                    StudioSectionHeader("Tempo & Grid Ketukan (20-400 BPM)", "Terdeteksi: $detectedText")

                    if (bpmCfg.detectedBpm != null && bpmCfg.confidence < 0.35f) {
                        Text(
                            "Keyakinan ritme rendah (trek ambien/sinkopasi). Gunakan BPM manual atau Tap Tempo agar snap ketukan akurat.",
                            style = MaterialTheme.typography.bodySmall,
                            color = AmberMeter
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = bpmText,
                            onValueChange = { bpmText = it },
                            label = { Text("BPM (20-400)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("bpm_manual_input")
                        )
                        Button(
                            onClick = {
                                bpmText.toFloatOrNull()?.let { v -> onSetManualBpm(v, true) }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = NeonCyan, contentColor = ObsidianBg),
                            modifier = Modifier.testTag("bpm_apply_button")
                        ) {
                            Text("Terapkan")
                        }
                        OutlinedButton(
                            onClick = onTapTempo,
                            border = BorderStroke(1.dp, ElectricViolet),
                            modifier = Modifier.testTag("bpm_tap_button")
                        ) {
                            Text("Ketuk", color = ElectricViolet)
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StudioChip("÷2 Half-Time", false, onClick = onHalfTime)
                        StudioChip("×2 Double-Time", false, onClick = onDoubleTime)
                        bpmCfg.detectedBpm?.let { det ->
                            StudioChip(
                                label = "Pakai Otomatis (${String.format(Locale.US, "%.1f", det)})",
                                selected = !bpmCfg.useManualOverride,
                                onClick = { onSetManualBpm(det, false) }
                            )
                        }
                    }
                }
            }
        }

        // Non-Destructive Audio DSP Processing
        item {
            val dsp = project.audioProcessing
            Surface(
                color = StudioSurfaceContainer,
                border = BorderStroke(1.dp, StudioOutline),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    StudioSectionHeader("DSP Audio Non-Destruktif", "Diterapkan live & saat ekspor; berkas asli tetap aman")

                    StudioSliderRow("Gain", String.format(Locale.US, "%+.1f dB", dsp.gainDb), dsp.gainDb, -18f..18f, { v ->
                        onUpdateAudioProcessing { it.copy(gainDb = v) }
                    })
                    StudioSliderRow("Fade In", "${dsp.fadeInMs} ms", dsp.fadeInMs.toFloat(), 0f..8000f, { v ->
                        onUpdateAudioProcessing { it.copy(fadeInMs = v.toLong()) }
                    })
                    StudioSliderRow("Fade Out", "${dsp.fadeOutMs} ms", dsp.fadeOutMs.toFloat(), 0f..8000f, { v ->
                        onUpdateAudioProcessing { it.copy(fadeOutMs = v.toLong()) }
                    })
                    StudioSliderRow("Filter High-Pass", "${dsp.highPassHz.toInt()} Hz", dsp.highPassHz, 20f..800f, { v ->
                        onUpdateAudioProcessing { it.copy(highPassHz = v) }
                    })
                    StudioSliderRow("Filter Low-Pass", "${dsp.lowPassHz.toInt()} Hz", dsp.lowPassHz, 1200f..20000f, { v ->
                        onUpdateAudioProcessing { it.copy(lowPassHz = v) }
                    })
                    StudioSliderRow("EQ Rendah (160Hz)", String.format(Locale.US, "%+.1f dB", dsp.eqLowDb), dsp.eqLowDb, -12f..12f, { v ->
                        onUpdateAudioProcessing { it.copy(eqLowDb = v) }
                    }, accentColor = ElectricViolet)
                    StudioSliderRow("EQ Tengah (1kHz)", String.format(Locale.US, "%+.1f dB", dsp.eqMidDb), dsp.eqMidDb, -12f..12f, { v ->
                        onUpdateAudioProcessing { it.copy(eqMidDb = v) }
                    }, accentColor = ElectricViolet)
                    StudioSliderRow("EQ Tinggi (6kHz)", String.format(Locale.US, "%+.1f dB", dsp.eqHighDb), dsp.eqHighDb, -12f..12f, { v ->
                        onUpdateAudioProcessing { it.copy(eqHighDb = v) }
                    }, accentColor = ElectricViolet)
                    StudioSliderRow("Keseimbangan Stereo", String.format(Locale.US, "%.2f", dsp.stereoBalance), dsp.stereoBalance, -1f..1f, { v ->
                        onUpdateAudioProcessing { it.copy(stereoBalance = v) }
                    })

                    Text("Normalisasi", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        NormalizeMode.entries.forEach { nm ->
                            StudioChip(nm.label, dsp.normalizeMode == nm) {
                                onUpdateAudioProcessing { it.copy(normalizeMode = nm) }
                            }
                        }
                    }
                }
            }
        }
    }
}
