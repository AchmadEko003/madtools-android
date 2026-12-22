package id.madko.madtools.ui.screens.workspace.templates

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.madko.madtools.data.FileRepository
import id.madko.madtools.data.PdfPreviewRepository
import id.madko.madtools.engine.OcrTextLineScanner
import id.madko.madtools.engine.PdfEditFormEngine
import id.madko.madtools.engine.ToolOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import id.madko.madtools.model.PickedDocument
import id.madko.madtools.model.ToolId
import id.madko.madtools.ui.components.PdfPageThumbnail

private val EditedAmberFill = Color(0xFFF59E0B)
private val EditedAmberBorder = Color(0xFFD97706)

@Composable
fun FormTextTemplate(
    toolId: ToolId,
    files: List<PickedDocument>,
    options: ToolOptions,
    previewRepository: PdfPreviewRepository,
    onUpdateOptions: ((ToolOptions) -> ToolOptions) -> Unit,
    onOpenFormSheet: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val doc = files.firstOrNull() ?: return
    val maxPages = doc.pageCount.coerceAtLeast(1)
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val currentPage = if (toolId == ToolId.EDIT_TEXT) options.targetPageIndex.coerceIn(0, maxPages - 1) else 0

    // Auto-scan the active PDF page with on-device ML Kit OCR for Edit Text
    LaunchedEffect(toolId, doc.cachedFile.absolutePath, currentPage, options.ocrLinesByPage.containsKey(currentPage)) {
        if (toolId != ToolId.EDIT_TEXT) return@LaunchedEffect
        if (options.ocrLinesByPage.containsKey(currentPage)) return@LaunchedEffect
        onUpdateOptions { it.copy(ocrScanningPage = currentPage) }
        val lines = runCatching {
            val bmp = previewRepository.renderPage(
                pdfFile = doc.cachedFile,
                pageIndex = currentPage,
                targetWidthPx = 1080,
                cropWhitespace = false
            )
            val scanned = if (bmp != null) OcrTextLineScanner.scanBitmap(bmp, currentPage) else emptyList()
            if (scanned.isNotEmpty()) {
                withContext(Dispatchers.IO) {
                    PdfEditFormEngine().detectFontsForLines(doc.cachedFile, currentPage, scanned)
                }
            } else {
                emptyList()
            }
        }.getOrDefault(emptyList())
        onUpdateOptions { opt ->
            opt.copy(
                ocrLinesByPage = opt.ocrLinesByPage + (currentPage to lines),
                ocrScanningPage = if (opt.ocrScanningPage == currentPage) null else opt.ocrScanningPage
            )
        }
    }

    val bottomClearance = navBottom + if (toolId == ToolId.EDIT_TEXT && maxPages > 1) 132.dp else 84.dp

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(
                start = 16.dp,
                top = 8.dp,
                end = 16.dp,
                bottom = bottomClearance
            ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (toolId == ToolId.UNLOCK_PDF) {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(32.dp)
                    )
                    Spacer(modifier = Modifier.width(14.dp))
                    Column {
                        Text(
                            text = doc.name,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${FileRepository.formatFileSize(doc.sizeBytes)} • PDF Terenkripsi",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            val pageLines = if (toolId == ToolId.EDIT_TEXT) {
                options.ocrLinesByPage[currentPage].orEmpty()
            } else {
                emptyList()
            }
            val isScanning = toolId == ToolId.EDIT_TEXT && options.ocrScanningPage == currentPage

            var pageAspect by remember(doc.cachedFile.absolutePath, currentPage) {
                mutableFloatStateOf(0.72f)
            }
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                val availRatio = if (maxHeight > 0.dp) maxWidth / maxHeight else 1f
                val cardModifier = if (availRatio > pageAspect) {
                    Modifier
                        .fillMaxHeight()
                        .aspectRatio(pageAspect, matchHeightConstraintsFirst = true)
                } else {
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(pageAspect)
                }
                Card(
                    modifier = cardModifier,
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                        val pageW = maxWidth
                        val pageH = maxHeight

                        PdfPageThumbnail(
                            pdfFile = doc.cachedFile,
                            pageIndex = currentPage,
                            previewRepository = previewRepository,
                            targetWidthPx = if (toolId == ToolId.EDIT_TEXT) 1080 else 640,
                            cropWhitespace = toolId != ToolId.EDIT_TEXT,
                            onAspectRatio = { pageAspect = it },
                            modifier = Modifier.fillMaxSize()
                        )

                        if (toolId == ToolId.EDIT_TEXT) {
                            pageLines.forEach { line ->
                                val edit = options.textEdits[line.id]
                                val isSelected = options.selectedTextLineId == line.id
                                val isEdited = edit != null
                                val b = line.box
                                val fillColor = when {
                                    isSelected -> MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
                                    isEdited -> EditedAmberFill.copy(alpha = 0.42f)
                                    else -> MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)
                                }
                                val borderColor = when {
                                    isSelected -> MaterialTheme.colorScheme.primary
                                    isEdited -> EditedAmberBorder
                                    else -> MaterialTheme.colorScheme.primary.copy(alpha = 0.40f)
                                }
                                Box(
                                    modifier = Modifier
                                        .offset(x = pageW * b.left, y = pageH * b.top)
                                        .size(width = pageW * b.width, height = pageH * b.height)
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(fillColor)
                                        .border(
                                            width = if (isSelected) 1.5.dp else 0.75.dp,
                                            color = borderColor,
                                            shape = RoundedCornerShape(3.dp)
                                        )
                                        .clickable {
                                            onUpdateOptions { it.copy(selectedTextLineId = line.id) }
                                            onOpenFormSheet()
                                        }
                                )
                            }

                            if (isScanning) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier
                                        .align(Alignment.TopCenter)
                                        .padding(top = 10.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(14.dp),
                                            strokeWidth = 2.dp
                                        )
                                        Text(
                                            text = "Memindai teks...",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                }
                            } else if (options.ocrLinesByPage.containsKey(currentPage)) {
                                val editedCount = options.textEdits.values.count { it.pageIndex == currentPage }
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier
                                        .align(Alignment.TopCenter)
                                        .padding(top = 10.dp)
                                ) {
                                    Text(
                                        text = if (pageLines.isEmpty()) {
                                            "Tidak ada teks terdeteksi"
                                        } else if (editedCount > 0) {
                                            "${pageLines.size} teks • $editedCount diedit"
                                        } else {
                                            "Ketuk teks untuk edit (${pageLines.size})"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (toolId == ToolId.REPAIR_PDF) {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
            ) {
                Text(
                    text = "Siap memulihkan struktur dokumen dan membangun ulang tabel xref secara lokal (${doc.pageCount} halaman).",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(16.dp)
                )
            }
        }
    }
}
