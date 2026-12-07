package com.example.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.generationConfig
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
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.max

private const val TAG = "BrollMediaRepository"
private const val IMAGE_GEN_TIMEOUT_MS = 60_000L
private const val HORDE_TIMEOUT_MS = 65_000L
private const val BROLL_USER_AGENT = "ClipForgeAndroid/1.0 (https://commons.wikimedia.org)"
private const val HORDE_ANON_KEY = "0000000000"
private const val HORDE_CLIENT_AGENT = "ClipForgeAndroid:1.0:clipforge"

data class BrollSearchResult(
    val id: String,
    val title: String,
    val previewUrl: String,
    val attribution: String,
    val sourcePlatform: String = "Wikimedia Commons"
)

data class CachedBrollMedia(
    val localPath: String,
    val attribution: String
)

class BrollMediaRepository(private val context: Context) {

    private val aiImageModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-nano-banana-2.1",
            generationConfig = generationConfig {
                responseModalities = listOf(ResponseModality.IMAGE)
            }
        )
    }

    private fun brollDir(): File = File(context.filesDir, "broll").apply { mkdirs() }

    suspend fun searchWikimediaCommons(
        query: String,
        limit: Int = 8
    ): List<BrollSearchResult> = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim().ifBlank { return@withContext emptyList() }
        val encoded = URLEncoder.encode(cleanQuery, "UTF-8")
        val endpoint = "https://commons.wikimedia.org/w/api.php" +
            "?action=query" +
            "&generator=search" +
            "&gsrnamespace=6" +
            "&gsrsearch=$encoded" +
            "&gsrlimit=$limit" +
            "&prop=imageinfo" +
            "&iiprop=url|mime|extmetadata" +
            "&iiurlwidth=640" +
            "&format=json"

        val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10_000
            readTimeout = 12_000
            setRequestProperty("User-Agent", BROLL_USER_AGENT)
            setRequestProperty("Accept", "application/json")
        }

        try {
            val code = connection.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("Wikimedia Commons returned HTTP $code")
            }
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            val root = JSONObject(body)
            val pages = root.optJSONObject("query")?.optJSONObject("pages")
                ?: return@withContext emptyList()

            val results = mutableListOf<Pair<Int, BrollSearchResult>>()
            val keys = pages.keys()
            while (keys.hasNext()) {
                val pageKey = keys.next()
                val pageObj = pages.optJSONObject(pageKey) ?: continue
                val infoArray = pageObj.optJSONArray("imageinfo") ?: continue
                val info = infoArray.optJSONObject(0) ?: continue
                val mime = info.optString("mime", "").lowercase()
                if (mime != "image/jpeg" && mime != "image/png" && mime != "image/webp") {
                    continue
                }
                val previewUrl = info.optString("thumburl")
                    .ifBlank { info.optString("url") }
                    .trim()
                if (previewUrl.isBlank()) continue

                val rawTitle = pageObj.optString("title", "")
                    .removePrefix("File:")
                    .substringBeforeLast('.')
                    .replace('_', ' ')
                    .trim()

                val extMeta = info.optJSONObject("extmetadata")
                val license = extMeta?.optJSONObject("LicenseShortName")
                    ?.optString("value")
                    ?.stripHtmlTags()
                    ?.take(28)
                    .orEmpty()
                val artist = extMeta?.optJSONObject("Artist")
                    ?.optString("value")
                    ?.stripHtmlTags()
                    ?.take(36)
                    .orEmpty()

                val attribution = listOfNotNull(
                    "Wikimedia Commons",
                    artist.takeIf { it.isNotBlank() },
                    license.takeIf { it.isNotBlank() }
                ).joinToString(" • ")

                val orderIdx = pageObj.optInt("index", 999)
                results.add(
                    orderIdx to BrollSearchResult(
                        id = pageKey,
                        title = rawTitle.ifBlank { cleanQuery },
                        previewUrl = previewUrl,
                        attribution = attribution
                    )
                )
            }
            results.sortedBy { it.first }.map { it.second }
        } finally {
            connection.disconnect()
        }
    }

    suspend fun downloadBrollToCache(
        result: BrollSearchResult,
        cueId: String
    ): CachedBrollMedia = withContext(Dispatchers.IO) {
        val connection = (URL(result.previewUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10_000
            readTimeout = 15_000
            setRequestProperty("User-Agent", BROLL_USER_AGENT)
        }
        try {
            val code = connection.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("Failed downloading B-roll image (HTTP $code)")
            }
            val bytes = connection.inputStream.use { input ->
                val out = ByteArrayOutputStream()
                input.copyTo(out)
                out.toByteArray()
            }
            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                ?: throw IllegalStateException("Downloaded media could not be decoded as an image.")

            val file = saveScaledBitmap(bitmap = bitmap, cueId = cueId, preserveAlpha = result.previewUrl.endsWith(".png", ignoreCase = true))
            CachedBrollMedia(
                localPath = file.absolutePath,
                attribution = result.attribution
            )
        } finally {
            connection.disconnect()
        }
    }

    suspend fun importGalleryImageForCue(
        uri: Uri,
        cueId: String
    ): CachedBrollMedia = withContext(Dispatchers.IO) {
        val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
            val out = ByteArrayOutputStream()
            input.copyTo(out)
            out.toByteArray()
        } ?: throw IllegalStateException("Unable to read selected photo.")

        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            ?: throw IllegalStateException("Selected file is not a supported image.")

        val file = saveScaledBitmap(bitmap = bitmap, cueId = cueId, preserveAlpha = true)
        CachedBrollMedia(
            localPath = file.absolutePath,
            attribution = "Gallery Photo"
        )
    }

    suspend fun generateAiBrollVisual(
        headline: String,
        brollQuery: String,
        cueId: String
    ): CachedBrollMedia {
        val subject = brollQuery.ifBlank { headline }.trim()
        val prompt = buildString {
            append("Create a crisp, vibrant 3D isometric stylized editorial graphic visual for a vertical short-form video overlay about: ")
            append(subject)
            append(". Context headline: ")
            append(headline)
            append(". High contrast, dramatic studio lighting, clean dark obsidian gradient backdrop, punchy lime and cyan accent rim light, no cluttered small text.")
        }

        val geminiError: Exception? = if (FirebaseRuntimeStatus.isFirebaseAiUsableOnThisDevice(context)) {
            try {
                val response = withTimeout(IMAGE_GEN_TIMEOUT_MS) {
                    aiImageModel.generateContent(prompt)
                }
                val imagePart = response.inlineDataParts.firstOrNull()
                    ?: throw IllegalStateException("Gemini did not return an image for this prompt.")
                val bytes = imagePart.inlineData
                val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    ?: throw IllegalStateException("Generated AI image bytes could not be decoded.")
                val file = withContext(Dispatchers.IO) {
                    saveScaledBitmap(bitmap = bitmap, cueId = cueId, preserveAlpha = false)
                }
                return CachedBrollMedia(
                    localPath = file.absolutePath,
                    attribution = "Gemini AI Visual"
                )
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                Log.w(TAG, "Gemini image generation timed out, trying AI Horde fallback", e)
                IllegalStateException("Gemini image generation timed out")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Gemini image generation unavailable, trying AI Horde open-source fallback", e)
                e
            }
        } else {
            Log.i(TAG, "Firebase AI not initialized/attested on this device; routing AI Visual directly to AI Horde.")
            IllegalStateException("Firebase AI unavailable on sideloaded build")
        }

        // Real open-source fallback: AI Horde (aihorde.net) public Stable Diffusion workers
        return try {
            withTimeout(HORDE_TIMEOUT_MS) {
                generateAiHordeVisual(
                    prompt = "3D isometric stylized editorial graphic, $subject, dramatic studio lighting, dark background, vibrant lime cyan rim light, clean composition",
                    cueId = cueId
                )
            }
        } catch (hordeTimeout: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            throw IllegalStateException("AI Horde workers timed out while queued. Try again or use Fetch B-Roll.")
        } catch (hordeError: CancellationException) {
            throw hordeError
        } catch (hordeError: Exception) {
            Log.e(TAG, "Both Gemini and AI Horde image generation failed", hordeError)
            throw IllegalStateException(
                "Gemini (${geminiError?.localizedMessage ?: "unavailable"}) & AI Horde (${hordeError.localizedMessage ?: "busy/offline"}) failed."
            )
        }
    }

    private suspend fun generateAiHordeVisual(
        prompt: String,
        cueId: String
    ): CachedBrollMedia = withContext(Dispatchers.IO) {
            val payload = JSONObject().apply {
                put("prompt", prompt)
                put("nsfw", false)
                put("censor_nsfw", true)
                put("r2", true)
                put("params", JSONObject().apply {
                    put("sampler_name", "k_euler_a")
                    put("width", 512)
                    put("height", 512)
                    put("steps", 18)
                    put("n", 1)
                })
                put("models", JSONArray().apply {
                    put("stable_diffusion")
                    put("Deliberate")
                })
            }.toString()

            val postConn = (URL("https://aihorde.net/api/v2/generate/async").openConnection() as HttpURLConnection).apply {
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
                    throw IllegalStateException("AI Horde rejected request (HTTP $code)")
                }
                val respText = postConn.inputStream.bufferedReader().use { it.readText() }
                JSONObject(respText).optString("id")
                    .ifBlank { throw IllegalStateException("AI Horde did not return a job id.") }
            } finally {
                postConn.disconnect()
            }

            // Poll AI Horde status until complete
            var done = false
            while (!done) {
                delay(2_200L)
                val checkConn = (URL("https://aihorde.net/api/v2/generate/check/$jobId").openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 8_000
                    readTimeout = 10_000
                    setRequestProperty("Client-Agent", HORDE_CLIENT_AGENT)
                }
                try {
                    val checkText = checkConn.inputStream.bufferedReader().use { it.readText() }
                    val checkObj = JSONObject(checkText)
                    if (checkObj.optBoolean("faulted", false) || !checkObj.optBoolean("is_possible", true)) {
                        throw IllegalStateException("AI Horde worker could not complete generation.")
                    }
                    done = checkObj.optBoolean("done", false)
                } finally {
                    checkConn.disconnect()
                }
            }

            val statusConn = (URL("https://aihorde.net/api/v2/generate/status/$jobId").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 15_000
                setRequestProperty("Client-Agent", HORDE_CLIENT_AGENT)
            }
            val imgUrlOrData = try {
                val statusText = statusConn.inputStream.bufferedReader().use { it.readText() }
                val gens = JSONObject(statusText).optJSONArray("generations")
                val firstGen = gens?.optJSONObject(0)
                    ?: throw IllegalStateException("AI Horde returned zero generated images.")
                firstGen.optString("img")
                    .ifBlank { throw IllegalStateException("AI Horde generation contained empty image payload.") }
            } finally {
                statusConn.disconnect()
            }

            val imageBytes = if (imgUrlOrData.startsWith("http")) {
                val imgConn = (URL(imgUrlOrData).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 10_000
                    readTimeout = 15_000
                }
                try {
                    imgConn.inputStream.use { input ->
                        val out = ByteArrayOutputStream()
                        input.copyTo(out)
                        out.toByteArray()
                    }
                } finally {
                    imgConn.disconnect()
                }
            } else {
                android.util.Base64.decode(imgUrlOrData, android.util.Base64.DEFAULT)
            }

            val bitmap = BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size)
                ?: throw IllegalStateException("Unable to decode AI Horde image output.")
            val file = saveScaledBitmap(bitmap = bitmap, cueId = cueId, preserveAlpha = false)
            CachedBrollMedia(
                localPath = file.absolutePath,
                attribution = "AI Horde (Open Source)"
            )
    }

    private fun saveScaledBitmap(
        bitmap: Bitmap,
        cueId: String,
        preserveAlpha: Boolean
    ): File {
        val maxSide = 720
        val largest = max(bitmap.width, bitmap.height).coerceAtLeast(1)
        val scaled = if (largest > maxSide) {
            val ratio = maxSide.toFloat() / largest.toFloat()
            Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width * ratio).toInt().coerceAtLeast(1),
                (bitmap.height * ratio).toInt().coerceAtLeast(1),
                true
            )
        } else {
            bitmap
        }

        val safeId = cueId.replace(Regex("[^a-zA-Z0-9_-]"), "_")
        val ext = if (preserveAlpha) "png" else "jpg"
        val outFile = File(brollDir(), "broll_${safeId}_${System.currentTimeMillis()}.$ext")
        FileOutputStream(outFile).use { stream ->
            val format = if (preserveAlpha) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
            scaled.compress(format, 90, stream)
        }
        if (scaled !== bitmap) scaled.recycle()
        bitmap.recycle()
        return outFile
    }

    private fun String.stripHtmlTags(): String =
        replace(Regex("<[^>]*>"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
}
