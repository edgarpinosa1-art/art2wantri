package com.example.ai

import android.content.Context
import android.util.Log
import com.example.data.local.SceneInsertCue
import com.example.data.local.ViralClipEntity
import com.google.mediapipe.tasks.genai.llminference.LlmInference
import com.google.mediapipe.tasks.genai.llminference.LlmInferenceSession
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import kotlin.math.roundToInt

private const val TAG = "OfflineOnDeviceLlm"
private const val OFFLINE_INFERENCE_TIMEOUT_MS = 120_000L

/**
 * 100% offline on-device LLM inference powered by Google MediaPipe GenAI (`tasks-genai`).
 * Executes downloaded `.task` open-source models (Qwen 2.5 1.5B, DeepSeek-R1 1.5B, or user-imported
 * MediaPipe bundles) completely locally without internet, API keys, or Firebase.
 */
class OfflineOnDeviceLlmAnalyzer(
    private val context: Context,
    private val modelRepository: OfflineModelRepository
) {

    private val inferenceMutex = Mutex()
    private var cachedModelPath: String? = null
    private var cachedInference: LlmInference? = null

    suspend fun analyzeVideoForClips(
        metadata: VideoMetadataInfo,
        waveform: List<Float>,
        config: ClipAnalysisConfig
    ): ClipAnalysisResult {
        val activeModel = modelRepository.getActiveModel()
            ?: throw IllegalStateException("No offline AI model downloaded yet. Download Qwen 2.5 or DeepSeek-R1 first.")

        val durationMs = metadata.durationMs.coerceAtLeast(2000L)
        val effectiveMaxSec = config.maxDurationSec.coerceAtMost((durationMs / 1000L).toInt().coerceAtLeast(5))
        val effectiveMinSec = config.minDurationSec.coerceAtMost(effectiveMaxSec)
        val peakSummary = buildAudioPeakSummary(waveform, durationMs)
        val targetClips = config.clipCount.coerceAtMost(3)

        val prompt = """
            You are ClipForge viral Shorts editor.
            Video: "${metadata.displayName}", duration=${durationMs}ms, peaks=[$peakSummary].
            Create $targetClips clips ($effectiveMinSec-${effectiveMaxSec}s each, within 0..$durationMs ms) in natural Taglish/English.
            Output ONLY raw minified JSON matching this schema:
            {"detectedLanguage":"Taglish","clips":[{"title":"Clip Title","viralScore":92,"hookBannerText":"3 TO 6 WORD HOOK","reason":"Why viral","startTimeMs":0,"endTimeMs":${(effectiveMaxSec * 1000L).coerceAtMost(durationMs)},"tiktokCaption":"Caption #fyp #viral #shorts","youtubeTitle":"Title #Shorts","youtubeHashtags":"#Shorts #Viral","captionSegments":[{"startOffsetMs":0,"endOffsetMs":2500,"text":"Watch this moment","emphasisWord":"moment"}],"sceneInserts":[{"triggerOffsetMs":1400,"durationMs":2400,"dimensionMode":"MODE_3D_DEPTH","headline":"KEY MOMENT","sublabel":"HIGHLIGHT","brollQuery":"camera studio","iconType":"SPARK"}]}]}
        """.trimIndent()

        val rawResponse = runInferencePrompt(activeModel.filePath, prompt)
        return ClipJsonParser.parseAnalysisResult(rawResponse, durationMs, config)
    }

    suspend fun regenerateHooksForClip(
        clip: ViralClipEntity,
        language: String
    ): List<String> {
        val activeModel = modelRepository.getActiveModel()
            ?: throw IllegalStateException("No offline AI model downloaded yet.")
        val transcript = clip.parsedCaptions().joinToString(" ") { it.text }.take(280)
        val prompt = """
            Generate 3 viral TikTok hook headlines (3-7 words each) in $language.
            Clip: ${clip.title}. Reason: ${clip.reason}. Context: $transcript
            Respond ONLY with raw JSON: {"hooks":["HOOK ONE","HOOK TWO","HOOK THREE"]}
        """.trimIndent()

        val rawResponse = runInferencePrompt(activeModel.filePath, prompt)
        return ClipJsonParser.parseHookSuggestions(rawResponse)
    }

    suspend fun generateSceneInsertsForClip(
        clip: ViralClipEntity,
        language: String
    ): List<SceneInsertCue> {
        val activeModel = modelRepository.getActiveModel()
            ?: throw IllegalStateException("No offline AI model downloaded yet.")
        val clipDurationMs = clip.clipDurationMs
        val maxTrigger = (clipDurationMs - 1600L).coerceAtLeast(900L)

        val prompt = """
            Design 2 kinetic 2D/2.5D/3D sceneInserts for a ${clipDurationMs}ms short clip in $language.
            Title: ${clip.title}. Hook: ${clip.hookBannerText}.
            Respond ONLY with raw JSON:
            {"sceneInserts":[{"triggerOffsetMs":1500,"durationMs":2400,"dimensionMode":"MODE_3D_DEPTH","headline":"KEY POINT","sublabel":"MUST WATCH","brollQuery":"studio microphone","iconType":"SPARK"}]}
            Rules: triggerOffsetMs 700..$maxTrigger; dimensionMode in MODE_2D_POP, MODE_2_5D_PARALLAX, MODE_3D_DEPTH.
        """.trimIndent()

        val rawResponse = runInferencePrompt(activeModel.filePath, prompt)
        val root = JSONObject(ClipJsonParser.extractJsonObjectText(rawResponse))
        return ClipJsonParser.parseSceneInserts(
            rawArray = root.optJSONArray("sceneInserts"),
            clipDurationMs = clipDurationMs,
            clipSeed = clip.id.toInt()
        )
    }

    private suspend fun runInferencePrompt(modelPath: String, prompt: String): String {
        return inferenceMutex.withLock {
            try {
                withTimeout(OFFLINE_INFERENCE_TIMEOUT_MS) {
                    withContext(Dispatchers.IO) {
                        val inference = getOrCreateInference(modelPath)
                        val sessionOptions = LlmInferenceSession.LlmInferenceSessionOptions.builder()
                            .setTemperature(0.25f)
                            .setTopK(32)
                            .build()
                        val session = LlmInferenceSession.createFromOptions(inference, sessionOptions)
                        try {
                            session.addQueryChunk(prompt)
                            session.generateResponse()
                        } finally {
                            try {
                                session.close()
                            } catch (_: Exception) {
                            }
                        }
                    }
                }
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                Log.w(TAG, "Offline LLM inference timed out", e)
                throw IllegalStateException("Offline model took too long on this device. Try a shorter clip count.")
            } catch (e: CancellationException) {
                throw e
            }
        }
    }

    private fun getOrCreateInference(modelPath: String): LlmInference {
        val current = cachedInference
        if (current != null && cachedModelPath == modelPath) {
            return current
        }
        try {
            current?.close()
        } catch (_: Exception) {
        }
        cachedInference = null
        cachedModelPath = null

        val options = LlmInference.LlmInferenceOptions.builder()
            .setModelPath(modelPath)
            .setMaxTokens(1024)
            .build()
        val created = LlmInference.createFromOptions(context, options)
        cachedInference = created
        cachedModelPath = modelPath
        return created
    }

    fun close() {
        try {
            cachedInference?.close()
        } catch (_: Exception) {
        } finally {
            cachedInference = null
            cachedModelPath = null
        }
    }

    private fun buildAudioPeakSummary(waveform: List<Float>, durationMs: Long): String {
        if (waveform.isEmpty()) return "Uniform energy"
        return waveform.mapIndexed { idx, amp ->
            val ms = ((idx + 0.5) / waveform.size.toDouble() * durationMs).toLong()
            ms to (amp * 100f).roundToInt()
        }.sortedByDescending { it.second }.take(4).joinToString(", ") { (ms, pct) ->
            "${ms}ms@${pct}%"
        }
    }
}
