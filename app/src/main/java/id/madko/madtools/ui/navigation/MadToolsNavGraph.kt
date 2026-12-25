package id.madko.madtools.ui.navigation

import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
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
import id.madko.madtools.ui.components.ProPaywallSheet
import id.madko.madtools.ui.screens.files.FilesScreen
import id.madko.madtools.ui.screens.home.HomeScreen
import id.madko.madtools.ui.screens.settings.SettingsScreen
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
    val proState by container.billingRepository.proState.collectAsStateWithLifecycle()
    val proOffers by container.billingRepository.offers.collectAsStateWithLifecycle()
    var selectedFileForSheet by remember { mutableStateOf<LocalFileItem?>(null) }
    var showPaywallFromHome by remember { mutableStateOf(false) }
    var preloadedDocs by remember { mutableStateOf<List<PickedDocument>>(emptyList()) }
    var pendingCameraFile by remember { mutableStateOf<File?>(null) }
    var focusToolsSearchTrigger by remember { mutableIntStateOf(0) }

    val pagerState = rememberPagerState(initialPage = 0, pageCount = { DockTab.entries.size })
    val context = LocalContext.current
    val appContext = remember(context) { context.applicationContext }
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

    BackHandler(enabled = showBottomBar && pagerState.currentPage != 0) {
        scope.launch { pagerState.animateScrollToPage(0) }
    }

    Scaffold { innerPadding ->
        Box(modifier = Modifier.fillMaxSize()) {
            val slideSpec = tween<androidx.compose.ui.unit.IntOffset>(
                durationMillis = 280,
                easing = FastOutSlowInEasing
            )
            NavHost(
                navController = navController,
                startDestination = Screen.Main.route,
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
            composable(Screen.Main.route) {
                HorizontalPager(
                    state = pagerState,
                    beyondViewportPageCount = 1,
                    modifier = Modifier.fillMaxSize()
                ) { page ->
                    when (DockTab.entries[page]) {
                        DockTab.HOME -> HomeScreen(
                            recentFiles = savedFiles,
                            isProUser = proState.isPro,
                            onSearchClick = {
                                focusToolsSearchTrigger++
                                scope.launch { pagerState.animateScrollToPage(DockTab.TOOLS.ordinal) }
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
                                scope.launch { pagerState.animateScrollToPage(DockTab.TOOLS.ordinal) }
                            },
                            onFileClick = { file ->
                                selectedFileForSheet = file
                            }
                        )

                        DockTab.TOOLS -> ToolsScreen(
                            focusSearchTrigger = focusToolsSearchTrigger,
                            isProUser = proState.isPro,
                            onToolClick = { toolId ->
                                preloadedDocs = emptyList()
                                navController.navigate(Screen.Workspace.createRoute(toolId))
                            }
                        )

                        DockTab.FILES -> FilesScreen(
                            files = savedFiles,
                            previewRepository = container.previewRepository,
                            onFileClick = { file -> selectedFileForSheet = file },
                            onDeleteFiles = { items ->
                                scope.launch {
                                    val count = container.fileRepository.deleteSavedFiles(items)
                                    Toast.makeText(
                                        context,
                                        context.getString(R.string.files_deleted_count_toast, count),
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                        )

                        DockTab.SETTINGS -> SettingsScreen(
                            settings = settings,
                            proState = proState,
                            isDebuggable = container.billingRepository.isDebuggable,
                            onUpgradeProClick = { showPaywallFromHome = true },
                            onRestoreProClick = {
                                container.billingRepository.restorePurchases { active ->
                                    android.os.Handler(android.os.Looper.getMainLooper()).post {
                                        Toast.makeText(
                                            appContext,
                                            if (active) R.string.pro_restored_active else R.string.pro_restored_none,
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                }
                            },
                            onDebugProToggle = { enabled ->
                                scope.launch { container.billingRepository.setDebugProOverride(enabled) }
                            },
                            onThemeChange = onThemeChange,
                            onLanguageChange = onLanguageChange,
                            onRamGuardToggle = onRamGuardToggle
                        )
                    }
                }
            }

            composable(
                route = Screen.Workspace.route,
                arguments = listOf(navArgument("toolId") { type = NavType.StringType })
            ) { entry ->
                val toolId = ToolId.fromRouteKey(entry.arguments?.getString("toolId")) ?: ToolId.COMPRESS_PDF
                val vm: WorkspaceViewModel = viewModel(
                    viewModelStoreOwner = entry,
                    key = "workspace_${toolId.routeKey}",
                    factory = WorkspaceViewModel.factory(
                        toolId = toolId,
                        fileRepository = container.fileRepository,
                        settingsRepository = container.settingsRepository,
                        billingRepository = container.billingRepository,
                        previewRepository = container.previewRepository,
                        toolProcessor = container.toolProcessor
                    )
                )
                LaunchedEffect(vm, preloadedDocs) {
                    if (preloadedDocs.isNotEmpty()) {
                        vm.setDocuments(preloadedDocs)
                        preloadedDocs = emptyList()
                    }
                }
                WorkspaceScreen(
                    toolId = toolId,
                    viewModel = vm,
                    proState = proState,
                    proOffers = proOffers,
                    onSubscribePro = { activity, planId ->
                        container.billingRepository.launchPurchase(activity, planId)
                    },
                    onRestorePro = {
                        container.billingRepository.restorePurchases { active ->
                            android.os.Handler(android.os.Looper.getMainLooper()).post {
                                Toast.makeText(
                                    appContext,
                                    if (active) R.string.pro_restored_active else R.string.pro_restored_none,
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    },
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
                val selectedTab = DockTab.entries[pagerState.currentPage]
                FloatingDock(
                    selectedTab = selectedTab,
                    onTabSelected = { tab ->
                        scope.launch { pagerState.animateScrollToPage(tab.ordinal) }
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
            },
            onDelete = { fileItem ->
                scope.launch {
                    val deleted = container.fileRepository.deleteSavedFile(fileItem)
                    Toast.makeText(
                        context,
                        if (deleted) R.string.file_deleted_toast else R.string.file_delete_failed_toast,
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        )
    }

    if (showPaywallFromHome) {
        ProPaywallSheet(
            proState = proState,
            offers = proOffers,
            onSubscribe = { activity, planId ->
                container.billingRepository.launchPurchase(activity, planId)
            },
            onRestore = {
                container.billingRepository.restorePurchases { active ->
                    android.os.Handler(android.os.Looper.getMainLooper()).post {
                        Toast.makeText(
                            appContext,
                            if (active) R.string.pro_restored_active else R.string.pro_restored_none,
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            },
            onDismiss = { showPaywallFromHome = false }
        )
    }
}

private fun routeOrder(route: String?): Int = when {
    route?.startsWith("workspace") == true -> 1
    else -> 0
}

private fun launchSafeIntent(context: Context, intent: android.content.Intent) {
    runCatching {
        context.startActivity(intent)
    }.onFailure {
        Toast.makeText(context, "No app found to handle this file", Toast.LENGTH_SHORT).show()
    }
}
