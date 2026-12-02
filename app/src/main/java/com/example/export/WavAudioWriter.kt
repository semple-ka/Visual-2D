package com.example.export

import com.example.audio.ProcessedPcmAudio
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

object WavAudioWriter {

    fun writeWav(
        pcm: ProcessedPcmAudio,
        outputFile: File,
        bitDepth: Int = 16,
        onProgress: (Float) -> Unit = {},
        isCancelled: () -> Boolean = { false }
    ) {
        val validBits = when (bitDepth) {
            16, 24, 32 -> bitDepth
            else -> 16
        }
        val channels = pcm.channels.coerceIn(1, 2)
        val sampleRate = pcm.sampleRate.coerceAtLeast(8000)
        val bytesPerSample = validBits / 8
        val frameCount = pcm.frameCount
        val dataSize = frameCount.toLong() * channels * bytesPerSample
        val audioFormatTag: Short = if (validBits == 32) 3 else 1 // 3 = IEEE Float, 1 = PCM

        BufferedOutputStream(FileOutputStream(outputFile), 64 * 1024).use { out ->
            val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
                put("RIFF".toByteArray(Charsets.US_ASCII))
                putInt((36L + dataSize).toInt())
                put("WAVE".toByteArray(Charsets.US_ASCII))
                put("fmt ".toByteArray(Charsets.US_ASCII))
                putInt(16) // PCM fmt chunk size
                putShort(audioFormatTag)
                putShort(channels.toShort())
                putInt(sampleRate)
                putInt(sampleRate * channels * bytesPerSample)
                putShort((channels * bytesPerSample).toShort())
                putShort(validBits.toShort())
                put("data".toByteArray(Charsets.US_ASCII))
                putInt(dataSize.toInt())
            }
            out.write(header.array())

            val chunkSize = 4096
            val buf = ByteArray(chunkSize * channels * bytesPerSample)
            var idx = 0
            var lastReportedBucket = -1
            while (idx < frameCount) {
                if (isCancelled()) error("Export cancelled")
                val end = minOf(frameCount, idx + chunkSize)
                var pos = 0
                for (f in idx until end) {
                    for (c in 0 until channels) {
                        val s = (if (c == 0) pcm.left[f] else pcm.right[f]).coerceIn(-1f, 1f)
                        when (validBits) {
                            16 -> {
                                val v = (s * 32767f).toInt()
                                buf[pos++] = (v and 0xFF).toByte()
                                buf[pos++] = ((v ushr 8) and 0xFF).toByte()
                            }
                            24 -> {
                                val v = (s * 8388607f).toInt()
                                buf[pos++] = (v and 0xFF).toByte()
                                buf[pos++] = ((v ushr 8) and 0xFF).toByte()
                                buf[pos++] = ((v ushr 16) and 0xFF).toByte()
                            }
                            32 -> {
                                val bits = java.lang.Float.floatToRawIntBits(s)
                                buf[pos++] = (bits and 0xFF).toByte()
                                buf[pos++] = ((bits ushr 8) and 0xFF).toByte()
                                buf[pos++] = ((bits ushr 16) and 0xFF).toByte()
                                buf[pos++] = ((bits ushr 24) and 0xFF).toByte()
                            }
                        }
                    }
                }
                out.write(buf, 0, pos)
                idx = end
                val frac = idx.toFloat() / frameCount.coerceAtLeast(1)
                val bucket = (frac * 50).toInt()
                if (bucket != lastReportedBucket) {
                    lastReportedBucket = bucket
                    onProgress(frac)
                }
            }
            out.flush()
            onProgress(1f)
        }
    }
}
