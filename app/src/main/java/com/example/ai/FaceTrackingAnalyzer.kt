package com.example.ai

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Log
import com.example.data.local.FaceTrackPoint
import com.example.data.local.FramingMode
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.Face
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.nio.ByteOrder
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

private const val TAG = "FaceTrackingAnalyzer"

data class ClipFaceAnalysisResult(
    val recommendedFraming: FramingMode,
    val maxFacesDetected: Int,
    val trackPoints: List<FaceTrackPoint>
)

object FaceTrackingAnalyzer {

    private val detectorOptions = FaceDetectorOptions.Builder()
        .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
        .setMinFaceSize(0.08f)
        .build()

    suspend fun analyzeClipFaces(
        context: Context,
        uri: Uri,
        clipStartMs: Long,
        clipEndMs: Long
    ): ClipFaceAnalysisResult = withContext(Dispatchers.Default) {
        val detector = FaceDetection.getClient(detectorOptions)
        val retriever = MediaMetadataRetriever()
        val rawPoints = mutableListOf<FaceTrackPoint>()
        var dualFaceFrames = 0
        var singleOrMoreFaceFrames = 0
        var maxFaces = 0

        try {
            retriever.setDataSource(context, uri)
            val durationMs = (clipEndMs - clipStartMs).coerceAtLeast(1000L)
            val sampleCount = (durationMs / 1500L).toInt().coerceIn(5, 14)
            val stepMs = durationMs / sampleCount.coerceAtLeast(1)

            for (i in 0 until sampleCount) {
                val offsetMs = (stepMs * i + stepMs / 2L).coerceIn(0L, durationMs - 100L)
                val absTimeUs = (clipStartMs + offsetMs) * 1000L
                val frame = retriever.getFrameAtTime(
                    absTimeUs,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC
                ) ?: continue

                val scaled = scaleForFaceDetection(frame, 480)
                val faces = detectFacesSuspend(detector, scaled)
                val frameWidth = scaled.width.toFloat().coerceAtLeast(1f)
                if (scaled != frame) scaled.recycle()
                frame.recycle()

                val sortedFaces = faces.sortedBy { it.boundingBox.centerX() }
                if (sortedFaces.isNotEmpty()) {
                    singleOrMoreFaceFrames++
                    maxFaces = max(maxFaces, sortedFaces.size)

                    val primaryX = (sortedFaces.first().boundingBox.centerX() / frameWidth)
                        .coerceIn(0.1f, 0.9f)
                    val secondaryX = if (sortedFaces.size >= 2) {
                        val second = (sortedFaces.last().boundingBox.centerX() / frameWidth)
                            .coerceIn(0.1f, 0.9f)
                        if (abs(second - primaryX) >= 0.22f) {
                            dualFaceFrames++
                            second
                        } else {
                            null
                        }
                    } else {
                        null
                    }

                    rawPoints.add(
                        FaceTrackPoint(
                            offsetMs = offsetMs,
                            primaryCenterX = primaryX,
                            secondaryCenterX = secondaryX,
                            faceCount = sortedFaces.size
                        )
                    )
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "ML Kit face tracking skipped: ${e.message}")
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
            try {
                detector.close()
            } catch (_: Exception) {
            }
        }

        val smoothedPoints = smoothTracks(rawPoints)
        val recommended = when {
            dualFaceFrames >= 2 -> FramingMode.DUAL_SPLIT
            singleOrMoreFaceFrames >= 2 -> FramingMode.AUTO_FOLLOW
            else -> FramingMode.CENTER_CROP
        }

        ClipFaceAnalysisResult(
            recommendedFraming = recommended,
            maxFacesDetected = maxFaces,
            trackPoints = smoothedPoints
        )
    }

    suspend fun extractAudioWaveform(
        context: Context,
        uri: Uri,
        durationMs: Long,
        barCount: Int = 48
    ): List<Float> = withContext(Dispatchers.IO) {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(context, uri, null)
            var audioTrackIndex = -1
            var audioFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    audioFormat = format
                    break
                }
            }
            if (audioTrackIndex < 0 || audioFormat == null) {
                return@withContext defaultWaveform(barCount)
            }

            val mime = audioFormat.getString(MediaFormat.KEY_MIME) ?: return@withContext defaultWaveform(barCount)
            extractor.selectTrack(audioTrackIndex)
            codec = MediaCodec.createDecoderByType(mime).apply {
                configure(audioFormat, null, null, 0)
                start()
            }

            val amplitudes = MutableList(barCount) { 0.15f }
            val safeDurationUs = (durationMs * 1000L).coerceAtLeast(1_000_000L)
            val bufferInfo = MediaCodec.BufferInfo()

            for (bar in 0 until barCount) {
                val targetUs = (safeDurationUs * bar) / barCount
                extractor.seekTo(targetUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                codec.flush()

                var peakRms = 0f
                var decodedBuffers = 0
                var attempts = 0
                while (decodedBuffers < 2 && attempts < 8) {
                    attempts++
                    val inIndex = codec.dequeueInputBuffer(8_000L)
                    if (inIndex >= 0) {
                        val inBuffer = codec.getInputBuffer(inIndex)
                        if (inBuffer != null) {
                            val sampleSize = extractor.readSampleData(inBuffer, 0)
                            if (sampleSize > 0) {
                                codec.queueInputBuffer(
                                    inIndex,
                                    0,
                                    sampleSize,
                                    extractor.sampleTime,
                                    0
                                )
                                extractor.advance()
                            } else {
                                codec.queueInputBuffer(inIndex, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            }
                        }
                    }

                    val outIndex = codec.dequeueOutputBuffer(bufferInfo, 8_000L)
                    if (outIndex >= 0) {
                        val outBuffer = codec.getOutputBuffer(outIndex)
                        if (outBuffer != null && bufferInfo.size > 0) {
                            outBuffer.position(bufferInfo.offset)
                            outBuffer.limit(bufferInfo.offset + bufferInfo.size)
                            val shortBuf = outBuffer.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                            var sumSq = 0.0
                            val count = shortBuf.remaining().coerceAtMost(1024)
                            for (s in 0 until count) {
                                val sample = shortBuf.get(s) / 32768.0
                                sumSq += sample * sample
                            }
                            if (count > 0) {
                                val rms = sqrt(sumSq / count).toFloat()
                                peakRms = max(peakRms, rms)
                            }
                            decodedBuffers++
                        }
                        codec.releaseOutputBuffer(outIndex, false)
                    }
                }
                amplitudes[bar] = (peakRms * 2.8f).coerceIn(0.12f, 1.0f)
            }

            amplitudes
        } catch (e: Exception) {
            Log.w(TAG, "Audio waveform extraction fallback: ${e.message}")
            defaultWaveform(barCount)
        } finally {
            try {
                codec?.stop()
                codec?.release()
            } catch (_: Exception) {
            }
            try {
                extractor.release()
            } catch (_: Exception) {
            }
        }
    }

    private fun smoothTracks(points: List<FaceTrackPoint>): List<FaceTrackPoint> {
        if (points.size <= 1) return points
        val result = mutableListOf<FaceTrackPoint>()
        var emaPrimary = points.first().primaryCenterX
        var emaSecondary = points.first().secondaryCenterX

        points.forEach { pt ->
            emaPrimary = emaPrimary * 0.55f + pt.primaryCenterX * 0.45f
            val nextSec = pt.secondaryCenterX
            emaSecondary = if (nextSec != null) {
                (emaSecondary ?: nextSec) * 0.55f + nextSec * 0.45f
            } else {
                emaSecondary
            }
            result.add(
                pt.copy(
                    primaryCenterX = emaPrimary.coerceIn(0.12f, 0.88f),
                    secondaryCenterX = emaSecondary?.coerceIn(0.12f, 0.88f)
                )
            )
        }
        return result
    }

    private suspend fun detectFacesSuspend(
        detector: com.google.mlkit.vision.face.FaceDetector,
        bitmap: Bitmap
    ): List<Face> = suspendCancellableCoroutine { cont ->
        val image = InputImage.fromBitmap(bitmap, 0)
        detector.process(image)
            .addOnSuccessListener { faces ->
                if (cont.isActive) cont.resume(faces)
            }
            .addOnFailureListener { e ->
                Log.w(TAG, "ML Kit face detect frame failed: ${e.message}")
                if (cont.isActive) cont.resume(emptyList())
            }
    }

    private fun scaleForFaceDetection(bitmap: Bitmap, maxWidth: Int): Bitmap {
        if (bitmap.width <= maxWidth) return bitmap
        val ratio = maxWidth.toFloat() / bitmap.width.toFloat()
        val targetH = (bitmap.height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, maxWidth, targetH, true)
    }

    private fun defaultWaveform(barCount: Int): List<Float> =
        List(barCount) { idx ->
            min(0.95f, 0.28f + ((idx * 37) % 10) * 0.06f)
        }
}
