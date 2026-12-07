package com.example

import com.example.ai.ClipJsonParser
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

    @Test
    fun extractJsonObjectText_stripsProseAndMarkdownFences() {
        val wrapped = """
            <think>Let me think {braces inside thought}</think>
            Here is your clip analysis JSON:
            ```json
            {"detectedLanguage":"Taglish","clips":[{"title":"Sample {Hook}",}],}
            ```
            Hope that helps!
        """.trimIndent()
        val extracted = ClipJsonParser.extractJsonObjectText(wrapped)
        assertEquals(
            """{"detectedLanguage":"Taglish","clips":[{"title":"Sample {Hook}"}]}""",
            extracted
        )
    }

    @Test
    fun normalizeTimestampToMs_convertsSecondsFromSmallLlms() {
        assertEquals(12_500L, ClipJsonParser.normalizeTimestampToMs(12.5, 90_000L))
        assertEquals(45_000L, ClipJsonParser.normalizeTimestampToMs(45_000.0, 90_000L))
    }

    @Test
    fun offlineModelCatalog_containsValidUngatedTaskModels() {
        assertTrue(com.example.ai.OfflineModelCatalog.models.size >= 2)
        assertTrue(
            com.example.ai.OfflineModelCatalog.models.all {
                it.downloadUrl.startsWith("https://huggingface.co/") && it.fileName.endsWith(".task")
            }
        )
        assertTrue(com.example.ai.AiEngineMode.entries.contains(com.example.ai.AiEngineMode.OFFLINE_ON_DEVICE))
    }
}
