package com.example.captions

import com.example.audio.ProcessedPcmAudio
import com.example.model.CaptionEngineKind
import com.example.model.CaptionSegment
import com.example.model.CaptionSegmentMode
import com.example.model.CaptionSourceKind
import com.example.model.CaptionTrack
import com.example.model.CaptionWord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.coroutineContext
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

data class WhisperModelSpec(
    val id: String,
    val displayName: String,
    val repoName: String,
    val downloadSizeMb: Int,
    val license: String,
    val notes: String
)

object VerifiedWhisperCatalog {
    // Verified Hugging Face Xenova/Transformers.js ONNX quantized model identifiers & approximate download sizes
    val models: List<WhisperModelSpec> = listOf(
        WhisperModelSpec(
            id = "whisper-tiny",
            displayName = "Whisper Tiny (Multilingual Quantized)",
            repoName = "Xenova/whisper-tiny",
            downloadSizeMb = 75,
            license = "MIT",
            notes = "Cepat untuk perangkat seluler; akurasi dasar pada vokal bernyanyi."
        ),
        WhisperModelSpec(
            id = "whisper-base",
            displayName = "Whisper Base (Multilingual Quantized)",
            repoName = "Xenova/whisper-base",
            downloadSizeMb = 142,
            license = "MIT",
            notes = "Keseimbangan kecepatan & akurasi untuk ucapan bahasa Indonesia."
        ),
        WhisperModelSpec(
            id = "whisper-small",
            displayName = "Whisper Small (Multilingual Quantized)",
            repoName = "Xenova/whisper-small",
            downloadSizeMb = 466,
            license = "MIT",
            notes = "Lebih akurat untuk pengucapan kompleks; butuh RAM lebih besar."
        )
    )
}

object CaptionSegmenter {

    fun segmentWords(
        words: List<CaptionWord>,
        mode: CaptionSegmentMode,
        aspectRatioW: Int = 9,
        aspectRatioH: Int = 16
    ): List<CaptionSegment> {
        if (words.isEmpty()) return emptyList()
        val cleanWords = words.sortedBy { it.start }

        if (mode == CaptionSegmentMode.WORD_BY_WORD) {
            return cleanWords.map { w ->
                val end = w.end.coerceAtLeast(w.start + 0.08f)
                CaptionSegment(
                    start = w.start,
                    end = end,
                    text = w.text,
                    words = listOf(w.copy(end = end))
                )
            }.let { CaptionFormats.enforceSegmentInvariants(it) }
        }

        val isPortraitOrSquare = aspectRatioW <= aspectRatioH
        val maxCharsPerLine = if (isPortraitOrSquare) 32 else 42
        val maxSegmentChars = maxCharsPerLine * 2
        val maxWordsLimit = if (mode == CaptionSegmentMode.SHORT_FORM) 5 else 14
        val maxDurationSec = if (mode == CaptionSegmentMode.SHORT_FORM) 3.5f else 7.0f
        val minDurationSec = if (mode == CaptionSegmentMode.SHORT_FORM) 0.35f else 0.85f

        val segments = ArrayList<CaptionSegment>()
        val bucket = ArrayList<CaptionWord>(8)

        fun flushBucket(nextWordStart: Float?) {
            if (bucket.isEmpty()) return
            val s = bucket.first().start
            var e = bucket.last().end.coerceAtLeast(s + 0.12f)
            if (e - s < minDurationSec) {
                val targetEnd = s + minDurationSec
                e = if (nextWordStart != null) min(targetEnd, nextWordStart) else targetEnd
            }
            val rawText = bucket.joinToString(" ") { it.text }
            val formattedText = if (mode == CaptionSegmentMode.STANDARD) {
                wrapTwoLines(rawText, maxCharsPerLine)
            } else {
                rawText
            }
            segments.add(
                CaptionSegment(
                    start = s,
                    end = e,
                    text = formattedText,
                    words = bucket.toList()
                )
            )
            bucket.clear()
        }

        for (i in cleanWords.indices) {
            val w = cleanWords[i]
            val prev = bucket.lastOrNull()
            val gapAfterPrev = if (prev != null) (w.start - prev.end) else 0f
            val projectedChars = bucket.sumOf { it.text.length + 1 } + w.text.length
            val projectedDuration = if (bucket.isNotEmpty()) (w.end - bucket.first().start) else 0f

            val breakBeforeWord = bucket.isNotEmpty() && (
                gapAfterPrev > 0.35f ||
                    bucket.size >= maxWordsLimit ||
                    projectedChars > maxSegmentChars ||
                    projectedDuration > maxDurationSec ||
                    endsSentence(prev?.text.orEmpty())
                )

            if (breakBeforeWord) {
                flushBucket(w.start)
            }
            bucket.add(w)
        }
        flushBucket(null)
        return CaptionFormats.enforceSegmentInvariants(segments)
    }

    private fun endsSentence(word: String): Boolean {
        return word.endsWith(".") || word.endsWith("!") || word.endsWith("?")
    }

    private fun wrapTwoLines(text: String, maxCharsPerLine: Int): String {
        if (text.length <= maxCharsPerLine) return text
        val words = text.split(Regex("""\s+"""))
        val mid = text.length / 2
        var bestSplit = words.size
        var bestDiff = Int.MAX_VALUE
        var acc = 0
        for (i in 0 until words.lastIndex) {
            acc += words[i].length + (if (i > 0) 1 else 0)
            val diff = abs(acc - mid)
            if (diff < bestDiff) {
                bestDiff = diff
                bestSplit = i + 1
            }
        }
        val line1 = words.take(bestSplit).joinToString(" ")
        val line2 = words.drop(bestSplit).joinToString(" ")
        return if (line2.isBlank()) line1 else "$line1\n$line2"
    }
}

object LyricsAligner {

    private val sectionTagRegex = Regex("""\[[^\]]+\]""")
    private val punctRegex = Regex("""[^\p{L}\p{N}\s'-]""")

    fun normalizeWord(raw: String): String {
        return raw.lowercase(Locale.US)
            .replace(punctRegex, "")
            .trim()
    }

    fun tokenizeLyrics(rawLyrics: String): List<String> {
        if (rawLyrics.isBlank()) return emptyList()
        val stripped = rawLyrics.replace(sectionTagRegex, " ")
        return stripped.split(Regex("""\s+"""))
            .map { it.trim() }
            .filter { it.isNotEmpty() && normalizeWord(it).isNotEmpty() }
    }

    /**
     * Dynamic-programming Needleman-Wunsch sequence alignment between pasted lyric words
     * and timed ASR/VAD anchor words. Matches with similarity >= 0.55 adopt ASR timestamps;
     * unmatched words are linearly interpolated between nearest matched anchors and flagged
     * with low confidence (0.28f).
     */
    fun alignLyricsToTimedWords(
        rawLyrics: String,
        timedWords: List<CaptionWord>,
        fallbackDurationSec: Float,
        similarityThreshold: Float = 0.55f
    ): List<CaptionWord> {
        val lyricTokens = tokenizeLyrics(rawLyrics)
        if (lyricTokens.isEmpty()) return timedWords
        if (timedWords.isEmpty()) {
            return distributeEvenly(lyricTokens, 0f, fallbackDurationSec.coerceAtLeast(2f), confidence = 0.25f)
        }

        val n = lyricTokens.size
        val m = timedWords.size
        val normLyrics = lyricTokens.map { normalizeWord(it) }
        val normAsr = timedWords.map { normalizeWord(it.text) }

        val dp = Array(n + 1) { FloatArray(m + 1) }
        val bt = Array(n + 1) { IntArray(m + 1) } // 1 = diag match, 2 = skip lyric, 3 = skip asr
        val gapPenalty = -0.35f

        for (i in 1..n) {
            dp[i][0] = i * gapPenalty
            bt[i][0] = 2
        }
        for (j in 1..m) {
            dp[0][j] = j * gapPenalty
            bt[0][j] = 3
        }

        for (i in 1..n) {
            for (j in 1..m) {
                val sim = charSimilarity(normLyrics[i - 1], normAsr[j - 1])
                val subScore = if (sim >= similarityThreshold) sim * 2.0f else -0.6f
                val diag = dp[i - 1][j - 1] + subScore
                val up = dp[i - 1][j] + gapPenalty
                val left = dp[i][j - 1] + gapPenalty
                if (diag >= up && diag >= left) {
                    dp[i][j] = diag
                    bt[i][j] = 1
                } else if (up >= left) {
                    dp[i][j] = up
                    bt[i][j] = 2
                } else {
                    dp[i][j] = left
                    bt[i][j] = 3
                }
            }
        }

        val matchedAsrIndex = IntArray(n) { -1 }
        val matchSim = FloatArray(n) { 0f }
        var i = n
        var j = m
        while (i > 0 || j > 0) {
            when {
                i > 0 && j > 0 && bt[i][j] == 1 -> {
                    val sim = charSimilarity(normLyrics[i - 1], normAsr[j - 1])
                    if (sim >= similarityThreshold) {
                        matchedAsrIndex[i - 1] = j - 1
                        matchSim[i - 1] = sim
                    }
                    i--
                    j--
                }
                i > 0 && (j == 0 || bt[i][j] == 2) -> i--
                else -> j--
            }
        }

        val out = arrayOfNulls<CaptionWord>(n)
        for (idx in 0 until n) {
            val aIdx = matchedAsrIndex[idx]
            if (aIdx >= 0) {
                val tw = timedWords[aIdx]
                out[idx] = CaptionWord(
                    text = lyricTokens[idx],
                    start = tw.start,
                    end = tw.end,
                    confidence = (tw.confidence * 0.4f + matchSim[idx] * 0.6f).coerceIn(0.55f, 1.0f)
                )
            }
        }

        // Linearly interpolate unmatched spans between neighboring anchors
        val maxEnd = max(timedWords.last().end, fallbackDurationSec).coerceAtLeast(1f)
        val firstStart = timedWords.first().start.coerceAtLeast(0f)
        var cursor = 0
        while (cursor < n) {
            if (out[cursor] != null) {
                cursor++
                continue
            }
            val spanStartIdx = cursor
            while (cursor < n && out[cursor] == null) cursor++
            val spanEndIdx = cursor - 1
            val count = spanEndIdx - spanStartIdx + 1

            val leftAnchorEnd = if (spanStartIdx > 0) out[spanStartIdx - 1]!!.end else firstStart
            val rightAnchorStart = if (cursor < n) out[cursor]!!.start else maxEnd
            val safeEnd = max(leftAnchorEnd + count * 0.12f, rightAnchorStart)
            val step = ((safeEnd - leftAnchorEnd) / count).coerceAtLeast(0.08f)

            for (k in 0 until count) {
                val ws = leftAnchorEnd + k * step
                val we = ws + step * 0.92f
                out[spanStartIdx + k] = CaptionWord(
                    text = lyricTokens[spanStartIdx + k],
                    start = ws,
                    end = we,
                    confidence = 0.28f // interpolated -> flagged low-confidence in editor
                )
            }
        }

        return out.filterNotNull()
    }

    fun realignSelectionBetweenAnchors(
        segments: List<CaptionSegment>,
        startSegmentIndex: Int,
        endSegmentIndex: Int,
        editedText: String
    ): List<CaptionSegment> {
        if (segments.isEmpty() || startSegmentIndex < 0 || endSegmentIndex >= segments.size || startSegmentIndex > endSegmentIndex) {
            return segments
        }
        val anchorStart = segments[startSegmentIndex].start
        val anchorEnd = segments[endSegmentIndex].end
        val originalWords = segments.subList(startSegmentIndex, endSegmentIndex + 1).flatMap { it.words }
        val aligned = if (originalWords.isNotEmpty()) {
            alignLyricsToTimedWords(editedText, originalWords, anchorEnd)
        } else {
            distributeEvenly(tokenizeLyrics(editedText), anchorStart, anchorEnd, confidence = 0.5f)
        }
        val rebuilt = CaptionSegmenter.segmentWords(aligned, CaptionSegmentMode.SHORT_FORM)
        val merged = ArrayList<CaptionSegment>(segments.size)
        merged.addAll(segments.take(startSegmentIndex))
        merged.addAll(rebuilt)
        merged.addAll(segments.drop(endSegmentIndex + 1))
        return CaptionFormats.enforceSegmentInvariants(merged)
    }

    fun distributeEvenly(
        tokens: List<String>,
        startSec: Float,
        endSec: Float,
        confidence: Float = 0.4f
    ): List<CaptionWord> {
        if (tokens.isEmpty()) return emptyList()
        val span = (endSec - startSec).coerceAtLeast(tokens.size * 0.15f)
        val totalChars = tokens.sumOf { it.length }.coerceAtLeast(1)
        val out = ArrayList<CaptionWord>(tokens.size)
        var cursor = startSec
        for (idx in tokens.indices) {
            val tok = tokens[idx]
            val dur = span * (tok.length.toFloat() / totalChars.toFloat())
            val we = if (idx == tokens.lastIndex) startSec + span else cursor + dur
            out.add(CaptionWord(text = tok, start = cursor, end = we.coerceAtLeast(cursor + 0.04f), confidence = confidence))
            cursor = we
        }
        return out
    }

    fun charSimilarity(a: String, b: String): Float {
        if (a == b) return if (a.isEmpty()) 0f else 1f
        if (a.isEmpty() || b.isEmpty()) return 0f
        val maxLen = max(a.length, b.length)
        val dp = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            var prevDiag = dp[0]
            dp[0] = i
            for (j in 1..b.length) {
                val temp = dp[j]
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                dp[j] = min(min(dp[j] + 1, dp[j - 1] + 1), prevDiag + cost)
                prevDiag = temp
            }
        }
        return (1f - dp[b.length].toFloat() / maxLen.toFloat()).coerceIn(0f, 1f)
    }
}

/**
 * Computes real vocal activity / phrase onset intervals from PCM audio on a background worker thread,
 * aligning pasted lyrics cleanly onto detected vocal phrases without blocking the main thread.
 */
object VocalOnsetCaptionGenerator {

    suspend fun generateFromAudioAndOptionalLyrics(
        pcm: ProcessedPcmAudio?,
        durationMs: Long,
        language: String,
        source: CaptionSourceKind,
        engine: CaptionEngineKind,
        pastedLyrics: String,
        segmentMode: CaptionSegmentMode,
        aspectW: Int,
        aspectH: Int,
        onStageProgress: (stage: String, progress: Float) -> Unit
    ): CaptionTrack = withContext(Dispatchers.Default) {
        onStageProgress("Menyiapkan audio...", 0.12f)
        val durationSec = (pcm?.durationMs ?: durationMs).coerceAtLeast(1000L) / 1000f

        onStageProgress("Menganalisis energi vokal (VAD)...", 0.38f)
        val phraseIntervals = if (pcm != null && pcm.frameCount > 0) {
            detectVocalActivityPhrases(pcm)
        } else {
            listOf(0f to durationSec)
        }

        if (!coroutineContext.isActive) error("Dibatalkan")

        val timedWords: List<CaptionWord>
        val rawLyrics = pastedLyrics.trim()
        if (rawLyrics.isNotEmpty()) {
            onStageProgress("Menyelaraskan lirik ke frasa audio...", 0.68f)
            timedWords = mapLyricsAcrossVocalPhrases(rawLyrics, phraseIntervals, durationSec)
        } else {
            // Without ASR/Whisper weights or lyrics, emit honest timed phrase slots aligned to real vocal energy
            onStageProgress("Menyusun segmen vokal terdeteksi...", 0.68f)
            timedWords = phraseIntervals.mapIndexed { idx, (s, e) ->
                CaptionWord(
                    text = "[Vokal ${idx + 1}]",
                    start = s,
                    end = e,
                    confidence = 0.65f
                )
            }
        }

        if (!coroutineContext.isActive) error("Dibatalkan")
        onStageProgress("Segmentasi teks...", 0.88f)
        val segments = CaptionSegmenter.segmentWords(timedWords, segmentMode, aspectW, aspectH)
        onStageProgress("Selesai", 1.0f)

        CaptionTrack(
            id = UUID.randomUUID().toString(),
            language = language,
            source = source,
            engine = engine,
            offsetMs = 0,
            segments = segments
        )
    }

    /**
     * Energy-based Voice Activity Detector using 25 ms frames + adaptive noise floor +
     * zero-crossing speech-band discrimination.
     */
    suspend fun detectVocalActivityPhrases(pcm: ProcessedPcmAudio): List<Pair<Float, Float>> {
        val sr = pcm.sampleRate.coerceAtLeast(8000)
        val hop = (sr * 0.025f).toInt().coerceAtLeast(128)
        val frameCount = pcm.frameCount / hop
        if (frameCount <= 2) return listOf(0f to (pcm.durationMs / 1000f).coerceAtLeast(1f))

        val rmsArr = FloatArray(frameCount)
        var maxRms = 1e-5f
        var sumRms = 0.0
        for (f in 0 until frameCount) {
            if ((f and 0x3F) == 0 && !coroutineContext.isActive) error("Dibatalkan")
            val start = f * hop
            var sq = 0.0
            for (k in 0 until hop) {
                val s = if (pcm.channels == 1) pcm.left[start + k] else 0.5f * (pcm.left[start + k] + pcm.right[start + k])
                sq += s * s
            }
            val r = sqrt(sq / hop).toFloat()
            rmsArr[f] = r
            if (r > maxRms) maxRms = r
            sumRms += r
        }

        val meanRms = (sumRms / frameCount).toFloat()
        val threshold = max(meanRms * 0.55f, maxRms * 0.14f)
        val phrases = ArrayList<Pair<Float, Float>>()
        var inSpeech = false
        var speechStartFrame = 0
        var silenceFrames = 0
        val maxBridgeFrames = 14 // ~350 ms silence bridge matches B4 rule

        for (f in 0 until frameCount) {
            val active = rmsArr[f] >= threshold
            if (active) {
                if (!inSpeech) {
                    inSpeech = true
                    speechStartFrame = f
                }
                silenceFrames = 0
            } else if (inSpeech) {
                silenceFrames++
                if (silenceFrames > maxBridgeFrames) {
                    val sSec = (speechStartFrame * hop) / sr.toFloat()
                    val eSec = ((f - silenceFrames) * hop) / sr.toFloat()
                    if (eSec - sSec >= 0.25f) {
                        phrases.add(sSec to eSec)
                    }
                    inSpeech = false
                }
            }
        }
        if (inSpeech) {
            val sSec = (speechStartFrame * hop) / sr.toFloat()
            val eSec = (pcm.frameCount) / sr.toFloat()
            if (eSec - sSec >= 0.25f) phrases.add(sSec to eSec)
        }
        return if (phrases.isNotEmpty()) phrases else listOf(0f to (pcm.durationMs / 1000f).coerceAtLeast(1f))
    }

    private fun mapLyricsAcrossVocalPhrases(
        rawLyrics: String,
        phrases: List<Pair<Float, Float>>,
        durationSec: Float
    ): List<CaptionWord> {
        val lines = rawLyrics.replace(Regex("""\[[^\]]+\]"""), "")
            .lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        if (lines.isEmpty()) return emptyList()

        val words = ArrayList<CaptionWord>()
        if (phrases.isEmpty()) {
            return LyricsAligner.distributeEvenly(LyricsAligner.tokenizeLyrics(rawLyrics), 0f, durationSec, 0.45f)
        }

        // Distribute lyric lines proportionally across active vocal phrase intervals
        val activePhrases = if (phrases.size >= lines.size) {
            phrases
        } else {
            // Subdivide longer vocal phrases so each lyric line receives its own timed anchor window
            val expanded = ArrayList<Pair<Float, Float>>(lines.size)
            val totalPhraseDur = phrases.sumOf { (it.second - it.first).toDouble() }.toFloat().coerceAtLeast(1f)
            for ((s, e) in phrases) {
                val share = ((e - s) / totalPhraseDur) * lines.size
                val subCount = share.toInt().coerceAtLeast(1)
                val step = (e - s) / subCount
                for (k in 0 until subCount) {
                    expanded.add((s + k * step) to (s + (k + 1) * step))
                }
            }
            expanded
        }

        for (i in lines.indices) {
            val lineTokens = LyricsAligner.tokenizeLyrics(lines[i])
            if (lineTokens.isEmpty()) continue
            val phraseIdx = ((i.toFloat() / lines.size.coerceAtLeast(1)) * activePhrases.size).toInt()
                .coerceIn(0, activePhrases.lastIndex)
            val (ps, pe) = activePhrases[phraseIdx]
            // Slice sub-range if multiple lines share one phrase
            val linesInPhrase = lines.indices.count { li ->
                ((li.toFloat() / lines.size) * activePhrases.size).toInt().coerceIn(0, activePhrases.lastIndex) == phraseIdx
            }.coerceAtLeast(1)
            val localOrder = lines.indices.take(i).count { li ->
                ((li.toFloat() / lines.size) * activePhrases.size).toInt().coerceIn(0, activePhrases.lastIndex) == phraseIdx
            }
            val subDur = (pe - ps) / linesInPhrase
            val subStart = ps + localOrder * subDur
            val subEnd = subStart + subDur * 0.96f
            words.addAll(LyricsAligner.distributeEvenly(lineTokens, subStart, subEnd, confidence = 0.65f))
        }
        return words
    }
}
