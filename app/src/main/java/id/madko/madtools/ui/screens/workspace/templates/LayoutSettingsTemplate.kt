package id.madko.madtools.ui.screens.workspace.templates

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import id.madko.madtools.data.PdfPreviewRepository
import id.madko.madtools.engine.LayoutMode
import id.madko.madtools.engine.PageNumberAlignment
import id.madko.madtools.engine.ToolOptions
import id.madko.madtools.model.PickedDocument
import id.madko.madtools.model.ToolId
import id.madko.madtools.ui.components.PdfPageBar
import id.madko.madtools.ui.components.PdfPageThumbnail

@Composable
fun LayoutSettingsTemplate(
    toolId: ToolId,
    files: List<PickedDocument>,
    options: ToolOptions,
    previewRepository: PdfPreviewRepository,
    onUpdateOptions: ((ToolOptions) -> ToolOptions) -> Unit,
    modifier: Modifier = Modifier
) {
    val doc = files.firstOrNull() ?: return
    val maxPages = doc.pageCount.coerceAtLeast(1)
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    var zoomScale by remember { mutableFloatStateOf(1f) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }
    val isNup = toolId == ToolId.PAGE_LAYOUT && options.layoutMode == LayoutMode.NUP_2X1
    var pageAspect by remember(doc.cachedFile.absolutePath, options.targetPageIndex, isNup) {
        mutableFloatStateOf(if (isNup) 1.414f else 0.72f)
    }
    val bottomClearance = navBottom + if (maxPages > 1) 132.dp else 84.dp

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .padding(
                start = 16.dp,
                top = 8.dp,
                end = 16.dp,
                bottom = bottomClearance
            ),
        contentAlignment = Alignment.Center
    ) {
        val targetRatio = if (isNup) 1.414f else pageAspect
        val availRatio = if (maxHeight > 0.dp) maxWidth / maxHeight else 1f
        val cardModifier = if (availRatio > targetRatio) {
            Modifier
                .fillMaxHeight()
                .aspectRatio(targetRatio, matchHeightConstraintsFirst = true)
        } else {
            Modifier
                .fillMaxWidth()
                .aspectRatio(targetRatio)
        }

        Card(
            modifier = cardModifier,
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(18.dp))
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            zoomScale = (zoomScale * zoom).coerceIn(1f, 3f)
                            panOffset = if (zoomScale > 1f) panOffset + pan else Offset.Zero
                        }
                    }
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            scaleX = zoomScale
                            scaleY = zoomScale
                            translationX = panOffset.x
                            translationY = panOffset.y
                        }
                ) {
                    if (toolId == ToolId.PAGE_LAYOUT && options.layoutMode == LayoutMode.NUP_2X1) {
                        // Landscape 2-up preview showing current + next page side by side
                        val firstPageIdx = options.targetPageIndex.coerceIn(0, maxPages - 1)
                        val secondPageIdx = (firstPageIdx + 1).takeIf { it < maxPages }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(1.414f)
                                .background(Color.White)
                                .padding(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                contentAlignment = Alignment.Center
                            ) {
                                PdfPageThumbnail(
                                    pdfFile = doc.cachedFile,
                                    pageIndex = firstPageIdx,
                                    previewRepository = previewRepository,
                                    targetWidthPx = 420,
                                    cropWhitespace = false,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                contentAlignment = Alignment.Center
                            ) {
                                if (secondPageIdx != null) {
                                    PdfPageThumbnail(
                                        pdfFile = doc.cachedFile,
                                        pageIndex = secondPageIdx,
                                        previewRepository = previewRepository,
                                        targetWidthPx = 420,
                                        cropWhitespace = false,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Text(
                                        text = "Kosong",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    } else {
                        PdfPageThumbnail(
                            pdfFile = doc.cachedFile,
                            pageIndex = options.targetPageIndex,
                            previewRepository = previewRepository,
                            targetWidthPx = 720,
                            cropWhitespace = false,
                            onAspectRatio = { pageAspect = it },
                            modifier = Modifier.fillMaxSize()
                        )

                        if (toolId == ToolId.PAGE_NUMBERS) {
                            val align = when (options.pageNumberAlignment) {
                                PageNumberAlignment.LEFT -> Alignment.BottomStart
                                PageNumberAlignment.CENTER -> Alignment.BottomCenter
                                PageNumberAlignment.RIGHT -> Alignment.BottomEnd
                            }
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.9f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                                modifier = Modifier
                                    .align(align)
                                    .padding(horizontal = 16.dp, vertical = 14.dp)
                            ) {
                                Text(
                                    text = "${options.pageNumberStart + options.targetPageIndex}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        } else {
                            val primaryColor = MaterialTheme.colorScheme.primary
                            val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(14f, 10f), 0f) }

                            when (options.layoutMode) {
                                LayoutMode.CROP_MARGINS -> {
                                    Canvas(modifier = Modifier.matchParentSize()) {
                                        val padX = size.width * 0.06f
                                        val padY = size.height * 0.06f
                                        drawRect(
                                            color = primaryColor,
                                            topLeft = Offset(padX, padY),
                                            size = Size(size.width - padX * 2f, size.height - padY * 2f),
                                            style = Stroke(width = 4f, pathEffect = dashEffect)
                                        )
                                    }
                                    LayoutBadge(
                                        text = "Crop 6%",
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(10.dp)
                                    )
                                }

                                LayoutMode.SPLIT_HALF -> {
                                    Canvas(modifier = Modifier.matchParentSize()) {
                                        drawLine(
                                            color = primaryColor,
                                            start = Offset(size.width / 2f, 0f),
                                            end = Offset(size.width / 2f, size.height),
                                            strokeWidth = 4f,
                                            pathEffect = dashEffect
                                        )
                                    }
                                    LayoutBadge(
                                        text = "1",
                                        modifier = Modifier
                                            .align(Alignment.TopStart)
                                            .padding(10.dp)
                                    )
                                    LayoutBadge(
                                        text = "2",
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(10.dp)
                                    )
                                }

                                LayoutMode.NORMALIZE_A4 -> {
                                    Canvas(modifier = Modifier.matchParentSize()) {
                                        drawRect(
                                            color = primaryColor,
                                            topLeft = Offset(4f, 4f),
                                            size = Size(size.width - 8f, size.height - 8f),
                                            style = Stroke(width = 4f, pathEffect = dashEffect)
                                        )
                                    }
                                    LayoutBadge(
                                        text = "A4",
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(10.dp)
                                    )
                                }

                                LayoutMode.NUP_2X1 -> Unit
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LayoutBadge(
    text: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.92f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
        modifier = modifier
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}
