package com.example.model

import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
enum class AssetType { AUDIO, VIDEO, IMAGE }

@Serializable
enum class AspectRatioPreset(
    val label: String,
    val ratioW: Int,
    val ratioH: Int
) {
    RATIO_16_9("16:9", 16, 9),
    RATIO_9_16("9:16", 9, 16),
    RATIO_1_1("1:1", 1, 1),
    RATIO_4_5("4:5", 4, 5),
    RATIO_4_3("4:3", 4, 3),
    RATIO_3_2("3:2", 3, 2),
    RATIO_21_9("21:9", 21, 9),
    CUSTOM("Kustom", 16, 9)
}

@Serializable
enum class ResolutionPreset(
    val label: String,
    val shortSidePx: Int
) {
    P480("480p SD", 480),
    P720("720p HD", 720),
    P1080("1080p FHD", 1080),
    P1440("1440p QHD", 1440),
    P2160_4K("2160p 4K", 2160),
    CUSTOM("Kustom", 1080)
}

@Serializable
enum class SafeGuideMode(val label: String) {
    NONE("Mati"),
    TITLE_ACTION("Judul / Aksi"),
    YOUTUBE_SHORTS("Shorts / Reels"),
    TIKTOK("Area Aman TikTok")
}

@Serializable
enum class PerformanceMode(val label: String, val previewScale: Float, val particleMultiplier: Float) {
    PERFORMANCE("Performa", 0.55f, 0.5f),
    BALANCED("Seimbang", 0.8f, 0.85f),
    QUALITY("Kualitas", 1.0f, 1.0f)
}

@Serializable
enum class LayerCategory(val label: String) {
    BACKGROUND("Latar"),
    MIDDLE("Tengah"),
    FOREGROUND("Depan")
}

@Serializable
enum class LayerType(val label: String, val defaultCategory: LayerCategory) {
    SOLID_COLOR("Warna Solid", LayerCategory.BACKGROUND),
    GRADIENT("Gradien", LayerCategory.BACKGROUND),
    ANIMATED_GRADIENT("Gradien Animasi", LayerCategory.BACKGROUND),
    IMAGE("Lapisan Gambar", LayerCategory.BACKGROUND),
    VIDEO("Lapisan Video", LayerCategory.BACKGROUND),
    PROCEDURAL_STARFIELD("Bintang 2.5D", LayerCategory.BACKGROUND),
    PROCEDURAL_GRID("Grid Retro 2.5D", LayerCategory.BACKGROUND),
    PROCEDURAL_PLASMA("Aurora / Plasma", LayerCategory.BACKGROUND),
    PROCEDURAL_FOG("Kabut Atmosfer", LayerCategory.BACKGROUND),
    WAVEFORM("Gelombang Audio", LayerCategory.MIDDLE),
    SPECTRUM("Spektrum Frekuensi", LayerCategory.MIDDLE),
    PARTICLES("Medan Partikel", LayerCategory.MIDDLE),
    GEOMETRIC("Geometrik 2.5D", LayerCategory.MIDDLE),
    ATMOSPHERIC("Sinar & Cahaya", LayerCategory.FOREGROUND),
    TYPOGRAPHY("Teks / Judul", LayerCategory.FOREGROUND),
    ALBUM_ART("Sampul Album", LayerCategory.FOREGROUND)
}

@Serializable
enum class TypographyFont(val label: String, val fontFileName: String, val licenseName: String) {
    INTER("Inter", "inter.ttf", "SIL OFL 1.1"),
    POPPINS("Poppins", "poppins.ttf", "SIL OFL 1.1"),
    MONTSERRAT("Montserrat", "montserrat.ttf", "SIL OFL 1.1"),
    BEBAS_NEUE("Bebas Neue", "bebas_neue.ttf", "SIL OFL 1.1"),
    SPACE_MONO("Space Mono", "space_mono.ttf", "SIL OFL 1.1"),
    SPACE_GROTESK("Space Grotesk", "space_grotesk.ttf", "SIL OFL 1.1"),
    JETBRAINS_MONO("JetBrains Mono", "jetbrains_mono.ttf", "SIL OFL 1.1"),
    SERIF_EDITORIAL("Serif Editorial", "system_serif", "Android Serif"),
    CONDENSED_IMPACT("Impact Condensed", "system_condensed", "Android Condensed")
}

@Serializable
data class FontLicenseRecord(
    val fontFamily: String,
    val license: String,
    val source: String
)

fun defaultBundledFontLicenses(): List<FontLicenseRecord> = listOf(
    FontLicenseRecord("Inter", "SIL Open Font License 1.1", "res/font/inter.ttf (Google Fonts)"),
    FontLicenseRecord("Poppins", "SIL Open Font License 1.1", "res/font/poppins.ttf (Google Fonts)"),
    FontLicenseRecord("Montserrat", "SIL Open Font License 1.1", "res/font/montserrat.ttf (Google Fonts)"),
    FontLicenseRecord("Bebas Neue", "SIL Open Font License 1.1", "res/font/bebas_neue.ttf (Google Fonts)"),
    FontLicenseRecord("Space Mono", "SIL Open Font License 1.1", "res/font/space_mono.ttf (Google Fonts)"),
    FontLicenseRecord("Space Grotesk", "SIL Open Font License 1.1", "res/font/space_grotesk.ttf (Google Fonts)"),
    FontLicenseRecord("JetBrains Mono", "SIL Open Font License 1.1", "res/font/jetbrains_mono.ttf (Google Fonts)")
)

@Serializable
enum class WaveformStyle(val label: String) {
    LINEAR("Linear"),
    MIRRORED("Simetris"),
    CIRCULAR("Melingkar"),
    RADIAL("Radial"),
    OSCILLOSCOPE("Osiloskop"),
    FILLED("Terisi"),
    MULTI_LINE("Multi-Garis"),
    RIBBON("Pita")
}

@Serializable
enum class SpectrumStyle(val label: String) {
    VERTICAL_BARS("Batang Vertikal"),
    MIRRORED_BARS("Simetris"),
    CIRCULAR("Melingkar"),
    RADIAL("Radial"),
    SMOOTH_CURVE("Kurva Halus"),
    SEGMENTED_EQ("EQ Tersegmentasi"),
    FREQUENCY_BLOCKS("Blok Frekuensi"),
    COLUMNS_25D("Kolom 2.5D")
}

@Serializable
enum class ParticleStyle(val label: String) {
    REACTIVE_FIELD("Medan Reaktif"),
    CIRCULAR_EMISSION("Ledakan Melingkar"),
    TRAILS("Jejak Partikel"),
    EXPLOSIVE_BEAT("Ledakan Ketukan"),
    FLOATING_DUST("Debu Melayang"),
    STAR_PARTICLES("Partikel Bintang"),
    ORBITING("Mengorbit"),
    CONNECTING("Konstelasi")
}

@Serializable
enum class GeometricStyle(val label: String) {
    REACTIVE_RINGS("Cincin Reaktif"),
    ROTATING_POLYGONS("Poligon Berputar"),
    FLOATING_CUBES_25D("Kubus Wireframe 2.5D"),
    SPHERE_MESH_25D("Jaring Bola 2.5D"),
    EXPANDING_CIRCLES("Lingkaran Mengembang"),
    LASER_TUNNEL("Terowongan Laser")
}

@Serializable
enum class AtmosphericStyle(val label: String) {
    LIGHT_RAYS("Sinar Cahaya"),
    GLOW_FIELD("Medan Pendar"),
    ENERGY_WAVES("Gelombang Energi"),
    BEAT_FLASH("Kilat Ketukan (Aman)"),
    VIGNETTE_PULSE("Denyut Vignet")
}

@Serializable
enum class TypographyStyle(val label: String) {
    TRACK_TITLE("Judul Lagu"),
    ARTIST_SUBTITLE("Nama Artis"),
    BEAT_BOUNCE("Pantulan Ketukan"),
    REACTIVE_GLOW("Pendar Reaktif")
}

@Serializable
enum class LayerBlendMode(val label: String) {
    NORMAL("Normal"),
    ADD("Aditif / Pendar"),
    SCREEN("Layar"),
    MULTIPLY("Multiply"),
    OVERLAY("Overlay")
}

@Serializable
enum class AudioSignalSource(val label: String) {
    OVERALL_AMPLITUDE("Amplitudo Total"),
    RMS("Energi RMS"),
    PEAK("Amplitudo Puncak"),
    SUB_BASS("Sub-Bass (20-60 Hz)"),
    BASS("Bass (60-250 Hz)"),
    LOW_MID("Low-Mid (250-500 Hz)"),
    MID("Mid (500-2k Hz)"),
    HIGH_MID("High-Mid (2k-4k Hz)"),
    PRESENCE("Presence (4k-6k Hz)"),
    TREBLE("Treble (6k-12k Hz)"),
    AIR("Air (12k-20k Hz)"),
    SPECTRAL_FLUX("Fluks Spektral"),
    BEAT_EVENT("Pemicu Ketukan"),
    BEAT_STRENGTH("Kekuatan Ketukan"),
    BPM_PHASE("Fase BPM"),
    WAVEFORM_MAGNITUDE("Magnitudo Gelombang")
}

@Serializable
enum class VisualTargetProperty(val label: String) {
    SCALE("Skala Seragam"),
    SCALE_X("Skala X"),
    SCALE_Y("Skala Y"),
    POSITION_X("Posisi X"),
    POSITION_Y("Posisi Y"),
    POSITION_Z("Kedalaman Z"),
    ROTATION("Rotasi"),
    OPACITY("Opasitas"),
    GLOW("Intensitas Pendar"),
    BLUR("Radius Blur"),
    COLOR_INTENSITY("Intensitas Warna"),
    PARTICLE_EMISSION("Emisi Partikel"),
    PARTICLE_SPEED("Kecepatan Partikel"),
    WAVE_AMPLITUDE("Amplitudo Gelombang"),
    SPECTRUM_HEIGHT("Tinggi Spektrum"),
    RING_RADIUS("Radius Cincin"),
    CAMERA_ZOOM("Zoom Kamera"),
    CAMERA_TILT("Kemiringan Kamera")
}

@Serializable
enum class ResponseCurveType(val label: String) {
    LINEAR("Linear"),
    EXPONENTIAL("Eksponensial"),
    LOGARITHMIC("Logaritmik"),
    S_CURVE("Kurva-S"),
    STEP("Undakan Ambang")
}

@Serializable
enum class KeyframeEasing(val label: String) {
    LINEAR("Linear"),
    EASE_IN("Ease In"),
    EASE_OUT("Ease Out"),
    EASE_IN_OUT("Ease In-Out"),
    STEP("Langkah")
}

@Serializable
enum class KeyframeProperty(val label: String) {
    OPACITY("Opasitas"),
    SCALE("Skala"),
    POSITION_X("Posisi X"),
    POSITION_Y("Posisi Y"),
    ROTATION("Rotasi"),
    Z_DEPTH("Kedalaman Z")
}

@Serializable
data class PropertyKeyframe(
    val id: String = UUID.randomUUID().toString(),
    val timeMs: Long,
    val property: KeyframeProperty,
    val value: Float,
    val easing: KeyframeEasing = KeyframeEasing.EASE_IN_OUT
)

@Serializable
data class LayerTransform(
    val x: Float = 0.5f,
    val y: Float = 0.5f,
    val scaleX: Float = 1.0f,
    val scaleY: Float = 1.0f,
    val rotationDeg: Float = 0f,
    val lockAspectRatio: Boolean = true
)

@Serializable
data class LayerStyleConfig(
    val primaryColorHex: Long = 0xFF00E5FF,
    val secondaryColorHex: Long = 0xFF9D4EDD,
    val tertiaryColorHex: Long = 0xFF0A0B10,
    val gradientAngleDeg: Float = 135f,
    val useGradient: Boolean = true,
    val strokeWidthDp: Float = 3f,
    val density: Float = 0.7f,
    val speed: Float = 1.0f,
    val glowIntensity: Float = 0.6f,
    val blurRadius: Float = 0f,
    val audioReactivityEnabled: Boolean = true,
    val frequencySensitivity: Float = 1.0f,
    val waveformStyle: WaveformStyle = WaveformStyle.MIRRORED,
    val spectrumStyle: SpectrumStyle = SpectrumStyle.CIRCULAR,
    val particleStyle: ParticleStyle = ParticleStyle.REACTIVE_FIELD,
    val geometricStyle: GeometricStyle = GeometricStyle.REACTIVE_RINGS,
    val atmosphericStyle: AtmosphericStyle = AtmosphericStyle.LIGHT_RAYS,
    val typographyStyle: TypographyStyle = TypographyStyle.TRACK_TITLE,
    val fontFamily: TypographyFont = TypographyFont.SPACE_GROTESK,
    val textContent: String = "PULSECANVAS",
    val fontSizeSp: Float = 36f,
    val assetId: String? = null,
    val brightness: Float = 0f,
    val contrast: Float = 1f,
    val saturation: Float = 1f
)

@Serializable
data class SceneLayer(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val category: LayerCategory,
    val type: LayerType,
    val visible: Boolean = true,
    val locked: Boolean = false,
    val opacity: Float = 1.0f,
    val blendMode: LayerBlendMode = LayerBlendMode.NORMAL,
    val zDepth: Float = 0f,
    val parallaxFactor: Float = 0.4f,
    val transform: LayerTransform = LayerTransform(),
    val style: LayerStyleConfig = LayerStyleConfig(),
    val keyframes: List<PropertyKeyframe> = emptyList(),
    val startMs: Long = 0L,
    val endMs: Long = 180_000L,
    val trimStartMs: Long = 0L,
    val loopMedia: Boolean = true,
    val playbackSpeed: Float = 1.0f,
    val muteVideoAudio: Boolean = true
)

@Serializable
data class AudioMapping(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "Mapping",
    val enabled: Boolean = true,
    val source: AudioSignalSource,
    val targetLayerId: String,
    val targetProperty: VisualTargetProperty,
    val minValue: Float = 0.85f,
    val maxValue: Float = 1.35f,
    val sensitivity: Float = 1.0f,
    val threshold: Float = 0.05f,
    val deadZone: Float = 0.02f,
    val attackMs: Float = 25f,
    val releaseMs: Float = 180f,
    val curve: ResponseCurveType = ResponseCurveType.LINEAR,
    val inverted: Boolean = false,
    val clamped: Boolean = true
)

@Serializable
data class FrequencyBandConfig(
    val id: String,
    val name: String,
    val minHz: Float,
    val maxHz: Float
)

@Serializable
data class AudioAnalysisSettings(
    val fftSize: Int = 2048,
    val smoothing: Float = 0.65f,
    val sensitivity: Float = 1.0f,
    val attackMs: Float = 20f,
    val releaseMs: Float = 160f,
    val bands: List<FrequencyBandConfig> = defaultFrequencyBands()
)

fun defaultFrequencyBands(): List<FrequencyBandConfig> = listOf(
    FrequencyBandConfig("sub_bass", "Sub-Bass", 20f, 60f),
    FrequencyBandConfig("bass", "Bass", 60f, 250f),
    FrequencyBandConfig("low_mid", "Low-Mid", 250f, 500f),
    FrequencyBandConfig("mid", "Mid", 500f, 2000f),
    FrequencyBandConfig("high_mid", "High-Mid", 2000f, 4000f),
    FrequencyBandConfig("presence", "Presence", 4000f, 6000f),
    FrequencyBandConfig("treble", "Brilliance", 6000f, 12000f),
    FrequencyBandConfig("air", "Air", 12000f, 20000f)
)

@Serializable
data class BpmConfig(
    val detectedBpm: Float? = null,
    val confidence: Float = 0f,
    val manualBpm: Float = 128f,
    val useManualOverride: Boolean = false,
    val halfTimeCandidate: Float? = null,
    val doubleTimeCandidate: Float? = null,
    val gridOffsetMs: Long = 0L,
    val snapToBeat: Boolean = true,
    val beatSubdivision: Int = 1
) {
    val activeBpm: Float
        get() = (if (useManualOverride) manualBpm else (detectedBpm ?: manualBpm)).coerceIn(20f, 400f)
}

@Serializable
enum class NormalizeMode(val label: String) {
    OFF("Mati"),
    PEAK("Puncak (-0.5 dBFS)"),
    LOUDNESS("Target Kekerasan")
}

@Serializable
data class AudioProcessingConfig(
    val gainDb: Float = 0f,
    val fadeInMs: Long = 0L,
    val fadeOutMs: Long = 0L,
    val trimStartMs: Long = 0L,
    val trimEndMs: Long = 0L,
    val normalizeMode: NormalizeMode = NormalizeMode.OFF,
    val highPassHz: Float = 20f,
    val lowPassHz: Float = 20000f,
    val eqLowDb: Float = 0f,
    val eqMidDb: Float = 0f,
    val eqHighDb: Float = 0f,
    val stereoBalance: Float = 0f
)

@Serializable
data class MediaAsset(
    val id: String = UUID.randomUUID().toString(),
    val displayName: String,
    val type: AssetType,
    val localPath: String,
    val mimeType: String,
    val sizeBytes: Long,
    val durationMs: Long? = null,
    val width: Int? = null,
    val height: Int? = null,
    val fps: Float? = null,
    val sampleRate: Int? = null,
    val channelCount: Int? = null,
    val bitrateKbps: Int? = null,
    val bitDepth: Int? = null,
    val videoCodec: String? = null,
    val audioCodec: String? = null,
    val isLossySource: Boolean = false,
    val importedAt: Long = System.currentTimeMillis(),
    val waveformPeaks: List<Float> = emptyList(),
    val waveformRms: List<Float> = emptyList()
)

@Serializable
data class Camera25DConfig(
    val depthStrength: Float = 0.65f,
    val panX: Float = 0f,
    val panY: Float = 0f,
    val zoom: Float = 1.0f,
    val tiltDeg: Float = 0f
)

// --- 2) Template Visual System Models ---

@Serializable
enum class VisualTemplateId(val label: String, val shortCode: String) {
    NONE("Tanpa Template", "Off"),
    T1_BLOB("T1 Blob Organik", "T1"),
    T2_HORNS("T2 Tanduk Busur", "T2"),
    T3_LINE_DISCS("T3 Garis + Cakram", "T3"),
    T4_SQUARE_SLIVERS("T4 Kotak + Bilah", "T4"),
    T5_TRIANGLE("T5 Segitiga Normal", "T5")
}

@Serializable
enum class TemplateVariantId(val label: String, val shortCode: String) {
    V1_FRINGE("V1 Fringe Neon", "V1"),
    V2_WHITE_RIM("V2 Tepi Putih", "V2"),
    V3_CYAN_ACCENT("V3 Aksen Sian", "V3"),
    V4_WARM("V4 Hangat Emas/Pink", "V4")
}

@Serializable
enum class BackgroundKind(val label: String) {
    LAYER_STACK("Tumpukan Layer"),
    SOLID("Warna Solid"),
    GRADIENT("Gradien"),
    IMAGE("Gambar"),
    VIDEO("Video")
}

@Serializable
data class TemplateConfig(
    val templateId: VisualTemplateId = VisualTemplateId.NONE,
    val variantId: TemplateVariantId = TemplateVariantId.V1_FRINGE,
    val posX: Float = 0.5f,
    val posY: Float = 0.5f,
    val scale: Float = 1.0f,
    val coverAssetId: String? = null,
    val backgroundKind: BackgroundKind = BackgroundKind.LAYER_STACK,
    val bgPrimaryHex: Long = 0xFF0A0B10,
    val bgSecondaryHex: Long = 0xFF1E1B4B,
    val bgAssetId: String? = null,
    val bgDimPercent: Float = 0.25f, // 0..0.80 (default 25%)
    val stringArtKSpeed: Float = 0.35f, // capped <= 0.45/s
    val showDevHud: Boolean = false
)

// --- 3) Auto Captions Data Model ---

@Serializable
enum class CaptionSourceKind(val label: String) {
    MIX("Campuran Audio"),
    VOCAL("Stem Vokal")
}

@Serializable
enum class CaptionEngineKind(val label: String) {
    LOCAL_VOSK_AI("AI Lokal Vosk (Offline ASR)"),
    ANDROID_SPEECH_RECOGNIZER("Pengenalan Suara Android (On-Device)"),
    ON_DEVICE_VAD_LYRICS("VAD Lokal + Penyelaras Lirik (0 MB)"),
    CLOUD_GEMINI_AI("Gemini AI Cloud (Butuh Firebase)"),
    WHISPER_ONNX("Whisper ONNX (Referensi)"),
    MANUAL_TAP_SYNC("Tap-Sync Manual")
}

@Serializable
enum class CaptionSegmentMode(val label: String) {
    SHORT_FORM("Short-Form (3-6 Kata)"),
    STANDARD("Standar (Maks 2 Baris)"),
    WORD_BY_WORD("Per Kata")
}

@Serializable
enum class CaptionInAnimation(val label: String, val defaultDurationMs: Int) {
    FADE("Fade", 200),
    SLIDE_UP("Geser Atas", 250),
    SLIDE_DOWN("Geser Bawah", 250),
    SLIDE_LEFT("Geser Kiri", 250),
    SLIDE_RIGHT("Geser Kanan", 250),
    POP("Pop", 220),
    TYPEWRITER("Mesin Ketik", 450),
    WORD_REVEAL("Muncul Per Kata", 120),
    BOUNCE("Pantul", 180),
    STAGGER_RISE("Naik Bertahap", 200),
    ROTATE_IN("Putar Masuk", 250),
    GLITCH_IN("Glitch Cepat", 120),
    BOX_WIPE("Sapu Kotak", 320)
}

@Serializable
enum class CaptionOutAnimation(val label: String, val defaultDurationMs: Int) {
    FADE_OUT("Fade Keluar", 150),
    SLIDE_DOWN_OUT("Geser Turun", 200),
    POP_OUT("Pop Keluar", 160),
    CUT("Potong Langsung", 0),
    TYPEWRITER_OUT("Hapus Ketik", 200),
    WORD_FADE("Pudar Per Kata", 200)
}

@Serializable
enum class CaptionHighlightMode(val label: String) {
    NONE("Tanpa Sorotan"),
    KARAOKE_SWEEP("Sapu Karaoke"),
    ACTIVE_WORD_POP("Pop Kata Aktif"),
    ACTIVE_WORD_BOX("Kotak Kata Aktif"),
    UNDERLINE_GROW("Garis Bawah")
}

@Serializable
enum class CaptionLoopAnimation(val label: String) {
    NONE("Mati"),
    BREATHE("Bernapas (1.6 dtk)")
}

@Serializable
enum class CaptionPositionPreset(val label: String) {
    BOTTOM("Bawah (Area Aman)"),
    CENTER("Tengah"),
    TOP("Atas")
}

@Serializable
enum class CaptionStylePreset(val label: String) {
    CLEAN_BOTTOM("Clean Bottom"),
    POP_WORD("Pop Word"),
    KARAOKE_BAR("Karaoke Bar"),
    IMPACT_CAPS("Impact Caps"),
    SOFT_BOX("Soft Box"),
    TYPEWRITER_MONO("Typewriter Mono")
}

@Serializable
data class CaptionWord(
    val text: String,
    val start: Float, // seconds on audio clock
    val end: Float,
    val confidence: Float = 1.0f
)

@Serializable
data class CaptionSegment(
    val id: String = UUID.randomUUID().toString(),
    val start: Float, // seconds on audio clock
    val end: Float,
    val text: String,
    val words: List<CaptionWord> = emptyList(),
    val styleOverride: CaptionStyleConfig? = null
)

@Serializable
data class CaptionTrack(
    val id: String = UUID.randomUUID().toString(),
    val language: String = "id",
    val source: CaptionSourceKind = CaptionSourceKind.MIX,
    val engine: CaptionEngineKind = CaptionEngineKind.ON_DEVICE_VAD_LYRICS,
    val createdAt: Long = System.currentTimeMillis(),
    val offsetMs: Int = 0, // -500..+500 ms
    val leadInMs: Int = 0,
    val segments: List<CaptionSegment> = emptyList()
)

@Serializable
data class CaptionStyleConfig(
    val preset: CaptionStylePreset = CaptionStylePreset.CLEAN_BOTTOM,
    val fontFamily: TypographyFont = TypographyFont.INTER,
    val bold: Boolean = true,
    val sizeU: Float = 0.085f, // 0.04..0.14u
    val fillColorHex: Long = 0xFFFFFFFF,
    val highlightColorHex: Long = 0xFFFFD400,
    val activeBoxTextColorHex: Long = 0xFF111111,
    val outlineWidthU: Float = 0.006f, // >= 0.004u
    val outlineColorHex: Long = 0xFF000000,
    val outlineAlpha: Float = 0.90f,
    val shadowOffsetU: Float = 0.004f,
    val shadowBlurU: Float = 0.006f,
    val shadowAlpha: Float = 0.50f,
    val boxEnabled: Boolean = false,
    val boxCornerU: Float = 0.02f,
    val boxPaddingU: Float = 0.02f,
    val boxColorHex: Long = 0xFF000000,
    val boxAlpha: Float = 0.60f,
    val lineHeight: Float = 1.15f,
    val letterSpacing: Float = 0.02f,
    val uppercase: Boolean = false,
    val positionPreset: CaptionPositionPreset = CaptionPositionPreset.BOTTOM,
    val posX: Float = 0.5f,
    val posY: Float = 0.80f,
    val segmentMode: CaptionSegmentMode = CaptionSegmentMode.SHORT_FORM,
    val inAnimation: CaptionInAnimation = CaptionInAnimation.FADE,
    val outAnimation: CaptionOutAnimation = CaptionOutAnimation.FADE_OUT,
    val highlightMode: CaptionHighlightMode = CaptionHighlightMode.NONE,
    val loopAnimation: CaptionLoopAnimation = CaptionLoopAnimation.NONE
)

@Serializable
data class CanvasConfig(
    val aspectRatio: AspectRatioPreset = AspectRatioPreset.RATIO_16_9,
    val resolutionPreset: ResolutionPreset = ResolutionPreset.P1080,
    val customWidth: Int = 1920,
    val customHeight: Int = 1080,
    val fps: Int = 30,
    val safeGuideMode: SafeGuideMode = SafeGuideMode.NONE,
    val performanceMode: PerformanceMode = PerformanceMode.BALANCED,
    val reducedMotion: Boolean = false,
    val camera: Camera25DConfig = Camera25DConfig()
) {
    fun resolvedDimensions(): Pair<Int, Int> {
        if (aspectRatio == AspectRatioPreset.CUSTOM || resolutionPreset == ResolutionPreset.CUSTOM) {
            val w = (customWidth.coerceIn(256, 3840) / 2) * 2
            val h = (customHeight.coerceIn(256, 3840) / 2) * 2
            return w to h
        }
        val shortSide = resolutionPreset.shortSidePx
        val rw = aspectRatio.ratioW
        val rh = aspectRatio.ratioH
        val (rawW, rawH) = if (rw >= rh) {
            val h = shortSide
            val w = (shortSide.toFloat() * rw / rh).toInt()
            w to h
        } else {
            val w = shortSide
            val h = (shortSide.toFloat() * rh / rw).toInt()
            w to h
        }
        return ((rawW / 2) * 2) to ((rawH / 2) * 2)
    }
}

@Serializable
enum class ExportTarget(val label: String) {
    VIDEO_WITH_AUDIO("Video + Audio"),
    VIDEO_ONLY("Hanya Video"),
    AUDIO_ONLY("Hanya Audio")
}

@Serializable
enum class VideoContainer(val label: String, val extension: String, val mimeType: String) {
    MP4("MP4", "mp4", "video/mp4"),
    WEBM("WebM", "webm", "video/webm")
}

@Serializable
enum class VideoCodecOption(val label: String, val mimeType: String) {
    H264("H.264 / AVC", "video/avc"),
    VP9("VP9", "video/x-vnd.on2.vp9"),
    HEVC("H.265 / HEVC", "video/hevc")
}

@Serializable
enum class VideoQualityPreset(
    val label: String,
    val bitsPerPixelFactor: Float,
    val base1080p30BitrateBps: Int
) {
    DRAFT("Draf (6 Mbps)", 0.097f, 6_000_000),
    LOW("Rendah (4 Mbps)", 0.065f, 4_000_000),
    STANDARD("Standar (10 Mbps)", 0.161f, 10_000_000),
    MEDIUM("Sedang (10 Mbps)", 0.161f, 10_000_000),
    HIGH("Tinggi (16/24 Mbps)", 0.258f, 16_000_000),
    ULTRA("Ultra 2x SSAA (24 Mbps)", 0.386f, 24_000_000),
    CUSTOM("Kustom", 0.22f, 16_000_000)
}

@Serializable
enum class AudioExportFormat(val label: String, val extension: String, val mimeType: String, val isLossy: Boolean) {
    MP3("MP3 (LAME)", "mp3", "audio/mpeg", true),
    WAV("WAV (PCM)", "wav", "audio/wav", false),
    AAC_M4A("AAC / M4A", "m4a", "audio/mp4", true),
    OPUS("Opus", "opus", "audio/opus", true),
    FLAC("FLAC", "flac", "audio/flac", false)
}

@Serializable
data class ExportConfig(
    val target: ExportTarget = ExportTarget.VIDEO_WITH_AUDIO,
    val resolutionPreset: ResolutionPreset = ResolutionPreset.P1080,
    val aspectRatio: AspectRatioPreset = AspectRatioPreset.RATIO_16_9,
    val customWidth: Int = 1920,
    val customHeight: Int = 1080,
    val fps: Int = 30,
    val qualityPreset: VideoQualityPreset = VideoQualityPreset.HIGH,
    val customVideoBitrateMbps: Float = 16f,
    val container: VideoContainer = VideoContainer.MP4,
    val videoCodec: VideoCodecOption = VideoCodecOption.H264,
    val audioFormat: AudioExportFormat = AudioExportFormat.MP3,
    val mp3BitrateKbps: Int = 320,
    val mp3VbrMode: Boolean = false,
    val aacBitrateKbps: Int = 256,
    val wavBitDepth: Int = 24,
    val wavSampleRate: Int = 48000,
    val wavChannels: Int = 2,
    val includeOriginalAudio: Boolean = true,
    val includeProcessedAudio: Boolean = true,
    val muteOriginalVideoAudio: Boolean = false,
    val mixAudioTracks: Boolean = false,
    val endingFadeMs: Long = 0L,
    val preferSoftwareEncoder: Boolean = false,
    val outputFilename: String = "PulseCanvas_Master"
) {
    fun resolvedVideoDimensions(): Pair<Int, Int> {
        if (aspectRatio == AspectRatioPreset.CUSTOM || resolutionPreset == ResolutionPreset.CUSTOM) {
            return ((customWidth.coerceIn(256, 3840) / 2) * 2) to ((customHeight.coerceIn(256, 3840) / 2) * 2)
        }
        val shortSide = resolutionPreset.shortSidePx
        val rw = aspectRatio.ratioW
        val rh = aspectRatio.ratioH
        val (w, h) = if (rw >= rh) {
            ((shortSide.toFloat() * rw / rh).toInt()) to shortSide
        } else {
            shortSide to ((shortSide.toFloat() * rh / rw).toInt())
        }
        return ((w / 2) * 2) to ((h / 2) * 2)
    }

    fun supersampleFactor(): Int = if (qualityPreset == VideoQualityPreset.ULTRA) 2 else 1

    fun targetVideoBitrateBps(): Int {
        if (qualityPreset == VideoQualityPreset.CUSTOM) {
            return (customVideoBitrateMbps.coerceIn(1f, 80f) * 1_000_000f).toInt()
        }
        val (w, h) = resolvedVideoDimensions()
        val refPixelsPerSec = 1920.0 * 1080.0 * 30.0
        val actualPixelsPerSec = w.toDouble() * h.toDouble() * fps.coerceIn(15, 60).toDouble()
        val ratio = actualPixelsPerSec / refPixelsPerSec
        return when (qualityPreset) {
            VideoQualityPreset.DRAFT -> 6_000_000
            VideoQualityPreset.LOW -> (4_000_000.0 * ratio.coerceIn(0.35, 3.0)).toInt()
            VideoQualityPreset.STANDARD, VideoQualityPreset.MEDIUM ->
                (10_000_000.0 * ratio.coerceIn(0.45, 3.5)).toInt()
            VideoQualityPreset.HIGH -> {
                if (w * h == 1920 * 1080 && fps >= 50) 24_000_000
                else (16_000_000.0 * ratio.coerceIn(0.45, 3.5)).toInt()
            }
            VideoQualityPreset.ULTRA -> {
                (24_000_000.0 * ratio.coerceIn(0.65, 3.5)).toInt()
            }
            VideoQualityPreset.CUSTOM -> (customVideoBitrateMbps.coerceIn(1f, 80f) * 1_000_000f).toInt()
        }.coerceIn(2_000_000, 65_000_000)
    }

    fun estimatedFileSizeBytes(durationMs: Long): Long {
        val sec = (durationMs.coerceAtLeast(1000L)) / 1000.0
        val audioBps = when {
            target == ExportTarget.VIDEO_ONLY -> 0.0
            target == ExportTarget.VIDEO_WITH_AUDIO -> aacBitrateKbps * 1000.0
            audioFormat == AudioExportFormat.MP3 -> mp3BitrateKbps * 1000.0
            audioFormat == AudioExportFormat.AAC_M4A || audioFormat == AudioExportFormat.OPUS -> aacBitrateKbps * 1000.0
            audioFormat == AudioExportFormat.WAV -> wavSampleRate.toDouble() * wavChannels * wavBitDepth
            audioFormat == AudioExportFormat.FLAC -> wavSampleRate.toDouble() * wavChannels * wavBitDepth * 0.58
            else -> 192_000.0
        }
        val videoBps = if (target == ExportTarget.AUDIO_ONLY) 0.0 else targetVideoBitrateBps().toDouble()
        val totalBytes = ((videoBps + audioBps) * sec / 8.0)
        return (totalBytes * 1.02).toLong()
    }

    fun estimatedRenderTimeSec(durationMs: Long): Int {
        val sec = (durationMs.coerceAtLeast(1000L)) / 1000.0
        if (target == ExportTarget.AUDIO_ONLY) return (sec * 0.25).toInt().coerceAtLeast(1)
        val (w, h) = resolvedVideoDimensions()
        val pxScale = (w.toDouble() * h.toDouble()) / (1920.0 * 1080.0)
        val fpsScale = fps / 30.0
        val ssScale = if (supersampleFactor() > 1) 2.6 else 1.0
        return (sec * 1.15 * pxScale * fpsScale * ssScale).toInt().coerceAtLeast(2)
    }
}

@Serializable
data class ProjectDocument(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "Komposisi Baru",
    val version: Int = 2,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val durationMs: Long = 30_000L,
    val primaryAudioAssetId: String? = null,
    val primaryVideoAssetId: String? = null,
    val presetName: String = "Neon Pulse",
    val canvasConfig: CanvasConfig = CanvasConfig(),
    val bpmConfig: BpmConfig = BpmConfig(),
    val analysisSettings: AudioAnalysisSettings = AudioAnalysisSettings(),
    val audioProcessing: AudioProcessingConfig = AudioProcessingConfig(),
    val assets: List<MediaAsset> = emptyList(),
    val layers: List<SceneLayer> = emptyList(),
    val mappings: List<AudioMapping> = emptyList(),
    val exportConfig: ExportConfig = ExportConfig(),
    val templateConfig: TemplateConfig = TemplateConfig(),
    val captionTracks: List<CaptionTrack> = emptyList(),
    val activeCaptionTrackId: String? = null,
    val captionStyle: CaptionStyleConfig = CaptionStyleConfig(),
    val licenses: List<FontLicenseRecord> = defaultBundledFontLicenses()
)
