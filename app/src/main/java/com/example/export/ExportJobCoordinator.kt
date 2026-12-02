package com.example.export

import com.example.audio.ProcessedPcmAudio
import com.example.model.ExportConfig
import com.example.model.ProjectDocument
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

enum class ExportRunStatus {
    IDLE, RUNNING, SUCCEEDED, FAILED, CANCELLED
}

data class ExportJobUiState(
    val jobId: String? = null,
    val status: ExportRunStatus = ExportRunStatus.IDLE,
    val stage: String = "Ready",
    val progress: Float = 0f,
    val elapsedMs: Long = 0L,
    val outputFile: File? = null,
    val verification: ExportVerificationReport? = null,
    val errorMessage: String? = null
)

data class PendingExportPayload(
    val jobId: String,
    val project: ProjectDocument,
    val sourcePcm: ProcessedPcmAudio?,
    val sourceAudioPath: String? = null,
    val beatTimestampsMs: List<Long>,
    val exportConfig: ExportConfig,
    val outputFile: File
)

/**
 * Shared singleton coordinator connecting ExportForegroundService with ViewModel/Compose UI.
 */
object ExportJobCoordinator {

    private val _state = MutableStateFlow(ExportJobUiState())
    val state: StateFlow<ExportJobUiState> = _state.asStateFlow()

    val cancelRequested = AtomicBoolean(false)

    @Volatile
    var pendingPayload: PendingExportPayload? = null

    fun updateState(transform: (ExportJobUiState) -> ExportJobUiState) {
        _state.value = transform(_state.value)
    }

    fun requestCancel() {
        cancelRequested.set(true)
    }

    fun reset() {
        cancelRequested.set(false)
        _state.value = ExportJobUiState()
    }
}
