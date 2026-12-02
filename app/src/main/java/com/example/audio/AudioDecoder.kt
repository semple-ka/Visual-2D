package com.example.audio

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

data class DecodedAudioBundle(
    val pcm: ProcessedPcmAudio,
    val waveformPeaks: List<Float>,
    val waveformRms: List<Float>,
    val detectedBitDepth: Int? = null
)

class AudioDecoder {

    suspend fun decodeToPcm(filePath: String, maxDurationSec: Int = 600): Result<DecodedAudioBundle> =
        withContext(Dispatchers.IO) {
            runCatching {
                val file = File(filePath)
                if (!file.exists()) error("Audio file not found: $filePath")

                // Fast path for native uncompressed WAV RIFF files to preserve true 16/24/32-bit fidelity
                tryDecodeWav(file)?.let { return@runCatching it }

                val extractor = MediaExtractor()
                var codec: MediaCodec? = null
                try {
                    extractor.setDataSource(filePath)
                    var audioTrackIndex = -1
                    var format: MediaFormat? = null
                    for (i in 0 until extractor.trackCount) {
                        val tf = extractor.getTrackFormat(i)
                        val mime = tf.getString(MediaFormat.KEY_MIME) ?: continue
                        if (mime.startsWith("audio/")) {
                            audioTrackIndex = i
                            format = tf
                            break
                        }
                    }
                    if (audioTrackIndex < 0 || format == null) {
                        error("No decodable audio stream found in file")
                    }

                    extractor.selectTrack(audioTrackIndex)
                    val mime = format.getString(MediaFormat.KEY_MIME)!!
                    var sampleRate = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                        format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    } else 44100
                    var channels = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                        format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    } else 2

                    var pcmEncoding = AudioFormat.ENCODING_PCM_16BIT
                    if (format.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                        pcmEncoding = format.getInteger(MediaFormat.KEY_PCM_ENCODING)
                    }

                    val effectiveCh = channels.coerceIn(1, 2)
                    val maxHeapBytes = computeSafePcmBudgetBytes()
                    val bytesPerFloatFrame = if (effectiveCh == 1) 4L else 8L
                    val heapMaxFrames = (maxHeapBytes / bytesPerFloatFrame).toInt().coerceAtLeast(sampleRate * 45)
                    val maxFrames = min(sampleRate.toLong() * maxDurationSec, heapMaxFrames.toLong()).toInt()

                    codec = MediaCodec.createDecoderByType(mime)
                    codec.configure(format, null, null, 0)
                    codec.start()

                    // Chunked FloatArray storage avoids holding both ShortArray chunks and final FloatArrays simultaneously
                    val blockFrames = 65_536
                    val leftBlocks = ArrayList<FloatArray>(16)
                    val rightBlocks = ArrayList<FloatArray>(16)
                    var curL = FloatArray(blockFrames)
                    var curR = if (effectiveCh > 1) FloatArray(blockFrames) else curL
                    var curPos = 0
                    var totalFrames = 0
                    var scratchShorts = ShortArray(8192)
                    var scratchFloats = FloatArray(4096)

                    val bufferInfo = MediaCodec.BufferInfo()
                    var sawInputEos = false
                    var sawOutputEos = false
                    var consecutiveStalls = 0

                    while (!sawOutputEos && totalFrames < maxFrames && consecutiveStalls < 500) {
                        var madeProgress = false
                        if (!sawInputEos) {
                            val inIdx = codec.dequeueInputBuffer(10_000)
                            if (inIdx >= 0) {
                                madeProgress = true
                                val inBuf = codec.getInputBuffer(inIdx)!!
                                val sampleSize = extractor.readSampleData(inBuf, 0)
                                if (sampleSize < 0) {
                                    codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                    sawInputEos = true
                                } else {
                                    val pts = extractor.sampleTime
                                    codec.queueInputBuffer(inIdx, 0, sampleSize, pts, 0)
                                    extractor.advance()
                                }
                            }
                        }

                        val outIdx = codec.dequeueOutputBuffer(bufferInfo, 10_000)
                        when {
                            outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                                madeProgress = true
                                val outFmt = codec.outputFormat
                                if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                                    sampleRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                                }
                                if (outFmt.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                                    pcmEncoding = outFmt.getInteger(MediaFormat.KEY_PCM_ENCODING)
                                }
                                if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                                    channels = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                                    if (channels > 1 && curR === curL && totalFrames == 0) {
                                        curR = FloatArray(blockFrames)
                                    }
                                }
                            }
                            outIdx >= 0 -> {
                                madeProgress = true
                                val outBuf = codec.getOutputBuffer(outIdx)
                                if (outBuf != null && bufferInfo.size > 0) {
                                    outBuf.position(bufferInfo.offset)
                                    outBuf.limit(bufferInfo.offset + bufferInfo.size)
                                    val ch = channels.coerceAtLeast(1)
                                    if (pcmEncoding == AudioFormat.ENCODING_PCM_FLOAT) {
                                        val floatBuf = outBuf.order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
                                        val totalFloats = floatBuf.remaining()
                                        val frames = min(totalFloats / ch, maxFrames - totalFrames)
                                        val neededFloats = frames * ch
                                        if (frames > 0) {
                                            if (scratchFloats.size < neededFloats) scratchFloats = FloatArray(neededFloats)
                                            floatBuf.get(scratchFloats, 0, neededFloats)
                                            var f = 0
                                            while (f < frames) {
                                                val space = blockFrames - curPos
                                                val batch = min(space, frames - f)
                                                for (k in 0 until batch) {
                                                    val sIdx = (f + k) * ch
                                                    val l = scratchFloats[sIdx].coerceIn(-1f, 1f)
                                                    curL[curPos + k] = l
                                                    if (curR !== curL) {
                                                        curR[curPos + k] = if (ch > 1) scratchFloats[sIdx + 1].coerceIn(-1f, 1f) else l
                                                    }
                                                }
                                                curPos += batch
                                                f += batch
                                                totalFrames += batch
                                                if (curPos == blockFrames) {
                                                    leftBlocks.add(curL)
                                                    if (curR !== curL) rightBlocks.add(curR)
                                                    curL = FloatArray(blockFrames)
                                                    curR = if (curR !== curL || channels.coerceIn(1, 2) > 1) FloatArray(blockFrames) else curL
                                                    curPos = 0
                                                }
                                            }
                                        }
                                    } else {
                                        val shortBuf = outBuf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                                        val totalShorts = shortBuf.remaining()
                                        val frames = min(totalShorts / ch, maxFrames - totalFrames)
                                        val neededShorts = frames * ch
                                        if (frames > 0) {
                                            if (scratchShorts.size < neededShorts) {
                                                scratchShorts = ShortArray(neededShorts)
                                            }
                                            shortBuf.get(scratchShorts, 0, neededShorts)
                                            var f = 0
                                            while (f < frames) {
                                                val space = blockFrames - curPos
                                                val batch = min(space, frames - f)
                                                for (k in 0 until batch) {
                                                    val sIdx = (f + k) * ch
                                                    val l = scratchShorts[sIdx] / 32768f
                                                    curL[curPos + k] = l
                                                    if (curR !== curL) {
                                                        curR[curPos + k] = if (ch > 1) scratchShorts[sIdx + 1] / 32768f else l
                                                    }
                                                }
                                                curPos += batch
                                                f += batch
                                                totalFrames += batch
                                                if (curPos == blockFrames) {
                                                    leftBlocks.add(curL)
                                                    if (curR !== curL) rightBlocks.add(curR)
                                                    curL = FloatArray(blockFrames)
                                                    curR = if (curR !== curL || channels.coerceIn(1, 2) > 1) FloatArray(blockFrames) else curL
                                                    curPos = 0
                                                }
                                            }
                                        }
                                    }
                                }
                                codec.releaseOutputBuffer(outIdx, false)
                                if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                    sawOutputEos = true
                                }
                            }
                        }
                        if (madeProgress) consecutiveStalls = 0 else consecutiveStalls++
                    }

                    val isStereoOut = rightBlocks.size == leftBlocks.size && (rightBlocks.isNotEmpty() || curR !== curL)
                    val fullL: FloatArray
                    val fullR: FloatArray
                    try {
                        fullL = FloatArray(totalFrames)
                        fullR = if (isStereoOut) FloatArray(totalFrames) else fullL
                    } catch (oom: OutOfMemoryError) {
                        leftBlocks.clear()
                        rightBlocks.clear()
                        throw IllegalStateException("Track too large for available device heap memory.", oom)
                    }

                    var offset = 0
                    for (idx in leftBlocks.indices) {
                        val blkL = leftBlocks[idx]
                        System.arraycopy(blkL, 0, fullL, offset, blkL.size)
                        leftBlocks[idx] = FloatArray(0)
                        if (isStereoOut && idx < rightBlocks.size) {
                            val blkR = rightBlocks[idx]
                            System.arraycopy(blkR, 0, fullR, offset, blkR.size)
                            rightBlocks[idx] = FloatArray(0)
                        }
                        offset += blkL.size
                    }
                    if (curPos > 0) {
                        System.arraycopy(curL, 0, fullL, offset, curPos)
                        if (isStereoOut) {
                            System.arraycopy(curR, 0, fullR, offset, curPos)
                        }
                    }
                    leftBlocks.clear()
                    rightBlocks.clear()

                    val pcm = ProcessedPcmAudio(
                        left = fullL,
                        right = fullR,
                        sampleRate = sampleRate,
                        channels = if (isStereoOut) 2 else 1
                    )
                    val (peaks, rms) = buildWaveformEnvelopes(pcm)
                    DecodedAudioBundle(pcm, peaks, rms, detectedBitDepth = null)
                } finally {
                    runCatching { codec?.stop() }
                    runCatching { codec?.release() }
                    runCatching { extractor.release() }
                }
            }
        }

    private fun computeSafePcmBudgetBytes(): Long {
        val maxMem = Runtime.getRuntime().maxMemory()
        val ratio = if (maxMem <= 256L * 1024L * 1024L) 0.24 else 0.32
        return (maxMem * ratio).toLong().coerceAtLeast(24L * 1024L * 1024L)
    }

    private fun tryDecodeWav(file: File): DecodedAudioBundle? {
        return runCatching {
            RandomAccessFile(file, "r").use { raf ->
                if (raf.length() < 44) return null
                val header = ByteArray(12)
                raf.readFully(header)
                val riff = String(header, 0, 4, Charsets.US_ASCII)
                val wave = String(header, 8, 4, Charsets.US_ASCII)
                if (riff != "RIFF" || wave != "WAVE") return null

                var audioFormat = 1
                var channels = 2
                var sampleRate = 44100
                var bitsPerSample = 16
                var dataOffset = -1L
                var dataSize = 0L

                val chunkHeader = ByteArray(8)
                var chunkCount = 0
                while (raf.filePointer + 8 <= raf.length() && chunkCount++ < 1024) {
                    val headerStart = raf.filePointer
                    raf.readFully(chunkHeader)
                    val chunkId = String(chunkHeader, 0, 4, Charsets.US_ASCII)
                    val chunkSize = ByteBuffer.wrap(chunkHeader, 4, 4).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xFFFFFFFFL
                    if (chunkId == "fmt ") {
                        if (chunkSize < 16L || raf.filePointer + chunkSize > raf.length()) return null
                        val fmtBuf = ByteArray(min(chunkSize, 40L).toInt())
                        raf.readFully(fmtBuf)
                        val bb = ByteBuffer.wrap(fmtBuf).order(ByteOrder.LITTLE_ENDIAN)
                        audioFormat = bb.short.toInt() and 0xFFFF
                        channels = bb.short.toInt() and 0xFFFF
                        sampleRate = bb.int
                        bb.int // byteRate
                        bb.short // blockAlign
                        bitsPerSample = bb.short.toInt() and 0xFFFF
                        val extraSkip = (chunkSize - fmtBuf.size) + (chunkSize and 1L)
                        if (extraSkip > 0L) {
                            raf.seek(min(raf.length(), raf.filePointer + extraSkip))
                        }
                    } else if (chunkId == "data") {
                        dataOffset = raf.filePointer
                        dataSize = min(chunkSize, raf.length() - dataOffset)
                        break
                    } else {
                        val skip = max(0L, chunkSize + (chunkSize and 1L))
                        val nextPtr = min(raf.length(), raf.filePointer + skip)
                        if (nextPtr <= headerStart) break
                        raf.seek(nextPtr)
                    }
                }

                // Support standard PCM (tag 1) and IEEE float (tag 3)
                if (dataOffset < 0 || (audioFormat != 1 && audioFormat != 3)) return null
                if (sampleRate !in 8000..384000) return null
                val bytesPerSample = bitsPerSample / 8
                if (bytesPerSample !in listOf(1, 2, 3, 4)) return null

                val ch = channels.coerceAtLeast(1)
                val frameBytes = bytesPerSample * ch
                val maxHeapBytes = computeSafePcmBudgetBytes()
                val bytesPerFloatFrame = if (ch == 1) 4L else 8L
                val heapMaxFrames = (maxHeapBytes / bytesPerFloatFrame).toInt().coerceAtLeast(sampleRate * 45)
                val totalFrames = min(dataSize / frameBytes.toLong(), heapMaxFrames.toLong()).toInt().coerceAtLeast(0)
                if (totalFrames == 0) return null
                val outL = FloatArray(totalFrames)
                val outR = if (ch == 1) outL else FloatArray(totalFrames)

                raf.seek(dataOffset)
                val chunkFrames = 4096
                val raw = ByteArray(chunkFrames * frameBytes)
                var frameCursor = 0

                while (frameCursor < totalFrames) {
                    val framesWanted = min(chunkFrames, totalFrames - frameCursor)
                    val bytesWanted = framesWanted * frameBytes
                    raf.readFully(raw, 0, bytesWanted)
                    var pos = 0
                    for (localF in 0 until framesWanted) {
                        val f = frameCursor + localF
                        for (c in 0 until ch) {
                            val sample = when {
                                audioFormat == 3 && bytesPerSample == 4 -> {
                                    val bits = (raw[pos].toInt() and 0xFF) or
                                        ((raw[pos + 1].toInt() and 0xFF) shl 8) or
                                        ((raw[pos + 2].toInt() and 0xFF) shl 16) or
                                        ((raw[pos + 3].toInt() and 0xFF) shl 24)
                                    Float.fromBits(bits).coerceIn(-1f, 1f)
                                }
                                bytesPerSample == 1 -> ((raw[pos].toInt() and 0xFF) - 128) / 128f
                                bytesPerSample == 2 -> {
                                    val v = ((raw[pos + 1].toInt() shl 8) or (raw[pos].toInt() and 0xFF)).toShort()
                                    v / 32768f
                                }
                                bytesPerSample == 3 -> {
                                    var v = (raw[pos].toInt() and 0xFF) or
                                        ((raw[pos + 1].toInt() and 0xFF) shl 8) or
                                        ((raw[pos + 2].toInt() and 0xFF) shl 16)
                                    if ((v and 0x800000) != 0) v = v or -0x1000000
                                    v / 8388608f
                                }
                                else -> {
                                    val v = (raw[pos].toInt() and 0xFF) or
                                        ((raw[pos + 1].toInt() and 0xFF) shl 8) or
                                        ((raw[pos + 2].toInt() and 0xFF) shl 16) or
                                        (raw[pos + 3].toInt() shl 24)
                                    v / 2147483648f
                                }
                            }
                            pos += bytesPerSample
                            if (c == 0) {
                                outL[f] = sample
                            } else if (c == 1) {
                                outR[f] = sample
                            }
                        }
                    }
                    frameCursor += framesWanted
                }

                val pcm = ProcessedPcmAudio(outL, outR, sampleRate, ch.coerceIn(1, 2))
                val (peaks, rms) = buildWaveformEnvelopes(pcm)
                DecodedAudioBundle(pcm, peaks, rms, detectedBitDepth = bitsPerSample)
            }
        }.getOrNull()
    }

    fun buildWaveformEnvelopes(
        pcm: ProcessedPcmAudio,
        buckets: Int = 480
    ): Pair<List<Float>, List<Float>> {
        if (pcm.frameCount == 0) return emptyList<Float>() to emptyList()
        val count = min(buckets, pcm.frameCount)
        val step = max(1, pcm.frameCount / count)
        val peaks = ArrayList<Float>(count)
        val rmsList = ArrayList<Float>(count)

        for (b in 0 until count) {
            val start = b * step
            val end = min(pcm.frameCount, start + step)
            var peak = 0f
            var sumSq = 0.0
            for (i in start until end) {
                val s = if (pcm.channels == 1) pcm.left[i] else 0.5f * (pcm.left[i] + pcm.right[i])
                val a = abs(s)
                if (a > peak) peak = a
                sumSq += s * s
            }
            peaks.add(peak.coerceIn(0f, 1f))
            rmsList.add(sqrt(sumSq / (end - start).coerceAtLeast(1)).toFloat().coerceIn(0f, 1f))
        }
        return peaks to rmsList
    }
}
