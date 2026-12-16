package id.madko.madtools.ui.screens.workspace.templates

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.madko.madtools.R
import id.madko.madtools.data.FileRepository
import id.madko.madtools.data.PdfPreviewRepository
import id.madko.madtools.engine.ToolOptions
import id.madko.madtools.model.PickedDocument
import id.madko.madtools.model.ToolId
import id.madko.madtools.ui.components.PdfPageThumbnail
import kotlin.math.max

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

            if (maxPages > 1) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        enabled = options.targetPageIndex > 0,
                        onClick = { onUpdateOptions { it.copy(targetPageIndex = it.targetPageIndex - 1) } }
                    ) { Text("<") }
                    Text(
                        text = "Halaman ${options.targetPageIndex + 1} / $maxPages",
                        style = MaterialTheme.typography.labelMedium
                    )
                    OutlinedButton(
                        enabled = options.targetPageIndex < maxPages - 1,
                        onClick = { onUpdateOptions { it.copy(targetPageIndex = it.targetPageIndex + 1) } }
                    ) { Text(">") }
                }
            }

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
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            PdfPageThumbnail(
                                pdfFile = pdfDoc.cachedFile,
                                pageIndex = 0,
                                previewRepository = previewRepository,
                                modifier = Modifier.width(104.dp)
                            )
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text(
                                    text = pdfDoc.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${FileRepository.formatFileSize(pdfDoc.sizeBytes)} • ${pdfDoc.pageCount} halaman",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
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

                if (toolId in listOf(ToolId.IMAGES_TO_PDF, ToolId.REPLACE_IMAGE)) {
                    OutlinedButton(onClick = onAddMoreFiles, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.ws_add_more_files))
                    }
                }
            }
        }
    }
}
