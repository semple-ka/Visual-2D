package com.example.audio

import com.example.model.AudioProcessingConfig
import com.example.model.NormalizeMode
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

data class ProcessedPcmAudio(
    val left: FloatArray,
    val right: FloatArray,
    val sampleRate: Int,
    val channels: Int
) {
    val frameCount: Int get() = left.size
    val durationMs: Long get() = if (sampleRate > 0) (frameCount * 1000L) / sampleRate else 0L

    fun toMono(): FloatArray {
        if (channels == 1) return left.copyOf()
        val out = FloatArray(frameCount)
        for (i in 0 until frameCount) {
            out[i] = 0.5f * (left[i] + right[i])
        }
        return out
    }

    fun toMonoPrefix(maxSeconds: Int = 90): FloatArray {
        val count = if (sampleRate > 0 && maxSeconds > 0) {
            min(frameCount, sampleRate * maxSeconds)
        } else {
            frameCount
        }
        if (channels == 1) return left.copyOf(count)
        val out = FloatArray(count)
        for (i in 0 until count) {
            out[i] = 0.5f * (left[i] + right[i])
        }
        return out
    }

    fun writeInterleavedShortsChunk(
        startFrame: Int,
        frameCountToCopy: Int,
        targetChannels: Int,
        dest: ShortArray
    ): Int {
        val safeStart = startFrame.coerceIn(0, frameCount)
        val count = min(frameCountToCopy, frameCount - safeStart).coerceAtLeast(0)
        if (targetChannels <= 1) {
            for (i in 0 until count) {
                val idx = safeStart + i
                val sample = if (channels == 1) left[idx] else 0.5f * (left[idx] + right[idx])
                dest[i] = (sample.coerceIn(-1f, 1f) * 32767f).toInt().toShort()
            }
            return count
        } else {
            for (i in 0 until count) {
                val idx = safeStart + i
                val l = left[idx].coerceIn(-1f, 1f)
                val r = (if (channels == 1) left[idx] else right[idx]).coerceIn(-1f, 1f)
                dest[i * 2] = (l * 32767f).toInt().toShort()
                dest[i * 2 + 1] = (r * 32767f).toInt().toShort()
            }
            return count * 2
        }
    }

    fun toInterleavedShorts(targetChannels: Int = channels): ShortArray {
        val out = ShortArray(frameCount * targetChannels)
        writeInterleavedShortsChunk(0, frameCount, targetChannels, out)
        return out
    }
}

fun AudioProcessingConfig.isIdentity(): Boolean {
    return trimStartMs <= 0L &&
        trimEndMs <= 0L &&
        abs(gainDb) < 0.05f &&
        fadeInMs <= 0L &&
        fadeOutMs <= 0L &&
        highPassHz <= 25f &&
        lowPassHz >= 19500f &&
        abs(eqLowDb) < 0.1f &&
        abs(eqMidDb) < 0.1f &&
        abs(eqHighDb) < 0.1f &&
        abs(stereoBalance) < 0.01f &&
        normalizeMode == NormalizeMode.OFF
}

class AudioDspProcessor {

    private class BiquadFilter {
        var b0 = 1.0; var b1 = 0.0; var b2 = 0.0
        var a1 = 0.0; var a2 = 0.0
        private var x1 = 0.0; private var x2 = 0.0
        private var y1 = 0.0; private var y2 = 0.0

        fun process(input: Float): Float {
            val x = input.toDouble()
            val y = b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
            x2 = x1; x1 = x
            y2 = y1; y1 = y
            return y.toFloat()
        }

        fun configureHighPass(sampleRate: Int, freqHz: Float, q: Double = 0.707) {
            val w0 = 2.0 * PI * freqHz.coerceIn(10f, sampleRate * 0.45f) / sampleRate
            val cosW = cos(w0)
            val alpha = sin(w0) / (2.0 * q)
            val a0 = 1.0 + alpha
            b0 = ((1.0 + cosW) / 2.0) / a0
            b1 = (-(1.0 + cosW)) / a0
            b2 = ((1.0 + cosW) / 2.0) / a0
            a1 = (-2.0 * cosW) / a0
            a2 = (1.0 - alpha) / a0
        }

        fun configureLowPass(sampleRate: Int, freqHz: Float, q: Double = 0.707) {
            val w0 = 2.0 * PI * freqHz.coerceIn(40f, sampleRate * 0.48f) / sampleRate
            val cosW = cos(w0)
            val alpha = sin(w0) / (2.0 * q)
            val a0 = 1.0 + alpha
            b0 = ((1.0 - cosW) / 2.0) / a0
            b1 = (1.0 - cosW) / a0
            b2 = ((1.0 - cosW) / 2.0) / a0
            a1 = (-2.0 * cosW) / a0
            a2 = (1.0 - alpha) / a0
        }

        fun configureLowShelf(sampleRate: Int, freqHz: Float, gainDb: Float) {
            val a = 10.0.pow(gainDb / 40.0)
            val w0 = 2.0 * PI * freqHz / sampleRate
            val cosW = cos(w0)
            val sinW = sin(w0)
            val beta = sqrt(a) * 1.4142
            val a0 = (a + 1.0) + (a - 1.0) * cosW + beta * sinW
            b0 = (a * ((a + 1.0) - (a - 1.0) * cosW + beta * sinW)) / a0
            b1 = (2.0 * a * ((a - 1.0) - (a + 1.0) * cosW)) / a0
            b2 = (a * ((a + 1.0) - (a - 1.0) * cosW - beta * sinW)) / a0
            a1 = (-2.0 * ((a - 1.0) + (a + 1.0) * cosW)) / a0
            a2 = ((a + 1.0) + (a - 1.0) * cosW - beta * sinW) / a0
        }

        fun configurePeaking(sampleRate: Int, freqHz: Float, gainDb: Float, q: Double = 1.0) {
            val a = 10.0.pow(gainDb / 40.0)
            val w0 = 2.0 * PI * freqHz / sampleRate
            val cosW = cos(w0)
            val alpha = sin(w0) / (2.0 * q)
            val a0 = 1.0 + alpha / a
            b0 = (1.0 + alpha * a) / a0
            b1 = (-2.0 * cosW) / a0
            b2 = (1.0 - alpha * a) / a0
            a1 = (-2.0 * cosW) / a0
            a2 = (1.0 - alpha / a) / a0
        }

        fun configureHighShelf(sampleRate: Int, freqHz: Float, gainDb: Float) {
            val a = 10.0.pow(gainDb / 40.0)
            val w0 = 2.0 * PI * freqHz / sampleRate
            val cosW = cos(w0)
            val sinW = sin(w0)
            val beta = sqrt(a) * 1.4142
            val a0 = (a + 1.0) - (a - 1.0) * cosW + beta * sinW
            b0 = (a * ((a + 1.0) + (a - 1.0) * cosW + beta * sinW)) / a0
            b1 = (-2.0 * a * ((a - 1.0) + (a + 1.0) * cosW)) / a0
            b2 = (a * ((a + 1.0) + (a - 1.0) * cosW - beta * sinW)) / a0
            a1 = (2.0 * ((a - 1.0) - (a + 1.0) * cosW)) / a0
            a2 = ((a + 1.0) - (a - 1.0) * cosW - beta * sinW) / a0
        }
    }

    fun applyProcessing(
        source: ProcessedPcmAudio,
        config: AudioProcessingConfig,
        targetSampleRate: Int = source.sampleRate,
        targetChannels: Int = source.channels
    ): ProcessedPcmAudio {
        if (config.isIdentity() &&
            (targetSampleRate <= 0 || targetSampleRate == source.sampleRate) &&
            targetChannels == source.channels
        ) {
            return source
        }
        val sr = source.sampleRate
        val startIdx = ((config.trimStartMs.coerceAtLeast(0L) / 1000.0) * sr).toInt()
            .coerceIn(0, max(0, source.frameCount - 1))
        val endIdx = if (config.trimEndMs > config.trimStartMs) {
            ((config.trimEndMs / 1000.0) * sr).toInt().coerceIn(startIdx + 1, source.frameCount)
        } else {
            source.frameCount
        }
        val trimmedLen = (endIdx - startIdx).coerceAtLeast(1)
        val outLeft = FloatArray(trimmedLen)
        val outRight = FloatArray(trimmedLen)

        val gainLinear = 10.0.pow(config.gainDb / 20.0).toFloat()
        val bal = config.stereoBalance.coerceIn(-1f, 1f)
        val leftBal = if (bal > 0f) 1f - bal else 1f
        val rightBal = if (bal < 0f) 1f + bal else 1f

        val useHp = config.highPassHz > 25f
        val useLp = config.lowPassHz < (sr * 0.48f) && config.lowPassHz < 19500f
        val useEqLow = abs(config.eqLowDb) > 0.1f
        val useEqMid = abs(config.eqMidDb) > 0.1f
        val useEqHigh = abs(config.eqHighDb) > 0.1f

        val hpL = BiquadFilter().apply { if (useHp) configureHighPass(sr, config.highPassHz) }
        val hpR = BiquadFilter().apply { if (useHp) configureHighPass(sr, config.highPassHz) }
        val lpL = BiquadFilter().apply { if (useLp) configureLowPass(sr, config.lowPassHz) }
        val lpR = BiquadFilter().apply { if (useLp) configureLowPass(sr, config.lowPassHz) }
        val eqLowL = BiquadFilter().apply { if (useEqLow) configureLowShelf(sr, 160f, config.eqLowDb) }
        val eqLowR = BiquadFilter().apply { if (useEqLow) configureLowShelf(sr, 160f, config.eqLowDb) }
        val eqMidL = BiquadFilter().apply { if (useEqMid) configurePeaking(sr, 1000f, config.eqMidDb) }
        val eqMidR = BiquadFilter().apply { if (useEqMid) configurePeaking(sr, 1000f, config.eqMidDb) }
        val eqHighL = BiquadFilter().apply { if (useEqHigh) configureHighShelf(sr, 6000f, config.eqHighDb) }
        val eqHighR = BiquadFilter().apply { if (useEqHigh) configureHighShelf(sr, 6000f, config.eqHighDb) }

        val fadeInFrames = ((config.fadeInMs / 1000.0) * sr).toInt().coerceIn(0, trimmedLen)
        val fadeOutFrames = ((config.fadeOutMs / 1000.0) * sr).toInt().coerceIn(0, trimmedLen)

        var peak = 0f
        var sumSq = 0.0

        for (i in 0 until trimmedLen) {
            val srcIdx = startIdx + i
            var l = source.left[srcIdx] * gainLinear * leftBal
            var r = (if (source.channels == 1) source.left[srcIdx] else source.right[srcIdx]) * gainLinear * rightBal

            if (useHp) { l = hpL.process(l); r = hpR.process(r) }
            if (useLp) { l = lpL.process(l); r = lpR.process(r) }
            if (useEqLow) { l = eqLowL.process(l); r = eqLowR.process(r) }
            if (useEqMid) { l = eqMidL.process(l); r = eqMidR.process(r) }
            if (useEqHigh) { l = eqHighL.process(l); r = eqHighR.process(r) }

            var env = 1f
            if (fadeInFrames > 0 && i < fadeInFrames) {
                env *= i.toFloat() / fadeInFrames.toFloat()
            }
            if (fadeOutFrames > 0 && i >= trimmedLen - fadeOutFrames) {
                env *= (trimmedLen - 1 - i).coerceAtLeast(0).toFloat() / fadeOutFrames.toFloat()
            }
            l *= env
            r *= env

            outLeft[i] = l
            outRight[i] = r
            peak = max(peak, max(abs(l), abs(r)))
            sumSq += 0.5 * (l * l + r * r)
        }

        if (config.normalizeMode != NormalizeMode.OFF && peak > 1e-6f) {
            val normFactor = when (config.normalizeMode) {
                NormalizeMode.PEAK -> 0.944f / peak // -0.5 dBFS
                NormalizeMode.LOUDNESS -> {
                    val rms = sqrt(sumSq / trimmedLen).toFloat().coerceAtLeast(1e-5f)
                    val targetRms = 0.178f // ~ -15 dBFS RMS
                    min(targetRms / rms, 0.96f / peak)
                }
                NormalizeMode.OFF -> 1f
            }
            for (i in 0 until trimmedLen) {
                outLeft[i] = (outLeft[i] * normFactor).coerceIn(-1f, 1f)
                outRight[i] = (outRight[i] * normFactor).coerceIn(-1f, 1f)
            }
        } else {
            for (i in 0 until trimmedLen) {
                outLeft[i] = outLeft[i].coerceIn(-1f, 1f)
                outRight[i] = outRight[i].coerceIn(-1f, 1f)
            }
        }

        val channelAdjusted = if (targetChannels == 1) {
            for (i in 0 until trimmedLen) {
                outLeft[i] = 0.5f * (outLeft[i] + outRight[i])
            }
            ProcessedPcmAudio(outLeft, outLeft, sr, 1)
        } else {
            ProcessedPcmAudio(outLeft, outRight, sr, 2)
        }

        return if (targetSampleRate != sr && targetSampleRate > 0) {
            resample(channelAdjusted, targetSampleRate)
        } else {
            channelAdjusted
        }
    }

    fun resample(source: ProcessedPcmAudio, targetSampleRate: Int): ProcessedPcmAudio {
        if (source.sampleRate == targetSampleRate || source.frameCount < 2) return source
        val ratio = source.sampleRate.toDouble() / targetSampleRate.toDouble()
        val outFrames = ((source.frameCount / ratio).toInt()).coerceAtLeast(1)
        val outL = FloatArray(outFrames)
        val outR = FloatArray(outFrames)
        val maxIdx = source.frameCount - 1

        for (i in 0 until outFrames) {
            val pos = i * ratio
            val idx0 = pos.toInt().coerceIn(0, maxIdx)
            val idx1 = (idx0 + 1).coerceIn(0, maxIdx)
            val frac = (pos - idx0).toFloat()
            outL[i] = source.left[idx0] * (1f - frac) + source.left[idx1] * frac
            outR[i] = source.right[idx0] * (1f - frac) + source.right[idx1] * frac
        }
        return ProcessedPcmAudio(outL, outR, targetSampleRate, source.channels)
    }
}
