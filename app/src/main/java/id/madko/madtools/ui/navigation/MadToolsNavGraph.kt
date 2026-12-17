package id.madko.madtools.ui.navigation

import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import id.madko.madtools.AppContainer
import id.madko.madtools.R
import id.madko.madtools.model.AppLanguage
import id.madko.madtools.model.AppSettings
import id.madko.madtools.model.LocalFileItem
import id.madko.madtools.model.PickedDocument
import id.madko.madtools.model.ThemeMode
import id.madko.madtools.model.ToolId
import id.madko.madtools.ui.components.DockTab
import id.madko.madtools.ui.components.FileActionBottomSheet
import id.madko.madtools.ui.components.FloatingDock
import id.madko.madtools.ui.screens.files.FilesScreen
import id.madko.madtools.ui.screens.home.HomeScreen
import id.madko.madtools.ui.screens.tools.ToolsScreen
import id.madko.madtools.ui.screens.workspace.WorkspaceScreen
import id.madko.madtools.ui.screens.workspace.WorkspaceViewModel
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun MadToolsNavGraph(
    container: AppContainer,
    settings: AppSettings,
    pendingSharedUris: List<Uri>,
    onSharedUrisConsumed: () -> Unit,
    onLanguageChange: (AppLanguage) -> Unit,
    onThemeChange: (ThemeMode) -> Unit,
    onRamGuardToggle: (Boolean) -> Unit
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val showBottomBar = currentRoute != Screen.Workspace.route

    val savedFiles by container.fileRepository.savedFiles.collectAsStateWithLifecycle()
    var selectedFileForSheet by remember { mutableStateOf<LocalFileItem?>(null) }
    var preloadedDocs by remember { mutableStateOf<List<PickedDocument>>(emptyList()) }
    var pendingCameraFile by remember { mutableStateOf<File?>(null) }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        container.fileRepository.refreshSavedFiles()
    }

    // Handle external Share / View intents
    LaunchedEffect(pendingSharedUris) {
        if (pendingSharedUris.isNotEmpty()) {
            val imported = pendingSharedUris.mapNotNull { container.fileRepository.importUriToCache(it) }
            onSharedUrisConsumed()
            if (imported.isNotEmpty()) {
                preloadedDocs = imported
                val first = imported.first()
                val targetTool = when {
                    first.mimeType.startsWith("image/") -> ToolId.IMAGES_TO_PDF
                    first.name.endsWith(".docx", true) -> ToolId.WORD_TO_PDF
                    first.name.endsWith(".xlsx", true) -> ToolId.EXCEL_TO_PDF
                    first.name.endsWith(".pptx", true) -> ToolId.PPT_TO_PDF
                    first.name.endsWith(".html", true) -> ToolId.WEB_TO_PDF
                    first.name.endsWith(".epub", true) -> ToolId.EPUB_TO_MD
                    imported.size > 1 -> ToolId.MERGE_PDF
                    else -> ToolId.COMPRESS_PDF
                }
                navController.navigate(Screen.Workspace.createRoute(targetTool))
            }
        }
    }

    val homeFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val doc = container.fileRepository.importUriToCache(uri)
                if (doc != null) {
                    preloadedDocs = listOf(doc)
                    val target = when {
                        doc.mimeType.startsWith("image/") -> ToolId.IMAGES_TO_PDF
                        doc.name.endsWith(".docx", true) -> ToolId.WORD_TO_PDF
                        doc.name.endsWith(".xlsx", true) -> ToolId.EXCEL_TO_PDF
                        doc.name.endsWith(".pptx", true) -> ToolId.PPT_TO_PDF
                        else -> ToolId.COMPRESS_PDF
                    }
                    navController.navigate(Screen.Workspace.createRoute(target))
                }
            }
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val captured = pendingCameraFile
        if (success && captured != null && captured.exists()) {
            preloadedDocs = listOf(
                PickedDocument(
                    name = captured.name,
                    mimeType = "image/jpeg",
                    sizeBytes = captured.length(),
                    cachedFile = captured,
                    pageCount = 0
                )
            )
            navController.navigate(Screen.Workspace.createRoute(ToolId.IMAGES_TO_PDF))
        }
    }

    val navigateToTab: (String, Boolean) -> Unit = { route, restore ->
        if (route == Screen.Home.route) {
            navController.popBackStack(Screen.Home.route, inclusive = false)
        } else {
            navController.navigate(route) {
                popUpTo(navController.graph.findStartDestination().id) { saveState = restore }
                launchSingleTop = true
                restoreState = restore
            }
        }
    }

    Scaffold { innerPadding ->
        Box(modifier = Modifier.fillMaxSize()) {
            val slideSpec = tween<androidx.compose.ui.unit.IntOffset>(
                durationMillis = 280,
                easing = FastOutSlowInEasing
            )
            NavHost(
                navController = navController,
                startDestination = Screen.Home.route,
                enterTransition = {
                    val forward = routeOrder(targetState.destination.route) >= routeOrder(initialState.destination.route)
                    slideInHorizontally(animationSpec = slideSpec) { width -> if (forward) width else -width }
                },
                exitTransition = {
                    val forward = routeOrder(targetState.destination.route) >= routeOrder(initialState.destination.route)
                    slideOutHorizontally(animationSpec = slideSpec) { width -> if (forward) -width else width }
                },
                popEnterTransition = {
                    val backward = routeOrder(targetState.destination.route) <= routeOrder(initialState.destination.route)
                    slideInHorizontally(animationSpec = slideSpec) { width -> if (backward) -width else width }
                },
                popExitTransition = {
                    val backward = routeOrder(targetState.destination.route) <= routeOrder(initialState.destination.route)
                    slideOutHorizontally(animationSpec = slideSpec) { width -> if (backward) width else -width }
                },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = innerPadding.calculateTopPadding())
            ) {
            composable(Screen.Home.route) {
                HomeScreen(
                    recentFiles = savedFiles,
                    onSearchClick = {
                        navigateToTab(Screen.Tools.createRoute(focusSearch = true), false)
                    },
                    onPickFileClick = {
                        homeFilePicker.launch(arrayOf("application/pdf", "image/*", "*/*"))
                    },
                    onScanClick = {
                        val photoFile = container.fileRepository.createTempFile("scan", ".jpg")
                        pendingCameraFile = photoFile
                        val uri = container.fileRepository.getShareUri(photoFile)
                        runCatching { cameraLauncher.launch(uri) }.onFailure {
                            Toast.makeText(context, "Camera unavailable", Toast.LENGTH_SHORT).show()
                        }
                    },
                    onToolClick = { toolId ->
                        preloadedDocs = emptyList()
                        navController.navigate(Screen.Workspace.createRoute(toolId))
                    },
                    onAllToolsClick = {
                        navigateToTab(Screen.Tools.createRoute(false), true)
                    },
                    onFileClick = { file ->
                        selectedFileForSheet = file
                    }
                )
            }

            composable(
                route = Screen.Tools.route,
                arguments = listOf(navArgument("focusSearch") {
                    type = NavType.BoolType
                    defaultValue = false
                })
            ) { entry ->
                val focusSearch = entry.arguments?.getBoolean("focusSearch") ?: false
                ToolsScreen(
                    focusSearchOnOpen = focusSearch,
                    onToolClick = { toolId ->
                        preloadedDocs = emptyList()
                        navController.navigate(Screen.Workspace.createRoute(toolId))
                    }
                )
            }

            composable(Screen.Files.route) {
                FilesScreen(
                    files = savedFiles,
                    settings = settings,
                    onFileClick = { file -> selectedFileForSheet = file },
                    onThemeChange = onThemeChange,
                    onLanguageChange = onLanguageChange,
                    onRamGuardToggle = onRamGuardToggle
                )
            }

            composable(
                route = Screen.Workspace.route,
                arguments = listOf(navArgument("toolId") { type = NavType.StringType })
            ) { entry ->
                val toolId = ToolId.fromRouteKey(entry.arguments?.getString("toolId")) ?: ToolId.COMPRESS_PDF
                val vm = remember(toolId) {
                    WorkspaceViewModel(
                        toolId = toolId,
                        fileRepository = container.fileRepository,
                        settingsRepository = container.settingsRepository,
                        previewRepository = container.previewRepository,
                        toolProcessor = container.toolProcessor
                    ).also { viewModel ->
                        if (preloadedDocs.isNotEmpty()) {
                            viewModel.setDocuments(preloadedDocs)
                            preloadedDocs = emptyList()
                        }
                    }
                }
                WorkspaceScreen(
                    toolId = toolId,
                    viewModel = vm,
                    onBack = { navController.popBackStack() },
                    onOpenOutputFile = { file, mime ->
                        launchSafeIntent(context, container.fileRepository.buildOpenFileIntent(file, mime))
                    },
                    onShareOutputFile = { file, mime ->
                        launchSafeIntent(
                            context,
                            android.content.Intent.createChooser(
                                container.fileRepository.buildShareIntent(file, mime),
                                context.getString(R.string.action_share)
                            )
                        )
                    }
                )
            }
        }

            if (showBottomBar) {
                val selectedTab = when {
                    currentRoute?.startsWith("tools") == true -> DockTab.TOOLS
                    currentRoute == Screen.Files.route -> DockTab.FILES
                    else -> DockTab.HOME
                }
                FloatingDock(
                    selectedTab = selectedTab,
                    onTabSelected = { tab ->
                        val targetRoute = when (tab) {
                            DockTab.HOME -> Screen.Home.route
                            DockTab.TOOLS -> Screen.Tools.createRoute(false)
                            DockTab.FILES -> Screen.Files.route
                        }
                        navigateToTab(targetRoute, true)
                    },
                    onFabClick = {
                        homeFilePicker.launch(arrayOf("application/pdf", "image/*", "*/*"))
                    },
                    modifier = Modifier.align(Alignment.BottomCenter)
                )
            }
        }
    }

    val sheetFile = selectedFileForSheet
    if (sheetFile != null) {
        FileActionBottomSheet(
            file = sheetFile,
            onDismiss = { selectedFileForSheet = null },
            onRunTool = { toolId, fileItem ->
                scope.launch {
                    val doc = container.fileRepository.importLocalFile(fileItem)
                    if (doc != null) {
                        preloadedDocs = listOf(doc)
                        navController.navigate(Screen.Workspace.createRoute(toolId))
                    }
                }
            },
            onOpen = { fileItem ->
                container.fileRepository.buildOpenIntent(fileItem)?.let { intent ->
                    launchSafeIntent(context, intent)
                }
            },
            onShare = { fileItem ->
                container.fileRepository.buildShareIntent(fileItem)?.let { intent ->
                    launchSafeIntent(
                        context,
                        android.content.Intent.createChooser(intent, context.getString(R.string.action_share))
                    )
                }
            }
        )
    }
}

private fun routeOrder(route: String?): Int = when {
    route == Screen.Home.route -> 0
    route?.startsWith("tools") == true -> 1
    route == Screen.Files.route -> 2
    route?.startsWith("workspace") == true -> 3
    else -> 0
}

private fun launchSafeIntent(context: Context, intent: android.content.Intent) {
    runCatching {
        context.startActivity(intent)
    }.onFailure {
        Toast.makeText(context, "No app found to handle this file", Toast.LENGTH_SHORT).show()
    }
}
