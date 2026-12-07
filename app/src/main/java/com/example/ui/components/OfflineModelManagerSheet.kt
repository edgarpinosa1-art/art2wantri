package com.example.ui.components

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.OfflineBolt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ai.DownloadableLlmModel
import com.example.ai.InstalledOfflineModel
import com.example.ai.ModelDownloadState
import com.example.ai.OfflineModelCatalog
import com.example.ui.FormatUtils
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
fun OfflineModelManagerSheet(
    installedModels: List<InstalledOfflineModel>,
    activeModel: InstalledOfflineModel?,
    downloadState: ModelDownloadState,
    onDownloadModel: (DownloadableLlmModel) -> Unit,
    onCancelDownload: () -> Unit,
    onSelectActiveModel: (String) -> Unit,
    onDeleteModel: (String) -> Unit,
    onImportLocalModelUri: (Uri) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val isDownloading = downloadState is ModelDownloadState.Downloading

    val modelFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) onImportLocalModelUri(uri)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = CarbonSurface,
        contentColor = StudioWhite
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.OfflineBolt,
                        contentDescription = null,
                        tint = VoltLime,
                        modifier = Modifier.size(24.dp)
                    )
                    Column {
                        Text(
                            text = "Offline On-Device LLM",
                            style = MaterialTheme.typography.titleLarge,
                            color = StudioWhite
                        )
                        Text(
                            text = "Download once • Works 100% offline • Zero API keys",
                            style = MaterialTheme.typography.bodySmall,
                            color = HyperCyan
                        )
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close offline model manager",
                        tint = MutedSlate
                    )
                }
            }

            if (downloadState is ModelDownloadState.Downloading) {
                val downloadedLabel = FormatUtils.formatFileSize(context, downloadState.downloadedBytes)
                val totalLabel = if (downloadState.totalBytes > 0L) {
                    FormatUtils.formatFileSize(context, downloadState.totalBytes)
                } else {
                    "..."
                }
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = HyperCyanContainer,
                    border = BorderStroke(1.dp, HyperCyan.copy(alpha = 0.6f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Downloading ${downloadState.modelName}",
                                style = MaterialTheme.typography.titleSmall,
                                color = StudioWhite,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "$downloadedLabel / $totalLabel",
                                style = MaterialTheme.typography.labelMedium,
                                color = HyperCyan
                            )
                        }
                        if (downloadState.totalBytes > 0L) {
                            LinearProgressIndicator(
                                progress = { downloadState.progressFraction.coerceIn(0f, 1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(7.dp)
                                    .clip(RoundedCornerShape(4.dp)),
                                color = VoltLime,
                                trackColor = CarbonElevated
                            )
                        } else {
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(7.dp)
                                    .clip(RoundedCornerShape(4.dp)),
                                color = VoltLime,
                                trackColor = CarbonElevated
                            )
                        }
                        OutlinedButton(
                            onClick = onCancelDownload,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(44.dp),
                            border = BorderStroke(1.dp, CoralFlame)
                        ) {
                            Text("Cancel Download", color = CoralFlame)
                        }
                    }
                }
            } else if (downloadState is ModelDownloadState.Error) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = CoralContainer
                ) {
                    Text(
                        text = downloadState.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = CoralFlame,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            OfflineModelCatalog.models.forEach { model ->
                val installed = installedModels.firstOrNull { it.fileName == model.fileName }
                val isActive = activeModel?.fileName == model.fileName

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = CarbonElevated,
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (isActive) VoltLime else CarbonBorder
                    )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = model.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = StudioWhite
                                )
                                Text(
                                    text = "${model.sizeLabel} • ${model.subtitle}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MutedSlate
                                )
                            }
                            if (installed != null) {
                                IconButton(
                                    onClick = { onDeleteModel(installed.fileName) },
                                    enabled = !isDownloading
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = "Delete ${model.name}",
                                        tint = CoralFlame
                                    )
                                }
                            }
                        }

                        if (installed != null) {
                            val sizeTxt = FormatUtils.formatFileSize(context, installed.fileSizeBytes)
                            if (isActive) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = VoltLimeContainer
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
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
                                            text = "Active Offline Model ($sizeTxt)",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = VoltLime,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            } else {
                                OutlinedButton(
                                    onClick = { onSelectActiveModel(installed.fileName) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(46.dp),
                                    border = BorderStroke(1.dp, VoltLime),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = VoltLime)
                                ) {
                                    Text("Use This Model ($sizeTxt)")
                                }
                            }
                        } else {
                            Button(
                                onClick = { onDownloadModel(model) },
                                enabled = !isDownloading,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("download_model_${model.id}"),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = VoltLime,
                                    contentColor = ObsidianBg
                                )
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Download,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Download ${model.sizeLabel}",
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }

            // Custom imported files (e.g. Gemma/Qwen/Phi .task downloaded via browser)
            val customModels = installedModels.filter { inst ->
                OfflineModelCatalog.models.none { it.fileName == inst.fileName }
            }
            customModels.forEach { custom ->
                val isActive = activeModel?.fileName == custom.fileName
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = CarbonElevated,
                    border = BorderStroke(1.dp, if (isActive) VoltLime else CarbonBorder)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(custom.name, color = StudioWhite, style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = FormatUtils.formatFileSize(context, custom.fileSizeBytes),
                                color = MutedSlate,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        if (!isActive) {
                            OutlinedButton(onClick = { onSelectActiveModel(custom.fileName) }) {
                                Text("Activate")
                            }
                        } else {
                            Text("Active", color = VoltLime, style = MaterialTheme.typography.labelMedium)
                        }
                        IconButton(onClick = { onDeleteModel(custom.fileName) }) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "Delete custom model",
                                tint = CoralFlame
                            )
                        }
                    }
                }
            }

            OutlinedButton(
                onClick = { modelFilePicker.launch(arrayOf("*/*")) },
                enabled = !isDownloading,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("import_local_model_button"),
                border = BorderStroke(1.dp, HyperCyan),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = HyperCyan)
            ) {
                Icon(
                    imageVector = Icons.Rounded.FolderOpen,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Import .task / .bin from Storage")
            }
        }
    }
}
