package com.example

import com.example.audio.AudioAnalysisFrame
import com.example.audio.AudioDspProcessor
import com.example.audio.BpmDetector
import com.example.audio.FftAnalyzer
import com.example.audio.ProcessedPcmAudio
import com.example.export.Mp3LameEncoder
import com.example.export.WavAudioWriter
import com.example.model.AudioAnalysisSettings
import com.example.model.AudioMapping
import com.example.model.AudioProcessingConfig
import com.example.model.AudioSignalSource
import com.example.model.ExportConfig
import com.example.model.ExportTarget
import com.example.model.KeyframeEasing
import com.example.model.KeyframeProperty
import com.example.model.LayerCategory
import com.example.model.LayerType
import com.example.model.NormalizeMode
import com.example.model.PresetCatalog
import com.example.model.PropertyKeyframe
import com.example.model.ResolutionPreset
import com.example.model.ResponseCurveType
import com.example.model.SceneLayer
import com.example.model.VideoQualityPreset
import com.example.model.VisualTargetProperty
import com.example.renderer.AudioReactiveEvaluator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin

class AudioAndExportEngineTest {

    private fun generateSinePcm(
        freqHz: Double,
        sampleRate: Int = 44100,
        durationSec: Double = 1.0,
        amplitude: Float = 0.8f
    ): ProcessedPcmAudio {
        val frames = (sampleRate * durationSec).toInt()
        val left = FloatArray(frames)
        val right = FloatArray(frames)
        for (i in 0 until frames) {
            val s = (sin(2.0 * PI * freqHz * i / sampleRate) * amplitude).toFloat()
            left[i] = s
            right[i] = s
        }
        return ProcessedPcmAudio(left, right, sampleRate, 2)
    }

    @Test
    fun `fft analyzer distinguishes bass sine wave from treble sine wave`() {
        val fft = FftAnalyzer()
        val settings = AudioAnalysisSettings(fftSize = 2048, smoothing = 0f, attackMs = 1f, releaseMs = 1f)

        val bassSine = generateSinePcm(100.0).toMono()
        val bassFrame = fft.analyzeFrameAtTimeMs(
            monoPcm = bassSine,
            sampleRate = 44100,
            timeMs = 500L,
            settings = settings,
            bpm = 120f,
            beatTimestampsMs = emptyList()
        )
        assertTrue(
            "Expected bass energy > treble energy on 100Hz tone, got bass=${bassFrame.getBand("bass")} treble=${bassFrame.getBand("treble")}",
            bassFrame.getBand("bass") > bassFrame.getBand("treble") + 0.2f
        )

        val trebleSine = generateSinePcm(8000.0).toMono()
        val trebleFrame = fft.analyzeFrameAtTimeMs(
            monoPcm = trebleSine,
            sampleRate = 44100,
            timeMs = 500L,
            settings = settings,
            bpm = 120f,
            beatTimestampsMs = emptyList()
        )
        assertTrue(
            "Expected treble energy > bass energy on 8kHz tone, got treble=${trebleFrame.getBand("treble")} bass=${trebleFrame.getBand("bass")}",
            trebleFrame.getBand("treble") > trebleFrame.getBand("bass") + 0.2f
        )
    }

    @Test
    fun `bpm detector detects 128 BPM and 193 BPM pulse trains and builds snap grid`() {
        val detector = BpmDetector()
        val sr = 44100
        val seconds = 8
        val mono = FloatArray(sr * seconds)

        // Generate crisp 128 BPM kick impulses
        val intervalSamples = (60.0 / 128.0 * sr).toInt()
        var pos = 0
        while (pos < mono.size) {
            for (k in 0 until minOf(1800, mono.size - pos)) {
                val env = exp(-k / 400.0).toFloat()
                mono[pos + k] = sin(2.0 * PI * 75.0 * k / sr).toFloat() * env
            }
            pos += intervalSamples
        }

        val est128 = detector.estimateBpm(mono, sr)
        assertTrue(
            "Expected ~128 BPM, got ${est128.estimatedBpm}",
            abs(est128.estimatedBpm - 128f) <= 4f
        )

        // Verify 193 BPM high-tempo grid & beat snapping
        val grid193 = detector.buildBeatGrid(durationMs = 10_000L, bpm = 193f, offsetMs = 0L)
        assertTrue("193 BPM in 10s should produce ~32 beats, got ${grid193.size}", grid193.size in 31..34)
        val expectedBeatStep = 60_000.0 / 193.0 // ~310.88 ms
        val snapped = detector.snapTimeToBeat(timeMs = 615L, bpm = 193f, offsetMs = 0L, subdivision = 1)
        assertTrue("Expected snapped time near 621ms, got $snapped", abs(snapped - (expectedBeatStep * 2).toLong()) <= 2L)
    }

    @Test
    fun `dsp processor applies gain fade normalize and resampling`() {
        val dsp = AudioDspProcessor()
        val src = generateSinePcm(440.0, sampleRate = 44100, durationSec = 1.0, amplitude = 0.25f)
        val processed = dsp.applyProcessing(
            source = src,
            config = AudioProcessingConfig(
                fadeInMs = 100L,
                fadeOutMs = 100L,
                normalizeMode = NormalizeMode.PEAK
            ),
            targetSampleRate = 48000,
            targetChannels = 2
        )

        assertEquals(48000, processed.sampleRate)
        assertEquals(48000, processed.frameCount)
        assertTrue("Fade-in start should be near zero", abs(processed.left[0]) < 0.05f)
        val midPeak = (12000..36000).maxOf { abs(processed.left[it]) }
        assertTrue("Peak-normalized mid amplitude should be near 0.944, got $midPeak", midPeak in 0.88f..0.98f)
    }

    @Test
    fun `wav audio writer produces valid RIFF WAVE headers for 16 24 and 32 bit`() {
        val pcm = generateSinePcm(440.0, sampleRate = 48000, durationSec = 0.25)
        for (bits in listOf(16, 24, 32)) {
            val tmp = File.createTempFile("pulsecanvas_test_$bits", ".wav")
            try {
                WavAudioWriter.writeWav(pcm, tmp, bitDepth = bits)
                val expectedDataSize = pcm.frameCount * 2 * (bits / 8)
                assertEquals(44L + expectedDataSize, tmp.length())

                val header = tmp.readBytes().copyOfRange(0, 44)
                assertEquals("RIFF", String(header, 0, 4, Charsets.US_ASCII))
                assertEquals("WAVE", String(header, 8, 4, Charsets.US_ASCII))
                val bb = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
                val fmtTag = bb.getShort(20).toInt()
                val channels = bb.getShort(22).toInt()
                val sr = bb.getInt(24)
                val bitDepth = bb.getShort(34).toInt()
                assertEquals(if (bits == 32) 3 else 1, fmtTag)
                assertEquals(2, channels)
                assertEquals(48000, sr)
                assertEquals(bits, bitDepth)
            } finally {
                tmp.delete()
            }
        }
    }

    @Test
    fun `mp3 lame encoder writes valid 320kbps CBR and VBR mp3 files`() {
        val pcm = generateSinePcm(440.0, sampleRate = 44100, durationSec = 1.0, amplitude = 0.75f)
        val cbrOut = File.createTempFile("pulsecanvas_320_", ".mp3")
        val vbrOut = File.createTempFile("pulsecanvas_vbr_", ".mp3")
        try {
            Mp3LameEncoder.encodeToMp3(pcm, cbrOut, bitrateKbps = 320, vbrMode = false)
            Mp3LameEncoder.encodeToMp3(pcm, vbrOut, bitrateKbps = 256, vbrMode = true)

            // 1 second of 320 kbps CBR audio is ~40 KB; pure sine wave in VBR compresses efficiently (~70-90 kbps)
            assertTrue("Expected ~40KB 320kbps MP3, got ${cbrOut.length()}", cbrOut.length() in 30_000L..50_000L)
            assertTrue("Expected valid VBR MP3 (> 4KB), got ${vbrOut.length()}", vbrOut.length() > 4_000L)

            val cbrBytes = cbrOut.readBytes()
            val vbrBytes = vbrOut.readBytes()
            fun hasMp3SyncOrId3(bytes: ByteArray): Boolean =
                (bytes[0] == 'I'.code.toByte() && bytes[1] == 'D'.code.toByte() && bytes[2] == '3'.code.toByte()) ||
                    ((bytes[0].toInt() and 0xFF) == 0xFF && (bytes[1].toInt() and 0xE0) == 0xE0)
            assertTrue("CBR output does not start with MP3 frame sync or ID3 header", hasMp3SyncOrId3(cbrBytes))
            assertTrue("VBR output does not start with MP3 frame sync or ID3 header", hasMp3SyncOrId3(vbrBytes))
        } finally {
            cbrOut.delete()
            vbrOut.delete()
        }
    }

    @Test
    fun `export config dynamic file size scales properly with resolution fps and quality`() {
        val low480 = ExportConfig(
            target = ExportTarget.VIDEO_WITH_AUDIO,
            resolutionPreset = ResolutionPreset.P480,
            fps = 24,
            qualityPreset = VideoQualityPreset.LOW
        ).estimatedFileSizeBytes(30_000L)

        val high1080 = ExportConfig(
            target = ExportTarget.VIDEO_WITH_AUDIO,
            resolutionPreset = ResolutionPreset.P1080,
            fps = 30,
            qualityPreset = VideoQualityPreset.HIGH
        ).estimatedFileSizeBytes(30_000L)

        val fourK60 = ExportConfig(
            target = ExportTarget.VIDEO_WITH_AUDIO,
            resolutionPreset = ResolutionPreset.P2160_4K,
            fps = 60,
            qualityPreset = VideoQualityPreset.HIGH
        ).estimatedFileSizeBytes(30_000L)

        assertTrue(low480 < high1080)
        assertTrue(high1080 < fourK60)
    }

    @Test
    fun `audio reactive evaluator maps bands curves and keyframes accurately`() {
        val evaluator = AudioReactiveEvaluator()
        val layer = SceneLayer(
            name = "Test Spectrum",
            category = LayerCategory.MIDDLE,
            type = LayerType.SPECTRUM,
            keyframes = listOf(
                PropertyKeyframe(timeMs = 0L, property = KeyframeProperty.OPACITY, value = 0.2f, easing = KeyframeEasing.LINEAR),
                PropertyKeyframe(timeMs = 1000L, property = KeyframeProperty.OPACITY, value = 1.0f, easing = KeyframeEasing.LINEAR)
            )
        )
        val mapping = AudioMapping(
            source = AudioSignalSource.BASS,
            targetLayerId = layer.id,
            targetProperty = VisualTargetProperty.SCALE,
            minValue = 1.0f,
            maxValue = 2.0f,
            attackMs = 1f,
            releaseMs = 1f,
            curve = ResponseCurveType.LINEAR
        )
        val frame = AudioAnalysisFrame(bandEnergies = mapOf("bass" to 1.0f))

        // Step multiple frames to let fast attack settle
        var evaluated = evaluator.evaluateLayer(layer, listOf(mapping), frame, 500L, reducedMotion = false, deltaMs = 50f)
        repeat(5) {
            evaluated = evaluator.evaluateLayer(layer, listOf(mapping), frame, 500L, reducedMotion = false, deltaMs = 50f)
        }

        assertEquals(0.6f, evaluated.opacity, 0.02f)
        assertTrue("Expected reactive scale > 1.85x, got ${evaluated.scaleX}", evaluated.scaleX > 1.85f)
    }

    @Test
    fun `preset catalog contains 16 customizable multi-layer presets`() {
        assertEquals(16, PresetCatalog.starterPresets.size)
        PresetCatalog.starterPresets.forEach { preset ->
            val project = PresetCatalog.createProjectFromPreset(preset)
            assertTrue("Preset ${preset.name} must have >= 3 layers", project.layers.size >= 3)
            assertTrue("Preset ${preset.name} must have audio mappings", project.mappings.isNotEmpty())
        }
    }

    @Test
    fun `zero-copy DSP identity, chunk short conversion, and PCM FFT parity work cleanly`() {
        val pcm = generateSinePcm(220.0, sampleRate = 44100, durationSec = 0.5)
        val dsp = AudioDspProcessor()
        val sameRef = dsp.applyProcessing(pcm, AudioProcessingConfig())
        assertTrue("Identity DSP config must return original PCM reference without allocating", sameRef === pcm)

        val fullShorts = pcm.toInterleavedShorts(2)
        val chunkBuf = ShortArray(512 * 2)
        var cursor = 0
        while (cursor < pcm.frameCount) {
            val framesToCopy = minOf(512, pcm.frameCount - cursor)
            val written = pcm.writeInterleavedShortsChunk(cursor, framesToCopy, 2, chunkBuf)
            assertEquals(framesToCopy * 2, written)
            for (i in 0 until written) {
                assertEquals(fullShorts[cursor * 2 + i], chunkBuf[i])
            }
            cursor += framesToCopy
        }

        val fft = FftAnalyzer()
        val settings = AudioAnalysisSettings()
        val fromMono = fft.analyzeFrameAtTimeMs(pcm.toMono(), pcm.sampleRate, 200L, settings, 120f, emptyList())
        val fromPcm = fft.analyzeFrameAtTimeMs(pcm, 200L, settings, 120f, emptyList())
        assertEquals(fromMono.rms, fromPcm.rms, 1e-5f)
        assertEquals(fromMono.getBand("bass"), fromPcm.getBand("bass"), 1e-5f)
    }

    @Test
    fun `text layer supports font configuration and beat scale reactivity`() {
        val evaluator = AudioReactiveEvaluator()
        val textLayer = SceneLayer(
            name = "Song Title",
            category = LayerCategory.FOREGROUND,
            type = LayerType.TYPOGRAPHY,
            style = com.example.model.LayerStyleConfig(
                textContent = "PulseCanvas Anthem",
                fontFamily = com.example.model.TypographyFont.SPACE_GROTESK,
                fontSizeSp = 38f,
                primaryColorHex = 0xFFFFFFFF
            )
        )
        val beatMapping = AudioMapping(
            source = AudioSignalSource.BEAT_STRENGTH,
            targetLayerId = textLayer.id,
            targetProperty = VisualTargetProperty.SCALE,
            minValue = 0.95f,
            maxValue = 1.25f,
            attackMs = 1f,
            releaseMs = 1f
        )
        val beatFrame = AudioAnalysisFrame(beatStrength = 1.0f, beatEvent = 1.0f)
        var state = evaluator.evaluateLayer(textLayer, listOf(beatMapping), beatFrame, 100L, reducedMotion = false, deltaMs = 50f)
        repeat(4) {
            state = evaluator.evaluateLayer(textLayer, listOf(beatMapping), beatFrame, 100L, reducedMotion = false, deltaMs = 50f)
        }
        assertTrue("Expected beat scale > 1.18x on Text layer, got ${state.scaleX}", state.scaleX > 1.18f)
        assertEquals(com.example.model.TypographyFont.SPACE_GROTESK, textLayer.style.fontFamily)
    }

    @Test
    fun `export config bitrate tiers match spec for DRAFT STANDARD HIGH and ULTRA`() {
        val draft = ExportConfig(
            resolutionPreset = ResolutionPreset.P1080,
            fps = 30,
            qualityPreset = VideoQualityPreset.DRAFT
        )
        assertEquals(6_000_000, draft.targetVideoBitrateBps())
        assertEquals(1, draft.supersampleFactor())

        val standard = ExportConfig(
            resolutionPreset = ResolutionPreset.P1080,
            fps = 30,
            qualityPreset = VideoQualityPreset.STANDARD
        )
        assertEquals(10_000_000, standard.targetVideoBitrateBps())

        val high30 = ExportConfig(
            resolutionPreset = ResolutionPreset.P1080,
            fps = 30,
            qualityPreset = VideoQualityPreset.HIGH
        )
        assertEquals(16_000_000, high30.targetVideoBitrateBps())

        val high60 = ExportConfig(
            resolutionPreset = ResolutionPreset.P1080,
            fps = 60,
            qualityPreset = VideoQualityPreset.HIGH
        )
        assertEquals(24_000_000, high60.targetVideoBitrateBps())

        val ultra = ExportConfig(
            resolutionPreset = ResolutionPreset.P1080,
            fps = 30,
            qualityPreset = VideoQualityPreset.ULTRA
        )
        assertEquals(24_000_000, ultra.targetVideoBitrateBps())
        assertEquals(2, ultra.supersampleFactor())
        assertTrue(ultra.estimatedRenderTimeSec(10_000L) > high30.estimatedRenderTimeSec(10_000L))
    }

    @Test
    fun `caption formats round trip SRT VTT and LRC while preserving segment invariants`() {
        val seg1 = com.example.captions.CaptionFormats.buildSegmentWithUniformWords(0.50f, 2.20f, "Langit malam bersinar")
        val seg2 = com.example.captions.CaptionFormats.buildSegmentWithUniformWords(2.40f, 4.10f, "Ikuti irama jantung")
        val track = com.example.model.CaptionTrack(
            language = "id",
            segments = listOf(seg1, seg2)
        )

        for (fmt in com.example.captions.SubtitleFileFormat.entries) {
            val serialized = com.example.captions.CaptionFormats.exportTrack(track, fmt)
            val reimported = com.example.captions.CaptionFormats.importTrack(serialized, "test.${fmt.extension}", "id")
            assertEquals("Segment count mismatch for $fmt", 2, reimported.segments.size)
            assertEquals(seg1.text, reimported.segments[0].text)
            assertEquals(seg2.text, reimported.segments[1].text)
            assertTrue(reimported.segments[0].end <= reimported.segments[1].start + 0.001f)
        }

        // Overlapping input must be clamped cleanly by enforceSegmentInvariants
        val overlapping = listOf(
            com.example.captions.CaptionFormats.buildSegmentWithUniformWords(1.0f, 3.5f, "Pertama"),
            com.example.captions.CaptionFormats.buildSegmentWithUniformWords(2.5f, 4.5f, "Kedua")
        )
        val enforced = com.example.captions.CaptionFormats.enforceSegmentInvariants(overlapping)
        assertTrue("Expected seg0.end <= seg1.start", enforced[0].end <= enforced[1].start + 0.001f)
        for (seg in enforced) {
            for (w in seg.words) {
                assertTrue(w.start >= seg.start - 0.001f)
                assertTrue(w.end <= seg.end + 0.001f)
            }
        }
    }

    @Test
    fun `lyrics aligner uses DP matching and interpolates unmatched spans with low confidence`() {
        val timedAsr = listOf(
            com.example.model.CaptionWord("cahaya", 1.0f, 1.4f, 0.9f),
            com.example.model.CaptionWord("malam", 1.5f, 1.9f, 0.9f),
            com.example.model.CaptionWord("bersinar", 3.2f, 3.8f, 0.9f)
        )
        val aligned = com.example.captions.LyricsAligner.alignLyricsToTimedWords(
            rawLyrics = "Cahaya malem yang tak terduga bersinar",
            timedWords = timedAsr,
            fallbackDurationSec = 5.0f
        )
        assertEquals(6, aligned.size)
        // "Cahaya" exact match
        assertEquals(1.0f, aligned[0].start, 0.01f)
        // "malem" fuzzy match >= 0.55 against "malam"
        assertEquals(1.5f, aligned[1].start, 0.01f)
        // Unmatched middle words "yang", "tak", "terduga" interpolated with 0.28f confidence
        assertEquals(0.28f, aligned[2].confidence, 0.01f)
        assertEquals(0.28f, aligned[3].confidence, 0.01f)
        assertEquals(0.28f, aligned[4].confidence, 0.01f)
        assertTrue(aligned[2].start >= aligned[1].end - 0.01f)
        assertTrue(aligned[4].end <= aligned[5].start + 0.01f)
        // "bersinar" exact match
        assertEquals(3.2f, aligned[5].start, 0.01f)

        val segs = com.example.captions.CaptionSegmenter.segmentWords(
            aligned,
            com.example.model.CaptionSegmentMode.SHORT_FORM,
            9,
            16
        )
        assertTrue(segs.isNotEmpty())
        val realigned = com.example.captions.LyricsAligner.realignSelectionBetweenAnchors(
            segments = segs,
            startSegmentIndex = 0,
            endSegmentIndex = 0,
            editedText = "Cahaya malam baru"
        )
        assertTrue(realigned.isNotEmpty())
        assertTrue(realigned.first().text.contains("Cahaya"))
    }

    @Test
    fun `caption segmenter respects WORD_BY_WORD and STANDARD two-line caps`() {
        val words = (0 until 10).map { i ->
            com.example.model.CaptionWord(
                text = "kata$i",
                start = i * 0.25f,
                end = i * 0.25f + 0.20f
            )
        }
        val wordByWord = com.example.captions.CaptionSegmenter.segmentWords(
            words,
            com.example.model.CaptionSegmentMode.WORD_BY_WORD
        )
        assertEquals(10, wordByWord.size)

        val standard = com.example.captions.CaptionSegmenter.segmentWords(
            words,
            com.example.model.CaptionSegmentMode.STANDARD,
            9,
            16
        )
        assertTrue(standard.isNotEmpty())
        standard.forEach { seg ->
            assertTrue("STANDARD must stay within 2 lines", seg.text.lines().size <= 2)
        }
    }

    @Test
    fun `vocal onset generator detects vocal phrases and maps lyrics on worker dispatcher`() = kotlinx.coroutines.runBlocking {
        val sr = 44100
        val totalFrames = sr * 3
        val left = FloatArray(totalFrames)
        val right = FloatArray(totalFrames)
        // Phrase 1: 0.2s..0.9s; Phrase 2: 1.6s..2.5s
        for (i in (sr * 0.2).toInt() until (sr * 0.9).toInt()) {
            val s = (sin(2.0 * PI * 300.0 * i / sr) * 0.6).toFloat()
            left[i] = s; right[i] = s
        }
        for (i in (sr * 1.6).toInt() until (sr * 2.5).toInt()) {
            val s = (sin(2.0 * PI * 350.0 * i / sr) * 0.6).toFloat()
            left[i] = s; right[i] = s
        }
        val pcm = ProcessedPcmAudio(left, right, sr, 2)
        val track = com.example.captions.VocalOnsetCaptionGenerator.generateFromAudioAndOptionalLyrics(
            pcm = pcm,
            durationMs = 3000L,
            language = "id",
            source = com.example.model.CaptionSourceKind.VOCAL,
            engine = com.example.model.CaptionEngineKind.ON_DEVICE_VAD_LYRICS,
            pastedLyrics = "Baris pertama lagu\nBaris kedua lagu",
            segmentMode = com.example.model.CaptionSegmentMode.SHORT_FORM,
            aspectW = 9,
            aspectH = 16,
            onStageProgress = { _, _ -> }
        )
        assertTrue("Expected 2+ segments mapped across vocal phrases", track.segments.size >= 2)
        assertTrue(track.segments.first().start >= 0.1f)
    }

    @Test
    fun `local ai caption engine resamples 44100Hz stereo float PCM to 16kHz mono PCM16 with peak normalization`() {
        val quietPcm = generateSinePcm(freqHz = 440.0, sampleRate = 44100, durationSec = 1.0, amplitude = 0.05f)
        val pcm16Bytes = com.example.captions.LocalAiCaptionEngine.resampleTo16kMonoPcm16Bytes(quietPcm)

        // 1.0 second at 16kHz mono 16-bit = 32000 bytes
        assertEquals(32_000, pcm16Bytes.size)

        val bb = ByteBuffer.wrap(pcm16Bytes).order(ByteOrder.LITTLE_ENDIAN)
        var maxAbsSample = 0
        while (bb.hasRemaining()) {
            val sample = abs(bb.short.toInt())
            if (sample > maxAbsSample) maxAbsSample = sample
        }
        // 0.05f * capped 8.0f gain = 0.40f * 32767 ~= 13107
        assertTrue(
            "Expected quiet audio to be gain-boosted cleanly without clipping, got peak=$maxAbsSample",
            maxAbsSample in 10_000..30_000
        )

        val emptyBytes = com.example.captions.LocalAiCaptionEngine.resampleTo16kMonoPcm16Bytes(
            ProcessedPcmAudio(FloatArray(0), FloatArray(0), 44100, 1)
        )
        assertEquals(0, emptyBytes.size)
    }
}


