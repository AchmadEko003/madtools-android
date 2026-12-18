package id.madko.madtools.ui.screens.workspace.templates

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.madko.madtools.data.FileRepository
import id.madko.madtools.data.PdfPreviewRepository
import id.madko.madtools.engine.ToolOptions
import id.madko.madtools.model.PickedDocument
import id.madko.madtools.model.ToolId
import id.madko.madtools.ui.components.PdfPageBar
import id.madko.madtools.ui.components.PdfPageThumbnail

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
        verticalArrangement = Arrangement.spacedBy(12.dp),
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
            var pageAspect by remember(doc.cachedFile.absolutePath, options.targetPageIndex) {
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
                    PdfPageThumbnail(
                        pdfFile = doc.cachedFile,
                        pageIndex = if (toolId == ToolId.EDIT_TEXT) options.targetPageIndex else 0,
                        previewRepository = previewRepository,
                        targetWidthPx = 640,
                        onAspectRatio = { pageAspect = it },
                        modifier = Modifier.fillMaxSize()
                    )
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
