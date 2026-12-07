package com.example.ai

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import kotlin.coroutines.resume
import kotlin.math.min

private const val TAG = "MediaPrepHelper"
private const val DIRECT_MP4_MAX_BYTES = 15_500_000L
private const val AUDIO_TRACK_MAX_BYTES = 14_000_000L

data class VideoMetadataInfo(
    val uri: Uri,
    val displayName: String,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val fileSizeBytes: Long,
    val thumbnailPath: String?
)

data class TimestampedFrame(
    val timestampMs: Long,
    val jpegBytes: ByteArray
)

sealed interface PreparedMediaPayload {
    val metadata: VideoMetadataInfo

    data class DirectMp4(
        override val metadata: VideoMetadataInfo,
        val mp4Bytes: ByteArray
    ) : PreparedMediaPayload

    data class AudioAndFrames(
        override val metadata: VideoMetadataInfo,
        val audioM4aBytes: ByteArray?,
        val frames: List<TimestampedFrame>
    ) : PreparedMediaPayload
}

object MediaPrepHelper {

    suspend fun inspectVideo(context: Context, uri: Uri): VideoMetadataInfo =
        withContext(Dispatchers.IO) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Exception) {
                // Photo Picker URIs may not always support persistable permission; ignore safely.
            }

            var displayName = "video_${System.currentTimeMillis()}.mp4"
            var fileSizeBytes = 0L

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
                            displayName = it
                        }
                    }
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                        fileSizeBytes = cursor.getLong(sizeIdx)
                    }
                }
            }

            var durationMs = 0L
            var width = 1920
            var height = 1080
            var thumbnailPath: String? = null

            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, uri)
                durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull() ?: 0L
                val rawWidth = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                    ?.toIntOrNull() ?: 1920
                val rawHeight = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                    ?.toIntOrNull() ?: 1080
                val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                    ?.toIntOrNull() ?: 0
                if (rotation == 90 || rotation == 270) {
                    width = rawHeight
                    height = rawWidth
                } else {
                    width = rawWidth
                    height = rawHeight
                }

                val thumbTimeUs = if (durationMs > 2000L) 1_000_000L else 0L
                val rawBitmap = retriever.getFrameAtTime(
                    thumbTimeUs,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC
                )
                if (rawBitmap != null) {
                    thumbnailPath = saveThumbnailToFiles(context, rawBitmap)
                    rawBitmap.recycle()
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed inspecting metadata for $uri", e)
            } finally {
                try {
                    retriever.release()
                } catch (_: Exception) {
                }
            }

            if (fileSizeBytes <= 0L) {
                fileSizeBytes = estimateSize(context, uri)
            }

            VideoMetadataInfo(
                uri = uri,
                displayName = displayName,
                durationMs = durationMs.coerceAtLeast(1000L),
                width = width,
                height = height,
                fileSizeBytes = fileSizeBytes,
                thumbnailPath = thumbnailPath
            )
        }

    suspend fun preparePayloadForGemini(
        context: Context,
        metadata: VideoMetadataInfo
    ): PreparedMediaPayload {
        if (metadata.fileSizeBytes in 1L..DIRECT_MP4_MAX_BYTES) {
            val bytes = withContext(Dispatchers.IO) {
                context.contentResolver.openInputStream(metadata.uri)?.use { it.readBytes() }
            }
            if (bytes != null && bytes.size <= DIRECT_MP4_MAX_BYTES) {
                return PreparedMediaPayload.DirectMp4(metadata = metadata, mp4Bytes = bytes)
            }
        }

        val audioFile = File(context.cacheDir, "clipforge_audio_${System.currentTimeMillis()}.m4a")
        val audioBytes: ByteArray? = try {
            val extracted = withTimeoutOrNull(20_000L) {
                extractAudioTrack(context, metadata.uri, audioFile)
            } == true
            if (extracted && audioFile.exists() && audioFile.length() in 1L..AUDIO_TRACK_MAX_BYTES) {
                withContext(Dispatchers.IO) { audioFile.readBytes() }
            } else {
                null
            }
        } catch (e: Exception) {
            Log.w(TAG, "Audio extraction fallback skipped: ${e.message}")
            null
        } finally {
            audioFile.delete()
        }

        val frameCount = if (audioBytes != null) 8 else 14
        val frames = extractStoryboardFrames(context, metadata.uri, metadata.durationMs, frameCount)
        return PreparedMediaPayload.AudioAndFrames(
            metadata = metadata,
            audioM4aBytes = audioBytes,
            frames = frames
        )
    }

    suspend fun prepareFramesForOpenSourceLlm(
        context: Context,
        metadata: VideoMetadataInfo,
        count: Int = 5
    ): List<TimestampedFrame> = extractStoryboardFrames(
        context = context,
        uri = metadata.uri,
        durationMs = metadata.durationMs,
        count = count,
        maxWidth = 384,
        jpegQuality = 60
    )

    @OptIn(UnstableApi::class)
    private suspend fun extractAudioTrack(
        context: Context,
        uri: Uri,
        outputFile: File
    ): Boolean = withContext(Dispatchers.Main) {
        suspendCancellableCoroutine { continuation ->
            if (outputFile.exists()) outputFile.delete()
            val mediaItem = MediaItem.fromUri(uri)
            val editedMediaItem = EditedMediaItem.Builder(mediaItem)
                .setRemoveVideo(true)
                .build()

            val transformer = Transformer.Builder(context)
                .addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                        if (continuation.isActive) continuation.resume(true)
                    }

                    override fun onError(
                        composition: Composition,
                        exportResult: ExportResult,
                        exportException: ExportException
                    ) {
                        Log.w(TAG, "Audio extraction error", exportException)
                        if (continuation.isActive) continuation.resume(false)
                    }
                })
                .build()

            continuation.invokeOnCancellation {
                transformer.cancel()
            }

            try {
                transformer.start(editedMediaItem, outputFile.absolutePath)
            } catch (e: Exception) {
                Log.w(TAG, "Unable to start audio extraction", e)
                if (continuation.isActive) continuation.resume(false)
            }
        }
    }

    private suspend fun extractStoryboardFrames(
        context: Context,
        uri: Uri,
        durationMs: Long,
        count: Int,
        maxWidth: Int = 480,
        jpegQuality: Int = 70
    ): List<TimestampedFrame> = withContext(Dispatchers.IO) {
        val frames = mutableListOf<TimestampedFrame>()
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            val safeCount = count.coerceAtLeast(1)
            val stepMs = (durationMs / (safeCount + 1)).coerceAtLeast(500L)
            for (i in 1..safeCount) {
                val timestampMs = min(durationMs - 200L, stepMs * i).coerceAtLeast(0L)
                val bitmap = retriever.getFrameAtTime(
                    timestampMs * 1000L,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC
                ) ?: continue
                val scaled = scaleBitmapMaxWidth(bitmap, maxWidth)
                val stream = ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, jpegQuality, stream)
                if (scaled != bitmap) scaled.recycle()
                bitmap.recycle()
                frames.add(TimestampedFrame(timestampMs = timestampMs, jpegBytes = stream.toByteArray()))
            }
        } catch (e: Exception) {
            Log.w(TAG, "Storyboard frame extraction failed", e)
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
        frames
    }

    private fun saveThumbnailToFiles(context: Context, source: Bitmap): String? {
        return try {
            val dir = File(context.filesDir, "thumbnails").apply { mkdirs() }
            val outFile = File(dir, "thumb_${System.currentTimeMillis()}.jpg")
            val scaled = scaleBitmapMaxWidth(source, 540)
            FileOutputStream(outFile).use { fos ->
                scaled.compress(Bitmap.CompressFormat.JPEG, 82, fos)
            }
            if (scaled != source) scaled.recycle()
            outFile.absolutePath
        } catch (e: Exception) {
            Log.w(TAG, "Failed saving thumbnail", e)
            null
        }
    }

    private fun scaleBitmapMaxWidth(bitmap: Bitmap, maxWidth: Int): Bitmap {
        if (bitmap.width <= maxWidth) return bitmap
        val ratio = maxWidth.toFloat() / bitmap.width.toFloat()
        val targetHeight = (bitmap.height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, maxWidth, targetHeight, true)
    }

    private fun estimateSize(context: Context, uri: Uri): Long {
        return try {
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                afd.length.coerceAtLeast(0L)
            } ?: 0L
        } catch (_: Exception) {
            0L
        }
    }
}
