package com.example.export

import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import java.io.File
import java.util.Locale

data class ExportVerificationReport(
    val valid: Boolean,
    val fileSizeBytes: Long,
    val durationMs: Long?,
    val width: Int?,
    val height: Int?,
    val videoCodec: String?,
    val audioCodec: String?,
    val sampleRate: Int?,
    val channelCount: Int?,
    val bitrateKbps: Int?,
    val summary: String
)

object ExportVerifier {

    fun verifyExportedFile(file: File, expectVideo: Boolean, expectAudio: Boolean): ExportVerificationReport {
        if (!file.exists() || file.length() == 0L) {
            return ExportVerificationReport(
                valid = false,
                fileSizeBytes = 0L,
                durationMs = null,
                width = null,
                height = null,
                videoCodec = null,
                audioCodec = null,
                sampleRate = null,
                channelCount = null,
                bitrateKbps = null,
                summary = "Exported file is missing or empty."
            )
        }

        // MP3 files from pure LAME can be inspected directly via MediaExtractor / MediaMetadataRetriever
        var durationMs: Long? = null
        var width: Int? = null
        var height: Int? = null
        var videoCodec: String? = null
        var audioCodec: String? = null
        var sampleRate: Int? = null
        var channelCount: Int? = null
        var bitrateKbps: Int? = null

        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(file.absolutePath)
            durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
            bitrateKbps = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)
                ?.toLongOrNull()?.let { (it / 1000L).toInt() }
            width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull()
            height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull()
        } catch (_: Throwable) {
        } finally {
            runCatching { retriever.release() }
        }

        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(file.absolutePath)
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("video/")) {
                    videoCodec = mime
                    if (width == null && fmt.containsKey(MediaFormat.KEY_WIDTH)) width = fmt.getInteger(MediaFormat.KEY_WIDTH)
                    if (height == null && fmt.containsKey(MediaFormat.KEY_HEIGHT)) height = fmt.getInteger(MediaFormat.KEY_HEIGHT)
                } else if (mime.startsWith("audio/")) {
                    audioCodec = mime
                    if (fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) sampleRate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    if (fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) channelCount = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                }
            }
        } catch (t: Throwable) {
            return ExportVerificationReport(
                valid = false,
                fileSizeBytes = file.length(),
                durationMs = durationMs,
                width = width,
                height = height,
                videoCodec = videoCodec,
                audioCodec = audioCodec,
                sampleRate = sampleRate,
                channelCount = channelCount,
                bitrateKbps = bitrateKbps,
                summary = "Container verification failed: ${t.message}"
            )
        } finally {
            runCatching { extractor.release() }
        }

        if (bitrateKbps == null && durationMs != null && durationMs > 0L) {
            bitrateKbps = ((file.length() * 8_000L) / durationMs).toInt()
        }

        val videoOk = !expectVideo || (videoCodec != null && (width ?: 0) > 0 && (height ?: 0) > 0)
        val audioOk = !expectAudio || audioCodec != null
        val valid = videoOk && audioOk && file.length() > 128L

        val summary = buildString {
            append(if (valid) "Terverifikasi" else "Mismatch validasi")
            if (width != null && height != null) append(" · ${width}×${height}")
            if (bitrateKbps != null) append(" · ${bitrateKbps} kbps")
            if (videoCodec != null) append(" · $videoCodec")
            if (audioCodec != null) append(" · $audioCodec")
            if (durationMs != null) append(" · ${String.format(Locale.US, "%.1fs", durationMs / 1000f)}")
        }

        return ExportVerificationReport(
            valid = valid,
            fileSizeBytes = file.length(),
            durationMs = durationMs,
            width = width,
            height = height,
            videoCodec = videoCodec,
            audioCodec = audioCodec,
            sampleRate = sampleRate,
            channelCount = channelCount,
            bitrateKbps = bitrateKbps,
            summary = summary
        )
    }
}
