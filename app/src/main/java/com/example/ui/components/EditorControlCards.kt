package com.example.ui.components

import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.FramingMode
import com.example.data.local.SafeZoneGuide
import com.example.data.local.ViralClipEntity
import com.example.ui.FormatUtils
import com.example.ui.HookRegenUiState
import com.example.ui.theme.CarbonBorder
import com.example.ui.theme.CarbonElevated
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.CoralFlame
import com.example.ui.theme.HyperCyan
import com.example.ui.theme.HyperCyanContainer
import com.example.ui.theme.MutedSlate
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.StudioWhite
import com.example.ui.theme.VoltLime
import com.example.ui.theme.VoltLimeContainer
import kotlin.math.abs

@Composable
fun WaveformTrimCard(
    waveformBars: List<Float>,
    totalDurationMs: Long,
    clip: ViralClipEntity,
    onRangeChange: (Long, Long) -> Unit
) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = CarbonSurface,
        border = BorderStroke(1.dp, CarbonBorder)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Audio Energy Waveform & Trim",
                    style = MaterialTheme.typography.titleMedium,
                    color = StudioWhite
                )
                Text(
                    text = "${FormatUtils.formatDurationMs(clip.startTimeMs)} – ${FormatUtils.formatDurationMs(clip.endTimeMs)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = HyperCyan
                )
            }

            val bars = if (waveformBars.isEmpty()) List(40) { 0.35f } else waveformBars
            val safeTotal = totalDurationMs.coerceAtLeast(3000L).toFloat()
            val startFrac = (clip.startTimeMs / safeTotal).coerceIn(0f, 1f)
            val endFrac = (clip.endTimeMs / safeTotal).coerceIn(0f, 1f)

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                val count = bars.size.coerceAtLeast(1)
                val slotWidth = size.width / count
                val barWidth = (slotWidth * 0.62f).coerceAtLeast(3f)

                bars.forEachIndexed { idx, amp ->
                    val frac = idx.toFloat() / count.toFloat()
                    val inWindow = frac in startFrac..endFrac
                    val barHeight = (size.height * amp.coerceIn(0.12f, 1f)).coerceAtLeast(4f)
                    val x = idx * slotWidth + (slotWidth - barWidth) / 2f
                    val y = (size.height - barHeight) / 2f
                    drawRoundRect(
                        color = when {
                            inWindow && amp >= 0.7f -> VoltLime
                            inWindow -> HyperCyan
                            else -> CarbonBorder
                        },
                        topLeft = Offset(x, y),
                        size = Size(barWidth, barHeight),
                        cornerRadius = CornerRadius(4f, 4f)
                    )
                }
            }

            RangeSlider(
                value = clip.startTimeMs.toFloat().coerceIn(0f, safeTotal - 2000f)..
                    clip.endTimeMs.toFloat().coerceIn(2000f, safeTotal),
                onValueChange = { range ->
                    val newStart = range.start.toLong().coerceAtLeast(0L)
                    val newEnd = range.endInclusive.toLong().coerceAtLeast(newStart + 2000L)
                    onRangeChange(newStart, newEnd)
                },
                valueRange = 0f..safeTotal,
                colors = SliderDefaults.colors(
                    thumbColor = HyperCyan,
                    activeTrackColor = HyperCyan,
                    inactiveTrackColor = CarbonBorder
                )
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FramingAndSafeZoneCard(
    clip: ViralClipEntity,
    safeZoneGuide: SafeZoneGuide,
    onSelectFraming: (FramingMode) -> Unit,
    onSelectSafeZone: (SafeZoneGuide) -> Unit
) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = CarbonSurface,
        border = BorderStroke(1.dp, CarbonBorder)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "AI Smart Camera Framing",
                    style = MaterialTheme.typography.titleMedium,
                    color = StudioWhite
                )
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = HyperCyanContainer
                ) {
                    Text(
                        text = "${clip.detectedFacesCount} Faces Tracked",
                        style = MaterialTheme.typography.labelSmall,
                        color = HyperCyan,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FramingMode.entries.forEach { mode ->
                    val selected = clip.framingPreset() == mode
                    FilterChip(
                        selected = selected,
                        onClick = { onSelectFraming(mode) },
                        modifier = Modifier.testTag("framing_${mode.name}"),
                        label = { Text(mode.label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = VoltLimeContainer,
                            selectedLabelColor = VoltLime,
                            containerColor = CarbonElevated,
                            labelColor = MutedSlate
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = selected,
                            selectedBorderColor = VoltLime,
                            borderColor = CarbonBorder
                        )
                    )
                }
            }

            Text(
                text = "Preview Safe-Zone Guide",
                style = MaterialTheme.typography.labelLarge,
                color = MutedSlate
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SafeZoneGuide.entries.forEach { guide ->
                    val selected = safeZoneGuide == guide
                    FilterChip(
                        selected = selected,
                        onClick = { onSelectSafeZone(guide) },
                        label = { Text(guide.label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = HyperCyanContainer,
                            selectedLabelColor = HyperCyan,
                            containerColor = CarbonElevated,
                            labelColor = MutedSlate
                        )
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AudioAndPacingCard(
    clip: ViralClipEntity,
    onSpeedChange: (Float) -> Unit,
    onVoiceBoostChange: (Boolean) -> Unit,
    onPickBgm: () -> Unit,
    onBgmVolumeChange: (Float) -> Unit,
    onClearBgm: () -> Unit
) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = CarbonSurface,
        border = BorderStroke(1.dp, CarbonBorder)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Retention Pacing & Audio Mix",
                style = MaterialTheme.typography.titleMedium,
                color = StudioWhite
            )

            Text(
                text = "Retention Speed Boost",
                style = MaterialTheme.typography.labelLarge,
                color = MutedSlate
            )
            val speeds = listOf(1.0f, 1.1f, 1.15f, 1.25f)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                speeds.forEach { spd ->
                    val selected = abs(clip.playbackSpeed - spd) < 0.02f
                    FilterChip(
                        selected = selected,
                        onClick = { onSpeedChange(spd) },
                        label = { Text("${spd}x") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = HyperCyan,
                            selectedLabelColor = ObsidianBg,
                            containerColor = CarbonElevated,
                            labelColor = StudioWhite
                        )
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Studio Voice Boost (+25%)",
                        style = MaterialTheme.typography.bodyLarge,
                        color = StudioWhite
                    )
                    Text(
                        text = "Keeps dialogue crisp above background music",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MutedSlate
                    )
                }
                Switch(
                    checked = clip.voiceBoostEnabled,
                    onCheckedChange = onVoiceBoostChange,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = ObsidianBg,
                        checkedTrackColor = VoltLime
                    )
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onPickBgm,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("pick_bgm_button"),
                    border = BorderStroke(1.dp, HyperCyan),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = HyperCyan)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.LibraryMusic,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (clip.bgmUri.isNullOrBlank()) "Add Background Music (MP3)" else "Change BGM Track"
                    )
                }
                if (!clip.bgmUri.isNullOrBlank()) {
                    IconButton(onClick = onClearBgm) {
                        Icon(
                            imageVector = Icons.Rounded.Clear,
                            contentDescription = "Remove BGM",
                            tint = CoralFlame
                        )
                    }
                }
            }

            if (!clip.bgmUri.isNullOrBlank()) {
                val pct = (clip.bgmVolume * 100).toInt()
                Text(
                    text = "BGM Auto-Duck Volume: $pct%",
                    style = MaterialTheme.typography.labelMedium,
                    color = HyperCyan
                )
                Slider(
                    value = clip.bgmVolume.coerceIn(0.05f, 0.5f),
                    onValueChange = onBgmVolumeChange,
                    valueRange = 0.05f..0.5f,
                    colors = SliderDefaults.colors(
                        thumbColor = HyperCyan,
                        activeTrackColor = HyperCyan,
                        inactiveTrackColor = CarbonBorder
                    )
                )
            }
        }
    }
}

@Composable
fun ViralScorecardAndHookRewriter(
    clip: ViralClipEntity,
    hookRegenState: HookRegenUiState,
    onRegenerateHooks: () -> Unit,
    onApplyHook: (String) -> Unit
) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = CarbonSurface,
        border = BorderStroke(1.dp, CarbonBorder)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "S-Tier Viral Breakdown",
                style = MaterialTheme.typography.titleMedium,
                color = StudioWhite
            )
            ScoreBarRow(label = "Hook Power", score = clip.hookScore, color = CoralFlame)
            ScoreBarRow(label = "Retention Pace", score = clip.pacingScore, color = VoltLime)
            ScoreBarRow(label = "Audio/Visual Clarity", score = clip.clarityScore, color = HyperCyan)

            OutlinedButton(
                onClick = onRegenerateHooks,
                enabled = hookRegenState !is HookRegenUiState.Loading,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("ai_regen_hooks_button"),
                border = BorderStroke(1.dp, VoltLime),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = VoltLime)
            ) {
                if (hookRegenState is HookRegenUiState.Loading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        color = VoltLime,
                        strokeWidth = 2.dp
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text("AI Rewrite 3 Viral Hook Ideas")
            }

            if (hookRegenState is HookRegenUiState.Suggestions) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Tap any AI hook to apply:",
                        style = MaterialTheme.typography.labelSmall,
                        color = MutedSlate
                    )
                    hookRegenState.hooks.forEach { idea ->
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onApplyHook(idea) },
                            shape = RoundedCornerShape(10.dp),
                            color = VoltLimeContainer,
                            border = BorderStroke(1.dp, VoltLime.copy(alpha = 0.5f))
                        ) {
                            Text(
                                text = idea.uppercase(),
                                style = MaterialTheme.typography.labelMedium,
                                color = VoltLime,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                            )
                        }
                    }
                }
            } else if (hookRegenState is HookRegenUiState.Error) {
                Text(
                    text = hookRegenState.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = CoralFlame
                )
            }
        }
    }
}

@Composable
private fun ScoreBarRow(
    label: String,
    score: Int,
    color: androidx.compose.ui.graphics.Color
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MutedSlate
            )
            Text(
                text = "$score/100",
                style = MaterialTheme.typography.labelMedium,
                color = color
            )
        }
        LinearProgressIndicator(
            progress = { (score / 100f).coerceIn(0f, 1f) },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp)),
            color = color,
            trackColor = CarbonElevated
        )
    }
}
