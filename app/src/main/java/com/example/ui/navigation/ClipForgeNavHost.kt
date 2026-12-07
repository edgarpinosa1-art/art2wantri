package com.example.ui.navigation

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.R
import com.example.ui.AnalysisUiState
import com.example.ui.ClipForgeViewModel
import com.example.ui.components.AiScanTheaterDialog
import com.example.ui.components.ClipConfiguratorSheet
import com.example.ui.components.OfflineModelManagerSheet
import com.example.ui.screens.ClipEditorScreen
import com.example.ui.screens.ExportsScreen
import com.example.ui.screens.ProjectClipsScreen
import com.example.ui.screens.StudioHomeScreen
import com.example.ui.theme.CarbonElevated
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.MutedSlate
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.VoltLime

const val ROUTE_STUDIO = "studio"
const val ROUTE_EXPORTS = "exports"
const val ROUTE_PROJECT = "project/{projectId}"
const val ROUTE_EDITOR = "editor/{projectId}/{clipId}"

@Composable
fun ClipForgeNavHost(
    viewModel: ClipForgeViewModel = viewModel()
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    val projects by viewModel.projects.collectAsStateWithLifecycle()
    val exports by viewModel.exports.collectAsStateWithLifecycle()
    val installedModels by viewModel.installedModels.collectAsStateWithLifecycle()
    val activeOfflineModel by viewModel.activeOfflineModel.collectAsStateWithLifecycle()
    val modelDownloadState by viewModel.modelDownloadState.collectAsStateWithLifecycle()
    val selectedEngine by viewModel.selectedEngine.collectAsStateWithLifecycle()
    val pendingVideoInfo by viewModel.pendingVideoInfo.collectAsStateWithLifecycle()
    val analysisState by viewModel.analysisState.collectAsStateWithLifecycle()
    val exportState by viewModel.exportState.collectAsStateWithLifecycle()
    val batchExportState by viewModel.batchExportState.collectAsStateWithLifecycle()
    val hookRegenState by viewModel.hookRegenState.collectAsStateWithLifecycle()
    val sceneDirectorState by viewModel.sceneDirectorState.collectAsStateWithLifecycle()

    var showOfflineModelSheet by remember { mutableStateOf(false) }

    LaunchedEffect(analysisState) {
        val state = analysisState
        if (state is AnalysisUiState.Success) {
            viewModel.resetAnalysisState()
            navController.navigate("project/${state.projectId}")
        }
    }

    val showBottomBar = currentRoute == ROUTE_STUDIO || currentRoute == ROUTE_EXPORTS

    Scaffold(
        containerColor = ObsidianBg,
        contentWindowInsets = WindowInsets.safeDrawing,
        bottomBar = {
            if (showBottomBar) {
                NavigationBar(
                    containerColor = CarbonSurface
                ) {
                    NavigationBarItem(
                        selected = currentRoute == ROUTE_STUDIO,
                        onClick = {
                            navController.navigate(ROUTE_STUDIO) {
                                popUpTo(ROUTE_STUDIO) { inclusive = true }
                                launchSingleTop = true
                            }
                        },
                        modifier = Modifier.testTag("nav_studio"),
                        icon = {
                            Icon(
                                imageVector = if (currentRoute == ROUTE_STUDIO) {
                                    Icons.Rounded.AutoAwesome
                                } else {
                                    Icons.Outlined.AutoAwesome
                                },
                                contentDescription = stringResource(R.string.nav_studio)
                            )
                        },
                        label = { Text(stringResource(R.string.nav_studio)) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = VoltLime,
                            selectedTextColor = VoltLime,
                            indicatorColor = CarbonElevated,
                            unselectedIconColor = MutedSlate,
                            unselectedTextColor = MutedSlate
                        )
                    )
                    NavigationBarItem(
                        selected = currentRoute == ROUTE_EXPORTS,
                        onClick = {
                            navController.navigate(ROUTE_EXPORTS) {
                                popUpTo(ROUTE_STUDIO)
                                launchSingleTop = true
                            }
                        },
                        modifier = Modifier.testTag("nav_exports"),
                        icon = {
                            Icon(
                                imageVector = if (currentRoute == ROUTE_EXPORTS) {
                                    Icons.Rounded.VideoLibrary
                                } else {
                                    Icons.Outlined.VideoLibrary
                                },
                                contentDescription = stringResource(R.string.nav_exports)
                            )
                        },
                        label = { Text(stringResource(R.string.nav_exports)) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = VoltLime,
                            selectedTextColor = VoltLime,
                            indicatorColor = CarbonElevated,
                            unselectedIconColor = MutedSlate,
                            unselectedTextColor = MutedSlate
                        )
                    )
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = ROUTE_STUDIO,
            modifier = Modifier.padding(innerPadding)
        ) {
            composable(ROUTE_STUDIO) {
                StudioHomeScreen(
                    projects = projects,
                    exports = exports,
                    activeOfflineModel = activeOfflineModel,
                    modelDownloadState = modelDownloadState,
                    onPickVideoUri = viewModel::onVideoUriSelected,
                    onOpenProject = { projectId ->
                        navController.navigate("project/$projectId")
                    },
                    onDeleteProject = viewModel::deleteProject,
                    onOpenExportsTab = {
                        navController.navigate(ROUTE_EXPORTS) {
                            popUpTo(ROUTE_STUDIO)
                            launchSingleTop = true
                        }
                    },
                    onOpenOfflineModels = { showOfflineModelSheet = true }
                )
            }

            composable(ROUTE_EXPORTS) {
                ExportsScreen(
                    exports = exports,
                    onDeleteExport = viewModel::deleteExport
                )
            }

            composable(
                route = ROUTE_PROJECT,
                arguments = listOf(navArgument("projectId") { type = NavType.LongType })
            ) { entry ->
                val projectId = entry.arguments?.getLong("projectId") ?: 0L
                val project by viewModel.observeProject(projectId)
                    .collectAsStateWithLifecycle(initialValue = null)
                val clips by viewModel.observeClipsForProject(projectId)
                    .collectAsStateWithLifecycle(initialValue = emptyList())

                ProjectClipsScreen(
                    project = project,
                    clips = clips,
                    batchExportState = batchExportState,
                    onBack = { navController.popBackStack() },
                    onOpenClipEditor = { clipId ->
                        navController.navigate("editor/$projectId/$clipId")
                    },
                    onExportAllClips = { viewModel.exportAllClips(projectId) },
                    onCancelBatchExport = viewModel::cancelBatchExport,
                    onDismissBatchStatus = viewModel::resetBatchExportState
                )
            }

            composable(
                route = ROUTE_EDITOR,
                arguments = listOf(
                    navArgument("projectId") { type = NavType.LongType },
                    navArgument("clipId") { type = NavType.LongType }
                )
            ) { entry ->
                val projectId = entry.arguments?.getLong("projectId") ?: 0L
                val clipId = entry.arguments?.getLong("clipId") ?: 0L
                val project by viewModel.observeProject(projectId)
                    .collectAsStateWithLifecycle(initialValue = null)
                val clip by viewModel.observeClip(clipId)
                    .collectAsStateWithLifecycle(initialValue = null)

                ClipEditorScreen(
                    project = project,
                    clip = clip,
                    exportState = exportState,
                    hookRegenState = hookRegenState,
                    sceneDirectorState = sceneDirectorState,
                    onBack = { navController.popBackStack() },
                    onUpdateClip = viewModel::updateClip,
                    onRegenerateHooks = viewModel::regenerateHooks,
                    onResetHookRegen = viewModel::resetHookRegenState,
                    onAutoDirectScenes = viewModel::autoDirectScenes,
                    onSearchBrollForCue = viewModel::searchBrollForCue,
                    onSelectWikimediaBroll = viewModel::selectWikimediaBrollForCue,
                    onImportGalleryBroll = viewModel::importGalleryBrollForCue,
                    onGenerateAiVisual = viewModel::generateAiVisualForCue,
                    onResetSceneDirector = viewModel::resetSceneDirectorState,
                    onExportClip = { viewModel.exportClip(projectId, clipId) },
                    onResetExportState = viewModel::resetExportState
                )
            }
        }
    }

    pendingVideoInfo?.let { info ->
        ClipConfiguratorSheet(
            info = info,
            defaultEngine = selectedEngine,
            activeOfflineModel = activeOfflineModel,
            onManageOfflineModels = { showOfflineModelSheet = true },
            onDismiss = viewModel::dismissConfigurator,
            onStartClip = viewModel::startAiClipAnalysis
        )
    }

    AiScanTheaterDialog(
        state = analysisState,
        activeOfflineModel = activeOfflineModel,
        onDismissError = viewModel::resetAnalysisState,
        onRetryWithEngine = viewModel::retryWithEngine,
        onOpenOfflineModels = {
            viewModel.resetAnalysisState()
            showOfflineModelSheet = true
        }
    )

    if (showOfflineModelSheet) {
        OfflineModelManagerSheet(
            installedModels = installedModels,
            activeModel = activeOfflineModel,
            downloadState = modelDownloadState,
            onDownloadModel = viewModel::downloadOfflineModel,
            onCancelDownload = viewModel::cancelModelDownload,
            onSelectActiveModel = viewModel::selectActiveOfflineModel,
            onDeleteModel = viewModel::deleteOfflineModel,
            onImportLocalModelUri = viewModel::importLocalModelUri,
            onDismiss = { showOfflineModelSheet = false }
        )
    }
}
