package com.example.captions

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat
import com.example.audio.ProcessedPcmAudio
import com.example.model.CaptionEngineKind
import com.example.model.CaptionSegmentMode
import com.example.model.CaptionSourceKind
import com.example.model.CaptionTrack
import com.example.model.CaptionWord
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.vosk.LibVosk
import org.vosk.LogLevel
import org.vosk.Model
import org.vosk.Recognizer
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.ZipInputStream
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class LocalVoskModelSpec(
    val id: String,
    val displayName: String,
    val languageCode: String,
    val sizeMb: Int,
    val license: String,
    val downloadUrl: String,
    val mirrorUrl: String? = null
)

data class InstalledLocalAiModel(
    val spec: LocalVoskModelSpec,
    val isInstalled: Boolean,
    val installedSizeBytes: Long,
    val directoryPath: String
)

object LocalVoskModelCatalog {
    val models: List<LocalVoskModelSpec> = listOf(
        LocalVoskModelSpec(
            id = "vosk-model-small-en-us-0.15",
            displayName = "Inggris (US) — Offline Ringan",
            languageCode = "en",
            sizeMb = 40,
            license = "Apache 2.0",
            downloadUrl = "https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip",
            mirrorUrl = "https://alphacephei.com/kaldi/models/vosk-model-small-en-us-0.15.zip"
        ),
        LocalVoskModelSpec(
            id = "vosk-model-small-es-0.42",
            displayName = "Spanyol — Offline Ringan",
            languageCode = "es",
            sizeMb = 39,
            license = "Apache 2.0",
            downloadUrl = "https://alphacephei.com/vosk/models/vosk-model-small-es-0.42.zip"
        ),
        LocalVoskModelSpec(
            id = "vosk-model-small-fr-0.22",
            displayName = "Prancis — Offline Ringan",
            languageCode = "fr",
            sizeMb = 41,
            license = "Apache 2.0",
            downloadUrl = "https://alphacephei.com/vosk/models/vosk-model-small-fr-0.22.zip"
        ),
        LocalVoskModelSpec(
            id = "vosk-model-small-de-0.15",
            displayName = "Jerman — Offline Ringan",
            languageCode = "de",
            sizeMb = 45,
            license = "Apache 2.0",
            downloadUrl = "https://alphacephei.com/vosk/models/vosk-model-small-de-0.15.zip"
        ),
        LocalVoskModelSpec(
            id = "vosk-model-small-cn-0.22",
            displayName = "Mandarin — Offline Ringan",
            languageCode = "zh",
            sizeMb = 42,
            license = "Apache 2.0",
            downloadUrl = "https://alphacephei.com/vosk/models/vosk-model-small-cn-0.22.zip"
        )
    )
}

object LocalVoskModelManager {

    private const val MODELS_ROOT_DIR = "local_ai_models"

    fun getModelsRootDir(context: Context): File =
        File(context.filesDir, MODELS_ROOT_DIR).apply { if (!exists()) mkdirs() }

    fun isValidVoskModelDir(dir: File): Boolean {
        if (!dir.exists() || !dir.isDirectory) return false
        val hasConf = File(dir, "conf").isDirectory
        val hasAmOrGraph = File(dir, "am").isDirectory || File(dir, "graph").isDirectory
        return hasConf && hasAmOrGraph
    }

    fun listModelStatuses(context: Context): List<InstalledLocalAiModel> {
        val root = getModelsRootDir(context)
        val catalogItems = LocalVoskModelCatalog.models.map { spec ->
            val dir = File(root, spec.id)
            val installed = isValidVoskModelDir(dir)
            InstalledLocalAiModel(
                spec = spec,
                isInstalled = installed,
                installedSizeBytes = if (installed) directorySizeBytes(dir) else 0L,
                directoryPath = dir.absolutePath
            )
        }
        val knownIds = LocalVoskModelCatalog.models.map { it.id }.toSet()
        val customDirs = root.listFiles()
            ?.filter { it.isDirectory && it.name !in knownIds && isValidVoskModelDir(it) }
            .orEmpty()
            .map { dir ->
                InstalledLocalAiModel(
                    spec = LocalVoskModelSpec(
                        id = dir.name,
                        displayName = "Model Kustom (${dir.name})",
                        languageCode = if (dir.name.contains("id", ignoreCase = true)) "id" else "custom",
                        sizeMb = (directorySizeBytes(dir) / (1024L * 1024L)).toInt().coerceAtLeast(1),
                        license = "Lokal / Pengguna",
                        downloadUrl = ""
                    ),
                    isInstalled = true,
                    installedSizeBytes = directorySizeBytes(dir),
                    directoryPath = dir.absolutePath
                )
            }
        return catalogItems + customDirs
    }

    fun resolveInstalledModelDir(context: Context, languageCode: String): File? {
        val statuses = listModelStatuses(context).filter { it.isInstalled }
        if (statuses.isEmpty()) return null
        val exact = statuses.firstOrNull { it.spec.languageCode.equals(languageCode, ignoreCase = true) }
        return File((exact ?: statuses.first()).directoryPath)
    }

    suspend fun downloadAndInstallModel(
        context: Context,
        spec: LocalVoskModelSpec,
        onProgress: (stage: String, progress: Float) -> Unit
    ): Result<InstalledLocalAiModel> = withContext(Dispatchers.IO) {
        val tempZip = File(context.cacheDir, "${spec.id}_${System.nanoTime()}.zip.tmp")
        val targetDir = File(getModelsRootDir(context), spec.id)
        try {
            onProgress("Menghubungkan ke server model offline...", 0.04f)
            val urls = listOfNotNull(spec.downloadUrl.takeIf { it.isNotBlank() }, spec.mirrorUrl)
            var downloaded = false
            var lastError: Throwable? = null

            for (urlStr in urls) {
                try {
                    downloadUrlToFile(urlStr, tempZip) { bytesRead, contentLen ->
                        val frac = if (contentLen > 0L) (bytesRead.toFloat() / contentLen.toFloat()).coerceIn(0f, 1f) else 0.5f
                        val mb = bytesRead / (1024f * 1024f)
                        onProgress(
                            String.format(Locale.US, "Mengunduh %s (%.1f MB)...", spec.id, mb),
                            0.05f + frac * 0.65f
                        )
                    }
                    downloaded = true
                    break
                } catch (ce: CancellationException) {
                    throw ce
                } catch (t: Throwable) {
                    lastError = t
                    tempZip.delete()
                }
            }

            if (!downloaded) {
                return@withContext Result.failure(
                    IllegalStateException(lastError?.localizedMessage ?: "Gagal mengunduh model AI lokal.")
                )
            }

            onProgress("Mengekstrak arsip model AI lokal...", 0.74f)
            FileInputStream(tempZip).use { fis ->
                extractZipIntoModelDir(fis, targetDir) { extractFrac ->
                    onProgress("Mengekstrak bobot jaringan saraf...", 0.75f + extractFrac * 0.22f)
                }
            }

            if (!isValidVoskModelDir(targetDir)) {
                targetDir.deleteRecursively()
                return@withContext Result.failure(
                    IllegalStateException("Struktur folder model Vosk tidak valid (folder conf/ & am/ tidak ditemukan).")
                )
            }

            onProgress("Model AI lokal siap digunakan offline.", 1.0f)
            Result.success(
                InstalledLocalAiModel(
                    spec = spec,
                    isInstalled = true,
                    installedSizeBytes = directorySizeBytes(targetDir),
                    directoryPath = targetDir.absolutePath
                )
            )
        } catch (ce: CancellationException) {
            targetDir.deleteRecursively()
            throw ce
        } catch (t: Throwable) {
            targetDir.deleteRecursively()
            Result.failure(t)
        } finally {
            tempZip.delete()
        }
    }

    suspend fun importModelZipFromUri(
        context: Context,
        uri: Uri,
        onProgress: (stage: String, progress: Float) -> Unit
    ): Result<InstalledLocalAiModel> = withContext(Dispatchers.IO) {
        val rawName = uri.lastPathSegment?.substringAfterLast('/')?.substringBeforeLast('.')
            ?.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            ?.ifBlank { "custom-vosk-model" }
            ?: "custom-vosk-model"
        val targetDir = File(getModelsRootDir(context), rawName)
        try {
            onProgress("Membaca file ZIP model AI lokal...", 0.20f)
            context.contentResolver.openInputStream(uri)?.use { input ->
                extractZipIntoModelDir(input, targetDir) { frac ->
                    onProgress("Mengekstrak model AI lokal...", 0.25f + frac * 0.70f)
                }
            } ?: return@withContext Result.failure(IllegalStateException("Tidak dapat membuka file ZIP model."))

            if (!isValidVoskModelDir(targetDir)) {
                targetDir.deleteRecursively()
                return@withContext Result.failure(
                    IllegalStateException("Arsip ZIP bukan model Vosk yang valid (harus berisi folder conf/ dan am/ atau graph/).")
                )
            }
            onProgress("Model lokal kustom siap dipakai offline.", 1.0f)
            val status = listModelStatuses(context).firstOrNull { it.directoryPath == targetDir.absolutePath }
                ?: return@withContext Result.failure(IllegalStateException("Gagal memverifikasi model terpasang."))
            Result.success(status)
        } catch (ce: CancellationException) {
            targetDir.deleteRecursively()
            throw ce
        } catch (t: Throwable) {
            targetDir.deleteRecursively()
            Result.failure(t)
        }
    }

    fun deleteModel(context: Context, modelId: String): Boolean {
        val dir = File(getModelsRootDir(context), modelId)
        return if (dir.exists()) dir.deleteRecursively() else false
    }

    private suspend fun downloadUrlToFile(
        urlStr: String,
        outFile: File,
        onProgress: (bytesRead: Long, contentLength: Long) -> Unit
    ) {
        var currentUrl = urlStr
        var connection: HttpURLConnection? = null
        try {
            for (hop in 0 until 5) {
                currentCoroutineContext().ensureActive()
                val url = URL(currentUrl)
                connection = (url.openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = true
                    connectTimeout = 15_000
                    readTimeout = 30_000
                    setRequestProperty("User-Agent", "PulseCanvasStudio/1.0")
                }
                val code = connection.responseCode
                if (code in 300..399) {
                    val next = connection.getHeaderField("Location")
                    connection.disconnect()
                    if (next.isNullOrBlank()) error("Redirect gagal saat mengunduh model")
                    currentUrl = next
                    continue
                }
                if (code !in 200..299) {
                    error("HTTP $code saat mengunduh model")
                }
                val total = connection.contentLengthLong
                BufferedInputStream(connection.inputStream, 32 * 1024).use { input ->
                    FileOutputStream(outFile).use { output ->
                        val buf = ByteArray(32 * 1024)
                        var copied = 0L
                        var lastProgressMs = 0L
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val n = input.read(buf)
                            if (n < 0) break
                            output.write(buf, 0, n)
                            copied += n
                            val nowMs = System.currentTimeMillis()
                            if (nowMs - lastProgressMs >= 100L) {
                                lastProgressMs = nowMs
                                onProgress(copied, total)
                            }
                        }
                        onProgress(copied, total)
                    }
                }
                return
            }
            error("Terlalu banyak pengalihan URL saat mengunduh model")
        } finally {
            connection?.disconnect()
        }
    }

    private suspend fun extractZipIntoModelDir(
        zipStream: InputStream,
        destDir: File,
        onProgress: (Float) -> Unit
    ) {
        if (destDir.exists()) destDir.deleteRecursively()
        val stagingDir = File(destDir.parentFile, "${destDir.name}_staging_${System.nanoTime()}")
        stagingDir.mkdirs()
        try {
            val canonicalRoot = stagingDir.canonicalPath + File.separator
            var entriesProcessed = 0
            ZipInputStream(BufferedInputStream(zipStream, 32 * 1024)).use { zis ->
                val buf = ByteArray(16 * 1024)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val entry = zis.nextEntry ?: break
                    val outFile = File(stagingDir, entry.name)
                    if (!outFile.canonicalPath.startsWith(canonicalRoot)) {
                        throw SecurityException("Entri ZIP tidak valid: ${entry.name}")
                    }
                    if (entry.isDirectory) {
                        outFile.mkdirs()
                    } else {
                        outFile.parentFile?.mkdirs()
                        FileOutputStream(outFile).use { fos ->
                            while (true) {
                                val r = zis.read(buf)
                                if (r < 0) break
                                fos.write(buf, 0, r)
                            }
                        }
                    }
                    zis.closeEntry()
                    entriesProcessed++
                    if (entriesProcessed % 8 == 0) {
                        onProgress((entriesProcessed / 120f).coerceIn(0.05f, 0.95f))
                    }
                }
            }
            // Flatten single nested root directory if present (e.g. vosk-model-small-en-us-0.15/conf/...)
            val topFiles = stagingDir.listFiles().orEmpty()
            val sourceRoot = if (topFiles.size == 1 && topFiles[0].isDirectory && !isValidVoskModelDir(stagingDir)) {
                topFiles[0]
            } else {
                stagingDir
            }
            if (!sourceRoot.renameTo(destDir)) {
                sourceRoot.copyRecursively(destDir, overwrite = true)
            }
            onProgress(1.0f)
        } finally {
            stagingDir.deleteRecursively()
        }
    }

    private fun directorySizeBytes(dir: File): Long {
        if (!dir.exists()) return 0L
        var total = 0L
        dir.walkTopDown().forEach { f ->
            if (f.isFile) total += f.length()
        }
        return total
    }
}

/**
 * Pure local on-device AI Automatic Speech Recognition engine:
 * 1) Offline neural ASR via Vosk (Kaldi TDNN + RNNLM) with word-level timestamps directly from decoded PCM audio.
 * 2) Android on-device SpeechRecognizer with API 33+ EXTRA_AUDIO_SOURCE PCM pipe fallback.
 */
object LocalAiCaptionEngine {

    const val TARGET_ASR_SAMPLE_RATE = 16_000

    /**
     * Resamples arbitrary mono/stereo [ProcessedPcmAudio] cleanly into 16 kHz 16-bit LE mono PCM bytes
     * with adaptive peak normalization so soft vocals transcribe reliably.
     */
    fun resampleTo16kMonoPcm16Bytes(pcm: ProcessedPcmAudio): ByteArray {
        val srcFrames = pcm.frameCount
        if (srcFrames <= 0 || pcm.sampleRate <= 0) return ByteArray(0)
        val outFrames = ((srcFrames.toDouble() * TARGET_ASR_SAMPLE_RATE) / pcm.sampleRate.toDouble())
            .toInt()
            .coerceAtLeast(1)

        // Compute peak amplitude in source to apply safe gain normalization up to 0.90
        var peak = 1e-4f
        val stepScan = max(1, srcFrames / 40_000)
        var scanIdx = 0
        while (scanIdx < srcFrames) {
            val s = if (pcm.channels == 1) pcm.left[scanIdx] else 0.5f * (pcm.left[scanIdx] + pcm.right[scanIdx])
            val a = abs(s)
            if (a > peak) peak = a
            scanIdx += stepScan
        }
        val gain = (0.90f / peak).coerceIn(1.0f, 8.0f)

        val outBytes = ByteArray(outFrames * 2)
        val ratio = pcm.sampleRate.toDouble() / TARGET_ASR_SAMPLE_RATE.toDouble()
        for (i in 0 until outFrames) {
            val srcPos = i * ratio
            val i0 = srcPos.toInt().coerceIn(0, srcFrames - 1)
            val i1 = (i0 + 1).coerceIn(0, srcFrames - 1)
            val frac = (srcPos - i0).toFloat()
            val s0 = if (pcm.channels == 1) pcm.left[i0] else 0.5f * (pcm.left[i0] + pcm.right[i0])
            val s1 = if (pcm.channels == 1) pcm.left[i1] else 0.5f * (pcm.left[i1] + pcm.right[i1])
            val interp = ((s0 + (s1 - s0) * frac) * gain).coerceIn(-1f, 1f)
            val pcm16 = (interp * 32767f).roundToInt().coerceIn(-32768, 32767)
            outBytes[i * 2] = (pcm16 and 0xFF).toByte()
            outBytes[i * 2 + 1] = ((pcm16 shr 8) and 0xFF).toByte()
        }
        return outBytes
    }

    /**
     * Parses Vosk JSON recognizer results (`{"result": [{"conf": 0.98, "start": 1.1, "end": 1.5, "word": "hi"}], "text": "hi"}`)
     * into timed [CaptionWord] entries.
     */
    fun parseVoskWordsJson(jsonString: String): List<CaptionWord> {
        if (jsonString.isBlank()) return emptyList()
        return try {
            val root = JSONObject(jsonString)
            val arr = root.optJSONArray("result") ?: return emptyList()
            val out = ArrayList<CaptionWord>(arr.length())
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val word = item.optString("word", "").trim()
                if (word.isEmpty()) continue
                val start = item.optDouble("start", 0.0).toFloat().coerceAtLeast(0f)
                val end = item.optDouble("end", (start + 0.12f).toDouble()).toFloat().coerceAtLeast(start + 0.04f)
                val conf = item.optDouble("conf", 0.85).toFloat().coerceIn(0f, 1f)
                out.add(CaptionWord(text = word, start = start, end = end, confidence = conf))
            }
            out
        } catch (_: Throwable) {
            emptyList()
        }
    }

    /**
     * Runs offline Vosk neural ASR directly on the project's decoded audio PCM on a single-threaded native executor.
     */
    suspend fun transcribePcmWithVosk(
        context: Context,
        pcm: ProcessedPcmAudio?,
        durationMs: Long,
        language: String,
        source: CaptionSourceKind,
        pastedLyrics: String,
        segmentMode: CaptionSegmentMode,
        aspectW: Int,
        aspectH: Int,
        onStageProgress: (stage: String, progress: Float) -> Unit
    ): Result<CaptionTrack> {
        if (pcm == null || pcm.frameCount <= 0) {
            return Result.failure(IllegalStateException("Belum ada trek audio yang dimuat untuk ditranskripsi oleh AI Lokal."))
        }
        val modelDir = LocalVoskModelManager.resolveInstalledModelDir(context, language)
            ?: return Result.failure(
                IllegalStateException(
                    "Model AI Lokal Vosk belum terpasang. Klik 'Unduh Model (~40 MB)' atau 'Impor Model .ZIP' di bawah."
                )
            )

        val singleThreadExecutor = Executors.newSingleThreadExecutor { r ->
            Thread(r, "PulseCanvas-VoskAI").apply { isDaemon = true }
        }
        val dispatcher = singleThreadExecutor.asCoroutineDispatcher()
        return try {
            withContext(dispatcher) {
                onStageProgress("Menyiapkan audio 16kHz untuk AI Lokal...", 0.08f)
                val pcm16Bytes = resampleTo16kMonoPcm16Bytes(pcm)
                if (pcm16Bytes.isEmpty()) {
                    return@withContext Result.failure(IllegalStateException("Buffer audio kosong."))
                }

                onStageProgress("Memuat model jaringan saraf Vosk (${modelDir.name})...", 0.16f)
                runCatching { LibVosk.setLogLevel(LogLevel.WARNINGS) }

                val recognizedWords = ArrayList<CaptionWord>(128)
                var voskModel: Model? = null
                var recognizer: Recognizer? = null
                try {
                    voskModel = Model(modelDir.absolutePath)
                    recognizer = Recognizer(voskModel, TARGET_ASR_SAMPLE_RATE.toFloat()).apply {
                        setWords(true)
                    }

                    val chunkSize = 4096 // 128 ms of 16kHz 16-bit mono
                    var offset = 0
                    val total = pcm16Bytes.size
                    val chunkBuf = ByteArray(chunkSize)
                    var lastReportedBucket = -1

                    while (offset < total) {
                        currentCoroutineContext().ensureActive()
                        val count = min(chunkSize, total - offset)
                        System.arraycopy(pcm16Bytes, offset, chunkBuf, 0, count)
                        if (recognizer.acceptWaveForm(chunkBuf, count)) {
                            recognizedWords.addAll(parseVoskWordsJson(recognizer.result))
                        }
                        offset += count
                        val frac = offset.toFloat() / total.toFloat()
                        val bucket = (frac * 25).toInt()
                        if (bucket != lastReportedBucket) {
                            lastReportedBucket = bucket
                            onStageProgress(
                                "AI Lokal mentranskrip audio (${(frac * 100).roundToInt()}%)...",
                                0.20f + frac * 0.65f
                            )
                        }
                    }

                    recognizedWords.addAll(parseVoskWordsJson(recognizer.finalResult))
                } finally {
                    runCatching { recognizer?.close() }
                    runCatching { voskModel?.close() }
                }

                currentCoroutineContext().ensureActive()
                val durationSec = (pcm.durationMs.coerceAtLeast(durationMs).coerceAtLeast(1000L)) / 1000f
                val finalWords: List<CaptionWord> = when {
                    pastedLyrics.isNotBlank() && recognizedWords.isNotEmpty() -> {
                        onStageProgress("Menyelaraskan lirik ke timestamp AI...", 0.90f)
                        LyricsAligner.alignLyricsToTimedWords(pastedLyrics, recognizedWords, durationSec)
                    }
                    recognizedWords.isNotEmpty() -> recognizedWords
                    pastedLyrics.isNotBlank() -> {
                        onStageProgress("ASR kosong — beralih ke penyelarasan VAD...", 0.88f)
                        val vadTrack = VocalOnsetCaptionGenerator.generateFromAudioAndOptionalLyrics(
                            pcm = pcm,
                            durationMs = durationMs,
                            language = language,
                            source = source,
                            engine = CaptionEngineKind.LOCAL_VOSK_AI,
                            pastedLyrics = pastedLyrics,
                            segmentMode = segmentMode,
                            aspectW = aspectW,
                            aspectH = aspectH,
                            onStageProgress = { _, _ -> }
                        )
                        vadTrack.segments.flatMap { it.words }
                    }
                    else -> {
                        return@withContext Result.failure(
                            IllegalStateException(
                                "AI Lokal tidak mendeteksi kata yang dikenali pada audio ini (musik instrumental atau bahasa model tidak cocok)."
                            )
                        )
                    }
                }

                onStageProgress("Membentuk segmen subtitle...", 0.95f)
                val segments = CaptionSegmenter.segmentWords(finalWords, segmentMode, aspectW, aspectH)
                onStageProgress("Selesai", 1.0f)

                Result.success(
                    CaptionTrack(
                        id = UUID.randomUUID().toString(),
                        language = language,
                        source = source,
                        engine = CaptionEngineKind.LOCAL_VOSK_AI,
                        segments = segments
                    )
                )
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Result.failure(t)
        } finally {
            singleThreadExecutor.shutdown()
        }
    }

    fun hasRecordAudioPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    fun isOnDeviceSpeechAvailable(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            SpeechRecognizer.isOnDeviceRecognitionAvailable(context) || SpeechRecognizer.isRecognitionAvailable(context)
        } else {
            SpeechRecognizer.isRecognitionAvailable(context)
        }
    }

    /**
     * Attempts Android API 33+ on-device [SpeechRecognizer] file-pipe transcription via [RecognizerIntent.EXTRA_AUDIO_SOURCE].
     * Falls back with a clear actionable error when OEM speech services reject file pipes.
     */
    suspend fun transcribePcmWithAndroidOnDeviceSpeech(
        context: Context,
        pcm: ProcessedPcmAudio?,
        durationMs: Long,
        language: String,
        source: CaptionSourceKind,
        pastedLyrics: String,
        segmentMode: CaptionSegmentMode,
        aspectW: Int,
        aspectH: Int,
        onStageProgress: (stage: String, progress: Float) -> Unit
    ): Result<CaptionTrack> {
        if (pcm == null || pcm.frameCount <= 0) {
            return Result.failure(IllegalStateException("Belum ada audio yang dimuat."))
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return Result.failure(
                IllegalStateException("Pengenalan file audio Android membutuhkan Android 13+ (API 33). Gunakan AI Lokal Vosk atau Dikte Suara.")
            )
        }
        if (!hasRecordAudioPermission(context)) {
            return Result.failure(IllegalStateException("Izin mikrofon (RECORD_AUDIO) diperlukan untuk mengikat layanan SpeechRecognizer Android."))
        }
        if (!isOnDeviceSpeechAvailable(context)) {
            return Result.failure(IllegalStateException("Layanan SpeechRecognizer tidak tersedia di perangkat ini."))
        }

        onStageProgress("Menyiapkan aliran PCM 16kHz ke SpeechRecognizer...", 0.15f)
        val pcm16 = withContext(Dispatchers.Default) { resampleTo16kMonoPcm16Bytes(pcm) }
        val localeTag = if (language == "id") "id-ID" else "en-US"

        val pipe = ParcelFileDescriptor.createPipe()
        val readFd = pipe[0]
        val writeFd = pipe[1]
        val pipeCancelled = AtomicBoolean(false)

        return try {
            val recognizedText = withTimeout(28_000L) {
                withContext(Dispatchers.IO) {
                    // Stream up to first 60s smoothly while SpeechRecognizer consumes readFd
                    Thread {
                        runCatching {
                            ParcelFileDescriptor.AutoCloseOutputStream(writeFd).use { os ->
                                val maxBytes = min(pcm16.size, TARGET_ASR_SAMPLE_RATE * 2 * 60)
                                var cursor = 0
                                while (cursor < maxBytes && !pipeCancelled.get()) {
                                    val len = min(4096, maxBytes - cursor)
                                    os.write(pcm16, cursor, len)
                                    cursor += len
                                }
                                os.flush()
                            }
                        }
                    }.apply { isDaemon = true }.start()
                }

                withContext(Dispatchers.Main) {
                    onStageProgress("Menjalankan Pengenalan Suara Android ($localeTag)...", 0.45f)
                    runOnDeviceRecognizerOnce(context, readFd, localeTag)
                }
            }

            if (recognizedText.isFailure) {
                return Result.failure(recognizedText.exceptionOrNull() ?: IllegalStateException("SpeechRecognizer gagal."))
            }

            val text = recognizedText.getOrNull().orEmpty().trim()
            if (text.isBlank() && pastedLyrics.isBlank()) {
                return Result.failure(
                    IllegalStateException("SpeechRecognizer tidak mengembalikan teks. Gunakan AI Lokal Vosk atau tombol Dikte Suara.")
                )
            }

            val phrases = withContext(Dispatchers.Default) {
                VocalOnsetCaptionGenerator.detectVocalActivityPhrases(pcm)
            }
            val durationSec = (pcm.durationMs.coerceAtLeast(durationMs).coerceAtLeast(1000L)) / 1000f
            val finalWords = if (pastedLyrics.isNotBlank()) {
                val asrSeed = LyricsAligner.distributeEvenly(LyricsAligner.tokenizeLyrics(text), phrases.firstOrNull()?.first ?: 0f, phrases.lastOrNull()?.second ?: durationSec, 0.8f)
                LyricsAligner.alignLyricsToTimedWords(pastedLyrics, asrSeed, durationSec)
            } else {
                val startSec = phrases.firstOrNull()?.first ?: 0f
                val endSec = phrases.lastOrNull()?.second ?: durationSec
                LyricsAligner.distributeEvenly(LyricsAligner.tokenizeLyrics(text), startSec, endSec, 0.82f)
            }

            onStageProgress("Membentuk segmen subtitle...", 0.90f)
            val segments = CaptionSegmenter.segmentWords(finalWords, segmentMode, aspectW, aspectH)
            onStageProgress("Selesai", 1.0f)

            Result.success(
                CaptionTrack(
                    id = UUID.randomUUID().toString(),
                    language = language,
                    source = source,
                    engine = CaptionEngineKind.ANDROID_SPEECH_RECOGNIZER,
                    segments = segments
                )
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Result.failure(t)
        } finally {
            pipeCancelled.set(true)
            runCatching { readFd.close() }
            runCatching { writeFd.close() }
        }
    }

    private suspend fun runOnDeviceRecognizerOnce(
        context: Context,
        audioSourceFd: ParcelFileDescriptor,
        localeTag: String
    ): Result<String> = suspendCancellableCoroutine { cont ->
        val sr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) {
            SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        } else {
            SpeechRecognizer.createSpeechRecognizer(context)
        }
        cont.invokeOnCancellation {
            runCatching {
                sr.cancel()
                sr.destroy()
            }
        }
        sr.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}

            override fun onError(error: Int) {
                runCatching { sr.destroy() }
                if (cont.isActive) {
                    val reason = when (error) {
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Izin audio ditolak"
                        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ->
                            "Paket bahasa offline '$localeTag' belum terpasang di perangkat"
                        SpeechRecognizer.ERROR_NO_MATCH -> "Tidak ada ucapan yang cocok ditemukan"
                        else -> "Layanan Android SpeechRecognizer tidak mendukung pemrosesan file langsung (kode $error); gunakan AI Lokal Vosk"
                    }
                    cont.resume(Result.failure(IllegalStateException(reason)))
                }
            }

            override fun onResults(results: Bundle?) {
                val list = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val best = list?.firstOrNull().orEmpty()
                runCatching { sr.destroy() }
                if (cont.isActive) {
                    cont.resume(Result.success(best))
                }
            }
        })

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, localeTag)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, audioSourceFd)
                putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
                putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, TARGET_ASR_SAMPLE_RATE)
                putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, 1)
            }
        }
        sr.startListening(intent)
    }
}
