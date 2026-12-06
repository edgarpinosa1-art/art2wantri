package com.example.ui.components

import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.ai.BrollSearchResult
import com.example.data.local.SceneDimensionMode
import com.example.data.local.SceneIconType
import com.example.data.local.SceneInsertCue
import com.example.data.local.SceneInsertSerializer
import com.example.data.local.ViralClipEntity
import com.example.ui.FormatUtils
import com.example.ui.SceneDirectorUiState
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
import java.io.File

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SceneDirectorCard(
    clip: ViralClipEntity,
    sceneDirectorState: SceneDirectorUiState,
    onToggleShowScenes: (Boolean) -> Unit,
    onAutoDirectScenes: () -> Unit,
    onUpdateCues: (List<SceneInsertCue>) -> Unit,
    onSeekToMs: (Long) -> Unit,
    onFetchWikimediaBroll: (cueId: String, query: String) -> Unit,
    onPickGalleryPhoto: (cueId: String) -> Unit,
    onGenerateAiVisual: (SceneInsertCue) -> Unit,
    onDismissError: () -> Unit
) {
    val cues = clip.parsedSceneInserts()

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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ViewInAr,
                        contentDescription = null,
                        tint = HyperCyan,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(
                            text = "2D / 2.5D / 3D Scene Director",
                            style = MaterialTheme.typography.titleMedium,
                            color = StudioWhite
                        )
                        Text(
                            text = "Pop-in depth scenes + Wikimedia / AI B-roll",
                            style = MaterialTheme.typography.bodySmall,
                            color = MutedSlate
                        )
                    }
                }
                Switch(
                    checked = clip.showSceneInserts,
                    onCheckedChange = onToggleShowScenes,
                    modifier = Modifier.testTag("toggle_scene_inserts"),
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = ObsidianBg,
                        checkedTrackColor = HyperCyan
                    )
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onAutoDirectScenes,
                    enabled = sceneDirectorState !is SceneDirectorUiState.DirectingScenes,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("ai_direct_scenes_button"),
                    border = BorderStroke(1.dp, HyperCyan),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = HyperCyan)
                ) {
                    if (sceneDirectorState is SceneDirectorUiState.DirectingScenes) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            color = HyperCyan,
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("AI Direct Scenes", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }

                OutlinedButton(
                    onClick = {
                        val defaultTrigger = (clip.clipDurationMs / 3L).coerceAtLeast(800L)
                        val newCue = SceneInsertCue(
                            id = "cue_custom_${System.currentTimeMillis()}",
                            triggerOffsetMs = defaultTrigger,
                            durationMs = 2600L,
                            dimensionMode = SceneDimensionMode.MODE_3D_DEPTH,
                            headline = "KEY MOMENT",
                            sublabel = "3D HIGHLIGHT",
                            brollQuery = clip.title,
                            iconType = SceneIconType.SPARK
                        )
                        onUpdateCues((cues + newCue).sortedBy { it.triggerOffsetMs })
                        onSeekToMs(defaultTrigger + 350L)
                    },
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("add_custom_scene_cue_button"),
                    border = BorderStroke(1.dp, VoltLime),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = VoltLime)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Add Cue")
                }
            }

            if (sceneDirectorState is SceneDirectorUiState.Error) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = CoralContainer
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = sceneDirectorState.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = CoralFlame,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = onDismissError) {
                            Icon(
                                imageVector = Icons.Rounded.Clear,
                                contentDescription = "Dismiss error",
                                tint = CoralFlame,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            if (cues.isEmpty()) {
                Text(
                    text = "Tap AI Direct Scenes to auto-generate 2D, 2.5D parallax, or 3D perspective inserts timed to this clip.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MutedSlate
                )
            } else {
                cues.forEachIndexed { idx, cue ->
                    SceneCueItemCard(
                        cue = cue,
                        clipDurationMs = clip.clipDurationMs,
                        sceneDirectorState = sceneDirectorState,
                        onSeekToCue = { onSeekToMs(cue.triggerOffsetMs + 350L) },
                        onCueChanged = { updatedCue ->
                            val updatedList = cues.toMutableList()
                            updatedList[idx] = updatedCue
                            onUpdateCues(updatedList)
                        },
                        onDeleteCue = {
                            val updatedList = cues.toMutableList().apply { removeAt(idx) }
                            onUpdateCues(updatedList)
                        },
                        onFetchWikimediaBroll = {
                            onFetchWikimediaBroll(
                                cue.id,
                                cue.brollQuery.ifBlank { cue.headline }
                            )
                        },
                        onPickGalleryPhoto = { onPickGalleryPhoto(cue.id) },
                        onGenerateAiVisual = { onGenerateAiVisual(cue) }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SceneCueItemCard(
    cue: SceneInsertCue,
    clipDurationMs: Long,
    sceneDirectorState: SceneDirectorUiState,
    onSeekToCue: () -> Unit,
    onCueChanged: (SceneInsertCue) -> Unit,
    onDeleteCue: () -> Unit,
    onFetchWikimediaBroll: () -> Unit,
    onPickGalleryPhoto: () -> Unit,
    onGenerateAiVisual: () -> Unit
) {
    var headlineDraft by remember(cue.id, cue.headline) { mutableStateOf(cue.headline) }
    val isSearchingThis = sceneDirectorState is SceneDirectorUiState.SearchingBroll &&
        sceneDirectorState.cueId == cue.id
    val isGeneratingThis = sceneDirectorState is SceneDirectorUiState.GeneratingAiVisual &&
        sceneDirectorState.cueId == cue.id

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = CarbonElevated,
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
                Surface(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onSeekToCue),
                    shape = RoundedCornerShape(8.dp),
                    color = HyperCyanContainer
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayCircle,
                            contentDescription = "Jump preview to scene cue",
                            tint = HyperCyan,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "@${FormatUtils.formatDurationMs(cue.triggerOffsetMs)} • ${(cue.durationMs / 100f).toInt() / 10f}s",
                            style = MaterialTheme.typography.labelMedium,
                            color = HyperCyan,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                IconButton(
                    onClick = onDeleteCue,
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Remove scene cue",
                        tint = MutedSlate,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SceneDimensionMode.entries.forEach { mode ->
                    val selected = cue.dimensionMode == mode
                    FilterChip(
                        selected = selected,
                        onClick = { onCueChanged(cue.copy(dimensionMode = mode)) },
                        label = { Text(mode.label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = VoltLimeContainer,
                            selectedLabelColor = VoltLime,
                            containerColor = CarbonSurface,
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

            OutlinedTextField(
                value = headlineDraft,
                onValueChange = { updated ->
                    headlineDraft = updated
                    onCueChanged(cue.copy(headline = updated))
                },
                label = { Text("Scene Headline") },
                singleLine = true,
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

            val maxTrigger = (clipDurationMs - 1000L).coerceAtLeast(1000L).toFloat()
            Slider(
                value = cue.triggerOffsetMs.toFloat().coerceIn(0f, maxTrigger),
                onValueChange = { newPos ->
                    onCueChanged(cue.copy(triggerOffsetMs = newPos.toLong()))
                },
                valueRange = 0f..maxTrigger,
                colors = SliderDefaults.colors(
                    thumbColor = HyperCyan,
                    activeTrackColor = HyperCyan,
                    inactiveTrackColor = CarbonBorder
                )
            )

            // Attached B-Roll Preview Strip
            val localPath = cue.localImagePath
            if (!localPath.isNullOrBlank()) {
                val previewBitmap = remember(localPath) {
                    val file = File(localPath)
                    if (file.exists()) BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap() else null
                }
                if (previewBitmap != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(CarbonSurface)
                            .padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Image(
                            bitmap = previewBitmap,
                            contentDescription = cue.headline,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(52.dp)
                                .clip(RoundedCornerShape(8.dp))
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Attached Visual B-Roll",
                                style = MaterialTheme.typography.labelMedium,
                                color = VoltLime
                            )
                            Text(
                                text = cue.sourceAttribution ?: "Ready in 9:16 Export",
                                style = MaterialTheme.typography.bodySmall,
                                color = MutedSlate,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(
                            onClick = {
                                onCueChanged(cue.copy(localImagePath = null, sourceAttribution = null))
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Clear,
                                contentDescription = "Detach visual",
                                tint = CoralFlame,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            // B-Roll Source Buttons: Wikimedia Platform / Gallery / AI Visual
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onFetchWikimediaBroll,
                    enabled = !isSearchingThis,
                    modifier = Modifier
                        .height(44.dp)
                        .testTag("fetch_broll_${cue.id}"),
                    border = BorderStroke(1.dp, HyperCyan),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = HyperCyan)
                ) {
                    if (isSearchingThis) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(15.dp),
                            color = HyperCyan,
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Public,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Fetch B-Roll")
                }

                OutlinedButton(
                    onClick = onPickGalleryPhoto,
                    modifier = Modifier.height(44.dp),
                    border = BorderStroke(1.dp, CarbonBorder),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = StudioWhite)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Image,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Gallery")
                }

                OutlinedButton(
                    onClick = onGenerateAiVisual,
                    enabled = !isGeneratingThis,
                    modifier = Modifier
                        .height(44.dp)
                        .testTag("ai_visual_${cue.id}"),
                    border = BorderStroke(1.dp, VoltLime),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = VoltLime)
                ) {
                    if (isGeneratingThis) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(15.dp),
                            color = VoltLime,
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("AI Visual")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WikimediaBrollPickerSheet(
    pickerState: SceneDirectorUiState.BrollPicker,
    onSearchQuery: (String) -> Unit,
    onSelectResult: (BrollSearchResult) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var searchDraft by remember(pickerState.cueId, pickerState.query) {
        mutableStateOf(pickerState.query)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = CarbonSurface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Wikimedia Commons B-Roll",
                style = MaterialTheme.typography.titleLarge,
                color = StudioWhite
            )
            Text(
                text = "Open-licensed visual media matched to your clip scene.",
                style = MaterialTheme.typography.bodyMedium,
                color = MutedSlate
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = searchDraft,
                    onValueChange = { searchDraft = it },
                    label = { Text("Search visual topic") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = HyperCyan,
                        unfocusedBorderColor = CarbonBorder,
                        focusedTextColor = StudioWhite,
                        unfocusedTextColor = StudioWhite,
                        focusedLabelColor = HyperCyan,
                        unfocusedLabelColor = MutedSlate
                    )
                )
                Button(
                    onClick = { onSearchQuery(searchDraft) },
                    modifier = Modifier.height(52.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = HyperCyan,
                        contentColor = ObsidianBg
                    )
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = "Search B-Roll"
                    )
                }
            }

            if (pickerState.isDownloading) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        color = VoltLime,
                        strokeWidth = 2.dp
                    )
                    Text(
                        text = "Caching visual into 2.5D/3D scene layer...",
                        style = MaterialTheme.typography.labelLarge,
                        color = VoltLime
                    )
                }
            }

            if (pickerState.results.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "No matching images found. Try simpler English keywords.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MutedSlate
                    )
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(340.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(pickerState.results, key = { it.id }) { item ->
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(enabled = !pickerState.isDownloading) {
                                    onSelectResult(item)
                                },
                            shape = RoundedCornerShape(12.dp),
                            color = CarbonElevated,
                            border = BorderStroke(1.dp, CarbonBorder)
                        ) {
                            Column {
                                val context = LocalContext.current
                                AsyncImage(
                                    model = ImageRequest.Builder(context)
                                        .data(item.previewUrl)
                                        .addHeader("User-Agent", "ClipForgeAndroid/1.0 (https://commons.wikimedia.org)")
                                        .crossfade(true)
                                        .build(),
                                    contentDescription = item.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(1.4f)
                                )
                                Text(
                                    text = item.title,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = StudioWhite,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}
