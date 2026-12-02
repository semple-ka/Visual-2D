package com.example.export

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import com.example.audio.AudioDspProcessor
import com.example.audio.ProcessedPcmAudio
import com.example.model.AudioExportFormat
import com.example.model.AudioProcessingConfig
import com.example.model.ExportConfig
import java.io.File
import java.nio.ByteOrder

class AudioExporter(
    private val dspProcessor: AudioDspProcessor = AudioDspProcessor()
) {
    fun exportAudio(
        sourcePcm: ProcessedPcmAudio,
        processingConfig: AudioProcessingConfig,
        exportConfig: ExportConfig,
        outputFile: File,
        onProgress: (Float) -> Unit,
        isCancelled: () -> Boolean
    ) {
        val targetRate = when (exportConfig.audioFormat) {
            AudioExportFormat.WAV -> exportConfig.wavSampleRate
            AudioExportFormat.MP3 -> exportConfig.wavSampleRate.coerceAtMost(48000)
            else -> exportConfig.wavSampleRate.coerceAtMost(48000)
        }
        val targetChannels = if (exportConfig.audioFormat == AudioExportFormat.WAV) {
            exportConfig.wavChannels
        } else {
            exportConfig.wavChannels.coerceIn(1, 2)
        }

        val effectiveConfig = if (exportConfig.includeProcessedAudio) {
            processingConfig.copy(
                fadeOutMs = maxOf(processingConfig.fadeOutMs, exportConfig.endingFadeMs)
            )
        } else {
            AudioProcessingConfig(
                trimStartMs = processingConfig.trimStartMs,
                trimEndMs = processingConfig.trimEndMs,
                fadeOutMs = exportConfig.endingFadeMs
            )
        }

        val processed = dspProcessor.applyProcessing(
            source = sourcePcm,
            config = effectiveConfig,
            targetSampleRate = targetRate,
            targetChannels = targetChannels
        )

        when (exportConfig.audioFormat) {
            AudioExportFormat.WAV -> {
                WavAudioWriter.writeWav(
                    pcm = processed,
                    outputFile = outputFile,
                    bitDepth = exportConfig.wavBitDepth,
                    onProgress = onProgress,
                    isCancelled = isCancelled
                )
            }
            AudioExportFormat.MP3 -> {
                Mp3LameEncoder.encodeToMp3(
                    pcm = processed,
                    outputFile = outputFile,
                    bitrateKbps = exportConfig.mp3BitrateKbps,
                    vbrMode = exportConfig.mp3VbrMode,
                    onProgress = onProgress,
                    isCancelled = isCancelled
                )
            }
            AudioExportFormat.AAC_M4A -> {
                encodeAacToM4a(
                    pcm = processed,
                    outputFile = outputFile,
                    bitrateBps = exportConfig.aacBitrateKbps * 1000,
                    onProgress = onProgress,
                    isCancelled = isCancelled
                )
            }
            AudioExportFormat.OPUS -> {
                encodeMediaCodecMuxedAudio(
                    pcm = processed,
                    mime = "audio/opus",
                    muxerFormat = MediaMuxer.OutputFormat.MUXER_OUTPUT_WEBM,
                    outputFile = outputFile,
                    bitrateBps = exportConfig.aacBitrateKbps * 1000,
                    onProgress = onProgress,
                    isCancelled = isCancelled
                )
            }
            AudioExportFormat.FLAC -> {
                encodeMediaCodecMuxedAudio(
                    pcm = processed,
                    mime = "audio/flac",
                    muxerFormat = MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4,
                    outputFile = outputFile,
                    bitrateBps = 900_000,
                    onProgress = onProgress,
                    isCancelled = isCancelled
                )
            }
        }
    }

    fun encodeAacToM4a(
        pcm: ProcessedPcmAudio,
        outputFile: File,
        bitrateBps: Int,
        onProgress: (Float) -> Unit,
        isCancelled: () -> Boolean
    ) {
        encodeMediaCodecMuxedAudio(
            pcm = pcm,
            mime = MediaFormat.MIMETYPE_AUDIO_AAC,
            muxerFormat = MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4,
            outputFile = outputFile,
            bitrateBps = bitrateBps,
            onProgress = onProgress,
            isCancelled = isCancelled
        )
    }

    private fun encodeMediaCodecMuxedAudio(
        pcm: ProcessedPcmAudio,
        mime: String,
        muxerFormat: Int,
        outputFile: File,
        bitrateBps: Int,
        onProgress: (Float) -> Unit,
        isCancelled: () -> Boolean
    ) {
        val sr = pcm.sampleRate.coerceIn(8000, 48000)
        val ch = pcm.channels.coerceIn(1, 2)
        val format = MediaFormat.createAudioFormat(mime, sr, ch).apply {
            setInteger(MediaFormat.KEY_BIT_RATE, bitrateBps)
            if (mime == MediaFormat.MIMETYPE_AUDIO_AAC) {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            }
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
        }

        val codec = MediaCodec.createEncoderByType(mime)
        val muxer = MediaMuxer(outputFile.absolutePath, muxerFormat)
        var muxerStarted = false
        var trackIndex = -1

        try {
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()

            val totalFrames = pcm.frameCount
            var frameCursor = 0
            val chunkFrames = 1024
            val chunkShorts = ShortArray(chunkFrames * ch)
            var totalSamplesFed = 0L

            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var lastReportedBucket = -1
            var lastPtsUs = -1L
            var consecutiveStalls = 0

            while (!outputDone && consecutiveStalls < 600) {
                if (isCancelled()) error("Export cancelled")
                var madeProgress = false

                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(10_000)
                    if (inIdx >= 0) {
                        madeProgress = true
                        val inBuf = codec.getInputBuffer(inIdx)!!
                        inBuf.clear()
                        inBuf.order(ByteOrder.LITTLE_ENDIAN)
                        if (frameCursor >= totalFrames) {
                            val ptsUs = (totalSamplesFed * 1_000_000L) / sr
                            codec.queueInputBuffer(inIdx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            val framesToCopy = minOf(chunkFrames, totalFrames - frameCursor, (inBuf.remaining() / 2) / ch)
                            val count = pcm.writeInterleavedShortsChunk(frameCursor, framesToCopy, ch, chunkShorts)
                            for (i in 0 until count) {
                                inBuf.putShort(chunkShorts[i])
                            }
                            val ptsUs = (totalSamplesFed * 1_000_000L) / sr
                            codec.queueInputBuffer(inIdx, 0, count * 2, ptsUs, 0)
                            frameCursor += framesToCopy
                            totalSamplesFed += framesToCopy
                            val frac = (frameCursor.toFloat() / totalFrames.coerceAtLeast(1)) * 0.95f
                            val bucket = (frac * 50).toInt()
                            if (bucket != lastReportedBucket) {
                                lastReportedBucket = bucket
                                onProgress(frac)
                            }
                        }
                    }
                }

                val outIdx = codec.dequeueOutputBuffer(info, 10_000)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        madeProgress = true
                        if (!muxerStarted) {
                            trackIndex = muxer.addTrack(codec.outputFormat)
                            muxer.start()
                            muxerStarted = true
                        }
                    }
                    outIdx >= 0 -> {
                        madeProgress = true
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && info.size > 0 && muxerStarted) {
                            outBuf.position(info.offset)
                            outBuf.limit(info.offset + info.size)
                            if (info.presentationTimeUs <= lastPtsUs) {
                                info.presentationTimeUs = lastPtsUs + 1L
                            }
                            lastPtsUs = info.presentationTimeUs
                            muxer.writeSampleData(trackIndex, outBuf, info)
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                }
                if (madeProgress) consecutiveStalls = 0 else consecutiveStalls++
            }
            onProgress(1f)
        } finally {
            runCatching { codec.stop() }
            runCatching { codec.release() }
            if (muxerStarted) runCatching { muxer.stop() }
            runCatching { muxer.release() }
        }
    }
}
