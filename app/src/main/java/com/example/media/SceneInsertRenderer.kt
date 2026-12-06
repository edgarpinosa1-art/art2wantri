package com.example.media

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Camera
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.util.LruCache
import com.example.data.local.SceneDimensionMode
import com.example.data.local.SceneIconType
import com.example.data.local.SceneInsertCue
import java.io.File
import kotlin.math.PI
import kotlin.math.sin

object SceneInsertRenderer {

    private val bitmapCache = object : LruCache<String, Bitmap>(6) {}

    private fun loadCachedBitmap(path: String?): Bitmap? {
        if (path.isNullOrBlank()) return null
        bitmapCache.get(path)?.let { if (!it.isRecycled) return it }
        val file = File(path)
        if (!file.exists()) return null
        return try {
            val decoded = BitmapFactory.decodeFile(file.absolutePath)
            if (decoded != null) {
                bitmapCache.put(path, decoded)
            }
            decoded
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Normalized elastic pop-in / hover / snap-out motion state for both Export Canvas & Preview.
     */
    data class MotionState(
        val scale: Float,
        val alpha: Float,
        val floatOffsetPx: Float,
        val parallaxDriftPx: Float,
        val tiltYDeg: Float,
        val tiltXDeg: Float
    )

    fun computeMotion(cue: SceneInsertCue, posMs: Long): MotionState {
        val elapsed = (posMs - cue.triggerOffsetMs).coerceAtLeast(0L).toFloat()
        val total = cue.durationMs.coerceAtLeast(1000L).toFloat()
        val remaining = (total - elapsed).coerceAtLeast(0f)

        val enterFrac = (elapsed / 280f).coerceIn(0f, 1f)
        val exitFrac = (remaining / 240f).coerceIn(0f, 1f)

        // Elastic overshoot settle on enter
        val enterScale = if (enterFrac < 1f) {
            val inv = 1f - enterFrac
            1f + 0.14f * sin(enterFrac * PI.toFloat()) - 0.85f * inv * inv
        } else {
            1f
        }
        val scale = (enterScale * (0.86f + 0.14f * exitFrac)).coerceIn(0.15f, 1.18f)
        val alpha = (enterFrac * 1.15f).coerceAtMost(1f) * exitFrac
        val wave = sin((elapsed / 420f) * PI.toFloat())

        return MotionState(
            scale = scale,
            alpha = alpha.coerceIn(0f, 1f),
            floatOffsetPx = wave * 7f,
            parallaxDriftPx = wave * 12f,
            tiltYDeg = when (cue.dimensionMode) {
                SceneDimensionMode.MODE_3D_DEPTH -> -12f + wave * 22f
                SceneDimensionMode.MODE_2_5D_PARALLAX -> -4f + wave * 7f
                SceneDimensionMode.MODE_2D_POP -> 0f
            },
            tiltXDeg = when (cue.dimensionMode) {
                SceneDimensionMode.MODE_3D_DEPTH -> 6f + wave * 5f
                SceneDimensionMode.MODE_2_5D_PARALLAX -> 2f
                SceneDimensionMode.MODE_2D_POP -> 0f
            }
        )
    }

    fun drawSceneInsert(
        canvas: Canvas,
        frameWidth: Float,
        frameHeight: Float,
        cue: SceneInsertCue,
        posMs: Long,
        colors: CaptionBitmapRenderer.StyleColors,
        displayTypeface: Typeface,
        bodyTypeface: Typeface
    ) {
        val motion = computeMotion(cue, posMs)
        if (motion.alpha <= 0.02f) return

        val photoBitmap = loadCachedBitmap(cue.localImagePath)
        val hasImage = photoBitmap != null

        val cardW = if (hasImage) frameWidth * 0.64f else frameWidth * 0.56f
        val cardH = if (hasImage) frameWidth * 0.44f else frameWidth * 0.19f
        val centerX = frameWidth * cue.placementX.coerceIn(0.32f, 0.68f)
        val centerY = frameHeight * cue.placementY.coerceIn(0.22f, 0.65f) + motion.floatOffsetPx

        val cardRect = RectF(-cardW / 2f, -cardH / 2f, cardW / 2f, cardH / 2f)

        canvas.save()
        canvas.translate(centerX, centerY)
        canvas.scale(motion.scale, motion.scale)

        when (cue.dimensionMode) {
            SceneDimensionMode.MODE_2D_POP -> {
                draw2DPopCard(
                    canvas = canvas,
                    rect = cardRect,
                    cue = cue,
                    photo = photoBitmap,
                    colors = colors,
                    displayTypeface = displayTypeface,
                    bodyTypeface = bodyTypeface,
                    alpha = motion.alpha
                )
            }
            SceneDimensionMode.MODE_2_5D_PARALLAX -> {
                draw25DParallaxCard(
                    canvas = canvas,
                    rect = cardRect,
                    cue = cue,
                    photo = photoBitmap,
                    colors = colors,
                    displayTypeface = displayTypeface,
                    bodyTypeface = bodyTypeface,
                    motion = motion
                )
            }
            SceneDimensionMode.MODE_3D_DEPTH -> {
                val camera = Camera()
                val matrix3D = Matrix()
                camera.save()
                camera.setLocation(0f, 0f, -18f)
                camera.rotateX(motion.tiltXDeg)
                camera.rotateY(motion.tiltYDeg)
                camera.getMatrix(matrix3D)
                camera.restore()

                // Draw extruded depth shadow backing slightly offset before 3D transform
                val depthPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = colors.highlightColor
                    alpha = (165 * motion.alpha).toInt()
                }
                val offsetSign = if (motion.tiltYDeg >= 0f) -1f else 1f
                val extrudeRect = RectF(
                    cardRect.left + offsetSign * 14f,
                    cardRect.top + 14f,
                    cardRect.right + offsetSign * 14f,
                    cardRect.bottom + 14f
                )
                canvas.save()
                canvas.concat(matrix3D)
                canvas.drawRoundRect(extrudeRect, 26f, 26f, depthPaint)

                drawCardFace(
                    canvas = canvas,
                    rect = cardRect,
                    cue = cue,
                    photo = photoBitmap,
                    colors = colors,
                    displayTypeface = displayTypeface,
                    bodyTypeface = bodyTypeface,
                    alpha = motion.alpha,
                    badgeLabel = "3D FX",
                    glowBorder = true
                )
                canvas.restore()
            }
        }

        canvas.restore()
    }

    private fun draw2DPopCard(
        canvas: Canvas,
        rect: RectF,
        cue: SceneInsertCue,
        photo: Bitmap?,
        colors: CaptionBitmapRenderer.StyleColors,
        displayTypeface: Typeface,
        bodyTypeface: Typeface,
        alpha: Float
    ) {
        // Hard Neo-Pop 2D drop plate
        val dropPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colors.highlightColor
            this.alpha = (230 * alpha).toInt()
        }
        val dropRect = RectF(rect.left + 10f, rect.top + 10f, rect.right + 10f, rect.bottom + 10f)
        canvas.drawRoundRect(dropRect, 22f, 22f, dropPaint)

        drawCardFace(
            canvas = canvas,
            rect = rect,
            cue = cue,
            photo = photo,
            colors = colors,
            displayTypeface = displayTypeface,
            bodyTypeface = bodyTypeface,
            alpha = alpha,
            badgeLabel = "2D POP",
            glowBorder = false
        )
    }

    private fun draw25DParallaxCard(
        canvas: Canvas,
        rect: RectF,
        cue: SceneInsertCue,
        photo: Bitmap?,
        colors: CaptionBitmapRenderer.StyleColors,
        displayTypeface: Typeface,
        bodyTypeface: Typeface,
        motion: MotionState
    ) {
        // Layer 1 (Back Parallax Depth Plate moving slower & opposite)
        val backShift = -motion.parallaxDriftPx * 0.7f
        val backPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb((190 * motion.alpha).toInt(), 18, 26, 38)
            style = Paint.Style.FILL
        }
        val backBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colors.highlightColor
            this.alpha = (160 * motion.alpha).toInt()
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }
        val backRect = RectF(
            rect.left + backShift - 16f,
            rect.top + 16f,
            rect.right + backShift + 16f,
            rect.bottom + 24f
        )
        canvas.save()
        canvas.rotate(-2.5f)
        canvas.drawRoundRect(backRect, 26f, 26f, backPaint)
        canvas.drawRoundRect(backRect, 26f, 26f, backBorderPaint)
        canvas.restore()

        // Layer 2 (Foreground Card drifting at 1.15x parallax speed)
        canvas.save()
        canvas.translate(motion.parallaxDriftPx * 0.55f, 0f)
        drawCardFace(
            canvas = canvas,
            rect = rect,
            cue = cue,
            photo = photo,
            colors = colors,
            displayTypeface = displayTypeface,
            bodyTypeface = bodyTypeface,
            alpha = motion.alpha,
            badgeLabel = "2.5D",
            glowBorder = true
        )
        canvas.restore()
    }

    private fun drawCardFace(
        canvas: Canvas,
        rect: RectF,
        cue: SceneInsertCue,
        photo: Bitmap?,
        colors: CaptionBitmapRenderer.StyleColors,
        displayTypeface: Typeface,
        bodyTypeface: Typeface,
        alpha: Float,
        badgeLabel: String,
        glowBorder: Boolean
    ) {
        val radius = 24f
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                rect.left, rect.top, rect.right, rect.bottom,
                Color.argb((242 * alpha).toInt(), 17, 21, 30),
                Color.argb((242 * alpha).toInt(), 10, 12, 18),
                Shader.TileMode.CLAMP
            )
            setShadowLayer(18f, 0f, 10f, Color.argb((160 * alpha).toInt(), 0, 0, 0))
        }
        canvas.drawRoundRect(rect, radius, radius, bgPaint)

        if (photo != null) {
            val imageArea = RectF(
                rect.left + 12f,
                rect.top + 12f,
                rect.right - 12f,
                rect.bottom - rect.height() * 0.34f
            )
            canvas.save()
            val clipPath = Path().apply {
                addRoundRect(imageArea, 16f, 16f, Path.Direction.CW)
            }
            canvas.clipPath(clipPath)
            val srcAspect = photo.width.toFloat() / photo.height.toFloat().coerceAtLeast(1f)
            val dstAspect = imageArea.width() / imageArea.height().coerceAtLeast(1f)
            val drawRect = if (srcAspect > dstAspect) {
                val scaledW = imageArea.height() * srcAspect
                val dx = (scaledW - imageArea.width()) / 2f
                RectF(imageArea.left - dx, imageArea.top, imageArea.right + dx, imageArea.bottom)
            } else {
                val scaledH = imageArea.width() / srcAspect
                val dy = (scaledH - imageArea.height()) / 2f
                RectF(imageArea.left, imageArea.top - dy, imageArea.right, imageArea.bottom + dy)
            }
            val imgPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                this.alpha = (255 * alpha).toInt()
            }
            canvas.drawBitmap(photo, null, drawRect, imgPaint)
            canvas.restore()

            // Top-left FX badge over image
            drawMiniBadge(
                canvas = canvas,
                left = imageArea.left + 10f,
                top = imageArea.top + 10f,
                label = badgeLabel,
                bgColor = colors.highlightColor,
                textColor = colors.activeWordTextColor,
                typeface = displayTypeface,
                alpha = alpha
            )

            // Headline + sublabel below photo
            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(displayTypeface, Typeface.BOLD)
                textSize = rect.width() * 0.072f
                color = Color.WHITE
                this.alpha = (255 * alpha).toInt()
            }
            val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(bodyTypeface, Typeface.NORMAL)
                textSize = rect.width() * 0.048f
                color = colors.highlightColor
                this.alpha = (235 * alpha).toInt()
            }
            val textX = rect.left + 18f
            val headlineY = imageArea.bottom + rect.height() * 0.145f
            canvas.drawText(cue.headline.uppercase().take(24), textX, headlineY, textPaint)
            if (cue.sublabel.isNotBlank()) {
                canvas.drawText(cue.sublabel.take(28), textX, headlineY + rect.height() * 0.115f, subPaint)
            }
        } else {
            // Kinetic Graphic Card (no external image needed)
            val iconCx = rect.left + rect.height() * 0.45f
            val iconCy = rect.centerY()
            val iconR = rect.height() * 0.27f
            val iconBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = colors.highlightColor
                this.alpha = (255 * alpha).toInt()
            }
            canvas.drawCircle(iconCx, iconCy, iconR, iconBgPaint)

            drawVectorGlyph(
                canvas = canvas,
                cx = iconCx,
                cy = iconCy,
                radius = iconR * 0.56f,
                iconType = cue.iconType,
                tintColor = colors.activeWordTextColor,
                alpha = alpha
            )

            val textX = iconCx + iconR + 16f
            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(displayTypeface, Typeface.BOLD)
                textSize = rect.height() * 0.27f
                color = Color.WHITE
                this.alpha = (255 * alpha).toInt()
            }
            val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(bodyTypeface, Typeface.BOLD)
                textSize = rect.height() * 0.17f
                color = colors.highlightColor
                this.alpha = (235 * alpha).toInt()
            }

            val topLabel = if (cue.sublabel.isNotBlank()) "$badgeLabel • ${cue.sublabel.uppercase()}" else badgeLabel
            canvas.drawText(topLabel.take(24), textX, rect.centerY() - rect.height() * 0.08f, subPaint)
            canvas.drawText(cue.headline.uppercase().take(20), textX, rect.centerY() + rect.height() * 0.22f, textPaint)
        }

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = if (glowBorder) 3.5f else 2.5f
            color = colors.highlightColor
            this.alpha = (220 * alpha).toInt()
        }
        canvas.drawRoundRect(rect, radius, radius, borderPaint)
    }

    private fun drawMiniBadge(
        canvas: Canvas,
        left: Float,
        top: Float,
        label: String,
        bgColor: Int,
        textColor: Int,
        typeface: Typeface,
        alpha: Float
    ) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.typeface = Typeface.create(typeface, Typeface.BOLD)
            textSize = 18f
            color = textColor
            this.alpha = (255 * alpha).toInt()
        }
        val tw = p.measureText(label)
        val badgeRect = RectF(left, top, left + tw + 18f, top + 28f)
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = bgColor
            this.alpha = (240 * alpha).toInt()
        }
        canvas.drawRoundRect(badgeRect, 8f, 8f, bg)
        canvas.drawText(label, left + 9f, top + 20f, p)
    }

    private fun drawVectorGlyph(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        radius: Float,
        iconType: SceneIconType,
        tintColor: Int,
        alpha: Float
    ) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = tintColor
            this.alpha = (255 * alpha).toInt()
            style = Paint.Style.STROKE
            strokeWidth = 4.2f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val path = Path()
        when (iconType) {
            SceneIconType.LIGHTNING -> {
                path.moveTo(cx + radius * 0.2f, cy - radius * 0.85f)
                path.lineTo(cx - radius * 0.45f, cy + radius * 0.05f)
                path.lineTo(cx + radius * 0.05f, cy + radius * 0.05f)
                path.lineTo(cx - radius * 0.2f, cy + radius * 0.85f)
                path.lineTo(cx + radius * 0.5f, cy - radius * 0.08f)
                path.lineTo(cx, cy - radius * 0.08f)
                path.close()
                paint.style = Paint.Style.FILL
            }
            SceneIconType.TRENDING, SceneIconType.STAT -> {
                path.moveTo(cx - radius * 0.75f, cy + radius * 0.45f)
                path.lineTo(cx - radius * 0.2f, cy - radius * 0.1f)
                path.lineTo(cx + radius * 0.15f, cy + radius * 0.2f)
                path.lineTo(cx + radius * 0.75f, cy - radius * 0.55f)
                path.moveTo(cx + radius * 0.35f, cy - radius * 0.55f)
                path.lineTo(cx + radius * 0.75f, cy - radius * 0.55f)
                path.lineTo(cx + radius * 0.75f, cy - radius * 0.15f)
            }
            SceneIconType.ROCKET -> {
                path.moveTo(cx, cy - radius * 0.85f)
                path.lineTo(cx + radius * 0.55f, cy + radius * 0.45f)
                path.lineTo(cx, cy + radius * 0.18f)
                path.lineTo(cx - radius * 0.55f, cy + radius * 0.45f)
                path.close()
                paint.style = Paint.Style.FILL
            }
            SceneIconType.TROPHY -> {
                path.moveTo(cx - radius * 0.55f, cy - radius * 0.6f)
                path.lineTo(cx + radius * 0.55f, cy - radius * 0.6f)
                path.lineTo(cx + radius * 0.35f, cy + radius * 0.1f)
                path.lineTo(cx - radius * 0.35f, cy + radius * 0.1f)
                path.close()
                path.moveTo(cx, cy + radius * 0.1f)
                path.lineTo(cx, cy + radius * 0.65f)
                path.moveTo(cx - radius * 0.4f, cy + radius * 0.65f)
                path.lineTo(cx + radius * 0.4f, cy + radius * 0.65f)
            }
            SceneIconType.QUOTE -> {
                path.moveTo(cx - radius * 0.6f, cy - radius * 0.4f)
                path.lineTo(cx - radius * 0.15f, cy - radius * 0.4f)
                path.lineTo(cx - radius * 0.3f, cy + radius * 0.4f)
                path.moveTo(cx + radius * 0.15f, cy - radius * 0.4f)
                path.lineTo(cx + radius * 0.6f, cy - radius * 0.4f)
                path.lineTo(cx + radius * 0.45f, cy + radius * 0.4f)
            }
            SceneIconType.SPARK -> {
                path.moveTo(cx, cy - radius * 0.85f)
                path.lineTo(cx + radius * 0.22f, cy - radius * 0.22f)
                path.lineTo(cx + radius * 0.85f, cy)
                path.lineTo(cx + radius * 0.22f, cy + radius * 0.22f)
                path.lineTo(cx, cy + radius * 0.85f)
                path.lineTo(cx - radius * 0.22f, cy + radius * 0.22f)
                path.lineTo(cx - radius * 0.85f, cy)
                path.lineTo(cx - radius * 0.22f, cy - radius * 0.22f)
                path.close()
                paint.style = Paint.Style.FILL
            }
        }
        canvas.drawPath(path, paint)
    }
}
