package com.example.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import androidx.core.content.res.ResourcesCompat
import com.example.R
import com.example.data.local.CaptionPosition
import com.example.data.local.CaptionSegment
import com.example.data.local.CaptionStylePreset
import com.example.data.local.FramingMode
import com.example.data.local.SceneInsertCue
import com.example.data.local.ViralClipEntity

object CaptionBitmapRenderer {

    data class StyleColors(
        val baseTextColor: Int,
        val highlightColor: Int,
        val activeWordPillColor: Int,
        val activeWordTextColor: Int,
        val bannerBgColor: Int,
        val bannerTextColor: Int,
        val pillBgColor: Int
    )

    fun colorsFor(preset: CaptionStylePreset): StyleColors = when (preset) {
        CaptionStylePreset.HORMOZI_VOLT -> StyleColors(
            baseTextColor = Color.WHITE,
            highlightColor = Color.parseColor("#C8FF2E"),
            activeWordPillColor = Color.parseColor("#C8FF2E"),
            activeWordTextColor = Color.parseColor("#0B0D12"),
            bannerBgColor = Color.parseColor("#C8FF2E"),
            bannerTextColor = Color.parseColor("#0B0D12"),
            pillBgColor = Color.argb(175, 11, 13, 18)
        )
        CaptionStylePreset.CYBER_CYAN -> StyleColors(
            baseTextColor = Color.WHITE,
            highlightColor = Color.parseColor("#2EE6FF"),
            activeWordPillColor = Color.parseColor("#2EE6FF"),
            activeWordTextColor = Color.parseColor("#061B22"),
            bannerBgColor = Color.parseColor("#2EE6FF"),
            bannerTextColor = Color.parseColor("#061B22"),
            pillBgColor = Color.argb(185, 8, 22, 34)
        )
        CaptionStylePreset.CORAL_PUNCH -> StyleColors(
            baseTextColor = Color.WHITE,
            highlightColor = Color.parseColor("#FF5A36"),
            activeWordPillColor = Color.parseColor("#FF5A36"),
            activeWordTextColor = Color.WHITE,
            bannerBgColor = Color.parseColor("#FF5A36"),
            bannerTextColor = Color.WHITE,
            pillBgColor = Color.argb(185, 22, 10, 12)
        )
        CaptionStylePreset.CLEAN_MINIMAL -> StyleColors(
            baseTextColor = Color.parseColor("#F5F7FA"),
            highlightColor = Color.parseColor("#FFD166"),
            activeWordPillColor = Color.parseColor("#FFD166"),
            activeWordTextColor = Color.parseColor("#0B0D12"),
            bannerBgColor = Color.argb(225, 20, 24, 34),
            bannerTextColor = Color.WHITE,
            pillBgColor = Color.argb(190, 14, 18, 26)
        )
    }

    fun activeWordIndex(segment: CaptionSegment, posMs: Long): Int {
        val words = segment.text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return -1
        val span = (segment.endOffsetMs - segment.startOffsetMs).coerceAtLeast(1L)
        val progress = ((posMs - segment.startOffsetMs).toFloat() / span.toFloat()).coerceIn(0f, 0.999f)
        return (progress * words.size).toInt().coerceIn(0, words.size - 1)
    }

    fun renderFrameOverlay(
        context: Context,
        bitmap: Bitmap,
        clip: ViralClipEntity,
        activeSegment: CaptionSegment?,
        activeWordIndex: Int,
        activeSceneCue: SceneInsertCue? = null,
        posMs: Long = 0L
    ) {
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.TRANSPARENT, android.graphics.PorterDuff.Mode.CLEAR)

        val w = bitmap.width.toFloat()
        val h = bitmap.height.toFloat()
        val colors = colorsFor(clip.stylePreset())

        val displayTypeface = ResourcesCompat.getFont(context, R.font.space_grotesk)
            ?: Typeface.DEFAULT_BOLD
        val bodyTypeface = ResourcesCompat.getFont(context, R.font.plus_jakarta_sans)
            ?: Typeface.DEFAULT_BOLD

        if (clip.framingPreset() == FramingMode.DUAL_SPLIT) {
            val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = colors.highlightColor
                strokeWidth = 6f
            }
            canvas.drawLine(0f, h * 0.5f, w, h * 0.5f, dividerPaint)
        }

        if (clip.showSceneInserts && activeSceneCue != null) {
            SceneInsertRenderer.drawSceneInsert(
                canvas = canvas,
                frameWidth = w,
                frameHeight = h,
                cue = activeSceneCue,
                posMs = posMs,
                colors = colors,
                displayTypeface = displayTypeface,
                bodyTypeface = bodyTypeface
            )
        }

        if (clip.showHookBanner && clip.hookBannerText.isNotBlank()) {
            drawHookBanner(
                canvas = canvas,
                width = w,
                height = h,
                hookText = clip.hookBannerText.uppercase(),
                colors = colors,
                typeface = displayTypeface
            )
        }

        if (clip.showCaptions && activeSegment != null && activeSegment.text.isNotBlank()) {
            drawDynamicCaptions(
                canvas = canvas,
                width = w,
                height = h,
                segment = activeSegment,
                activeWordIndex = if (clip.karaokeMode) activeWordIndex else -1,
                position = if (clip.framingPreset() == FramingMode.DUAL_SPLIT) {
                    CaptionPosition.CENTER
                } else {
                    clip.captionPositionPreset()
                },
                colors = colors,
                typeface = bodyTypeface
            )
        }
    }

    private fun drawHookBanner(
        canvas: Canvas,
        width: Float,
        height: Float,
        hookText: String,
        colors: StyleColors,
        typeface: Typeface
    ) {
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.typeface = Typeface.create(typeface, Typeface.BOLD)
            textSize = width * 0.048f
            color = colors.bannerTextColor
            textAlign = Paint.Align.LEFT
        }

        val maxTextWidth = width * 0.78f
        val lines = wrapText(hookText, textPaint, maxTextWidth).take(2)
        val lineHeight = textPaint.fontSpacing
        val padH = width * 0.045f
        val padV = height * 0.014f

        val widestLine = lines.maxOfOrNull { textPaint.measureText(it) } ?: 0f
        val boxWidth = (widestLine + padH * 2f).coerceAtMost(width * 0.90f)
        val boxHeight = lines.size * lineHeight + padV * 2f

        val left = (width - boxWidth) / 2f
        val top = height * 0.11f
        val rect = RectF(left, top, left + boxWidth, top + boxHeight)

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colors.bannerBgColor
            setShadowLayer(16f, 0f, 8f, Color.argb(140, 0, 0, 0))
        }
        canvas.drawRoundRect(rect, 22f, 22f, bgPaint)

        var baselineY = top + padV - textPaint.ascent()
        lines.forEach { line ->
            val lineWidth = textPaint.measureText(line)
            val x = (width - lineWidth) / 2f
            canvas.drawText(line, x, baselineY, textPaint)
            baselineY += lineHeight
        }
    }

    private fun drawDynamicCaptions(
        canvas: Canvas,
        width: Float,
        height: Float,
        segment: CaptionSegment,
        activeWordIndex: Int,
        position: CaptionPosition,
        colors: StyleColors,
        typeface: Typeface
    ) {
        val words = segment.text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return

        val textSizePx = width * 0.068f
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.typeface = Typeface.create(typeface, Typeface.BOLD)
            textSize = textSizePx
            style = Paint.Style.STROKE
            strokeWidth = textSizePx * 0.18f
            strokeJoin = Paint.Join.ROUND
            color = Color.BLACK
        }
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.typeface = Typeface.create(typeface, Typeface.BOLD)
            textSize = textSizePx
            style = Paint.Style.FILL
            setShadowLayer(12f, 0f, 5f, Color.argb(180, 0, 0, 0))
        }
        val activeBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colors.activeWordPillColor
        }

        val spaceWidth = fillPaint.measureText(" ")
        val maxLineWidth = width * 0.84f

        data class IndexedWord(val index: Int, val text: String)

        val lines = mutableListOf<List<IndexedWord>>()
        var currentLine = mutableListOf<IndexedWord>()
        var currentWidth = 0f

        words.forEachIndexed { idx, word ->
            val upper = word.uppercase()
            val wordWidth = fillPaint.measureText(upper)
            val needed = if (currentLine.isEmpty()) wordWidth else currentWidth + spaceWidth + wordWidth
            if (needed > maxLineWidth && currentLine.isNotEmpty()) {
                lines.add(currentLine)
                currentLine = mutableListOf(IndexedWord(idx, upper))
                currentWidth = wordWidth
            } else {
                currentLine.add(IndexedWord(idx, upper))
                currentWidth = needed
            }
        }
        if (currentLine.isNotEmpty()) {
            lines.add(currentLine)
        }

        val lineSpacing = fillPaint.fontSpacing * 1.12f
        val totalHeight = lines.size * lineSpacing
        val bottomAnchorY = when (position) {
            CaptionPosition.BOTTOM -> height * 0.78f
            CaptionPosition.CENTER -> height * 0.54f
            CaptionPosition.TOP_MID -> height * 0.34f
        }
        val startTopY = bottomAnchorY - totalHeight

        val maxMeasuredLine = lines.maxOfOrNull { lineWords ->
            lineWords.sumOf { fillPaint.measureText(it.text).toDouble() }.toFloat() +
                spaceWidth * (lineWords.size - 1).coerceAtLeast(0)
        } ?: 0f

        val pillPadH = width * 0.045f
        val pillPadV = height * 0.014f
        val pillRect = RectF(
            (width - maxMeasuredLine) / 2f - pillPadH,
            startTopY - pillPadV,
            (width + maxMeasuredLine) / 2f + pillPadH,
            bottomAnchorY + pillPadV
        )
        val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colors.pillBgColor
        }
        canvas.drawRoundRect(pillRect, 24f, 24f, pillPaint)

        val normalizedEmphasis = segment.emphasisWord.trim().lowercase()
            .replace(Regex("[^a-z0-9]"), "")

        lines.forEach { lineWords ->
            val lineIndex = lines.indexOf(lineWords)
            val lineWidth = lineWords.sumOf { fillPaint.measureText(it.text).toDouble() }.toFloat() +
                spaceWidth * (lineWords.size - 1).coerceAtLeast(0)
            var cursorX = (width - lineWidth) / 2f
            val rowTop = startTopY + lineIndex * lineSpacing
            val baselineY = rowTop - fillPaint.ascent()

            lineWords.forEach { indexedWord ->
                val wordW = fillPaint.measureText(indexedWord.text)
                val cleanWord = indexedWord.text.lowercase().replace(Regex("[^a-z0-9]"), "")
                val isEmphasis = normalizedEmphasis.isNotEmpty() &&
                    (cleanWord == normalizedEmphasis || cleanWord.contains(normalizedEmphasis))
                val isKaraokeActive = indexedWord.index == activeWordIndex

                if (isKaraokeActive) {
                    val wordRect = RectF(
                        cursorX - 8f,
                        rowTop + 2f,
                        cursorX + wordW + 8f,
                        rowTop + lineSpacing - 4f
                    )
                    canvas.drawRoundRect(wordRect, 14f, 14f, activeBgPaint)
                    fillPaint.color = colors.activeWordTextColor
                    canvas.drawText(indexedWord.text, cursorX, baselineY, fillPaint)
                } else {
                    fillPaint.color = if (isEmphasis) colors.highlightColor else colors.baseTextColor
                    canvas.drawText(indexedWord.text, cursorX, baselineY, strokePaint)
                    canvas.drawText(indexedWord.text, cursorX, baselineY, fillPaint)
                }
                cursorX += wordW + spaceWidth
            }
        }
    }

    private fun wrapText(text: String, paint: Paint, maxWidth: Float): List<String> {
        val words = text.split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return emptyList()
        val lines = mutableListOf<String>()
        var current = StringBuilder()
        words.forEach { word ->
            val candidate = if (current.isEmpty()) word else "$current $word"
            if (paint.measureText(candidate) <= maxWidth) {
                current = StringBuilder(candidate)
            } else {
                if (current.isNotEmpty()) lines.add(current.toString())
                current = StringBuilder(word)
            }
        }
        if (current.isNotEmpty()) lines.add(current.toString())
        return lines
    }
}
