package com.example.captions

import com.example.model.CaptionHighlightMode
import com.example.model.CaptionInAnimation
import com.example.model.CaptionLoopAnimation
import com.example.model.CaptionOutAnimation
import com.example.model.CaptionPositionPreset
import com.example.model.CaptionSegment
import com.example.model.CaptionSegmentMode
import com.example.model.CaptionStyleConfig
import com.example.model.CaptionStylePreset
import com.example.model.CaptionTrack
import com.example.model.CaptionWord
import com.example.model.TypographyFont
import java.util.Locale
import java.util.UUID

object CaptionPresets {

    fun styleForPreset(preset: CaptionStylePreset): CaptionStyleConfig {
        return when (preset) {
            CaptionStylePreset.CLEAN_BOTTOM -> CaptionStyleConfig(
                preset = CaptionStylePreset.CLEAN_BOTTOM,
                fontFamily = TypographyFont.INTER,
                bold = true,
                sizeU = 0.085f,
                fillColorHex = 0xFFFFFFFF,
                highlightColorHex = 0xFF7CF2E8,
                outlineWidthU = 0.006f,
                outlineColorHex = 0xFF000000,
                outlineAlpha = 0.90f,
                boxEnabled = false,
                uppercase = false,
                positionPreset = CaptionPositionPreset.BOTTOM,
                posX = 0.5f,
                posY = 0.80f,
                segmentMode = CaptionSegmentMode.SHORT_FORM,
                inAnimation = CaptionInAnimation.FADE,
                outAnimation = CaptionOutAnimation.FADE_OUT,
                highlightMode = CaptionHighlightMode.NONE,
                loopAnimation = CaptionLoopAnimation.NONE
            )

            CaptionStylePreset.POP_WORD -> CaptionStyleConfig(
                preset = CaptionStylePreset.POP_WORD,
                fontFamily = TypographyFont.MONTSERRAT,
                bold = true,
                sizeU = 0.10f,
                fillColorHex = 0xFFFFFFFF,
                highlightColorHex = 0xFFFFD400,
                outlineWidthU = 0.007f,
                outlineColorHex = 0xFF000000,
                outlineAlpha = 0.92f,
                boxEnabled = false,
                uppercase = true,
                positionPreset = CaptionPositionPreset.BOTTOM,
                posX = 0.5f,
                posY = 0.78f,
                segmentMode = CaptionSegmentMode.WORD_BY_WORD,
                inAnimation = CaptionInAnimation.WORD_REVEAL,
                outAnimation = CaptionOutAnimation.CUT,
                highlightMode = CaptionHighlightMode.ACTIVE_WORD_POP,
                loopAnimation = CaptionLoopAnimation.NONE
            )

            CaptionStylePreset.KARAOKE_BAR -> CaptionStyleConfig(
                preset = CaptionStylePreset.KARAOKE_BAR,
                fontFamily = TypographyFont.POPPINS,
                bold = true,
                sizeU = 0.085f,
                fillColorHex = 0x73FFFFFF,
                highlightColorHex = 0xFF7CF2E8,
                outlineWidthU = 0.0045f,
                outlineColorHex = 0xFF0A0B10,
                outlineAlpha = 0.85f,
                boxEnabled = true,
                boxColorHex = 0xFF090B12,
                boxAlpha = 0.55f,
                boxCornerU = 0.02f,
                boxPaddingU = 0.02f,
                uppercase = false,
                positionPreset = CaptionPositionPreset.BOTTOM,
                posX = 0.5f,
                posY = 0.80f,
                segmentMode = CaptionSegmentMode.SHORT_FORM,
                inAnimation = CaptionInAnimation.SLIDE_UP,
                outAnimation = CaptionOutAnimation.FADE_OUT,
                highlightMode = CaptionHighlightMode.KARAOKE_SWEEP,
                loopAnimation = CaptionLoopAnimation.NONE
            )

            CaptionStylePreset.IMPACT_CAPS -> CaptionStyleConfig(
                preset = CaptionStylePreset.IMPACT_CAPS,
                fontFamily = TypographyFont.BEBAS_NEUE,
                bold = true,
                sizeU = 0.13f,
                fillColorHex = 0xFFFFFFFF,
                highlightColorHex = 0xFFFFD400,
                activeBoxTextColorHex = 0xFF111111,
                outlineWidthU = 0.008f,
                outlineColorHex = 0xFF111111,
                outlineAlpha = 0.95f,
                boxEnabled = false,
                uppercase = true,
                positionPreset = CaptionPositionPreset.CENTER,
                posX = 0.5f,
                posY = 0.55f,
                segmentMode = CaptionSegmentMode.SHORT_FORM,
                inAnimation = CaptionInAnimation.POP,
                outAnimation = CaptionOutAnimation.POP_OUT,
                highlightMode = CaptionHighlightMode.ACTIVE_WORD_BOX,
                loopAnimation = CaptionLoopAnimation.NONE
            )

            CaptionStylePreset.SOFT_BOX -> CaptionStyleConfig(
                preset = CaptionStylePreset.SOFT_BOX,
                fontFamily = TypographyFont.INTER,
                bold = false,
                sizeU = 0.075f,
                fillColorHex = 0xFFFFFFFF,
                highlightColorHex = 0xFF00E5FF,
                outlineWidthU = 0.004f,
                outlineColorHex = 0xFF000000,
                outlineAlpha = 0.55f,
                boxEnabled = true,
                boxColorHex = 0xFF000000,
                boxAlpha = 0.60f,
                boxPaddingU = 0.025f,
                boxCornerU = 0.02f,
                uppercase = false,
                positionPreset = CaptionPositionPreset.BOTTOM,
                posX = 0.5f,
                posY = 0.80f,
                segmentMode = CaptionSegmentMode.STANDARD,
                inAnimation = CaptionInAnimation.BOX_WIPE,
                outAnimation = CaptionOutAnimation.FADE_OUT,
                highlightMode = CaptionHighlightMode.NONE,
                loopAnimation = CaptionLoopAnimation.NONE
            )

            CaptionStylePreset.TYPEWRITER_MONO -> CaptionStyleConfig(
                preset = CaptionStylePreset.TYPEWRITER_MONO,
                fontFamily = TypographyFont.SPACE_MONO,
                bold = true,
                sizeU = 0.075f,
                fillColorHex = 0xFFE6FFE9,
                highlightColorHex = 0xFF4DFFA6,
                outlineWidthU = 0.005f,
                outlineColorHex = 0xFF08100B,
                outlineAlpha = 0.90f,
                boxEnabled = true,
                boxColorHex = 0xFF060B08,
                boxAlpha = 0.50f,
                uppercase = false,
                positionPreset = CaptionPositionPreset.BOTTOM,
                posX = 0.5f,
                posY = 0.79f,
                segmentMode = CaptionSegmentMode.SHORT_FORM,
                inAnimation = CaptionInAnimation.TYPEWRITER,
                outAnimation = CaptionOutAnimation.TYPEWRITER_OUT,
                highlightMode = CaptionHighlightMode.NONE,
                loopAnimation = CaptionLoopAnimation.NONE
            )
        }
    }
}

enum class SubtitleFileFormat(val extension: String, val mimeType: String) {
    SRT("srt", "application/x-subrip"),
    VTT("vtt", "text/vtt"),
    LRC("lrc", "text/plain")
}

object CaptionFormats {

    fun exportTrack(track: CaptionTrack, format: SubtitleFileFormat): String {
        val offsetSec = track.offsetMs / 1000f
        return when (format) {
            SubtitleFileFormat.SRT -> buildString {
                track.segments.forEachIndexed { idx, seg ->
                    val s = (seg.start + offsetSec).coerceAtLeast(0f)
                    val e = (seg.end + offsetSec).coerceAtLeast(s + 0.05f)
                    append(idx + 1).append('\n')
                    append(formatSrtTime(s)).append(" --> ").append(formatSrtTime(e)).append('\n')
                    append(seg.text.trim()).append("\n\n")
                }
            }

            SubtitleFileFormat.VTT -> buildString {
                append("WEBVTT\n\n")
                track.segments.forEachIndexed { idx, seg ->
                    val s = (seg.start + offsetSec).coerceAtLeast(0f)
                    val e = (seg.end + offsetSec).coerceAtLeast(s + 0.05f)
                    append(idx + 1).append('\n')
                    append(formatVttTime(s)).append(" --> ").append(formatVttTime(e)).append('\n')
                    append(seg.text.trim()).append("\n\n")
                }
            }

            SubtitleFileFormat.LRC -> buildString {
                track.segments.forEach { seg ->
                    val s = (seg.start + offsetSec).coerceAtLeast(0f)
                    append('[').append(formatLrcTime(s)).append(']').append(seg.text.replace('\n', ' ').trim()).append('\n')
                }
            }
        }
    }

    fun importTrack(
        rawContent: String,
        filenameOrHint: String = "",
        language: String = "id"
    ): CaptionTrack {
        val normalized = rawContent.replace("\r\n", "\n").replace('\r', '\n').trim()
        val segments = when {
            filenameOrHint.endsWith(".vtt", true) || normalized.startsWith("WEBVTT", ignoreCase = true) ->
                parseVtt(normalized)
            filenameOrHint.endsWith(".lrc", true) || Regex("""^\[\d{1,2}:\d{2}(\.\d{1,3})?\]""", RegexOption.MULTILINE).containsMatchIn(normalized) ->
                parseLrc(normalized)
            else -> parseSrt(normalized)
        }
        return CaptionTrack(
            id = UUID.randomUUID().toString(),
            language = language,
            segments = enforceSegmentInvariants(segments)
        )
    }

    private fun parseSrt(content: String): List<CaptionSegment> {
        val blocks = content.split(Regex("""\n\s*\n"""))
        val out = ArrayList<CaptionSegment>(blocks.size)
        val tsRegex = Regex("""(\d{1,2}:\d{2}:\d{2}[,.]\d{1,3})\s*-->\s*(\d{1,2}:\d{2}:\d{2}[,.]\d{1,3})""")
        for (block in blocks) {
            val lines = block.lines().map { it.trimEnd() }.filter { it.isNotBlank() }
            if (lines.isEmpty()) continue
            var tsLineIdx = -1
            var match: MatchResult? = null
            for (i in lines.indices) {
                val m = tsRegex.find(lines[i])
                if (m != null) {
                    tsLineIdx = i
                    match = m
                    break
                }
            }
            if (match == null) continue
            val start = parseTimestampToSec(match.groupValues[1])
            val end = parseTimestampToSec(match.groupValues[2]).coerceAtLeast(start + 0.05f)
            val text = lines.drop(tsLineIdx + 1).joinToString("\n").trim()
            if (text.isNotEmpty()) {
                out.add(buildSegmentWithUniformWords(start, end, text))
            }
        }
        return out
    }

    private fun parseVtt(content: String): List<CaptionSegment> {
        val cleaned = content.removePrefix("\uFEFF").replace(Regex("""^WEBVTT[^\n]*\n+"""), "")
        val blocks = cleaned.split(Regex("""\n\s*\n"""))
        val out = ArrayList<CaptionSegment>(blocks.size)
        val tsRegex = Regex("""((?:\d{1,2}:)?\d{2}:\d{2}[.,]\d{1,3})\s*-->\s*((?:\d{1,2}:)?\d{2}:\d{2}[.,]\d{1,3})""")
        for (block in blocks) {
            val lines = block.lines().filter { it.isNotBlank() }
            if (lines.isEmpty() || lines.first().startsWith("NOTE")) continue
            var tsIdx = -1
            var match: MatchResult? = null
            for (i in lines.indices) {
                val m = tsRegex.find(lines[i])
                if (m != null) {
                    tsIdx = i
                    match = m
                    break
                }
            }
            if (match == null) continue
            val start = parseTimestampToSec(match.groupValues[1])
            val end = parseTimestampToSec(match.groupValues[2]).coerceAtLeast(start + 0.05f)
            val text = lines.drop(tsIdx + 1).joinToString("\n").replace(Regex("""<[^>]+>"""), "").trim()
            if (text.isNotEmpty()) {
                out.add(buildSegmentWithUniformWords(start, end, text))
            }
        }
        return out
    }

    private fun parseLrc(content: String): List<CaptionSegment> {
        val tagRegex = Regex("""\[(\d{1,3}):(\d{2})(?:\.(\d{1,3}))?\]""")
        val entries = ArrayList<Pair<Float, String>>()
        for (line in content.lines()) {
            val matches = tagRegex.findAll(line).toList()
            if (matches.isEmpty()) continue
            val text = line.replace(tagRegex, "").trim()
            if (text.isBlank()) continue
            for (m in matches) {
                val min = m.groupValues[1].toFloatOrNull() ?: 0f
                val sec = m.groupValues[2].toFloatOrNull() ?: 0f
                val fracStr = m.groupValues[3]
                val frac = when (fracStr.length) {
                    0 -> 0f
                    1 -> fracStr.toFloat() / 10f
                    2 -> fracStr.toFloat() / 100f
                    else -> fracStr.take(3).toFloat() / 1000f
                }
                entries.add((min * 60f + sec + frac) to text)
            }
        }
        entries.sortBy { it.first }
        val out = ArrayList<CaptionSegment>(entries.size)
        for (i in entries.indices) {
            val start = entries[i].first
            val nextStart = entries.getOrNull(i + 1)?.first ?: (start + 3.0f)
            val end = nextStart.coerceIn(start + 0.4f, start + 6.5f)
            out.add(buildSegmentWithUniformWords(start, end, entries[i].second))
        }
        return out
    }

    fun buildSegmentWithUniformWords(
        start: Float,
        end: Float,
        text: String,
        confidence: Float = 1.0f
    ): CaptionSegment {
        val cleanEnd = end.coerceAtLeast(start + 0.05f)
        val tokens = text.trim().split(Regex("""\s+""")).filter { it.isNotEmpty() }
        val totalChars = tokens.sumOf { it.length }.coerceAtLeast(1)
        val span = cleanEnd - start
        val words = ArrayList<CaptionWord>(tokens.size)
        var cursor = start
        for (idx in tokens.indices) {
            val tok = tokens[idx]
            val dur = span * (tok.length.toFloat() / totalChars.toFloat())
            val wEnd = if (idx == tokens.lastIndex) cleanEnd else (cursor + dur).coerceAtLeast(cursor + 0.02f)
            words.add(CaptionWord(text = tok, start = cursor, end = wEnd, confidence = confidence))
            cursor = wEnd
        }
        return CaptionSegment(start = start, end = cleanEnd, text = text.trim(), words = words)
    }

    fun enforceSegmentInvariants(raw: List<CaptionSegment>): List<CaptionSegment> {
        if (raw.isEmpty()) return emptyList()
        val sorted = raw.sortedBy { it.start }
        val out = ArrayList<CaptionSegment>(sorted.size)
        for (i in sorted.indices) {
            val seg = sorted[i]
            val minStart = if (i == 0) 0f else out.last().end
            val s = seg.start.coerceAtLeast(minStart)
            val nextStart = sorted.getOrNull(i + 1)?.start
            var e = seg.end.coerceAtLeast(s + 0.05f)
            if (nextStart != null && e > nextStart && nextStart > s + 0.05f) {
                e = nextStart
            }
            val fixedWords = seg.words.mapIndexed { wi, w ->
                val ws = w.start.coerceIn(s, e - 0.01f)
                val we = w.end.coerceIn(ws + 0.01f, e)
                if (wi == seg.words.lastIndex) w.copy(start = ws, end = e) else w.copy(start = ws, end = we)
            }
            out.add(seg.copy(start = s, end = e, words = fixedWords))
        }
        return out
    }

    private fun parseTimestampToSec(ts: String): Float {
        val norm = ts.replace(',', '.')
        val parts = norm.split(':')
        return when (parts.size) {
            3 -> {
                val h = parts[0].toFloatOrNull() ?: 0f
                val m = parts[1].toFloatOrNull() ?: 0f
                val s = parts[2].toFloatOrNull() ?: 0f
                h * 3600f + m * 60f + s
            }
            2 -> {
                val m = parts[0].toFloatOrNull() ?: 0f
                val s = parts[1].toFloatOrNull() ?: 0f
                m * 60f + s
            }
            else -> norm.toFloatOrNull() ?: 0f
        }
    }

    private fun formatSrtTime(sec: Float): String {
        val totalMs = (sec.coerceAtLeast(0f) * 1000f).toLong()
        val h = totalMs / 3_600_000L
        val m = (totalMs % 3_600_000L) / 60_000L
        val s = (totalMs % 60_000L) / 1000L
        val ms = totalMs % 1000L
        return String.format(Locale.US, "%02d:%02d:%02d,%03d", h, m, s, ms)
    }

    private fun formatVttTime(sec: Float): String {
        val totalMs = (sec.coerceAtLeast(0f) * 1000f).toLong()
        val h = totalMs / 3_600_000L
        val m = (totalMs % 3_600_000L) / 60_000L
        val s = (totalMs % 60_000L) / 1000L
        val ms = totalMs % 1000L
        return String.format(Locale.US, "%02d:%02d:%02d.%03d", h, m, s, ms)
    }

    private fun formatLrcTime(sec: Float): String {
        val totalCs = (sec.coerceAtLeast(0f) * 100f).toLong()
        val m = totalCs / 6000L
        val s = (totalCs % 6000L) / 100L
        val cs = totalCs % 100L
        return String.format(Locale.US, "%02d:%02d.%02d", m, s, cs)
    }
}
