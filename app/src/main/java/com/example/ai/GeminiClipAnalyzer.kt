package com.example.ai

import android.util.Log
import com.example.data.local.CaptionPosition
import com.example.data.local.CaptionSegment
import com.example.data.local.CaptionSegmentSerializer
import com.example.data.local.CaptionStylePreset
import com.example.data.local.FramingMode
import com.example.data.local.SceneDimensionMode
import com.example.data.local.SceneIconType
import com.example.data.local.SceneInsertCue
import com.example.data.local.SceneInsertSerializer
import com.example.data.local.ViralClipEntity
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "GeminiClipAnalyzer"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

data class ClipAnalysisConfig(
    val clipCount: Int,
    val minDurationSec: Int,
    val maxDurationSec: Int,
    val defaultStyle: CaptionStylePreset,
    val punchZoomEnabled: Boolean
)

data class ClipAnalysisResult(
    val detectedLanguage: String,
    val clips: List<ViralClipEntity>
)

class GeminiClipAnalyzer {

    private val captionSegmentSchema = Schema.obj(
        properties = mapOf(
            "startOffsetMs" to Schema.integer(description = "Segment start offset in milliseconds relative to clip start"),
            "endOffsetMs" to Schema.integer(description = "Segment end offset in milliseconds relative to clip start"),
            "text" to Schema.string(description = "Short punchy 3 to 5 word caption line in the spoken language (Tagalog, English, or Taglish)"),
            "emphasisWord" to Schema.string(description = "Single strongest keyword in text to highlight in bright accent color")
        )
    )

    private val sceneInsertSchema = Schema.obj(
        properties = mapOf(
            "triggerOffsetMs" to Schema.integer(description = "When the visual insert pops in (ms relative to clip start)"),
            "durationMs" to Schema.integer(description = "How long it stays visible in ms (1800 to 3400)"),
            "dimensionMode" to Schema.string(description = "One of: MODE_2D_POP, MODE_2_5D_PARALLAX, MODE_3D_DEPTH"),
            "headline" to Schema.string(description = "Short punchy 2 to 5 word pop-in callout text"),
            "sublabel" to Schema.string(description = "Short 2 to 4 word context tag"),
            "brollQuery" to Schema.string(description = "2 to 3 clear English nouns/keywords for finding matching photo B-roll on Wikimedia Commons"),
            "iconType" to Schema.string(description = "One of: ROCKET, TRENDING, LIGHTNING, TROPHY, SPARK, QUOTE, STAT")
        )
    )

    private val viralClipSchema = Schema.obj(
        properties = mapOf(
            "title" to Schema.string(description = "Short internal clip title"),
            "viralScore" to Schema.integer(description = "Predicted viral retention score from 70 to 99"),
            "hookScore" to Schema.integer(description = "First 3-second scroll-stop hook score from 70 to 99"),
            "pacingScore" to Schema.integer(description = "Energy, cadence, and storytelling pacing score from 70 to 99"),
            "clarityScore" to Schema.integer(description = "Audio and visual clarity score from 70 to 99"),
            "tierLabel" to Schema.string(description = "S-Tier for 90+, A-Tier for 80-89, B-Tier otherwise"),
            "hookBannerText" to Schema.string(description = "Bold 3 to 7 word hook headline displayed at top of 9:16 frame"),
            "reason" to Schema.string(description = "Concise explanation of why this moment hooks TikTok and Shorts viewers"),
            "startTimeMs" to Schema.integer(description = "Clip start timestamp in milliseconds in source video"),
            "endTimeMs" to Schema.integer(description = "Clip end timestamp in milliseconds in source video"),
            "tiktokCaption" to Schema.string(description = "Ready-to-post TikTok description with engaging CTA and 4-6 viral hashtags"),
            "youtubeTitle" to Schema.string(description = "Punchy YouTube Shorts title under 70 characters"),
            "youtubeHashtags" to Schema.string(description = "Space-separated YouTube Shorts hashtags including #Shorts"),
            "captionSegments" to Schema.array(
                items = captionSegmentSchema,
                description = "Timed word-chunk captions spanning the full clip"
            ),
            "sceneInserts" to Schema.array(
                items = sceneInsertSchema,
                description = "1 to 3 kinetic 2D/2.5D/3D scene pop-ins timed to emphasis points with English brollQuery keywords"
            )
        )
    )

    private val analysisResponseSchema = Schema.obj(
        properties = mapOf(
            "detectedLanguage" to Schema.string(description = "Primary spoken language detected: Tagalog, English, or Taglish"),
            "clips" to Schema.array(
                items = viralClipSchema,
                description = "Ranked list of detected viral short-form clips"
            )
        )
    )

    private val hookRegenSchema = Schema.obj(
        properties = mapOf(
            "hooks" to Schema.array(
                items = Schema.string(),
                description = "3 distinct viral hook banner options (3 to 7 words each)"
            )
        )
    )

    private fun buildGenerationConfig(level: ThinkingLevel, schema: Schema, maxTokens: Int) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = schema
        maxOutputTokens = maxTokens
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildGenerationConfig(ThinkingLevel.LOW, analysisResponseSchema, 8192)
        )
    }

    private val fallbackModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildGenerationConfig(ThinkingLevel.MINIMAL, analysisResponseSchema, 8192)
        )
    }

    private val hookRegenModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildGenerationConfig(ThinkingLevel.MINIMAL, hookRegenSchema, 1024)
        )
    }

    private val hookRegenFallbackModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildGenerationConfig(ThinkingLevel.LOW, hookRegenSchema, 1024)
        )
    }

    private val sceneDirectorSchema = Schema.obj(
        properties = mapOf(
            "sceneInserts" to Schema.array(
                items = sceneInsertSchema,
                description = "2 to 3 creative 2D, 2.5D parallax, or 3D perspective scene inserts timed to key moments"
            )
        )
    )

    private val sceneDirectorModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildGenerationConfig(ThinkingLevel.LOW, sceneDirectorSchema, 2048)
        )
    }

    private val sceneDirectorFallbackModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildGenerationConfig(ThinkingLevel.MINIMAL, sceneDirectorSchema, 2048)
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel = primaryModel,
        fallback: GenerativeModel = fallbackModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    suspend fun analyzeVideoForClips(
        payload: PreparedMediaPayload,
        config: ClipAnalysisConfig
    ): ClipAnalysisResult {
        val durationMs = payload.metadata.durationMs
        val effectiveMaxSec = config.maxDurationSec.coerceAtMost((durationMs / 1000L).toInt().coerceAtLeast(5))
        val effectiveMinSec = config.minDurationSec.coerceAtMost(effectiveMaxSec)

        val instruction = buildString {
            appendLine("You are an S-Tier TikTok and YouTube Shorts viral video editor and producer.")
            appendLine("Analyze this video carefully (speech, energy, pacing, visual action, punchlines, and emotional peaks).")
            appendLine("Source file: ${payload.metadata.displayName}")
            appendLine("Total video duration: $durationMs ms (${durationMs / 1000} seconds).")
            appendLine("Requirements:")
            appendLine("1. Auto-detect spoken language (Tagalog, English, or Taglish) and match that exact natural language in hookBannerText, captions, and social posts.")
            appendLine("2. Extract exactly ${config.clipCount} distinct high-retention viral clips (if video is very short, extract as many non-overlapping strong clips as fit cleanly).")
            appendLine("3. Keep each clip between $effectiveMinSec and $effectiveMaxSec seconds (unless total video is shorter than $effectiveMinSec seconds, then use the best full highlight).")
            appendLine("4. Every startTimeMs and endTimeMs MUST satisfy 0 <= startTimeMs < endTimeMs <= $durationMs.")
            appendLine("5. Generate crisp 3-to-5 word captionSegments timed tightly to speech (0 to clipDurationMs) with one emphasisWord per segment for karaoke word-by-word highlighting.")
            appendLine("6. Score hookScore, pacingScore, clarityScore, and viralScore honestly (70-99). Write an attention-grabbing top hookBannerText (3-7 words) and ready-to-post TikTok & YouTube Shorts copy.")
            appendLine("7. For EACH clip, direct 1 to 3 creative sceneInserts (using MODE_2D_POP, MODE_2_5D_PARALLAX, or MODE_3D_DEPTH) timed to peak punchlines or facts, with a punchy headline and 2-3 clean English brollQuery keywords suitable for Wikimedia Commons photo lookup.")
        }

        val promptContent = content {
            text(instruction)
            when (payload) {
                is PreparedMediaPayload.DirectMp4 -> {
                    inlineData(payload.mp4Bytes, "video/mp4")
                }
                is PreparedMediaPayload.AudioAndFrames -> {
                    payload.audioM4aBytes?.let { audio ->
                        text("Full extracted audio track from the MP4:")
                        inlineData(audio, "audio/mp4")
                    }
                    if (payload.frames.isNotEmpty()) {
                        text("Timestamped visual keyframes sampled across the MP4:")
                        payload.frames.forEach { frame ->
                            text("Frame at ${frame.timestampMs} ms (${frame.timestampMs / 1000}s):")
                            inlineData(frame.jpegBytes, "image/jpeg")
                        }
                    }
                }
            }
        }

        val jsonString = runWithFallback { model ->
            val buffer = StringBuilder()
            model.generateContentStream(promptContent).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }

        if (jsonString.isBlank()) {
            throw IllegalStateException("Gemini returned an empty response.")
        }

        return parseResponse(
            rawJson = jsonString,
            sourceDurationMs = durationMs,
            config = config
        )
    }

    suspend fun regenerateHooksForClip(
        clip: ViralClipEntity,
        language: String
    ): List<String> {
        val transcript = clip.parsedCaptions().joinToString(" ") { it.text }.take(400)
        val prompt = """
            Generate 3 high-CTR viral top hook banner variations (3 to 7 words each) for a TikTok / YouTube Shorts video.
            Spoken language: $language (match natural Tagalog/Taglish/English style).
            Clip title: ${clip.title}
            Current hook: ${clip.hookBannerText}
            Reason it's viral: ${clip.reason}
            Transcript snippet: $transcript
            Make one curiosity-gap hook, one bold statement hook, and one relatable punchline hook.
        """.trimIndent()

        val jsonString = runWithFallback(
            primary = hookRegenModel,
            fallback = hookRegenFallbackModel
        ) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }

        val root = JSONObject(jsonString)
        val arr = root.optJSONArray("hooks") ?: return emptyList()
        return (0 until arr.length())
            .map { arr.optString(it).trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(3)
    }

    suspend fun generateSceneInsertsForClip(
        clip: ViralClipEntity,
        language: String
    ): List<SceneInsertCue> {
        val clipDurationMs = clip.clipDurationMs
        val transcript = clip.parsedCaptions().joinToString(" | ") {
            "[${it.startOffsetMs}ms] ${it.text}"
        }.take(900)

        val prompt = """
            You are an elite short-form motion graphics director.
            Design 2 to 3 creative visual pop-in sceneInserts that snap into the video cleanly for a ${clipDurationMs}ms clip.
            Language: $language.
            Clip title: ${clip.title}
            Hook: ${clip.hookBannerText}
            Reason it goes viral: ${clip.reason}
            Timed transcript: $transcript

            Rules:
            - Mix MODE_2D_POP, MODE_2_5D_PARALLAX, and MODE_3D_DEPTH across cues so the pacing feels alive.
            - Set triggerOffsetMs between 700 and ${(clipDurationMs - 1800L).coerceAtLeast(1000L)}, spacing cues apart so they don't overlap.
            - Keep headline super short (2-4 words) in $language, sublabel 2-3 words.
            - Set brollQuery to 2-3 crisp English photo keywords (e.g. "basketball hoop", "espresso coffee cup", "rocket launch", "gold trophy") that match the spoken topic for Wikimedia Commons B-roll search.
        """.trimIndent()

        val jsonString = runWithFallback(
            primary = sceneDirectorModel,
            fallback = sceneDirectorFallbackModel
        ) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }

        val root = JSONObject(jsonString)
        return parseSceneInserts(
            rawArray = root.optJSONArray("sceneInserts"),
            clipDurationMs = clipDurationMs,
            clipSeed = clip.id.toInt()
        )
    }

    private fun parseSceneInserts(
        rawArray: org.json.JSONArray?,
        clipDurationMs: Long,
        clipSeed: Int
    ): List<SceneInsertCue> {
        if (rawArray == null) return emptyList()
        val maxTrigger = (clipDurationMs - 1400L).coerceAtLeast(600L)
        val cues = mutableListOf<SceneInsertCue>()
        for (idx in 0 until rawArray.length()) {
            val obj = rawArray.optJSONObject(idx) ?: continue
            val headline = obj.optString("headline").trim()
            if (headline.isEmpty()) continue
            val modeRaw = obj.optString("dimensionMode", SceneDimensionMode.MODE_2_5D_PARALLAX.name)
            val iconRaw = obj.optString("iconType", SceneIconType.SPARK.name)
            val triggerMs = obj.optLong("triggerOffsetMs", 1200L + idx * 3200L)
                .coerceIn(500L, maxTrigger)
            val durationMs = obj.optLong("durationMs", 2500L).coerceIn(1500L, 3800L)

            cues.add(
                SceneInsertCue(
                    id = "cue_${clipSeed}_${idx}_${System.currentTimeMillis()}",
                    triggerOffsetMs = triggerMs,
                    durationMs = durationMs,
                    dimensionMode = SceneDimensionMode.entries.firstOrNull { it.name == modeRaw }
                        ?: SceneDimensionMode.MODE_2_5D_PARALLAX,
                    headline = headline.take(36),
                    sublabel = obj.optString("sublabel", "").trim().take(28),
                    brollQuery = obj.optString("brollQuery", headline).trim().take(48),
                    iconType = SceneIconType.entries.firstOrNull { it.name == iconRaw }
                        ?: SceneIconType.SPARK,
                    placementX = 0.5f,
                    placementY = if (idx % 2 == 0) 0.28f else 0.32f
                )
            )
        }
        return cues.sortedBy { it.triggerOffsetMs }.take(4)
    }

    private fun parseResponse(
        rawJson: String,
        sourceDurationMs: Long,
        config: ClipAnalysisConfig
    ): ClipAnalysisResult {
        val root = JSONObject(rawJson)
        val detectedLanguage = root.optString("detectedLanguage", "Taglish")
            .ifBlank { "Taglish" }
        val clipsArray = root.optJSONArray("clips")
            ?: throw IllegalStateException("No clips array found in AI response.")

        val parsedClips = mutableListOf<ViralClipEntity>()
        val safeSourceDuration = sourceDurationMs.coerceAtLeast(2000L)

        for (i in 0 until clipsArray.length()) {
            val item = clipsArray.optJSONObject(i) ?: continue
            var startMs = item.optLong("startTimeMs", 0L).coerceIn(0L, safeSourceDuration - 1000L)
            var endMs = item.optLong("endTimeMs", safeSourceDuration)
                .coerceIn(startMs + 1000L, safeSourceDuration)

            if (endMs - startMs < 2000L && safeSourceDuration >= 3000L) {
                endMs = (startMs + 15_000L).coerceAtMost(safeSourceDuration)
                if (endMs - startMs < 2000L) {
                    startMs = (endMs - 3000L).coerceAtLeast(0L)
                }
            }

            val clipDuration = endMs - startMs
            val score = item.optInt("viralScore", 88).coerceIn(50, 99)
            val hookScore = item.optInt("hookScore", score).coerceIn(50, 99)
            val pacingScore = item.optInt("pacingScore", (score - 2).coerceAtLeast(60)).coerceIn(50, 99)
            val clarityScore = item.optInt("clarityScore", (score + 1).coerceAtMost(99)).coerceIn(50, 99)
            val tierLabel = item.optString("tierLabel").ifBlank {
                when {
                    score >= 90 -> "S-Tier"
                    score >= 80 -> "A-Tier"
                    else -> "B-Tier"
                }
            }

            val rawSegments = item.optJSONArray("captionSegments")
            val segments = mutableListOf<CaptionSegment>()
            if (rawSegments != null) {
                for (s in 0 until rawSegments.length()) {
                    val segObj = rawSegments.optJSONObject(s) ?: continue
                    val segStart = segObj.optLong("startOffsetMs", 0L)
                        .coerceIn(0L, clipDuration - 200L)
                    val segEnd = segObj.optLong("endOffsetMs", segStart + 1800L)
                        .coerceIn(segStart + 200L, clipDuration)
                    val segText = segObj.optString("text").trim()
                    if (segText.isNotEmpty()) {
                        segments.add(
                            CaptionSegment(
                                startOffsetMs = segStart,
                                endOffsetMs = segEnd,
                                text = segText,
                                emphasisWord = segObj.optString("emphasisWord", "")
                            )
                        )
                    }
                }
            }

            val sceneCues = parseSceneInserts(
                rawArray = item.optJSONArray("sceneInserts"),
                clipDurationMs = clipDuration,
                clipSeed = i
            )

            parsedClips.add(
                ViralClipEntity(
                    projectId = 0L,
                    title = item.optString("title", "Viral Moment #${i + 1}")
                        .ifBlank { "Viral Moment #${i + 1}" },
                    viralScore = score,
                    tierLabel = tierLabel,
                    hookScore = hookScore,
                    pacingScore = pacingScore,
                    clarityScore = clarityScore,
                    hookBannerText = item.optString("hookBannerText", "WATCH UNTIL THE END")
                        .ifBlank { "WATCH UNTIL THE END" },
                    reason = item.optString("reason", "High-retention hook and strong vocal energy."),
                    startTimeMs = startMs,
                    endTimeMs = endMs,
                    tiktokCaption = item.optString(
                        "tiktokCaption",
                        "Wait for the ending! #fyp #viral #shorts"
                    ),
                    youtubeTitle = item.optString("youtubeTitle", "Wait For This Moment #Shorts"),
                    youtubeHashtags = item.optString("youtubeHashtags", "#Shorts #Viral"),
                    captionStyle = config.defaultStyle.name,
                    framingMode = FramingMode.AUTO_FOLLOW.name,
                    captionPosition = CaptionPosition.BOTTOM.name,
                    karaokeMode = true,
                    punchZoomEnabled = config.punchZoomEnabled,
                    showHookBanner = true,
                    showCaptions = true,
                    voiceBoostEnabled = true,
                    playbackSpeed = 1.0f,
                    captionSegmentsJson = CaptionSegmentSerializer.toJson(segments),
                    sceneInsertsJson = SceneInsertSerializer.toJson(sceneCues),
                    showSceneInserts = true
                )
            )
        }

        if (parsedClips.isEmpty()) {
            throw IllegalStateException("AI did not detect any usable clips in this video.")
        }

        return ClipAnalysisResult(
            detectedLanguage = detectedLanguage,
            clips = parsedClips.sortedByDescending { it.viralScore }
        )
    }
}
