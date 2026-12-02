package com.example.model

import java.util.UUID

data class StudioPreset(
    val id: String,
    val name: String,
    val category: String,
    val description: String,
    val accentHex: Long,
    val secondaryHex: Long,
    val buildLayers: () -> List<SceneLayer>,
    val buildMappings: (List<SceneLayer>) -> List<AudioMapping>
)

object PresetCatalog {

    val starterPresets: List<StudioPreset> = listOf(
        // Electronic / EDM
        createPreset(
            id = "edm_neon_pulse",
            name = "Neon Pulse",
            category = "Electronic / EDM",
            description = "Deep obsidian backdrop, 2.5D grid horizon, circular reactor spectrum, and beat-reactive particles.",
            accentHex = 0xFF00E5FF,
            secondaryHex = 0xFF9D4EDD,
            spectrum = SpectrumStyle.CIRCULAR,
            waveform = WaveformStyle.MIRRORED,
            geometric = GeometricStyle.REACTIVE_RINGS,
            particle = ParticleStyle.CIRCULAR_EMISSION,
            includeGrid = true,
            includeStarfield = true
        ),
        createPreset(
            id = "edm_radial_energy",
            name = "Radial Energy",
            category = "Electronic / EDM",
            description = "High-contrast radial bars synced to bass impact with expanding concentric rings.",
            accentHex = 0xFF38BDF8,
            secondaryHex = 0xFFF43F5E,
            spectrum = SpectrumStyle.RADIAL,
            waveform = WaveformStyle.CIRCULAR,
            geometric = GeometricStyle.EXPANDING_CIRCLES,
            particle = ParticleStyle.EXPLOSIVE_BEAT,
            includeGrid = false,
            includeStarfield = true
        ),
        createPreset(
            id = "edm_laser_tunnel",
            name = "Laser Tunnel",
            category = "Electronic / EDM",
            description = "2.5D perspective wireframe tunnel driven by sub-bass scale and treble sparks.",
            accentHex = 0xFF00E5FF,
            secondaryHex = 0xFF10B981,
            spectrum = SpectrumStyle.COLUMNS_25D,
            waveform = WaveformStyle.LINEAR,
            geometric = GeometricStyle.LASER_TUNNEL,
            particle = ParticleStyle.TRAILS,
            includeGrid = true,
            includeStarfield = false
        ),
        createPreset(
            id = "edm_electric_grid",
            name = "Electric Grid",
            category = "Electronic / EDM",
            description = "Segmented equalizer columns anchored over an animated neon wireframe deck.",
            accentHex = 0xFF22D3EE,
            secondaryHex = 0xFFA855F7,
            spectrum = SpectrumStyle.SEGMENTED_EQ,
            waveform = WaveformStyle.FILLED,
            geometric = GeometricStyle.FLOATING_CUBES_25D,
            particle = ParticleStyle.REACTIVE_FIELD,
            includeGrid = true,
            includeStarfield = true
        ),

        // Synthwave
        createPreset(
            id = "synth_horizon",
            name = "Synthwave Horizon",
            category = "Synthwave",
            description = "Magenta-cyan sunset gradient, perspective retro grid, and mirrored analog waveform.",
            accentHex = 0xFFFF2A85,
            secondaryHex = 0xFF00E5FF,
            spectrum = SpectrumStyle.MIRRORED_BARS,
            waveform = WaveformStyle.MIRRORED,
            geometric = GeometricStyle.REACTIVE_RINGS,
            particle = ParticleStyle.STAR_PARTICLES,
            includeGrid = true,
            includeStarfield = true
        ),
        createPreset(
            id = "synth_holographic",
            name = "Holographic Wave",
            category = "Synthwave",
            description = "Multi-line holographic ribbon waves suspended in 2.5D depth parallax.",
            accentHex = 0xFFC084FC,
            secondaryHex = 0xFF38BDF8,
            spectrum = SpectrumStyle.SMOOTH_CURVE,
            waveform = WaveformStyle.RIBBON,
            geometric = GeometricStyle.SPHERE_MESH_25D,
            particle = ParticleStyle.FLOATING_DUST,
            includeGrid = true,
            includeStarfield = false
        ),

        // Rock / Metal
        createPreset(
            id = "rock_aggressive",
            name = "Aggressive Waveform",
            category = "Rock / Metal",
            description = "Sharp crimson oscilloscope waveform with explosive beat embers and high-gain flash.",
            accentHex = 0xFFF43F5E,
            secondaryHex = 0xFFF59E0B,
            spectrum = SpectrumStyle.FREQUENCY_BLOCKS,
            waveform = WaveformStyle.OSCILLOSCOPE,
            geometric = GeometricStyle.ROTATING_POLYGONS,
            particle = ParticleStyle.EXPLOSIVE_BEAT,
            includeGrid = false,
            includeStarfield = false
        ),
        createPreset(
            id = "rock_energy_bursts",
            name = "Energy Bursts",
            category = "Rock / Metal",
            description = "High-energy vertical spectrum with rotating polygonal wireframe and light rays.",
            accentHex = 0xFFFB7185,
            secondaryHex = 0xFF9D4EDD,
            spectrum = SpectrumStyle.VERTICAL_BARS,
            waveform = WaveformStyle.MULTI_LINE,
            geometric = GeometricStyle.ROTATING_POLYGONS,
            particle = ParticleStyle.CIRCULAR_EMISSION,
            includeGrid = false,
            includeStarfield = true
        ),

        // Ambient
        createPreset(
            id = "ambient_cosmic",
            name = "Cosmic Particles",
            category = "Ambient",
            description = "Deep-space starfield, gentle orbiting constellation particles, and soft aurora waves.",
            accentHex = 0xFF38BDF8,
            secondaryHex = 0xFF818CF8,
            spectrum = SpectrumStyle.SMOOTH_CURVE,
            waveform = WaveformStyle.MULTI_LINE,
            geometric = GeometricStyle.SPHERE_MESH_25D,
            particle = ParticleStyle.CONNECTING,
            includeGrid = false,
            includeStarfield = true
        ),
        createPreset(
            id = "ambient_aurora",
            name = "Aurora Motion",
            category = "Ambient",
            description = "Layered atmospheric plasma curtains paired with expanding harmonic rings.",
            accentHex = 0xFF2DD4BF,
            secondaryHex = 0xFF8B5CF6,
            spectrum = SpectrumStyle.CIRCULAR,
            waveform = WaveformStyle.FILLED,
            geometric = GeometricStyle.EXPANDING_CIRCLES,
            particle = ParticleStyle.FLOATING_DUST,
            includeGrid = false,
            includeStarfield = true
        ),
        createPreset(
            id = "ambient_organic",
            name = "Organic Sound Field",
            category = "Ambient",
            description = "Restrained floating dust and smooth fluid waveform with subtle depth blur.",
            accentHex = 0xFF60A5FA,
            secondaryHex = 0xFF34D399,
            spectrum = SpectrumStyle.SMOOTH_CURVE,
            waveform = WaveformStyle.RIBBON,
            geometric = GeometricStyle.REACTIVE_RINGS,
            particle = ParticleStyle.ORBITING,
            includeGrid = false,
            includeStarfield = false
        ),
        createPreset(
            id = "ambient_deep_space",
            name = "Deep Space",
            category = "Ambient",
            description = "Slow parallax starfield with floating 2.5D wireframe cubes and atmospheric fog.",
            accentHex = 0xFF7DD3FC,
            secondaryHex = 0xFFA78BFA,
            spectrum = SpectrumStyle.RADIAL,
            waveform = WaveformStyle.CIRCULAR,
            geometric = GeometricStyle.FLOATING_CUBES_25D,
            particle = ParticleStyle.STAR_PARTICLES,
            includeGrid = false,
            includeStarfield = true
        ),

        // Hip-Hop / Trap
        createPreset(
            id = "trap_bass_impact",
            name = "Bass Impact",
            category = "Hip-Hop / Trap",
            description = "Sub-bass heavy radial bars, pulsating center typography, and beat-triggered light rays.",
            accentHex = 0xFF00E5FF,
            secondaryHex = 0xFFF59E0B,
            spectrum = SpectrumStyle.RADIAL,
            waveform = WaveformStyle.MIRRORED,
            geometric = GeometricStyle.REACTIVE_RINGS,
            particle = ParticleStyle.EXPLOSIVE_BEAT,
            includeGrid = true,
            includeStarfield = false
        ),
        createPreset(
            id = "trap_cyberpunk",
            name = "Cyberpunk City",
            category = "Hip-Hop / Trap",
            description = "2.5D equalizer columns, floating neon geometry, and crisp beat-synced titles.",
            accentHex = 0xFFE879F9,
            secondaryHex = 0xFF00E5FF,
            spectrum = SpectrumStyle.COLUMNS_25D,
            waveform = WaveformStyle.OSCILLOSCOPE,
            geometric = GeometricStyle.FLOATING_CUBES_25D,
            particle = ParticleStyle.TRAILS,
            includeGrid = true,
            includeStarfield = true
        ),

        // Minimal & 2.5D
        createPreset(
            id = "minimal_pulse",
            name = "Minimal Pulse",
            category = "Minimal",
            description = "Monochrome studio precision with a single crisp circular spectrum and clean typography.",
            accentHex = 0xFFF1F5F9,
            secondaryHex = 0xFF94A3B8,
            spectrum = SpectrumStyle.CIRCULAR,
            waveform = WaveformStyle.LINEAR,
            geometric = GeometricStyle.REACTIVE_RINGS,
            particle = ParticleStyle.FLOATING_DUST,
            includeGrid = false,
            includeStarfield = false
        ),
        createPreset(
            id = "abstract_25d_panels",
            name = "2.5D Floating Panels",
            category = "Minimal",
            description = "Multi-plane 2.5D depth composition separating atmospheric fog, spectrum, and foreground text.",
            accentHex = 0xFF00E5FF,
            secondaryHex = 0xFF9D4EDD,
            spectrum = SpectrumStyle.MIRRORED_BARS,
            waveform = WaveformStyle.RADIAL,
            geometric = GeometricStyle.SPHERE_MESH_25D,
            particle = ParticleStyle.ORBITING,
            includeGrid = true,
            includeStarfield = true
        )
    )

    private fun createPreset(
        id: String,
        name: String,
        category: String,
        description: String,
        accentHex: Long,
        secondaryHex: Long,
        spectrum: SpectrumStyle,
        waveform: WaveformStyle,
        geometric: GeometricStyle,
        particle: ParticleStyle,
        includeGrid: Boolean,
        includeStarfield: Boolean
    ): StudioPreset {
        return StudioPreset(
            id = id,
            name = name,
            category = category,
            description = description,
            accentHex = accentHex,
            secondaryHex = secondaryHex,
            buildLayers = {
                buildList {
                    add(
                        SceneLayer(
                            id = UUID.randomUUID().toString(),
                            name = "Obsidian Gradient Base",
                            category = LayerCategory.BACKGROUND,
                            type = LayerType.ANIMATED_GRADIENT,
                            zDepth = -0.95f,
                            parallaxFactor = 0.1f,
                            style = LayerStyleConfig(
                                primaryColorHex = 0xFF0A0B10,
                                secondaryColorHex = secondaryHex,
                                tertiaryColorHex = 0xFF12141E,
                                speed = 0.4f
                            )
                        )
                    )
                    add(
                        SceneLayer(
                            id = UUID.randomUUID().toString(),
                            name = "Aurora Plasma",
                            category = LayerCategory.BACKGROUND,
                            type = LayerType.PROCEDURAL_PLASMA,
                            opacity = 0.45f,
                            blendMode = LayerBlendMode.SCREEN,
                            zDepth = -0.8f,
                            parallaxFactor = 0.2f,
                            style = LayerStyleConfig(
                                primaryColorHex = accentHex,
                                secondaryColorHex = secondaryHex,
                                density = 0.55f,
                                speed = 0.6f
                            )
                        )
                    )
                    if (includeStarfield) {
                        add(
                            SceneLayer(
                                id = UUID.randomUUID().toString(),
                                name = "Deep Starfield",
                                category = LayerCategory.BACKGROUND,
                                type = LayerType.PROCEDURAL_STARFIELD,
                                opacity = 0.75f,
                                zDepth = -0.65f,
                                parallaxFactor = 0.35f,
                                style = LayerStyleConfig(
                                    primaryColorHex = 0xFFE2E8F0,
                                    secondaryColorHex = accentHex,
                                    density = 0.65f,
                                    speed = 0.8f
                                )
                            )
                        )
                    }
                    if (includeGrid) {
                        add(
                            SceneLayer(
                                id = UUID.randomUUID().toString(),
                                name = "2.5D Perspective Grid",
                                category = LayerCategory.BACKGROUND,
                                type = LayerType.PROCEDURAL_GRID,
                                opacity = 0.55f,
                                blendMode = LayerBlendMode.ADD,
                                zDepth = -0.45f,
                                parallaxFactor = 0.55f,
                                style = LayerStyleConfig(
                                    primaryColorHex = secondaryHex,
                                    secondaryColorHex = accentHex,
                                    density = 0.6f,
                                    speed = 1.0f
                                )
                            )
                        )
                    }
                    val geomLayer = SceneLayer(
                        id = UUID.randomUUID().toString(),
                        name = geometric.label,
                        category = LayerCategory.MIDDLE,
                        type = LayerType.GEOMETRIC,
                        opacity = 0.85f,
                        blendMode = LayerBlendMode.ADD,
                        zDepth = -0.15f,
                        parallaxFactor = 0.75f,
                        style = LayerStyleConfig(
                            primaryColorHex = secondaryHex,
                            secondaryColorHex = accentHex,
                            geometricStyle = geometric,
                            strokeWidthDp = 2.5f,
                            glowIntensity = 0.75f
                        )
                    )
                    add(geomLayer)

                    val specLayer = SceneLayer(
                        id = UUID.randomUUID().toString(),
                        name = spectrum.label,
                        category = LayerCategory.MIDDLE,
                        type = LayerType.SPECTRUM,
                        opacity = 0.95f,
                        blendMode = LayerBlendMode.ADD,
                        zDepth = 0.05f,
                        parallaxFactor = 0.9f,
                        style = LayerStyleConfig(
                            primaryColorHex = accentHex,
                            secondaryColorHex = secondaryHex,
                            spectrumStyle = spectrum,
                            density = 0.75f,
                            strokeWidthDp = 3f,
                            glowIntensity = 0.8f
                        )
                    )
                    add(specLayer)

                    val waveLayer = SceneLayer(
                        id = UUID.randomUUID().toString(),
                        name = waveform.label,
                        category = LayerCategory.MIDDLE,
                        type = LayerType.WAVEFORM,
                        opacity = 0.88f,
                        zDepth = 0.2f,
                        parallaxFactor = 1.0f,
                        transform = LayerTransform(x = 0.5f, y = 0.78f, scaleX = 0.85f, scaleY = 0.65f),
                        style = LayerStyleConfig(
                            primaryColorHex = accentHex,
                            secondaryColorHex = 0xFFFFFFFF,
                            waveformStyle = waveform,
                            strokeWidthDp = 2.5f,
                            glowIntensity = 0.65f
                        )
                    )
                    add(waveLayer)

                    val particleLayer = SceneLayer(
                        id = UUID.randomUUID().toString(),
                        name = particle.label,
                        category = LayerCategory.FOREGROUND,
                        type = LayerType.PARTICLES,
                        opacity = 0.85f,
                        blendMode = LayerBlendMode.ADD,
                        zDepth = 0.45f,
                        parallaxFactor = 1.15f,
                        style = LayerStyleConfig(
                            primaryColorHex = accentHex,
                            secondaryColorHex = secondaryHex,
                            particleStyle = particle,
                            density = 0.65f,
                            speed = 1.1f
                        )
                    )
                    add(particleLayer)

                    add(
                        SceneLayer(
                            id = UUID.randomUUID().toString(),
                            name = "Atmospheric Light Rays",
                            category = LayerCategory.FOREGROUND,
                            type = LayerType.ATMOSPHERIC,
                            opacity = 0.38f,
                            blendMode = LayerBlendMode.ADD,
                            zDepth = 0.65f,
                            parallaxFactor = 1.25f,
                            style = LayerStyleConfig(
                                primaryColorHex = accentHex,
                                secondaryColorHex = secondaryHex,
                                atmosphericStyle = AtmosphericStyle.LIGHT_RAYS
                            )
                        )
                    )
                    add(
                        SceneLayer(
                            id = UUID.randomUUID().toString(),
                            name = "Track Title",
                            category = LayerCategory.FOREGROUND,
                            type = LayerType.TYPOGRAPHY,
                            opacity = 0.95f,
                            zDepth = 0.8f,
                            parallaxFactor = 1.3f,
                            transform = LayerTransform(x = 0.5f, y = 0.16f, scaleX = 1f, scaleY = 1f),
                            style = LayerStyleConfig(
                                primaryColorHex = 0xFFF1F5F9,
                                secondaryColorHex = accentHex,
                                typographyStyle = TypographyStyle.BEAT_BOUNCE,
                                textContent = name.uppercase(),
                                fontSizeSp = 28f,
                                glowIntensity = 0.55f
                            )
                        )
                    )
                }
            },
            buildMappings = { layers ->
                val geom = layers.firstOrNull { it.type == LayerType.GEOMETRIC }
                val spec = layers.firstOrNull { it.type == LayerType.SPECTRUM }
                val wave = layers.firstOrNull { it.type == LayerType.WAVEFORM }
                val parts = layers.firstOrNull { it.type == LayerType.PARTICLES }
                val atmo = layers.firstOrNull { it.type == LayerType.ATMOSPHERIC }
                val typo = layers.firstOrNull { it.type == LayerType.TYPOGRAPHY }
                buildList {
                    geom?.let {
                        add(
                            AudioMapping(
                                name = "Sub-Bass Scale",
                                source = AudioSignalSource.SUB_BASS,
                                targetLayerId = it.id,
                                targetProperty = VisualTargetProperty.SCALE,
                                minValue = 0.88f,
                                maxValue = 1.32f,
                                sensitivity = 1.25f,
                                curve = ResponseCurveType.EXPONENTIAL
                            )
                        )
                    }
                    spec?.let {
                        add(
                            AudioMapping(
                                name = "Bass Spectrum Boost",
                                source = AudioSignalSource.BASS,
                                targetLayerId = it.id,
                                targetProperty = VisualTargetProperty.SPECTRUM_HEIGHT,
                                minValue = 0.75f,
                                maxValue = 1.45f,
                                sensitivity = 1.2f
                            )
                        )
                    }
                    wave?.let {
                        add(
                            AudioMapping(
                                name = "Mid Wave Amplitude",
                                source = AudioSignalSource.MID,
                                targetLayerId = it.id,
                                targetProperty = VisualTargetProperty.WAVE_AMPLITUDE,
                                minValue = 0.7f,
                                maxValue = 1.55f,
                                sensitivity = 1.15f
                            )
                        )
                    }
                    parts?.let {
                        add(
                            AudioMapping(
                                name = "Treble Particle Velocity",
                                source = AudioSignalSource.TREBLE,
                                targetLayerId = it.id,
                                targetProperty = VisualTargetProperty.PARTICLE_SPEED,
                                minValue = 0.7f,
                                maxValue = 2.2f,
                                sensitivity = 1.35f
                            )
                        )
                    }
                    atmo?.let {
                        add(
                            AudioMapping(
                                name = "Beat Flash Glow",
                                source = AudioSignalSource.BEAT_EVENT,
                                targetLayerId = it.id,
                                targetProperty = VisualTargetProperty.OPACITY,
                                minValue = 0.18f,
                                maxValue = 0.78f,
                                attackMs = 10f,
                                releaseMs = 220f,
                                curve = ResponseCurveType.EXPONENTIAL
                            )
                        )
                    }
                    typo?.let {
                        add(
                            AudioMapping(
                                name = "Beat Text Impact",
                                source = AudioSignalSource.BEAT_STRENGTH,
                                targetLayerId = it.id,
                                targetProperty = VisualTargetProperty.SCALE,
                                minValue = 0.98f,
                                maxValue = 1.14f,
                                attackMs = 15f,
                                releaseMs = 180f
                            )
                        )
                    }
                }
            }
        )
    }

    fun createProjectFromPreset(preset: StudioPreset, projectName: String = preset.name): ProjectDocument {
        val layers = preset.buildLayers()
        val mappings = preset.buildMappings(layers)
        return ProjectDocument(
            name = projectName,
            presetName = preset.name,
            layers = layers,
            mappings = mappings
        )
    }
}
