package id.madko.madtools.ui.screens.workspace.templates

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.RotateLeft
import androidx.compose.material.icons.automirrored.outlined.RotateRight
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DragIndicator
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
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
    onReorderFiles: (List<PickedDocument>) -> Unit = {},
    onRemoveFileAt: (Int) -> Unit = {},
    modifier: Modifier = Modifier
) {
    if (toolId == ToolId.MERGE_PDF) {
        MergeFilesGrid(
            files = files,
            previewRepository = previewRepository,
            onAddMoreFiles = onAddMoreFiles,
            onReorderFiles = onReorderFiles,
            onRemoveFileAt = onRemoveFileAt,
            modifier = modifier
        )
        return
    }

    val primaryDoc = files.firstOrNull() ?: return
    val totalPages = primaryDoc.pageCount.coerceAtLeast(1)
    val pageOrder = if (options.pageOrder.isNotEmpty()) options.pageOrder else (0 until totalPages).toList()

    val isReorderMode = toolId == ToolId.REORDER_PAGES
    val isRotateMode = toolId == ToolId.ROTATE_PDF
    val gridState = rememberLazyGridState()
    val haptic = LocalHapticFeedback.current

    var localOrder by remember(pageOrder) { mutableStateOf(pageOrder) }
    var draggingIndex by remember { mutableStateOf<Int?>(null) }
    var dragOffset by remember { mutableStateOf(Offset.Zero) }

    Column(modifier = modifier.fillMaxSize()) {
        if (toolId == ToolId.SPLIT_PDF) {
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
        } else if (isReorderMode) {
            Text(
                text = "Tahan & seret halaman untuk mengatur urutan",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
            )
        }

        val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        LazyVerticalGrid(
            state = gridState,
            columns = GridCells.Fixed(2),
            contentPadding = PaddingValues(
                start = 16.dp,
                top = 16.dp,
                end = 16.dp,
                bottom = navBottom + 88.dp
            ),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .weight(1f)
                .then(
                    if (isReorderMode) {
                        Modifier.gridDragReorder(
                            key = pageOrder,
                            gridState = gridState,
                            getItems = { localOrder },
                            setItems = { localOrder = it },
                            getDraggingIndex = { draggingIndex },
                            setDraggingIndex = { draggingIndex = it },
                            getDragOffset = { dragOffset },
                            setDragOffset = { dragOffset = it },
                            onLongPress = { haptic.performHapticFeedback(HapticFeedbackType.LongPress) },
                            onCommit = { committed ->
                                if (committed != pageOrder) {
                                    onUpdateOptions { it.copy(pageOrder = committed) }
                                }
                            },
                            onCancel = { localOrder = pageOrder }
                        )
                    } else {
                        Modifier
                    }
                )
        ) {
            itemsIndexed(localOrder, key = { _, pageIdx -> pageIdx }) { pos, pageIdx ->
                val isDragging = draggingIndex == pos
                val isSelected = pageIdx in options.selectedPageIndices
                val rotationInt = options.pageRotations[pageIdx] ?: 0
                val rotation = rotationInt.toFloat()
                val isRotated = isRotateMode && rotationInt != 0
                val isDeleteMode = toolId == ToolId.DELETE_PAGES

                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = when {
                        isDragging -> BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
                        isRotated -> BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
                        isSelected -> BorderStroke(
                            2.dp,
                            if (isDeleteMode) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                        )
                        else -> BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    },
                    modifier = Modifier
                        .zIndex(if (isDragging) 1f else 0f)
                        .then(if (!isDragging) Modifier.animateItem() else Modifier)
                        .graphicsLayer {
                            if (isDragging) {
                                translationX = dragOffset.x
                                translationY = dragOffset.y
                                scaleX = 1.04f
                                scaleY = 1.04f
                            }
                        }
                        .then(
                            when {
                                isRotateMode -> Modifier.clickable {
                                    onUpdateOptions { opt ->
                                        val cur = opt.pageRotations[pageIdx] ?: 0
                                        opt.copy(pageRotations = opt.pageRotations + (pageIdx to (cur + 90) % 360))
                                    }
                                }
                                !isReorderMode -> Modifier.clickable {
                                    onUpdateOptions { opt ->
                                        val next = if (pageIdx in opt.selectedPageIndices) {
                                            opt.selectedPageIndices - pageIdx
                                        } else {
                                            opt.selectedPageIndices + pageIdx
                                        }
                                        opt.copy(selectedPageIndices = next)
                                    }
                                }
                                else -> Modifier
                            }
                        )
                ) {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        PdfPageThumbnail(
                            pdfFile = primaryDoc.cachedFile,
                            pageIndex = pageIdx,
                            previewRepository = previewRepository,
                            rotationDegrees = rotation,
                            modifier = Modifier.fillMaxWidth()
                        )

                        if (isRotated) {
                            Text(
                                text = "${rotationInt}°",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(8.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary)
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        } else if (isSelected) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(6.dp)
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isDeleteMode) MaterialTheme.colorScheme.errorContainer
                                    else MaterialTheme.colorScheme.primary
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isDeleteMode) Icons.Outlined.Delete else Icons.Outlined.CheckCircle,
                                contentDescription = null,
                                tint = if (isDeleteMode) MaterialTheme.colorScheme.error else Color.White,
                                modifier = Modifier.size(14.dp)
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
                            if (isRotateMode) {
                                Row(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(Color.Black.copy(alpha = 0.65f))
                                        .padding(horizontal = 4.dp, vertical = 2.dp),
                                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    IconButton(
                                        onClick = {
                                            onUpdateOptions { opt ->
                                                val cur = opt.pageRotations[pageIdx] ?: 0
                                                opt.copy(pageRotations = opt.pageRotations + (pageIdx to (cur + 270) % 360))
                                            }
                                        },
                                        modifier = Modifier.size(26.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Outlined.RotateLeft,
                                            contentDescription = "Rotate -90",
                                            tint = Color.White,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            onUpdateOptions { opt ->
                                                val cur = opt.pageRotations[pageIdx] ?: 0
                                                opt.copy(pageRotations = opt.pageRotations + (pageIdx to (cur + 90) % 360))
                                            }
                                        },
                                        modifier = Modifier.size(26.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Outlined.RotateRight,
                                            contentDescription = "Rotate +90",
                                            tint = Color.White,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            } else if (isReorderMode) {
                                Box(
                                    modifier = Modifier
                                        .size(26.dp)
                                        .clip(CircleShape)
                                        .background(Color.Black.copy(alpha = 0.6f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.DragIndicator,
                                        contentDescription = "Drag to reorder",
                                        tint = Color.White,
                                        modifier = Modifier.size(16.dp)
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

@Composable
private fun MergeFilesGrid(
    files: List<PickedDocument>,
    previewRepository: PdfPreviewRepository,
    onAddMoreFiles: () -> Unit,
    onReorderFiles: (List<PickedDocument>) -> Unit,
    onRemoveFileAt: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val gridState = rememberLazyGridState()
    val haptic = LocalHapticFeedback.current
    var localFiles by remember(files) { mutableStateOf(files) }
    var draggingIndex by remember { mutableStateOf<Int?>(null) }
    var dragOffset by remember { mutableStateOf(Offset.Zero) }

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "${files.size} PDF",
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = "Tahan & seret kartu untuk mengatur urutan gabung",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            OutlinedButton(onClick = onAddMoreFiles) {
                Text(stringResource(R.string.ws_add_more_files))
            }
        }

        val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        LazyVerticalGrid(
            state = gridState,
            columns = GridCells.Fixed(2),
            contentPadding = PaddingValues(
                start = 16.dp,
                top = 16.dp,
                end = 16.dp,
                bottom = navBottom + 88.dp
            ),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .weight(1f)
                .gridDragReorder(
                    key = files,
                    gridState = gridState,
                    getItems = { localFiles },
                    setItems = { localFiles = it },
                    getDraggingIndex = { draggingIndex },
                    setDraggingIndex = { draggingIndex = it },
                    getDragOffset = { dragOffset },
                    setDragOffset = { dragOffset = it },
                    onLongPress = { haptic.performHapticFeedback(HapticFeedbackType.LongPress) },
                    onCommit = { committed ->
                        if (committed != files) onReorderFiles(committed)
                    },
                    onCancel = { localFiles = files }
                )
        ) {
            itemsIndexed(localFiles, key = { _, doc -> doc.cachedFile.absolutePath }) { pos, doc ->
                val isDragging = draggingIndex == pos
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = if (isDragging) {
                        BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
                    } else {
                        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    },
                    modifier = Modifier
                        .zIndex(if (isDragging) 1f else 0f)
                        .then(if (!isDragging) Modifier.animateItem() else Modifier)
                        .graphicsLayer {
                            if (isDragging) {
                                translationX = dragOffset.x
                                translationY = dragOffset.y
                                scaleX = 1.04f
                                scaleY = 1.04f
                            }
                        }
                ) {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        PdfPageThumbnail(
                            pdfFile = doc.cachedFile,
                            pageIndex = 0,
                            previewRepository = previewRepository,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(6.dp)
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.errorContainer)
                                .clickable { onRemoveFileAt(pos) },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Delete,
                                contentDescription = "Remove",
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(14.dp)
                            )
                        }

                        Row(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .padding(8.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${pos + 1}. ${doc.name}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.65f))
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.65f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.DragIndicator,
                                    contentDescription = "Drag to reorder",
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun <T> Modifier.gridDragReorder(
    key: Any,
    gridState: LazyGridState,
    getItems: () -> List<T>,
    setItems: (List<T>) -> Unit,
    getDraggingIndex: () -> Int?,
    setDraggingIndex: (Int?) -> Unit,
    getDragOffset: () -> Offset,
    setDragOffset: (Offset) -> Unit,
    onLongPress: () -> Unit,
    onCommit: (List<T>) -> Unit,
    onCancel: () -> Unit
): Modifier = pointerInput(key) {
    detectDragGesturesAfterLongPress(
        onDragStart = { offset ->
            val hit = gridState.layoutInfo.visibleItemsInfo.firstOrNull { item ->
                offset.x >= item.offset.x &&
                    offset.x <= item.offset.x + item.size.width &&
                    offset.y >= item.offset.y &&
                    offset.y <= item.offset.y + item.size.height
            }
            if (hit != null) {
                setDraggingIndex(hit.index)
                setDragOffset(Offset.Zero)
                onLongPress()
            }
        },
        onDrag = { change, dragAmount ->
            change.consume()
            val currentIdx = getDraggingIndex() ?: return@detectDragGesturesAfterLongPress
            val nextOffset = getDragOffset() + dragAmount
            setDragOffset(nextOffset)

            val currentItem = gridState.layoutInfo.visibleItemsInfo
                .firstOrNull { it.index == currentIdx }
                ?: return@detectDragGesturesAfterLongPress

            val centerX = currentItem.offset.x + currentItem.size.width / 2f + nextOffset.x
            val centerY = currentItem.offset.y + currentItem.size.height / 2f + nextOffset.y

            val targetItem = gridState.layoutInfo.visibleItemsInfo.firstOrNull { item ->
                item.index != currentIdx &&
                    centerX >= item.offset.x &&
                    centerX <= item.offset.x + item.size.width &&
                    centerY >= item.offset.y &&
                    centerY <= item.offset.y + item.size.height
            }

            val items = getItems()
            if (targetItem != null &&
                currentIdx in items.indices &&
                targetItem.index in items.indices
            ) {
                val mutable = items.toMutableList()
                val moved = mutable.removeAt(currentIdx)
                mutable.add(targetItem.index, moved)
                setItems(mutable)
                setDragOffset(
                    nextOffset + Offset(
                        (currentItem.offset.x - targetItem.offset.x).toFloat(),
                        (currentItem.offset.y - targetItem.offset.y).toFloat()
                    )
                )
                setDraggingIndex(targetItem.index)
            }
        },
        onDragEnd = {
            onCommit(getItems())
            setDraggingIndex(null)
            setDragOffset(Offset.Zero)
        },
        onDragCancel = {
            onCancel()
            setDraggingIndex(null)
            setDragOffset(Offset.Zero)
        }
    )
}
