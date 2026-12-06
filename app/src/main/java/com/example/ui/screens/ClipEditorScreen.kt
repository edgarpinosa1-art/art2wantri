package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.MovieCreation
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.example.R
import com.example.data.local.CaptionPosition
import com.example.data.local.CaptionSegmentSerializer
import com.example.data.local.CaptionStylePreset
import com.example.data.local.ClipProjectEntity
import com.example.data.local.SafeZoneGuide
import com.example.data.local.SceneInsertCue
import com.example.data.local.SceneInsertSerializer
import com.example.data.local.ViralClipEntity
import com.example.ai.BrollSearchResult
import com.example.ui.ExportUiState
import com.example.ui.FormatUtils
import com.example.ui.HookRegenUiState
import com.example.ui.SceneDirectorUiState
import com.example.ui.components.AudioAndPacingCard
import com.example.ui.components.FramingAndSafeZoneCard
import com.example.ui.components.SceneDirectorCard
import com.example.ui.components.VerticalPreviewStage
import com.example.ui.components.ViralScoreBadge
import com.example.ui.components.ViralScorecardAndHookRewriter
import com.example.ui.components.WaveformTrimCard
import com.example.ui.components.WikimediaBrollPickerSheet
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
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ClipEditorScreen(
    project: ClipProjectEntity?,
    clip: ViralClipEntity?,
    exportState: ExportUiState,
    hookRegenState: HookRegenUiState,
    sceneDirectorState: SceneDirectorUiState,
    onBack: () -> Unit,
    onUpdateClip: (ViralClipEntity) -> Unit,
    onRegenerateHooks: (ViralClipEntity, String) -> Unit,
    onResetHookRegen: () -> Unit,
    onAutoDirectScenes: (ViralClipEntity, String) -> Unit,
    onSearchBrollForCue: (String, String) -> Unit,
    onSelectWikimediaBroll: (ViralClipEntity, String, BrollSearchResult) -> Unit,
    onImportGalleryBroll: (ViralClipEntity, String, Uri) -> Unit,
    onGenerateAiVisual: (ViralClipEntity, SceneInsertCue) -> Unit,
    onResetSceneDirector: () -> Unit,
    onExportClip: () -> Unit,
    onResetExportState: () -> Unit
) {
    val context = LocalContext.current

    if (project == null || clip == null) {
        Scaffold(containerColor = ObsidianBg) { padding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center
            ) {
                Text("Loading Clip Studio...", color = MutedSlate)
            }
        }
        return
    }

    val player = remember(project.sourceUri) {
        ExoPlayer.Builder(context).build().apply {
            repeatMode = Player.REPEAT_MODE_ONE
        }
    }

    val bgmLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Exception) {
            }
            onUpdateClip(clip.copy(bgmUri = uri.toString()))
        }
    }

    var targetBrollCueId by remember { mutableStateOf<String?>(null) }
    val galleryPhotoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        val cueId = targetBrollCueId
        targetBrollCueId = null
        if (uri != null && cueId != null) {
            onImportGalleryBroll(clip, cueId, uri)
        }
    }

    LaunchedEffect(project.sourceUri, clip.startTimeMs, clip.endTimeMs) {
        val clippedItem = MediaItem.Builder()
            .setUri(Uri.parse(project.sourceUri))
            .setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(clip.startTimeMs)
                    .setEndPositionMs(clip.endTimeMs)
                    .build()
            )
            .build()
        player.setMediaItem(clippedItem)
        player.prepare()
        player.playWhenReady = true
    }

    LaunchedEffect(clip.playbackSpeed) {
        player.setPlaybackSpeed(clip.playbackSpeed.coerceIn(0.75f, 1.5f))
    }

    DisposableEffect(player) {
        onDispose {
            onResetExportState()
            onResetHookRegen()
            onResetSceneDirector()
            player.release()
        }
    }

    var relativePosMs by remember { mutableLongStateOf(0L) }
    var isPlaying by remember { mutableStateOf(true) }
    var safeZoneGuide by remember { mutableStateOf(SafeZoneGuide.NONE) }

    LaunchedEffect(player) {
        while (true) {
            isPlaying = player.isPlaying
            relativePosMs = player.currentPosition.coerceAtLeast(0L)
            delay(50L)
        }
    }

    var hookDraft by remember(clip.id, clip.hookBannerText) { mutableStateOf(clip.hookBannerText) }
    var captionsExpanded by remember { mutableStateOf(false) }
    var socialTabIndex by remember { mutableIntStateOf(0) }
    val sourceAspect = (project.width.toFloat() / project.height.toFloat().coerceAtLeast(1f))
        .coerceAtLeast(0.5f)

    Scaffold(
        containerColor = ObsidianBg,
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = clip.title,
                            style = MaterialTheme.typography.titleLarge,
                            color = StudioWhite,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        ViralScoreBadge(score = clip.viralScore, tierLabel = clip.tierLabel)
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("editor_back_button")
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
        },
        bottomBar = {
            ExportBottomBar(
                clip = clip,
                exportState = exportState,
                onExport = onExportClip,
                onShare = { uri ->
                    FormatUtils.shareVideoUri(
                        context = context,
                        uri = uri,
                        captionText = clip.tiktokCaption
                    )
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 640.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                VerticalPreviewStage(
                    player = player,
                    clip = clip,
                    sourceAspect = sourceAspect,
                    relativePosMs = relativePosMs,
                    isPlaying = isPlaying,
                    safeZoneGuide = safeZoneGuide,
                    onTogglePlay = {
                        if (player.isPlaying) player.pause() else player.play()
                    },
                    onSeekRelativeMs = { targetMs ->
                        player.seekTo(targetMs)
                        relativePosMs = targetMs
                    }
                )

                WaveformTrimCard(
                    waveformBars = project.parsedWaveform(),
                    totalDurationMs = project.durationMs,
                    clip = clip,
                    onRangeChange = { newStart, newEnd ->
                        onUpdateClip(clip.copy(startTimeMs = newStart, endTimeMs = newEnd))
                    }
                )

                FramingAndSafeZoneCard(
                    clip = clip,
                    safeZoneGuide = safeZoneGuide,
                    onSelectFraming = { mode ->
                        onUpdateClip(clip.copy(framingMode = mode.name))
                    },
                    onSelectSafeZone = { guide ->
                        safeZoneGuide = guide
                    }
                )

                ViralScorecardAndHookRewriter(
                    clip = clip,
                    hookRegenState = hookRegenState,
                    onRegenerateHooks = { onRegenerateHooks(clip, project.detectedLanguage) },
                    onApplyHook = { newHook ->
                        hookDraft = newHook
                        onUpdateClip(clip.copy(hookBannerText = newHook))
                    }
                )

                SceneDirectorCard(
                    clip = clip,
                    sceneDirectorState = sceneDirectorState,
                    onToggleShowScenes = { show ->
                        onUpdateClip(clip.copy(showSceneInserts = show))
                    },
                    onAutoDirectScenes = {
                        onAutoDirectScenes(clip, project.detectedLanguage)
                    },
                    onUpdateCues = { updatedCues ->
                        onUpdateClip(
                            clip.copy(sceneInsertsJson = SceneInsertSerializer.toJson(updatedCues))
                        )
                    },
                    onSeekToMs = { targetMs ->
                        val clamped = targetMs.coerceIn(0L, clip.clipDurationMs - 200L)
                        player.seekTo(clamped)
                        relativePosMs = clamped
                    },
                    onFetchWikimediaBroll = { cueId, query ->
                        onSearchBrollForCue(cueId, query)
                    },
                    onPickGalleryPhoto = { cueId ->
                        targetBrollCueId = cueId
                        galleryPhotoLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    onGenerateAiVisual = { cue ->
                        onGenerateAiVisual(clip, cue)
                    },
                    onDismissError = onResetSceneDirector
                )

                // Style, Hook Banner, Karaoke & Caption Positioning Card
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = CarbonSurface,
                    border = BorderStroke(1.dp, CarbonBorder)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Text(
                            text = "Karaoke Captions & Hook Overlay",
                            style = MaterialTheme.typography.titleMedium,
                            color = StudioWhite
                        )

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CaptionStylePreset.entries.forEach { preset ->
                                val selected = clip.stylePreset() == preset
                                FilterChip(
                                    selected = selected,
                                    onClick = {
                                        onUpdateClip(clip.copy(captionStyle = preset.name))
                                    },
                                    label = { Text(preset.label) },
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
                            text = "Caption Position",
                            style = MaterialTheme.typography.labelLarge,
                            color = MutedSlate
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CaptionPosition.entries.forEach { pos ->
                                val selected = clip.captionPositionPreset() == pos
                                FilterChip(
                                    selected = selected,
                                    onClick = {
                                        onUpdateClip(clip.copy(captionPosition = pos.name))
                                    },
                                    label = { Text(pos.label) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = HyperCyanContainer,
                                        selectedLabelColor = HyperCyan,
                                        containerColor = CarbonElevated,
                                        labelColor = MutedSlate
                                    )
                                )
                            }
                        }

                        OutlinedTextField(
                            value = hookDraft,
                            onValueChange = { value ->
                                hookDraft = value
                                onUpdateClip(clip.copy(hookBannerText = value))
                            },
                            label = { Text("Top Hook Banner") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("hook_banner_input"),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = VoltLime,
                                unfocusedBorderColor = CarbonBorder,
                                focusedTextColor = StudioWhite,
                                unfocusedTextColor = StudioWhite,
                                focusedLabelColor = VoltLime,
                                unfocusedLabelColor = MutedSlate
                            )
                        )

                        ToggleRow(
                            title = "Word-by-Word Karaoke Highlight",
                            checked = clip.karaokeMode,
                            onCheckedChange = { onUpdateClip(clip.copy(karaokeMode = it)) }
                        )
                        ToggleRow(
                            title = "Show Top Hook Banner",
                            checked = clip.showHookBanner,
                            onCheckedChange = { onUpdateClip(clip.copy(showHookBanner = it)) }
                        )
                        ToggleRow(
                            title = "Show Dynamic Captions",
                            checked = clip.showCaptions,
                            onCheckedChange = { onUpdateClip(clip.copy(showCaptions = it)) }
                        )
                        ToggleRow(
                            title = "Hook Punch-In Zoom (1.5s)",
                            checked = clip.punchZoomEnabled,
                            onCheckedChange = { onUpdateClip(clip.copy(punchZoomEnabled = it)) }
                        )
                    }
                }

                AudioAndPacingCard(
                    clip = clip,
                    onSpeedChange = { speed ->
                        onUpdateClip(clip.copy(playbackSpeed = speed))
                    },
                    onVoiceBoostChange = { boost ->
                        onUpdateClip(clip.copy(voiceBoostEnabled = boost))
                    },
                    onPickBgm = {
                        bgmLauncher.launch(arrayOf("audio/*"))
                    },
                    onBgmVolumeChange = { vol ->
                        onUpdateClip(clip.copy(bgmVolume = vol))
                    },
                    onClearBgm = {
                        onUpdateClip(clip.copy(bgmUri = null))
                    }
                )

                // Editable Timed Caption Segments
                val segments = clip.parsedCaptions()
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = CarbonSurface,
                    border = BorderStroke(1.dp, CarbonBorder)
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { captionsExpanded = !captionsExpanded }
                                .padding(16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Edit Timed Captions (${segments.size})",
                                style = MaterialTheme.typography.titleMedium,
                                color = StudioWhite
                            )
                            Icon(
                                imageVector = if (captionsExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = "Toggle captions list",
                                tint = MutedSlate
                            )
                        }

                        AnimatedVisibility(visible = captionsExpanded) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                segments.forEachIndexed { idx, seg ->
                                    var lineText by remember(clip.id, idx, seg.text) {
                                        mutableStateOf(seg.text)
                                    }
                                    OutlinedTextField(
                                        value = lineText,
                                        onValueChange = { updated ->
                                            lineText = updated
                                            val updatedList = segments.toMutableList()
                                            updatedList[idx] = seg.copy(text = updated)
                                            onUpdateClip(
                                                clip.copy(
                                                    captionSegmentsJson = CaptionSegmentSerializer.toJson(updatedList)
                                                )
                                            )
                                        },
                                        label = {
                                            Text(
                                                "${FormatUtils.formatDurationMs(seg.startOffsetMs)} → ${FormatUtils.formatDurationMs(seg.endOffsetMs)} • Highlight: ${seg.emphasisWord}"
                                            )
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedBorderColor = HyperCyan,
                                            unfocusedBorderColor = CarbonBorder,
                                            focusedTextColor = StudioWhite,
                                            unfocusedTextColor = StudioWhite,
                                            focusedLabelColor = HyperCyan,
                                            unfocusedLabelColor = MutedSlate
                                        )
                                    )
                                }
                            }
                        }
                    }
                }

                // TikTok & YT Shorts Social Copy Card
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = CarbonSurface,
                    border = BorderStroke(1.dp, CarbonBorder)
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        TabRow(
                            selectedTabIndex = socialTabIndex,
                            containerColor = CarbonSurface,
                            contentColor = VoltLime,
                            indicator = { tabPositions ->
                                TabRowDefaults.SecondaryIndicator(
                                    modifier = Modifier.tabIndicatorOffset(tabPositions[socialTabIndex]),
                                    color = VoltLime
                                )
                            }
                        ) {
                            Tab(
                                selected = socialTabIndex == 0,
                                onClick = { socialTabIndex = 0 },
                                text = { Text(stringResource(R.string.tab_tiktok)) }
                            )
                            Tab(
                                selected = socialTabIndex == 1,
                                onClick = { socialTabIndex = 1 },
                                text = { Text(stringResource(R.string.tab_youtube_shorts)) }
                            )
                        }

                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            val copyText = if (socialTabIndex == 0) {
                                clip.tiktokCaption
                            } else {
                                "${clip.youtubeTitle}\n\n${clip.youtubeHashtags}"
                            }
                            Text(
                                text = copyText,
                                style = MaterialTheme.typography.bodyMedium,
                                color = StudioWhite
                            )
                            OutlinedButton(
                                onClick = {
                                    FormatUtils.copyToClipboard(context, "Social Metadata", copyText)
                                    Toast.makeText(
                                        context,
                                        R.string.copied_feedback,
                                        Toast.LENGTH_SHORT
                                    ).show()
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp),
                                border = BorderStroke(1.dp, HyperCyan),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = HyperCyan)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ContentCopy,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (socialTabIndex == 0) {
                                        stringResource(R.string.btn_copy_caption)
                                    } else {
                                        stringResource(R.string.btn_copy_title)
                                    }
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }

    if (sceneDirectorState is SceneDirectorUiState.BrollPicker) {
        WikimediaBrollPickerSheet(
            pickerState = sceneDirectorState,
            onSearchQuery = { newQuery ->
                onSearchBrollForCue(sceneDirectorState.cueId, newQuery)
            },
            onSelectResult = { result ->
                onSelectWikimediaBroll(clip, sceneDirectorState.cueId, result)
            },
            onDismiss = onResetSceneDirector
        )
    }
}

@Composable
private fun ToggleRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            color = StudioWhite
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = ObsidianBg,
                checkedTrackColor = VoltLime
            )
        )
    }
}

@Composable
private fun ExportBottomBar(
    clip: ViralClipEntity,
    exportState: ExportUiState,
    onExport: () -> Unit,
    onShare: (Uri) -> Unit
) {
    Surface(
        color = CarbonSurface,
        border = BorderStroke(1.dp, CarbonBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            when (exportState) {
                is ExportUiState.Rendering -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Rendering 9:16 S-Tier MP4...",
                            style = MaterialTheme.typography.labelLarge,
                            color = HyperCyan
                        )
                        Text(
                            text = "${exportState.progressPercent}%",
                            style = MaterialTheme.typography.labelMedium,
                            color = VoltLime
                        )
                    }
                    LinearProgressIndicator(
                        progress = { (exportState.progressPercent / 100f).coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp)),
                        color = VoltLime,
                        trackColor = CarbonElevated
                    )
                }

                is ExportUiState.Completed -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = SuccessEmerald,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = stringResource(R.string.saved_gallery_feedback),
                            style = MaterialTheme.typography.labelLarge,
                            color = SuccessEmerald
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = onExport,
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp),
                            border = BorderStroke(1.dp, CarbonBorder)
                        ) {
                            Text("Re-Export", color = StudioWhite)
                        }
                        Button(
                            onClick = { onShare(exportState.outputUri) },
                            modifier = Modifier
                                .weight(1.4f)
                                .height(50.dp)
                                .testTag("share_exported_clip_button"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = VoltLime,
                                contentColor = ObsidianBg
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Share,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.btn_share_video),
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                is ExportUiState.Error -> {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = CoralContainer
                    ) {
                        Text(
                            text = exportState.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = CoralFlame,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                    Button(
                        onClick = onExport,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = VoltLime,
                            contentColor = ObsidianBg
                        )
                    ) {
                        Text("Retry Export", fontWeight = FontWeight.Bold)
                    }
                }

                is ExportUiState.Idle -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (!clip.exportedUri.isNullOrBlank()) {
                            OutlinedButton(
                                onClick = { onShare(Uri.parse(clip.exportedUri)) },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(52.dp),
                                border = BorderStroke(1.dp, HyperCyan),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = HyperCyan)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Share,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Share")
                            }
                        }

                        Button(
                            onClick = onExport,
                            modifier = Modifier
                                .weight(1.5f)
                                .height(52.dp)
                                .testTag("export_mp4_button"),
                            shape = MaterialTheme.shapes.medium,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = VoltLime,
                                contentColor = ObsidianBg
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MovieCreation,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.btn_export_mp4),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}
