package com.example.ui.components

import android.graphics.BitmapFactory
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.OfflineBolt
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Whatshot
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.ai.AiEngineMode
import com.example.ai.ClipAnalysisConfig
import com.example.ai.InstalledOfflineModel
import com.example.ai.VideoMetadataInfo
import com.example.data.local.CaptionStylePreset
import com.example.ui.AnalysisUiState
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
import com.example.ui.theme.VoltLime
import com.example.ui.theme.VoltLimeContainer
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun ViralScoreBadge(
    score: Int,
    tierLabel: String,
    modifier: Modifier = Modifier
) {
    val isSTier = score >= 90
    val bgColor = if (isSTier) CoralContainer else VoltLimeContainer
    val accentColor = if (isSTier) CoralFlame else VoltLime

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = bgColor,
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.65f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Whatshot,
                contentDescription = null,
                tint = accentColor,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = "$score • $tierLabel",
                style = MaterialTheme.typography.labelMedium,
                color = accentColor,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
fun LocalThumbnailImage(
    path: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier
) {
    val bitmap = remember(path) {
        if (path.isNullOrBlank()) null else BitmapFactory.decodeFile(path)?.asImageBitmap()
    }
    if (bitmap != null) {
        Image(
            bitmap = bitmap,
            contentDescription = contentDescription,
            modifier = modifier,
            contentScale = ContentScale.Crop
        )
    } else {
        Box(
            modifier = modifier.background(
                Brush.linearGradient(listOf(CarbonElevated, CarbonSurface))
            ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Movie,
                contentDescription = contentDescription,
                tint = MutedSlate,
                modifier = Modifier.size(28.dp)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ClipConfiguratorSheet(
    info: VideoMetadataInfo,
    defaultEngine: AiEngineMode,
    activeOfflineModel: InstalledOfflineModel?,
    onManageOfflineModels: () -> Unit,
    onDismiss: () -> Unit,
    onStartClip: (ClipAnalysisConfig) -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val maxVideoSeconds = (info.durationMs / 1000L).toInt().coerceAtLeast(10)
    var selectedClipCount by remember { mutableIntStateOf(3) }
    var selectedDurationPreset by remember { mutableIntStateOf(1) }
    var customMinSec by remember { mutableIntStateOf(15) }
    var customMaxSec by remember { mutableIntStateOf(45.coerceAtMost(maxVideoSeconds)) }
    var selectedStyle by remember { mutableStateOf(CaptionStylePreset.HORMOZI_VOLT) }
    var selectedEngine by remember(defaultEngine) { mutableStateOf(defaultEngine) }
    var punchZoomEnabled by remember { mutableStateOf(true) }

    val (minDur, maxDur) = when (selectedDurationPreset) {
        0 -> 15 to 30
        1 -> 30 to 60
        2 -> 45 to 90
        else -> customMinSec to customMaxSec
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
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.setup_sheet_title),
                        style = MaterialTheme.typography.headlineMedium,
                        color = StudioWhite
                    )
                    Text(
                        text = "AI Viral Scan + ML Kit Face Tracking + Karaoke Captions",
                        style = MaterialTheme.typography.bodyMedium,
                        color = HyperCyan
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.btn_cancel),
                        tint = MutedSlate
                    )
                }
            }

            Surface(
                shape = MaterialTheme.shapes.medium,
                color = CarbonElevated,
                border = BorderStroke(1.dp, CarbonBorder)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LocalThumbnailImage(
                        path = info.thumbnailPath,
                        contentDescription = info.displayName,
                        modifier = Modifier
                            .size(width = 84.dp, height = 56.dp)
                            .clip(RoundedCornerShape(10.dp))
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = info.displayName,
                            style = MaterialTheme.typography.titleMedium,
                            color = StudioWhite,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${FormatUtils.formatDurationMs(info.durationMs)} • ${info.width}×${info.height} • ${FormatUtils.formatFileSize(context, info.fileSizeBytes)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MutedSlate
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "${stringResource(R.string.setup_clip_count)}: $selectedClipCount clips",
                    style = MaterialTheme.typography.titleMedium,
                    color = StudioWhite
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    (1..6).forEach { count ->
                        val active = selectedClipCount == count
                        FilterChip(
                            selected = active,
                            onClick = { selectedClipCount = count },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("clip_count_$count"),
                            label = {
                                Box(
                                    modifier = Modifier.fillMaxWidth(),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "$count",
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                }
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = VoltLime,
                                selectedLabelColor = ObsidianBg,
                                containerColor = CarbonElevated,
                                labelColor = StudioWhite
                            )
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.setup_duration_range),
                    style = MaterialTheme.typography.titleMedium,
                    color = StudioWhite
                )
                val durationLabels = listOf("15–30s", "30–60s", "45–90s", "Custom")
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    durationLabels.forEachIndexed { idx, label ->
                        FilterChip(
                            selected = selectedDurationPreset == idx,
                            onClick = { selectedDurationPreset = idx },
                            modifier = Modifier.testTag("duration_preset_$idx"),
                            label = { Text(label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = HyperCyan,
                                selectedLabelColor = ObsidianBg,
                                containerColor = CarbonElevated,
                                labelColor = StudioWhite
                            )
                        )
                    }
                }

                if (selectedDurationPreset == 3) {
                    val sliderUpper = maxVideoSeconds.coerceIn(20, 120).toFloat()
                    Text(
                        text = "Custom window: ${customMinSec}s – ${customMaxSec}s",
                        style = MaterialTheme.typography.labelMedium,
                        color = HyperCyan
                    )
                    RangeSlider(
                        value = customMinSec.toFloat().coerceIn(5f, sliderUpper - 5f)..
                            customMaxSec.toFloat().coerceIn(10f, sliderUpper),
                        onValueChange = { range ->
                            customMinSec = range.start.roundToInt().coerceAtLeast(5)
                            customMaxSec = range.endInclusive.roundToInt()
                                .coerceAtLeast(customMinSec + 5)
                        },
                        valueRange = 5f..sliderUpper,
                        colors = SliderDefaults.colors(
                            thumbColor = HyperCyan,
                            activeTrackColor = HyperCyan,
                            inactiveTrackColor = CarbonBorder
                        )
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.setup_editing_preset),
                    style = MaterialTheme.typography.titleMedium,
                    color = StudioWhite
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CaptionStylePreset.entries.forEach { preset ->
                        FilterChip(
                            selected = selectedStyle == preset,
                            onClick = { selectedStyle = preset },
                            modifier = Modifier.testTag("style_preset_${preset.name}"),
                            label = { Text(preset.label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = VoltLimeContainer,
                                selectedLabelColor = VoltLime,
                                containerColor = CarbonElevated,
                                labelColor = MutedSlate
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = selectedStyle == preset,
                                selectedBorderColor = VoltLime,
                                borderColor = CarbonBorder
                            )
                        )
                    }
                }
            }

            Surface(
                shape = MaterialTheme.shapes.medium,
                color = CarbonElevated,
                border = BorderStroke(1.dp, CarbonBorder)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.setup_hook_zoom),
                            style = MaterialTheme.typography.titleMedium,
                            color = StudioWhite
                        )
                        Text(
                            text = "Auto-Follow face pan + 2-person split detection",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MutedSlate
                        )
                    }
                    Switch(
                        checked = punchZoomEnabled,
                        onCheckedChange = { punchZoomEnabled = it },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = ObsidianBg,
                            checkedTrackColor = VoltLime
                        )
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "AI Analysis Engine",
                    style = MaterialTheme.typography.titleMedium,
                    color = StudioWhite
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AiEngineMode.entries.forEach { mode ->
                        val active = selectedEngine == mode
                        FilterChip(
                            selected = active,
                            onClick = { selectedEngine = mode },
                            modifier = Modifier.testTag("engine_${mode.name}"),
                            label = { Text(mode.label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = HyperCyanContainer,
                                selectedLabelColor = HyperCyan,
                                containerColor = CarbonElevated,
                                labelColor = MutedSlate
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = active,
                                selectedBorderColor = HyperCyan,
                                borderColor = CarbonBorder
                            )
                        )
                    }
                }
                Text(
                    text = selectedEngine.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MutedSlate
                )
                if (selectedEngine == AiEngineMode.OFFLINE_ON_DEVICE) {
                    val isOfflineReady = activeOfflineModel != null
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isOfflineReady) VoltLimeContainer else CoralContainer,
                        border = BorderStroke(
                            1.dp,
                            if (isOfflineReady) VoltLime.copy(alpha = 0.65f) else CoralFlame.copy(alpha = 0.7f)
                        )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = if (isOfflineReady) Icons.Rounded.OfflineBolt else Icons.Rounded.Download,
                                    contentDescription = null,
                                    tint = if (isOfflineReady) VoltLime else CoralFlame,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = if (activeOfflineModel != null) {
                                        "Ready: ${activeOfflineModel.name} (${FormatUtils.formatFileSize(context, activeOfflineModel.fileSizeBytes)})"
                                    } else {
                                        "No offline model downloaded (~1.6 GB)"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = StudioWhite,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            TextButton(
                                onClick = onManageOfflineModels,
                                modifier = Modifier.testTag("config_manage_offline_models_button")
                            ) {
                                Text(
                                    text = if (isOfflineReady) "Change" else "Download Model",
                                    color = if (isOfflineReady) VoltLime else HyperCyan,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }

            val missingOfflineModel =
                selectedEngine == AiEngineMode.OFFLINE_ON_DEVICE && activeOfflineModel == null

            Button(
                onClick = {
                    if (missingOfflineModel) {
                        onManageOfflineModels()
                    } else {
                        onStartClip(
                            ClipAnalysisConfig(
                                clipCount = selectedClipCount,
                                minDurationSec = minDur,
                                maxDurationSec = maxDur,
                                defaultStyle = selectedStyle,
                                punchZoomEnabled = punchZoomEnabled,
                                engineMode = selectedEngine
                            )
                        )
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("start_ai_clip_button"),
                shape = MaterialTheme.shapes.medium,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (missingOfflineModel) HyperCyan else VoltLime,
                    contentColor = ObsidianBg
                )
            ) {
                Icon(
                    imageVector = if (missingOfflineModel) Icons.Rounded.Download else Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (missingOfflineModel) {
                        "Download Offline Model (~1.6 GB)"
                    } else {
                        stringResource(R.string.btn_start_ai_clip)
                    },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiScanTheaterDialog(
    state: AnalysisUiState,
    activeOfflineModel: InstalledOfflineModel?,
    onDismissError: () -> Unit,
    onRetryWithEngine: (AiEngineMode) -> Unit,
    onOpenOfflineModels: () -> Unit
) {
    if (state is AnalysisUiState.Idle || state is AnalysisUiState.Success) return

    Dialog(
        onDismissRequest = {
            if (state is AnalysisUiState.Error) onDismissError()
        },
        properties = DialogProperties(
            dismissOnBackPress = state is AnalysisUiState.Error,
            dismissOnClickOutside = state is AnalysisUiState.Error
        )
    ) {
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
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                if (state is AnalysisUiState.Error) {
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .background(CoralContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = CoralFlame,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                    Text(
                        text = "AI Clipping Interrupted",
                        style = MaterialTheme.typography.titleLarge,
                        color = StudioWhite
                    )
                    Text(
                        text = state.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MutedSlate
                    )
                    if (activeOfflineModel != null && state.failedEngine != AiEngineMode.OFFLINE_ON_DEVICE) {
                        Button(
                            onClick = { onRetryWithEngine(AiEngineMode.OFFLINE_ON_DEVICE) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("switch_offline_retry_button"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = VoltLime,
                                contentColor = ObsidianBg
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.OfflineBolt,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Use Offline AI (${activeOfflineModel.name})",
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (state.failedEngine != AiEngineMode.OPEN_SOURCE_LLM) {
                        Button(
                            onClick = { onRetryWithEngine(AiEngineMode.OPEN_SOURCE_LLM) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("switch_open_source_retry_button"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (activeOfflineModel != null && state.failedEngine != AiEngineMode.OFFLINE_ON_DEVICE) {
                                    HyperCyan
                                } else {
                                    VoltLime
                                },
                                contentColor = ObsidianBg
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Use Open-Source LLM (Free)",
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    if (activeOfflineModel == null) {
                        OutlinedButton(
                            onClick = onOpenOfflineModels,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("open_offline_models_from_error_button"),
                            border = BorderStroke(1.dp, HyperCyan),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = HyperCyan)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Download,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Download Offline Model (~1.6 GB)")
                        }
                    }
                    OutlinedButton(
                        onClick = onDismissError,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("dismiss_ai_error_button"),
                        border = BorderStroke(1.dp, CoralFlame)
                    ) {
                        Text(
                            text = stringResource(R.string.btn_retry),
                            color = CoralFlame
                        )
                    }
                } else {
                    val activeEngine = (state as? AnalysisUiState.AnalyzingWithAi)?.engineMode
                    val stageTitle = when (state) {
                        is AnalysisUiState.InspectingVideo -> "Inspecting MP4 Metadata..."
                        is AnalysisUiState.PreparingMedia -> "Extracting Audio & Keyframes..."
                        is AnalysisUiState.AnalyzingWithAi -> "${state.engineMode.shortLabel} Scanning Viral Hooks..."
                        is AnalysisUiState.TrackingFaces -> "ML Kit Tracking Speakers & Waveform..."
                        else -> "Processing..."
                    }
                    val stageSubtitle = when (state) {
                        is AnalysisUiState.PreparingMedia -> "Preparing ${state.fileName} keyframes & audio peaks"
                        is AnalysisUiState.AnalyzingWithAi -> "Detecting Tagalog/English hooks, pacing peaks & 3D scene inserts"
                        is AnalysisUiState.TrackingFaces -> "Computing auto-follow camera pan & 2-person split coordinates"
                        else -> "Reading video resolution and duration"
                    }

                    AiPulseRing(modifier = Modifier.size(96.dp))

                    Text(
                        text = stageTitle,
                        style = MaterialTheme.typography.titleLarge,
                        color = StudioWhite
                    )
                    Text(
                        text = stageSubtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MutedSlate
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        StageDot(active = true, label = "Media")
                        StageDot(
                            active = state is AnalysisUiState.PreparingMedia ||
                                state is AnalysisUiState.AnalyzingWithAi ||
                                state is AnalysisUiState.TrackingFaces,
                            label = "Frames"
                        )
                        StageDot(
                            active = state is AnalysisUiState.AnalyzingWithAi ||
                                state is AnalysisUiState.TrackingFaces,
                            label = activeEngine?.shortLabel ?: "AI Scan"
                        )
                        StageDot(
                            active = state is AnalysisUiState.TrackingFaces,
                            label = "Face Track"
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StageDot(active: Boolean, label: String) {
    Surface(
        shape = RoundedCornerShape(50),
        color = if (active) HyperCyanContainer else CarbonElevated,
        border = BorderStroke(1.dp, if (active) HyperCyan else CarbonBorder)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Speed,
                contentDescription = null,
                tint = if (active) HyperCyan else MutedSlate,
                modifier = Modifier.size(12.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (active) HyperCyan else MutedSlate
            )
        }
    }
}

@Composable
private fun AiPulseRing(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "ai_scanner")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(1600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "rotation"
    )
    val pulse by transition.animateFloat(
        initialValue = 0.72f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(900),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val radius = size.minDimension / 2f - 8f
            drawCircle(
                color = CarbonBorder,
                radius = radius,
                style = Stroke(width = 6f)
            )
            drawArc(
                brush = Brush.sweepGradient(listOf(VoltLime, HyperCyan, CoralFlame, VoltLime)),
                startAngle = angle,
                sweepAngle = 220f,
                useCenter = false,
                style = Stroke(width = 8f, cap = StrokeCap.Round)
            )
            val rad = Math.toRadians(angle.toDouble())
            val dotX = center.x + (radius * cos(rad)).toFloat()
            val dotY = center.y + (radius * sin(rad)).toFloat()
            drawCircle(
                color = VoltLime.copy(alpha = pulse),
                radius = 7f,
                center = Offset(dotX, dotY)
            )
        }
        Icon(
            imageVector = Icons.Rounded.AutoAwesome,
            contentDescription = null,
            tint = VoltLime,
            modifier = Modifier.size(30.dp)
        )
    }
}
