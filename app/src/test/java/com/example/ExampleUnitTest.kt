package com.example

import com.example.data.local.SceneDimensionMode
import com.example.data.local.SceneInsertCue
import com.example.media.SceneInsertRenderer
import com.example.ui.FormatUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {
    @Test
    fun addition_isCorrect() {
        assertEquals(4, 2 + 2)
    }

    @Test
    fun sceneMotion_animatesInAndOutWithinBounds() {
        val cue = SceneInsertCue(
            id = "m1",
            triggerOffsetMs = 1000L,
            durationMs = 2400L,
            dimensionMode = SceneDimensionMode.MODE_3D_DEPTH,
            headline = "3X GROWTH"
        )
        val midMotion = SceneInsertRenderer.computeMotion(cue, 2000L)
        assertTrue(midMotion.alpha > 0.9f)
        assertTrue(midMotion.scale in 0.8f..1.2f)
        assertEquals("00:02", FormatUtils.formatDurationMs(2000L))
    }

    @Test
    fun formatUtils_formatsHoursMinutesAndSeconds() {
        assertEquals("00:15", FormatUtils.formatDurationMs(15_000L))
        assertEquals("01:05", FormatUtils.formatDurationMs(65_000L))
        assertEquals("1:01:05", FormatUtils.formatDurationMs(3_665_000L))
    }
}
