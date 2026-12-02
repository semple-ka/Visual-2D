package com.example.audio

import com.example.model.AudioAnalysisSettings
import com.example.model.FrequencyBandConfig
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

data class AudioAnalysisFrame(
    val timeMs: Long = 0L,
    val spectrumBins: FloatArray = FloatArray(64),
    val bandEnergies: Map<String, Float> = emptyMap(),
    val rms: Float = 0f,
    val peak: Float = 0f,
    val spectralFlux: Float = 0f,
    val spectralCentroidHz: Float = 0f,
    val beatEvent: Float = 0f,
    val beatStrength: Float = 0f,
    val bpmPhase: Float = 0f,
    val waveformSamples: FloatArray = FloatArray(128)
) {
    fun getBand(id: String): Float = bandEnergies[id] ?: 0f
}

class FftAnalyzer {

    private var cachedWindowSize = -1
    private var hannWindow = FloatArray(0)
    private var scratchReal = FloatArray(0)
    private var scratchImag = FloatArray(0)
    private var scratchMags = FloatArray(0)

    // Precomputed stage twiddle factors for computeFft(n)
    private var cachedTwiddleSize = -1
    private var stageCos = FloatArray(0)
    private var stageSin = FloatArray(0)

    // Precomputed 64 log-spaced display bin bounds
    private var cachedBinFftSize = -1
    private var cachedBinSampleRate = -1
    private val displayBinStart = IntArray(64)
    private val displayBinEnd = IntArray(64)

    private fun ensureFftCache(n: Int) {
        if (cachedWindowSize != n) {
            val w = FloatArray(n)
            val denom = (n - 1).coerceAtLeast(1)
            for (i in 0 until n) {
                w[i] = (0.5 * (1.0 - cos(2.0 * PI * i / denom))).toFloat()
            }
            hannWindow = w
            scratchReal = FloatArray(n)
            scratchImag = FloatArray(n)
            scratchMags = FloatArray(n / 2)
            cachedWindowSize = n
        }
        if (cachedTwiddleSize != n) {
            var stages = 0
            var temp = n
            while (temp > 1) {
                stages++
                temp = temp shr 1
            }
            val cArr = FloatArray(stages)
            val sArr = FloatArray(stages)
            var len = 2
            for (st in 0 until stages) {
                val angle = -2.0 * PI / len
                cArr[st] = cos(angle).toFloat()
                sArr[st] = sin(angle).toFloat()
                len = len shl 1
            }
            stageCos = cArr
            stageSin = sArr
            cachedTwiddleSize = n
        }
    }

    private fun ensureDisplayBins(fftSize: Int, sampleRate: Int) {
        if (cachedBinFftSize == fftSize && cachedBinSampleRate == sampleRate) return
        val halfBins = fftSize / 2
        val binHz = sampleRate.toFloat() / fftSize.toFloat()
        val minFreq = 24f
        val maxFreq = min(20000f, sampleRate / 2f).coerceAtLeast(minFreq + 1f)
        val logRatio = ln((maxFreq / minFreq).toDouble())
        for (i in 0 until 64) {
            val f0 = minFreq * exp(logRatio * i / 64).toFloat()
            val f1 = minFreq * exp(logRatio * (i + 1) / 64).toFloat()
            val b0 = (f0 / binHz).toInt().coerceIn(0, halfBins - 1)
            val b1 = (f1 / binHz).toInt().coerceIn(b0, halfBins - 1)
            displayBinStart[i] = b0
            displayBinEnd[i] = b1
        }
        cachedBinFftSize = fftSize
        cachedBinSampleRate = sampleRate
    }

    /**
     * In-place iterative Cooley-Tukey Radix-2 FFT.
     * [real] and [imag] must have power-of-two length.
     */
    fun computeFft(real: FloatArray, imag: FloatArray) {
        val n = real.size
        require(n > 0 && (n and (n - 1)) == 0) { "FFT size must be power of two, was $n" }
        ensureFftCache(n)

        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                val tr = real[i]; real[i] = real[j]; real[j] = tr
                val ti = imag[i]; imag[i] = imag[j]; imag[j] = ti
            }
        }

        var len = 2
        var stage = 0
        while (len <= n) {
            val halfLen = len shr 1
            val wLenR = stageCos[stage]
            val wLenI = stageSin[stage]
            var i = 0
            while (i < n) {
                var wR = 1f
                var wI = 0f
                for (k in 0 until halfLen) {
                    val uR = real[i + k]
                    val uI = imag[i + k]
                    val idx = i + k + halfLen
                    val tR = real[idx] * wR - imag[idx] * wI
                    val tI = real[idx] * wI + imag[idx] * wR
                    real[i + k] = uR + tR
                    imag[i + k] = uI + tI
                    real[idx] = uR - tR
                    imag[idx] = uI - tI
                    val nextWR = wR * wLenR - wI * wLenI
                    wI = wR * wLenI + wI * wLenR
                    wR = nextWR
                }
                i += len
            }
            len = len shl 1
            stage++
        }
    }

    @Synchronized
    fun analyzeFrameAtTimeMs(
        pcm: ProcessedPcmAudio?,
        timeMs: Long,
        settings: AudioAnalysisSettings,
        bpm: Float,
        beatTimestampsMs: List<Long>,
        previousFrame: AudioAnalysisFrame? = null,
        deltaTimeMs: Float = 33.3f
    ): AudioAnalysisFrame {
        if (pcm == null || pcm.frameCount <= 0 || pcm.sampleRate <= 0) {
            return AudioAnalysisFrame(timeMs = timeMs)
        }
        return analyzeWindowInternal(
            totalFrames = pcm.frameCount,
            sampleRate = pcm.sampleRate,
            timeMs = timeMs,
            settings = settings,
            bpm = bpm,
            beatTimestampsMs = beatTimestampsMs,
            previousFrame = previousFrame,
            deltaTimeMs = deltaTimeMs
        ) { idx ->
            if (pcm.channels == 1) pcm.left[idx] else 0.5f * (pcm.left[idx] + pcm.right[idx])
        }
    }

    @Synchronized
    fun analyzeFrameAtTimeMs(
        monoPcm: FloatArray,
        sampleRate: Int,
        timeMs: Long,
        settings: AudioAnalysisSettings,
        bpm: Float,
        beatTimestampsMs: List<Long>,
        previousFrame: AudioAnalysisFrame? = null,
        deltaTimeMs: Float = 33.3f
    ): AudioAnalysisFrame {
        if (monoPcm.isEmpty() || sampleRate <= 0) {
            return AudioAnalysisFrame(timeMs = timeMs)
        }
        return analyzeWindowInternal(
            totalFrames = monoPcm.size,
            sampleRate = sampleRate,
            timeMs = timeMs,
            settings = settings,
            bpm = bpm,
            beatTimestampsMs = beatTimestampsMs,
            previousFrame = previousFrame,
            deltaTimeMs = deltaTimeMs
        ) { idx ->
            monoPcm[idx]
        }
    }

    private inline fun analyzeWindowInternal(
        totalFrames: Int,
        sampleRate: Int,
        timeMs: Long,
        settings: AudioAnalysisSettings,
        bpm: Float,
        beatTimestampsMs: List<Long>,
        previousFrame: AudioAnalysisFrame?,
        deltaTimeMs: Float,
        sampleAt: (Int) -> Float
    ): AudioAnalysisFrame {
        val fftSize = settings.fftSize.takeIf { it == 512 || it == 1024 || it == 2048 || it == 4096 } ?: 2048
        ensureFftCache(fftSize)
        ensureDisplayBins(fftSize, sampleRate)

        val window = hannWindow
        val real = scratchReal
        val imag = scratchImag
        val mags = scratchMags

        val lastIndex = totalFrames - 1
        val centerSample = ((timeMs / 1000.0) * sampleRate).toInt().coerceIn(0, lastIndex)
        val startSample = (centerSample - fftSize / 2).coerceIn(0, max(0, totalFrames - fftSize))

        var sumSq = 0.0
        var peakVal = 0f

        for (i in 0 until fftSize) {
            val idx = startSample + i
            val sample = if (idx < totalFrames) sampleAt(idx) else 0f
            val absS = abs(sample)
            if (absS > peakVal) peakVal = absS
            sumSq += sample * sample
            real[i] = sample * window[i]
            imag[i] = 0f
        }

        val rawRms = sqrt(sumSq / fftSize).toFloat()
        computeFft(real, imag)

        val halfBins = fftSize / 2
        val binHz = sampleRate.toFloat() / fftSize.toFloat()
        var weightedFreqSum = 0f
        var totalMagSum = 0f
        val invScaleDenom = 1f / (fftSize * 0.25f)
        val sensFactor = 12f * settings.sensitivity
        val invLn13 = 1f / ln(13f)

        for (b in 0 until halfBins) {
            val mag = hypot(real[b].toDouble(), imag[b].toDouble()).toFloat() * invScaleDenom
            val scaled = (ln(1f + mag * sensFactor) * invLn13).coerceIn(0f, 1.5f)
            mags[b] = scaled
            weightedFreqSum += (b * binHz) * mag
            totalMagSum += mag
        }

        val centroidHz = if (totalMagSum > 1e-6f) weightedFreqSum / totalMagSum else 0f

        val displayBinCount = 64
        val displayBins = FloatArray(displayBinCount)
        val prevBins = previousFrame?.spectrumBins
        val smooth = settings.smoothing.coerceIn(0f, 0.95f)
        val oneMinusSmooth = 1f - smooth

        for (i in 0 until displayBinCount) {
            val b0 = displayBinStart[i]
            val b1 = displayBinEnd[i]
            var maxBand = 0f
            for (b in b0..b1) {
                if (mags[b] > maxBand) maxBand = mags[b]
            }
            val prev = if (prevBins != null && i < prevBins.size) prevBins[i] else 0f
            displayBins[i] = (prev * smooth + maxBand * oneMinusSmooth).coerceIn(0f, 1f)
        }

        val attackCoeff = exp(-deltaTimeMs / settings.attackMs.coerceAtLeast(1f))
        val releaseCoeff = exp(-deltaTimeMs / settings.releaseMs.coerceAtLeast(1f))
        val bandMap = LinkedHashMap<String, Float>(settings.bands.size)

        for (band in settings.bands) {
            val rawEnergy = computeBandEnergy(mags, binHz, band)
            val prevEnergy = previousFrame?.bandEnergies?.get(band.id) ?: 0f
            val coeff = if (rawEnergy > prevEnergy) attackCoeff else releaseCoeff
            val smoothed = (prevEnergy * coeff + rawEnergy * (1f - coeff)).coerceIn(0f, 1f)
            bandMap[band.id] = smoothed
        }

        var fluxSum = 0f
        if (prevBins != null) {
            for (i in 0 until displayBinCount) {
                val diff = displayBins[i] - prevBins[i]
                if (diff > 0f) fluxSum += diff
            }
        }
        val spectralFlux = (fluxSum / 8f).coerceIn(0f, 1f)

        val beatIntervalMs = (60_000f / bpm.coerceIn(20f, 400f)).coerceAtLeast(150f)
        val nearestBeatDiff = if (beatTimestampsMs.isNotEmpty()) {
            nearestSortedBeatDeltaMs(beatTimestampsMs, timeMs)
        } else {
            val mod = timeMs % beatIntervalMs.toLong()
            min(mod.toFloat(), beatIntervalMs - mod)
        }
        val beatTrigger = exp(-nearestBeatDiff / 95f).coerceIn(0f, 1f)
        val bassBoost = bandMap["bass"] ?: rawRms
        val beatStrength = (beatTrigger * (0.55f + 0.45f * bassBoost)).coerceIn(0f, 1f)
        val bpmPhase = ((timeMs % beatIntervalMs.toLong()) / beatIntervalMs).coerceIn(0f, 1f)

        val waveLen = 128
        val waveSlice = FloatArray(waveLen)
        val step = max(1, fftSize / waveLen)
        for (i in 0 until waveLen) {
            val idx = (startSample + i * step).coerceIn(0, lastIndex)
            waveSlice[i] = sampleAt(idx).coerceIn(-1f, 1f)
        }

        return AudioAnalysisFrame(
            timeMs = timeMs,
            spectrumBins = displayBins,
            bandEnergies = bandMap,
            rms = (rawRms * settings.sensitivity).coerceIn(0f, 1f),
            peak = peakVal.coerceIn(0f, 1f),
            spectralFlux = spectralFlux,
            spectralCentroidHz = centroidHz,
            beatEvent = beatTrigger,
            beatStrength = beatStrength,
            bpmPhase = bpmPhase,
            waveformSamples = waveSlice
        )
    }

    private fun nearestSortedBeatDeltaMs(beats: List<Long>, timeMs: Long): Float {
        val idx = beats.binarySearch(timeMs)
        if (idx >= 0) return 0f
        val ins = -idx - 1
        var best = Float.MAX_VALUE
        if (ins < beats.size) {
            best = abs(beats[ins] - timeMs).toFloat()
        }
        if (ins > 0) {
            val prevDelta = abs(timeMs - beats[ins - 1]).toFloat()
            if (prevDelta < best) best = prevDelta
        }
        return best
    }

    private fun computeBandEnergy(
        mags: FloatArray,
        binHz: Float,
        band: FrequencyBandConfig
    ): Float {
        val startBin = (band.minHz / binHz).toInt().coerceIn(0, mags.lastIndex)
        val endBin = (band.maxHz / binHz).toInt().coerceIn(startBin, mags.lastIndex)
        var sum = 0f
        var maxVal = 0f
        var count = 0
        for (b in startBin..endBin) {
            val v = mags[b]
            sum += v
            if (v > maxVal) maxVal = v
            count++
        }
        if (count == 0) return 0f
        val avg = sum / count
        return (avg * 0.6f + maxVal * 0.4f).coerceIn(0f, 1f)
    }
}
