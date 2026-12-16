package id.madko.madtools.ui.screens.workspace.templates

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.RotateRight
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import id.madko.madtools.R
import id.madko.madtools.data.PdfPreviewRepository
import id.madko.madtools.engine.ToolOptions
import id.madko.madtools.model.PickedDocument
import id.madko.madtools.model.ToolId
import id.madko.madtools.ui.components.PdfPageThumbnail

@Composable
fun PageGridTemplate(
    toolId: ToolId,
    files: List<PickedDocument>,
    options: ToolOptions,
    previewRepository: PdfPreviewRepository,
    onUpdateOptions: ((ToolOptions) -> ToolOptions) -> Unit,
    onAddMoreFiles: () -> Unit,
    modifier: Modifier = Modifier
) {
    val primaryDoc = files.firstOrNull() ?: return
    val totalPages = primaryDoc.pageCount.coerceAtLeast(1)
    val pageOrder = if (options.pageOrder.isNotEmpty()) options.pageOrder else (0 until totalPages).toList()

    Column(modifier = modifier.fillMaxSize()) {
        // Tool-specific top controls
        if (toolId == ToolId.MERGE_PDF) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${files.size} PDF",
                    style = MaterialTheme.typography.titleMedium
                )
                OutlinedButton(onClick = onAddMoreFiles) {
                    Text(stringResource(R.string.ws_add_more_files))
                }
            }
        } else if (toolId == ToolId.SPLIT_PDF) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = !options.splitAsZip,
                    onClick = { onUpdateOptions { it.copy(splitAsZip = false) } },
                    label = { Text("1 PDF") }
                )
                FilterChip(
                    selected = options.splitAsZip,
                    onClick = { onUpdateOptions { it.copy(splitAsZip = true) } },
                    label = { Text("ZIP") }
                )
            }
        }

        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.weight(1f)
        ) {
            itemsIndexed(pageOrder, key = { pos, pageIdx -> "${pos}_$pageIdx" }) { pos, pageIdx ->
                val isSelected = pageIdx in options.selectedPageIndices
                val rotation = (options.pageRotations[pageIdx] ?: 0).toFloat()
                val isDeleteMode = toolId == ToolId.DELETE_PAGES

                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = if (isSelected) {
                        BorderStroke(
                            2.dp,
                            if (isDeleteMode) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                        )
                    } else {
                        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    },
                    modifier = Modifier.clickable {
                        onUpdateOptions { opt ->
                            val next = if (pageIdx in opt.selectedPageIndices) {
                                opt.selectedPageIndices - pageIdx
                            } else {
                                opt.selectedPageIndices + pageIdx
                            }
                            opt.copy(selectedPageIndices = next)
                        }
                    }
                ) {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        PdfPageThumbnail(
                            pdfFile = primaryDoc.cachedFile,
                            pageIndex = pageIdx,
                            previewRepository = previewRepository,
                            rotationDegrees = rotation,
                            modifier = Modifier.fillMaxWidth()
                        )

                        if (isSelected) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(8.dp)
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isDeleteMode) MaterialTheme.colorScheme.error
                                        else MaterialTheme.colorScheme.primary
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (isDeleteMode) Icons.Outlined.Delete else Icons.Outlined.CheckCircle,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }

                        Row(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .padding(8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Hal. ${pageIdx + 1}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.6f))
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                            if (toolId == ToolId.ROTATE_PDF) {
                                IconButton(
                                    onClick = {
                                        onUpdateOptions { opt ->
                                            val cur = opt.pageRotations[pageIdx] ?: 0
                                            opt.copy(pageRotations = opt.pageRotations + (pageIdx to (cur + 90) % 360))
                                        }
                                    },
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .background(Color.Black.copy(alpha = 0.6f))
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.RotateRight,
                                        contentDescription = "Rotate 90",
                                        tint = Color.White,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            } else if (toolId == ToolId.REORDER_PAGES) {
                                Row(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(Color.Black.copy(alpha = 0.6f))
                                        .padding(horizontal = 4.dp, vertical = 2.dp)
                                ) {
                                    IconButton(
                                        enabled = pos > 0,
                                        onClick = {
                                            onUpdateOptions { opt ->
                                                val list = pageOrder.toMutableList()
                                                val item = list.removeAt(pos)
                                                list.add(pos - 1, item)
                                                opt.copy(pageOrder = list)
                                            }
                                        },
                                        modifier = Modifier.size(24.dp)
                                    ) {
                                        Icon(
                                            Icons.Outlined.ArrowUpward,
                                            null,
                                            tint = Color.White,
                                            modifier = Modifier.size(15.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(2.dp))
                                    IconButton(
                                        enabled = pos < pageOrder.lastIndex,
                                        onClick = {
                                            onUpdateOptions { opt ->
                                                val list = pageOrder.toMutableList()
                                                val item = list.removeAt(pos)
                                                list.add(pos + 1, item)
                                                opt.copy(pageOrder = list)
                                            }
                                        },
                                        modifier = Modifier.size(24.dp)
                                    ) {
                                        Icon(
                                            Icons.Outlined.ArrowDownward,
                                            null,
                                            tint = Color.White,
                                            modifier = Modifier.size(15.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
