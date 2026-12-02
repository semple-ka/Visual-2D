package com.example

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.ProjectPackageManager
import com.example.data.ProjectRepository
import com.example.data.PulseCanvasDatabase
import com.example.export.ExportCapabilityInspector
import com.example.model.AssetType
import com.example.model.AudioExportFormat
import com.example.model.ExportConfig
import com.example.model.ExportTarget
import com.example.model.MediaAsset
import com.example.model.PresetCatalog
import com.example.model.VideoCodecOption
import com.example.model.VideoContainer
import kotlinx.coroutines.runBlocking
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    private lateinit var context: Context
    private lateinit var db: PulseCanvasDatabase
    private lateinit var repository: ProjectRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, PulseCanvasDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = ProjectRepository(context, db.projectDao())
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `app name matches PulseCanvas Studio`() {
        val appName = context.getString(R.string.app_name)
        assertEquals("PulseCanvas Studio", appName)
    }

    @Test
    fun `room repository round trip saves loads duplicates and deletes project`() = runBlocking {
        val starter = PresetCatalog.createProjectFromPreset(PresetCatalog.starterPresets[0], "Nightwave Test")
        repository.saveProject(starter)

        val loaded = repository.loadProject(starter.id)
        assertNotNull(loaded)
        assertEquals("Nightwave Test", loaded?.name)
        assertEquals(starter.layers.size, loaded?.layers?.size)

        val duplicate = repository.duplicateProject(starter.id)
        assertNotNull(duplicate)
        assertTrue(duplicate!!.name.contains("Copy"))

        repository.deleteProject(starter.id)
        assertNull(repository.loadProject(starter.id))
        assertNotNull(repository.loadProject(duplicate.id))
    }

    @Test
    fun `export capability inspector guarantees MP3 and WAV and catches invalid container pairing`() {
        val inspector = ExportCapabilityInspector(context)

        val mp3Caps = inspector.inspectCapabilities(
            ExportConfig(target = ExportTarget.AUDIO_ONLY, audioFormat = AudioExportFormat.MP3, mp3BitrateKbps = 320)
        )
        assertTrue(mp3Caps.audioFormatSupport[AudioExportFormat.MP3]?.supported == true)
        assertTrue(mp3Caps.audioFormatSupport[AudioExportFormat.WAV]?.supported == true)
        assertTrue(mp3Caps.selectedConfigSupported)

        val mismatchedVideo = inspector.inspectCapabilities(
            ExportConfig(
                target = ExportTarget.VIDEO_WITH_AUDIO,
                container = VideoContainer.WEBM,
                videoCodec = VideoCodecOption.H264
            )
        )
        assertFalse(mismatchedVideo.selectedConfigSupported)
        assertNotNull(mismatchedVideo.blockingReason)
    }

    @Test
    fun `project package manager exports and reimports portable pulsecanvas archive with assets`() = runBlocking {
        val packageManager = ProjectPackageManager(context, repository)
        val starter = PresetCatalog.createProjectFromPreset(PresetCatalog.starterPresets[1], "Archive Test")
        val assetsDir = repository.getProjectAssetsDir(starter.id)
        val sampleAssetFile = File(assetsDir, "tone.wav").apply {
            writeBytes(byteArrayOf(0x52, 0x49, 0x46, 0x46, 1, 2, 3, 4))
        }
        val projectWithAsset = starter.copy(
            assets = listOf(
                MediaAsset(
                    id = "asset-1",
                    displayName = "tone.wav",
                    type = AssetType.AUDIO,
                    localPath = sampleAssetFile.absolutePath,
                    mimeType = "audio/wav",
                    sizeBytes = 8L,
                    durationMs = 1000L
                )
            ),
            primaryAudioAssetId = "asset-1"
        )
        repository.saveProject(projectWithAsset)

        val pkgFile = File(context.cacheDir, "archive_test.pulsecanvas")
        try {
            val exportRes = packageManager.exportPackageToUri(projectWithAsset, Uri.fromFile(pkgFile))
            assertTrue("Package export failed: ${exportRes.exceptionOrNull()}", exportRes.isSuccess)
            assertTrue(pkgFile.exists() && pkgFile.length() > 0L)

            val importRes = packageManager.importPackageFromUri(Uri.fromFile(pkgFile))
            assertTrue("Package import failed: ${importRes.exceptionOrNull()}", importRes.isSuccess)
            val result = importRes.getOrThrow()
            assertEquals(0, result.missingAssetCount)
            assertTrue(result.project.name.contains("Archive Test"))
            assertEquals(1, result.project.assets.size)
            val restoredFile = File(result.project.assets.first().localPath)
            assertTrue(restoredFile.exists())
            assertEquals(8L, restoredFile.length())
        } finally {
            pkgFile.delete()
        }
    }

    @Test
    fun `export foreground service declares mediaProcessing and dataSync types in manifest`() {
        val component = android.content.ComponentName(context, com.example.export.ExportForegroundService::class.java)
        val serviceInfo = context.packageManager.getServiceInfo(component, 0)
        val fgsType = serviceInfo.foregroundServiceType
        assertTrue(
            "Expected FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING bit to be set in manifest",
            (fgsType and android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING) != 0
        )
        assertTrue(
            "Expected FOREGROUND_SERVICE_TYPE_DATA_SYNC bit to be set in manifest for Android 14 compatibility",
            (fgsType and android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC) != 0
        )
    }

    @Test
    fun `low memory 192MB device caps 4K export and warns on 1080p`() {
        val inspector = ExportCapabilityInspector(context)
        val fourK = ExportConfig(
            target = ExportTarget.VIDEO_WITH_AUDIO,
            resolutionPreset = com.example.model.ResolutionPreset.P2160_4K
        )
        val caps4k = inspector.inspectCapabilities(fourK, overrideMemoryClassMb = 192, overrideEffectiveHeapMb = 256)
        assertTrue(caps4k.isLowMemoryDevice)
        assertFalse("4K should be blocked by OOM safety cap on 192MB device", caps4k.selectedConfigSupported)
        assertTrue(caps4k.blockingReason?.contains("OOM Safety Cap") == true)

        val fhd = ExportConfig(
            target = ExportTarget.VIDEO_WITH_AUDIO,
            resolutionPreset = com.example.model.ResolutionPreset.P1080
        )
        val caps1080 = inspector.inspectCapabilities(fhd, overrideMemoryClassMb = 192, overrideEffectiveHeapMb = 256)
        assertTrue(caps1080.resolutionWarnings.any { it.contains("Low-memory warning") })
    }

    @Test
    fun `composition renderer renders custom font typography and supports canvas tap hit testing`() {
        val project = PresetCatalog.createProjectFromPreset(PresetCatalog.starterPresets.first())
        val typoLayer = project.layers.first { it.type == com.example.model.LayerType.TYPOGRAPHY }
        val customized = project.copy(
            layers = project.layers.map {
                if (it.id == typoLayer.id) it.copy(
                    style = it.style.copy(
                        textContent = "Tate McRae - Housewife",
                        fontFamily = com.example.model.TypographyFont.JETBRAINS_MONO,
                        fontSizeSp = 34f
                    )
                ) else it
            }
        )
        val renderer = com.example.renderer.CompositionRenderer(
            evaluator = com.example.renderer.AudioReactiveEvaluator(),
            context = context
        )
        val bmp = android.graphics.Bitmap.createBitmap(720, 405, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bmp)
        renderer.renderComposition(
            canvas = canvas,
            width = 720,
            height = 405,
            project = customized,
            frame = com.example.audio.AudioAnalysisFrame(),
            timeMs = 0L,
            selectedLayerId = typoLayer.id,
            showSelectionOverlay = true,
            isExportMode = false
        )
        // Preset Track Title sits at normalized (x = 0.5f, y = 0.16f) -> (360f, 64.8f)
        val hitId = renderer.hitTestLayer(360f, 65f)
        assertEquals(typoLayer.id, hitId)
        renderer.release()
        bmp.recycle()
    }

    @Test
    fun `template renderer draws all 20 cells and hit tests picker grid accurately`() {
        val tmplRenderer = com.example.renderer.TemplateRenderer()
        val bmp = android.graphics.Bitmap.createBitmap(800, 1000, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bmp)
        val frame = com.example.audio.AudioAnalysisFrame(
            rms = 0.5f,
            spectrumBins = FloatArray(64) { 0.4f },
            bandEnergies = mapOf("bass" to 0.6f, "high_mid" to 0.4f, "presence" to 0.3f)
        )

        val ops = tmplRenderer.renderTemplatePickerGrid(
            canvas = canvas,
            width = 800f,
            height = 1000f,
            columns = 4,
            frame = frame,
            beatTimestampsMs = listOf(0L, 500L),
            timeMs = 600L,
            coverBitmap = null,
            selectedTemplate = com.example.model.VisualTemplateId.T2_HORNS,
            selectedVariant = com.example.model.TemplateVariantId.V3_CYAN_ACCENT
        )
        assertTrue("Expected positive draw ops from 20-cell picker grid", ops >= 20)

        // Tap top-left cell -> T1_BLOB, V1_FRINGE
        val topLeftHit = tmplRenderer.hitTestPickerCell(100f, 100f, 800f, 1000f, columns = 4)
        assertEquals(
            com.example.model.VisualTemplateId.T1_BLOB to com.example.model.TemplateVariantId.V1_FRINGE,
            topLeftHit
        )

        // Tap bottom-right cell -> T5_TRIANGLE, V4_WARM
        val bottomRightHit = tmplRenderer.hitTestPickerCell(700f, 900f, 800f, 1000f, columns = 4)
        assertEquals(
            com.example.model.VisualTemplateId.T5_TRIANGLE to com.example.model.TemplateVariantId.V4_WARM,
            bottomRightHit
        )
        bmp.recycle()
    }

    @Test
    fun `composition renderer enforces single active visual and captions last with loop count 1`() {
        val base = PresetCatalog.createProjectFromPreset(PresetCatalog.starterPresets.first())
        val captionSeg = com.example.captions.CaptionFormats.buildSegmentWithUniformWords(0f, 4f, "Subtitel Aktif")
        val captionTrack = com.example.model.CaptionTrack(
            id = "track-1",
            segments = listOf(captionSeg)
        )
        val project = base.copy(
            templateConfig = com.example.model.TemplateConfig(
                templateId = com.example.model.VisualTemplateId.T4_SQUARE_SLIVERS,
                variantId = com.example.model.TemplateVariantId.V1_FRINGE,
                backgroundKind = com.example.model.BackgroundKind.GRADIENT
            ),
            captionTracks = listOf(captionTrack),
            activeCaptionTrackId = "track-1"
        )
        val renderer = com.example.renderer.CompositionRenderer(context = context)
        val bmp = android.graphics.Bitmap.createBitmap(720, 405, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bmp)
        renderer.renderComposition(
            canvas = canvas,
            width = 720,
            height = 405,
            project = project,
            frame = com.example.audio.AudioAnalysisFrame(spectrumBins = FloatArray(64) { 0.5f }),
            timeMs = 500L,
            selectedLayerId = com.example.renderer.CompositionRenderer.TEMPLATE_HIT_ID,
            showSelectionOverlay = true,
            isExportMode = false
        )
        val telemetry = renderer.getLastTelemetry()
        assertEquals(1, telemetry.renderLoopCount)
        assertTrue("Expected draw calls > 3 when template + captions active", telemetry.drawCalls > 3)
        // Center tap should hit the active template
        assertEquals(
            com.example.renderer.CompositionRenderer.TEMPLATE_HIT_ID,
            renderer.hitTestLayer(360f, 202f)
        )
        renderer.release()
        bmp.recycle()
    }

    @Test
    fun `local ai caption engine parses Vosk word timestamps JSON and rejects malformed input safely`() {
        val sampleJson = """
            {
              "result": [
                {"conf": 0.96, "end": 0.62, "start": 0.21, "word": "hello"},
                {"conf": 0.88, "end": 1.15, "start": 0.66, "word": "world"}
              ],
              "text": "hello world"
            }
        """.trimIndent()

        val words = com.example.captions.LocalAiCaptionEngine.parseVoskWordsJson(sampleJson)
        assertEquals(2, words.size)
        assertEquals("hello", words[0].text)
        assertEquals(0.21f, words[0].start, 0.001f)
        assertEquals(0.62f, words[0].end, 0.001f)
        assertEquals(0.96f, words[0].confidence, 0.001f)
        assertEquals("world", words[1].text)
        assertEquals(0.66f, words[1].start, 0.001f)
        assertEquals(1.15f, words[1].end, 0.001f)

        assertTrue(com.example.captions.LocalAiCaptionEngine.parseVoskWordsJson("").isEmpty())
        assertTrue(com.example.captions.LocalAiCaptionEngine.parseVoskWordsJson("{bad json").isEmpty())
    }

    @Test
    fun `local vosk model manager validates conf and am directories resolves language and deletes cleanly`() {
        val root = com.example.captions.LocalVoskModelManager.getModelsRootDir(context)
        val enSpec = com.example.captions.LocalVoskModelCatalog.models.first { it.languageCode == "en" }
        val enDir = File(root, enSpec.id)
        val invalidDir = File(root, "broken-model")
        try {
            File(enDir, "conf").mkdirs()
            File(enDir, "am").mkdirs()
            File(enDir, "conf/model.conf").writeText("beam=13.0")

            File(invalidDir, "conf").mkdirs() // Missing am/ or graph/

            assertTrue(com.example.captions.LocalVoskModelManager.isValidVoskModelDir(enDir))
            assertFalse(com.example.captions.LocalVoskModelManager.isValidVoskModelDir(invalidDir))

            val statuses = com.example.captions.LocalVoskModelManager.listModelStatuses(context)
            val enStatus = statuses.first { it.spec.id == enSpec.id }
            assertTrue(enStatus.isInstalled)
            assertTrue(enStatus.installedSizeBytes > 0L)

            val resolved = com.example.captions.LocalVoskModelManager.resolveInstalledModelDir(context, "en")
            assertEquals(enDir.absolutePath, resolved?.absolutePath)

            assertTrue(com.example.captions.LocalVoskModelManager.deleteModel(context, enSpec.id))
            assertFalse(com.example.captions.LocalVoskModelManager.isValidVoskModelDir(enDir))
        } finally {
            enDir.deleteRecursively()
            invalidDir.deleteRecursively()
        }
    }

    @Test
    fun `firebase declined caption repository returns clear unavailable notice without crashing`() = runBlocking {
        val repo = com.example.captions.FirebaseDeclinedCaptionAiRepository()
        assertFalse(repo.isCloudAiAvailable)
        assertTrue(repo.unavailableNotice.contains("Firebase", ignoreCase = true))

        val res = repo.generateCloudCaptions(
            pcm = null,
            durationMs = 5_000L,
            language = "id",
            source = com.example.model.CaptionSourceKind.VOCAL,
            pastedLyrics = "",
            segmentMode = com.example.model.CaptionSegmentMode.SHORT_FORM,
            aspectW = 9,
            aspectH = 16,
            onStageProgress = { _, _ -> }
        )
        assertTrue(res.isFailure)
        assertTrue(res.exceptionOrNull()?.message?.contains("Firebase", ignoreCase = true) == true)
    }

    @Test
    fun `audio decoder handles WAV with zero-size unknown chunk without infinite loop`() = runBlocking {
        val wavFile = File(context.cacheDir, "zero_chunk_test.wav")
        try {
            // RIFF header + fmt (16 bytes) + JUNK (0 bytes) + data (8 bytes: 2 stereo 16-bit frames)
            val totalRiffSize = 4 + (8 + 16) + (8 + 0) + (8 + 8)
            val bb = java.nio.ByteBuffer.allocate(8 + totalRiffSize).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            bb.put("RIFF".toByteArray(Charsets.US_ASCII))
            bb.putInt(totalRiffSize)
            bb.put("WAVE".toByteArray(Charsets.US_ASCII))
            bb.put("fmt ".toByteArray(Charsets.US_ASCII))
            bb.putInt(16)
            bb.putShort(1) // PCM
            bb.putShort(2) // stereo
            bb.putInt(44100)
            bb.putInt(44100 * 4)
            bb.putShort(4)
            bb.putShort(16)
            bb.put("JUNK".toByteArray(Charsets.US_ASCII))
            bb.putInt(0) // 0-size chunk before data
            bb.put("data".toByteArray(Charsets.US_ASCII))
            bb.putInt(8)
            bb.putShort(16384); bb.putShort(-16384)
            bb.putShort(8192); bb.putShort(-8192)
            wavFile.writeBytes(bb.array())

            val decoder = com.example.audio.AudioDecoder()
            val res = decoder.decodeToPcm(wavFile.absolutePath)
            assertTrue("Expected WAV decode to succeed despite 0-size JUNK chunk: ${res.exceptionOrNull()}", res.isSuccess)
            val bundle = res.getOrThrow()
            assertEquals(2, bundle.pcm.frameCount)
            assertEquals(44100, bundle.pcm.sampleRate)
        } finally {
            wavFile.delete()
        }
    }

    @Test
    fun `caption renderer renders reliably when lineHeight or segment timings change`() {
        val captionRenderer = com.example.captions.CaptionRenderer { _, bold ->
            android.graphics.Typeface.create(android.graphics.Typeface.SANS_SERIF, if (bold) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
        }
        val seg = com.example.captions.CaptionFormats.buildSegmentWithUniformWords(0.2f, 2.2f, "Tes Stabilitas")
        val track = com.example.model.CaptionTrack(id = "t1", segments = listOf(seg))
        val bmp = android.graphics.Bitmap.createBitmap(720, 1280, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bmp)
        try {
            val ops1 = captionRenderer.renderCaptions(
                canvas = canvas,
                width = 720,
                height = 1280,
                track = track,
                globalStyle = com.example.model.CaptionStyleConfig(lineHeight = 1.15f),
                timeMs = 1000L
            )
            assertTrue(ops1 > 0)

            val updatedSeg = com.example.captions.CaptionFormats.buildSegmentWithUniformWords(0.5f, 2.5f, "Tes Stabilitas")
                .copy(id = seg.id)
            val ops2 = captionRenderer.renderCaptions(
                canvas = canvas,
                width = 720,
                height = 1280,
                track = track.copy(segments = listOf(updatedSeg)),
                globalStyle = com.example.model.CaptionStyleConfig(lineHeight = 1.55f),
                timeMs = 1000L
            )
            assertTrue(ops2 > 0)
        } finally {
            captionRenderer.clearCache()
            bmp.recycle()
        }
    }

    @Test
    fun `composition renderer retainAssets evicts removed asset bitmaps safely`() {
        val imgFile = File(context.cacheDir, "retain_test.png")
        val assetBmp = android.graphics.Bitmap.createBitmap(64, 64, android.graphics.Bitmap.Config.ARGB_8888)
        val outBmp = android.graphics.Bitmap.createBitmap(360, 360, android.graphics.Bitmap.Config.ARGB_8888)
        try {
            imgFile.outputStream().use { assetBmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
            val asset = MediaAsset(
                id = "img-1",
                displayName = "retain_test.png",
                type = AssetType.IMAGE,
                localPath = imgFile.absolutePath,
                mimeType = "image/png",
                sizeBytes = imgFile.length()
            )
            val base = PresetCatalog.createProjectFromPreset(PresetCatalog.starterPresets.first())
            val proj = base.copy(
                assets = listOf(asset),
                templateConfig = com.example.model.TemplateConfig(
                    templateId = com.example.model.VisualTemplateId.T1_BLOB,
                    variantId = com.example.model.TemplateVariantId.V1_FRINGE,
                    coverAssetId = asset.id
                )
            )
            val renderer = com.example.renderer.CompositionRenderer(context = context)
            renderer.renderComposition(
                canvas = android.graphics.Canvas(outBmp),
                width = 360,
                height = 360,
                project = proj,
                frame = com.example.audio.AudioAnalysisFrame(),
                timeMs = 0L
            )
            assertTrue(renderer.getLastTelemetry().cachedTextures >= 1)
            renderer.retainAssets(emptyList())
            renderer.renderComposition(
                canvas = android.graphics.Canvas(outBmp),
                width = 360,
                height = 360,
                project = proj.copy(
                    assets = emptyList(),
                    templateConfig = proj.templateConfig.copy(coverAssetId = null)
                ),
                frame = com.example.audio.AudioAnalysisFrame(),
                timeMs = 0L
            )
            assertEquals(0, renderer.getLastTelemetry().cachedTextures)
            renderer.release()
        } finally {
            assetBmp.recycle()
            outBmp.recycle()
            imgFile.delete()
        }
    }
}



