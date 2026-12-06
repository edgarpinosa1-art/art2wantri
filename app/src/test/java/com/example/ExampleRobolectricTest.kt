package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.CaptionSegment
import com.example.data.local.CaptionSegmentSerializer
import com.example.data.local.FaceTrackPoint
import com.example.data.local.FaceTrackSerializer
import com.example.data.local.SceneDimensionMode
import com.example.data.local.SceneIconType
import com.example.data.local.SceneInsertCue
import com.example.data.local.SceneInsertSerializer
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `read string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("ClipForge", appName)
    }

    @Test
    fun `scene insert and caption serializers round trip cleanly`() {
        val cues = listOf(
            SceneInsertCue(
                id = "cue_1",
                triggerOffsetMs = 1500L,
                durationMs = 2600L,
                dimensionMode = SceneDimensionMode.MODE_3D_DEPTH,
                headline = "PLOT TWIST",
                sublabel = "WAIT FOR IT",
                brollQuery = "cinema spotlight",
                iconType = SceneIconType.LIGHTNING,
                localImagePath = "/data/user/0/app/files/broll/test.jpg",
                sourceAttribution = "Wikimedia Commons"
            )
        )
        val decodedCues = SceneInsertSerializer.fromJson(SceneInsertSerializer.toJson(cues))
        assertEquals(1, decodedCues.size)
        assertEquals(SceneDimensionMode.MODE_3D_DEPTH, decodedCues[0].dimensionMode)
        assertEquals("PLOT TWIST", decodedCues[0].headline)
        assertEquals("cinema spotlight", decodedCues[0].brollQuery)

        val segments = listOf(CaptionSegment(0L, 1800L, "Grabe yung ending", "ending"))
        val tracks = listOf(FaceTrackPoint(0L, 0.35f, 0.72f, 2))
        assertEquals(segments, CaptionSegmentSerializer.fromJson(CaptionSegmentSerializer.toJson(segments)))
        assertEquals(tracks, FaceTrackSerializer.fromJson(FaceTrackSerializer.toJson(tracks)))
    }
}
