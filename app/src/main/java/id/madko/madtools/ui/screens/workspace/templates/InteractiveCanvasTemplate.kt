package id.madko.madtools.ui.screens.workspace.templates

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.graphics.Path as AndroidPath
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTransformGestures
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import id.madko.madtools.data.PdfPreviewRepository
import id.madko.madtools.engine.NormalizedBox
import id.madko.madtools.engine.SignPageScope
import id.madko.madtools.engine.ToolOptions
import id.madko.madtools.engine.WatermarkMode
import id.madko.madtools.model.PickedDocument
import id.madko.madtools.model.ToolId
import id.madko.madtools.ui.components.PdfPageBar
import id.madko.madtools.ui.components.PdfPageThumbnail
import kotlin.math.roundToInt

@Composable
fun InteractiveCanvasTemplate(
    toolId: ToolId,
    files: List<PickedDocument>,
    options: ToolOptions,
    previewRepository: PdfPreviewRepository,
    onUpdateOptions: ((ToolOptions) -> ToolOptions) -> Unit,
    onUpdateOptionsTransient: ((ToolOptions) -> ToolOptions) -> Unit = onUpdateOptions,
    onCommitOptionsHistory: (ToolOptions) -> Unit = {},
    onOpenFormSheet: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val latestOptions by rememberUpdatedState(options)
    val doc = files.firstOrNull() ?: return
    val maxPages = doc.pageCount.coerceAtLeast(1)
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    var zoomScale by remember { mutableFloatStateOf(1f) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }
    var pageAspect by remember(doc.cachedFile.absolutePath, options.targetPageIndex) {
        mutableFloatStateOf(0.72f)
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

        // Interactive Canvas Box with Pinch-to-Zoom & Pan + Overlay
        Card(
            modifier = cardModifier,
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            var measuredHeightPx by remember { mutableFloatStateOf(0f) }
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(18.dp))
                    .onSizeChanged { measuredHeightPx = it.height.toFloat() }
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            zoomScale = (zoomScale * zoom).coerceIn(1f, 3f)
                            panOffset = if (zoomScale > 1f) panOffset + pan else Offset.Zero
                        }
                    }
            ) {
                val canvasW = with(LocalDensity.current) { maxWidth.toPx() }
                val canvasH = if (measuredHeightPx > 0f) measuredHeightPx else canvasW / 0.72f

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
                    PdfPageThumbnail(
                        pdfFile = doc.cachedFile,
                        pageIndex = options.targetPageIndex,
                        previewRepository = previewRepository,
                        targetWidthPx = 720,
                        cropWhitespace = false,
                        onAspectRatio = { pageAspect = it },
                        modifier = Modifier.fillMaxSize()
                    )

                    if (toolId == ToolId.WATERMARK_PDF) {
                        Box(
                            modifier = Modifier.matchParentSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            val wmBmp = options.watermarkBitmap
                            if (options.watermarkMode == WatermarkMode.IMAGE && wmBmp != null && !wmBmp.isRecycled) {
                                Image(
                                    bitmap = wmBmp.asImageBitmap(),
                                    contentDescription = "Watermark",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .fillMaxWidth(0.45f)
                                        .graphicsLayer {
                                            alpha = options.watermarkOpacity
                                            rotationZ = options.watermarkRotation
                                            scaleX = options.watermarkScale
                                            scaleY = options.watermarkScale
                                        }
                                )
                            } else {
                                Text(
                                    text = options.watermarkText.ifBlank { "CONFIDENTIAL" },
                                    style = MaterialTheme.typography.headlineMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(options.watermarkColorArgb).copy(alpha = options.watermarkOpacity),
                                    modifier = Modifier.graphicsLayer {
                                        rotationZ = options.watermarkRotation
                                        scaleX = options.watermarkScale
                                        scaleY = options.watermarkScale
                                    }
                                )
                            }
                        }
                    }

                    val showOverlayForCurrentPage = when {
                        toolId != ToolId.SIGN_PDF -> true
                        options.signPageScope == SignPageScope.SELECTED_PAGES ->
                            options.targetPageIndex in options.selectedPageIndices
                        else -> true
                    }

                    if (toolId in listOf(ToolId.SIGN_PDF, ToolId.REDACT_PDF, ToolId.CREATE_FORM) && showOverlayForCurrentPage) {
                        val sigForAspect = if (toolId == ToolId.SIGN_PDF) options.signatureBitmap else null
                        LaunchedEffect(toolId) {
                            if (toolId == ToolId.CREATE_FORM && options.overlayBox == NormalizedBox()) {
                                onUpdateOptions {
                                    it.copy(
                                        overlayBox = NormalizedBox(
                                            left = 0.22f,
                                            top = 0.45f,
                                            width = 0.48f,
                                            height = 0.055f
                                        )
                                    )
                                }
                            }
                        }
                        LaunchedEffect(sigForAspect, canvasW, canvasH) {
                            if (sigForAspect != null && !sigForAspect.isRecycled && canvasW > 0f && canvasH > 0f && sigForAspect.height > 0) {
                                val sigAspect = sigForAspect.width.toFloat() / sigForAspect.height.toFloat()
                                onUpdateOptions { opt ->
                                    val b = opt.overlayBox
                                    val maxW = minOf(1f - b.left, (1f - b.top) * canvasH * sigAspect / canvasW)
                                    val fittedW = b.width.coerceAtMost(maxW).coerceAtLeast(0.06f)
                                    val fittedH = ((fittedW * canvasW / sigAspect) / canvasH).coerceIn(0.02f, 1f - b.top)
                                    opt.copy(overlayBox = b.copy(width = fittedW, height = fittedH))
                                }
                            }
                        }
                        val box = options.overlayBox
                        val density = LocalDensity.current
                        val leftPx = (box.left * canvasW).roundToInt()
                        val topPx = (box.top * canvasH).roundToInt()
                        val boxW = with(density) { (box.width * canvasW).toDp() }
                        val boxH = with(density) { (box.height * canvasH).toDp() }
                        val boxHPx = (box.height * canvasH).coerceAtLeast(40f)
                        val stemOffsetPx = with(density) { 26.dp.toPx() }
                        val cornerReachPx = with(density) { 7.dp.toPx() }

                        fun applyCornerResize(xDir: Int, yDir: Int, dragAmount: Offset) {
                            onUpdateOptionsTransient { opt ->
                                val b = opt.overlayBox
                                val right = b.left + b.width
                                val bottom = b.top + b.height
                                val s = if (toolId == ToolId.SIGN_PDF) opt.signatureBitmap else null
                                if (s != null && !s.isRecycled && s.width > 0 && s.height > 0 && canvasW > 0f && canvasH > 0f) {
                                    val sigAspect = s.width.toFloat() / s.height.toFloat()
                                    val dxW = (dragAmount.x / canvasW) * xDir
                                    val dyW = ((dragAmount.y * sigAspect) / canvasW) * yDir
                                    val deltaW = if (kotlin.math.abs(dxW) >= kotlin.math.abs(dyW)) dxW else dyW
                                    val availW = if (xDir < 0) right else 1f - b.left
                                    val availH = if (yDir < 0) bottom else 1f - b.top
                                    val maxW = minOf(availW, availH * canvasH * sigAspect / canvasW)
                                    val minW = maxOf(0.06f, 0.025f * canvasH * sigAspect / canvasW).coerceAtMost(maxW)
                                    val nextW = (b.width + deltaW).coerceIn(minW, maxW)
                                    val nextH = ((nextW * canvasW / sigAspect) / canvasH).coerceIn(0.02f, availH)
                                    val nextLeft = if (xDir < 0) (right - nextW).coerceAtLeast(0f) else b.left
                                    val nextTop = if (yDir < 0) (bottom - nextH).coerceAtLeast(0f) else b.top
                                    opt.copy(overlayBox = b.copy(left = nextLeft, top = nextTop, width = nextW, height = nextH))
                                } else {
                                    val minW = 0.08f
                                    val minH = 0.04f
                                    val nextLeft: Float
                                    val nextW: Float
                                    if (xDir < 0) {
                                        nextLeft = (b.left + dragAmount.x / canvasW).coerceIn(0f, right - minW)
                                        nextW = right - nextLeft
                                    } else {
                                        nextLeft = b.left
                                        nextW = (b.width + dragAmount.x / canvasW).coerceIn(minW, 1f - b.left)
                                    }
                                    val nextTop: Float
                                    val nextH: Float
                                    if (yDir < 0) {
                                        nextTop = (b.top + dragAmount.y / canvasH).coerceIn(0f, bottom - minH)
                                        nextH = bottom - nextTop
                                    } else {
                                        nextTop = b.top
                                        nextH = (b.height + dragAmount.y / canvasH).coerceIn(minH, 1f - b.top)
                                    }
                                    opt.copy(overlayBox = b.copy(left = nextLeft, top = nextTop, width = nextW, height = nextH))
                                }
                            }
                        }

                        Box(
                            modifier = Modifier
                                .offset { IntOffset(leftPx, topPx) }
                                .size(boxW, boxH)
                                .graphicsLayer {
                                    rotationZ = if (toolId == ToolId.SIGN_PDF) options.signatureRotation else 0f
                                }
                        ) {
                            // Inner content box (drag to move)
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(
                                        when (toolId) {
                                            ToolId.REDACT_PDF -> MaterialTheme.colorScheme.error.copy(alpha = 0.20f)
                                            ToolId.CREATE_FORM -> Color.White.copy(alpha = 0.88f)
                                            ToolId.SIGN_PDF -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.60f)
                                            else -> Color.Transparent
                                        }
                                    )
                                    .border(
                                        BorderStroke(
                                            1.5.dp,
                                            if (toolId == ToolId.REDACT_PDF) MaterialTheme.colorScheme.error
                                            else MaterialTheme.colorScheme.primary
                                        ),
                                        RoundedCornerShape(4.dp)
                                    )
                                    .pointerInput(canvasW, canvasH) {
                                        var startSnapshot: ToolOptions? = null
                                        detectDragGestures(
                                            onDragStart = { startSnapshot = latestOptions },
                                            onDragEnd = {
                                                startSnapshot?.let(onCommitOptionsHistory)
                                                startSnapshot = null
                                            },
                                            onDragCancel = {
                                                startSnapshot?.let(onCommitOptionsHistory)
                                                startSnapshot = null
                                            }
                                        ) { change, dragAmount ->
                                            change.consume()
                                            onUpdateOptionsTransient { opt ->
                                                val b = opt.overlayBox
                                                val nextLeft = (b.left + dragAmount.x / canvasW).coerceIn(0f, 1f - b.width)
                                                val nextTop = (b.top + dragAmount.y / canvasH).coerceIn(0f, 1f - b.height)
                                                opt.copy(overlayBox = b.copy(left = nextLeft, top = nextTop))
                                            }
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                val sig = options.signatureBitmap
                                if (toolId == ToolId.SIGN_PDF && sig != null) {
                                    Image(
                                        bitmap = sig.asImageBitmap(),
                                        contentDescription = "Signature",
                                        contentScale = androidx.compose.ui.layout.ContentScale.FillBounds,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else if (toolId == ToolId.CREATE_FORM) {
                                    val previewSp = with(density) {
                                        val px = if (options.formFieldFontSizePt > 0) {
                                            (options.formFieldFontSizePt / 842f) * canvasH
                                        } else {
                                            boxHPx * 0.52f
                                        }
                                        px.coerceIn(10f, 36f).toSp()
                                    }
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(horizontal = 8.dp),
                                        contentAlignment = if (options.formFieldMultiline) Alignment.TopStart else Alignment.CenterStart
                                    ) {
                                        Text(
                                            text = options.formFieldDefaultValue.ifBlank { options.formFieldName },
                                            color = if (options.formFieldDefaultValue.isNotBlank()) Color(0xFF1A1A1A)
                                            else MaterialTheme.colorScheme.primary.copy(alpha = 0.75f),
                                            fontSize = previewSp,
                                            maxLines = if (options.formFieldMultiline) 4 else 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = if (options.formFieldMultiline) Modifier.padding(top = 4.dp) else Modifier
                                        )
                                    }
                                } else {
                                    Text(
                                        text = when (toolId) {
                                            ToolId.SIGN_PDF -> "TTD"
                                            else -> "REDAKSI"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (toolId == ToolId.REDACT_PDF) {
                                            MaterialTheme.colorScheme.error
                                        } else {
                                            MaterialTheme.colorScheme.primary
                                        }
                                    )
                                }
                            }

                            // Top-center rotate handle (SIGN_PDF) with 0°/90°/180°/270°/360° magnetic snap
                            if (toolId == ToolId.SIGN_PDF) {
                                val haptic = LocalHapticFeedback.current
                                var isRotating by remember { mutableStateOf(false) }
                                var rawRotation by remember { mutableFloatStateOf(options.signatureRotation) }
                                var lastSnappedAngle by remember { mutableStateOf<Float?>(null) }

                                Column(
                                    modifier = Modifier
                                        .align(Alignment.TopCenter)
                                        .offset(y = if (isRotating) (-56).dp else (-34).dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    if (isRotating) {
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = MaterialTheme.colorScheme.inverseSurface,
                                            modifier = Modifier.padding(bottom = 4.dp)
                                        ) {
                                            Text(
                                                text = "${options.signatureRotation.roundToInt()}°",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.inverseOnSurface,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                    Surface(
                                        shape = CircleShape,
                                        color = if (lastSnappedAngle != null && isRotating) {
                                            MaterialTheme.colorScheme.primaryContainer
                                        } else {
                                            Color.White
                                        },
                                        shadowElevation = 2.dp,
                                        border = BorderStroke(
                                            1.2.dp,
                                            if (lastSnappedAngle != null && isRotating) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.outline
                                            }
                                        ),
                                        modifier = Modifier
                                            .size(24.dp)
                                            .pointerInput(boxHPx) {
                                                var startSnapshot: ToolOptions? = null
                                                detectDragGestures(
                                                    onDragStart = {
                                                        startSnapshot = latestOptions
                                                        isRotating = true
                                                        rawRotation = latestOptions.signatureRotation
                                                        lastSnappedAngle = null
                                                    },
                                                    onDragEnd = {
                                                        isRotating = false
                                                        startSnapshot?.let(onCommitOptionsHistory)
                                                        startSnapshot = null
                                                    },
                                                    onDragCancel = {
                                                        isRotating = false
                                                        startSnapshot?.let(onCommitOptionsHistory)
                                                        startSnapshot = null
                                                    },
                                                    onDrag = { change, dragAmount ->
                                                        change.consume()
                                                        val r = (boxHPx / 2f + stemOffsetPx).coerceAtLeast(40f)
                                                        val deltaDeg = (dragAmount.x / r) * (180f / kotlin.math.PI.toFloat())
                                                        rawRotation = ((rawRotation + deltaDeg) % 360f + 360f) % 360f
                                                        val nearest = (rawRotation / 90f).roundToInt() * 90f
                                                        val snapTarget = if (kotlin.math.abs(rawRotation - nearest) <= 6f) {
                                                            nearest % 360f
                                                        } else {
                                                            null
                                                        }
                                                        if (snapTarget != null && snapTarget != lastSnappedAngle) {
                                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                        }
                                                        lastSnappedAngle = snapTarget
                                                        val finalRot = snapTarget ?: rawRotation
                                                        onUpdateOptionsTransient { it.copy(signatureRotation = finalRot) }
                                                    }
                                                )
                                            }
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Outlined.Refresh,
                                                contentDescription = "Rotate",
                                                tint = Color(0xFF1F2937),
                                                modifier = Modifier.size(14.dp)
                                            )
                                        }
                                    }
                                    Box(
                                        modifier = Modifier
                                            .width(1.5.dp)
                                            .height(10.dp)
                                            .background(MaterialTheme.colorScheme.primary)
                                    )
                                }
                            }

                            // 4 corner resize handles
                            val corners = listOf(
                                Triple(Alignment.TopStart, -1, -1),
                                Triple(Alignment.TopEnd, 1, -1),
                                Triple(Alignment.BottomStart, -1, 1),
                                Triple(Alignment.BottomEnd, 1, 1)
                            )
                            corners.forEach { (align, xDir, yDir) ->
                                Box(
                                    modifier = Modifier
                                        .align(align)
                                        .graphicsLayer {
                                            translationX = xDir * cornerReachPx
                                            translationY = yDir * cornerReachPx
                                        }
                                        .size(24.dp)
                                        .pointerInput(canvasW, canvasH, xDir, yDir) {
                                            var startSnapshot: ToolOptions? = null
                                            detectDragGestures(
                                                onDragStart = { startSnapshot = latestOptions },
                                                onDragEnd = {
                                                    startSnapshot?.let(onCommitOptionsHistory)
                                                    startSnapshot = null
                                                },
                                                onDragCancel = {
                                                    startSnapshot?.let(onCommitOptionsHistory)
                                                    startSnapshot = null
                                                }
                                            ) { change, dragAmount ->
                                                change.consume()
                                                applyCornerResize(xDir, yDir, dragAmount)
                                            }
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(3.dp),
                                        color = Color.White,
                                        shadowElevation = 2.dp,
                                        border = BorderStroke(1.2.dp, MaterialTheme.colorScheme.outline),
                                        modifier = Modifier.size(13.dp)
                                    ) {}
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
internal fun SignaturePadDialog(
    onDismiss: () -> Unit,
    onConfirm: (Bitmap) -> Unit
) {
    val strokes = remember { mutableStateListOf<List<Offset>>() }
    var activeStroke by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var padSize by remember { mutableStateOf(IntSize(600, 280)) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Gambar Tanda Tangan") },
        text = {
            Column {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White)
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp))
                        .onSizeChanged { padSize = it }
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragStart = { offset -> activeStroke = listOf(offset) },
                                onDrag = { change, _ ->
                                    change.consume()
                                    activeStroke = activeStroke + change.position
                                },
                                onDragEnd = {
                                    if (activeStroke.isNotEmpty()) {
                                        strokes.add(activeStroke)
                                        activeStroke = emptyList()
                                    }
                                }
                            )
                        }
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val allStrokes = strokes + listOf(activeStroke)
                        allStrokes.forEach { pts ->
                            if (pts.size > 1) {
                                val path = Path().apply {
                                    moveTo(pts.first().x, pts.first().y)
                                    pts.drop(1).forEach { lineTo(it.x, it.y) }
                                }
                                drawPath(
                                    path = path,
                                    color = Color.Black,
                                    style = Stroke(width = 6f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                                )
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                TextButton(onClick = {
                    strokes.clear()
                    activeStroke = emptyList()
                }) {
                    Text("Bersihkan")
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                val w = padSize.width.coerceAtLeast(300)
                val h = padSize.height.coerceAtLeast(160)
                val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                bmp.eraseColor(android.graphics.Color.TRANSPARENT)
                val canvas = AndroidCanvas(bmp)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = android.graphics.Color.BLACK
                    strokeWidth = 6f
                    style = Paint.Style.STROKE
                    strokeCap = Paint.Cap.ROUND
                    strokeJoin = Paint.Join.ROUND
                }
                strokes.forEach { pts ->
                    if (pts.size > 1) {
                        val p = AndroidPath()
                        p.moveTo(pts.first().x, pts.first().y)
                        pts.drop(1).forEach { p.lineTo(it.x, it.y) }
                        canvas.drawPath(p, paint)
                    }
                }
                onConfirm(bmp)
            }) {
                Text("Simpan TTD")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Batal") }
        }
    )
}
