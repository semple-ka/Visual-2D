package com.example.media

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import com.example.audio.AudioDecoder
import com.example.audio.BpmDetector
import com.example.audio.BpmEstimationResult
import com.example.audio.DecodedAudioBundle
import com.example.model.AssetType
import com.example.model.MediaAsset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.UUID

data class ImportedMediaOutcome(
    val asset: MediaAsset,
    val decodedAudio: DecodedAudioBundle? = null,
    val bpmEstimation: BpmEstimationResult? = null
)

class MediaImportManager(
    private val context: Context,
    private val audioDecoder: AudioDecoder = AudioDecoder(),
    private val bpmDetector: BpmDetector = BpmDetector()
) {
    private val maxFileSizeBytes = 1024L * 1024L * 1024L // 1 GB safety limit

    suspend fun importUri(
        uri: Uri,
        projectAssetsDir: File,
        expectedCategory: AssetType? = null
    ): Result<ImportedMediaOutcome> = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            var displayName = "imported_media"
            var reportedSize = -1L

            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0) displayName = cursor.getString(nameIdx) ?: displayName
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) reportedSize = cursor.getLong(sizeIdx)
                }
            }

            if (reportedSize > maxFileSizeBytes) {
                error("File exceeds 1 GB local safety limit (${reportedSize / (1024 * 1024)} MB)")
            }

            val safeName = sanitizeFilename(displayName)
            val assetId = UUID.randomUUID().toString()
            val targetFile = File(projectAssetsDir, "${assetId.take(8)}_$safeName")

            resolver.openInputStream(uri)?.use { input ->
                FileOutputStream(targetFile).use { output ->
                    val buf = ByteArray(32 * 1024)
                    var total = 0L
                    var read: Int
                    while (input.read(buf).also { read = it } != -1) {
                        total += read
                        if (total > maxFileSizeBytes) {
                            targetFile.delete()
                            error("File exceeds 1 GB local safety limit")
                        }
                        output.write(buf, 0, read)
                    }
                }
            } ?: error("Cannot open selected file stream")

            if (!targetFile.exists() || targetFile.length() == 0L) {
                targetFile.delete()
                error("Imported file is empty")
            }

            val detectedMime = resolver.getType(uri) ?: detectMimeFromMagicBytes(targetFile)
            val resolvedType = expectedCategory ?: classifyAssetType(detectedMime, targetFile)
                ?: run {
                    targetFile.delete()
                    error("Unsupported or unrecognized media signature ($detectedMime)")
                }

            val asset = inspectFileMetadata(
                file = targetFile,
                assetId = assetId,
                displayName = displayName,
                type = resolvedType,
                mimeType = detectedMime
            )

            if (resolvedType == AssetType.AUDIO || (resolvedType == AssetType.VIDEO && asset.audioCodec != null)) {
                val decoded = audioDecoder.decodeToPcm(targetFile.absolutePath).getOrNull()
                val bpm = if (decoded != null && decoded.pcm.frameCount > decoded.pcm.sampleRate) {
                    bpmDetector.estimateBpm(decoded.pcm.toMonoPrefix(90), decoded.pcm.sampleRate)
                } else null

                val enrichedAsset = asset.copy(
                    bitDepth = asset.bitDepth ?: decoded?.detectedBitDepth,
                    sampleRate = asset.sampleRate ?: decoded?.pcm?.sampleRate,
                    channelCount = asset.channelCount ?: decoded?.pcm?.channels,
                    waveformPeaks = decoded?.waveformPeaks ?: emptyList(),
                    waveformRms = decoded?.waveformRms ?: emptyList()
                )
                ImportedMediaOutcome(enrichedAsset, decoded, bpm)
            } else {
                ImportedMediaOutcome(asset)
            }
        }
    }

    fun inspectFileMetadata(
        file: File,
        assetId: String,
        displayName: String,
        type: AssetType,
        mimeType: String
    ): MediaAsset {
        var durationMs: Long? = null
        var width: Int? = null
        var height: Int? = null
        var fps: Float? = null
        var sampleRate: Int? = null
        var channelCount: Int? = null
        var bitrateKbps: Int? = null
        var videoCodec: String? = null
        var audioCodec: String? = null

        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(file.absolutePath)
            durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
            bitrateKbps = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)
                ?.toLongOrNull()?.let { (it / 1000L).toInt().takeIf { b -> b > 0 } }
            width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull()
            height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull()
            val rot = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            if ((rot == 90 || rot == 270) && width != null && height != null) {
                val tmp = width
                width = height
                height = tmp
            }
            fps = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CAPTURE_FRAMERATE)?.toFloatOrNull()
        } catch (_: Throwable) {
            // Leave unavailable fields as null
        } finally {
            runCatching { retriever.release() }
        }

        if (type == AssetType.AUDIO || type == AssetType.VIDEO) {
            val extractor = MediaExtractor()
            try {
                extractor.setDataSource(file.absolutePath)
                for (i in 0 until extractor.trackCount) {
                    val fmt = extractor.getTrackFormat(i)
                    val m = fmt.getString(MediaFormat.KEY_MIME) ?: continue
                    if (m.startsWith("video/") && videoCodec == null) {
                        videoCodec = m
                        if (width == null && fmt.containsKey(MediaFormat.KEY_WIDTH)) {
                            width = fmt.getInteger(MediaFormat.KEY_WIDTH)
                        }
                        if (height == null && fmt.containsKey(MediaFormat.KEY_HEIGHT)) {
                            height = fmt.getInteger(MediaFormat.KEY_HEIGHT)
                        }
                        if (fps == null && fmt.containsKey(MediaFormat.KEY_FRAME_RATE)) {
                            fps = fmt.getInteger(MediaFormat.KEY_FRAME_RATE).toFloat()
                        }
                        if (durationMs == null && fmt.containsKey(MediaFormat.KEY_DURATION)) {
                            durationMs = fmt.getLong(MediaFormat.KEY_DURATION) / 1000L
                        }
                    } else if (m.startsWith("audio/") && audioCodec == null) {
                        audioCodec = m
                        if (fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            sampleRate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        }
                        if (fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            channelCount = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        }
                        if (bitrateKbps == null && fmt.containsKey(MediaFormat.KEY_BIT_RATE)) {
                            bitrateKbps = (fmt.getInteger(MediaFormat.KEY_BIT_RATE) / 1000).takeIf { it > 0 }
                        }
                        if (durationMs == null && fmt.containsKey(MediaFormat.KEY_DURATION)) {
                            durationMs = fmt.getLong(MediaFormat.KEY_DURATION) / 1000L
                        }
                    }
                }
            } catch (_: Throwable) {
            } finally {
                runCatching { extractor.release() }
            }
        } else if (type == AssetType.IMAGE) {
            val opts = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            android.graphics.BitmapFactory.decodeFile(file.absolutePath, opts)
            if (opts.outWidth > 0 && opts.outHeight > 0) {
                width = opts.outWidth
                height = opts.outHeight
            }
        }

        val lowerMime = mimeType.lowercase()
        val lowerCodec = (audioCodec ?: "").lowercase()
        val isLossy = lowerMime.contains("mpeg") || lowerMime.contains("mp3") ||
            lowerMime.contains("aac") || lowerMime.contains("mp4") ||
            lowerMime.contains("ogg") || lowerMime.contains("opus") ||
            lowerCodec.contains("mp4a") || lowerCodec.contains("mpeg") || lowerCodec.contains("opus")

        return MediaAsset(
            id = assetId,
            displayName = displayName,
            type = type,
            localPath = file.absolutePath,
            mimeType = mimeType,
            sizeBytes = file.length(),
            durationMs = durationMs,
            width = width,
            height = height,
            fps = fps,
            sampleRate = sampleRate,
            channelCount = channelCount,
            bitrateKbps = bitrateKbps,
            bitDepth = null,
            videoCodec = videoCodec,
            audioCodec = audioCodec,
            isLossySource = isLossy
        )
    }

    private fun detectMimeFromMagicBytes(file: File): String {
        val header = ByteArray(16)
        val n = FileInputStream(file).use { it.read(header) }
        if (n < 4) return "application/octet-stream"
        // PNG
        if (header[0] == 0x89.toByte() && header[1] == 0x50.toByte() && header[2] == 0x4E.toByte()) return "image/png"
        // JPEG
        if (header[0] == 0xFF.toByte() && header[1] == 0xD8.toByte()) return "image/jpeg"
        // GIF
        if (header[0] == 'G'.code.toByte() && header[1] == 'I'.code.toByte() && header[2] == 'F'.code.toByte()) return "image/gif"
        // RIFF / WAVE / WEBP
        val tag4 = String(header, 0, 4, Charsets.US_ASCII)
        if (tag4 == "RIFF" && n >= 12) {
            val sub = String(header, 8, 4, Charsets.US_ASCII)
            if (sub == "WAVE") return "audio/wav"
            if (sub == "WEBP") return "image/webp"
        }
        if (tag4 == "fLaC") return "audio/flac"
        if (tag4 == "OggS") return "audio/ogg"
        if (tag4 == "ID3" || (header[0] == 0xFF.toByte() && (header[1].toInt() and 0xE0) == 0xE0)) return "audio/mpeg"
        if (n >= 8 && String(header, 4, 4, Charsets.US_ASCII) == "ftyp") return "video/mp4"
        if (header[0] == 0x1A.toByte() && header[1] == 0x45.toByte()) return "video/webm"
        return "application/octet-stream"
    }

    private fun classifyAssetType(mime: String, file: File): AssetType? {
        val m = mime.lowercase()
        val ext = file.extension.lowercase()
        return when {
            m.startsWith("audio/") || ext in setOf("mp3", "wav", "flac", "aac", "m4a", "ogg", "opus", "aiff") -> AssetType.AUDIO
            m.startsWith("video/") || ext in setOf("mp4", "mov", "webm", "mkv", "3gp") -> AssetType.VIDEO
            m.startsWith("image/") || ext in setOf("png", "jpg", "jpeg", "webp", "avif", "gif") -> AssetType.IMAGE
            else -> null
        }
    }

    private fun sanitizeFilename(name: String): String {
        return name.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(96).ifBlank { "media.bin" }
    }
}
