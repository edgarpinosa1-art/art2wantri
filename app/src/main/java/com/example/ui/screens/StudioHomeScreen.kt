package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.OfflineBolt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.VideoCall
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ai.InstalledOfflineModel
import com.example.ai.ModelDownloadState
import com.example.data.local.ClipProjectEntity
import com.example.data.local.ExportedClipEntity
import com.example.ui.FormatUtils
import com.example.ui.components.LocalThumbnailImage
import com.example.ui.components.ViralScoreBadge
import com.example.ui.theme.CarbonBorder
import com.example.ui.theme.CarbonElevated
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.HyperCyan
import com.example.ui.theme.HyperCyanContainer
import com.example.ui.theme.MutedSlate
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.StudioWhite
import com.example.ui.theme.VoltLime
import com.example.ui.theme.VoltLimeContainer

@Composable
fun StudioHomeScreen(
    projects: List<ClipProjectEntity>,
    exports: List<ExportedClipEntity>,
    activeOfflineModel: InstalledOfflineModel?,
    modelDownloadState: ModelDownloadState,
    onPickVideoUri: (Uri) -> Unit,
    onOpenProject: (Long) -> Unit,
    onDeleteProject: (Long) -> Unit,
    onOpenExportsTab: () -> Unit,
    onOpenOfflineModels: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = { uri ->
            if (uri != null) onPickVideoUri(uri)
        }
    )

    val documentPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri ->
            if (uri != null) onPickVideoUri(uri)
        }
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBg),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 640.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            item {
                StudioHeroCard(
                    onPickGallery = {
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                        )
                    },
                    onBrowseFiles = {
                        documentPickerLauncher.launch(arrayOf("video/mp4", "video/*"))
                    }
                )
            }

            item {
                OfflineModelQuickCard(
                    activeModel = activeOfflineModel,
                    downloadState = modelDownloadState,
                    onClick = onOpenOfflineModels
                )
            }

            if (exports.isNotEmpty()) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.section_quick_exports),
                            style = MaterialTheme.typography.titleLarge,
                            color = StudioWhite
                        )
                        Text(
                            text = "View All (${exports.size})",
                            style = MaterialTheme.typography.labelLarge,
                            color = HyperCyan,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { onOpenExportsTab() }
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                        )
                    }
                }

                item {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(exports.take(5), key = { it.id }) { exported ->
                            QuickExportCard(
                                export = exported,
                                onShare = {
                                    FormatUtils.shareVideoUri(
                                        context = context,
                                        uri = Uri.parse(exported.outputUri),
                                        captionText = exported.tiktokCaption
                                    )
                                }
                            )
                        }
                    }
                }
            }

            item {
                Text(
                    text = stringResource(R.string.section_recent_projects),
                    style = MaterialTheme.typography.titleLarge,
                    color = StudioWhite
                )
            }

            if (projects.isEmpty()) {
                item {
                    EmptyProjectsCard()
                }
            } else {
                items(projects, key = { it.id }) { project ->
                    ProjectRowCard(
                        project = project,
                        onClick = { onOpenProject(project.id) },
                        onDelete = { onDeleteProject(project.id) }
                    )
                }
            }
        }
    }
}

@Composable
private fun StudioHeroCard(
    onPickGallery: () -> Unit,
    onBrowseFiles: () -> Unit
) {
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = CarbonSurface,
        border = BorderStroke(1.dp, CarbonBorder)
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Image(
                painter = painterResource(id = R.drawable.img_studio_hero_1796597877641),
                contentDescription = stringResource(R.string.cd_app_hero),
                modifier = Modifier
                    .matchParentSize()
                    .clip(MaterialTheme.shapes.extraLarge),
                contentScale = ContentScale.Crop,
                alpha = 0.42f
            )
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                ObsidianBg.copy(alpha = 0.35f),
                                ObsidianBg.copy(alpha = 0.88f),
                                CarbonSurface.copy(alpha = 0.97f)
                            )
                        )
                    )
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = VoltLimeContainer,
                    border = BorderStroke(1.dp, VoltLime.copy(alpha = 0.6f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = VoltLime,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = stringResource(R.string.hero_badge),
                            style = MaterialTheme.typography.labelSmall,
                            color = VoltLime,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Text(
                    text = stringResource(R.string.hero_title),
                    style = MaterialTheme.typography.headlineLarge,
                    color = StudioWhite
                )

                Text(
                    text = stringResource(R.string.hero_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MutedSlate
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onPickGallery,
                        modifier = Modifier
                            .weight(1.2f)
                            .height(52.dp)
                            .testTag("import_mp4_button"),
                        shape = MaterialTheme.shapes.medium,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = VoltLime,
                            contentColor = ObsidianBg
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.VideoCall,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.btn_import_mp4),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    OutlinedButton(
                        onClick = onBrowseFiles,
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp)
                            .testTag("browse_mp4_files_button"),
                        shape = MaterialTheme.shapes.medium,
                        border = BorderStroke(1.dp, HyperCyan.copy(alpha = 0.7f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = HyperCyan)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FolderOpen,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Files",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickExportCard(
    export: ExportedClipEntity,
    onShare: () -> Unit
) {
    Surface(
        modifier = Modifier.width(210.dp),
        shape = MaterialTheme.shapes.medium,
        color = CarbonSurface,
        border = BorderStroke(1.dp, CarbonBorder)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                ViralScoreBadge(
                    score = export.viralScore,
                    tierLabel = if (export.viralScore >= 90) "S-Tier" else "A-Tier"
                )
                IconButton(
                    onClick = onShare,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("quick_share_export_${export.id}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Share,
                        contentDescription = stringResource(R.string.btn_share_video),
                        tint = HyperCyan
                    )
                }
            }
            Text(
                text = export.clipTitle,
                style = MaterialTheme.typography.titleMedium,
                color = StudioWhite,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${FormatUtils.formatDurationMs(export.durationMs)} • ${export.resolutionLabel}",
                style = MaterialTheme.typography.labelSmall,
                color = MutedSlate
            )
        }
    }
}

@Composable
private fun ProjectRowCard(
    project: ClipProjectEntity,
    onClick: () -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick)
            .testTag("project_card_${project.id}"),
        shape = MaterialTheme.shapes.medium,
        color = CarbonSurface,
        border = BorderStroke(1.dp, CarbonBorder)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(width = 92.dp, height = 68.dp)
                    .clip(RoundedCornerShape(12.dp))
            ) {
                LocalThumbnailImage(
                    path = project.thumbnailPath,
                    contentDescription = project.title,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(4.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(ObsidianBg.copy(alpha = 0.85f))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = FormatUtils.formatDurationMs(project.durationMs),
                        style = MaterialTheme.typography.labelSmall,
                        color = StudioWhite
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = project.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = StudioWhite,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = HyperCyanContainer
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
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
                    Text(
                        text = "${project.targetClipCount} clips • ${FormatUtils.formatFileSize(context, project.fileSizeBytes)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MutedSlate,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            IconButton(
                onClick = onDelete,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("delete_project_${project.id}")
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = stringResource(R.string.cd_delete),
                    tint = MutedSlate
                )
            }
        }
    }
}

@Composable
private fun EmptyProjectsCard() {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = CarbonSurface,
        border = BorderStroke(1.dp, CarbonBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(CarbonElevated),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = VoltLime,
                    modifier = Modifier.size(30.dp)
                )
            }
            Text(
                text = stringResource(R.string.empty_projects_title),
                style = MaterialTheme.typography.titleMedium,
                color = StudioWhite
            )
            Text(
                text = stringResource(R.string.empty_projects_desc),
                style = MaterialTheme.typography.bodyMedium,
                color = MutedSlate
            )
        }
    }
}

@Composable
private fun OfflineModelQuickCard(
    activeModel: InstalledOfflineModel?,
    downloadState: ModelDownloadState,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .clickable(onClick = onClick)
            .testTag("offline_models_card"),
        shape = MaterialTheme.shapes.large,
        color = CarbonSurface,
        border = BorderStroke(
            1.dp,
            if (activeModel != null) VoltLime.copy(alpha = 0.5f) else CarbonBorder
        )
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (activeModel != null) VoltLimeContainer else HyperCyanContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (activeModel != null) Icons.Rounded.OfflineBolt else Icons.Rounded.Download,
                        contentDescription = "Manage offline AI models",
                        tint = if (activeModel != null) VoltLime else HyperCyan
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (activeModel != null) {
                            "Offline AI Ready: ${activeModel.name}"
                        } else {
                            "Download Offline Open-Source LLM"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        color = StudioWhite,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = when (downloadState) {
                            is ModelDownloadState.Downloading -> {
                                val pct = (downloadState.progressFraction * 100).toInt()
                                "Downloading ${downloadState.modelName} ($pct%)..."
                            }
                            else -> if (activeModel != null) {
                                "${FormatUtils.formatFileSize(context, activeModel.fileSizeBytes)} • 100% on-device, zero API key"
                            } else {
                                "Tap to download Qwen 2.5 or DeepSeek-R1 (.task) for offline clipping"
                            }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MutedSlate,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = if (activeModel != null) "Manage" else "Get",
                    style = MaterialTheme.typography.labelLarge,
                    color = if (activeModel != null) VoltLime else HyperCyan,
                    fontWeight = FontWeight.Bold
                )
            }
            if (downloadState is ModelDownloadState.Downloading && downloadState.totalBytes > 0L) {
                LinearProgressIndicator(
                    progress = { downloadState.progressFraction.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(3.dp)),
                    color = VoltLime,
                    trackColor = CarbonElevated
                )
            }
        }
    }
}
