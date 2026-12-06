package com.example.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import org.json.JSONArray
import org.json.JSONObject

enum class CaptionStylePreset(val label: String) {
    HORMOZI_VOLT("Hormozi Volt"),
    CYBER_CYAN("Cyber Cyan"),
    CORAL_PUNCH("Coral Punch"),
    CLEAN_MINIMAL("Clean Broadcast")
}

enum class FramingMode(val label: String) {
    AUTO_FOLLOW("Auto-Follow Face"),
    DUAL_SPLIT("2-Person Split"),
    CENTER_CROP("Center 9:16")
}

enum class CaptionPosition(val label: String) {
    BOTTOM("Bottom"),
    CENTER("Center"),
    TOP_MID("Upper")
}

enum class SafeZoneGuide(val label: String) {
    NONE("Off"),
    TIKTOK("TikTok UI"),
    YOUTUBE_SHORTS("YT Shorts UI")
}

data class CaptionSegment(
    val startOffsetMs: Long,
    val endOffsetMs: Long,
    val text: String,
    val emphasisWord: String
)

data class FaceTrackPoint(
    val offsetMs: Long,
    val primaryCenterX: Float,
    val secondaryCenterX: Float?,
    val faceCount: Int
)

enum class SceneDimensionMode(val label: String, val badge: String) {
    MODE_2D_POP("2D Pop", "2D POP"),
    MODE_2_5D_PARALLAX("2.5D Parallax", "2.5D"),
    MODE_3D_DEPTH("3D Tilt", "3D FX")
}

enum class SceneIconType(val label: String) {
    ROCKET("Rocket"),
    TRENDING("Trending"),
    LIGHTNING("Energy"),
    TROPHY("Trophy"),
    SPARK("Spark"),
    QUOTE("Quote"),
    STAT("Stat")
}

data class SceneInsertCue(
    val id: String,
    val triggerOffsetMs: Long,
    val durationMs: Long = 2600L,
    val dimensionMode: SceneDimensionMode = SceneDimensionMode.MODE_2_5D_PARALLAX,
    val headline: String,
    val sublabel: String = "",
    val brollQuery: String = "",
    val iconType: SceneIconType = SceneIconType.SPARK,
    val localImagePath: String? = null,
    val sourceAttribution: String? = null,
    val placementX: Float = 0.5f,
    val placementY: Float = 0.29f
)

object CaptionSegmentSerializer {
    fun toJson(segments: List<CaptionSegment>): String {
        val array = JSONArray()
        segments.forEach { seg ->
            val obj = JSONObject().apply {
                put("startOffsetMs", seg.startOffsetMs)
                put("endOffsetMs", seg.endOffsetMs)
                put("text", seg.text)
                put("emphasisWord", seg.emphasisWord)
            }
            array.put(obj)
        }
        return array.toString()
    }

    fun fromJson(raw: String): List<CaptionSegment> {
        if (raw.isBlank()) return emptyList()
        return try {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                val obj = array.optJSONObject(index) ?: return@mapNotNull null
                CaptionSegment(
                    startOffsetMs = obj.optLong("startOffsetMs", 0L),
                    endOffsetMs = obj.optLong("endOffsetMs", 2000L),
                    text = obj.optString("text", ""),
                    emphasisWord = obj.optString("emphasisWord", "")
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }
}

object FaceTrackSerializer {
    fun toJson(points: List<FaceTrackPoint>): String {
        val array = JSONArray()
        points.forEach { pt ->
            val obj = JSONObject().apply {
                put("offsetMs", pt.offsetMs)
                put("primaryCenterX", pt.primaryCenterX.toDouble())
                if (pt.secondaryCenterX != null) {
                    put("secondaryCenterX", pt.secondaryCenterX.toDouble())
                }
                put("faceCount", pt.faceCount)
            }
            array.put(obj)
        }
        return array.toString()
    }

    fun fromJson(raw: String): List<FaceTrackPoint> {
        if (raw.isBlank()) return emptyList()
        return try {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                val obj = array.optJSONObject(index) ?: return@mapNotNull null
                val secondary = if (obj.has("secondaryCenterX")) {
                    obj.optDouble("secondaryCenterX", 0.5).toFloat()
                } else {
                    null
                }
                FaceTrackPoint(
                    offsetMs = obj.optLong("offsetMs", 0L),
                    primaryCenterX = obj.optDouble("primaryCenterX", 0.5).toFloat(),
                    secondaryCenterX = secondary,
                    faceCount = obj.optInt("faceCount", 0)
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }
}

object WaveformSerializer {
    fun toJson(bars: List<Float>): String {
        val array = JSONArray()
        bars.forEach { array.put(it.toDouble()) }
        return array.toString()
    }

    fun fromJson(raw: String): List<Float> {
        if (raw.isBlank()) return emptyList()
        return try {
            val array = JSONArray(raw)
            (0 until array.length()).map { idx ->
                array.optDouble(idx, 0.25).toFloat().coerceIn(0.05f, 1.0f)
            }
        } catch (_: Exception) {
            emptyList()
        }
    }
}

object SceneInsertSerializer {
    fun toJson(cues: List<SceneInsertCue>): String {
        val array = JSONArray()
        cues.forEach { cue ->
            val obj = JSONObject().apply {
                put("id", cue.id)
                put("triggerOffsetMs", cue.triggerOffsetMs)
                put("durationMs", cue.durationMs)
                put("dimensionMode", cue.dimensionMode.name)
                put("headline", cue.headline)
                put("sublabel", cue.sublabel)
                put("brollQuery", cue.brollQuery)
                put("iconType", cue.iconType.name)
                if (!cue.localImagePath.isNullOrBlank()) {
                    put("localImagePath", cue.localImagePath)
                }
                if (!cue.sourceAttribution.isNullOrBlank()) {
                    put("sourceAttribution", cue.sourceAttribution)
                }
                put("placementX", cue.placementX.toDouble())
                put("placementY", cue.placementY.toDouble())
            }
            array.put(obj)
        }
        return array.toString()
    }

    fun fromJson(raw: String): List<SceneInsertCue> {
        if (raw.isBlank()) return emptyList()
        return try {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { idx ->
                val obj = array.optJSONObject(idx) ?: return@mapNotNull null
                val modeName = obj.optString("dimensionMode", SceneDimensionMode.MODE_2_5D_PARALLAX.name)
                val iconName = obj.optString("iconType", SceneIconType.SPARK.name)
                SceneInsertCue(
                    id = obj.optString("id", "cue_$idx").ifBlank { "cue_$idx" },
                    triggerOffsetMs = obj.optLong("triggerOffsetMs", 0L).coerceAtLeast(0L),
                    durationMs = obj.optLong("durationMs", 2600L).coerceIn(1000L, 6000L),
                    dimensionMode = SceneDimensionMode.entries.firstOrNull { it.name == modeName }
                        ?: SceneDimensionMode.MODE_2_5D_PARALLAX,
                    headline = obj.optString("headline", ""),
                    sublabel = obj.optString("sublabel", ""),
                    brollQuery = obj.optString("brollQuery", ""),
                    iconType = SceneIconType.entries.firstOrNull { it.name == iconName }
                        ?: SceneIconType.SPARK,
                    localImagePath = obj.optString("localImagePath", "").takeIf { it.isNotBlank() },
                    sourceAttribution = obj.optString("sourceAttribution", "").takeIf { it.isNotBlank() },
                    placementX = obj.optDouble("placementX", 0.5).toFloat().coerceIn(0.25f, 0.75f),
                    placementY = obj.optDouble("placementY", 0.29).toFloat().coerceIn(0.20f, 0.70f)
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }
}

@Entity(tableName = "clip_projects")
data class ClipProjectEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val sourceUri: String,
    val thumbnailPath: String?,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val fileSizeBytes: Long,
    val detectedLanguage: String,
    val targetClipCount: Int,
    val minDurationSec: Int,
    val maxDurationSec: Int,
    val defaultStyle: String,
    val waveformJson: String = "",
    val createdAtMs: Long = System.currentTimeMillis()
) {
    fun parsedWaveform(): List<Float> = WaveformSerializer.fromJson(waveformJson)
}

@Entity(
    tableName = "viral_clips",
    foreignKeys = [
        ForeignKey(
            entity = ClipProjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["projectId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("projectId")]
)
data class ViralClipEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val projectId: Long,
    val title: String,
    val viralScore: Int,
    val tierLabel: String,
    val hookScore: Int = 90,
    val pacingScore: Int = 88,
    val clarityScore: Int = 92,
    val hookBannerText: String,
    val reason: String,
    val startTimeMs: Long,
    val endTimeMs: Long,
    val tiktokCaption: String,
    val youtubeTitle: String,
    val youtubeHashtags: String,
    val captionStyle: String = CaptionStylePreset.HORMOZI_VOLT.name,
    val framingMode: String = FramingMode.AUTO_FOLLOW.name,
    val captionPosition: String = CaptionPosition.BOTTOM.name,
    val karaokeMode: Boolean = true,
    val punchZoomEnabled: Boolean = true,
    val showHookBanner: Boolean = true,
    val showCaptions: Boolean = true,
    val voiceBoostEnabled: Boolean = true,
    val playbackSpeed: Float = 1.0f,
    val bgmUri: String? = null,
    val bgmVolume: Float = 0.22f,
    val detectedFacesCount: Int = 0,
    val faceTracksJson: String = "",
    val captionSegmentsJson: String,
    val sceneInsertsJson: String = "",
    val showSceneInserts: Boolean = true,
    val exportedUri: String? = null,
    val createdAtMs: Long = System.currentTimeMillis()
) {
    fun parsedCaptions(): List<CaptionSegment> = CaptionSegmentSerializer.fromJson(captionSegmentsJson)

    fun parsedFaceTracks(): List<FaceTrackPoint> = FaceTrackSerializer.fromJson(faceTracksJson)

    fun parsedSceneInserts(): List<SceneInsertCue> = SceneInsertSerializer.fromJson(sceneInsertsJson)

    fun stylePreset(): CaptionStylePreset =
        CaptionStylePreset.entries.firstOrNull { it.name == captionStyle }
            ?: CaptionStylePreset.HORMOZI_VOLT

    fun framingPreset(): FramingMode =
        FramingMode.entries.firstOrNull { it.name == framingMode }
            ?: FramingMode.AUTO_FOLLOW

    fun captionPositionPreset(): CaptionPosition =
        CaptionPosition.entries.firstOrNull { it.name == captionPosition }
            ?: CaptionPosition.BOTTOM

    fun interpolatedPrimaryX(offsetMs: Long): Float {
        val tracks = parsedFaceTracks()
        if (tracks.isEmpty()) return 0.5f
        return interpolateCoordinate(tracks, offsetMs) { it.primaryCenterX }
    }

    fun interpolatedSecondaryX(offsetMs: Long): Float {
        val tracks = parsedFaceTracks()
        if (tracks.isEmpty()) return 0.72f
        return interpolateCoordinate(tracks, offsetMs) { it.secondaryCenterX ?: 0.72f }
    }

    private inline fun interpolateCoordinate(
        tracks: List<FaceTrackPoint>,
        offsetMs: Long,
        selector: (FaceTrackPoint) -> Float
    ): Float {
        if (tracks.size == 1) return selector(tracks.first())
        if (offsetMs <= tracks.first().offsetMs) return selector(tracks.first())
        if (offsetMs >= tracks.last().offsetMs) return selector(tracks.last())

        for (i in 0 until tracks.size - 1) {
            val a = tracks[i]
            val b = tracks[i + 1]
            if (offsetMs in a.offsetMs..b.offsetMs) {
                val span = (b.offsetMs - a.offsetMs).coerceAtLeast(1L)
                val t = ((offsetMs - a.offsetMs).toFloat() / span.toFloat()).coerceIn(0f, 1f)
                val smoothT = t * t * (3f - 2f * t)
                return selector(a) + (selector(b) - selector(a)) * smoothT
            }
        }
        return selector(tracks.last())
    }

    val clipDurationMs: Long
        get() = (endTimeMs - startTimeMs).coerceAtLeast(1000L)
}

@Entity(tableName = "exported_clips")
data class ExportedClipEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val clipId: Long,
    val projectTitle: String,
    val clipTitle: String,
    val viralScore: Int,
    val outputUri: String,
    val durationMs: Long,
    val fileSizeBytes: Long,
    val resolutionLabel: String,
    val tiktokCaption: String,
    val youtubeTitle: String,
    val youtubeHashtags: String,
    val exportedAtMs: Long = System.currentTimeMillis()
)
