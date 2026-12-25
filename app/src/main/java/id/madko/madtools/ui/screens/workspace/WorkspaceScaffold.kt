package id.madko.madtools.ui.screens.workspace

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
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
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.outlined.WorkspacePremium
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.madko.madtools.R
import id.madko.madtools.data.FileRepository
import id.madko.madtools.data.PurchaseLaunchResult
import id.madko.madtools.engine.WatermarkMode
import id.madko.madtools.model.ProPlanId
import id.madko.madtools.model.ProPlanOffer
import id.madko.madtools.model.ProState
import id.madko.madtools.model.ToolCatalog
import id.madko.madtools.model.ToolId
import id.madko.madtools.model.WorkspaceState
import id.madko.madtools.model.WorkspaceTemplate
import id.madko.madtools.ui.components.PdfPageBar
import id.madko.madtools.ui.components.ProPaywallSheet
import id.madko.madtools.ui.screens.workspace.templates.CompareImagesTemplate
import id.madko.madtools.ui.screens.workspace.templates.CompressTemplate
import id.madko.madtools.ui.screens.workspace.templates.ConversionMarkdownTemplate
import id.madko.madtools.ui.screens.workspace.templates.FormTextTemplate
import id.madko.madtools.ui.screens.workspace.templates.InteractiveCanvasTemplate
import id.madko.madtools.ui.screens.workspace.templates.LayoutSettingsTemplate
import id.madko.madtools.ui.screens.workspace.templates.PageGridTemplate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkspaceScreen(
    toolId: ToolId,
    viewModel: WorkspaceViewModel,
    proState: ProState = ProState(),
    proOffers: List<ProPlanOffer> = emptyList(),
    onSubscribePro: (android.app.Activity, ProPlanId) -> PurchaseLaunchResult = { _, _ -> PurchaseLaunchResult.ProductNotConfigured },
    onRestorePro: () -> Unit = {},
    onBack: () -> Unit,
    onOpenOutputFile: (File, String) -> Unit,
    onShareOutputFile: (File, String) -> Unit
) {
    val tool = ToolCatalog.get(toolId)
    val state by viewModel.state.collectAsStateWithLifecycle()
    val options by viewModel.options.collectAsStateWithLifecycle()
    val canUndo by viewModel.canUndo.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var showFormSheet by remember { mutableStateOf(false) }
    var showPaywallSheet by remember { mutableStateOf(false) }

    LaunchedEffect(viewModel) {
        viewModel.proRequiredEvent.collect {
            showPaywallSheet = true
        }
    }

    val singlePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) viewModel.onUrisPicked(listOf(uri), append = false)
    }

    val multiPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) viewModel.onUrisPicked(uris, append = true)
    }

    val signatureImagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                decodeSampledBitmapFromUri(context, uri, maxDim = 1024)?.let { bmp ->
                    viewModel.updateOptions { opt ->
                        val b = opt.overlayBox
                        val ratio = bmp.height.toFloat() / bmp.width.coerceAtLeast(1)
                        val fittedH = (b.width * ratio * 0.707f).coerceIn(0.04f, 0.50f)
                        val clampedTop = b.top.coerceIn(0f, 1f - fittedH)
                        opt.copy(
                            signatureBitmap = bmp,
                            overlayBox = b.copy(top = clampedTop, height = fittedH)
                        )
                    }
                }
            }
        }
    }

    val watermarkImagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                decodeSampledBitmapFromUri(context, uri, maxDim = 1024)?.let { bmp ->
                    viewModel.updateOptions {
                        it.copy(
                            watermarkBitmap = bmp,
                            watermarkMode = WatermarkMode.IMAGE
                        )
                    }
                }
            }
        }
    }

    val launchPicker: (Boolean) -> Unit = { append ->
        val mimes = tool.acceptedMimeTypes.toTypedArray()
        if (tool.allowMultipleFiles || append) {
            multiPicker.launch(mimes)
        } else {
            singlePicker.launch(mimes)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                windowInsets = WindowInsets(0, 0, 0, 0),
                title = {
                    Column {
                        Text(
                            text = stringResource(tool.titleRes),
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = stringResource(tool.descRes),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                },
                actions = {
                    if (state is WorkspaceState.Ready) {
                        IconButton(
                            onClick = { viewModel.undo() },
                            enabled = canUndo
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.Undo,
                                contentDescription = "Undo"
                            )
                        }
                        IconButton(onClick = { viewModel.resetOptions() }) {
                            Icon(
                                imageVector = Icons.Outlined.RestartAlt,
                                contentDescription = "Reset"
                            )
                        }
                        IconButton(onClick = { viewModel.clearFiles() }) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = "Clear files"
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (val s = state) {
                is WorkspaceState.Empty -> {
                    if (toolId == ToolId.WEB_TO_PDF) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            ConversionMarkdownTemplate(
                                toolId = toolId,
                                files = emptyList(),
                                options = options,
                                previewRepository = viewModel.previewRepository,
                                onOpenFormSheet = { showFormSheet = true },
                                modifier = Modifier.fillMaxSize()
                            )
                            Row(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .navigationBarsPadding()
                                    .padding(bottom = 16.dp, start = 16.dp, end = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                FilledTonalButton(
                                    onClick = { launchPicker(false) },
                                    shape = CircleShape,
                                    modifier = Modifier.height(50.dp)
                                ) {
                                    Text(stringResource(R.string.action_pick_file))
                                }
                                FilledTonalButton(
                                    onClick = { showFormSheet = true },
                                    shape = CircleShape,
                                    modifier = Modifier.height(50.dp)
                                ) {
                                    Icon(Icons.Outlined.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("HTML")
                                }
                                Button(
                                    onClick = { viewModel.processNow() },
                                    shape = CircleShape,
                                    elevation = ButtonDefaults.buttonElevation(
                                        defaultElevation = 0.dp,
                                        pressedElevation = 0.dp
                                    ),
                                    modifier = Modifier.height(50.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.ws_process_now),
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    } else {
                        EmptyWorkspaceView(
                            onPickClick = { launchPicker(false) }
                        )
                    }
                }

                is WorkspaceState.Ready -> {
                    Box(modifier = Modifier.fillMaxSize()) {
                        Column(modifier = Modifier.fillMaxSize()) {
                            if (s.showRamGuardWarning) {
                                RamGuardBanner()
                            }
                            if (ToolCatalog.requiresPro(toolId, options) && !proState.isPro) {
                                ProUpgradeBanner(
                                    onClick = { showPaywallSheet = true }
                                )
                            }
                            Box(modifier = Modifier.weight(1f)) {
                                when (tool.template) {
                                    WorkspaceTemplate.PAGE_GRID -> PageGridTemplate(
                                        toolId = toolId,
                                        files = s.files,
                                        options = options,
                                        previewRepository = viewModel.previewRepository,
                                        onUpdateOptions = { transform -> viewModel.updateOptions(transform = transform) },
                                        onAddMoreFiles = { launchPicker(true) },
                                        onReorderFiles = viewModel::setFileOrder,
                                        onRemoveFileAt = viewModel::removeFileAt
                                    )

                                    WorkspaceTemplate.COMPRESS -> CompressTemplate(
                                        files = s.files,
                                        options = options,
                                        previewRepository = viewModel.previewRepository,
                                        onUpdateOptions = { transform -> viewModel.updateOptions(transform = transform) }
                                    )

                                    WorkspaceTemplate.INTERACTIVE_CANVAS -> InteractiveCanvasTemplate(
                                        toolId = toolId,
                                        files = s.files,
                                        options = options,
                                        previewRepository = viewModel.previewRepository,
                                        onUpdateOptions = { transform -> viewModel.updateOptions(transform = transform) },
                                        onUpdateOptionsTransient = { transform ->
                                            viewModel.updateOptions(recordHistory = false, transform = transform)
                                        },
                                        onCommitOptionsHistory = viewModel::commitHistorySnapshot,
                                        onOpenFormSheet = { showFormSheet = true }
                                    )

                                    WorkspaceTemplate.LAYOUT_SETTINGS -> LayoutSettingsTemplate(
                                        toolId = toolId,
                                        files = s.files,
                                        options = options,
                                        previewRepository = viewModel.previewRepository,
                                        onUpdateOptions = { transform -> viewModel.updateOptions(transform = transform) }
                                    )

                                    WorkspaceTemplate.FORM_TEXT -> FormTextTemplate(
                                        toolId = toolId,
                                        files = s.files,
                                        options = options,
                                        previewRepository = viewModel.previewRepository,
                                        onUpdateOptions = { transform -> viewModel.updateOptions(transform = transform) },
                                        onOpenFormSheet = { showFormSheet = true }
                                    )

                                    WorkspaceTemplate.COMPARE_IMAGES -> CompareImagesTemplate(
                                        toolId = toolId,
                                        files = s.files,
                                        options = options,
                                        previewRepository = viewModel.previewRepository,
                                        onUpdateOptions = { transform -> viewModel.updateOptions(transform = transform) },
                                        onAddMoreFiles = { launchPicker(true) },
                                        onRemoveFileAt = viewModel::removeFileAt,
                                        onOpenFormSheet = { showFormSheet = true }
                                    )

                                    WorkspaceTemplate.CONVERSION_MARKDOWN -> ConversionMarkdownTemplate(
                                        toolId = toolId,
                                        files = s.files,
                                        options = options,
                                        previewRepository = viewModel.previewRepository,
                                        onOpenFormSheet = { showFormSheet = true }
                                    )
                                }
                            }
                        }

                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .navigationBarsPadding()
                                .padding(bottom = 16.dp, start = 16.dp, end = 16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            val showFloatingPageBar = tool.template in listOf(
                                WorkspaceTemplate.INTERACTIVE_CANVAS,
                                WorkspaceTemplate.LAYOUT_SETTINGS
                            ) || toolId in listOf(ToolId.EDIT_TEXT, ToolId.COMPARE_PDF, ToolId.REPLACE_IMAGE)
                            if (showFloatingPageBar) {
                                val pageBarCount = when (toolId) {
                                    ToolId.COMPARE_PDF -> maxOf(
                                        s.files.getOrNull(0)?.pageCount ?: 1,
                                        s.files.getOrNull(1)?.pageCount ?: 1
                                    ).coerceAtLeast(1)
                                    ToolId.REPLACE_IMAGE -> (s.files.firstOrNull {
                                        it.cachedFile.extension.equals("pdf", true)
                                    }?.pageCount ?: 1).coerceAtLeast(1)
                                    else -> (s.files.firstOrNull()?.pageCount ?: 1).coerceAtLeast(1)
                                }
                                PdfPageBar(
                                    currentPageIndex = options.targetPageIndex,
                                    pageCount = pageBarCount,
                                    onPrevious = {
                                        viewModel.updateOptions { it.copy(targetPageIndex = it.targetPageIndex - 1) }
                                    },
                                    onNext = {
                                        viewModel.updateOptions { it.copy(targetPageIndex = it.targetPageIndex + 1) }
                                    }
                                )
                            }

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (toolHasFormSheet(toolId)) {
                                    FilledTonalButton(
                                        onClick = { showFormSheet = true },
                                        shape = CircleShape,
                                        contentPadding = PaddingValues(0.dp),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                        colors = ButtonDefaults.filledTonalButtonColors(
                                            containerColor = MaterialTheme.colorScheme.surface,
                                            contentColor = MaterialTheme.colorScheme.primary
                                        ),
                                        elevation = ButtonDefaults.buttonElevation(
                                            defaultElevation = 0.dp,
                                            pressedElevation = 0.dp
                                        ),
                                        modifier = Modifier.size(50.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Tune,
                                            contentDescription = "Form",
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }

                                Button(
                                    onClick = {
                                        if (toolMissingRequiredInput(toolId, options)) {
                                            showFormSheet = true
                                        } else {
                                            viewModel.processNow()
                                        }
                                    },
                                    shape = CircleShape,
                                    elevation = ButtonDefaults.buttonElevation(
                                        defaultElevation = 0.dp,
                                        pressedElevation = 0.dp
                                    ),
                                    modifier = Modifier.height(50.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.ws_process_now),
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 14.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                is WorkspaceState.Processing -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = stringResource(R.string.ws_processing),
                            style = MaterialTheme.typography.titleMedium
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        LinearProgressIndicator(
                            progress = { s.progress.coerceIn(0.05f, 1f) },
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (s.statusMessage.isNotBlank()) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = s.statusMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                is WorkspaceState.Success -> {
                    SuccessWorkspaceView(
                        state = s,
                        onOpen = {
                            val file = s.outputFile ?: return@SuccessWorkspaceView
                            onOpenOutputFile(file, FileRepository.guessMimeType(file.name))
                        },
                        onShare = {
                            val file = s.outputFile ?: return@SuccessWorkspaceView
                            onShareOutputFile(file, FileRepository.guessMimeType(file.name))
                        },
                        onCopyMarkdown = { md ->
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("Markdown", md))
                            Toast.makeText(
                                context,
                                context.getString(R.string.ws_copied_toast),
                                Toast.LENGTH_SHORT
                            ).show()
                        },
                        onProcessAnother = { viewModel.resetToReady() }
                    )
                }

                is WorkspaceState.Error -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(48.dp)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = stringResource(R.string.ws_error_title),
                            style = MaterialTheme.typography.titleMedium
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = s.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(20.dp))
                        Button(onClick = { viewModel.resetToReady() }) {
                            Text(stringResource(R.string.ws_retry))
                        }
                    }
                }
            }
        }
        if (showFormSheet) {
            val activePageCount = ((state as? WorkspaceState.Ready)?.files?.firstOrNull()?.pageCount ?: 1)
                .coerceAtLeast(1)
            WorkspaceFormSheet(
                toolId = toolId,
                options = options,
                pageCount = activePageCount,
                onUpdateOptions = { transform -> viewModel.updateOptions(transform = transform) },
                onUpdateOptionsTransient = { transform ->
                    viewModel.updateOptions(recordHistory = false, transform = transform)
                },
                onCommitOptionsHistory = viewModel::commitHistorySnapshot,
                onPickSignatureImage = { signatureImagePicker.launch(arrayOf("image/*")) },
                onPickWatermarkImage = { watermarkImagePicker.launch(arrayOf("image/*")) },
                onDismiss = { showFormSheet = false },
                onProcessNow = { viewModel.processNow() }
            )
        }
        if (showPaywallSheet) {
            ProPaywallSheet(
                proState = proState,
                offers = proOffers,
                onSubscribe = onSubscribePro,
                onRestore = onRestorePro,
                onDismiss = { showPaywallSheet = false }
            )
        }
    }
}

@Composable
private fun EmptyWorkspaceView(onPickClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Outlined.FolderOpen,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(54.dp)
        )
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = stringResource(R.string.ws_empty_title),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.ws_empty_desc),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(22.dp))
        Button(
            onClick = onPickClick,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.height(48.dp)
        ) {
            Text(stringResource(R.string.action_pick_file))
        }
    }
}

@Composable
private fun RamGuardBanner() {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        shape = RoundedCornerShape(12.dp)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Outlined.WarningAmber,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = stringResource(R.string.ws_ram_guard_warning),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun ProUpgradeBanner(
    onClick: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Outlined.WorkspacePremium,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.pro_banner_upgrade_required),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
    }
}

@Composable
private fun SuccessWorkspaceView(
    state: WorkspaceState.Success,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onCopyMarkdown: (String) -> Unit,
    onProcessAnother: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = Icons.Outlined.CheckCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(48.dp)
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = stringResource(R.string.ws_success_title),
                    style = MaterialTheme.typography.titleLarge
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = state.outputFileName,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = "${state.summary} • ${FileRepository.formatFileSize(state.outputSizeBytes)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(18.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onOpen,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Outlined.OpenInNew, null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.action_open))
                    }
                    FilledTonalButton(
                        onClick = onShare,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Outlined.Share, null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.action_share))
                    }
                }
            }
        }

        val previewText = state.markdownText ?: state.diffText
        if (!previewText.isNullOrBlank()) {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (state.markdownText != null) "Markdown (.md)" else "Diff",
                            style = MaterialTheme.typography.titleMedium
                        )
                        OutlinedButton(onClick = { onCopyMarkdown(previewText) }) {
                            Icon(Icons.Outlined.ContentCopy, null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.ws_copy_markdown))
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = previewText.take(4000),
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(12.dp))
                            .padding(12.dp)
                    )
                }
            }
        }

        OutlinedButton(
            onClick = onProcessAnother,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp)
        ) {
            Text(stringResource(R.string.ws_retry))
        }
    }
}

private suspend fun decodeSampledBitmapFromUri(
    context: Context,
    uri: Uri,
    maxDim: Int = 1024
): Bitmap? = withContext(Dispatchers.IO) {
    runCatching {
        val resolver = context.contentResolver
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOpts)
        }
        if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) return@runCatching null

        var sample = 1
        while (boundsOpts.outWidth / sample > maxDim || boundsOpts.outHeight / sample > maxDim) {
            sample *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
        resolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        }
    }.getOrNull()
}
