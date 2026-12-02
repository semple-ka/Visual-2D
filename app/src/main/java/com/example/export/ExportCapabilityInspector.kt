package com.example.export

import android.app.ActivityManager
import android.content.Context
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.os.Build
import com.example.model.AudioExportFormat
import com.example.model.ExportConfig
import com.example.model.ExportTarget
import com.example.model.ResolutionPreset
import com.example.model.VideoCodecOption
import com.example.model.VideoContainer

data class CodecSupportStatus(
    val supported: Boolean,
    val hardwareAccelerated: Boolean,
    val codecName: String?,
    val reasonIfUnsupported: String? = null
)

data class DeviceExportCapabilities(
    val deviceMemoryMb: Int,
    val effectiveHeapMb: Int,
    val isLowMemoryDevice: Boolean,
    val videoCodecSupport: Map<VideoCodecOption, CodecSupportStatus>,
    val audioFormatSupport: Map<AudioExportFormat, CodecSupportStatus>,
    val maxSupportedWidth: Int,
    val maxSupportedHeight: Int,
    val safeMaxWidth: Int,
    val safeMaxHeight: Int,
    val recommendedResolution: ResolutionPreset,
    val resolutionWarnings: List<String>,
    val selectedConfigSupported: Boolean,
    val blockingReason: String?
)

class ExportCapabilityInspector(private val context: Context) {

    fun inspectCapabilities(
        config: ExportConfig,
        overrideMemoryClassMb: Int? = null,
        overrideEffectiveHeapMb: Int? = null
    ): DeviceExportCapabilities {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memoryClassMb = overrideMemoryClassMb ?: (am?.memoryClass ?: 256)
        val runtimeMaxMb = (Runtime.getRuntime().maxMemory() / (1024L * 1024L)).toInt().coerceAtLeast(memoryClassMb)
        val largeClassMb = am?.largeMemoryClass ?: memoryClassMb
        val effectiveHeapMb = overrideEffectiveHeapMb ?: maxOf(memoryClassMb, minOf(largeClassMb, runtimeMaxMb))
        val isLowMemory = memoryClassMb <= 192 || (am?.isLowRamDevice == true)

        val codecs = MediaCodecList(MediaCodecList.ALL_CODECS).codecInfos

        val videoMap = VideoCodecOption.entries.associateWith { option ->
            findVideoEncoder(codecs, option.mimeType, config)
        }

        val audioMap = AudioExportFormat.entries.associateWith { fmt ->
            when (fmt) {
                AudioExportFormat.WAV -> CodecSupportStatus(
                    supported = true,
                    hardwareAccelerated = false,
                    codecName = "PulseCanvas RIFF PCM Writer"
                )
                AudioExportFormat.MP3 -> {
                    val nativeMp3 = findAudioEncoder(codecs, "audio/mpeg")
                    if (nativeMp3.supported) nativeMp3
                    else CodecSupportStatus(
                        supported = true,
                        hardwareAccelerated = false,
                        codecName = "LAME Pure-Java MP3 (64-320 kbps)"
                    )
                }
                AudioExportFormat.AAC_M4A -> findAudioEncoder(codecs, "audio/mp4a-latm")
                AudioExportFormat.OPUS -> findAudioEncoder(codecs, "audio/opus")
                AudioExportFormat.FLAC -> findAudioEncoder(codecs, "audio/flac")
            }
        }

        val (targetW, targetH) = config.resolvedVideoDimensions()
        val selectedVideoStatus = videoMap[config.videoCodec]
        val warnings = mutableListOf<String>()
        var blockingReason: String? = null

        var maxW = 1920
        var maxH = 1080
        val avcInfo = codecs.firstOrNull { it.isEncoder && it.supportedTypes.any { t -> t.equals("video/avc", true) } }
        avcInfo?.let { info ->
            runCatching {
                val vc = info.getCapabilitiesForType("video/avc").videoCapabilities
                if (vc != null) {
                    maxW = vc.supportedWidths.upper
                    maxH = vc.supportedHeights.upper
                }
            }
        }

        // OOM safety cap: 192 MB standard heap devices must cap max rendering resolution safely
        val (safeMaxW, safeMaxH, recommendedRes) = when {
            isLowMemory && effectiveHeapMb <= 192 -> Triple(minOf(maxW, 1280), minOf(maxH, 720), ResolutionPreset.P720)
            isLowMemory -> Triple(minOf(maxW, 1920), minOf(maxH, 1080), ResolutionPreset.P720)
            else -> Triple(maxW, maxH, ResolutionPreset.P1080)
        }

        if (config.target != ExportTarget.AUDIO_ONLY) {
            val targetPixels = targetW.toLong() * targetH.toLong()
            val safePixelBudget = safeMaxW.toLong() * safeMaxH.toLong()
            val frameBufferMb = ((targetPixels * 4L) / (1024L * 1024L)).coerceAtLeast(1L)

            if (config.container == VideoContainer.WEBM && config.videoCodec != VideoCodecOption.VP9) {
                blockingReason = "WebM container requires VP9 video codec."
            } else if (config.container == VideoContainer.MP4 && config.videoCodec == VideoCodecOption.VP9) {
                blockingReason = "VP9 is paired with WebM container. Switch container to WebM or codec to H.264/HEVC."
            } else if (isLowMemory && (targetPixels > safePixelBudget || max(targetW, targetH) > max(safeMaxW, safeMaxH))) {
                blockingReason = "OOM Safety Cap: Limited ${memoryClassMb}MB heap caps video rendering at ${safeMaxW}×${safeMaxH}. Select ${recommendedRes.label} or 1080p."
            } else if (selectedVideoStatus == null || !selectedVideoStatus.supported) {
                blockingReason = selectedVideoStatus?.reasonIfUnsupported
                    ?: "${config.videoCodec.label} encoder not available at ${targetW}x${targetH} @ ${config.fps} FPS on this device."
            }

            if (isLowMemory) {
                if (targetPixels > 1280L * 720L) {
                    warnings += "Low-memory warning (${memoryClassMb}MB base heap): ${targetW}×${targetH} allocates ~${frameBufferMb}MB/frame. 720p HD is recommended for maximum stability."
                } else {
                    warnings += "Low-memory mode active (${memoryClassMb}MB base heap): rendering capped within safe OOM budget."
                }
            }
            if (config.resolutionPreset == ResolutionPreset.P2160_4K || max(targetW, targetH) >= 3840) {
                if (memoryClassMb < 384) {
                    warnings += "4K export on a ${memoryClassMb}MB-heap device risks OOM or thermal throttling."
                } else {
                    warnings += "4K rendering uses high GPU/encoder bandwidth; keep device cool during export."
                }
            }
            if (config.fps >= 50 && max(targetW, targetH) >= 1920) {
                warnings += "${config.fps} FPS at ${targetW}x${targetH} doubles frame render workload."
            }
            if (config.supersampleFactor() > 1 && effectiveHeapMb < 384) {
                val ssMb = ((targetPixels * 16L) / (1024L * 1024L)).coerceAtLeast(4L)
                warnings += "Mode Ultra 2× SSAA membutuhkan ~${ssMb}MB/frame; akan diturunkan ke 1× bila heap terbatas."
            }
        } else {
            val audioStatus = audioMap[config.audioFormat]
            if (audioStatus == null || !audioStatus.supported) {
                blockingReason = "${config.audioFormat.label} encoder is unavailable on this device."
            }
        }

        return DeviceExportCapabilities(
            deviceMemoryMb = memoryClassMb,
            effectiveHeapMb = effectiveHeapMb,
            isLowMemoryDevice = isLowMemory,
            videoCodecSupport = videoMap,
            audioFormatSupport = audioMap,
            maxSupportedWidth = maxW,
            maxSupportedHeight = maxH,
            safeMaxWidth = safeMaxW,
            safeMaxHeight = safeMaxH,
            recommendedResolution = recommendedRes,
            resolutionWarnings = warnings,
            selectedConfigSupported = blockingReason == null,
            blockingReason = blockingReason
        )
    }

    private fun findVideoEncoder(
        codecs: Array<MediaCodecInfo>,
        mime: String,
        config: ExportConfig
    ): CodecSupportStatus {
        val (w, h) = config.resolvedVideoDimensions()
        val matching = codecs.filter { info ->
            info.isEncoder && info.supportedTypes.any { it.equals(mime, ignoreCase = true) }
        }
        if (matching.isEmpty()) {
            return CodecSupportStatus(
                supported = false,
                hardwareAccelerated = false,
                codecName = null,
                reasonIfUnsupported = "No encoder found for $mime"
            )
        }

        // Prefer hardware-accelerated encoders first
        val sorted = matching.sortedByDescending { isHardwareAccelerated(it) }
        for (info in sorted) {
            val caps = runCatching { info.getCapabilitiesForType(mime) }.getOrNull() ?: continue
            val vc = caps.videoCapabilities ?: continue
            if (vc.isSizeSupported(w, h) && vc.areSizeAndRateSupported(w, h, config.fps.toDouble())) {
                return CodecSupportStatus(
                    supported = true,
                    hardwareAccelerated = isHardwareAccelerated(info),
                    codecName = info.name
                )
            }
        }

        val first = sorted.first()
        val maxBounds = runCatching {
            val vc = first.getCapabilitiesForType(mime).videoCapabilities
            if (vc != null) "${vc.supportedWidths.upper}x${vc.supportedHeights.upper}" else "unknown"
        }.getOrDefault("unknown")

        return CodecSupportStatus(
            supported = false,
            hardwareAccelerated = isHardwareAccelerated(first),
            codecName = first.name,
            reasonIfUnsupported = "${w}x${h} @ ${config.fps}fps exceeds device $mime limit (max $maxBounds)"
        )
    }

    private fun findAudioEncoder(codecs: Array<MediaCodecInfo>, mime: String): CodecSupportStatus {
        val matching = codecs.filter { info ->
            info.isEncoder && info.supportedTypes.any { it.equals(mime, ignoreCase = true) }
        }
        if (matching.isEmpty()) {
            return CodecSupportStatus(
                supported = false,
                hardwareAccelerated = false,
                codecName = null,
                reasonIfUnsupported = "Platform MediaCodec lacks $mime encoder"
            )
        }
        val best = matching.maxByOrNull { isHardwareAccelerated(it) } ?: matching.first()
        return CodecSupportStatus(
            supported = true,
            hardwareAccelerated = isHardwareAccelerated(best),
            codecName = best.name
        )
    }

    private fun isHardwareAccelerated(info: MediaCodecInfo): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            info.isHardwareAccelerated
        } else {
            !info.name.startsWith("OMX.google.", ignoreCase = true) &&
                !info.name.startsWith("c2.android.", ignoreCase = true)
        }
    }

    private fun max(a: Int, b: Int): Int = if (a > b) a else b
}
