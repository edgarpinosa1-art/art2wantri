package com.example.media

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.OverlaySettings
import androidx.media3.common.VideoCompositorSettings
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.ChannelMixingAudioProcessor
import androidx.media3.common.audio.ChannelMixingMatrix
import androidx.media3.common.audio.SpeedProvider
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.MatrixTransformation
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.effect.StaticOverlaySettings
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import com.example.data.local.CaptionSegment
import com.example.data.local.FramingMode
import com.example.data.local.SceneInsertCue
import com.example.data.local.ViralClipEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private const val TAG = "Media3ClipExporter"

data class ExportedMediaResult(
    val galleryUri: Uri,
    val fileSizeBytes: Long,
    val resolutionLabel: String
)

class Media3ClipExporter(private val context: Context) {

    @OptIn(UnstableApi::class)
    suspend fun exportClipToGallery(
        sourceUri: Uri,
        sourceWidth: Int,
        sourceHeight: Int,
        clip: ViralClipEntity,
        onProgress: (Int) -> Unit
    ): ExportedMediaResult {
        val tempFile = File(
            context.cacheDir,
            "clipforge_export_${clip.id}_${System.currentTimeMillis()}.mp4"
        )
        if (tempFile.exists()) tempFile.delete()

        try {
            runTransformer(
                sourceUri = sourceUri,
                sourceWidth = sourceWidth,
                sourceHeight = sourceHeight,
                clip = clip,
                outputPath = tempFile.absolutePath,
                onProgress = onProgress
            )

            val savedUri = saveFileToGallery(
                tempFile = tempFile,
                fileName = buildSafeFileName(clip.title)
            )
            val fileSize = tempFile.length().coerceAtLeast(1L)
            onProgress(100)
            return ExportedMediaResult(
                galleryUri = savedUri,
                fileSizeBytes = fileSize,
                resolutionLabel = "1080×1920 (9:16)"
            )
        } finally {
            tempFile.delete()
        }
    }

    @OptIn(UnstableApi::class)
    private suspend fun runTransformer(
        sourceUri: Uri,
        sourceWidth: Int,
        sourceHeight: Int,
        clip: ViralClipEntity,
        outputPath: String,
        onProgress: (Int) -> Unit
    ) = withContext(Dispatchers.Main) {
        val composition = buildComposition(
            sourceUri = sourceUri,
            sourceWidth = sourceWidth,
            sourceHeight = sourceHeight,
            clip = clip
        )

        suspendCancellableCoroutine { continuation ->
            val mainHandler = Handler(Looper.getMainLooper())
            val progressHolder = ProgressHolder()
            var transformerRef: Transformer? = null

            val progressRunnable = object : Runnable {
                override fun run() {
                    val t = transformerRef ?: return
                    val state = t.getProgress(progressHolder)
                    if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                        onProgress(progressHolder.progress.coerceIn(0, 99))
                    }
                    if (state != Transformer.PROGRESS_STATE_NOT_STARTED && continuation.isActive) {
                        mainHandler.postDelayed(this, 200L)
                    }
                }
            }

            val transformer = Transformer.Builder(context)
                .setVideoMimeType(MimeTypes.VIDEO_H264)
                .setAudioMimeType(MimeTypes.AUDIO_AAC)
                .addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                        mainHandler.removeCallbacks(progressRunnable)
                        if (continuation.isActive) continuation.resume(Unit)
                    }

                    override fun onError(
                        composition: Composition,
                        exportResult: ExportResult,
                        exportException: ExportException
                    ) {
                        mainHandler.removeCallbacks(progressRunnable)
                        Log.e(TAG, "Media3 export failed", exportException)
                        if (continuation.isActive) continuation.resumeWithException(exportException)
                    }
                })
                .build()

            transformerRef = transformer

            continuation.invokeOnCancellation {
                mainHandler.removeCallbacks(progressRunnable)
                transformer.cancel()
            }

            try {
                transformer.start(composition, outputPath)
                mainHandler.postDelayed(progressRunnable, 200L)
            } catch (e: Exception) {
                mainHandler.removeCallbacks(progressRunnable)
                if (continuation.isActive) continuation.resumeWithException(e)
            }
        }
    }

    @OptIn(UnstableApi::class)
    private fun buildComposition(
        sourceUri: Uri,
        sourceWidth: Int,
        sourceHeight: Int,
        clip: ViralClipEntity
    ): Composition {
        val segments = clip.parsedCaptions()
        val sceneCues = clip.parsedSceneInserts()
        val speechMediaItem = MediaItem.Builder()
            .setUri(sourceUri)
            .setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(clip.startTimeMs)
                    .setEndPositionMs(clip.endTimeMs)
                    .build()
            )
            .build()

        val audioProcessors = buildSpeechAudioProcessors(clip)
        val sourceAspect = (sourceWidth.toFloat() / sourceHeight.toFloat().coerceAtLeast(1f))
            .coerceAtLeast(0.5f)
        val overlayEffect = if (
            clip.showHookBanner ||
            (clip.showCaptions && segments.isNotEmpty()) ||
            (clip.showSceneInserts && sceneCues.isNotEmpty()) ||
            clip.framingPreset() == FramingMode.DUAL_SPLIT
        ) {
            OverlayEffect(
                listOf(
                    DynamicCaptionBitmapOverlay(
                        context = context,
                        clip = clip,
                        segments = segments,
                        sceneCues = sceneCues
                    )
                )
            )
        } else {
            null
        }

        val sequences = mutableListOf<EditedMediaItemSequence>()
        val isDualSplit = clip.framingPreset() == FramingMode.DUAL_SPLIT

        if (isDualSplit) {
            val topEffects = buildVideoEffectsForFrame(
                clip = clip,
                sourceAspect = sourceAspect,
                targetAspect = 1080f / 960f,
                targetWidth = 1080,
                targetHeight = 960,
                useSecondarySpeaker = false
            )
            val bottomEffects = buildVideoEffectsForFrame(
                clip = clip,
                sourceAspect = sourceAspect,
                targetAspect = 1080f / 960f,
                targetWidth = 1080,
                targetHeight = 960,
                useSecondarySpeaker = true
            )

            val topBuilder = EditedMediaItem.Builder(speechMediaItem)
                .setEffects(Effects(audioProcessors, topEffects))
            val bottomBuilder = EditedMediaItem.Builder(speechMediaItem)
                .setRemoveAudio(true)
                .setEffects(Effects(emptyList(), bottomEffects))

            applySpeedIfNeeded(topBuilder, clip.playbackSpeed)
            applySpeedIfNeeded(bottomBuilder, clip.playbackSpeed)

            sequences.add(EditedMediaItemSequence.withAudioAndVideoFrom(listOf(topBuilder.build())))
            sequences.add(EditedMediaItemSequence.withVideoFrom(listOf(bottomBuilder.build())))
        } else {
            val singleEffects = buildVideoEffectsForFrame(
                clip = clip,
                sourceAspect = sourceAspect,
                targetAspect = 9f / 16f,
                targetWidth = 1080,
                targetHeight = 1920,
                useSecondarySpeaker = false
            ).toMutableList()
            overlayEffect?.let { singleEffects.add(it) }

            val itemBuilder = EditedMediaItem.Builder(speechMediaItem)
                .setEffects(Effects(audioProcessors, singleEffects))
            applySpeedIfNeeded(itemBuilder, clip.playbackSpeed)

            sequences.add(EditedMediaItemSequence.withAudioAndVideoFrom(listOf(itemBuilder.build())))
        }

        val bgmUriString = clip.bgmUri
        if (!bgmUriString.isNullOrBlank()) {
            val bgmGain = clip.bgmVolume.coerceIn(0.02f, 0.6f)
            val bgmProcessor = createGainProcessor(bgmGain)
            val bgmItem = EditedMediaItem.Builder(MediaItem.fromUri(Uri.parse(bgmUriString)))
                .setEffects(Effects(listOf(bgmProcessor), emptyList()))
                .build()
            val bgmSequence = EditedMediaItemSequence.withAudioFrom(listOf(bgmItem))
                .buildUpon()
                .setIsLooping(true)
                .build()
            sequences.add(bgmSequence)
        }

        val compositionBuilder = Composition.Builder(sequences)

        if (isDualSplit) {
            compositionBuilder.setVideoCompositorSettings(object : VideoCompositorSettings {
                override fun getOutputSize(inputSizes: MutableList<Size>): Size = Size(1080, 1920)

                override fun getOverlaySettings(
                    inputId: Int,
                    presentationTimeUs: Long
                ): OverlaySettings {
                    return when (inputId) {
                        0 -> StaticOverlaySettings.Builder()
                            .setBackgroundFrameAnchor(0f, 0.5f)
                            .setOverlayFrameAnchor(0f, 0f)
                            .build()
                        1 -> StaticOverlaySettings.Builder()
                            .setBackgroundFrameAnchor(0f, -0.5f)
                            .setOverlayFrameAnchor(0f, 0f)
                            .build()
                        else -> StaticOverlaySettings.Builder().build()
                    }
                }
            })
            if (overlayEffect != null) {
                compositionBuilder.setEffects(Effects(emptyList(), listOf(overlayEffect)))
            }
        }

        return compositionBuilder.build()
    }

    @OptIn(UnstableApi::class)
    private fun applySpeedIfNeeded(builder: EditedMediaItem.Builder, speed: Float) {
        if (kotlin.math.abs(speed - 1.0f) < 0.02f) return
        val clamped = speed.coerceIn(0.75f, 1.5f)
        builder.setSpeed(object : SpeedProvider {
            override fun getSpeed(timeUs: Long): Float = clamped
            override fun getNextSpeedChangeTimeUs(timeUs: Long): Long = androidx.media3.common.C.TIME_UNSET
        })
    }

    @OptIn(UnstableApi::class)
    private fun buildSpeechAudioProcessors(clip: ViralClipEntity): List<AudioProcessor> {
        if (!clip.voiceBoostEnabled) return emptyList()
        return listOf(createGainProcessor(1.25f))
    }

    @OptIn(UnstableApi::class)
    private fun createGainProcessor(gain: Float): ChannelMixingAudioProcessor {
        return ChannelMixingAudioProcessor().apply {
            putChannelMixingMatrix(
                ChannelMixingMatrix(1, 2, floatArrayOf(gain, gain))
            )
            putChannelMixingMatrix(
                ChannelMixingMatrix(2, 2, floatArrayOf(gain, 0f, 0f, gain))
            )
        }
    }

    @OptIn(UnstableApi::class)
    private fun buildVideoEffectsForFrame(
        clip: ViralClipEntity,
        sourceAspect: Float,
        targetAspect: Float,
        targetWidth: Int,
        targetHeight: Int,
        useSecondarySpeaker: Boolean
    ): List<Effect> {
        val effects = mutableListOf<Effect>()
        val framing = clip.framingPreset()
        val shouldPan = (framing == FramingMode.AUTO_FOLLOW || framing == FramingMode.DUAL_SPLIT) &&
            sourceAspect > targetAspect + 0.05f

        if (shouldPan || clip.punchZoomEnabled) {
            val visibleHalfNorm = (targetAspect / sourceAspect).coerceIn(0.22f, 1.0f)
            val maxShift = (1.0f - visibleHalfNorm).coerceAtLeast(0f)

            effects.add(
                MatrixTransformation { presentationTimeUs ->
                    val matrix = Matrix()
                    val posMs = ((presentationTimeUs / 1000L) * clip.playbackSpeed)
                        .toLong()
                        .coerceAtLeast(0L)

                    if (clip.punchZoomEnabled && !useSecondarySpeaker) {
                        val tSec = (presentationTimeUs / 1_000_000f).coerceAtLeast(0f)
                        val zoomScale = if (tSec <= 1.5f) {
                            1.08f - (0.08f * (tSec / 1.5f))
                        } else {
                            1.0f
                        }
                        matrix.postScale(zoomScale, zoomScale)
                    }

                    if (shouldPan) {
                        val normX = if (useSecondarySpeaker) {
                            clip.interpolatedSecondaryX(posMs)
                        } else {
                            clip.interpolatedPrimaryX(posMs)
                        }
                        val shiftNdc = (-(normX - 0.5f) * 2f).coerceIn(-maxShift, maxShift)
                        matrix.postTranslate(shiftNdc, 0f)
                    }
                    matrix
                }
            )
        }

        effects.add(
            Presentation.createForWidthAndHeight(
                targetWidth,
                targetHeight,
                Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP
            )
        )
        return effects
    }

    private suspend fun saveFileToGallery(tempFile: File, fileName: String): Uri =
        withContext(Dispatchers.IO) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                    put(
                        MediaStore.Video.Media.RELATIVE_PATH,
                        "${Environment.DIRECTORY_MOVIES}/ClipForge"
                    )
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                    ?: throw IllegalStateException("Failed creating Gallery MediaStore entry.")

                try {
                    resolver.openOutputStream(uri)?.use { out ->
                        FileInputStream(tempFile).use { input ->
                            input.copyTo(out)
                        }
                    } ?: throw IllegalStateException("Unable to open output stream for Gallery video.")

                    val publishValues = ContentValues().apply {
                        put(MediaStore.Video.Media.IS_PENDING, 0)
                    }
                    resolver.update(uri, publishValues, null, null)
                    uri
                } catch (e: Exception) {
                    resolver.delete(uri, null, null)
                    throw e
                }
            } else {
                val moviesDir = File(
                    context.getExternalFilesDir(Environment.DIRECTORY_MOVIES),
                    "ClipForge"
                ).apply { mkdirs() }
                val destFile = File(moviesDir, fileName)
                FileInputStream(tempFile).use { input ->
                    FileOutputStream(destFile).use { out ->
                        input.copyTo(out)
                    }
                }
                MediaScannerConnection.scanFile(
                    context,
                    arrayOf(destFile.absolutePath),
                    arrayOf("video/mp4"),
                    null
                )
                Uri.fromFile(destFile)
            }
        }

    private fun buildSafeFileName(title: String): String {
        val clean = title.lowercase()
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .take(32)
            .ifBlank { "clipforge_short" }
        return "${clean}_${System.currentTimeMillis()}.mp4"
    }
}

@OptIn(UnstableApi::class)
private class DynamicCaptionBitmapOverlay(
    private val context: Context,
    private val clip: ViralClipEntity,
    private val segments: List<CaptionSegment>,
    private val sceneCues: List<SceneInsertCue>
) : BitmapOverlay() {

    private val bitmap: Bitmap = Bitmap.createBitmap(720, 1280, Bitmap.Config.ARGB_8888)
    private var lastRenderedKey: String? = null

    override fun getBitmap(presentationTimeUs: Long): Bitmap {
        val posMs = ((presentationTimeUs / 1000L) * clip.playbackSpeed)
            .toLong()
            .coerceAtLeast(0L)
        val activeSegment = segments.firstOrNull { posMs in it.startOffsetMs..it.endOffsetMs }
        val activeWordIdx = if (activeSegment != null && clip.karaokeMode) {
            CaptionBitmapRenderer.activeWordIndex(activeSegment, posMs)
        } else {
            -1
        }
        val activeCue = if (clip.showSceneInserts) {
            sceneCues.firstOrNull { posMs in it.triggerOffsetMs..(it.triggerOffsetMs + it.durationMs) }
        } else {
            null
        }

        val segKey = activeSegment?.let { "${it.startOffsetMs}_${it.text}_$activeWordIdx" } ?: "NO_SEGMENT"
        val cueKey = activeCue?.let { "${it.id}_${posMs / 33L}" } ?: "NO_CUE"
        val key = "$segKey|$cueKey"

        if (key != lastRenderedKey) {
            lastRenderedKey = key
            CaptionBitmapRenderer.renderFrameOverlay(
                context = context,
                bitmap = bitmap,
                clip = clip,
                activeSegment = activeSegment,
                activeWordIndex = activeWordIdx,
                activeSceneCue = activeCue,
                posMs = posMs
            )
        }
        return bitmap
    }
}
