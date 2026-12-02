package com.example.captions

import com.example.audio.ProcessedPcmAudio
import com.example.model.CaptionSegmentMode
import com.example.model.CaptionSourceKind
import com.example.model.CaptionTrack

/**
 * Contract for optional Cloud Generative AI automatic captioning (e.g. Gemini multimodal audio).
 * When Firebase setup is declined, [FirebaseDeclinedCaptionAiRepository] is bound so no
 * Firebase SDK calls or hardcoded API keys are introduced.
 */
interface CaptionAiRepository {
    val isCloudAiAvailable: Boolean
    val unavailableNotice: String

    suspend fun generateCloudCaptions(
        pcm: ProcessedPcmAudio?,
        durationMs: Long,
        language: String,
        source: CaptionSourceKind,
        pastedLyrics: String,
        segmentMode: CaptionSegmentMode,
        aspectW: Int,
        aspectH: Int,
        onStageProgress: (stage: String, progress: Float) -> Unit
    ): Result<CaptionTrack>
}

class FirebaseDeclinedCaptionAiRepository : CaptionAiRepository {
    override val isCloudAiAvailable: Boolean = false

    override val unavailableNotice: String =
        "Gemini AI Cloud memerlukan integrasi Firebase AI Logic yang belum diaktifkan. " +
            "Gunakan AI Lokal Vosk (Offline ASR) atau VAD Lokal + Penyelaras Lirik yang berjalan 100% di perangkat."

    override suspend fun generateCloudCaptions(
        pcm: ProcessedPcmAudio?,
        durationMs: Long,
        language: String,
        source: CaptionSourceKind,
        pastedLyrics: String,
        segmentMode: CaptionSegmentMode,
        aspectW: Int,
        aspectH: Int,
        onStageProgress: (stage: String, progress: Float) -> Unit
    ): Result<CaptionTrack> {
        return Result.failure(IllegalStateException(unavailableNotice))
    }
}
