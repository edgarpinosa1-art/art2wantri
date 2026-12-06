package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.InsertChart
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import com.example.R
import com.example.data.local.CaptionPosition
import com.example.data.local.CaptionSegment
import com.example.data.local.CaptionStylePreset
import com.example.data.local.FramingMode
import com.example.data.local.SafeZoneGuide
import com.example.data.local.SceneDimensionMode
import com.example.data.local.SceneIconType
import com.example.data.local.SceneInsertCue
import com.example.data.local.ViralClipEntity
import com.example.media.CaptionBitmapRenderer
import com.example.media.SceneInsertRenderer
import com.example.ui.FormatUtils
import com.example.ui.theme.CarbonBorder
import com.example.ui.theme.CarbonElevated
import com.example.ui.theme.CoralFlame
import com.example.ui.theme.HyperCyan
import com.example.ui.theme.MutedSlate
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.PlusJakartaSansFontFamily
import com.example.ui.theme.SpaceGroteskFontFamily
import com.example.ui.theme.StudioWhite
import com.example.ui.theme.VoltLime
import java.io.File
import kotlin.math.roundToInt

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun VerticalPreviewStage(
    player: Player,
    clip: ViralClipEntity,
    sourceAspect: Float,
    relativePosMs: Long,
    isPlaying: Boolean,
    safeZoneGuide: SafeZoneGuide,
    onTogglePlay: () -> Unit,
    onSeekRelativeMs: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val segments = clip.parsedCaptions()
    val activeSegment = segments.firstOrNull {
        relativePosMs in it.startOffsetMs..it.endOffsetMs
    }
    val activeWordIdx = if (activeSegment != null && clip.karaokeMode) {
        CaptionBitmapRenderer.activeWordIndex(activeSegment, relativePosMs)
    } else {
        -1
    }

    val style = clip.stylePreset()
    val framing = clip.framingPreset()
    val hookZoomScale = if (clip.punchZoomEnabled && relativePosMs <= 1500L) {
        1.08f - (0.08f * (relativePosMs.coerceAtLeast(0L) / 1500f))
    } else {
        1.0f
    }

    val targetAspect = 9f / 16f
    val panFactor = if (framing == FramingMode.AUTO_FOLLOW && sourceAspect > targetAspect + 0.05f) {
        val faceNormX = clip.interpolatedPrimaryX(relativePosMs)
        val extraWidthRatio = ((sourceAspect / targetAspect) - 1f).coerceIn(0f, 1.8f)
        ((0.5f - faceNormX) * extraWidthRatio).coerceIn(-0.45f, 0.45f)
    } else {
        0f
    }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.68f)
                .aspectRatio(9f / 16f),
            shape = RoundedCornerShape(22.dp),
            color = ObsidianBg,
            border = BorderStroke(1.5.dp, CarbonBorder)
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(22.dp))
                    .clickable(onClick = onTogglePlay)
            ) {
                val frameWidthPx = constraints.maxWidth.toFloat()

                AndroidView(
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            this.player = player
                            useController = false
                            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                        }
                    },
                    update = { view ->
                        if (view.player !== player) {
                            view.player = player
                        }
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = hookZoomScale
                            scaleY = hookZoomScale
                            translationX = frameWidthPx * panFactor
                        }
                )

                // 2-Person Split-Screen Preview Guide
                if (framing == FramingMode.DUAL_SPLIT) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .fillMaxWidth()
                            .height(2.5.dp)
                            .background(VoltLime.copy(alpha = 0.85f))
                    )
                    Surface(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp),
                        shape = RoundedCornerShape(6.dp),
                        color = ObsidianBg.copy(alpha = 0.72f)
                    ) {
                        Text(
                            text = "2-CAM SPLIT ON EXPORT",
                            style = MaterialTheme.typography.labelSmall,
                            color = HyperCyan,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                        )
                    }
                } else if (framing == FramingMode.AUTO_FOLLOW) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp),
                        shape = RoundedCornerShape(6.dp),
                        color = ObsidianBg.copy(alpha = 0.65f)
                    ) {
                        Text(
                            text = "FACE TRACK",
                            style = MaterialTheme.typography.labelSmall,
                            color = VoltLime,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                        )
                    }
                }

                // Top Hook Banner Overlay
                if (clip.showHookBanner && clip.hookBannerText.isNotBlank()) {
                    HookBannerOverlay(
                        text = clip.hookBannerText,
                        preset = style,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 30.dp, start = 14.dp, end = 14.dp)
                    )
                }

                // 2D / 2.5D / 3D Kinetic Scene Insert + B-Roll Overlay
                val activeCue = if (clip.showSceneInserts) {
                    clip.parsedSceneInserts().firstOrNull {
                        relativePosMs in it.triggerOffsetMs..(it.triggerOffsetMs + it.durationMs)
                    }
                } else {
                    null
                }
                if (activeCue != null) {
                    SceneInsertPreviewCard(
                        cue = activeCue,
                        posMs = relativePosMs,
                        preset = style,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 82.dp, start = 18.dp, end = 18.dp)
                    )
                }

                // Dynamic Karaoke Captions Overlay
                val captionAlignment = when (
                    if (framing == FramingMode.DUAL_SPLIT) CaptionPosition.CENTER else clip.captionPositionPreset()
                ) {
                    CaptionPosition.BOTTOM -> Alignment.BottomCenter
                    CaptionPosition.CENTER -> Alignment.Center
                    CaptionPosition.TOP_MID -> Alignment.TopCenter
                }
                val captionPadding = when (
                    if (framing == FramingMode.DUAL_SPLIT) CaptionPosition.CENTER else clip.captionPositionPreset()
                ) {
                    CaptionPosition.BOTTOM -> Modifier.padding(bottom = 44.dp, start = 12.dp, end = 12.dp)
                    CaptionPosition.CENTER -> Modifier.padding(horizontal = 12.dp)
                    CaptionPosition.TOP_MID -> Modifier.padding(top = 92.dp, start = 12.dp, end = 12.dp)
                }

                if (clip.showCaptions && activeSegment != null) {
                    AnimatedContent(
                        targetState = activeSegment,
                        transitionSpec = {
                            (fadeIn() + scaleIn(initialScale = 0.92f)) togetherWith fadeOut()
                        },
                        label = "dynamic_captions",
                        modifier = Modifier
                            .align(captionAlignment)
                            .then(captionPadding)
                    ) { segment ->
                        DynamicCaptionOverlay(
                            segment = segment,
                            activeWordIndex = activeWordIdx,
                            preset = style
                        )
                    }
                }

                // TikTok / YT Shorts Safe-Zone Guide (Preview Only)
                if (safeZoneGuide != SafeZoneGuide.NONE) {
                    SafeZonePreviewOverlay(
                        guide = safeZoneGuide,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                if (!isPlaying) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(ObsidianBg.copy(alpha = 0.72f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = stringResource(R.string.cd_play_pause),
                            tint = VoltLime,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                }
            }
        }

        // Playback Controls Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            IconButton(
                onClick = onTogglePlay,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("editor_play_pause_button")
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = stringResource(R.string.cd_play_pause),
                    tint = VoltLime
                )
            }

            Text(
                text = FormatUtils.formatDurationMs(relativePosMs),
                style = MaterialTheme.typography.labelMedium,
                color = StudioWhite
            )

            val clipDuration = clip.clipDurationMs.toFloat().coerceAtLeast(1000f)
            Slider(
                value = relativePosMs.toFloat().coerceIn(0f, clipDuration),
                onValueChange = { onSeekRelativeMs(it.toLong()) },
                valueRange = 0f..clipDuration,
                modifier = Modifier.weight(1f),
                colors = SliderDefaults.colors(
                    thumbColor = VoltLime,
                    activeTrackColor = VoltLime,
                    inactiveTrackColor = CarbonElevated
                )
            )

            Text(
                text = FormatUtils.formatDurationMs(clip.clipDurationMs),
                style = MaterialTheme.typography.labelMedium,
                color = MutedSlate
            )
        }
    }
}

@Composable
private fun SafeZonePreviewOverlay(
    guide: SafeZoneGuide,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier.padding(10.dp)) {
        // Right action rail (Like, Comment, Share)
        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(bottom = 52.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.FavoriteBorder,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.55f),
                modifier = Modifier.size(20.dp)
            )
            Icon(
                imageVector = Icons.Rounded.ChatBubbleOutline,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.55f),
                modifier = Modifier.size(19.dp)
            )
            Icon(
                imageVector = Icons.Rounded.Share,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.55f),
                modifier = Modifier.size(19.dp)
            )
        }

        // Bottom caption / description unsafe zone indicator
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth(0.76f)
                .height(34.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(CoralFlame.copy(alpha = 0.22f))
                .padding(horizontal = 8.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Text(
                text = "${guide.label} Safe-Zone Area",
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.78f)
            )
        }
    }
}

@Composable
private fun HookBannerOverlay(
    text: String,
    preset: CaptionStylePreset,
    modifier: Modifier = Modifier
) {
    val (bg, fg) = when (preset) {
        CaptionStylePreset.HORMOZI_VOLT -> VoltLime to ObsidianBg
        CaptionStylePreset.CYBER_CYAN -> HyperCyan to ObsidianBg
        CaptionStylePreset.CORAL_PUNCH -> CoralFlame to Color.White
        CaptionStylePreset.CLEAN_MINIMAL -> CarbonElevated.copy(alpha = 0.9f) to StudioWhite
    }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = bg,
        shadowElevation = 6.dp
    ) {
        Text(
            text = text.uppercase(),
            fontFamily = SpaceGroteskFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp,
            lineHeight = 16.sp,
            color = fg,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        )
    }
}

@kotlin.OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DynamicCaptionOverlay(
    segment: CaptionSegment,
    activeWordIndex: Int,
    preset: CaptionStylePreset
) {
    val highlightColor = when (preset) {
        CaptionStylePreset.HORMOZI_VOLT -> VoltLime
        CaptionStylePreset.CYBER_CYAN -> HyperCyan
        CaptionStylePreset.CORAL_PUNCH -> CoralFlame
        CaptionStylePreset.CLEAN_MINIMAL -> Color(0xFFFFD166)
    }
    val activeTextColor = when (preset) {
        CaptionStylePreset.CORAL_PUNCH -> Color.White
        else -> ObsidianBg
    }

    val normalizedEmphasis = segment.emphasisWord.trim().lowercase()
        .replace(Regex("[^a-z0-9]"), "")
    val words = segment.text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = ObsidianBg.copy(alpha = 0.74f)
    ) {
        FlowRow(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.Center,
            verticalArrangement = Arrangement.Center
        ) {
            words.forEachIndexed { idx, word ->
                val cleanWord = word.lowercase().replace(Regex("[^a-z0-9]"), "")
                val isEmphasis = normalizedEmphasis.isNotEmpty() &&
                    (cleanWord == normalizedEmphasis || cleanWord.contains(normalizedEmphasis))
                val isKaraoke = idx == activeWordIndex

                if (isKaraoke) {
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 2.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(highlightColor)
                            .padding(horizontal = 4.dp, vertical = 1.dp)
                    ) {
                        Text(
                            text = word.uppercase(),
                            fontFamily = PlusJakartaSansFontFamily,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 16.sp,
                            color = activeTextColor
                        )
                    }
                } else {
                    Text(
                        text = "${word.uppercase()} ",
                        fontFamily = PlusJakartaSansFontFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 16.sp,
                        color = if (isEmphasis) highlightColor else Color.White,
                        style = MaterialTheme.typography.titleMedium.copy(
                            shadow = Shadow(
                                color = Color.Black,
                                offset = Offset(2f, 2f),
                                blurRadius = 4f
                            )
                        )
                    )
                }
            }
        }
    }
}

@Composable
private fun SceneInsertPreviewCard(
    cue: SceneInsertCue,
    posMs: Long,
    preset: CaptionStylePreset,
    modifier: Modifier = Modifier
) {
    val accent = when (preset) {
        CaptionStylePreset.HORMOZI_VOLT -> VoltLime
        CaptionStylePreset.CYBER_CYAN -> HyperCyan
        CaptionStylePreset.CORAL_PUNCH -> CoralFlame
        CaptionStylePreset.CLEAN_MINIMAL -> Color(0xFFFFD166)
    }
    val badgeTextColor = when (preset) {
        CaptionStylePreset.CORAL_PUNCH -> Color.White
        else -> ObsidianBg
    }
    val motion = SceneInsertRenderer.computeMotion(cue, posMs)
    if (motion.alpha <= 0.02f) return

    val imageBitmap = remember(cue.localImagePath) {
        val path = cue.localImagePath ?: return@remember null
        val file = File(path)
        if (!file.exists()) return@remember null
        BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap()
    }

    val iconVector = when (cue.iconType) {
        SceneIconType.ROCKET -> Icons.Rounded.RocketLaunch
        SceneIconType.TRENDING -> Icons.Rounded.TrendingUp
        SceneIconType.LIGHTNING -> Icons.Rounded.Bolt
        SceneIconType.TROPHY -> Icons.Rounded.EmojiEvents
        SceneIconType.SPARK -> Icons.Rounded.AutoAwesome
        SceneIconType.QUOTE -> Icons.Rounded.FormatQuote
        SceneIconType.STAT -> Icons.Rounded.InsertChart
    }

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = motion.scale
                scaleY = motion.scale
                alpha = motion.alpha
                translationY = motion.floatOffsetPx
            },
        contentAlignment = Alignment.Center
    ) {
        // Depth backplate for 2D hard-shadow / 2.5D parallax / 3D extruded bevel
        if (cue.dimensionMode == SceneDimensionMode.MODE_2_5D_PARALLAX) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth(0.84f)
                    .height(if (imageBitmap != null) 128.dp else 56.dp)
                    .offset {
                        IntOffset(
                            x = (-motion.parallaxDriftPx * 0.7f).roundToInt(),
                            y = 10
                        )
                    }
                    .graphicsLayer { rotationZ = -2.5f },
                shape = RoundedCornerShape(14.dp),
                color = Color(0xFF121A26).copy(alpha = 0.85f),
                border = BorderStroke(1.5.dp, accent.copy(alpha = 0.7f))
            ) {}
        } else {
            val offsetDp = if (cue.dimensionMode == SceneDimensionMode.MODE_3D_DEPTH) 6.dp else 4.dp
            Surface(
                modifier = Modifier
                    .fillMaxWidth(0.82f)
                    .height(if (imageBitmap != null) 126.dp else 54.dp)
                    .offset(x = offsetDp, y = offsetDp)
                    .graphicsLayer {
                        if (cue.dimensionMode == SceneDimensionMode.MODE_3D_DEPTH) {
                            rotationY = motion.tiltYDeg
                            rotationX = motion.tiltXDeg
                            cameraDistance = 14f * density
                        }
                    },
                shape = RoundedCornerShape(14.dp),
                color = accent.copy(alpha = 0.85f)
            ) {}
        }

        // Main foreground card
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.82f)
                .graphicsLayer {
                    if (cue.dimensionMode == SceneDimensionMode.MODE_2_5D_PARALLAX) {
                        translationX = motion.parallaxDriftPx * 0.55f
                    } else if (cue.dimensionMode == SceneDimensionMode.MODE_3D_DEPTH) {
                        rotationY = motion.tiltYDeg
                        rotationX = motion.tiltXDeg
                        cameraDistance = 14f * density
                    }
                },
            shape = RoundedCornerShape(14.dp),
            color = ObsidianBg,
            border = BorderStroke(1.5.dp, accent),
            shadowElevation = 10.dp
        ) {
            Box(
                modifier = Modifier.background(
                    Brush.linearGradient(
                        listOf(Color(0xFF141925), Color(0xFF0A0C12))
                    )
                )
            ) {
                if (imageBitmap != null) {
                    Column(modifier = Modifier.padding(8.dp)) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(84.dp)
                                .clip(RoundedCornerShape(10.dp))
                        ) {
                            Image(
                                bitmap = imageBitmap,
                                contentDescription = cue.headline,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            Surface(
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(6.dp),
                                shape = RoundedCornerShape(5.dp),
                                color = accent
                            ) {
                                Text(
                                    text = cue.dimensionMode.badge,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = badgeTextColor,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = cue.headline.uppercase(),
                            fontFamily = SpaceGroteskFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = StudioWhite,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (cue.sublabel.isNotBlank()) {
                            Text(
                                text = cue.sublabel,
                                fontFamily = PlusJakartaSansFontFamily,
                                fontSize = 10.sp,
                                color = accent,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(accent),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = iconVector,
                                contentDescription = null,
                                tint = badgeTextColor,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (cue.sublabel.isNotBlank()) {
                                    "${cue.dimensionMode.badge} • ${cue.sublabel.uppercase()}"
                                } else {
                                    cue.dimensionMode.badge
                                },
                                fontFamily = PlusJakartaSansFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.sp,
                                color = accent,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = cue.headline.uppercase(),
                                fontFamily = SpaceGroteskFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = StudioWhite,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}
