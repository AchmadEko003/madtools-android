package id.madko.madtools.ui.screens.workspace.templates

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.madko.madtools.R
import id.madko.madtools.data.FileRepository
import id.madko.madtools.data.PdfPreviewRepository
import id.madko.madtools.engine.ImageReplacementKey
import id.madko.madtools.engine.PdfImageEngine
import id.madko.madtools.engine.ToolOptions
import id.madko.madtools.model.PickedDocument
import id.madko.madtools.model.ToolId
import id.madko.madtools.ui.components.PdfPageBar
import id.madko.madtools.ui.components.PdfPageThumbnail
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CompareImagesTemplate(
    toolId: ToolId,
    files: List<PickedDocument>,
    options: ToolOptions,
    previewRepository: PdfPreviewRepository,
    onUpdateOptions: ((ToolOptions) -> ToolOptions) -> Unit,
    onAddMoreFiles: () -> Unit,
    onRemoveFileAt: (Int) -> Unit = {},
    onOpenFormSheet: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(
                start = 16.dp,
                top = 12.dp,
                end = 16.dp,
                bottom = navBottom + 88.dp
            ),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (toolId == ToolId.COMPARE_PDF) {
            val docA = files.getOrNull(0)
            val docB = files.getOrNull(1)
            val maxPages = max(docA?.pageCount ?: 1, docB?.pageCount ?: 1).coerceAtLeast(1)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Card(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column {
                        Text(
                            text = "Versi A",
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                        if (docA != null) {
                            PdfPageThumbnail(
                                pdfFile = docA.cachedFile,
                                pageIndex = options.targetPageIndex.coerceIn(0, (docA.pageCount - 1).coerceAtLeast(0)),
                                previewRepository = previewRepository,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Text(
                                text = docA.name,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
                Card(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column {
                        Text(
                            text = "Versi B",
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                        if (docB != null) {
                            PdfPageThumbnail(
                                pdfFile = docB.cachedFile,
                                pageIndex = options.targetPageIndex.coerceIn(0, (docB.pageCount - 1).coerceAtLeast(0)),
                                previewRepository = previewRepository,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Text(
                                text = docB.name,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        } else {
                            OutlinedButton(
                                onClick = onAddMoreFiles,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp)
                            ) {
                                Text("Pilih PDF B")
                            }
                        }
                    }
                }
            }
        } else {
            // IMAGES_TO_PDF, PDF_TO_IMAGES, EXTRACT_IMAGES, REPLACE_IMAGE
            if (toolId in listOf(ToolId.PDF_TO_IMAGES, ToolId.EXTRACT_IMAGES)) {
                val pdfDoc = files.firstOrNull()
                if (pdfDoc != null) {
                    val maxPages = pdfDoc.pageCount.coerceAtLeast(1)
                    // Stacked page preview card (70% height, matching REPLACE_IMAGE)
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth(0.70f)
                            .align(Alignment.CenterHorizontally)
                    ) {
                        PdfPageThumbnail(
                            pdfFile = pdfDoc.cachedFile,
                            pageIndex = 0,
                            previewRepository = previewRepository,
                            targetWidthPx = 720,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    // Compact information card below the preview
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            Text(
                                text = pdfDoc.name,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Hal. 1/$maxPages • ${FileRepository.formatFileSize(pdfDoc.sizeBytes)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else if (toolId == ToolId.REPLACE_IMAGE) {
                val context = LocalContext.current
                val scope = rememberCoroutineScope()
                val pdfIdx = files.indexOfFirst { it.cachedFile.extension.equals("pdf", true) }
                val pdfDoc = if (pdfIdx >= 0) files[pdfIdx] else files.firstOrNull()
                val maxPages = (pdfDoc?.pageCount ?: 1).coerceAtLeast(1)
                val pageIdx = options.targetPageIndex.coerceIn(0, maxPages - 1)
                val selectedIdx = options.replaceImageIndex

                val perImagePicker = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenDocument()
                ) { uri ->
                    if (uri != null) {
                        val targetPage = pageIdx
                        val targetIdx = selectedIdx
                        scope.launch {
                            val copiedPath = withContext(Dispatchers.IO) {
                                val destDir = File(context.cacheDir, "madtools_work").apply { mkdirs() }
                                val destFile = File(destDir, "repl_p${targetPage}_i${targetIdx}_${System.currentTimeMillis()}.img")
                                val copied = runCatching {
                                    context.contentResolver.openInputStream(uri)?.use { input ->
                                        FileOutputStream(destFile).use { output -> input.copyTo(output) }
                                    }
                                    destFile.exists() && destFile.length() > 0L
                                }.getOrDefault(false)
                                if (copied) destFile.absolutePath else null
                            }
                            if (copiedPath != null) {
                                val key = ImageReplacementKey(targetPage, targetIdx)
                                onUpdateOptions { opt ->
                                    opt.copy(imageReplacements = opt.imageReplacements + (key to copiedPath))
                                }
                            }
                        }
                    }
                }

                var embeddedImages by remember(pdfDoc?.cachedFile?.absolutePath, pageIdx) {
                    mutableStateOf<List<PdfImageEngine.EmbeddedPdfImage>>(emptyList())
                }
                var isScanningImages by remember(pdfDoc?.cachedFile?.absolutePath, pageIdx) {
                    mutableStateOf(false)
                }
                var showCompareSheet by remember { mutableStateOf(false) }

                LaunchedEffect(pdfDoc?.cachedFile?.absolutePath, pageIdx) {
                    val file = pdfDoc?.cachedFile ?: return@LaunchedEffect
                    isScanningImages = true
                    val found = withContext(Dispatchers.IO) {
                        runCatching { PdfImageEngine().listPageImages(file, pageIdx) }
                            .getOrDefault(emptyList())
                    }
                    embeddedImages = found
                    isScanningImages = false
                    if (found.isNotEmpty() && options.replaceImageIndex >= found.size) {
                        onUpdateOptions { it.copy(replaceImageIndex = 0) }
                    }
                }

                if (pdfDoc != null) {
                    // Stacked page preview card (70% height, preserving aspect ratio)
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth(0.70f)
                            .align(Alignment.CenterHorizontally)
                    ) {
                        PdfPageThumbnail(
                            pdfFile = pdfDoc.cachedFile,
                            pageIndex = pageIdx,
                            previewRepository = previewRepository,
                            targetWidthPx = 720,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    // Compact information card below the preview
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = pdfDoc.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Hal. ${pageIdx + 1}/$maxPages • ${FileRepository.formatFileSize(pdfDoc.sizeBytes)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (options.imageReplacements.isNotEmpty()) {
                                    Text(
                                        text = "${options.imageReplacements.size} gambar siap diganti",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                            if (pdfIdx >= 0) {
                                IconButton(onClick = { onRemoveFileAt(pdfIdx) }) {
                                    Icon(Icons.Outlined.Close, contentDescription = "Remove")
                                }
                            }
                        }
                    }
                }

                Text(
                    text = "Pilih gambar untuk mengganti gambar pada halaman ${pageIdx + 1}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (isScanningImages) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Text("Memindai gambar...", style = MaterialTheme.typography.bodySmall)
                    }
                } else if (embeddedImages.isEmpty()) {
                    Card(
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                    ) {
                        Text(
                            text = "Tidak ada gambar tertanam di halaman ini.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        embeddedImages.chunked(2).forEach { rowItems ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                rowItems.forEach { item ->
                                    val key = ImageReplacementKey(pageIdx, item.index)
                                    val replacementPath = options.imageReplacements[key]
                                    val isReplaced = replacementPath != null
                                    val isSelected = selectedIdx == item.index
                                    val replacementThumb by produceState<Bitmap?>(
                                        initialValue = null,
                                        key1 = replacementPath
                                    ) {
                                        value = replacementPath?.let { path ->
                                            decodeSampledFileBitmap(path, maxDim = 320)
                                        }
                                    }

                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = if (isSelected) MaterialTheme.colorScheme.primaryContainer
                                        else MaterialTheme.colorScheme.surface,
                                        border = BorderStroke(
                                            width = if (isSelected || isReplaced) 2.dp else 1.dp,
                                            color = if (isSelected || isReplaced) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.outlineVariant
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .clickable {
                                                onUpdateOptions { it.copy(replaceImageIndex = item.index) }
                                                showCompareSheet = true
                                            }
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(8.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(128.dp)
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                                            ) {
                                                val displayThumb = replacementThumb ?: item.thumbnail
                                                if (displayThumb != null && !displayThumb.isRecycled) {
                                                    Image(
                                                        bitmap = displayThumb.asImageBitmap(),
                                                        contentDescription = "Image ${item.index + 1}",
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier.fillMaxSize()
                                                    )
                                                } else {
                                                    Text(
                                                        "#${item.index + 1}",
                                                        style = MaterialTheme.typography.labelMedium,
                                                        modifier = Modifier.align(Alignment.Center)
                                                    )
                                                }

                                                if (isReplaced) {
                                                    Surface(
                                                        shape = CircleShape,
                                                        color = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier
                                                            .align(Alignment.TopStart)
                                                            .padding(6.dp)
                                                    ) {
                                                        Row(
                                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                                                        ) {
                                                            Icon(
                                                                imageVector = Icons.Outlined.Check,
                                                                contentDescription = null,
                                                                tint = MaterialTheme.colorScheme.onPrimary,
                                                                modifier = Modifier.size(10.dp)
                                                            )
                                                            Text(
                                                                text = "Diganti",
                                                                style = MaterialTheme.typography.labelSmall,
                                                                color = MaterialTheme.colorScheme.onPrimary
                                                            )
                                                        }
                                                    }
                                                    Box(
                                                        modifier = Modifier
                                                            .align(Alignment.TopEnd)
                                                            .padding(6.dp)
                                                            .size(22.dp)
                                                            .clip(CircleShape)
                                                            .background(MaterialTheme.colorScheme.errorContainer)
                                                            .clickable {
                                                                onUpdateOptions { opt ->
                                                                    opt.copy(imageReplacements = opt.imageReplacements - key)
                                                                }
                                                            },
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Outlined.Close,
                                                            contentDescription = "Batal ganti",
                                                            tint = MaterialTheme.colorScheme.error,
                                                            modifier = Modifier.size(13.dp)
                                                        )
                                                    }
                                                }
                                            }
                                            Text(
                                                text = "#${item.index + 1} • ${item.width}×${item.height}",
                                                style = MaterialTheme.typography.labelSmall,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                                if (rowItems.size == 1) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }

                    if (showCompareSheet) {
                        val activeItem = embeddedImages.firstOrNull { it.index == selectedIdx }
                        if (activeItem != null) {
                            val activeKey = ImageReplacementKey(pageIdx, activeItem.index)
                            val activeReplPath = options.imageReplacements[activeKey]
                            val afterBitmap by produceState<Bitmap?>(
                                initialValue = null,
                                key1 = activeReplPath
                            ) {
                                value = activeReplPath?.let { path ->
                                    decodeSampledFileBitmap(path, maxDim = 720)
                                }
                            }
                            ModalBottomSheet(
                                onDismissRequest = { showCompareSheet = false },
                                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 20.dp)
                                        .padding(bottom = 24.dp),
                                    verticalArrangement = Arrangement.spacedBy(14.dp)
                                ) {
                                    Text(
                                        text = "Gambar #${activeItem.index + 1} (Hal. ${pageIdx + 1}) • ${activeItem.width}×${activeItem.height}",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = "Sebelum",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            Surface(
                                                shape = RoundedCornerShape(12.dp),
                                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(160.dp)
                                            ) {
                                                val orig = activeItem.thumbnail
                                                if (orig != null && !orig.isRecycled) {
                                                    Image(
                                                        bitmap = orig.asImageBitmap(),
                                                        contentDescription = "Sebelum",
                                                        contentScale = ContentScale.Fit,
                                                        modifier = Modifier
                                                            .fillMaxSize()
                                                            .padding(6.dp)
                                                    )
                                                }
                                            }
                                        }

                                        Column(
                                            modifier = Modifier.weight(1f),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = "Sesudah",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = if (afterBitmap != null) MaterialTheme.colorScheme.primary
                                                else MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            Surface(
                                                shape = RoundedCornerShape(12.dp),
                                                color = if (afterBitmap != null) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
                                                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                                border = BorderStroke(
                                                    width = if (afterBitmap != null) 1.5.dp else 1.dp,
                                                    color = if (afterBitmap != null) MaterialTheme.colorScheme.primary
                                                    else MaterialTheme.colorScheme.outlineVariant
                                                ),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(160.dp)
                                            ) {
                                                val afterBmp = afterBitmap
                                                if (afterBmp != null && !afterBmp.isRecycled) {
                                                    Image(
                                                        bitmap = afterBmp.asImageBitmap(),
                                                        contentDescription = "Sesudah",
                                                        contentScale = ContentScale.Fit,
                                                        modifier = Modifier
                                                            .fillMaxSize()
                                                            .padding(6.dp)
                                                    )
                                                } else {
                                                    Box(contentAlignment = Alignment.Center) {
                                                        Text(
                                                            text = "Belum diganti",
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        if (activeReplPath != null) {
                                            OutlinedButton(
                                                onClick = {
                                                    onUpdateOptions { opt ->
                                                        opt.copy(imageReplacements = opt.imageReplacements - activeKey)
                                                    }
                                                },
                                                modifier = Modifier.weight(1f),
                                                shape = RoundedCornerShape(14.dp)
                                            ) {
                                                Text("Batal Ganti")
                                            }
                                        }
                                        Button(
                                            onClick = { perImagePicker.launch(arrayOf("image/*")) },
                                            modifier = Modifier.weight(1f),
                                            shape = RoundedCornerShape(14.dp)
                                        ) {
                                            Icon(Icons.Outlined.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(if (activeReplPath != null) "Ganti Ulang" else "Pilih Pengganti")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                files.forEachIndexed { idx, file ->
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${idx + 1}. ${file.name}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = FileRepository.formatFileSize(file.sizeBytes),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { onRemoveFileAt(idx) }) {
                                Icon(
                                    imageVector = Icons.Outlined.Close,
                                    contentDescription = "Remove"
                                )
                            }
                        }
                    }
                }

                if (toolId == ToolId.IMAGES_TO_PDF) {
                    OutlinedButton(onClick = onAddMoreFiles, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.ws_add_more_files))
                    }
                }
            }
        }
    }
}

private suspend fun decodeSampledFileBitmap(path: String, maxDim: Int): Bitmap? =
    withContext(Dispatchers.IO) {
        runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
            var sample = 1
            while (bounds.outWidth / sample > maxDim || bounds.outHeight / sample > maxDim) {
                sample *= 2
            }
            val decode = BitmapFactory.Options().apply { inSampleSize = sample }
            BitmapFactory.decodeFile(path, decode)
        }.getOrNull()
    }
