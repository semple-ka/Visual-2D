package com.example.ui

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.model.AtmosphericStyle
import com.example.model.AudioMapping
import com.example.model.AudioSignalSource
import com.example.model.BackgroundKind
import com.example.model.GeometricStyle
import com.example.model.KeyframeEasing
import com.example.model.KeyframeProperty
import com.example.model.LayerBlendMode
import com.example.model.LayerType
import com.example.model.ParticleStyle
import com.example.model.ProjectDocument
import com.example.model.ResponseCurveType
import com.example.model.SceneLayer
import com.example.model.SpectrumStyle
import com.example.model.TemplateConfig
import com.example.model.TemplateVariantId
import com.example.model.TypographyFont
import com.example.model.TypographyStyle
import com.example.model.VisualTargetProperty
import com.example.model.VisualTemplateId
import com.example.model.WaveformStyle
import com.example.renderer.CompositionRenderer
import com.example.ui.theme.ClipCoral
import com.example.ui.theme.ElectricViolet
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
fun InspectorPanel(
    project: ProjectDocument,
    selectedLayerId: String?,
    onUpdateLayer: (String, (SceneLayer) -> SceneLayer) -> Unit,
    onUpdateLayerLive: (String, (SceneLayer) -> SceneLayer) -> Unit = onUpdateLayer,
    onAddKeyframe: (String, KeyframeProperty, KeyframeEasing) -> Unit,
    onRemoveKeyframe: (String, String) -> Unit,
    onAddMapping: (String) -> Unit,
    onAddCustomMapping: (
        layerId: String,
        name: String,
        source: AudioSignalSource,
        targetProperty: VisualTargetProperty,
        minValue: Float,
        maxValue: Float
    ) -> Unit = { lid, _, _, _, _, _ -> onAddMapping(lid) },
    onUpdateMapping: (String, (AudioMapping) -> AudioMapping) -> Unit,
    onRemoveMapping: (String) -> Unit,
    onUpdateTemplateConfig: ((TemplateConfig) -> TemplateConfig) -> Unit = {},
    onOpenTemplatePicker: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    if (selectedLayerId == CompositionRenderer.TEMPLATE_HIT_ID && project.templateConfig.templateId != VisualTemplateId.NONE) {
        val tc = project.templateConfig
        LazyColumn(
            modifier = modifier
                .fillMaxSize()
                .background(StudioSurface),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Surface(
                    color = StudioSurfaceContainer,
                    border = BorderStroke(1.dp, NeonCyan.copy(alpha = 0.55f)),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        StudioSectionHeader(
                            title = "Inspektor Template Visual",
                            subtitle = "${tc.templateId.label} · ${tc.variantId.label}"
                        )
                        Text("Varian Warna", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            TemplateVariantId.entries.forEach { v ->
                                StudioChip(v.label, tc.variantId == v, accentColor = ElectricViolet) {
                                    onUpdateTemplateConfig { it.copy(variantId = v) }
                                }
                            }
                        }
                        StudioSliderRow("Posisi X", "${(tc.posX * 100).toInt()}%", tc.posX, 0.15f..0.85f, { v ->
                            onUpdateTemplateConfig { it.copy(posX = v) }
                        })
                        StudioSliderRow("Posisi Y", "${(tc.posY * 100).toInt()}%", tc.posY, 0.15f..0.85f, { v ->
                            onUpdateTemplateConfig { it.copy(posY = v) }
                        })
                        StudioSliderRow("Skala Template", String.format(Locale.US, "%.2fx", tc.scale), tc.scale, 0.5f..2.0f, { v ->
                            onUpdateTemplateConfig { it.copy(scale = v) }
                        }, accentColor = ElectricViolet)

                        Text("Jenis Latar", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            BackgroundKind.entries.forEach { bg ->
                                StudioChip(bg.label, tc.backgroundKind == bg) {
                                    onUpdateTemplateConfig { it.copy(backgroundKind = bg) }
                                }
                            }
                        }
                        StudioSliderRow("Redup Latar (Dim)", "${(tc.bgDimPercent * 100).toInt()}%", tc.bgDimPercent, 0f..0.80f, { d ->
                            onUpdateTemplateConfig { it.copy(bgDimPercent = d) }
                        })
                        if (tc.templateId == VisualTemplateId.T3_LINE_DISCS) {
                            StudioSliderRow("Kecepatan String-Art", String.format(Locale.US, "%.2f/dtk", tc.stringArtKSpeed), tc.stringArtKSpeed, 0.05f..0.45f, { k ->
                                onUpdateTemplateConfig { it.copy(stringArtKSpeed = k) }
                            })
                        }
                        Button(
                            onClick = onOpenTemplatePicker,
                            colors = ButtonDefaults.buttonColors(containerColor = NeonCyan, contentColor = ObsidianBg),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Buka Pemilih Template (4×5)")
                        }
                    }
                }
            }
        }
        return
    }

    val layer = remember(project.layers, selectedLayerId) {
        project.layers.firstOrNull { it.id == selectedLayerId }
    }
    if (layer == null) {
        Column(
            modifier = modifier
                .fillMaxSize()
                .background(StudioSurface)
                .padding(16.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("Pilih layer atau template di kanvas, tab Layer, atau Linimasa untuk mengubah teks, font, warna, transformasi, keyframe, dan pemetaan audio.", color = TextSecondary, style = MaterialTheme.typography.bodyMedium)
        }
        return
    }

    val layerMappings = remember(project.mappings, layer.id) {
        project.mappings.filter { it.targetLayerId == layer.id }
    }
    val primaryAudio = remember(project.assets, project.primaryAudioAssetId) {
        project.assets.firstOrNull { it.id == project.primaryAudioAssetId }
    }
    var selectedEasing by remember { mutableStateOf(KeyframeEasing.EASE_IN_OUT) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(StudioSurface),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Dedicated Text / Title Editor at top when TYPOGRAPHY is selected
        if (layer.type == LayerType.TYPOGRAPHY) {
            item {
                Surface(
                    color = StudioSurfaceContainer,
                    border = BorderStroke(1.dp, NeonCyan.copy(alpha = 0.55f)),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        StudioSectionHeader(
                            title = "Editor Teks / Judul",
                            subtitle = "Ubah teks, font, ukuran, warna & reaksi ketukan",
                            trailing = if (primaryAudio != null) {
                                {
                                    StudioChip(
                                        label = "Pakai Judul Lagu",
                                        selected = false,
                                        onClick = {
                                            val title = primaryAudio.displayName.substringBeforeLast('.')
                                            onUpdateLayer(layer.id) { it.copy(style = it.style.copy(textContent = title)) }
                                        }
                                    )
                                }
                            } else null
                        )

                        OutlinedTextField(
                            value = layer.style.textContent,
                            onValueChange = { txt ->
                                onUpdateLayerLive(layer.id) { it.copy(style = it.style.copy(textContent = txt)) }
                            },
                            label = { Text("Teks Tampilan (Judul / Subjudul)") },
                            maxLines = 3,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("typography_text_input")
                        )

                        Text("Jenis Font", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            TypographyFont.entries.forEach { font ->
                                StudioChip(
                                    label = font.label,
                                    selected = layer.style.fontFamily == font,
                                    accentColor = ElectricViolet,
                                    onClick = {
                                        onUpdateLayer(layer.id) { it.copy(style = it.style.copy(fontFamily = font)) }
                                    },
                                    modifier = Modifier.testTag("typography_font_${font.name}")
                                )
                            }
                        }

                        StudioSliderRow(
                            label = "Ukuran Font",
                            valueText = "${layer.style.fontSizeSp.toInt()} sp",
                            value = layer.style.fontSizeSp,
                            valueRange = 12f..96f,
                            onValueChange = { v ->
                                onUpdateLayer(layer.id) { it.copy(style = it.style.copy(fontSizeSp = v)) }
                            }
                        )

                        ColorSwatchPickerRow("Warna Teks", layer.style.primaryColorHex) { hex ->
                            onUpdateLayer(layer.id) { it.copy(style = it.style.copy(primaryColorHex = hex)) }
                        }
                        ColorSwatchPickerRow("Warna Pendar / Bayangan", layer.style.secondaryColorHex) { hex ->
                            onUpdateLayer(layer.id) { it.copy(style = it.style.copy(secondaryColorHex = hex)) }
                        }

                        Text("Gaya Gerak Tipografi", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            TypographyStyle.entries.forEach { ts ->
                                StudioChip(ts.label, layer.style.typographyStyle == ts) {
                                    onUpdateLayer(layer.id) { it.copy(style = it.style.copy(typographyStyle = ts)) }
                                }
                            }
                        }

                        Text("Preset Reaktif Audio Cepat", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                        val hasBeatScale = layerMappings.any {
                            it.enabled && it.targetProperty == VisualTargetProperty.SCALE &&
                                (it.source == AudioSignalSource.BEAT_STRENGTH || it.source == AudioSignalSource.BEAT_EVENT)
                        }
                        val hasBassGlow = layerMappings.any {
                            it.enabled && it.targetProperty == VisualTargetProperty.GLOW && it.source == AudioSignalSource.BASS
                        }
                        val hasRmsOpacity = layerMappings.any {
                            it.enabled && it.targetProperty == VisualTargetProperty.OPACITY && it.source == AudioSignalSource.RMS
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            StudioChip(
                                label = "Skala saat Ketukan",
                                selected = hasBeatScale,
                                accentColor = NeonCyan,
                                onClick = {
                                    onAddCustomMapping(
                                        layer.id,
                                        "Skala Teks Ketukan",
                                        AudioSignalSource.BEAT_STRENGTH,
                                        VisualTargetProperty.SCALE,
                                        0.96f,
                                        1.22f
                                    )
                                },
                                modifier = Modifier.testTag("text_preset_beat_scale")
                            )
                            StudioChip(
                                label = "Pendar saat Bass",
                                selected = hasBassGlow,
                                accentColor = ElectricViolet,
                                onClick = {
                                    onAddCustomMapping(
                                        layer.id,
                                        "Pendar Teks Bass",
                                        AudioSignalSource.BASS,
                                        VisualTargetProperty.GLOW,
                                        0.25f,
                                        1.45f
                                    )
                                },
                                modifier = Modifier.testTag("text_preset_bass_glow")
                            )
                            StudioChip(
                                label = "Denyut Opasitas",
                                selected = hasRmsOpacity,
                                accentColor = NeonCyan,
                                onClick = {
                                    onAddCustomMapping(
                                        layer.id,
                                        "Opasitas Teks RMS",
                                        AudioSignalSource.RMS,
                                        VisualTargetProperty.OPACITY,
                                        0.65f,
                                        1.0f
                                    )
                                },
                                modifier = Modifier.testTag("text_preset_rms_opacity")
                            )
                        }
                    }
                }
            }
        }

        // Layer Identity & Transform
        item {
            Surface(
                color = StudioSurfaceContainer,
                border = BorderStroke(1.dp, StudioOutline),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    StudioSectionHeader("Transformasi & Kedalaman 2.5D", "${layer.name} (${layer.type.label})")

                    StudioSliderRow("Opasitas", "${(layer.opacity * 100).toInt()}%", layer.opacity, 0f..1f, { v ->
                        onUpdateLayer(layer.id) { it.copy(opacity = v) }
                    })
                    StudioSliderRow("Kedalaman Z", String.format(Locale.US, "%.2f", layer.zDepth), layer.zDepth, -1f..1f, { v ->
                        onUpdateLayer(layer.id) { it.copy(zDepth = v) }
                    }, accentColor = ElectricViolet)
                    StudioSliderRow("Paralaks", String.format(Locale.US, "%.2f", layer.parallaxFactor), layer.parallaxFactor, 0f..1.5f, { v ->
                        onUpdateLayer(layer.id) { it.copy(parallaxFactor = v) }
                    })
                    StudioSliderRow("Posisi X", "${(layer.transform.x * 100).toInt()}%", layer.transform.x, 0f..1f, { v ->
                        onUpdateLayer(layer.id) { it.copy(transform = it.transform.copy(x = v)) }
                    })
                    StudioSliderRow("Posisi Y", "${(layer.transform.y * 100).toInt()}%", layer.transform.y, 0f..1f, { v ->
                        onUpdateLayer(layer.id) { it.copy(transform = it.transform.copy(y = v)) }
                    })
                    StudioSliderRow("Skala", String.format(Locale.US, "%.2fx", layer.transform.scaleX), layer.transform.scaleX, 0.2f..3f, { v ->
                        onUpdateLayer(layer.id) { it.copy(transform = it.transform.copy(scaleX = v, scaleY = v)) }
                    })
                    StudioSliderRow("Rotasi", "${layer.transform.rotationDeg.toInt()}°", layer.transform.rotationDeg, -180f..180f, { v ->
                        onUpdateLayer(layer.id) { it.copy(transform = it.transform.copy(rotationDeg = v)) }
                    })

                    Text("Mode Campuran (Blend)", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        LayerBlendMode.entries.forEach { bm ->
                            StudioChip(
                                label = bm.label,
                                selected = layer.blendMode == bm,
                                onClick = { onUpdateLayer(layer.id) { it.copy(blendMode = bm) } }
                            )
                        }
                    }
                }
            }
        }

        // Visual Style & Colors
        item {
            Surface(
                color = StudioSurfaceContainer,
                border = BorderStroke(1.dp, StudioOutline),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    StudioSectionHeader("Tampilan & Gaya", "Ubah warna, pendar & mode objek")

                    if (layer.type != LayerType.TYPOGRAPHY) {
                        ColorSwatchPickerRow("Warna Utama", layer.style.primaryColorHex) { hex ->
                            onUpdateLayer(layer.id) { it.copy(style = it.style.copy(primaryColorHex = hex)) }
                        }
                        ColorSwatchPickerRow("Warna Sekunder", layer.style.secondaryColorHex) { hex ->
                            onUpdateLayer(layer.id) { it.copy(style = it.style.copy(secondaryColorHex = hex)) }
                        }
                    }

                    // Contextual style pickers per layer family
                    when (layer.type) {
                        LayerType.WAVEFORM -> {
                            Text("Gaya Gelombang", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                WaveformStyle.entries.forEach { ws ->
                                    StudioChip(ws.label, layer.style.waveformStyle == ws) {
                                        onUpdateLayer(layer.id) { it.copy(style = it.style.copy(waveformStyle = ws)) }
                                    }
                                }
                            }
                        }
                        LayerType.SPECTRUM -> {
                            Text("Gaya Spektrum", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                SpectrumStyle.entries.forEach { ss ->
                                    StudioChip(ss.label, layer.style.spectrumStyle == ss) {
                                        onUpdateLayer(layer.id) { it.copy(style = it.style.copy(spectrumStyle = ss)) }
                                    }
                                }
                            }
                        }
                        LayerType.PARTICLES -> {
                            Text("Perilaku Partikel", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                ParticleStyle.entries.forEach { ps ->
                                    StudioChip(ps.label, layer.style.particleStyle == ps) {
                                        onUpdateLayer(layer.id) { it.copy(style = it.style.copy(particleStyle = ps)) }
                                    }
                                }
                            }
                        }
                        LayerType.GEOMETRIC -> {
                            Text("Objek Geometrik", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                GeometricStyle.entries.forEach { gs ->
                                    StudioChip(gs.label, layer.style.geometricStyle == gs) {
                                        onUpdateLayer(layer.id) { it.copy(style = it.style.copy(geometricStyle = gs)) }
                                    }
                                }
                            }
                        }
                        LayerType.ATMOSPHERIC -> {
                            Text("Efek Atmosfer", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                AtmosphericStyle.entries.forEach { ats ->
                                    StudioChip(ats.label, layer.style.atmosphericStyle == ats) {
                                        onUpdateLayer(layer.id) { it.copy(style = it.style.copy(atmosphericStyle = ats)) }
                                    }
                                }
                            }
                        }
                        LayerType.TYPOGRAPHY -> Unit
                        LayerType.IMAGE, LayerType.VIDEO, LayerType.ALBUM_ART -> {
                            StudioSliderRow("Kecerahan", String.format(Locale.US, "%.2f", layer.style.brightness), layer.style.brightness, -0.6f..0.6f, { v ->
                                onUpdateLayer(layer.id) { it.copy(style = it.style.copy(brightness = v)) }
                            })
                            StudioSliderRow("Kontras", String.format(Locale.US, "%.2f", layer.style.contrast), layer.style.contrast, 0.4f..1.8f, { v ->
                                onUpdateLayer(layer.id) { it.copy(style = it.style.copy(contrast = v)) }
                            })
                            StudioSliderRow("Saturasi", String.format(Locale.US, "%.2f", layer.style.saturation), layer.style.saturation, 0f..2f, { v ->
                                onUpdateLayer(layer.id) { it.copy(style = it.style.copy(saturation = v)) }
                            })
                            if (layer.type == LayerType.VIDEO) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Ulang Latar Video", style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                                    Switch(
                                        checked = layer.loopMedia,
                                        onCheckedChange = { lp -> onUpdateLayer(layer.id) { it.copy(loopMedia = lp) } }
                                    )
                                }
                            }
                        }
                        else -> Unit
                    }

                    StudioSliderRow("Kepadatan / Detail", "${(layer.style.density * 100).toInt()}%", layer.style.density, 0.1f..1f, { v ->
                        onUpdateLayer(layer.id) { it.copy(style = it.style.copy(density = v)) }
                    })
                    StudioSliderRow("Intensitas Pendar", "${(layer.style.glowIntensity * 100).toInt()}%", layer.style.glowIntensity, 0f..1.5f, { v ->
                        onUpdateLayer(layer.id) { it.copy(style = it.style.copy(glowIntensity = v)) }
                    })
                    StudioSliderRow("Kecepatan Gerak", String.format(Locale.US, "%.2fx", layer.style.speed), layer.style.speed, 0.1f..3f, { v ->
                        onUpdateLayer(layer.id) { it.copy(style = it.style.copy(speed = v)) }
                    })
                    StudioSliderRow("Ketebalan Garis", String.format(Locale.US, "%.1f dp", layer.style.strokeWidthDp), layer.style.strokeWidthDp, 1f..10f, { v ->
                        onUpdateLayer(layer.id) { it.copy(style = it.style.copy(strokeWidthDp = v)) }
                    })
                }
            }
        }

        // Keyframe Controls
        item {
            Surface(
                color = StudioSurfaceContainer,
                border = BorderStroke(1.dp, StudioOutline),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    StudioSectionHeader("Keyframe (${layer.keyframes.size})", "Animasikan properti di sepanjang linimasa")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        KeyframeEasing.entries.forEach { easing ->
                            StudioChip(easing.label, selectedEasing == easing, accentColor = ElectricViolet) {
                                selectedEasing = easing
                            }
                        }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        KeyframeProperty.entries.forEach { prop ->
                            StudioChip(
                                label = "+ ${prop.label}",
                                selected = false,
                                onClick = { onAddKeyframe(layer.id, prop, selectedEasing) }
                            )
                        }
                    }
                    layer.keyframes.forEach { kf ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "${formatTimecodeMs(kf.timeMs)} · ${kf.property.label} = ${String.format(Locale.US, "%.2f", kf.value)} (${kf.easing.label})",
                                style = MonoReadoutStyle,
                                color = TextSecondary
                            )
                            IconButton(onClick = { onRemoveKeyframe(layer.id, kf.id) }) {
                                Icon(Icons.Default.DeleteOutline, contentDescription = "Hapus Keyframe", tint = ClipCoral, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }

        // Audio-Reactive Mapping System
        item {
            Surface(
                color = StudioSurfaceContainer,
                border = BorderStroke(1.dp, StudioOutline),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    StudioSectionHeader(
                        title = "Pemetaan Reaktif Audio (${layerMappings.size})",
                        subtitle = "Hubungkan pita FFT, RMS, fluks & ketukan ke parameter layer",
                        trailing = {
                            StudioChip(
                                label = "+ Pemetaan",
                                selected = true,
                                onClick = { onAddMapping(layer.id) },
                                modifier = Modifier.testTag("add_mapping_button")
                            )
                        }
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Reaktivitas Audio Layer", style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                        Switch(
                            checked = layer.style.audioReactivityEnabled,
                            onCheckedChange = { en ->
                                onUpdateLayer(layer.id) { it.copy(style = it.style.copy(audioReactivityEnabled = en)) }
                            }
                        )
                    }

                    if (layerMappings.isEmpty()) {
                        Text("Belum ada pemetaan pada layer ini. Ketuk + Pemetaan untuk menghubungkan bass, treble, atau pemicu ketukan.", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                    } else {
                        layerMappings.forEach { mapping ->
                            MappingEditorCard(
                                mapping = mapping,
                                onUpdate = { transform -> onUpdateMapping(mapping.id, transform) },
                                onDelete = { onRemoveMapping(mapping.id) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MappingEditorCard(
    mapping: AudioMapping,
    onUpdate: ((AudioMapping) -> AudioMapping) -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        color = StudioSurface,
        border = BorderStroke(1.dp, if (mapping.enabled) ElectricViolet.copy(alpha = 0.6f) else StudioOutline),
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
                    "${mapping.source.label} -> ${mapping.targetProperty.label}",
                    style = MaterialTheme.typography.titleSmall,
                    color = NeonCyan,
                    modifier = Modifier.weight(1f)
                )
                Switch(
                    checked = mapping.enabled,
                    onCheckedChange = { en -> onUpdate { it.copy(enabled = en) } }
                )
                IconButton(onClick = onDelete) {
                    Icon(Icons.Default.DeleteOutline, contentDescription = "Hapus Pemetaan", tint = ClipCoral, modifier = Modifier.size(18.dp))
                }
            }

            Text("Sumber Audio", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(
                    AudioSignalSource.SUB_BASS, AudioSignalSource.BASS, AudioSignalSource.MID,
                    AudioSignalSource.TREBLE, AudioSignalSource.AIR, AudioSignalSource.RMS,
                    AudioSignalSource.BEAT_EVENT, AudioSignalSource.BEAT_STRENGTH, AudioSignalSource.SPECTRAL_FLUX
                ).forEach { src ->
                    StudioChip(src.label, mapping.source == src) {
                        onUpdate { it.copy(source = src) }
                    }
                }
            }

            Text("Properti Target", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(
                    VisualTargetProperty.SCALE, VisualTargetProperty.OPACITY, VisualTargetProperty.GLOW,
                    VisualTargetProperty.SPECTRUM_HEIGHT, VisualTargetProperty.WAVE_AMPLITUDE,
                    VisualTargetProperty.PARTICLE_SPEED, VisualTargetProperty.ROTATION,
                    VisualTargetProperty.RING_RADIUS, VisualTargetProperty.CAMERA_ZOOM
                ).forEach { prop ->
                    StudioChip(prop.label, mapping.targetProperty == prop, accentColor = ElectricViolet) {
                        onUpdate { it.copy(targetProperty = prop) }
                    }
                }
            }

            StudioSliderRow("Nilai Minimum", String.format(Locale.US, "%.2f", mapping.minValue), mapping.minValue, 0f..2f, { v ->
                onUpdate { it.copy(minValue = v) }
            })
            StudioSliderRow("Nilai Maksimum", String.format(Locale.US, "%.2f", mapping.maxValue), mapping.maxValue, 0.1f..3f, { v ->
                onUpdate { it.copy(maxValue = v) }
            })
            StudioSliderRow("Sensitivitas", String.format(Locale.US, "%.2fx", mapping.sensitivity), mapping.sensitivity, 0.2f..3f, { v ->
                onUpdate { it.copy(sensitivity = v) }
            })
            StudioSliderRow("Ambang / Zona Mati", String.format(Locale.US, "%.2f", mapping.threshold), mapping.threshold, 0f..0.6f, { v ->
                onUpdate { it.copy(threshold = v, deadZone = v * 0.6f) }
            })
            StudioSliderRow("Kehalusan Release", "${mapping.releaseMs.toInt()} ms", mapping.releaseMs, 20f..600f, { v ->
                onUpdate { it.copy(releaseMs = v) }
            })

            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                ResponseCurveType.entries.forEach { curve ->
                    StudioChip(curve.label, mapping.curve == curve) {
                        onUpdate { it.copy(curve = curve) }
                    }
                }
                StudioChip(
                    label = if (mapping.inverted) "Terbalik" else "Normal",
                    selected = mapping.inverted,
                    accentColor = ElectricViolet,
                    onClick = { onUpdate { it.copy(inverted = !it.inverted) } }
                )
            }
        }
    }
}
