package com.example.ai

import com.example.data.local.CaptionPosition
import com.example.data.local.CaptionSegment
import com.example.data.local.CaptionSegmentSerializer
import com.example.data.local.FramingMode
import com.example.data.local.SceneDimensionMode
import com.example.data.local.SceneIconType
import com.example.data.local.SceneInsertCue
import com.example.data.local.SceneInsertSerializer
import com.example.data.local.ViralClipEntity
import org.json.JSONArray
import org.json.JSONObject

enum class AiEngineMode(
    val label: String,
    val shortLabel: String,
    val description: String
) {
    OFFLINE_ON_DEVICE(
        label = "Offline AI (Downloaded)",
        shortLabel = "Offline AI",
        description = "100% offline on-device open-source LLM (.task) — zero server, zero API key"
    ),
    OPEN_SOURCE_LLM(
        label = "Open-Source LLM (Free)",
        shortLabel = "Open-Source LLM",
        description = "Keyless open-source cloud chain (Pollinations, AI Horde, Mlvoca)"
    ),
    FIREBASE_GEMINI(
        label = "Gemini AI (Firebase)",
        shortLabel = "Gemini AI",
        description = "Multimodal MP4 + audio analysis via Firebase App Check & Gemini"
    )
}

object ClipJsonParser {

    private val THINK_BLOCK_REGEX = Regex("<think>[\\s\\S]*?</think>", RegexOption.IGNORE_CASE)
    private val TRAILING_COMMA_REGEX = Regex(",\\s*([}\\]])")

    /**
     * Pure-Kotlin balanced JSON extractor tailored for open-source LLMs:
     * strips <think> blocks, markdown code fences, and trailing commas,
     * and wraps top-level arrays into {"clips": [...]}.
     */
    fun extractJsonObjectText(raw: String): String {
        val withoutThink = THINK_BLOCK_REGEX.replace(raw, "")
        val cleaned = withoutThink.trim()
            .removePrefix("```json")
            .removePrefix("```JSON")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()

        val objStart = cleaned.indexOf('{')
        val arrStart = cleaned.indexOf('[')

        val rawExtracted = when {
            arrStart in 0 until objStart || (objStart < 0 && arrStart >= 0) -> {
                val balancedArr = extractBalanced(cleaned, arrStart, '[', ']')
                """{"clips":$balancedArr}"""
            }
            objStart >= 0 -> extractBalanced(cleaned, objStart, '{', '}')
            else -> cleaned
        }

        return TRAILING_COMMA_REGEX.replace(rawExtracted, "$1")
    }

    private fun extractBalanced(
        text: String,
        start: Int,
        openChar: Char,
        closeChar: Char
    ): String {
        var depth = 0
        var inString = false
        var escaped = false

        for (i in start until text.length) {
            val ch = text[i]
            if (escaped) {
                escaped = false
                continue
            }
            if (ch == '\\' && inString) {
                escaped = true
                continue
            }
            if (ch == '"') {
                inString = !inString
                continue
            }
            if (!inString) {
                if (ch == openChar) {
                    depth++
                } else if (ch == closeChar) {
                    depth--
                    if (depth == 0) {
                        return text.substring(start, i + 1)
                    }
                }
            }
        }
        return text.substring(start)
    }

    fun normalizeTimestampToMs(rawValue: Double, sourceDurationMs: Long): Long {
        if (rawValue.isNaN() || rawValue < 0.0) return 0L
        // Smaller open-source models frequently emit seconds (e.g. 12.5 or 45) instead of ms
        val inMs = if (sourceDurationMs >= 5_000L && rawValue <= 600.0 && rawValue > 0.0) {
            (rawValue * 1000.0).toLong()
        } else {
            rawValue.toLong()
        }
        return inMs.coerceIn(0L, sourceDurationMs)
    }

    fun parseSceneInserts(
        rawArray: JSONArray?,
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

    fun parseAnalysisResult(
        rawJson: String,
        sourceDurationMs: Long,
        config: ClipAnalysisConfig
    ): ClipAnalysisResult {
        val jsonPayload = extractJsonObjectText(rawJson)
        val root = JSONObject(jsonPayload)
        val detectedLanguage = root.optString("detectedLanguage", "Taglish")
            .ifBlank { "Taglish" }
        val clipsArray = root.optJSONArray("clips")
            ?: throw IllegalStateException("No clips array found in AI response.")

        val parsedClips = mutableListOf<ViralClipEntity>()
        val safeSourceDuration = sourceDurationMs.coerceAtLeast(2000L)

        for (i in 0 until clipsArray.length()) {
            val item = clipsArray.optJSONObject(i) ?: continue
            val rawStart = readDoubleField(item, "startTimeMs", "startMs", "start_time_ms", "start", default = 0.0)
            val rawEnd = readDoubleField(
                item,
                "endTimeMs",
                "endMs",
                "end_time_ms",
                "end",
                default = safeSourceDuration.toDouble()
            )
            var startMs = normalizeTimestampToMs(rawStart, safeSourceDuration - 1000L)
            var endMs = normalizeTimestampToMs(rawEnd, safeSourceDuration)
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
                        .coerceIn(0L, (clipDuration - 200L).coerceAtLeast(0L))
                    val segEnd = segObj.optLong("endOffsetMs", segStart + 1800L)
                        .coerceIn((segStart + 200L).coerceAtMost(clipDuration), clipDuration)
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

    private fun readDoubleField(obj: JSONObject, vararg keys: String, default: Double): Double {
        for (key in keys) {
            if (obj.has(key) && !obj.isNull(key)) {
                val parsed = obj.optDouble(key, Double.NaN)
                if (!parsed.isNaN()) return parsed
            }
        }
        return default
    }

    fun parseHookSuggestions(rawJson: String): List<String> {
        val root = JSONObject(extractJsonObjectText(rawJson))
        val arr = root.optJSONArray("hooks") ?: return emptyList()
        return (0 until arr.length())
            .map { arr.optString(it).trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(3)
    }
}
