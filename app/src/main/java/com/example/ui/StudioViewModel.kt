package com.example.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.audio.AudioAnalysisFrame
import com.example.audio.AudioDecoder
import com.example.audio.AudioDspProcessor
import com.example.audio.AudioPlaybackEngine
import com.example.audio.BpmDetector
import com.example.audio.FftAnalyzer
import com.example.audio.ProcessedPcmAudio
import com.example.captions.CaptionAiRepository
import com.example.captions.CaptionFormats
import com.example.captions.CaptionPresets
import com.example.captions.FirebaseDeclinedCaptionAiRepository
import com.example.captions.InstalledLocalAiModel
import com.example.captions.LocalAiCaptionEngine
import com.example.captions.LocalVoskModelManager
import com.example.captions.LocalVoskModelSpec
import com.example.captions.LyricsAligner
import com.example.captions.SubtitleFileFormat
import com.example.captions.VocalOnsetCaptionGenerator
import com.example.data.PackageImportResult
import com.example.data.ProjectPackageManager
import com.example.data.ProjectRepository
import com.example.data.ProjectSummary
import com.example.data.PulseCanvasDatabase
import com.example.export.DeviceExportCapabilities
import com.example.export.ExportCapabilityInspector
import com.example.export.ExportForegroundService
import com.example.export.ExportJobCoordinator
import com.example.export.ExportJobUiState
import com.example.export.PendingExportPayload
import com.example.model.AspectRatioPreset
import com.example.model.AssetType
import com.example.model.AudioAnalysisSettings
import com.example.model.AudioExportFormat
import com.example.model.AudioMapping
import com.example.model.AudioProcessingConfig
import com.example.model.AudioSignalSource
import com.example.model.BpmConfig
import com.example.model.Camera25DConfig
import com.example.model.CaptionEngineKind
import com.example.model.CaptionSegment
import com.example.model.CaptionSegmentMode
import com.example.model.CaptionSourceKind
import com.example.model.CaptionStyleConfig
import com.example.model.CaptionStylePreset
import com.example.model.CaptionTrack
import com.example.model.ExportConfig
import com.example.model.ExportTarget
import com.example.model.KeyframeEasing
import com.example.model.KeyframeProperty
import com.example.model.LayerCategory
import com.example.model.LayerType
import com.example.model.MediaAsset
import com.example.model.PerformanceMode
import com.example.model.PresetCatalog
import com.example.model.ProjectDocument
import com.example.model.PropertyKeyframe
import com.example.model.ResolutionPreset
import com.example.model.SafeGuideMode
import com.example.model.SceneLayer
import com.example.model.StudioPreset
import com.example.model.TemplateConfig
import com.example.model.TemplateVariantId
import com.example.model.VideoCodecOption
import com.example.model.VideoContainer
import com.example.model.VideoQualityPreset
import com.example.model.VisualTargetProperty
import com.example.model.VisualTemplateId
import com.example.renderer.CompositionRenderer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.util.UUID

enum class StudioDestination { HUB, WORKSPACE }

enum class StudioToolTab(val label: String) {
    ASSETS("Aset"),
    LAYERS("Layer"),
    INSPECTOR("Inspektor"),
    AUDIO("Audio"),
    EXPORT("Ekspor")
}

data class CaptionGenUiState(
    val running: Boolean = false,
    val stage: String = "",
    val progress: Float = 0f,
    val error: String? = null
)

class StudioViewModel(application: Application) : AndroidViewModel(application) {

    private val db = PulseCanvasDatabase.getInstance(application)
    private val repository = ProjectRepository(application, db.projectDao())
    private val packageManager = ProjectPackageManager(application, repository)
    private val audioDecoder = AudioDecoder()
    private val bpmDetector = BpmDetector()
    private val dspProcessor = AudioDspProcessor()
    private val fftAnalyzer = FftAnalyzer()
    private val mediaImportManager = com.example.media.MediaImportManager(application, audioDecoder, bpmDetector)
    private val capabilityInspector = ExportCapabilityInspector(application)
    private val captionAiRepository: CaptionAiRepository = FirebaseDeclinedCaptionAiRepository()
    val playbackEngine = AudioPlaybackEngine()

    val savedProjects: StateFlow<List<ProjectSummary>> = repository.projectsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _destination = MutableStateFlow(StudioDestination.HUB)
    val destination: StateFlow<StudioDestination> = _destination.asStateFlow()

    private val _project = MutableStateFlow(PresetCatalog.createProjectFromPreset(PresetCatalog.starterPresets.first()))
    val project: StateFlow<ProjectDocument> = _project.asStateFlow()

    private val _selectedLayerId = MutableStateFlow<String?>(null)
    val selectedLayerId: StateFlow<String?> = _selectedLayerId.asStateFlow()

    private val _activeToolTab = MutableStateFlow(StudioToolTab.LAYERS)
    val activeToolTab: StateFlow<StudioToolTab> = _activeToolTab.asStateFlow()

    private val _timelineExpanded = MutableStateFlow(false)
    val timelineExpanded: StateFlow<Boolean> = _timelineExpanded.asStateFlow()

    private val _loopPlayback = MutableStateFlow(true)
    val loopPlayback: StateFlow<Boolean> = _loopPlayback.asStateFlow()

    private val _playbackSpeed = MutableStateFlow(1.0f)
    val playbackSpeed: StateFlow<Float> = _playbackSpeed.asStateFlow()

    private val _showOverlayGuides = MutableStateFlow(true)
    val showOverlayGuides: StateFlow<Boolean> = _showOverlayGuides.asStateFlow()

    private val _isImporting = MutableStateFlow(false)
    val isImporting: StateFlow<Boolean> = _isImporting.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _saveIndicator = MutableStateFlow("Tersimpan")
    val saveIndicator: StateFlow<String> = _saveIndicator.asStateFlow()

    private val _captionGenState = MutableStateFlow(CaptionGenUiState())
    val captionGenState: StateFlow<CaptionGenUiState> = _captionGenState.asStateFlow()

    private val _localAiModels = MutableStateFlow<List<InstalledLocalAiModel>>(emptyList())
    val localAiModels: StateFlow<List<InstalledLocalAiModel>> = _localAiModels.asStateFlow()

    private val _localModelInstallState = MutableStateFlow(CaptionGenUiState())
    val localModelInstallState: StateFlow<CaptionGenUiState> = _localModelInstallState.asStateFlow()

    private val _analysisFrame = MutableStateFlow(AudioAnalysisFrame())
    val analysisFrame: StateFlow<AudioAnalysisFrame> = _analysisFrame.asStateFlow()

    private val _beatMarkersMs = MutableStateFlow<List<Long>>(emptyList())
    val beatMarkersMs: StateFlow<List<Long>> = _beatMarkersMs.asStateFlow()

    private val _capabilities = MutableStateFlow(capabilityInspector.inspectCapabilities(ExportConfig()))
    val capabilities: StateFlow<DeviceExportCapabilities> = _capabilities.asStateFlow()

    val exportJobState: StateFlow<ExportJobUiState> = ExportJobCoordinator.state
    val isPlaying: StateFlow<Boolean> = playbackEngine.isPlaying
    val playbackPositionMs: StateFlow<Long> = playbackEngine.positionMs

    private val mutationLock = Any()
    private val undoStack = ArrayDeque<ProjectDocument>()
    private val redoStack = ArrayDeque<ProjectDocument>()
    private val _canUndo = MutableStateFlow(false)
    val canUndo: StateFlow<Boolean> = _canUndo.asStateFlow()
    private val _canRedo = MutableStateFlow(false)
    val canRedo: StateFlow<Boolean> = _canRedo.asStateFlow()

    @Volatile
    private var rawSourcePcm: ProcessedPcmAudio? = null
    @Volatile
    private var processedPcm: ProcessedPcmAudio? = null
    private var dspJob: Job? = null
    private var captionGenJob: Job? = null
    private var localModelJob: Job? = null
    private var autosaveJob: Job? = null
    private var analysisLoopJob: Job? = null
    private var prevAnalysisFrame: AudioAnalysisFrame? = null
    @Volatile
    private var analysisDirty: Boolean = true
    private val tapTimestamps = mutableListOf<Long>()

    init {
        recomputeBeatGrid()
        startPreviewAnalysisLoop()
        refreshCapabilities()
        refreshLocalAiModels()
    }

    private fun markAnalysisDirty() {
        analysisDirty = true
    }

    private fun startPreviewAnalysisLoop() {
        analysisLoopJob?.cancel()
        analysisLoopJob = viewModelScope.launch(Dispatchers.Default) {
            var lastTickNs = System.nanoTime()
            while (isActive) {
                if (_destination.value != StudioDestination.WORKSPACE) {
                    delay(120L)
                    lastTickNs = System.nanoTime()
                    continue
                }

                val playing = playbackEngine.isPlaying.value
                if (!playing && !analysisDirty) {
                    delay(80L)
                    lastTickNs = System.nanoTime()
                    continue
                }

                val intervalMs = when (_project.value.canvasConfig.performanceMode) {
                    PerformanceMode.PERFORMANCE -> 33L
                    PerformanceMode.BALANCED -> 22L
                    PerformanceMode.QUALITY -> 16L
                }
                if (playing) {
                    delay(intervalMs)
                }

                val nowNs = System.nanoTime()
                val dtMs = ((nowNs - lastTickNs) / 1_000_000f).coerceIn(8f, 100f)
                lastTickNs = nowNs

                val posMs = playbackEngine.positionMs.value
                val doc = _project.value
                val activePcm = processedPcm ?: rawSourcePcm
                val frame = fftAnalyzer.analyzeFrameAtTimeMs(
                    pcm = activePcm,
                    timeMs = posMs,
                    settings = doc.analysisSettings,
                    bpm = doc.bpmConfig.activeBpm,
                    beatTimestampsMs = _beatMarkersMs.value,
                    previousFrame = prevAnalysisFrame,
                    deltaTimeMs = dtMs
                )
                prevAnalysisFrame = frame
                _analysisFrame.value = frame
                if (!playing) {
                    analysisDirty = false
                }
            }
        }
    }

    fun selectToolTab(tab: StudioToolTab) {
        _activeToolTab.value = tab
    }

    fun toggleTimelineExpanded() {
        _timelineExpanded.value = !_timelineExpanded.value
    }

    fun setTimelineExpanded(expanded: Boolean) {
        _timelineExpanded.value = expanded
    }

    fun toggleOverlayGuides() {
        _showOverlayGuides.value = !_showOverlayGuides.value
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    fun reportStatusMessage(message: String) {
        _statusMessage.value = message
    }

    fun navigateToHub() {
        playbackEngine.pause()
        flushSaveNow()
        _destination.value = StudioDestination.HUB
    }

    fun createNewFromPreset(preset: StudioPreset, targetMode: ExportTarget = ExportTarget.VIDEO_WITH_AUDIO) {
        playbackEngine.stop()
        clearAudioBuffers()
        val newProj = PresetCatalog.createProjectFromPreset(preset, preset.name).let { doc ->
            doc.copy(exportConfig = doc.exportConfig.copy(target = targetMode))
        }
        setLoadedProject(newProj)
        _destination.value = StudioDestination.WORKSPACE
        _activeToolTab.value = if (targetMode == ExportTarget.AUDIO_ONLY) StudioToolTab.AUDIO else StudioToolTab.ASSETS
        markAnalysisDirty()
        flushSaveNow()
    }

    fun openSavedProject(projectId: String) {
        viewModelScope.launch {
            val loaded = repository.loadProject(projectId)
            if (loaded == null) {
                _statusMessage.value = "Could not load project."
                return@launch
            }
            playbackEngine.stop()
            clearAudioBuffers()
            setLoadedProject(loaded)
            _destination.value = StudioDestination.WORKSPACE

            // Decode primary audio or video-audio asset if present on disk
            val audioAsset = loaded.assets.firstOrNull { it.id == loaded.primaryAudioAssetId }
                ?: loaded.assets.firstOrNull { it.type == AssetType.AUDIO }
                ?: loaded.assets.firstOrNull { it.type == AssetType.VIDEO && it.audioCodec != null }

            if (audioAsset != null && File(audioAsset.localPath).exists()) {
                audioDecoder.decodeToPcm(audioAsset.localPath).onSuccess { bundle ->
                    rawSourcePcm = bundle.pcm
                    applyAudioProcessingAndLoadPlayer()
                }
            }
        }
    }

    fun renameSavedProject(projectId: String, newName: String) {
        viewModelScope.launch {
            repository.renameProject(projectId, newName)
            if (_project.value.id == projectId) {
                _project.value = _project.value.copy(name = newName.trim())
            }
        }
    }

    fun duplicateSavedProject(projectId: String) {
        viewModelScope.launch {
            val dup = repository.duplicateProject(projectId)
            _statusMessage.value = if (dup != null) "Duplicated as ${dup.name}" else "Failed to duplicate project."
        }
    }

    fun deleteSavedProject(projectId: String) {
        viewModelScope.launch {
            repository.deleteProject(projectId)
            _statusMessage.value = "Project deleted."
        }
    }

    fun exportProjectPackage(uri: Uri) {
        viewModelScope.launch {
            _statusMessage.value = "Packaging .pulsecanvas archive..."
            packageManager.exportPackageToUri(_project.value, uri)
                .onSuccess { manifest ->
                    val missing = manifest.missingAssetIds.size
                    _statusMessage.value = if (missing > 0) {
                        "Exported package (${manifest.includedAssetIds.size} assets, $missing missing)."
                    } else {
                        "Exported .pulsecanvas package with ${manifest.includedAssetIds.size} assets."
                    }
                }
                .onFailure {
                    _statusMessage.value = "Package export failed: ${it.message}"
                }
        }
    }

    fun importProjectPackage(uri: Uri) {
        viewModelScope.launch {
            _isImporting.value = true
            packageManager.importPackageFromUri(uri)
                .onSuccess { res: PackageImportResult ->
                    _statusMessage.value = if (res.missingAssetCount > 0) {
                        "Imported ${res.project.name} (${res.missingAssetCount} missing asset files)."
                    } else {
                        "Imported ${res.project.name}."
                    }
                    openSavedProject(res.project.id)
                }
                .onFailure {
                    _statusMessage.value = "Package import error: ${it.message}"
                }
            _isImporting.value = false
        }
    }

    private fun setLoadedProject(doc: ProjectDocument) {
        synchronized(mutationLock) {
            undoStack.clear()
            redoStack.clear()
            _canUndo.value = false
            _canRedo.value = false
            _project.value = doc
        }
        _selectedLayerId.value = doc.layers.firstOrNull { it.category != LayerCategory.BACKGROUND }?.id
            ?: doc.layers.firstOrNull()?.id
        playbackEngine.setTimelineDurationFallback(doc.durationMs)
        recomputeBeatGrid()
        refreshCapabilities()
        markAnalysisDirty()
    }

    private fun clearAudioBuffers() {
        dspJob?.cancel()
        rawSourcePcm = null
        processedPcm = null
        prevAnalysisFrame = null
        playbackEngine.clearAudio()
    }

    fun importMediaUris(uris: List<Uri>, expectedCategory: AssetType? = null) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _isImporting.value = true
            val assetsDir = repository.getProjectAssetsDir(_project.value.id)
            var importedCount = 0

            for (uri in uris) {
                val res = mediaImportManager.importUri(uri, assetsDir, expectedCategory)
                res.onSuccess { outcome ->
                    importedCount++
                    val asset = outcome.asset
                    mutateProject(recordUndo = true) { doc ->
                        val updatedAssets = doc.assets + asset
                        var updatedLayers = doc.layers
                        var primaryAudioId = doc.primaryAudioAssetId
                        var primaryVideoId = doc.primaryVideoAssetId
                        var durationMs = doc.durationMs
                        var bpmConfig = doc.bpmConfig

                        if (asset.type == AssetType.AUDIO) {
                            primaryAudioId = asset.id
                            durationMs = (asset.durationMs ?: durationMs).coerceAtLeast(3000L)
                            outcome.bpmEstimation?.let { est ->
                                bpmConfig = bpmConfig.copy(
                                    detectedBpm = est.estimatedBpm,
                                    confidence = est.confidence,
                                    halfTimeCandidate = est.halfTimeCandidate,
                                    doubleTimeCandidate = est.doubleTimeCandidate,
                                    manualBpm = if (bpmConfig.useManualOverride) bpmConfig.manualBpm else est.estimatedBpm
                                )
                            }
                            updatedLayers = updatedLayers.map { l ->
                                if (l.type == LayerType.TYPOGRAPHY && l.name == "Track Title") {
                                    l.copy(
                                        endMs = maxOf(l.endMs, durationMs),
                                        style = l.style.copy(textContent = asset.displayName.substringBeforeLast('.'))
                                    )
                                } else l.copy(endMs = maxOf(l.endMs, durationMs))
                            }
                        } else if (asset.type == AssetType.VIDEO) {
                            primaryVideoId = asset.id
                            val vidDur = asset.durationMs ?: durationMs
                            if (primaryAudioId == null) {
                                durationMs = vidDur.coerceAtLeast(3000L)
                                outcome.bpmEstimation?.let { est ->
                                    bpmConfig = bpmConfig.copy(
                                        detectedBpm = est.estimatedBpm,
                                        confidence = est.confidence,
                                        halfTimeCandidate = est.halfTimeCandidate,
                                        doubleTimeCandidate = est.doubleTimeCandidate
                                    )
                                }
                            }
                            val existingVidLayer = updatedLayers.firstOrNull { it.type == LayerType.VIDEO }
                            updatedLayers = if (existingVidLayer != null) {
                                updatedLayers.map {
                                    if (it.id == existingVidLayer.id) it.copy(
                                        name = asset.displayName,
                                        style = it.style.copy(assetId = asset.id),
                                        endMs = maxOf(it.endMs, durationMs)
                                    ) else it
                                }
                            } else {
                                val newVidLayer = SceneLayer(
                                    name = "Video: ${asset.displayName.take(24)}",
                                    category = LayerCategory.BACKGROUND,
                                    type = LayerType.VIDEO,
                                    opacity = 0.85f,
                                    zDepth = -0.55f,
                                    endMs = durationMs,
                                    style = com.example.model.LayerStyleConfig(assetId = asset.id)
                                )
                                listOfNotNull(updatedLayers.firstOrNull()) +
                                    newVidLayer +
                                    updatedLayers.drop(1)
                            }
                        } else if (asset.type == AssetType.IMAGE) {
                            val newImgLayer = SceneLayer(
                                name = "Image: ${asset.displayName.take(24)}",
                                category = LayerCategory.BACKGROUND,
                                type = LayerType.IMAGE,
                                opacity = 0.78f,
                                zDepth = -0.7f,
                                endMs = durationMs,
                                style = com.example.model.LayerStyleConfig(assetId = asset.id)
                            )
                            updatedLayers = listOfNotNull(updatedLayers.firstOrNull()) +
                                newImgLayer +
                                updatedLayers.drop(1)
                        }

                        doc.copy(
                            assets = updatedAssets,
                            layers = updatedLayers,
                            primaryAudioAssetId = primaryAudioId,
                            primaryVideoAssetId = primaryVideoId,
                            durationMs = durationMs,
                            bpmConfig = bpmConfig
                        )
                    }

                    if (outcome.decodedAudio != null && (asset.type == AssetType.AUDIO || rawSourcePcm == null)) {
                        rawSourcePcm = outcome.decodedAudio.pcm
                        applyAudioProcessingAndLoadPlayer()
                    }
                    recomputeBeatGrid()
                }.onFailure { err ->
                    _statusMessage.value = "Import failed: ${err.message}"
                }
            }

            if (importedCount > 0) {
                _statusMessage.value = "Imported $importedCount media asset(s)."
            }
            _isImporting.value = false
        }
    }

    fun setPrimaryAudioAsset(assetId: String) {
        val asset = _project.value.assets.firstOrNull { it.id == assetId } ?: return
        viewModelScope.launch {
            audioDecoder.decodeToPcm(asset.localPath).onSuccess { bundle ->
                val est = bpmDetector.estimateBpm(bundle.pcm.toMonoPrefix(90), bundle.pcm.sampleRate)
                rawSourcePcm = bundle.pcm
                mutateProject(recordUndo = true) { doc ->
                    doc.copy(
                        primaryAudioAssetId = asset.id,
                        durationMs = (asset.durationMs ?: bundle.pcm.durationMs).coerceAtLeast(3000L),
                        bpmConfig = doc.bpmConfig.copy(
                            detectedBpm = est.estimatedBpm,
                            confidence = est.confidence,
                            halfTimeCandidate = est.halfTimeCandidate,
                            doubleTimeCandidate = est.doubleTimeCandidate
                        )
                    )
                }
                applyAudioProcessingAndLoadPlayer()
                recomputeBeatGrid()
                _statusMessage.value = "Active audio track set to ${asset.displayName}"
            }.onFailure {
                _statusMessage.value = "No decodable audio stream in ${asset.displayName}"
            }
        }
    }

    fun renameAsset(assetId: String, newName: String) {
        val clean = newName.trim().take(80)
        if (clean.isEmpty()) return
        mutateProject(recordUndo = true) { doc ->
            doc.copy(assets = doc.assets.map { if (it.id == assetId) it.copy(displayName = clean) else it })
        }
    }

    fun removeAsset(assetId: String) {
        val asset = _project.value.assets.firstOrNull { it.id == assetId } ?: return
        mutateProject(recordUndo = true) { doc ->
            val updatedLayers = doc.layers.map { l ->
                if (l.style.assetId == assetId) l.copy(style = l.style.copy(assetId = null)) else l
            }
            val newPrimaryAudio = if (doc.primaryAudioAssetId == assetId) null else doc.primaryAudioAssetId
            val newPrimaryVideo = if (doc.primaryVideoAssetId == assetId) null else doc.primaryVideoAssetId
            doc.copy(
                assets = doc.assets.filterNot { it.id == assetId },
                layers = updatedLayers,
                primaryAudioAssetId = newPrimaryAudio,
                primaryVideoAssetId = newPrimaryVideo
            )
        }
        if (_project.value.primaryAudioAssetId == null) {
            clearAudioBuffers()
        }
        runCatching { File(asset.localPath).delete() }
    }

    fun assignAssetToLayer(layerId: String, assetId: String) {
        updateLayer(layerId) { it.copy(style = it.style.copy(assetId = assetId)) }
    }

    // Playback Controls
    fun togglePlayPause() {
        if (playbackEngine.isPlaying.value) playbackEngine.pause() else playbackEngine.play()
    }

    fun stopPlayback() {
        playbackEngine.stop()
        markAnalysisDirty()
    }

    fun seekToMs(ms: Long) {
        playbackEngine.seekToMs(ms)
        markAnalysisDirty()
    }

    fun toggleLoop() {
        val next = !_loopPlayback.value
        _loopPlayback.value = next
        playbackEngine.setLoop(next)
    }

    fun setPlaybackSpeed(speed: Float) {
        _playbackSpeed.value = speed
        playbackEngine.setSpeed(speed)
    }

    // BPM & Analysis
    fun setManualBpm(bpm: Float, enableOverride: Boolean = true) {
        val clamped = bpm.coerceIn(20f, 400f)
        mutateProject(recordUndo = true) { doc ->
            doc.copy(
                bpmConfig = doc.bpmConfig.copy(
                    manualBpm = clamped,
                    useManualOverride = enableOverride
                )
            )
        }
        recomputeBeatGrid()
    }

    fun toggleBpmOverride(useManual: Boolean) {
        mutateProject(recordUndo = false) { doc ->
            doc.copy(bpmConfig = doc.bpmConfig.copy(useManualOverride = useManual))
        }
        recomputeBeatGrid()
    }

    fun applyHalfTime() {
        val cur = _project.value.bpmConfig.activeBpm
        setManualBpm((cur / 2f).coerceAtLeast(20f), enableOverride = true)
    }

    fun applyDoubleTime() {
        val cur = _project.value.bpmConfig.activeBpm
        setManualBpm((cur * 2f).coerceAtMost(400f), enableOverride = true)
    }

    fun tapTempo() {
        val now = System.currentTimeMillis()
        if (tapTimestamps.isNotEmpty() && now - tapTimestamps.last() > 2500L) {
            tapTimestamps.clear()
        }
        tapTimestamps.add(now)
        bpmDetector.computeBpmFromTaps(tapTimestamps)?.let { tapped ->
            setManualBpm(tapped, enableOverride = true)
        }
    }

    fun updateBpmConfig(transform: (BpmConfig) -> BpmConfig) {
        mutateProject(recordUndo = false) { doc ->
            doc.copy(bpmConfig = transform(doc.bpmConfig))
        }
        recomputeBeatGrid()
    }

    fun updateAnalysisSettings(transform: (AudioAnalysisSettings) -> AudioAnalysisSettings) {
        mutateProject(recordUndo = false) { doc ->
            doc.copy(analysisSettings = transform(doc.analysisSettings))
        }
    }

    fun updateAudioProcessing(transform: (AudioProcessingConfig) -> AudioProcessingConfig) {
        mutateProject(recordUndo = true) { doc ->
            doc.copy(audioProcessing = transform(doc.audioProcessing))
        }
        applyAudioProcessingAndLoadPlayer(debounceMs = 120L)
    }

    private fun resolvePrimaryAudioPath(doc: ProjectDocument): String? {
        val asset = doc.assets.firstOrNull { it.id == doc.primaryAudioAssetId }
            ?: doc.assets.firstOrNull { it.type == AssetType.AUDIO }
            ?: doc.assets.firstOrNull { it.type == AssetType.VIDEO && it.audioCodec != null }
        return asset?.localPath?.takeIf { File(it).exists() }
    }

    private fun applyAudioProcessingAndLoadPlayer(debounceMs: Long = 0L) {
        dspJob?.cancel()
        dspJob = viewModelScope.launch(Dispatchers.Default) {
            if (debounceMs > 0L) delay(debounceMs)
            val doc = _project.value
            val src = rawSourcePcm ?: resolvePrimaryAudioPath(doc)?.let { path ->
                audioDecoder.decodeToPcm(path).getOrNull()?.pcm?.also { rawSourcePcm = it }
            } ?: return@launch

            val proc = dspProcessor.applyProcessing(src, doc.audioProcessing)
            processedPcm = proc
            // On large tracks (> ~34s stereo), avoid keeping two FloatArray pairs in RAM simultaneously
            if (src.frameCount > 1_500_000 && proc !== src && resolvePrimaryAudioPath(doc) != null) {
                rawSourcePcm = null
            }
            markAnalysisDirty()
            withContext(Dispatchers.Main) {
                val wasPlaying = playbackEngine.isPlaying.value
                val pos = playbackEngine.positionMs.value
                playbackEngine.loadAudio(proc)
                playbackEngine.seekToMs(pos.coerceAtMost(proc.durationMs))
                if (wasPlaying) playbackEngine.play()
                markAnalysisDirty()
            }
        }
    }

    private fun recomputeBeatGrid() {
        val doc = _project.value
        _beatMarkersMs.value = bpmDetector.buildBeatGrid(
            durationMs = doc.durationMs,
            bpm = doc.bpmConfig.activeBpm,
            offsetMs = doc.bpmConfig.gridOffsetMs
        )
    }

    // Scene Layers & Mappings
    fun selectLayer(layerId: String?) {
        _selectedLayerId.value = layerId
    }

    fun addLayer(type: LayerType) {
        val newLayer = SceneLayer(
            name = type.label,
            category = type.defaultCategory,
            type = type,
            zDepth = when (type.defaultCategory) {
                LayerCategory.BACKGROUND -> -0.5f
                LayerCategory.MIDDLE -> 0.1f
                LayerCategory.FOREGROUND -> 0.6f
            },
            endMs = _project.value.durationMs
        )
        mutateProject(recordUndo = true) { doc ->
            doc.copy(layers = doc.layers + newLayer)
        }
        _selectedLayerId.value = newLayer.id
    }

    fun duplicateLayer(layerId: String) {
        val src = _project.value.layers.firstOrNull { it.id == layerId } ?: return
        val copy = src.copy(
            id = UUID.randomUUID().toString(),
            name = "${src.name} Copy",
            keyframes = src.keyframes.map { it.copy(id = UUID.randomUUID().toString()) }
        )
        mutateProject(recordUndo = true) { doc ->
            doc.copy(layers = doc.layers + copy)
        }
        _selectedLayerId.value = copy.id
    }

    fun removeLayer(layerId: String) {
        mutateProject(recordUndo = true) { doc ->
            doc.copy(
                layers = doc.layers.filterNot { it.id == layerId },
                mappings = doc.mappings.filterNot { it.targetLayerId == layerId }
            )
        }
        if (_selectedLayerId.value == layerId) {
            _selectedLayerId.value = _project.value.layers.firstOrNull()?.id
        }
    }

    fun moveLayerOrder(layerId: String, delta: Int) {
        mutateProject(recordUndo = true) { doc ->
            val list = doc.layers.toMutableList()
            val idx = list.indexOfFirst { it.id == layerId }
            if (idx < 0) return@mutateProject doc
            val targetIdx = (idx + delta).coerceIn(0, list.lastIndex)
            if (idx == targetIdx) return@mutateProject doc
            val item = list.removeAt(idx)
            list.add(targetIdx, item)
            doc.copy(layers = list)
        }
    }

    fun updateLayer(layerId: String, recordUndo: Boolean = true, transform: (SceneLayer) -> SceneLayer) {
        mutateProject(recordUndo = recordUndo) { doc ->
            doc.copy(layers = doc.layers.map { if (it.id == layerId) transform(it) else it })
        }
    }

    fun addKeyframeAtCurrentTime(layerId: String, property: KeyframeProperty, easing: KeyframeEasing = KeyframeEasing.EASE_IN_OUT) {
        val layer = _project.value.layers.firstOrNull { it.id == layerId } ?: return
        val rawTime = playbackEngine.positionMs.value
        val snappedTime = if (_project.value.bpmConfig.snapToBeat) {
            bpmDetector.snapTimeToBeat(
                rawTime,
                _project.value.bpmConfig.activeBpm,
                _project.value.bpmConfig.gridOffsetMs,
                _project.value.bpmConfig.beatSubdivision
            )
        } else rawTime

        val value = when (property) {
            KeyframeProperty.OPACITY -> layer.opacity
            KeyframeProperty.SCALE -> layer.transform.scaleX
            KeyframeProperty.POSITION_X -> layer.transform.x
            KeyframeProperty.POSITION_Y -> layer.transform.y
            KeyframeProperty.ROTATION -> layer.transform.rotationDeg
            KeyframeProperty.Z_DEPTH -> layer.zDepth
        }
        val kf = PropertyKeyframe(timeMs = snappedTime, property = property, value = value, easing = easing)
        updateLayer(layerId) { l ->
            val filtered = l.keyframes.filterNot { it.property == property && kotlin.math.abs(it.timeMs - snappedTime) < 40L }
            l.copy(keyframes = (filtered + kf).sortedBy { it.timeMs })
        }
    }

    fun removeKeyframe(layerId: String, keyframeId: String) {
        updateLayer(layerId) { l -> l.copy(keyframes = l.keyframes.filterNot { it.id == keyframeId }) }
    }

    fun addAudioMapping(layerId: String) {
        val newMapping = AudioMapping(
            name = "Reactive Mapping",
            source = AudioSignalSource.BASS,
            targetLayerId = layerId,
            targetProperty = VisualTargetProperty.SCALE
        )
        mutateProject(recordUndo = true) { doc ->
            doc.copy(mappings = doc.mappings + newMapping)
        }
    }

    fun addCustomAudioMapping(
        layerId: String,
        name: String,
        source: AudioSignalSource,
        targetProperty: VisualTargetProperty,
        minValue: Float,
        maxValue: Float
    ) {
        val existing = _project.value.mappings.firstOrNull {
            it.targetLayerId == layerId && it.source == source && it.targetProperty == targetProperty
        }
        if (existing != null) {
            updateAudioMapping(existing.id) { it.copy(enabled = !it.enabled) }
            return
        }
        val newMapping = AudioMapping(
            name = name,
            source = source,
            targetLayerId = layerId,
            targetProperty = targetProperty,
            minValue = minValue,
            maxValue = maxValue,
            attackMs = 15f,
            releaseMs = 175f
        )
        mutateProject(recordUndo = true) { doc ->
            doc.copy(mappings = doc.mappings + newMapping)
        }
    }

    fun updateAudioMapping(mappingId: String, transform: (AudioMapping) -> AudioMapping) {
        mutateProject(recordUndo = true) { doc ->
            doc.copy(mappings = doc.mappings.map { if (it.id == mappingId) transform(it) else it })
        }
    }

    fun removeAudioMapping(mappingId: String) {
        mutateProject(recordUndo = true) { doc ->
            doc.copy(mappings = doc.mappings.filterNot { it.id == mappingId })
        }
    }

    // Canvas & Camera
    fun updateProjectName(name: String) {
        mutateProject(recordUndo = false) { doc -> doc.copy(name = name) }
    }

    fun updateCanvasConfig(
        aspectRatio: AspectRatioPreset = _project.value.canvasConfig.aspectRatio,
        resolutionPreset: ResolutionPreset = _project.value.canvasConfig.resolutionPreset,
        safeGuideMode: SafeGuideMode = _project.value.canvasConfig.safeGuideMode,
        performanceMode: PerformanceMode = _project.value.canvasConfig.performanceMode,
        reducedMotion: Boolean = _project.value.canvasConfig.reducedMotion
    ) {
        mutateProject(recordUndo = true) { doc ->
            doc.copy(
                canvasConfig = doc.canvasConfig.copy(
                    aspectRatio = aspectRatio,
                    resolutionPreset = resolutionPreset,
                    safeGuideMode = safeGuideMode,
                    performanceMode = performanceMode,
                    reducedMotion = reducedMotion
                ),
                exportConfig = doc.exportConfig.copy(
                    aspectRatio = aspectRatio,
                    resolutionPreset = resolutionPreset
                )
            )
        }
        refreshCapabilities()
    }

    fun updateCamera25D(transform: (Camera25DConfig) -> Camera25DConfig) {
        mutateProject(recordUndo = false) { doc ->
            doc.copy(canvasConfig = doc.canvasConfig.copy(camera = transform(doc.canvasConfig.camera)))
        }
    }

    // --- Template Visual System ---
    fun applyTemplateSelection(templateId: VisualTemplateId, variantId: TemplateVariantId) {
        mutateProject(recordUndo = true) { doc ->
            doc.copy(
                templateConfig = doc.templateConfig.copy(
                    templateId = templateId,
                    variantId = variantId
                )
            )
        }
        if (templateId != VisualTemplateId.NONE) {
            _selectedLayerId.value = CompositionRenderer.TEMPLATE_HIT_ID
        } else if (_selectedLayerId.value == CompositionRenderer.TEMPLATE_HIT_ID) {
            _selectedLayerId.value = _project.value.layers.firstOrNull { it.category != LayerCategory.BACKGROUND }?.id
        }
        markAnalysisDirty()
    }

    fun updateTemplateConfig(recordUndo: Boolean = true, transform: (TemplateConfig) -> TemplateConfig) {
        mutateProject(recordUndo = recordUndo) { doc ->
            val updated = transform(doc.templateConfig)
            doc.copy(
                templateConfig = updated.copy(
                    bgDimPercent = updated.bgDimPercent.coerceIn(0f, 0.80f),
                    stringArtKSpeed = updated.stringArtKSpeed.coerceIn(0.05f, 0.45f),
                    scale = updated.scale.coerceIn(0.5f, 2.0f)
                )
            )
        }
        markAnalysisDirty()
    }

    fun transformActiveTemplate(dxNorm: Float, dyNorm: Float, zoom: Float) {
        updateTemplateConfig(recordUndo = false) { cfg ->
            cfg.copy(
                posX = (cfg.posX + dxNorm).coerceIn(0.15f, 0.85f),
                posY = (cfg.posY + dyNorm).coerceIn(0.15f, 0.85f),
                scale = (cfg.scale * zoom).coerceIn(0.5f, 2.0f)
            )
        }
    }

    fun toggleDevHud() {
        updateTemplateConfig(recordUndo = false) { it.copy(showDevHud = !it.showDevHud) }
    }

    fun refreshLocalAiModels() {
        viewModelScope.launch(Dispatchers.IO) {
            _localAiModels.value = LocalVoskModelManager.listModelStatuses(getApplication())
        }
    }

    fun downloadLocalAiModel(spec: LocalVoskModelSpec) {
        val previousJob = localModelJob
        localModelJob = viewModelScope.launch {
            previousJob?.cancelAndJoin()
            _localModelInstallState.value = CaptionGenUiState(running = true, stage = "Memulai unduhan ${spec.id}...", progress = 0.02f)
            val res = LocalVoskModelManager.downloadAndInstallModel(getApplication(), spec) { stage, prog ->
                _localModelInstallState.value = CaptionGenUiState(running = true, stage = stage, progress = prog)
            }
            refreshLocalAiModels()
            res.onSuccess {
                _localModelInstallState.value = CaptionGenUiState(running = false, stage = "Terpasang: ${spec.id}", progress = 1f)
                _statusMessage.value = "Model AI Lokal '${spec.displayName}' siap dipakai offline."
            }.onFailure { err ->
                _localModelInstallState.value = CaptionGenUiState(running = false, stage = "Gagal mengunduh", progress = 0f, error = err.message)
                _statusMessage.value = "Gagal mengunduh model lokal: ${err.message}"
            }
        }
    }

    fun importLocalAiModelZip(uri: Uri) {
        val previousJob = localModelJob
        localModelJob = viewModelScope.launch {
            previousJob?.cancelAndJoin()
            _localModelInstallState.value = CaptionGenUiState(running = true, stage = "Mengimpor arsip ZIP model...", progress = 0.1f)
            val res = LocalVoskModelManager.importModelZipFromUri(getApplication(), uri) { stage, prog ->
                _localModelInstallState.value = CaptionGenUiState(running = true, stage = stage, progress = prog)
            }
            refreshLocalAiModels()
            res.onSuccess { installed ->
                _localModelInstallState.value = CaptionGenUiState(running = false, stage = "Terpasang: ${installed.spec.id}", progress = 1f)
                _statusMessage.value = "Model lokal kustom '${installed.spec.id}' siap dipakai offline."
            }.onFailure { err ->
                _localModelInstallState.value = CaptionGenUiState(running = false, stage = "Gagal mengimpor", progress = 0f, error = err.message)
                _statusMessage.value = err.message ?: "Gagal mengimpor model ZIP."
            }
        }
    }

    fun cancelLocalModelInstall() {
        localModelJob?.cancel()
        _localModelInstallState.value = CaptionGenUiState(running = false, stage = "Dibatalkan", progress = 0f)
    }

    fun deleteLocalAiModel(modelId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            LocalVoskModelManager.deleteModel(getApplication(), modelId)
            _localAiModels.value = LocalVoskModelManager.listModelStatuses(getApplication())
            _statusMessage.value = "Model lokal '$modelId' dihapus."
        }
    }

    // --- Auto Captions Workflow & Editor ---
    fun generateAutoCaptions(
        language: String,
        source: CaptionSourceKind,
        engine: CaptionEngineKind,
        pastedLyrics: String,
        segmentMode: CaptionSegmentMode
    ) {
        captionGenJob?.cancel()
        captionGenJob = viewModelScope.launch {
            _captionGenState.value = CaptionGenUiState(running = true, stage = "Menyiapkan audio...", progress = 0.05f)
            try {
                val doc = _project.value
                val (arW, arH) = doc.canvasConfig.resolvedDimensions()
                val activePcm = processedPcm ?: rawSourcePcm ?: resolvePrimaryAudioPath(doc)?.let { path ->
                    audioDecoder.decodeToPcm(path).getOrNull()?.pcm?.also { rawSourcePcm = it }
                }

                val track: CaptionTrack = when (engine) {
                    CaptionEngineKind.LOCAL_VOSK_AI -> {
                        LocalAiCaptionEngine.transcribePcmWithVosk(
                            context = getApplication(),
                            pcm = activePcm,
                            durationMs = doc.durationMs,
                            language = language,
                            source = source,
                            pastedLyrics = pastedLyrics,
                            segmentMode = segmentMode,
                            aspectW = arW,
                            aspectH = arH,
                            onStageProgress = { stage, prog ->
                                _captionGenState.value = CaptionGenUiState(running = true, stage = stage, progress = prog)
                            }
                        ).getOrThrow()
                    }
                    CaptionEngineKind.ANDROID_SPEECH_RECOGNIZER -> {
                        val srRes = LocalAiCaptionEngine.transcribePcmWithAndroidOnDeviceSpeech(
                            context = getApplication(),
                            pcm = activePcm,
                            durationMs = doc.durationMs,
                            language = language,
                            source = source,
                            pastedLyrics = pastedLyrics,
                            segmentMode = segmentMode,
                            aspectW = arW,
                            aspectH = arH,
                            onStageProgress = { stage, prog ->
                                _captionGenState.value = CaptionGenUiState(running = true, stage = stage, progress = prog)
                            }
                        )
                        if (srRes.isSuccess) {
                            srRes.getOrThrow()
                        } else if (pastedLyrics.isNotBlank()) {
                            VocalOnsetCaptionGenerator.generateFromAudioAndOptionalLyrics(
                                pcm = activePcm,
                                durationMs = doc.durationMs,
                                language = language,
                                source = source,
                                engine = engine,
                                pastedLyrics = pastedLyrics,
                                segmentMode = segmentMode,
                                aspectW = arW,
                                aspectH = arH,
                                onStageProgress = { stage, prog ->
                                    _captionGenState.value = CaptionGenUiState(running = true, stage = stage, progress = prog)
                                }
                            )
                        } else {
                            throw (srRes.exceptionOrNull() ?: IllegalStateException("Android SpeechRecognizer gagal."))
                        }
                    }
                    CaptionEngineKind.CLOUD_GEMINI_AI -> {
                        captionAiRepository.generateCloudCaptions(
                            pcm = activePcm,
                            durationMs = doc.durationMs,
                            language = language,
                            source = source,
                            pastedLyrics = pastedLyrics,
                            segmentMode = segmentMode,
                            aspectW = arW,
                            aspectH = arH,
                            onStageProgress = { stage, prog ->
                                _captionGenState.value = CaptionGenUiState(running = true, stage = stage, progress = prog)
                            }
                        ).getOrThrow()
                    }
                    CaptionEngineKind.MANUAL_TAP_SYNC -> {
                        if (pastedLyrics.isBlank()) {
                            CaptionTrack(
                                language = language,
                                source = source,
                                engine = engine,
                                segments = emptyList()
                            )
                        } else {
                            VocalOnsetCaptionGenerator.generateFromAudioAndOptionalLyrics(
                                pcm = activePcm,
                                durationMs = doc.durationMs,
                                language = language,
                                source = source,
                                engine = engine,
                                pastedLyrics = pastedLyrics,
                                segmentMode = segmentMode,
                                aspectW = arW,
                                aspectH = arH,
                                onStageProgress = { stage, prog ->
                                    _captionGenState.value = CaptionGenUiState(running = true, stage = stage, progress = prog)
                                }
                            )
                        }
                    }
                    CaptionEngineKind.ON_DEVICE_VAD_LYRICS, CaptionEngineKind.WHISPER_ONNX -> {
                        VocalOnsetCaptionGenerator.generateFromAudioAndOptionalLyrics(
                            pcm = activePcm,
                            durationMs = doc.durationMs,
                            language = language,
                            source = source,
                            engine = engine,
                            pastedLyrics = pastedLyrics,
                            segmentMode = segmentMode,
                            aspectW = arW,
                            aspectH = arH,
                            onStageProgress = { stage, prog ->
                                _captionGenState.value = CaptionGenUiState(running = true, stage = stage, progress = prog)
                            }
                        )
                    }
                }

                mutateProject(recordUndo = true) { cur ->
                    cur.copy(
                        captionTracks = cur.captionTracks + track,
                        activeCaptionTrackId = track.id,
                        captionStyle = cur.captionStyle.copy(segmentMode = segmentMode)
                    )
                }
                _captionGenState.value = CaptionGenUiState(running = false, stage = "Selesai (${track.segments.size} segmen)", progress = 1f)
                _statusMessage.value = "Caption siap: ${track.segments.size} segmen sinkron dengan audio."
            } catch (_: CancellationException) {
                _captionGenState.value = CaptionGenUiState(running = false, stage = "Dibatalkan", progress = 0f)
                _statusMessage.value = "Pembuatan caption dibatalkan."
            } catch (t: Throwable) {
                _captionGenState.value = CaptionGenUiState(running = false, stage = "Gagal", progress = 0f, error = t.message)
                _statusMessage.value = "Gagal membuat caption: ${t.message}"
            }
        }
    }

    fun cancelCaptionGeneration() {
        captionGenJob?.cancel()
        _captionGenState.value = CaptionGenUiState(running = false, stage = "Dibatalkan", progress = 0f)
    }

    fun selectCaptionTrack(trackId: String?) {
        mutateProject(recordUndo = true) { it.copy(activeCaptionTrackId = trackId) }
    }

    fun deleteCaptionTrack(trackId: String) {
        mutateProject(recordUndo = true) { doc ->
            val remaining = doc.captionTracks.filterNot { it.id == trackId }
            val nextActive = if (doc.activeCaptionTrackId == trackId) remaining.lastOrNull()?.id else doc.activeCaptionTrackId
            doc.copy(captionTracks = remaining, activeCaptionTrackId = nextActive)
        }
    }

    fun applyCaptionStylePreset(preset: CaptionStylePreset) {
        val next = CaptionPresets.styleForPreset(preset)
        mutateProject(recordUndo = true) { it.copy(captionStyle = next) }
    }

    fun updateCaptionStyle(recordUndo: Boolean = true, transform: (CaptionStyleConfig) -> CaptionStyleConfig) {
        mutateProject(recordUndo = recordUndo) { doc ->
            val updated = transform(doc.captionStyle)
            doc.copy(
                captionStyle = updated.copy(
                    sizeU = updated.sizeU.coerceIn(0.04f, 0.14f),
                    outlineWidthU = updated.outlineWidthU.coerceAtLeast(0.004f)
                )
            )
        }
    }

    fun setCaptionOffsetMs(offsetMs: Int) {
        mutateActiveCaptionTrack(recordUndo = false) { tr ->
            tr.copy(offsetMs = offsetMs.coerceIn(-500, 500))
        }
    }

    fun updateCaptionSegmentText(segmentId: String, newText: String) {
        mutateActiveCaptionTrack(recordUndo = true) { tr ->
            val nextSegs = tr.segments.map { seg ->
                if (seg.id == segmentId) {
                    CaptionFormats.buildSegmentWithUniformWords(seg.start, seg.end, newText).copy(
                        id = seg.id,
                        styleOverride = seg.styleOverride
                    )
                } else seg
            }
            tr.copy(segments = CaptionFormats.enforceSegmentInvariants(nextSegs))
        }
    }

    fun nudgeCaptionSegment(segmentId: String, deltaStartSec: Float, deltaEndSec: Float) {
        mutateActiveCaptionTrack(recordUndo = true) { tr ->
            val nextSegs = tr.segments.map { seg ->
                if (seg.id == segmentId) {
                    val ns = (seg.start + deltaStartSec).coerceAtLeast(0f)
                    val ne = (seg.end + deltaEndSec).coerceAtLeast(ns + 0.08f)
                    CaptionFormats.buildSegmentWithUniformWords(ns, ne, seg.text).copy(
                        id = seg.id,
                        styleOverride = seg.styleOverride
                    )
                } else seg
            }
            tr.copy(segments = CaptionFormats.enforceSegmentInvariants(nextSegs))
        }
    }

    fun splitCaptionSegment(segmentId: String) {
        mutateActiveCaptionTrack(recordUndo = true) { tr ->
            val idx = tr.segments.indexOfFirst { it.id == segmentId }
            if (idx < 0) return@mutateActiveCaptionTrack tr
            val seg = tr.segments[idx]
            val words = seg.text.trim().split(Regex("""\s+""")).filter { it.isNotEmpty() }
            if (words.size < 2) return@mutateActiveCaptionTrack tr
            val midWord = words.size / 2
            val leftText = words.take(midWord).joinToString(" ")
            val rightText = words.drop(midWord).joinToString(" ")
            val midTime = seg.words.getOrNull(midWord)?.start ?: ((seg.start + seg.end) * 0.5f)
            val s1 = CaptionFormats.buildSegmentWithUniformWords(seg.start, midTime.coerceIn(seg.start + 0.05f, seg.end - 0.05f), leftText)
            val s2 = CaptionFormats.buildSegmentWithUniformWords(s1.end, seg.end, rightText)
            val out = tr.segments.toMutableList()
            out.removeAt(idx)
            out.add(idx, s2)
            out.add(idx, s1)
            tr.copy(segments = CaptionFormats.enforceSegmentInvariants(out))
        }
    }

    fun mergeCaptionSegmentWithNext(segmentId: String) {
        mutateActiveCaptionTrack(recordUndo = true) { tr ->
            val idx = tr.segments.indexOfFirst { it.id == segmentId }
            if (idx < 0 || idx >= tr.segments.lastIndex) return@mutateActiveCaptionTrack tr
            val a = tr.segments[idx]
            val b = tr.segments[idx + 1]
            val mergedText = "${a.text.trim()} ${b.text.trim()}".trim()
            val mergedWords = (a.words + b.words).ifEmpty {
                CaptionFormats.buildSegmentWithUniformWords(a.start, b.end, mergedText).words
            }
            val merged = CaptionSegment(
                id = a.id,
                start = a.start,
                end = b.end.coerceAtLeast(a.start + 0.08f),
                text = mergedText,
                words = mergedWords,
                styleOverride = a.styleOverride
            )
            val out = tr.segments.toMutableList()
            out[idx] = merged
            out.removeAt(idx + 1)
            tr.copy(segments = CaptionFormats.enforceSegmentInvariants(out))
        }
    }

    fun deleteCaptionSegment(segmentId: String) {
        mutateActiveCaptionTrack(recordUndo = true) { tr ->
            tr.copy(segments = tr.segments.filterNot { it.id == segmentId })
        }
    }

    fun realignCaptionSelection(startSegmentIndex: Int, endSegmentIndex: Int, editedText: String) {
        mutateActiveCaptionTrack(recordUndo = true) { tr ->
            val rebuilt = LyricsAligner.realignSelectionBetweenAnchors(
                segments = tr.segments,
                startSegmentIndex = startSegmentIndex,
                endSegmentIndex = endSegmentIndex,
                editedText = editedText
            )
            tr.copy(segments = rebuilt)
        }
        _statusMessage.value = "Pilihan teks diselaraskan ulang ke jangkar waktu."
    }

    fun recordTapSyncSegment(text: String, startSec: Float, endSec: Float) {
        val clean = text.trim().ifBlank { "Baris Caption" }
        val seg = CaptionFormats.buildSegmentWithUniformWords(startSec.coerceAtLeast(0f), endSec.coerceAtLeast(startSec + 0.25f), clean)
        mutateProject(recordUndo = true) { doc ->
            val activeId = doc.activeCaptionTrackId
            val existing = doc.captionTracks.firstOrNull { it.id == activeId }
            if (existing != null) {
                val updated = existing.copy(segments = CaptionFormats.enforceSegmentInvariants(existing.segments + seg))
                doc.copy(captionTracks = doc.captionTracks.map { if (it.id == updated.id) updated else it })
            } else {
                val created = CaptionTrack(
                    language = "id",
                    engine = CaptionEngineKind.MANUAL_TAP_SYNC,
                    segments = listOf(seg)
                )
                doc.copy(captionTracks = doc.captionTracks + created, activeCaptionTrackId = created.id)
            }
        }
    }

    fun importSubtitlesFromUri(uri: Uri, hintName: String = "") {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val text = getApplication<Application>().contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    ?: error("Gagal membaca berkas subtitle")
                val track = CaptionFormats.importTrack(text, hintName)
                withContext(Dispatchers.Main) {
                    mutateProject(recordUndo = true) { doc ->
                        doc.copy(captionTracks = doc.captionTracks + track, activeCaptionTrackId = track.id)
                    }
                    _statusMessage.value = "Berhasil impor ${track.segments.size} baris subtitle."
                }
            }.onFailure { err ->
                withContext(Dispatchers.Main) {
                    _statusMessage.value = "Gagal impor subtitle: ${err.message}"
                }
            }
        }
    }

    fun exportSubtitlesToUri(uri: Uri, format: SubtitleFileFormat) {
        val doc = _project.value
        val active = doc.captionTracks.firstOrNull { it.id == doc.activeCaptionTrackId } ?: return
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val payload = CaptionFormats.exportTrack(active, format)
                getApplication<Application>().contentResolver.openOutputStream(uri)?.bufferedWriter()?.use {
                    it.write(payload)
                } ?: error("Tidak dapat menulis berkas tujuan")
            }.onSuccess {
                withContext(Dispatchers.Main) {
                    _statusMessage.value = "Subtitle ${format.extension.uppercase()} berhasil diekspor."
                }
            }.onFailure { err ->
                withContext(Dispatchers.Main) {
                    _statusMessage.value = "Gagal ekspor subtitle: ${err.message}"
                }
            }
        }
    }

    private fun mutateActiveCaptionTrack(recordUndo: Boolean, transform: (CaptionTrack) -> CaptionTrack) {
        mutateProject(recordUndo = recordUndo) { doc ->
            val activeId = doc.activeCaptionTrackId ?: return@mutateProject doc
            doc.copy(captionTracks = doc.captionTracks.map { if (it.id == activeId) transform(it) else it })
        }
    }

    // Export Configuration & Service Launch
    fun updateExportConfig(transform: (ExportConfig) -> ExportConfig) {
        mutateProject(recordUndo = false) { doc ->
            val updated = transform(doc.exportConfig)
            doc.copy(
                exportConfig = updated,
                canvasConfig = doc.canvasConfig.copy(
                    aspectRatio = updated.aspectRatio,
                    resolutionPreset = updated.resolutionPreset,
                    fps = updated.fps
                )
            )
        }
        refreshCapabilities()
    }

    fun refreshCapabilities() {
        _capabilities.value = capabilityInspector.inspectCapabilities(_project.value.exportConfig)
    }

    fun startForegroundExport(launchContext: Context = getApplication()) {
        val doc = _project.value
        val cfg = doc.exportConfig
        val caps = capabilityInspector.inspectCapabilities(cfg)
        _capabilities.value = caps
        if (!caps.selectedConfigSupported) {
            _statusMessage.value = caps.blockingReason ?: "Pengaturan ekspor tidak didukung pada perangkat ini."
            return
        }

        val cleanBase = cfg.outputFilename.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "PulseCanvas_Master" }
        val ext = if (cfg.target == ExportTarget.AUDIO_ONLY) cfg.audioFormat.extension else cfg.container.extension
        val outFile = File(repository.getExportsDir(), "${cleanBase}_${System.currentTimeMillis()}.$ext")

        val payload = PendingExportPayload(
            jobId = UUID.randomUUID().toString(),
            project = doc,
            sourcePcm = rawSourcePcm,
            sourceAudioPath = resolvePrimaryAudioPath(doc),
            beatTimestampsMs = _beatMarkersMs.value,
            exportConfig = cfg,
            outputFile = outFile
        )
        ExportForegroundService.start(launchContext, payload)
    }

    fun cancelForegroundExport() {
        ExportJobCoordinator.requestCancel()
    }

    fun saveExportedFileToUri(sourceFile: File, destinationUri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val resolver = getApplication<Application>().contentResolver
                resolver.openOutputStream(destinationUri)?.use { out ->
                    FileInputStream(sourceFile).use { input ->
                        input.copyTo(out, bufferSize = 32 * 1024)
                    }
                } ?: error("Cannot open destination URI")
            }.onSuccess {
                _statusMessage.value = "Berkas ekspor tersimpan ke lokasi pilihan."
            }.onFailure {
                _statusMessage.value = "Gagal menyimpan: ${it.message}"
            }
        }
    }

    fun createShareIntent(file: File, mimeType: String): Intent {
        val app = getApplication<Application>()
        val uri = FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", file)
        return Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    // Undo / Redo & Autosave
    private fun mutateProject(recordUndo: Boolean, transform: (ProjectDocument) -> ProjectDocument) {
        val next = synchronized(mutationLock) {
            val current = _project.value
            val updated = transform(current)
            if (updated == current) return

            if (recordUndo) {
                undoStack.addLast(current)
                if (undoStack.size > 40) undoStack.removeFirst()
                redoStack.clear()
                _canUndo.value = undoStack.isNotEmpty()
                _canRedo.value = false
            }
            _project.value = updated
            updated
        }
        playbackEngine.setTimelineDurationFallback(next.durationMs)
        markAnalysisDirty()
        scheduleAutosave()
    }

    fun undo() {
        val prev = synchronized(mutationLock) {
            val item = undoStack.removeLastOrNull() ?: return
            redoStack.addLast(_project.value)
            _project.value = item
            _canUndo.value = undoStack.isNotEmpty()
            _canRedo.value = redoStack.isNotEmpty()
            item
        }
        playbackEngine.setTimelineDurationFallback(prev.durationMs)
        recomputeBeatGrid()
        markAnalysisDirty()
        scheduleAutosave()
    }

    fun redo() {
        val next = synchronized(mutationLock) {
            val item = redoStack.removeLastOrNull() ?: return
            undoStack.addLast(_project.value)
            _project.value = item
            _canUndo.value = undoStack.isNotEmpty()
            _canRedo.value = redoStack.isNotEmpty()
            item
        }
        playbackEngine.setTimelineDurationFallback(next.durationMs)
        recomputeBeatGrid()
        markAnalysisDirty()
        scheduleAutosave()
    }

    private fun scheduleAutosave() {
        _saveIndicator.value = "Menyimpan..."
        autosaveJob?.cancel()
        autosaveJob = viewModelScope.launch {
            delay(850L)
            repository.saveProject(_project.value)
            _saveIndicator.value = "Tersimpan"
        }
    }

    fun flushSaveNow() {
        autosaveJob?.cancel()
        viewModelScope.launch {
            _saveIndicator.value = "Menyimpan..."
            repository.saveProject(_project.value)
            _saveIndicator.value = "Tersimpan"
        }
    }

    override fun onCleared() {
        val hasPendingSave = _saveIndicator.value != "Tersimpan"
        val snapshotToFlush = if (hasPendingSave) _project.value else null
        localModelJob?.cancel()
        captionGenJob?.cancel()
        analysisLoopJob?.cancel()
        dspJob?.cancel()
        autosaveJob?.cancel()
        if (snapshotToFlush != null) {
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                runCatching { repository.saveProject(snapshotToFlush) }
            }
        }
        playbackEngine.release()
        super.onCleared()
    }
}
