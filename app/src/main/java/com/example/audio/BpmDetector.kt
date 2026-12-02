package com.example.audio

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class BpmEstimationResult(
    val estimatedBpm: Float,
    val confidence: Float,
    val halfTimeCandidate: Float,
    val doubleTimeCandidate: Float,
    val beatTimestampsMs: List<Long>
)

class BpmDetector {

    /**
     * Estimates BPM from actual decoded PCM samples using short-time energy +
     * half-wave rectified onset flux and lag autocorrelation across 55..195 BPM.
     */
    fun estimateBpm(monoPcm: FloatArray, sampleRate: Int): BpmEstimationResult {
        if (monoPcm.size < sampleRate * 2 || sampleRate <= 0) {
            return BpmEstimationResult(
                estimatedBpm = 120f,
                confidence = 0f,
                halfTimeCandidate = 60f,
                doubleTimeCandidate = 240f,
                beatTimestampsMs = emptyList()
            )
        }

        // Analyze up to the first 90 seconds with 10 ms hop (~100 Hz) for crisp tempo precision
        val maxSamples = min(monoPcm.size, sampleRate * 90)
        val hopSamples = (sampleRate * 0.01f).toInt().coerceAtLeast(128) // 10 ms hop (~100 Hz)
        val frameRate = sampleRate.toFloat() / hopSamples.toFloat()
        val numFrames = maxSamples / hopSamples
        if (numFrames < 200) {
            return BpmEstimationResult(120f, 0f, 60f, 240f, emptyList())
        }

        // Compute short-time RMS energy per 10ms frame
        val energy = FloatArray(numFrames)
        for (f in 0 until numFrames) {
            val start = f * hopSamples
            var sumSq = 0f
            for (i in start until start + hopSamples) {
                val s = monoPcm[i]
                sumSq += s * s
            }
            energy[f] = sqrt(sumSq / hopSamples)
        }

        // Half-wave rectified onset novelty function
        val onset = FloatArray(numFrames)
        var meanOnset = 0f
        for (f in 1 until numFrames) {
            val diff = max(0f, energy[f] - energy[f - 1])
            onset[f] = diff
            meanOnset += diff
        }
        meanOnset /= numFrames
        for (f in 0 until numFrames) {
            onset[f] = max(0f, onset[f] - meanOnset * 0.85f)
        }

        // Autocorrelation over BPM range 55..210
        val minBpm = 55f
        val maxBpm = 210f
        val minLag = ((60f / maxBpm) * frameRate).toInt().coerceAtLeast(6)
        val maxLag = ((60f / minBpm) * frameRate).toInt().coerceAtMost(numFrames / 2)

        if (maxLag <= minLag) {
            return BpmEstimationResult(120f, 0f, 60f, 240f, emptyList())
        }

        val corrCurve = FloatArray(maxLag + 1)
        var bestLag = minLag
        var bestWeightedCorr = 0f
        var bestRawCorr = 0f
        var totalCorr = 0f
        var lagCount = 0

        for (lag in minLag..maxLag) {
            var corr = 0f
            val limit = numFrames - lag
            for (i in 0 until limit) {
                corr += onset[i] * onset[i + lag]
            }
            corr /= limit.coerceAtLeast(1)
            corrCurve[lag] = corr
            totalCorr += corr
            lagCount++

            // Gentle perceptual weighting centered around 120 BPM to prefer musical tempo over half-time
            val candidateBpm = 60f * frameRate / lag
            val distOctaves = kotlin.math.abs(kotlin.math.ln((candidateBpm / 120f).toDouble()))
            val tempoWeight = exp(-0.18 * distOctaves * distOctaves).toFloat()
            val weighted = corr * tempoWeight

            if (weighted > bestWeightedCorr) {
                bestWeightedCorr = weighted
                bestRawCorr = corr
                bestLag = lag
            }
        }

        // Fundamental octave check: if lag/2 is also strongly correlated, it's the true beat (not half-time)
        val halfCenter = (bestLag / 2f).roundToInt()
        if (halfCenter in (minLag + 1) until maxLag) {
            var localBestHalfLag = halfCenter
            var localBestHalfCorr = 0f
            for (d in -2..2) {
                val cand = halfCenter + d
                if (cand in minLag..maxLag && corrCurve[cand] > localBestHalfCorr) {
                    localBestHalfCorr = corrCurve[cand]
                    localBestHalfLag = cand
                }
            }
            if (localBestHalfCorr >= bestRawCorr * 0.72f) {
                bestLag = localBestHalfLag
                bestRawCorr = localBestHalfCorr
            }
        }

        // Parabolic interpolation around bestLag for sub-frame BPM accuracy
        val refinedLag = if (bestLag > minLag && bestLag < maxLag) {
            val y0 = corrCurve[bestLag - 1]
            val y1 = corrCurve[bestLag]
            val y2 = corrCurve[bestLag + 1]
            val denom = 2f * (y0 - 2f * y1 + y2)
            if (abs(denom) > 1e-9f) {
                bestLag + ((y0 - y2) / denom).coerceIn(-0.5f, 0.5f)
            } else bestLag.toFloat()
        } else {
            bestLag.toFloat()
        }

        val rawBpm = (60f * frameRate / refinedLag).coerceIn(40f, 220f)
        val avgCorr = if (lagCount > 0) totalCorr / lagCount else 1f
        val prominence = if (avgCorr > 1e-9f) ((bestRawCorr - avgCorr) / (bestRawCorr + 1e-9f)) else 0f
        val confidence = (prominence * 1.4f).coerceIn(0.05f, 0.98f)

        val roundedBpm = (rawBpm * 2f).roundToInt() / 2f
        val beats = detectBeatOnsets(onset, frameRate, roundedBpm, (monoPcm.size * 1000L) / sampleRate)

        return BpmEstimationResult(
            estimatedBpm = roundedBpm,
            confidence = confidence,
            halfTimeCandidate = (roundedBpm / 2f).coerceAtLeast(20f),
            doubleTimeCandidate = (roundedBpm * 2f).coerceAtMost(400f),
            beatTimestampsMs = beats
        )
    }

    private fun detectBeatOnsets(
        onset: FloatArray,
        frameRate: Float,
        bpm: Float,
        durationMs: Long
    ): List<Long> {
        val beatIntervalMs = (60_000f / bpm.coerceIn(20f, 400f)).toLong().coerceAtLeast(150L)
        // Find best phase offset in first 2 seconds matching maximum onset energy
        val searchFrames = min(onset.size - 1, (frameRate * 2f).toInt())
        var bestOffsetFrame = 0
        var bestScore = -1f
        val stepFrames = max(1, ((beatIntervalMs / 1000f) * frameRate).roundToInt())

        for (offset in 0 until min(stepFrames, searchFrames)) {
            var score = 0f
            var pos = offset
            var count = 0
            while (pos < onset.size && count < 16) {
                score += onset[pos]
                pos += stepFrames
                count++
            }
            if (score > bestScore) {
                bestScore = score
                bestOffsetFrame = offset
            }
        }

        val firstBeatMs = ((bestOffsetFrame / frameRate) * 1000f).toLong()
        return buildBeatGrid(durationMs, bpm, firstBeatMs)
    }

    fun buildBeatGrid(durationMs: Long, bpm: Float, offsetMs: Long = 0L): List<Long> {
        val safeBpm = bpm.coerceIn(20f, 400f)
        val intervalMs = 60_000.0 / safeBpm
        val beats = ArrayList<Long>()
        var t = offsetMs.toDouble()
        if (t < 0) {
            val steps = ((-t) / intervalMs).toInt() + 1
            t += steps * intervalMs
        }
        while (t <= durationMs) {
            beats.add(t.toLong())
            t += intervalMs
        }
        return beats
    }

    fun snapTimeToBeat(timeMs: Long, bpm: Float, offsetMs: Long, subdivision: Int = 1): Long {
        val safeBpm = bpm.coerceIn(20f, 400f)
        val stepMs = (60_000.0 / safeBpm) / subdivision.coerceIn(1, 4)
        val rel = (timeMs - offsetMs).toDouble()
        val snappedSteps = (rel / stepMs).roundToInt()
        return (offsetMs + snappedSteps * stepMs).toLong().coerceAtLeast(0L)
    }

    fun computeBpmFromTaps(tapTimestampsMs: List<Long>): Float? {
        if (tapTimestampsMs.size < 2) return null
        val recent = tapTimestampsMs.takeLast(8)
        val intervals = mutableListOf<Long>()
        for (i in 1 until recent.size) {
            val delta = recent[i] - recent[i - 1]
            if (delta in 140L..3200L) {
                intervals += delta
            }
        }
        if (intervals.isEmpty()) return null
        val avgMs = intervals.average()
        val bpm = (60_000.0 / avgMs).toFloat()
        return (bpm * 10f).roundToInt() / 10f
    }
}
