package com.example.ui

import android.app.Application
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.AiEngineMode
import com.example.ai.BrollMediaRepository
import com.example.ai.BrollSearchResult
import com.example.ai.ClipAnalysisConfig
import com.example.ai.ClipAnalysisResult
import com.example.ai.DownloadableLlmModel
import com.example.ai.FaceTrackingAnalyzer
import com.example.ai.FirebaseRuntimeStatus
import com.example.ai.GeminiClipAnalyzer
import com.example.ai.InstalledOfflineModel
import com.example.ai.MediaPrepHelper
import com.example.ai.ModelDownloadState
import com.example.ai.OfflineModelRepository
import com.example.ai.OfflineOnDeviceLlmAnalyzer
import com.example.ai.OpenSourceLlmAnalyzer
import com.example.ai.VideoMetadataInfo
import com.example.data.local.ClipForgeDatabase
import com.example.data.local.ClipProjectEntity
import com.example.data.local.ExportedClipEntity
import com.example.data.local.FaceTrackSerializer
import com.example.data.local.SceneInsertCue
import com.example.data.local.SceneInsertSerializer
import com.example.data.local.ViralClipEntity
import com.example.data.local.WaveformSerializer
import com.example.data.repository.ClipForgeRepository
import com.example.media.Media3ClipExporter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val TAG = "ClipForgeViewModel"

sealed interface AnalysisUiState {
    data object Idle : AnalysisUiState
    data object InspectingVideo : AnalysisUiState
    data class PreparingMedia(val fileName: String) : AnalysisUiState
    data class AnalyzingWithAi(
        val fileName: String,
        val engineMode: AiEngineMode = AiEngineMode.OPEN_SOURCE_LLM
    ) : AnalysisUiState
    data class TrackingFaces(val fileName: String) : AnalysisUiState
    data class Success(val projectId: Long) : AnalysisUiState
    data class Error(
        val message: String,
        val failedEngine: AiEngineMode? = null
    ) : AnalysisUiState
}

sealed interface ExportUiState {
    data object Idle : ExportUiState
    data class Rendering(val clipId: Long, val progressPercent: Int) : ExportUiState
    data class Completed(
        val clipId: Long,
        val outputUri: Uri,
        val fileSizeBytes: Long
    ) : ExportUiState
    data class Error(val clipId: Long, val message: String) : ExportUiState
}

sealed interface BatchExportUiState {
    data object Idle : BatchExportUiState
    data class Running(
        val currentIndex: Int,
        val totalCount: Int,
        val clipTitle: String,
        val progressPercent: Int
    ) : BatchExportUiState
    data class Completed(val exportedCount: Int) : BatchExportUiState
    data class Error(val message: String) : BatchExportUiState
}

sealed interface HookRegenUiState {
    data object Idle : HookRegenUiState
    data object Loading : HookRegenUiState
    data class Suggestions(val hooks: List<String>) : HookRegenUiState
    data class Error(val message: String) : HookRegenUiState
}

sealed interface SceneDirectorUiState {
    data object Idle : SceneDirectorUiState
    data object DirectingScenes : SceneDirectorUiState
    data class SearchingBroll(val cueId: String, val query: String) : SceneDirectorUiState
    data class BrollPicker(
        val cueId: String,
        val query: String,
        val results: List<BrollSearchResult>,
        val isDownloading: Boolean = false
    ) : SceneDirectorUiState
    data class GeneratingAiVisual(val cueId: String) : SceneDirectorUiState
    data class Error(val message: String) : SceneDirectorUiState
}

class ClipForgeViewModel(application: Application) : AndroidViewModel(application) {

    private val database = ClipForgeDatabase.getInstance(application)
    private val repository = ClipForgeRepository(database.clipDao())
    private val geminiAnalyzer = GeminiClipAnalyzer()
    private val openSourceAnalyzer = OpenSourceLlmAnalyzer()
    private val offlineModelRepository = OfflineModelRepository(application)
    private val offlineAnalyzer = OfflineOnDeviceLlmAnalyzer(application, offlineModelRepository)
    private val brollRepo = BrollMediaRepository(application)
    private val exporter = Media3ClipExporter(application)

    private var batchJob: Job? = null
    private var modelDownloadJob: Job? = null
    private var lastAnalyzedInfo: VideoMetadataInfo? = null
    private var lastConfig: ClipAnalysisConfig? = null

    val projects: StateFlow<List<ClipProjectEntity>> = repository.projects
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val exports: StateFlow<List<ExportedClipEntity>> = repository.exports
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _installedModels = MutableStateFlow(offlineModelRepository.listInstalledModels())
    val installedModels: StateFlow<List<InstalledOfflineModel>> = _installedModels.asStateFlow()

    private val _activeOfflineModel = MutableStateFlow(offlineModelRepository.getActiveModel())
    val activeOfflineModel: StateFlow<InstalledOfflineModel?> = _activeOfflineModel.asStateFlow()

    private val _modelDownloadState = MutableStateFlow<ModelDownloadState>(ModelDownloadState.Idle)
    val modelDownloadState: StateFlow<ModelDownloadState> = _modelDownloadState.asStateFlow()

    private val _selectedEngine = MutableStateFlow(
        when {
            FirebaseRuntimeStatus.isFirebaseAiUsableOnThisDevice(application) -> AiEngineMode.FIREBASE_GEMINI
            offlineModelRepository.getActiveModel() != null -> AiEngineMode.OFFLINE_ON_DEVICE
            else -> AiEngineMode.OPEN_SOURCE_LLM
        }
    )
    val selectedEngine: StateFlow<AiEngineMode> = _selectedEngine.asStateFlow()

    private val _pendingVideoInfo = MutableStateFlow<VideoMetadataInfo?>(null)
    val pendingVideoInfo: StateFlow<VideoMetadataInfo?> = _pendingVideoInfo.asStateFlow()

    private val _analysisState = MutableStateFlow<AnalysisUiState>(AnalysisUiState.Idle)
    val analysisState: StateFlow<AnalysisUiState> = _analysisState.asStateFlow()

    private val _exportState = MutableStateFlow<ExportUiState>(ExportUiState.Idle)
    val exportState: StateFlow<ExportUiState> = _exportState.asStateFlow()

    private val _batchExportState = MutableStateFlow<BatchExportUiState>(BatchExportUiState.Idle)
    val batchExportState: StateFlow<BatchExportUiState> = _batchExportState.asStateFlow()

    private val _hookRegenState = MutableStateFlow<HookRegenUiState>(HookRegenUiState.Idle)
    val hookRegenState: StateFlow<HookRegenUiState> = _hookRegenState.asStateFlow()

    private val _sceneDirectorState = MutableStateFlow<SceneDirectorUiState>(SceneDirectorUiState.Idle)
    val sceneDirectorState: StateFlow<SceneDirectorUiState> = _sceneDirectorState.asStateFlow()

    fun setAiEngine(mode: AiEngineMode) {
        _selectedEngine.value = mode
    }

    private fun refreshOfflineModels() {
        _installedModels.value = offlineModelRepository.listInstalledModels()
        _activeOfflineModel.value = offlineModelRepository.getActiveModel()
    }

    fun downloadOfflineModel(model: DownloadableLlmModel) {
        if (_modelDownloadState.value is ModelDownloadState.Downloading) return
        modelDownloadJob = viewModelScope.launch {
            _modelDownloadState.value = ModelDownloadState.Downloading(
                modelId = model.id,
                modelName = model.name,
                downloadedBytes = 0L,
                totalBytes = 0L,
                progressFraction = 0f
            )
            try {
                offlineModelRepository.downloadModel(model) { downloaded, total, fraction ->
                    _modelDownloadState.value = ModelDownloadState.Downloading(
                        modelId = model.id,
                        modelName = model.name,
                        downloadedBytes = downloaded,
                        totalBytes = total,
                        progressFraction = fraction
                    )
                }
                refreshOfflineModels()
                _selectedEngine.value = AiEngineMode.OFFLINE_ON_DEVICE
                _modelDownloadState.value = ModelDownloadState.Idle
            } catch (e: CancellationException) {
                _modelDownloadState.value = ModelDownloadState.Idle
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Offline model download failed", e)
                _modelDownloadState.value = ModelDownloadState.Error(
                    e.localizedMessage ?: "Failed downloading ${model.name}."
                )
            }
        }
    }

    fun cancelModelDownload() {
        modelDownloadJob?.cancel()
        modelDownloadJob = null
        _modelDownloadState.value = ModelDownloadState.Idle
    }

    fun importLocalModelUri(uri: Uri) {
        if (_modelDownloadState.value is ModelDownloadState.Downloading) return
        modelDownloadJob = viewModelScope.launch {
            _modelDownloadState.value = ModelDownloadState.Downloading(
                modelId = "local_import",
                modelName = "Importing local model...",
                downloadedBytes = 0L,
                totalBytes = 0L,
                progressFraction = 0f
            )
            try {
                offlineModelRepository.importLocalModelUri(uri) { copied, total, fraction ->
                    _modelDownloadState.value = ModelDownloadState.Downloading(
                        modelId = "local_import",
                        modelName = "Importing local model...",
                        downloadedBytes = copied,
                        totalBytes = total,
                        progressFraction = fraction
                    )
                }
                refreshOfflineModels()
                _selectedEngine.value = AiEngineMode.OFFLINE_ON_DEVICE
                _modelDownloadState.value = ModelDownloadState.Idle
            } catch (e: CancellationException) {
                _modelDownloadState.value = ModelDownloadState.Idle
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Local model import failed", e)
                _modelDownloadState.value = ModelDownloadState.Error(
                    e.localizedMessage ?: "Unable to import local .task/.bin model."
                )
            }
        }
    }

    fun selectActiveOfflineModel(fileName: String) {
        offlineModelRepository.setActiveModel(fileName)
        refreshOfflineModels()
        _selectedEngine.value = AiEngineMode.OFFLINE_ON_DEVICE
    }

    fun deleteOfflineModel(fileName: String) {
        offlineAnalyzer.close()
        offlineModelRepository.deleteModel(fileName)
        refreshOfflineModels()
        if (_activeOfflineModel.value == null && _selectedEngine.value == AiEngineMode.OFFLINE_ON_DEVICE) {
            _selectedEngine.value = AiEngineMode.OPEN_SOURCE_LLM
        }
    }

    fun observeProject(projectId: Long): Flow<ClipProjectEntity?> =
        repository.observeProject(projectId)

    fun observeClipsForProject(projectId: Long): Flow<List<ViralClipEntity>> =
        repository.observeClipsForProject(projectId)

    fun observeClip(clipId: Long): Flow<ViralClipEntity?> =
        repository.observeClip(clipId)

    fun onVideoUriSelected(uri: Uri) {
        viewModelScope.launch {
            _analysisState.value = AnalysisUiState.InspectingVideo
            try {
                val info = MediaPrepHelper.inspectVideo(getApplication(), uri)
                _pendingVideoInfo.value = info
                _analysisState.value = AnalysisUiState.Idle
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed inspecting selected MP4", e)
                _analysisState.value = AnalysisUiState.Error(
                    e.localizedMessage ?: "Unable to read the selected MP4 file."
                )
            }
        }
    }

    fun dismissConfigurator() {
        _pendingVideoInfo.value = null
    }

    fun startAiClipAnalysis(config: ClipAnalysisConfig) {
        val info = _pendingVideoInfo.value ?: return
        _pendingVideoInfo.value = null
        runClipAnalysis(info, config)
    }

    fun retryWithEngine(mode: AiEngineMode) {
        val info = lastAnalyzedInfo ?: run {
            resetAnalysisState()
            return
        }
        val fallbackConfig = (lastConfig ?: return).copy(engineMode = mode)
        _selectedEngine.value = mode
        runClipAnalysis(info, fallbackConfig)
    }

    private fun runClipAnalysis(info: VideoMetadataInfo, config: ClipAnalysisConfig) {
        lastAnalyzedInfo = info
        lastConfig = config
        _selectedEngine.value = config.engineMode

        viewModelScope.launch {
            try {
                _analysisState.value = AnalysisUiState.PreparingMedia(info.displayName)

                val result: ClipAnalysisResult
                val precomputedWaveform: List<Float>?

                when (config.engineMode) {
                    AiEngineMode.OFFLINE_ON_DEVICE -> {
                        val waveform = FaceTrackingAnalyzer.extractAudioWaveform(
                            context = getApplication(),
                            uri = info.uri,
                            durationMs = info.durationMs
                        )
                        precomputedWaveform = waveform

                        _analysisState.value = AnalysisUiState.AnalyzingWithAi(
                            fileName = info.displayName,
                            engineMode = AiEngineMode.OFFLINE_ON_DEVICE
                        )
                        result = offlineAnalyzer.analyzeVideoForClips(
                            metadata = info,
                            waveform = waveform,
                            config = config
                        )
                    }
                    AiEngineMode.OPEN_SOURCE_LLM -> {
                        val frames = MediaPrepHelper.prepareFramesForOpenSourceLlm(getApplication(), info)
                        val waveform = FaceTrackingAnalyzer.extractAudioWaveform(
                            context = getApplication(),
                            uri = info.uri,
                            durationMs = info.durationMs
                        )
                        precomputedWaveform = waveform

                        _analysisState.value = AnalysisUiState.AnalyzingWithAi(
                            fileName = info.displayName,
                            engineMode = AiEngineMode.OPEN_SOURCE_LLM
                        )
                        result = openSourceAnalyzer.analyzeVideoForClips(
                            metadata = info,
                            frames = frames,
                            waveform = waveform,
                            config = config
                        )
                    }
                    AiEngineMode.FIREBASE_GEMINI -> {
                        val payload = MediaPrepHelper.preparePayloadForGemini(getApplication(), info)
                        precomputedWaveform = null

                        _analysisState.value = AnalysisUiState.AnalyzingWithAi(
                            fileName = info.displayName,
                            engineMode = AiEngineMode.FIREBASE_GEMINI
                        )
                        result = geminiAnalyzer.analyzeVideoForClips(payload, config)
                    }
                }

                _analysisState.value = AnalysisUiState.TrackingFaces(info.displayName)
                val waveform = precomputedWaveform ?: FaceTrackingAnalyzer.extractAudioWaveform(
                    context = getApplication(),
                    uri = info.uri,
                    durationMs = info.durationMs
                )
                val trackedClips = result.clips.map { clip ->
                    val faceInfo = FaceTrackingAnalyzer.analyzeClipFaces(
                        context = getApplication(),
                        uri = info.uri,
                        clipStartMs = clip.startTimeMs,
                        clipEndMs = clip.endTimeMs
                    )
                    clip.copy(
                        framingMode = faceInfo.recommendedFraming.name,
                        detectedFacesCount = faceInfo.maxFacesDetected,
                        faceTracksJson = FaceTrackSerializer.toJson(faceInfo.trackPoints)
                    )
                }

                // Best-effort fast external Wikimedia Commons B-roll auto-attach for primary cues
                val enrichedClips = withTimeoutOrNull(5_000L) {
                    coroutineScope {
                        trackedClips.map { clip ->
                            async {
                                enrichClipPrimaryCueWithBroll(clip)
                            }
                        }.awaitAll()
                    }
                } ?: trackedClips

                val project = ClipProjectEntity(
                    title = info.displayName.substringBeforeLast('.').ifBlank { "Untitled Video" },
                    sourceUri = info.uri.toString(),
                    thumbnailPath = info.thumbnailPath,
                    durationMs = info.durationMs,
                    width = info.width,
                    height = info.height,
                    fileSizeBytes = info.fileSizeBytes,
                    detectedLanguage = result.detectedLanguage,
                    targetClipCount = config.clipCount,
                    minDurationSec = config.minDurationSec,
                    maxDurationSec = config.maxDurationSec,
                    defaultStyle = config.defaultStyle.name,
                    waveformJson = WaveformSerializer.toJson(waveform)
                )

                val savedProjectId = repository.saveProjectWithClips(project, enrichedClips)
                _analysisState.value = AnalysisUiState.Success(savedProjectId)
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "AI analysis timed out", e)
                _analysisState.value = AnalysisUiState.Error(
                    message = "AI analysis timed out while scanning the video. Please try again.",
                    failedEngine = config.engineMode
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "AI clip detection failed", e)
                _analysisState.value = AnalysisUiState.Error(
                    message = e.localizedMessage ?: "Failed to analyze video with ${config.engineMode.shortLabel}.",
                    failedEngine = config.engineMode
                )
            }
        }
    }

    fun resetAnalysisState() {
        _analysisState.value = AnalysisUiState.Idle
    }

    fun updateClip(updated: ViralClipEntity) {
        viewModelScope.launch {
            repository.updateClip(updated)
        }
    }

    fun regenerateHooks(clip: ViralClipEntity, language: String) {
        if (_hookRegenState.value is HookRegenUiState.Loading) return
        viewModelScope.launch {
            _hookRegenState.value = HookRegenUiState.Loading
            try {
                val hooks = when (_selectedEngine.value) {
                    AiEngineMode.OFFLINE_ON_DEVICE -> offlineAnalyzer.regenerateHooksForClip(clip, language)
                    AiEngineMode.OPEN_SOURCE_LLM -> openSourceAnalyzer.regenerateHooksForClip(clip, language)
                    AiEngineMode.FIREBASE_GEMINI -> geminiAnalyzer.regenerateHooksForClip(clip, language)
                }
                if (hooks.isNotEmpty()) {
                    _hookRegenState.value = HookRegenUiState.Suggestions(hooks)
                } else {
                    _hookRegenState.value = HookRegenUiState.Error("No alternative hooks returned.")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Hook regeneration failed", e)
                _hookRegenState.value = HookRegenUiState.Error(
                    e.localizedMessage ?: "Unable to generate alternative hooks."
                )
            }
        }
    }

    fun resetHookRegenState() {
        _hookRegenState.value = HookRegenUiState.Idle
    }

    private suspend fun enrichClipPrimaryCueWithBroll(clip: ViralClipEntity): ViralClipEntity {
        val cues = clip.parsedSceneInserts().toMutableList()
        if (cues.isEmpty()) return clip
        val firstCue = cues.first()
        val query = firstCue.brollQuery.ifBlank { firstCue.headline }
        if (query.isBlank()) return clip
        return try {
            val hits = brollRepo.searchWikimediaCommons(query, limit = 3)
            val topHit = hits.firstOrNull() ?: return clip
            val cached = brollRepo.downloadBrollToCache(topHit, firstCue.id)
            cues[0] = firstCue.copy(
                localImagePath = cached.localPath,
                sourceAttribution = cached.attribution
            )
            clip.copy(sceneInsertsJson = SceneInsertSerializer.toJson(cues))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Auto B-roll pre-fetch skipped for '${firstCue.brollQuery}'", e)
            clip
        }
    }

    fun autoDirectScenes(clip: ViralClipEntity, language: String) {
        if (_sceneDirectorState.value is SceneDirectorUiState.DirectingScenes) return
        viewModelScope.launch {
            _sceneDirectorState.value = SceneDirectorUiState.DirectingScenes
            try {
                val cues = when (_selectedEngine.value) {
                    AiEngineMode.OFFLINE_ON_DEVICE -> offlineAnalyzer.generateSceneInsertsForClip(clip, language)
                    AiEngineMode.OPEN_SOURCE_LLM -> openSourceAnalyzer.generateSceneInsertsForClip(clip, language)
                    AiEngineMode.FIREBASE_GEMINI -> geminiAnalyzer.generateSceneInsertsForClip(clip, language)
                }
                val updated = clip.copy(
                    sceneInsertsJson = SceneInsertSerializer.toJson(cues),
                    showSceneInserts = true
                )
                val enriched = withTimeoutOrNull(4_500L) {
                    enrichClipPrimaryCueWithBroll(updated)
                } ?: updated
                repository.updateClip(enriched)
                _sceneDirectorState.value = SceneDirectorUiState.Idle
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "AI Scene Director failed", e)
                _sceneDirectorState.value = SceneDirectorUiState.Error(
                    e.localizedMessage ?: "Failed directing 2D/2.5D/3D scenes."
                )
            }
        }
    }

    fun searchBrollForCue(cueId: String, query: String) {
        viewModelScope.launch {
            _sceneDirectorState.value = SceneDirectorUiState.SearchingBroll(cueId, query)
            try {
                val results = brollRepo.searchWikimediaCommons(query, limit = 8)
                _sceneDirectorState.value = SceneDirectorUiState.BrollPicker(
                    cueId = cueId,
                    query = query,
                    results = results
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Wikimedia B-roll search failed", e)
                _sceneDirectorState.value = SceneDirectorUiState.Error(
                    e.localizedMessage ?: "Unable to fetch B-roll from Wikimedia Commons."
                )
            }
        }
    }

    fun selectWikimediaBrollForCue(
        clip: ViralClipEntity,
        cueId: String,
        result: BrollSearchResult
    ) {
        val currentPicker = _sceneDirectorState.value as? SceneDirectorUiState.BrollPicker
        viewModelScope.launch {
            if (currentPicker != null) {
                _sceneDirectorState.value = currentPicker.copy(isDownloading = true)
            }
            try {
                val cached = brollRepo.downloadBrollToCache(result, cueId)
                attachImageToCue(clip, cueId, cached.localPath, cached.attribution)
                _sceneDirectorState.value = SceneDirectorUiState.Idle
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Downloading B-roll failed", e)
                _sceneDirectorState.value = SceneDirectorUiState.Error(
                    e.localizedMessage ?: "Unable to download selected B-roll visual."
                )
            }
        }
    }

    fun importGalleryBrollForCue(
        clip: ViralClipEntity,
        cueId: String,
        uri: Uri
    ) {
        viewModelScope.launch {
            try {
                val cached = brollRepo.importGalleryImageForCue(uri, cueId)
                attachImageToCue(clip, cueId, cached.localPath, cached.attribution)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Gallery B-roll import failed", e)
                _sceneDirectorState.value = SceneDirectorUiState.Error(
                    e.localizedMessage ?: "Unable to import selected image."
                )
            }
        }
    }

    fun generateAiVisualForCue(
        clip: ViralClipEntity,
        cue: SceneInsertCue
    ) {
        if (_sceneDirectorState.value is SceneDirectorUiState.GeneratingAiVisual) return
        viewModelScope.launch {
            _sceneDirectorState.value = SceneDirectorUiState.GeneratingAiVisual(cue.id)
            try {
                val cached = brollRepo.generateAiBrollVisual(
                    headline = cue.headline,
                    brollQuery = cue.brollQuery,
                    cueId = cue.id
                )
                attachImageToCue(clip, cue.id, cached.localPath, cached.attribution)
                _sceneDirectorState.value = SceneDirectorUiState.Idle
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "AI visual generation failed", e)
                _sceneDirectorState.value = SceneDirectorUiState.Error(
                    e.localizedMessage ?: "AI image generation failed. Check connection or Firebase Blaze quota."
                )
            }
        }
    }

    fun resetSceneDirectorState() {
        _sceneDirectorState.value = SceneDirectorUiState.Idle
    }

    private suspend fun attachImageToCue(
        clip: ViralClipEntity,
        cueId: String,
        localPath: String,
        attribution: String
    ) {
        val updatedCues = clip.parsedSceneInserts().map { cue ->
            if (cue.id == cueId) {
                cue.copy(localImagePath = localPath, sourceAttribution = attribution)
            } else {
                cue
            }
        }
        repository.updateClip(
            clip.copy(
                sceneInsertsJson = SceneInsertSerializer.toJson(updatedCues),
                showSceneInserts = true
            )
        )
    }

    fun exportClip(projectId: Long, clipId: Long) {
        if (_exportState.value is ExportUiState.Rendering) return

        viewModelScope.launch {
            _exportState.value = ExportUiState.Rendering(clipId = clipId, progressPercent = 0)
            try {
                val project = repository.getProjectById(projectId)
                    ?: throw IllegalStateException("Source video project not found.")
                val clip = repository.getClipById(clipId)
                    ?: throw IllegalStateException("Clip details not found.")

                val result = exporter.exportClipToGallery(
                    sourceUri = Uri.parse(project.sourceUri),
                    sourceWidth = project.width,
                    sourceHeight = project.height,
                    clip = clip,
                    onProgress = { progress ->
                        _exportState.value = ExportUiState.Rendering(
                            clipId = clipId,
                            progressPercent = progress
                        )
                    }
                )

                repository.recordExport(
                    clip = clip,
                    projectTitle = project.title,
                    outputUri = result.galleryUri.toString(),
                    fileSizeBytes = result.fileSizeBytes,
                    resolutionLabel = result.resolutionLabel
                )

                _exportState.value = ExportUiState.Completed(
                    clipId = clipId,
                    outputUri = result.galleryUri,
                    fileSizeBytes = result.fileSizeBytes
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Exporting clip failed", e)
                _exportState.value = ExportUiState.Error(
                    clipId = clipId,
                    message = e.localizedMessage ?: "Failed to render 9:16 MP4 export."
                )
            }
        }
    }

    fun exportAllClips(projectId: Long) {
        if (_batchExportState.value is BatchExportUiState.Running) return

        batchJob = viewModelScope.launch {
            try {
                val project = repository.getProjectById(projectId)
                    ?: throw IllegalStateException("Project not found.")
                val clips = repository.observeClipsForProject(projectId).first()
                if (clips.isEmpty()) {
                    _batchExportState.value = BatchExportUiState.Error("No clips available to export.")
                    return@launch
                }

                clips.forEachIndexed { idx, clip ->
                    _batchExportState.value = BatchExportUiState.Running(
                        currentIndex = idx + 1,
                        totalCount = clips.size,
                        clipTitle = clip.title,
                        progressPercent = 0
                    )
                    val result = exporter.exportClipToGallery(
                        sourceUri = Uri.parse(project.sourceUri),
                        sourceWidth = project.width,
                        sourceHeight = project.height,
                        clip = clip,
                        onProgress = { pct ->
                            _batchExportState.value = BatchExportUiState.Running(
                                currentIndex = idx + 1,
                                totalCount = clips.size,
                                clipTitle = clip.title,
                                progressPercent = pct
                            )
                        }
                    )
                    repository.recordExport(
                        clip = clip,
                        projectTitle = project.title,
                        outputUri = result.galleryUri.toString(),
                        fileSizeBytes = result.fileSizeBytes,
                        resolutionLabel = result.resolutionLabel
                    )
                }

                _batchExportState.value = BatchExportUiState.Completed(exportedCount = clips.size)
            } catch (e: CancellationException) {
                _batchExportState.value = BatchExportUiState.Idle
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Batch export failed", e)
                _batchExportState.value = BatchExportUiState.Error(
                    e.localizedMessage ?: "Batch export interrupted."
                )
            }
        }
    }

    fun cancelBatchExport() {
        batchJob?.cancel()
        batchJob = null
        _batchExportState.value = BatchExportUiState.Idle
    }

    fun resetBatchExportState() {
        _batchExportState.value = BatchExportUiState.Idle
    }

    fun resetExportState() {
        _exportState.value = ExportUiState.Idle
    }

    fun deleteProject(projectId: Long) {
        viewModelScope.launch {
            repository.deleteProject(projectId)
        }
    }

    fun deleteExport(exportId: Long) {
        viewModelScope.launch {
            repository.deleteExport(exportId)
        }
    }

    override fun onCleared() {
        super.onCleared()
        modelDownloadJob?.cancel()
        offlineAnalyzer.close()
    }
}
