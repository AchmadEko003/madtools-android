package id.madko.madtools.ui.screens.workspace

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.graphics.Path as AndroidPath
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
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
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import id.madko.madtools.R
import id.madko.madtools.engine.ImageExportFormat
import id.madko.madtools.engine.LayoutMode
import id.madko.madtools.engine.PageNumberAlignment
import id.madko.madtools.engine.PdfFontFamily
import id.madko.madtools.engine.PdfToExcelMode
import id.madko.madtools.engine.PdfToWordMode
import id.madko.madtools.engine.PaperSize
import id.madko.madtools.engine.SignPageScope
import id.madko.madtools.engine.TextLineEdit
import id.madko.madtools.engine.ToolOptions
import id.madko.madtools.engine.WatermarkMode
import id.madko.madtools.model.ToolCatalog
import id.madko.madtools.model.ToolId
import kotlin.math.roundToInt

fun toolHasFormSheet(toolId: ToolId): Boolean = toolId in setOf(
    ToolId.SIGN_PDF,
    ToolId.WATERMARK_PDF,
    ToolId.REDACT_PDF,
    ToolId.FILL_FORM,
    ToolId.CREATE_FORM,
    ToolId.EDIT_TEXT,
    ToolId.EDIT_METADATA,
    ToolId.PROTECT_PDF,
    ToolId.UNLOCK_PDF,
    ToolId.PAGE_NUMBERS,
    ToolId.PAGE_LAYOUT,
    ToolId.PDF_TO_IMAGES,
    ToolId.EXTRACT_IMAGES,
    ToolId.PDF_TO_WORD,
    ToolId.PDF_TO_EXCEL,
    ToolId.WEB_TO_PDF
)

fun toolMissingRequiredInput(toolId: ToolId, options: ToolOptions): Boolean = when (toolId) {
    ToolId.PROTECT_PDF, ToolId.UNLOCK_PDF -> options.password.isBlank()
    ToolId.EDIT_TEXT -> options.textEdits.isEmpty() && options.findText.isBlank()
    else -> false
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkspaceFormSheet(
    toolId: ToolId,
    options: ToolOptions,
    pageCount: Int = 1,
    onUpdateOptions: ((ToolOptions) -> ToolOptions) -> Unit,
    onUpdateOptionsTransient: ((ToolOptions) -> ToolOptions) -> Unit = onUpdateOptions,
    onCommitOptionsHistory: (ToolOptions) -> Unit = {},
    onPickSignatureImage: () -> Unit = {},
    onPickWatermarkImage: () -> Unit = {},
    onDismiss: () -> Unit,
    onProcessNow: () -> Unit
) {
    val tool = ToolCatalog.get(toolId)
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
        ) {
            Text(
                text = stringResource(tool.titleRes),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = stringResource(tool.descRes),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(modifier = Modifier.height(14.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (toolId) {
                    ToolId.SIGN_PDF -> {
                        val strokes = remember { mutableStateListOf<List<Offset>>() }
                        var activeStroke by remember { mutableStateOf<List<Offset>>(emptyList()) }
                        var padSize by remember { mutableStateOf(IntSize(600, 280)) }
                        val penColors = remember {
                            listOf(
                                Color(0xFF111827),
                                Color(0xFF1E3A8A),
                                Color(0xFF1D9BF0),
                                Color(0xFFDC2626),
                                Color(0xFF15803D)
                            )
                        }
                        val penWeights = remember { listOf(3f, 6f, 10f, 14f) }
                        var selectedColor by remember { mutableStateOf(penColors.first()) }
                        var selectedWidth by remember { mutableFloatStateOf(6f) }
                        var stabilization by remember { mutableFloatStateOf(0.55f) }

                        fun renderStrokesToBitmap(
                            strokeColor: Color = selectedColor,
                            strokeWidthPx: Float = selectedWidth
                        ): Bitmap? {
                            val allPts = strokes.flatten()
                            if (allPts.isEmpty()) return null
                            val strokePad = (strokeWidthPx / 2f) + 6f
                            val minX = (allPts.minOf { it.x } - strokePad).coerceAtLeast(0f)
                            val minY = (allPts.minOf { it.y } - strokePad).coerceAtLeast(0f)
                            val maxX = (allPts.maxOf { it.x } + strokePad).coerceAtMost(padSize.width.toFloat().coerceAtLeast(1f))
                            val maxY = (allPts.maxOf { it.y } + strokePad).coerceAtMost(padSize.height.toFloat().coerceAtLeast(1f))
                            val w = (maxX - minX).toInt().coerceAtLeast(24)
                            val h = (maxY - minY).toInt().coerceAtLeast(24)
                            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                            bmp.eraseColor(android.graphics.Color.TRANSPARENT)
                            val canvas = AndroidCanvas(bmp)
                            canvas.translate(-minX, -minY)
                            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                color = strokeColor.toArgb()
                                strokeWidth = strokeWidthPx
                                style = Paint.Style.STROKE
                                strokeCap = Paint.Cap.ROUND
                                strokeJoin = Paint.Join.ROUND
                            }
                            strokes.forEach { pts ->
                                if (pts.size > 1) {
                                    val p = AndroidPath().apply {
                                        moveTo(pts.first().x, pts.first().y)
                                        for (i in 1 until pts.size - 1) {
                                            val midX = (pts[i].x + pts[i + 1].x) / 2f
                                            val midY = (pts[i].y + pts[i + 1].y) / 2f
                                            quadTo(pts[i].x, pts[i].y, midX, midY)
                                        }
                                        lineTo(pts.last().x, pts.last().y)
                                    }
                                    canvas.drawPath(p, paint)
                                }
                            }
                            return bmp
                        }

                        fun applyRenderedStrokes(
                            strokeColor: Color = selectedColor,
                            strokeWidthPx: Float = selectedWidth
                        ) {
                            renderStrokesToBitmap(strokeColor, strokeWidthPx)?.let { bmp ->
                                onUpdateOptions { opt ->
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

                        var stabilizedPoint by remember { mutableStateOf(Offset.Zero) }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(170.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.White)
                                .border(
                                    BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    RoundedCornerShape(12.dp)
                                )
                                .onSizeChanged { padSize = it }
                                .pointerInput(stabilization) {
                                    val emaAlpha = (1f - stabilization * 0.85f).coerceIn(0.15f, 1f)
                                    val minDistSq = (1f + stabilization * 3f).let { it * it }
                                    detectDragGestures(
                                        onDragStart = { offset ->
                                            stabilizedPoint = offset
                                            activeStroke = listOf(offset)
                                        },
                                        onDrag = { change, _ ->
                                            change.consume()
                                            val raw = change.position
                                            val smoothed = Offset(
                                                stabilizedPoint.x + (raw.x - stabilizedPoint.x) * emaAlpha,
                                                stabilizedPoint.y + (raw.y - stabilizedPoint.y) * emaAlpha
                                            )
                                            stabilizedPoint = smoothed
                                            val last = activeStroke.lastOrNull()
                                            if (last == null) {
                                                activeStroke = listOf(smoothed)
                                            } else {
                                                val dx = smoothed.x - last.x
                                                val dy = smoothed.y - last.y
                                                if (dx * dx + dy * dy >= minDistSq) {
                                                    activeStroke = activeStroke + smoothed
                                                }
                                            }
                                        },
                                        onDragEnd = {
                                            if (activeStroke.isNotEmpty()) {
                                                val finalStroke = if (activeStroke.last() != stabilizedPoint) {
                                                    activeStroke + stabilizedPoint
                                                } else {
                                                    activeStroke
                                                }
                                                strokes.add(finalStroke)
                                                activeStroke = emptyList()
                                                applyRenderedStrokes()
                                            }
                                        },
                                        onDragCancel = { activeStroke = emptyList() }
                                    )
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            val sig = options.signatureBitmap
                            if (strokes.isEmpty() && activeStroke.isEmpty()) {
                                if (sig != null && !sig.isRecycled) {
                                    Image(
                                        bitmap = sig.asImageBitmap(),
                                        contentDescription = "Signature",
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(8.dp)
                                    )
                                } else {
                                    Text(
                                        text = "Gambar tanda tangan di sini",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color.Gray
                                    )
                                }
                            } else {
                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    val allStrokes = strokes + listOf(activeStroke)
                                    allStrokes.forEach { pts ->
                                        if (pts.size > 1) {
                                            val path = Path().apply {
                                                moveTo(pts.first().x, pts.first().y)
                                                for (i in 1 until pts.size - 1) {
                                                    val midX = (pts[i].x + pts[i + 1].x) / 2f
                                                    val midY = (pts[i].y + pts[i + 1].y) / 2f
                                                    quadraticTo(pts[i].x, pts[i].y, midX, midY)
                                                }
                                                lineTo(pts.last().x, pts.last().y)
                                            }
                                            drawPath(
                                                path = path,
                                                color = selectedColor,
                                                style = Stroke(
                                                    width = selectedWidth,
                                                    cap = StrokeCap.Round,
                                                    join = StrokeJoin.Round
                                                )
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Color picker & Line weight controls for drawn signature
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                penColors.forEach { color ->
                                    val isSelected = selectedColor == color
                                    Box(
                                        modifier = Modifier
                                            .size(26.dp)
                                            .clip(CircleShape)
                                            .border(
                                                width = if (isSelected) 2.dp else 1.dp,
                                                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                                shape = CircleShape
                                            )
                                            .padding(3.dp)
                                            .clip(CircleShape)
                                            .background(color)
                                            .clickable {
                                                selectedColor = color
                                                if (strokes.isNotEmpty()) applyRenderedStrokes(strokeColor = color)
                                            }
                                    )
                                }
                            }

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                penWeights.forEachIndexed { idx, w ->
                                    val isSelected = selectedWidth == w
                                    val dotDp = (4 + idx * 3).dp
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (isSelected) MaterialTheme.colorScheme.primaryContainer
                                                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                                            )
                                            .border(
                                                width = if (isSelected) 1.5.dp else 1.dp,
                                                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                                shape = CircleShape
                                            )
                                            .clickable {
                                                selectedWidth = w
                                                if (strokes.isNotEmpty()) applyRenderedStrokes(strokeWidthPx = w)
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(dotDp)
                                                .clip(CircleShape)
                                                .background(selectedColor)
                                        )
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Stabilisasi",
                                style = MaterialTheme.typography.labelMedium
                            )
                            Text(
                                text = "${(stabilization * 100).roundToInt()}%",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Slider(
                            value = stabilization,
                            onValueChange = { stabilization = it },
                            valueRange = 0f..1f
                        )

                        if (pageCount > 1) {
                            Text("Terapkan ke Halaman", style = MaterialTheme.typography.labelMedium)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                FilterChip(
                                    selected = options.signPageScope == SignPageScope.CURRENT_PAGE,
                                    onClick = { onUpdateOptions { it.copy(signPageScope = SignPageScope.CURRENT_PAGE) } },
                                    label = { Text("Hal. ${options.targetPageIndex + 1}") }
                                )
                                FilterChip(
                                    selected = options.signPageScope == SignPageScope.SELECTED_PAGES,
                                    onClick = {
                                        onUpdateOptions { opt ->
                                            val seeded = opt.selectedPageIndices.ifEmpty { listOf(opt.targetPageIndex) }
                                            opt.copy(
                                                signPageScope = SignPageScope.SELECTED_PAGES,
                                                selectedPageIndices = seeded
                                            )
                                        }
                                    },
                                    label = { Text("Pilih") }
                                )
                                FilterChip(
                                    selected = options.signPageScope == SignPageScope.ALL_PAGES,
                                    onClick = { onUpdateOptions { it.copy(signPageScope = SignPageScope.ALL_PAGES) } },
                                    label = { Text("Semua ($pageCount)") }
                                )
                            }

                            if (options.signPageScope == SignPageScope.SELECTED_PAGES) {
                                val pagesList = remember(pageCount) { (0 until pageCount).toList() }
                                LazyRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    items(pagesList, key = { it }) { idx ->
                                        val selected = idx in options.selectedPageIndices
                                        FilterChip(
                                            selected = selected,
                                            onClick = {
                                                onUpdateOptions { opt ->
                                                    val next = if (idx in opt.selectedPageIndices) {
                                                        (opt.selectedPageIndices - idx).ifEmpty { listOf(idx) }
                                                    } else {
                                                        (opt.selectedPageIndices + idx).sorted()
                                                    }
                                                    opt.copy(selectedPageIndices = next)
                                                }
                                            },
                                            label = { Text("${idx + 1}") }
                                        )
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    strokes.clear()
                                    activeStroke = emptyList()
                                    onUpdateOptions { it.copy(signatureBitmap = null) }
                                },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Bersihkan")
                            }
                            Button(
                                onClick = {
                                    strokes.clear()
                                    activeStroke = emptyList()
                                    onPickSignatureImage()
                                },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(Icons.Outlined.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Pilih Gambar")
                            }
                        }
                    }

                    ToolId.WATERMARK_PDF -> {
                        // Live preview inside drawer so user can see rotation & opacity clearly
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(110.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clipToBounds()
                                .background(Color.White)
                                .border(
                                    BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    RoundedCornerShape(12.dp)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            val wmBmp = options.watermarkBitmap
                            if (options.watermarkMode == WatermarkMode.IMAGE && wmBmp != null && !wmBmp.isRecycled) {
                                Image(
                                    bitmap = wmBmp.asImageBitmap(),
                                    contentDescription = "Watermark Preview",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .size(72.dp)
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
                                    style = MaterialTheme.typography.titleLarge,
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

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = options.watermarkMode == WatermarkMode.TEXT,
                                onClick = { onUpdateOptions { it.copy(watermarkMode = WatermarkMode.TEXT) } },
                                label = { Text("Teks") }
                            )
                            FilterChip(
                                selected = options.watermarkMode == WatermarkMode.IMAGE,
                                onClick = { onUpdateOptions { it.copy(watermarkMode = WatermarkMode.IMAGE) } },
                                label = { Text("Gambar") }
                            )
                        }

                        if (options.watermarkMode == WatermarkMode.TEXT) {
                            OutlinedTextField(
                                value = options.watermarkText,
                                onValueChange = { txt -> onUpdateOptions { it.copy(watermarkText = txt) } },
                                label = { Text("Teks Watermark") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )

                            val watermarkColors = remember {
                                listOf(
                                    0xFF787878.toInt(), // Gray (default)
                                    0xFF1A1A1A.toInt(), // Black
                                    0xFFD32F2F.toInt(), // Red
                                    0xFF1D9BF0.toInt(), // Blue
                                    0xFF1E3A8A.toInt(), // Navy
                                    0xFF2E7D32.toInt(), // Green
                                    0xFFE65100.toInt()  // Orange
                                )
                            }
                            Text(
                                text = "Warna",
                                style = MaterialTheme.typography.labelMedium
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                watermarkColors.forEach { argb ->
                                    val isSelected = options.watermarkColorArgb == argb
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(CircleShape)
                                            .border(
                                                width = if (isSelected) 2.dp else 1.dp,
                                                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                                shape = CircleShape
                                            )
                                            .padding(3.dp)
                                            .clip(CircleShape)
                                            .background(Color(argb))
                                            .clickable {
                                                onUpdateOptions { it.copy(watermarkColorArgb = argb) }
                                            }
                                    )
                                }
                            }
                        } else {
                            OutlinedButton(
                                onClick = {
                                    onDismiss()
                                    onPickWatermarkImage()
                                },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(Icons.Outlined.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (options.watermarkBitmap == null) "Pilih Gambar Watermark" else "Ganti Gambar Watermark")
                            }
                        }

                        var scaleSnapshot by remember { mutableStateOf<ToolOptions?>(null) }
                        Text(
                            text = "Ukuran: ${(options.watermarkScale * 100).roundToInt()}%",
                            style = MaterialTheme.typography.labelMedium
                        )
                        Slider(
                            value = options.watermarkScale,
                            onValueChange = { s ->
                                if (scaleSnapshot == null) scaleSnapshot = options
                                onUpdateOptionsTransient { it.copy(watermarkScale = s) }
                            },
                            onValueChangeFinished = {
                                scaleSnapshot?.let(onCommitOptionsHistory)
                                scaleSnapshot = null
                            },
                            valueRange = 0.4f..2.0f
                        )

                        var rotSnapshot by remember { mutableStateOf<ToolOptions?>(null) }
                        Text(
                            text = "Rotasi: ${options.watermarkRotation.roundToInt()}°",
                            style = MaterialTheme.typography.labelMedium
                        )
                        Slider(
                            value = options.watermarkRotation,
                            onValueChange = { deg ->
                                if (rotSnapshot == null) rotSnapshot = options
                                onUpdateOptionsTransient { it.copy(watermarkRotation = deg) }
                            },
                            onValueChangeFinished = {
                                rotSnapshot?.let(onCommitOptionsHistory)
                                rotSnapshot = null
                            },
                            valueRange = 0f..360f
                        )

                        var opacitySnapshot by remember { mutableStateOf<ToolOptions?>(null) }
                        Text(
                            text = "Transparansi: ${(options.watermarkOpacity * 100).roundToInt()}%",
                            style = MaterialTheme.typography.labelMedium
                        )
                        Slider(
                            value = options.watermarkOpacity,
                            onValueChange = { a ->
                                if (opacitySnapshot == null) opacitySnapshot = options
                                onUpdateOptionsTransient { it.copy(watermarkOpacity = a) }
                            },
                            onValueChangeFinished = {
                                opacitySnapshot?.let(onCommitOptionsHistory)
                                opacitySnapshot = null
                            },
                            valueRange = 0.1f..0.85f
                        )
                    }

                    ToolId.CREATE_FORM -> {
                        OutlinedTextField(
                            value = options.formFieldName,
                            onValueChange = { name -> onUpdateOptions { it.copy(formFieldName = name) } },
                            label = { Text("Nama Field AcroForm") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = options.formFieldDefaultValue,
                            onValueChange = { v -> onUpdateOptions { it.copy(formFieldDefaultValue = v) } },
                            label = { Text("Nilai Default (opsional)") },
                            singleLine = !options.formFieldMultiline,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Ukuran Font", style = MaterialTheme.typography.labelMedium)
                            Text(
                                text = if (options.formFieldFontSizePt == 0) "Otomatis (sesuai tinggi kotak)"
                                else "${options.formFieldFontSizePt} pt",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        var fontSizeSnapshot by remember { mutableStateOf<ToolOptions?>(null) }
                        Slider(
                            value = options.formFieldFontSizePt.toFloat(),
                            onValueChange = { v ->
                                if (fontSizeSnapshot == null) fontSizeSnapshot = options
                                onUpdateOptionsTransient { it.copy(formFieldFontSizePt = v.roundToInt()) }
                            },
                            onValueChangeFinished = {
                                fontSizeSnapshot?.let(onCommitOptionsHistory)
                                fontSizeSnapshot = null
                            },
                            valueRange = 0f..36f
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = options.formFieldMultiline,
                                onClick = { onUpdateOptions { it.copy(formFieldMultiline = !it.formFieldMultiline) } },
                                label = { Text("Multiline") }
                            )
                            FilterChip(
                                selected = options.formFieldRequired,
                                onClick = { onUpdateOptions { it.copy(formFieldRequired = !it.formFieldRequired) } },
                                label = { Text("Wajib diisi") }
                            )
                        }
                    }

                    ToolId.REDACT_PDF -> {
                        Text(
                            text = "Konten yang dihapus permanen",
                            style = MaterialTheme.typography.labelMedium
                        )
                        Text(
                            text = "Teks, gambar, dan tautan di dalam area kotak akan dihapus permanen tanpa menyisakan kotak hitam atau putih.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    ToolId.FILL_FORM -> {
                        if (options.formFieldValues.isEmpty()) {
                            Text(
                                text = "Tidak ada field AcroForm terdeteksi di PDF ini.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            options.formFieldValues.forEach { (key, value) ->
                                OutlinedTextField(
                                    value = value,
                                    onValueChange = { next ->
                                        onUpdateOptions { opt ->
                                            opt.copy(formFieldValues = opt.formFieldValues + (key to next))
                                        }
                                    },
                                    label = { Text(key) },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }

                    ToolId.EDIT_TEXT -> {
                        val allLines = options.ocrLinesByPage.values.flatten()
                        val selectedLine = allLines.firstOrNull { it.id == options.selectedTextLineId }
                        val currentPageLines = options.ocrLinesByPage[options.targetPageIndex].orEmpty()

                        if (selectedLine != null) {
                            val existingEdit = options.textEdits[selectedLine.id]
                            var draftText by remember(selectedLine.id, existingEdit?.newText) {
                                mutableStateOf(existingEdit?.newText ?: selectedLine.text)
                            }
                            var draftBgColor by remember(selectedLine.id, existingEdit) {
                                mutableStateOf<Int?>(if (existingEdit != null) existingEdit.bgColorArgb else selectedLine.bgColorArgb)
                            }
                            var draftTextColor by remember(selectedLine.id, existingEdit?.textColorArgb) {
                                mutableStateOf(existingEdit?.textColorArgb ?: selectedLine.textColorArgb)
                            }
                            var draftFontScale by remember(selectedLine.id, existingEdit?.fontSizeScale) {
                                mutableFloatStateOf(existingEdit?.fontSizeScale ?: 1.0f)
                            }
                            var draftFontFamily by remember(selectedLine.id, existingEdit?.fontFamily) {
                                mutableStateOf(
                                    existingEdit?.fontFamily ?: if (selectedLine.isFontApplicable && selectedLine.rawFontName != null) {
                                        PdfFontFamily.SOURCE
                                    } else {
                                        selectedLine.fontFamily
                                    }
                                )
                            }
                            var draftBold by remember(selectedLine.id, existingEdit?.isBold) {
                                mutableStateOf(existingEdit?.isBold ?: selectedLine.isBold)
                            }
                            var draftItalic by remember(selectedLine.id, existingEdit?.isItalic) {
                                mutableStateOf(existingEdit?.isItalic ?: selectedLine.isItalic)
                            }
                            var showAdvancedStyle by remember(selectedLine.id) {
                                mutableStateOf(false)
                            }

                            val fgPresets = remember(selectedLine.id) {
                                listOf(
                                    selectedLine.textColorArgb,
                                    0xFF000000.toInt(),
                                    0xFFFFFFFF.toInt(),
                                    0xFF4B5563.toInt(),
                                    0xFFD32F2F.toInt(),
                                    0xFF1D9BF0.toInt(),
                                    0xFF1E3A8A.toInt(),
                                    0xFF2E7D32.toInt()
                                ).distinct()
                            }
                            val bgPresets = remember(selectedLine.id) {
                                listOf(
                                    selectedLine.bgColorArgb,
                                    0xFFFFFFFF.toInt(),
                                    0xFFF4F5F7.toInt(),
                                    0xFFFEF3C7.toInt(),
                                    0xFFE3F3FE.toInt(),
                                    0xFF1A1A1A.toInt(),
                                    0xFF1E3A8A.toInt(),
                                    0xFFD32F2F.toInt()
                                ).distinct()
                            }

                            Text(
                                text = "Teks Terpilih (Hal. ${selectedLine.pageIndex + 1})",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                            // Live preview box reflecting background color, text color, weight, and size
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(draftBgColor?.let { Color(it) } ?: MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
                                    .border(
                                        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                        RoundedCornerShape(10.dp)
                                    )
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                Text(
                                    text = draftText.ifBlank { "(dihapus)" },
                                    color = Color(draftTextColor),
                                    fontWeight = if (draftBold) FontWeight.Bold else FontWeight.Normal,
                                    fontStyle = if (draftItalic) androidx.compose.ui.text.font.FontStyle.Italic else androidx.compose.ui.text.font.FontStyle.Normal,
                                    fontFamily = when (
                                        if (draftFontFamily == PdfFontFamily.SOURCE) selectedLine.fontFamily else draftFontFamily
                                    ) {
                                        PdfFontFamily.SOURCE, PdfFontFamily.SANS -> androidx.compose.ui.text.font.FontFamily.SansSerif
                                        PdfFontFamily.SERIF -> androidx.compose.ui.text.font.FontFamily.Serif
                                        PdfFontFamily.MONO -> androidx.compose.ui.text.font.FontFamily.Monospace
                                    },
                                    style = MaterialTheme.typography.bodyLarge.copy(
                                        fontSize = MaterialTheme.typography.bodyLarge.fontSize * draftFontScale.coerceIn(0.6f, 1.8f)
                                    ),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            OutlinedTextField(
                                value = draftText,
                                onValueChange = { draftText = it },
                                label = { Text("Ubah teks") },
                                modifier = Modifier.fillMaxWidth()
                            )

                            // Collapsible advanced style expander (font size, weight, text & background colors)
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { showAdvancedStyle = !showAdvancedStyle }
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.Palette,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Text(
                                                text = "Gaya Lanjutan",
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.Medium
                                            )
                                        }
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            // Mini preview dots for current text & background colors
                                            Box(
                                                modifier = Modifier
                                                    .size(14.dp)
                                                    .clip(CircleShape)
                                                    .background(Color(draftTextColor))
                                                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .size(14.dp)
                                                    .clip(CircleShape)
                                                    .background(draftBgColor?.let { Color(it) } ?: Color.Transparent)
                                                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                                            )
                                            Icon(
                                                imageVector = if (showAdvancedStyle) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                                contentDescription = if (showAdvancedStyle) "Tutup gaya lanjutan" else "Buka gaya lanjutan",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }

                                    AnimatedVisibility(visible = showAdvancedStyle) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                                            verticalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            HorizontalDivider()

                                            // Detected font family + guard banner if font cannot be applied directly
                                            if (selectedLine.rawFontName != null) {
                                                Text(
                                                    text = if (selectedLine.isFontApplicable) {
                                                        "Font terdeteksi: ${selectedLine.rawFontName}"
                                                    } else {
                                                        "Font '${selectedLine.rawFontName}' tidak didukung langsung — menggunakan fallback ${draftFontFamily.label}."
                                                    },
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = if (selectedLine.isFontApplicable) {
                                                        MaterialTheme.colorScheme.onSurfaceVariant
                                                    } else {
                                                        MaterialTheme.colorScheme.error
                                                    }
                                                )
                                            } else {
                                                Text(
                                                    text = "Font asli tidak terdeteksi (scan/gambar) — menggunakan fallback ${draftFontFamily.label}.",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }

                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = "Font",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    modifier = Modifier.padding(end = 4.dp)
                                                )
                                                val availableFamilies = remember(selectedLine.id) {
                                                    if (selectedLine.isFontApplicable && selectedLine.rawFontName != null) {
                                                        listOf(PdfFontFamily.SOURCE, PdfFontFamily.SANS, PdfFontFamily.SERIF, PdfFontFamily.MONO)
                                                    } else {
                                                        listOf(PdfFontFamily.SANS, PdfFontFamily.SERIF, PdfFontFamily.MONO)
                                                    }
                                                }
                                                availableFamilies.forEach { family ->
                                                    val chipLabel = if (family == PdfFontFamily.SOURCE && selectedLine.rawFontName != null) {
                                                        selectedLine.rawFontName.substringBefore('-').take(10)
                                                    } else {
                                                        family.label
                                                    }
                                                    FilterChip(
                                                        selected = draftFontFamily == family,
                                                        onClick = { draftFontFamily = family },
                                                        label = { Text(chipLabel, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                                    )
                                                }
                                            }

                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text("Ukuran Font", style = MaterialTheme.typography.labelMedium)
                                                Text(
                                                    text = "${(draftFontScale * 100).roundToInt()}%",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            }
                                            Slider(
                                                value = draftFontScale,
                                                onValueChange = { draftFontScale = it },
                                                valueRange = 0.5f..2.0f
                                            )

                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = "Ketebalan",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    modifier = Modifier.padding(end = 4.dp)
                                                )
                                                FilterChip(
                                                    selected = !draftBold,
                                                    onClick = { draftBold = false },
                                                    label = { Text("Normal") }
                                                )
                                                FilterChip(
                                                    selected = draftBold,
                                                    onClick = { draftBold = true },
                                                    label = { Text("Tebal", fontWeight = FontWeight.Bold) }
                                                )
                                                FilterChip(
                                                    selected = draftItalic,
                                                    onClick = { draftItalic = !draftItalic },
                                                    label = {
                                                        Text(
                                                            "Miring",
                                                            fontStyle = androidx.compose.ui.text.font.FontStyle.Italic
                                                        )
                                                    }
                                                )
                                            }

                                            Text("Warna Teks", style = MaterialTheme.typography.labelMedium)
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                fgPresets.forEach { argb ->
                                                    val isSelected = draftTextColor == argb
                                                    Box(
                                                        modifier = Modifier
                                                            .size(26.dp)
                                                            .clip(CircleShape)
                                                            .border(
                                                                width = if (isSelected) 2.dp else 1.dp,
                                                                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                                                shape = CircleShape
                                                            )
                                                            .padding(3.dp)
                                                            .clip(CircleShape)
                                                            .background(Color(argb))
                                                            .clickable { draftTextColor = argb }
                                                    )
                                                }
                                            }

                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text("Warna Latar", style = MaterialTheme.typography.labelMedium)
                                                FilterChip(
                                                    selected = draftBgColor == null,
                                                    onClick = {
                                                        draftBgColor = if (draftBgColor == null) selectedLine.bgColorArgb else null
                                                    },
                                                    label = { Text("Transparan") }
                                                )
                                            }
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                bgPresets.forEach { argb ->
                                                    val isSelected = draftBgColor == argb
                                                    Box(
                                                        modifier = Modifier
                                                            .size(26.dp)
                                                            .clip(CircleShape)
                                                            .border(
                                                                width = if (isSelected) 2.dp else 1.dp,
                                                                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                                                shape = CircleShape
                                                            )
                                                            .padding(3.dp)
                                                            .clip(CircleShape)
                                                            .background(Color(argb))
                                                            .clickable { draftBgColor = argb }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        onUpdateOptions { opt ->
                                            opt.copy(
                                                textEdits = opt.textEdits - selectedLine.id,
                                                selectedTextLineId = null
                                            )
                                        }
                                    },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Text(if (existingEdit != null) "Hapus Edit" else "Batal")
                                }
                                Button(
                                    onClick = {
                                        onUpdateOptions { opt ->
                                            val updatedEdits = opt.textEdits + (
                                                selectedLine.id to TextLineEdit(
                                                    id = selectedLine.id,
                                                    pageIndex = selectedLine.pageIndex,
                                                    originalText = selectedLine.text,
                                                    newText = draftText,
                                                    box = selectedLine.box,
                                                    bgColorArgb = draftBgColor,
                                                    textColorArgb = draftTextColor,
                                                    fontSizeScale = draftFontScale,
                                                    fontFamily = draftFontFamily,
                                                    sourceFontName = if (draftFontFamily == PdfFontFamily.SOURCE) selectedLine.rawFontName else null,
                                                    fallbackFontFamily = if (draftFontFamily == PdfFontFamily.SOURCE) selectedLine.fontFamily else draftFontFamily,
                                                    isBold = draftBold,
                                                    isItalic = draftItalic
                                                )
                                            )
                                            opt.copy(textEdits = updatedEdits, selectedTextLineId = null)
                                        }
                                        onDismiss()
                                    },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Text("Terapkan")
                                }
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Ketuk kotak teks pada halaman untuk mengedit (${currentPageLines.size} terdeteksi).",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(
                                    onClick = {
                                        onUpdateOptions { opt ->
                                            opt.copy(ocrLinesByPage = opt.ocrLinesByPage - opt.targetPageIndex)
                                        }
                                        onDismiss()
                                    }
                                ) {
                                    Text("Pindai Ulang")
                                }
                            }
                        }

                        if (options.textEdits.isNotEmpty()) {
                            HorizontalDivider()
                            Text(
                                text = "Perubahan (${options.textEdits.size})",
                                style = MaterialTheme.typography.labelMedium
                            )
                            options.textEdits.values.forEach { edit ->
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = Color(0xFFF59E0B).copy(alpha = 0.14f),
                                    border = BorderStroke(1.dp, Color(0xFFD97706).copy(alpha = 0.5f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            onUpdateOptions {
                                                it.copy(
                                                    targetPageIndex = edit.pageIndex,
                                                    selectedTextLineId = edit.id
                                                )
                                            }
                                        }
                                ) {
                                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                                        Text(
                                            text = "Hal. ${edit.pageIndex + 1}: ${edit.originalText}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = edit.newText.ifBlank { "(dihapus)" },
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }

                        HorizontalDivider()
                        Text(
                            text = "Cari & Ganti Global (opsional)",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = options.findText,
                            onValueChange = { f -> onUpdateOptions { it.copy(findText = f) } },
                            label = { Text("Cari teks") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = options.replaceText,
                            onValueChange = { r -> onUpdateOptions { it.copy(replaceText = r) } },
                            label = { Text("Ganti dengan") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    ToolId.EDIT_METADATA -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = options.clearMetadata,
                                onCheckedChange = { c -> onUpdateOptions { it.copy(clearMetadata = c) } }
                            )
                            Text("Hapus seluruh metadata (anonimisasi)")
                        }
                        if (options.clearMetadata) {
                            Text(
                                text = "Semua kolom info, tanggal pembuatan/ubah, key kustom, dan metadata XMP akan dihapus permanen.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            OutlinedTextField(
                                value = options.metaTitle,
                                onValueChange = { v -> onUpdateOptions { it.copy(metaTitle = v) } },
                                label = { Text("Judul (Title)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = options.metaAuthor,
                                onValueChange = { v -> onUpdateOptions { it.copy(metaAuthor = v) } },
                                label = { Text("Penulis (Author)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = options.metaSubject,
                                onValueChange = { v -> onUpdateOptions { it.copy(metaSubject = v) } },
                                label = { Text("Subjek (Subject)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = options.metaKeywords,
                                onValueChange = { v -> onUpdateOptions { it.copy(metaKeywords = v) } },
                                label = { Text("Kata Kunci (Keywords)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = options.metaCreator,
                                onValueChange = { v -> onUpdateOptions { it.copy(metaCreator = v) } },
                                label = { Text("Pembuat (Creator)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = options.metaProducer,
                                onValueChange = { v -> onUpdateOptions { it.copy(metaProducer = v) } },
                                label = { Text("Produsen (Producer)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }

                    ToolId.PROTECT_PDF, ToolId.UNLOCK_PDF -> {
                        OutlinedTextField(
                            value = options.password,
                            onValueChange = { pwd -> onUpdateOptions { it.copy(password = pwd) } },
                            label = {
                                Text(
                                    if (toolId == ToolId.PROTECT_PDF) "Password Enkripsi (AES-256)"
                                    else "Password PDF"
                                )
                            },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    ToolId.PAGE_NUMBERS -> {
                        Text("Posisi Footer", style = MaterialTheme.typography.labelMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(
                                PageNumberAlignment.LEFT to "Kiri",
                                PageNumberAlignment.CENTER to "Tengah",
                                PageNumberAlignment.RIGHT to "Kanan"
                            ).forEach { (align, label) ->
                                FilterChip(
                                    selected = options.pageNumberAlignment == align,
                                    onClick = { onUpdateOptions { it.copy(pageNumberAlignment = align) } },
                                    label = { Text(label) }
                                )
                            }
                        }
                        OutlinedTextField(
                            value = options.pageNumberStart.toString(),
                            onValueChange = { raw ->
                                val num = raw.toIntOrNull()?.coerceAtLeast(1) ?: 1
                                onUpdateOptions { it.copy(pageNumberStart = num) }
                            },
                            label = { Text("Mulai dari nomor") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    ToolId.PAGE_LAYOUT -> {
                        Text("Tata Letak Halaman", style = MaterialTheme.typography.labelMedium)
                        val modes = listOf(
                            LayoutMode.NUP_2X1 to "N-up 2x1 (2 halaman per lembar)",
                            LayoutMode.NORMALIZE_A4 to "Standarisasi Ukuran A4",
                            LayoutMode.CROP_MARGINS to "Crop Margin (6%)",
                            LayoutMode.SPLIT_HALF to "Bagi 2 Halaman (Kiri / Kanan)"
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            modes.forEach { (mode, label) ->
                                FilterChip(
                                    selected = options.layoutMode == mode,
                                    onClick = { onUpdateOptions { it.copy(layoutMode = mode) } },
                                    label = { Text(label) },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }

                    ToolId.PDF_TO_IMAGES, ToolId.EXTRACT_IMAGES -> {
                        Text("Format Ekspor Gambar", style = MaterialTheme.typography.labelMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ImageExportFormat.entries.forEach { fmt ->
                                FilterChip(
                                    selected = options.imageExportFormat == fmt,
                                    onClick = { onUpdateOptions { it.copy(imageExportFormat = fmt) } },
                                    label = { Text(fmt.name) }
                                )
                            }
                        }
                    }

                    ToolId.PDF_TO_WORD -> {
                        Text(
                            text = stringResource(R.string.pdf_to_word_mode_title),
                            style = MaterialTheme.typography.labelMedium
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = options.pdfToWordMode == PdfToWordMode.EDITABLE_LAYOUT,
                                onClick = {
                                    onUpdateOptions { it.copy(pdfToWordMode = PdfToWordMode.EDITABLE_LAYOUT) }
                                },
                                label = { Text(stringResource(R.string.pdf_to_word_mode_editable)) }
                            )
                            FilterChip(
                                selected = options.pdfToWordMode == PdfToWordMode.EXACT_VISUAL,
                                onClick = {
                                    onUpdateOptions { it.copy(pdfToWordMode = PdfToWordMode.EXACT_VISUAL) }
                                },
                                label = { Text(stringResource(R.string.pdf_to_word_mode_visual)) }
                            )
                        }
                        Text(
                            text = if (options.pdfToWordMode == PdfToWordMode.EDITABLE_LAYOUT) {
                                stringResource(R.string.pdf_to_word_mode_editable_desc)
                            } else {
                                stringResource(R.string.pdf_to_word_mode_visual_desc)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    ToolId.PDF_TO_EXCEL -> {
                        Text(
                            text = stringResource(R.string.pdf_to_excel_mode_title),
                            style = MaterialTheme.typography.labelMedium
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = options.pdfToExcelMode == PdfToExcelMode.WITH_TEXT,
                                onClick = {
                                    onUpdateOptions { it.copy(pdfToExcelMode = PdfToExcelMode.WITH_TEXT) }
                                },
                                label = { Text(stringResource(R.string.pdf_to_excel_mode_with_text)) }
                            )
                            FilterChip(
                                selected = options.pdfToExcelMode == PdfToExcelMode.TABLE_ONLY,
                                onClick = {
                                    onUpdateOptions { it.copy(pdfToExcelMode = PdfToExcelMode.TABLE_ONLY) }
                                },
                                label = { Text(stringResource(R.string.pdf_to_excel_mode_table_only)) }
                            )
                        }
                        Text(
                            text = if (options.pdfToExcelMode == PdfToExcelMode.WITH_TEXT) {
                                stringResource(R.string.pdf_to_excel_mode_with_text_desc)
                            } else {
                                stringResource(R.string.pdf_to_excel_mode_table_only_desc)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    ToolId.WEB_TO_PDF -> {
                        OutlinedTextField(
                            value = options.htmlContent,
                            onValueChange = { html -> onUpdateOptions { it.copy(htmlContent = html) } },
                            label = { Text("Tempel kode HTML di sini...") },
                            minLines = 5,
                            maxLines = 10,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text("Ukuran Kertas", style = MaterialTheme.typography.labelMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PaperSize.entries.forEach { size ->
                                FilterChip(
                                    selected = options.paperSize == size,
                                    onClick = { onUpdateOptions { it.copy(paperSize = size) } },
                                    label = { Text(size.name) }
                                )
                            }
                        }
                    }

                    else -> Unit
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("Selesai")
                }
                if (toolId != ToolId.SIGN_PDF) {
                    Button(
                        onClick = {
                            onDismiss()
                            onProcessNow()
                        },
                        enabled = !toolMissingRequiredInput(toolId, options),
                        modifier = Modifier.weight(1.2f),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text(stringResource(R.string.ws_process_now))
                    }
                }
            }
        }
    }
}
