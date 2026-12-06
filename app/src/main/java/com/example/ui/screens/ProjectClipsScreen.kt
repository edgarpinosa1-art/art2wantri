package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesomeMotion
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Face
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.ClipProjectEntity
import com.example.data.local.FramingMode
import com.example.data.local.ViralClipEntity
import com.example.ui.BatchExportUiState
import com.example.ui.FormatUtils
import com.example.ui.components.LocalThumbnailImage
import com.example.ui.components.ViralScoreBadge
import com.example.ui.theme.CarbonBorder
import com.example.ui.theme.CarbonElevated
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.CoralContainer
import com.example.ui.theme.CoralFlame
import com.example.ui.theme.HyperCyan
import com.example.ui.theme.HyperCyanContainer
import com.example.ui.theme.MutedSlate
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.StudioWhite
import com.example.ui.theme.SuccessEmerald
import com.example.ui.theme.VoltLime
import com.example.ui.theme.VoltLimeContainer

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProjectClipsScreen(
    project: ClipProjectEntity?,
    clips: List<ViralClipEntity>,
    batchExportState: BatchExportUiState,
    onBack: () -> Unit,
    onOpenClipEditor: (Long) -> Unit,
    onExportAllClips: () -> Unit,
    onCancelBatchExport: () -> Unit,
    onDismissBatchStatus: () -> Unit
) {
    Scaffold(
        containerColor = ObsidianBg,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = project?.title ?: "Detected Clips",
                            style = MaterialTheme.typography.titleLarge,
                            color = StudioWhite,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (project != null) {
                            Text(
                                text = "${clips.size} AI-ranked clips • ${project.detectedLanguage}",
                                style = MaterialTheme.typography.labelSmall,
                                color = HyperCyan
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("project_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back),
                            tint = StudioWhite
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = ObsidianBg)
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 640.dp),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (project != null) {
                    item {
                        ProjectSummaryBanner(
                            project = project,
                            clipCount = clips.size,
                            batchExportState = batchExportState,
                            onExportAllClips = onExportAllClips,
                            onCancelBatchExport = onCancelBatchExport,
                            onDismissBatchStatus = onDismissBatchStatus
                        )
                    }
                }

                itemsIndexed(clips, key = { _, clip -> clip.id }) { index, clip ->
                    ViralClipCard(
                        rank = index + 1,
                        clip = clip,
                        onClick = { onOpenClipEditor(clip.id) }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProjectSummaryBanner(
    project: ClipProjectEntity,
    clipCount: Int,
    batchExportState: BatchExportUiState,
    onExportAllClips: () -> Unit,
    onCancelBatchExport: () -> Unit,
    onDismissBatchStatus: () -> Unit
) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = CarbonSurface,
        border = BorderStroke(1.dp, CarbonBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                LocalThumbnailImage(
                    path = project.thumbnailPath,
                    contentDescription = project.title,
                    modifier = Modifier
                        .size(width = 88.dp, height = 64.dp)
                        .clip(RoundedCornerShape(10.dp))
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Source: ${FormatUtils.formatDurationMs(project.durationMs)} • ${project.width}×${project.height}",
                        style = MaterialTheme.typography.labelMedium,
                        color = StudioWhite
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = HyperCyanContainer
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Translate,
                                    contentDescription = null,
                                    tint = HyperCyan,
                                    modifier = Modifier.size(12.dp)
                                )
                                Text(
                                    text = project.detectedLanguage,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = HyperCyan
                                )
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = CarbonElevated
                        ) {
                            Text(
                                text = "${project.minDurationSec}–${project.maxDurationSec}s window",
                                style = MaterialTheme.typography.labelSmall,
                                color = MutedSlate,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
            }

            when (batchExportState) {
                is BatchExportUiState.Running -> {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Batch ${batchExportState.currentIndex}/${batchExportState.totalCount}: ${batchExportState.clipTitle}",
                                style = MaterialTheme.typography.labelMedium,
                                color = HyperCyan,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "${batchExportState.progressPercent}%",
                                style = MaterialTheme.typography.labelMedium,
                                color = VoltLime
                            )
                        }
                        LinearProgressIndicator(
                            progress = { (batchExportState.progressPercent / 100f).coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp)),
                            color = VoltLime,
                            trackColor = CarbonElevated
                        )
                        OutlinedButton(
                            onClick = onCancelBatchExport,
                            modifier = Modifier.fillMaxWidth(),
                            border = BorderStroke(1.dp, CoralFlame)
                        ) {
                            Text("Cancel Batch Export", color = CoralFlame)
                        }
                    }
                }

                is BatchExportUiState.Completed -> {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = VoltLimeContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onDismissBatchStatus() }
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = SuccessEmerald,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "All ${batchExportState.exportedCount} S-Tier 9:16 clips saved to Gallery!",
                                style = MaterialTheme.typography.labelLarge,
                                color = SuccessEmerald
                            )
                        }
                    }
                }

                is BatchExportUiState.Error -> {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = CoralContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onDismissBatchStatus() }
                    ) {
                        Text(
                            text = batchExportState.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = CoralFlame,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                is BatchExportUiState.Idle -> {
                    if (clipCount > 0) {
                        Button(
                            onClick = onExportAllClips,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("export_all_clips_button"),
                            shape = MaterialTheme.shapes.medium,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = VoltLime,
                                contentColor = ObsidianBg
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesomeMotion,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Export All $clipCount Clips to Gallery",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ViralClipCard(
    rank: Int,
    clip: ViralClipEntity,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .clickable(onClick = onClick)
            .testTag("viral_clip_card_${clip.id}"),
        shape = MaterialTheme.shapes.large,
        color = CarbonSurface,
        border = BorderStroke(1.dp, if (clip.viralScore >= 90) VoltLime.copy(alpha = 0.45f) else CarbonBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(CarbonElevated),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "#$rank",
                            style = MaterialTheme.typography.labelMedium,
                            color = StudioWhite,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    ViralScoreBadge(score = clip.viralScore, tierLabel = clip.tierLabel)
                }

                if (!clip.exportedUri.isNullOrBlank()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = "Exported",
                            tint = SuccessEmerald,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Exported",
                            style = MaterialTheme.typography.labelSmall,
                            color = SuccessEmerald
                        )
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = VoltLimeContainer
            ) {
                Text(
                    text = "HOOK: ${clip.hookBannerText.uppercase()}",
                    style = MaterialTheme.typography.labelMedium,
                    color = VoltLime,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }

            Text(
                text = clip.title,
                style = MaterialTheme.typography.titleLarge,
                color = StudioWhite
            )

            Text(
                text = clip.reason,
                style = MaterialTheme.typography.bodyMedium,
                color = MutedSlate
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val framingLabel = when (clip.framingPreset()) {
                    FramingMode.AUTO_FOLLOW -> "Auto-Follow (${clip.detectedFacesCount.coerceAtLeast(1)} Face)"
                    FramingMode.DUAL_SPLIT -> "2-Person Split (${clip.detectedFacesCount} Faces)"
                    FramingMode.CENTER_CROP -> "Center 9:16"
                }
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = HyperCyanContainer
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Face,
                            contentDescription = null,
                            tint = HyperCyan,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = framingLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = HyperCyan
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = CarbonElevated
                ) {
                    Text(
                        text = "Hook ${clip.hookScore} • Pace ${clip.pacingScore} • Clarity ${clip.clarityScore}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MutedSlate,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Schedule,
                        contentDescription = null,
                        tint = HyperCyan,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "${FormatUtils.formatDurationMs(clip.startTimeMs)} → ${FormatUtils.formatDurationMs(clip.endTimeMs)} (${FormatUtils.formatDurationMs(clip.clipDurationMs)})",
                        style = MaterialTheme.typography.labelMedium,
                        color = HyperCyan
                    )
                }

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = VoltLime
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = null,
                            tint = ObsidianBg,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = "Open Studio",
                            style = MaterialTheme.typography.labelLarge,
                            color = ObsidianBg,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}
