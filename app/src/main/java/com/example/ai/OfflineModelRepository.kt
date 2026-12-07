package com.example.ai

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

private const val TAG = "OfflineModelRepository"
private const val PREFS_NAME = "clipforge_offline_llm"
private const val KEY_ACTIVE_FILE = "active_model_filename"
private const val MIN_VALID_MODEL_BYTES = 10_000_000L // 10 MB sanity guard against HTML error pages

data class DownloadableLlmModel(
    val id: String,
    val name: String,
    val subtitle: String,
    val sizeLabel: String,
    val fileName: String,
    val downloadUrl: String
)

data class InstalledOfflineModel(
    val id: String,
    val name: String,
    val fileName: String,
    val filePath: String,
    val fileSizeBytes: Long
)

sealed interface ModelDownloadState {
    data object Idle : ModelDownloadState
    data class Downloading(
        val modelId: String,
        val modelName: String,
        val downloadedBytes: Long,
        val totalBytes: Long,
        val progressFraction: Float
    ) : ModelDownloadState
    data class Error(val message: String) : ModelDownloadState
}

object OfflineModelCatalog {
    val models: List<DownloadableLlmModel> = listOf(
        DownloadableLlmModel(
            id = "qwen25_1_5b",
            name = "Qwen 2.5 1.5B Instruct",
            subtitle = "Fastest JSON output, Taglish/English viral hooks & scene cues (Apache 2.0)",
            sizeLabel = "~1.6 GB",
            fileName = "Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv1280.task",
            downloadUrl = "https://huggingface.co/litert-community/Qwen2.5-1.5B-Instruct/resolve/main/Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv1280.task"
        ),
        DownloadableLlmModel(
            id = "deepseek_r1_1_5b",
            name = "DeepSeek-R1 Qwen 1.5B",
            subtitle = "Creative viral storytelling & reasoning on-device (MIT License)",
            sizeLabel = "~1.6 GB",
            fileName = "deepseek_q8_ekv1280.task",
            downloadUrl = "https://huggingface.co/litert-community/DeepSeek-R1-Distill-Qwen-1.5B/resolve/main/deepseek_q8_ekv1280.task"
        )
    )
}

class OfflineModelRepository(private val context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun modelsDir(): File = File(context.filesDir, "offline_models").apply { mkdirs() }

    fun listInstalledModels(): List<InstalledOfflineModel> {
        val dir = modelsDir()
        val files = dir.listFiles { file ->
            file.isFile &&
                !file.name.endsWith(".part") &&
                file.length() >= MIN_VALID_MODEL_BYTES
        } ?: return emptyList()

        return files.sortedByDescending { it.lastModified() }.map { file ->
            val catalogMatch = OfflineModelCatalog.models.firstOrNull { it.fileName == file.name }
            InstalledOfflineModel(
                id = catalogMatch?.id ?: "custom_${file.name}",
                name = catalogMatch?.name ?: file.name.substringBeforeLast('.'),
                fileName = file.name,
                filePath = file.absolutePath,
                fileSizeBytes = file.length()
            )
        }
    }

    fun getActiveModel(): InstalledOfflineModel? {
        val installed = listInstalledModels()
        if (installed.isEmpty()) return null
        val savedName = prefs.getString(KEY_ACTIVE_FILE, null)
        return installed.firstOrNull { it.fileName == savedName } ?: installed.first()
    }

    fun setActiveModel(fileName: String) {
        prefs.edit().putString(KEY_ACTIVE_FILE, fileName).apply()
    }

    fun isModelInstalled(fileName: String): Boolean {
        val file = File(modelsDir(), fileName)
        return file.exists() && file.length() >= MIN_VALID_MODEL_BYTES
    }

    fun deleteModel(fileName: String) {
        File(modelsDir(), fileName).delete()
        File(modelsDir(), "$fileName.part").delete()
        if (prefs.getString(KEY_ACTIVE_FILE, null) == fileName) {
            val next = listInstalledModels().firstOrNull()?.fileName
            prefs.edit().putString(KEY_ACTIVE_FILE, next).apply()
        }
    }

    suspend fun downloadModel(
        model: DownloadableLlmModel,
        onProgress: (downloadedBytes: Long, totalBytes: Long, fraction: Float) -> Unit
    ): InstalledOfflineModel = withContext(Dispatchers.IO) {
        val dir = modelsDir()
        val destFile = File(dir, model.fileName)
        if (destFile.exists() && destFile.length() >= MIN_VALID_MODEL_BYTES) {
            setActiveModel(model.fileName)
            return@withContext InstalledOfflineModel(
                id = model.id,
                name = model.name,
                fileName = model.fileName,
                filePath = destFile.absolutePath,
                fileSizeBytes = destFile.length()
            )
        }

        val tempFile = File(dir, "${model.fileName}.part")
        if (tempFile.exists()) tempFile.delete()

        val conn = openFollowingRedirects(model.downloadUrl)
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("Download server returned HTTP $code for ${model.name}.")
            }

            val totalBytes = conn.contentLengthLong.coerceAtLeast(0L)
            var downloadedBytes = 0L
            var lastNotifyBytes = 0L

            onProgress(0L, totalBytes, 0f)

            conn.inputStream.use { input ->
                FileOutputStream(tempFile).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        downloadedBytes += read
                        if (downloadedBytes - lastNotifyBytes >= 256 * 1024L || read == 0) {
                            lastNotifyBytes = downloadedBytes
                            val frac = if (totalBytes > 0L) {
                                (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 0.99f)
                            } else {
                                0f
                            }
                            onProgress(downloadedBytes, totalBytes, frac)
                        }
                    }
                    output.flush()
                }
            }

            if (downloadedBytes < MIN_VALID_MODEL_BYTES) {
                tempFile.delete()
                throw IllegalStateException("Downloaded file was too small (${downloadedBytes / 1024} KB). Verify network connection.")
            }

            if (destFile.exists()) destFile.delete()
            if (!tempFile.renameTo(destFile)) {
                tempFile.copyTo(destFile, overwrite = true)
                tempFile.delete()
            }

            onProgress(downloadedBytes, downloadedBytes, 1f)
            setActiveModel(model.fileName)

            InstalledOfflineModel(
                id = model.id,
                name = model.name,
                fileName = model.fileName,
                filePath = destFile.absolutePath,
                fileSizeBytes = destFile.length()
            )
        } catch (e: CancellationException) {
            tempFile.delete()
            throw e
        } catch (e: Exception) {
            tempFile.delete()
            Log.e(TAG, "Offline model download failed for ${model.name}", e)
            throw e
        } finally {
            conn.disconnect()
        }
    }

    suspend fun importLocalModelUri(
        uri: Uri,
        onProgress: (downloadedBytes: Long, totalBytes: Long, fraction: Float) -> Unit
    ): InstalledOfflineModel = withContext(Dispatchers.IO) {
        var displayName = "imported_llm_${System.currentTimeMillis()}.task"
        var totalSize = 0L

        context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
            null,
            null,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameIdx >= 0) {
                    cursor.getString(nameIdx)?.takeIf { it.isNotBlank() }?.let {
                        displayName = it.replace(Regex("[^a-zA-Z0-9._-]"), "_")
                    }
                }
                if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                    totalSize = cursor.getLong(sizeIdx).coerceAtLeast(0L)
                }
            }
        }

        if (!displayName.endsWith(".task", ignoreCase = true) &&
            !displayName.endsWith(".bin", ignoreCase = true) &&
            !displayName.endsWith(".litertlm", ignoreCase = true)
        ) {
            displayName = "$displayName.task"
        }

        val dir = modelsDir()
        val destFile = File(dir, displayName)
        val tempFile = File(dir, "$displayName.part")
        if (tempFile.exists()) tempFile.delete()

        try {
            var copied = 0L
            var lastNotify = 0L
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(tempFile).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        copied += read
                        if (copied - lastNotify >= 512 * 1024L) {
                            lastNotify = copied
                            val frac = if (totalSize > 0L) (copied.toFloat() / totalSize).coerceIn(0f, 0.99f) else 0f
                            onProgress(copied, totalSize, frac)
                        }
                    }
                    output.flush()
                }
            } ?: throw IllegalStateException("Unable to read selected model file.")

            if (copied < MIN_VALID_MODEL_BYTES) {
                tempFile.delete()
                throw IllegalStateException("Selected file is too small to be a valid MediaPipe .task/.bin LLM model.")
            }

            if (destFile.exists()) destFile.delete()
            if (!tempFile.renameTo(destFile)) {
                tempFile.copyTo(destFile, overwrite = true)
                tempFile.delete()
            }

            onProgress(copied, copied, 1f)
            setActiveModel(displayName)

            InstalledOfflineModel(
                id = "custom_$displayName",
                name = displayName.substringBeforeLast('.'),
                fileName = displayName,
                filePath = destFile.absolutePath,
                fileSizeBytes = destFile.length()
            )
        } catch (e: CancellationException) {
            tempFile.delete()
            throw e
        } catch (e: Exception) {
            tempFile.delete()
            throw e
        }
    }

    private fun openFollowingRedirects(startUrl: String, maxHops: Int = 6): HttpURLConnection {
        var currentUrl = startUrl
        repeat(maxHops) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = 15_000
                readTimeout = 30_000
                setRequestProperty("User-Agent", "ClipForgeAndroid/1.0")
            }
            val code = conn.responseCode
            if (code == HttpURLConnection.HTTP_MOVED_PERM ||
                code == HttpURLConnection.HTTP_MOVED_TEMP ||
                code == HttpURLConnection.HTTP_SEE_OTHER ||
                code == 307 ||
                code == 308
            ) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) {
                    throw IllegalStateException("Redirect missing Location header.")
                }
                currentUrl = URL(URL(currentUrl), location).toString()
            } else {
                return conn
            }
        }
        throw IllegalStateException("Too many redirects while downloading offline model.")
    }
}
