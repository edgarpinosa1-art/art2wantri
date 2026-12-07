package com.example.ai

import android.util.Base64
import android.util.Log
import com.example.data.local.SceneInsertCue
import com.example.data.local.ViralClipEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.roundToInt

private const val TAG = "OpenSourceLlmAnalyzer"
private const val POLLINATIONS_ENDPOINT = "https://text.pollinations.ai/openai"
private const val MLVOCA_ENDPOINT = "https://mlvoca.com/api/generate"
private const val HORDE_TEXT_ASYNC_ENDPOINT = "https://aihorde.net/api/v2/generate/text/async"
private const val HORDE_TEXT_STATUS_ENDPOINT = "https://aihorde.net/api/v2/generate/text/status/"
private const val HORDE_ANON_KEY = "0000000000"
private const val HORDE_CLIENT_AGENT = "ClipForgeAndroid:1.0:clipforge"
private const val POLLINATIONS_TIMEOUT_MS = 14_000L
private const val MLVOCA_TIMEOUT_MS = 20_000L
private const val HORDE_TEXT_TIMEOUT_MS = 50_000L

/**
 * Keyless open-source LLM video clipping & motion-director engine.
 * Fallback order:
 *   1. Pollinations OpenAI-compatible Vision & Open-Weight Text (fast-fails on 401/403 deprecation)
 *   2. AI Horde distributed open-source LLM workers (max_length=480 for anonymous worker compatibility + is_possible fast-fail)
 *   3. Mlvoca Ollama open-source endpoint (`deepseek-r1:1.5b`)
 */
class OpenSourceLlmAnalyzer {

    suspend fun analyzeVideoForClips(
        metadata: VideoMetadataInfo,
        frames: List<TimestampedFrame>,
        waveform: List<Float>,
        config: ClipAnalysisConfig
    ): ClipAnalysisResult {
        val durationMs = metadata.durationMs.coerceAtLeast(2000L)
        val effectiveMaxSec = config.maxDurationSec.coerceAtMost((durationMs / 1000L).toInt().coerceAtLeast(5))
        val effectiveMinSec = config.minDurationSec.coerceAtMost(effectiveMaxSec)

        val peakSummary = buildAudioPeakSummary(waveform, durationMs)
        val frameTimelineSummary = if (frames.isEmpty()) {
            "No keyframes decoded."
        } else {
            frames.joinToString(", ") { "${it.timestampMs}ms (${it.timestampMs / 1000}s)" }
        }

        val fullPrompt = buildAnalysisPrompt(
            metadata = metadata,
            durationMs = durationMs,
            minSec = effectiveMinSec,
            maxSec = effectiveMaxSec,
            clipCount = config.clipCount,
            peakSummary = peakSummary,
            frameTimelineSummary = frameTimelineSummary
        )
        // Compact prompt fits cleanly within AI Horde / Mlvoca 480-token output budgets
        val compactPrompt = buildCompactAnalysisPrompt(
            metadata = metadata,
            durationMs = durationMs,
            minSec = effectiveMinSec,
            maxSec = effectiveMaxSec,
            clipCount = config.clipCount.coerceAtMost(3),
            peakSummary = peakSummary
        )

        val errors = mutableListOf<String>()
        var pollinationsBlocked = false

        // Tier 1: Pollinations Vision (keyframes + audio energy peaks)
        if (frames.isNotEmpty()) {
            val visionResult = tryPollinationsVision(fullPrompt, frames)
            if (visionResult.isSuccess) {
                val raw = visionResult.getOrThrow()
                runCatching {
                    return ClipJsonParser.parseAnalysisResult(raw, durationMs, config)
                }.onFailure { parseErr ->
                    errors.add("Pollinations Vision parse: ${parseErr.localizedMessage}")
                }
            } else {
                val errMsg = visionResult.exceptionOrNull()?.localizedMessage.orEmpty()
                errors.add("Pollinations Vision: $errMsg")
                if (isAuthOrDeprecatedError(errMsg)) pollinationsBlocked = true
            }
        }

        // Tier 2: Pollinations Text (`mistral`, `openai`) unless legacy endpoint already rejected auth
        if (!pollinationsBlocked) {
            for (modelName in listOf("mistral", "openai")) {
                val textResult = tryPollinationsText(fullPrompt, model = modelName)
                if (textResult.isSuccess) {
                    val raw = textResult.getOrThrow()
                    val parsed = runCatching {
                        ClipJsonParser.parseAnalysisResult(raw, durationMs, config)
                    }
                    if (parsed.isSuccess) return parsed.getOrThrow()
                    errors.add("Pollinations ($modelName) parse: ${parsed.exceptionOrNull()?.localizedMessage}")
                } else {
                    val errMsg = textResult.exceptionOrNull()?.localizedMessage.orEmpty()
                    errors.add("Pollinations ($modelName): $errMsg")
                    if (isAuthOrDeprecatedError(errMsg)) break
                }
            }
        }

        // Tier 3: AI Horde distributed open-source LLM workers (safe 480 token output limit)
        val hordeResult = tryAiHordeText(compactPrompt, maxTokens = 480)
        if (hordeResult.isSuccess) {
            val raw = hordeResult.getOrThrow()
            val parsed = runCatching {
                ClipJsonParser.parseAnalysisResult(raw, durationMs, config)
            }
            if (parsed.isSuccess) return parsed.getOrThrow()
            errors.add("AI Horde JSON parse: ${parsed.exceptionOrNull()?.localizedMessage}")
        } else {
            errors.add("AI Horde: ${hordeResult.exceptionOrNull()?.localizedMessage}")
        }

        // Tier 4: Mlvoca free Ollama open-source gateway
        val mlvocaResult = tryMlvocaGenerate(compactPrompt)
        if (mlvocaResult.isSuccess) {
            val raw = mlvocaResult.getOrThrow()
            val parsed = runCatching {
                ClipJsonParser.parseAnalysisResult(raw, durationMs, config)
            }
            if (parsed.isSuccess) return parsed.getOrThrow()
            errors.add("Mlvoca JSON parse: ${parsed.exceptionOrNull()?.localizedMessage}")
        } else {
            errors.add("Mlvoca: ${mlvocaResult.exceptionOrNull()?.localizedMessage}")
        }

        throw IllegalStateException(
            "Free open-source LLM servers are currently busy or unreachable (${errors.take(2).joinToString("; ")})."
        )
    }

    suspend fun regenerateHooksForClip(
        clip: ViralClipEntity,
        language: String
    ): List<String> {
        val transcript = clip.parsedCaptions().joinToString(" ") { it.text }.take(400)
        val prompt = """
            Generate 3 high-CTR viral top hook banner variations (3 to 7 words each) for a TikTok / YouTube Shorts video.
            Spoken language: $language (natural Tagalog, English, or Taglish).
            Clip title: ${clip.title}
            Current hook: ${clip.hookBannerText}
            Reason it goes viral: ${clip.reason}
            Transcript snippet: $transcript
            Return ONLY strict JSON matching: {"hooks":["HOOK ONE","HOOK TWO","HOOK THREE"]}
        """.trimIndent()

        val raw = runTextPromptWithFallback(prompt, maxTokens = 260)
        return ClipJsonParser.parseHookSuggestions(raw)
    }

    suspend fun generateSceneInsertsForClip(
        clip: ViralClipEntity,
        language: String
    ): List<SceneInsertCue> {
        val clipDurationMs = clip.clipDurationMs
        val maxTrigger = (clipDurationMs - 1800L).coerceAtLeast(1000L)
        val transcript = clip.parsedCaptions().joinToString(" | ") {
            "[${it.startOffsetMs}ms] ${it.text}"
        }.take(650)

        val prompt = """
            Design 2 creative 2D/2.5D/3D kinetic sceneInserts for a ${clipDurationMs}ms short video.
            Language: $language. Title: ${clip.title}. Hook: ${clip.hookBannerText}.
            Transcript: $transcript
            Return ONLY valid JSON:
            {"sceneInserts":[{"triggerOffsetMs":1500,"durationMs":2400,"dimensionMode":"MODE_3D_DEPTH","headline":"2-4 WORD CALLOUT","sublabel":"CONTEXT TAG","brollQuery":"2 english photo keywords","iconType":"SPARK"}]}
            Rules:
            - dimensionMode: MODE_2D_POP, MODE_2_5D_PARALLAX, or MODE_3D_DEPTH.
            - iconType: ROCKET, TRENDING, LIGHTNING, TROPHY, SPARK, QUOTE, or STAT.
            - triggerOffsetMs: 700..$maxTrigger.
        """.trimIndent()

        val raw = runTextPromptWithFallback(prompt, maxTokens = 440)
        val root = JSONObject(ClipJsonParser.extractJsonObjectText(raw))
        return ClipJsonParser.parseSceneInserts(
            rawArray = root.optJSONArray("sceneInserts"),
            clipDurationMs = clipDurationMs,
            clipSeed = clip.id.toInt()
        )
    }

    private suspend fun runTextPromptWithFallback(prompt: String, maxTokens: Int): String {
        for (modelName in listOf("mistral", "openai")) {
            val res = tryPollinationsText(prompt, model = modelName)
            if (res.isSuccess && res.getOrThrow().contains("{")) {
                return res.getOrThrow()
            }
            if (isAuthOrDeprecatedError(res.exceptionOrNull()?.localizedMessage.orEmpty())) break
        }
        val hordeRes = tryAiHordeText(prompt, maxTokens = maxTokens.coerceAtMost(480))
        if (hordeRes.isSuccess && hordeRes.getOrThrow().contains("{")) {
            return hordeRes.getOrThrow()
        }
        val mlvocaRes = tryMlvocaGenerate(prompt)
        return mlvocaRes.getOrThrow()
    }

    private fun isAuthOrDeprecatedError(msg: String): Boolean {
        val lower = msg.lowercase()
        return "http 401" in lower || "http 402" in lower || "http 403" in lower || "deprecated" in lower
    }

    private suspend fun tryPollinationsVision(
        prompt: String,
        frames: List<TimestampedFrame>
    ): Result<String> {
        return try {
            val responseText = withTimeout(POLLINATIONS_TIMEOUT_MS) {
                withContext(Dispatchers.IO) {
                    val contentParts = JSONArray().apply {
                        put(JSONObject().put("type", "text").put("text", prompt))
                        frames.take(4).forEach { frame ->
                            val b64 = Base64.encodeToString(frame.jpegBytes, Base64.NO_WRAP)
                            put(
                                JSONObject()
                                    .put("type", "image_url")
                                    .put(
                                        "image_url",
                                        JSONObject().put("url", "data:image/jpeg;base64,$b64")
                                    )
                            )
                        }
                    }

                    val body = JSONObject().apply {
                        put("model", "openai")
                        put("messages", JSONArray().apply {
                            put(
                                JSONObject()
                                    .put("role", "system")
                                    .put("content", "You are ClipForge S-Tier Video Editor AI. Respond ONLY with valid raw JSON matching the schema.")
                            )
                            put(
                                JSONObject()
                                    .put("role", "user")
                                    .put("content", contentParts)
                            )
                        })
                        put("response_format", JSONObject().put("type", "json_object"))
                    }.toString()

                    postJson(POLLINATIONS_ENDPOINT, body, readTimeoutMs = 12_000)
                }
            }
            Result.success(extractOpenAiContent(responseText))
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Pollinations Vision timed out", e)
            Result.failure(e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Pollinations Vision failed: ${e.message}")
            Result.failure(e)
        }
    }

    private suspend fun tryPollinationsText(
        prompt: String,
        model: String
    ): Result<String> {
        return try {
            val responseText = withTimeout(POLLINATIONS_TIMEOUT_MS) {
                withContext(Dispatchers.IO) {
                    val body = JSONObject().apply {
                        put("model", model)
                        put("messages", JSONArray().apply {
                            put(
                                JSONObject()
                                    .put("role", "system")
                                    .put("content", "You are ClipForge S-Tier Video Editor AI. Output ONLY valid JSON without markdown or commentary.")
                            )
                            put(
                                JSONObject()
                                    .put("role", "user")
                                    .put("content", prompt)
                            )
                        })
                        put("response_format", JSONObject().put("type", "json_object"))
                    }.toString()

                    postJson(POLLINATIONS_ENDPOINT, body, readTimeoutMs = 12_000)
                }
            }
            Result.success(extractOpenAiContent(responseText))
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Pollinations Text ($model) timed out", e)
            Result.failure(e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Pollinations Text ($model) failed: ${e.message}")
            Result.failure(e)
        }
    }

    private suspend fun tryMlvocaGenerate(prompt: String): Result<String> {
        return try {
            val responseText = withTimeout(MLVOCA_TIMEOUT_MS) {
                withContext(Dispatchers.IO) {
                    val body = JSONObject().apply {
                        put("model", "deepseek-r1:1.5b")
                        put(
                            "prompt",
                            "Respond ONLY with valid JSON. No prose.\n$prompt"
                        )
                        put("stream", false)
                    }.toString()

                    val raw = postJson(MLVOCA_ENDPOINT, body, readTimeoutMs = 18_000)
                    JSONObject(raw).optString("response").ifBlank { raw }
                }
            }
            Result.success(responseText)
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Mlvoca timed out", e)
            Result.failure(e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Mlvoca failed: ${e.message}")
            Result.failure(e)
        }
    }

    private fun postJson(endpoint: String, jsonBody: String, readTimeoutMs: Int): String {
        val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 10_000
            readTimeout = readTimeoutMs
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", HORDE_CLIENT_AGENT)
        }
        return try {
            conn.outputStream.use { it.write(jsonBody.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                throw IllegalStateException("HTTP $code: ${text.take(140)}")
            }
            if (text.isBlank()) {
                throw IllegalStateException("Empty response from $endpoint")
            }
            text
        } finally {
            conn.disconnect()
        }
    }

    private fun extractOpenAiContent(rawBody: String): String {
        val trimmed = rawBody.trim()
        return try {
            val root = JSONObject(trimmed)
            val choices = root.optJSONArray("choices")
            if (choices != null && choices.length() > 0) {
                choices.optJSONObject(0)
                    ?.optJSONObject("message")
                    ?.optString("content")
                    ?.takeIf { it.isNotBlank() }
                    ?: trimmed
            } else {
                trimmed
            }
        } catch (_: Exception) {
            trimmed
        }
    }

    private suspend fun tryAiHordeText(
        prompt: String,
        maxTokens: Int
    ): Result<String> {
        return try {
            val generatedText = withTimeout(HORDE_TEXT_TIMEOUT_MS) {
                withContext(Dispatchers.IO) {
                    val formattedPrompt = buildString {
                        appendLine("### Instruction:")
                        appendLine("Output ONLY valid JSON matching the schema. Do not include commentary.")
                        appendLine("### Input:")
                        appendLine(prompt)
                        appendLine("### Response (JSON only):")
                    }

                    val payload = JSONObject().apply {
                        put("prompt", formattedPrompt)
                        put("params", JSONObject().apply {
                            put("max_length", maxTokens.coerceIn(128, 480))
                            put("max_context_length", 2048)
                            put("temperature", 0.3)
                            put("top_p", 0.9)
                        })
                    }.toString()

                    val postConn = (URL(HORDE_TEXT_ASYNC_ENDPOINT).openConnection() as HttpURLConnection).apply {
                        requestMethod = "POST"
                        doOutput = true
                        connectTimeout = 10_000
                        readTimeout = 15_000
                        setRequestProperty("Content-Type", "application/json")
                        setRequestProperty("Accept", "application/json")
                        setRequestProperty("apikey", HORDE_ANON_KEY)
                        setRequestProperty("Client-Agent", HORDE_CLIENT_AGENT)
                    }

                    val jobId = try {
                        postConn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
                        val code = postConn.responseCode
                        if (code !in 200..299) {
                            val err = postConn.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                            throw IllegalStateException("AI Horde rejected request (HTTP $code): ${err.take(120)}")
                        }
                        val resp = postConn.inputStream.bufferedReader().use { it.readText() }
                        JSONObject(resp).optString("id")
                            .ifBlank { throw IllegalStateException("AI Horde returned empty job ID.") }
                    } finally {
                        postConn.disconnect()
                    }

                    var output: String? = null
                    while (output == null) {
                        delay(2_000L)
                        val statusConn = (URL("$HORDE_TEXT_STATUS_ENDPOINT$jobId").openConnection() as HttpURLConnection).apply {
                            requestMethod = "GET"
                            connectTimeout = 10_000
                            readTimeout = 12_000
                            setRequestProperty("Accept", "application/json")
                            setRequestProperty("Client-Agent", HORDE_CLIENT_AGENT)
                        }
                        try {
                            val statusText = statusConn.inputStream.bufferedReader().use { it.readText() }
                            val statusObj = JSONObject(statusText)
                            if (statusObj.optBoolean("faulted", false) || !statusObj.optBoolean("is_possible", true)) {
                                throw IllegalStateException("No compatible AI Horde text worker available right now.")
                            }
                            if (statusObj.optBoolean("done", false)) {
                                val gens = statusObj.optJSONArray("generations")
                                output = gens?.optJSONObject(0)?.optString("text")
                                    ?.takeIf { it.isNotBlank() }
                                    ?: throw IllegalStateException("AI Horde completed with empty text.")
                            }
                        } finally {
                            statusConn.disconnect()
                        }
                    }
                    output
                }
            }
            Result.success(generatedText)
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "AI Horde Text timed out", e)
            Result.failure(e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "AI Horde Text failed: ${e.message}")
            Result.failure(e)
        }
    }

    private fun buildAudioPeakSummary(waveform: List<Float>, durationMs: Long): String {
        if (waveform.isEmpty()) return "Uniform loudness profile"
        val indexedPeaks = waveform.mapIndexed { idx, amp ->
            val windowCenterMs = ((idx + 0.5) / waveform.size.toDouble() * durationMs).toLong()
            windowCenterMs to (amp * 100f).roundToInt()
        }.sortedByDescending { it.second }.take(5)

        return indexedPeaks.joinToString(", ") { (ms, pct) ->
            "${ms}ms (${ms / 1000}s @ ${pct}% energy)"
        }
    }

    private fun buildAnalysisPrompt(
        metadata: VideoMetadataInfo,
        durationMs: Long,
        minSec: Int,
        maxSec: Int,
        clipCount: Int,
        peakSummary: String,
        frameTimelineSummary: String
    ): String = """
        You are an S-Tier TikTok and YouTube Shorts viral video producer.
        Inspect the attached video keyframes and audio energy telemetry from: "${metadata.displayName}".
        Total duration: $durationMs ms (${durationMs / 1000} seconds), resolution: ${metadata.width}x${metadata.height}.
        Top audio energy peaks: $peakSummary.
        Keyframe timestamps: $frameTimelineSummary.

        Task:
        Identify $clipCount distinct high-retention short-form clips centered on the strongest visual changes & audio energy peaks.
        Clip length target: $minSec to $maxSec seconds each (never exceed $durationMs ms).
        Infer natural Tagalog, English, or Taglish hooks & captions matching the video title and visual setting.

        Respond ONLY with valid raw JSON matching this exact structure:
        {
          "detectedLanguage": "Taglish",
          "clips": [
            {
              "title": "Short Clip Title",
              "viralScore": 93,
              "hookScore": 94,
              "pacingScore": 91,
              "clarityScore": 92,
              "tierLabel": "S-Tier",
              "hookBannerText": "3 TO 7 WORD HOOK",
              "reason": "Why this moment hooks viewers",
              "startTimeMs": 0,
              "endTimeMs": ${(maxSec * 1000L).coerceAtMost(durationMs)},
              "tiktokCaption": "Punchy caption with #fyp #viral #shorts",
              "youtubeTitle": "Punchy Shorts Title #Shorts",
              "youtubeHashtags": "#Shorts #Viral",
              "captionSegments": [
                {"startOffsetMs": 0, "endOffsetMs": 2200, "text": "Wait until you see", "emphasisWord": "see"}
              ],
              "sceneInserts": [
                {
                  "triggerOffsetMs": 1400,
                  "durationMs": 2400,
                  "dimensionMode": "MODE_3D_DEPTH",
                  "headline": "KEY MOMENT",
                  "sublabel": "MUST WATCH",
                  "brollQuery": "2 english photo keywords",
                  "iconType": "SPARK"
                }
              ]
            }
          ]
        }
    """.trimIndent()

    private fun buildCompactAnalysisPrompt(
        metadata: VideoMetadataInfo,
        durationMs: Long,
        minSec: Int,
        maxSec: Int,
        clipCount: Int,
        peakSummary: String
    ): String = """
        Video: "${metadata.displayName}", duration=${durationMs}ms, peaks=[$peakSummary].
        Return ONLY minified valid JSON with $clipCount viral clips ($minSec-${maxSec}s each, within 0..$durationMs ms) in natural Taglish/English:
        {"detectedLanguage":"Taglish","clips":[{"title":"Clip Title","viralScore":92,"hookBannerText":"BOLD HOOK TEXT","reason":"Why viral","startTimeMs":0,"endTimeMs":${(maxSec * 1000L).coerceAtMost(durationMs)},"tiktokCaption":"Caption #fyp #viral","youtubeTitle":"Title #Shorts","youtubeHashtags":"#Shorts","captionSegments":[{"startOffsetMs":0,"endOffsetMs":2500,"text":"Watch this part","emphasisWord":"Watch"}],"sceneInserts":[{"triggerOffsetMs":1400,"durationMs":2400,"dimensionMode":"MODE_3D_DEPTH","headline":"KEY MOMENT","sublabel":"HIGHLIGHT","brollQuery":"camera studio","iconType":"SPARK"}]}]}
    """.trimIndent()
}
