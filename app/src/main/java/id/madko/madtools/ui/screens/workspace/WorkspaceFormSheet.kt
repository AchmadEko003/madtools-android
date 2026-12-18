package id.madko.madtools.ui.screens.workspace

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.graphics.Path as AndroidPath
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Image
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
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import id.madko.madtools.R
import id.madko.madtools.engine.ImageExportFormat
import id.madko.madtools.engine.LayoutMode
import id.madko.madtools.engine.PageNumberAlignment
import id.madko.madtools.engine.PaperSize
import id.madko.madtools.engine.RedactStyle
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
    ToolId.WEB_TO_PDF
)

fun toolMissingRequiredInput(toolId: ToolId, options: ToolOptions): Boolean = when (toolId) {
    ToolId.PROTECT_PDF, ToolId.UNLOCK_PDF -> options.password.isBlank()
    ToolId.EDIT_TEXT -> options.findText.isBlank()
    else -> false
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkspaceFormSheet(
    toolId: ToolId,
    options: ToolOptions,
    onUpdateOptions: ((ToolOptions) -> ToolOptions) -> Unit,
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

                        fun renderStrokesToBitmap(): Bitmap? {
                            val allPts = strokes.flatten()
                            if (allPts.isEmpty()) return null
                            val strokePad = 8f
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
                            return bmp
                        }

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
                                .pointerInput(Unit) {
                                    detectDragGestures(
                                        onDragStart = { offset ->
                                            activeStroke = listOf(offset)
                                        },
                                        onDrag = { change, _ ->
                                            change.consume()
                                            activeStroke = activeStroke + change.position
                                        },
                                        onDragEnd = {
                                            if (activeStroke.isNotEmpty()) {
                                                strokes.add(activeStroke)
                                                activeStroke = emptyList()
                                                renderStrokesToBitmap()?.let { bmp ->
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
                                        }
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
                                                pts.drop(1).forEach { lineTo(it.x, it.y) }
                                            }
                                            drawPath(
                                                path = path,
                                                color = Color.Black,
                                                style = Stroke(
                                                    width = 6f,
                                                    cap = StrokeCap.Round,
                                                    join = StrokeJoin.Round
                                                )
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
                                    color = Color.Gray.copy(alpha = options.watermarkOpacity),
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

                        Text(
                            text = "Ukuran: ${(options.watermarkScale * 100).roundToInt()}%",
                            style = MaterialTheme.typography.labelMedium
                        )
                        Slider(
                            value = options.watermarkScale,
                            onValueChange = { s -> onUpdateOptions { it.copy(watermarkScale = s) } },
                            valueRange = 0.4f..2.0f
                        )

                        Text(
                            text = "Rotasi: ${options.watermarkRotation.roundToInt()}°",
                            style = MaterialTheme.typography.labelMedium
                        )
                        Slider(
                            value = options.watermarkRotation,
                            onValueChange = { deg -> onUpdateOptions { it.copy(watermarkRotation = deg) } },
                            valueRange = 0f..360f
                        )

                        Text(
                            text = "Transparansi: ${(options.watermarkOpacity * 100).roundToInt()}%",
                            style = MaterialTheme.typography.labelMedium
                        )
                        Slider(
                            value = options.watermarkOpacity,
                            onValueChange = { a -> onUpdateOptions { it.copy(watermarkOpacity = a) } },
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
                    }

                    ToolId.REDACT_PDF -> {
                        Text("Tampilan Hasil Redaksi", style = MaterialTheme.typography.labelMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = options.redactStyle == RedactStyle.BLACK,
                                onClick = { onUpdateOptions { it.copy(redactStyle = RedactStyle.BLACK) } },
                                label = { Text("Kotak Hitam") }
                            )
                            FilterChip(
                                selected = options.redactStyle == RedactStyle.BLANK,
                                onClick = { onUpdateOptions { it.copy(redactStyle = RedactStyle.BLANK) } },
                                label = { Text("Kosong Bersih") }
                            )
                        }
                        Text(
                            text = "Teks dan tautan di dalam area kotak akan dihapus permanen dari PDF.",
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
                        if (!options.clearMetadata) {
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
