package id.madko.madtools.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import com.tom_roush.pdfbox.contentstream.operator.Operator
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSFloat
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSNumber
import com.tom_roush.pdfbox.cos.COSString
import com.tom_roush.pdfbox.pdfparser.PDFStreamParser
import com.tom_roush.pdfbox.pdfwriter.ContentStreamWriter
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.common.PDStream
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationWidget
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDAcroForm
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDTextField
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.util.Matrix
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.PI

class PdfEditFormEngine {

    fun signPdf(
        inputFile: File,
        signatureBitmap: Bitmap,
        pageIndex: Int,
        signPageScope: SignPageScope = SignPageScope.CURRENT_PAGE,
        selectedPageIndices: List<Int> = emptyList(),
        box: NormalizedBox,
        rotationDegrees: Float = 0f,
        outputFile: File
    ) {
        val cleanSig = removeWhiteBackground(signatureBitmap)
        PDDocument.load(inputFile, pdfMemorySetting()).use { doc ->
            val maxIdx = (doc.numberOfPages - 1).coerceAtLeast(0)
            val targetIndices = when (signPageScope) {
                SignPageScope.CURRENT_PAGE -> listOf(pageIndex.coerceIn(0, maxIdx))
                SignPageScope.SELECTED_PAGES -> selectedPageIndices
                    .map { it.coerceIn(0, maxIdx) }
                    .distinct()
                    .ifEmpty { listOf(pageIndex.coerceIn(0, maxIdx)) }
                SignPageScope.ALL_PAGES -> (0..maxIdx).toList()
            }
            val pdSig = LosslessFactory.createFromImage(doc, cleanSig)

            for (idx in targetIndices) {
                val page = doc.getPage(idx)
                val mediaBox = page.mediaBox ?: PDRectangle.A4

                val drawW = mediaBox.width * box.width.coerceIn(0.05f, 0.9f)
                val drawH = mediaBox.height * box.height.coerceIn(0.02f, 0.5f)
                val drawX = mediaBox.lowerLeftX + mediaBox.width * box.left.coerceIn(0f, 1f - box.width)
                // PDF Y-axis starts at bottom
                val drawY = mediaBox.lowerLeftY + mediaBox.height * (1f - box.top - box.height).coerceIn(0f, 1f)

                PDPageContentStream(
                    doc,
                    page,
                    PDPageContentStream.AppendMode.APPEND,
                    true,
                    true
                ).use { cs ->
                    if (rotationDegrees % 360f != 0f) {
                        val cx = drawX + drawW / 2f
                        val cy = drawY + drawH / 2f
                        cs.saveGraphicsState()
                        cs.transform(Matrix.getRotateInstance(-Math.toRadians(rotationDegrees.toDouble()), cx, cy))
                        cs.drawImage(pdSig, drawX, drawY, drawW, drawH)
                        cs.restoreGraphicsState()
                    } else {
                        cs.drawImage(pdSig, drawX, drawY, drawW, drawH)
                    }
                }
            }
            doc.save(outputFile)
        }
        if (cleanSig !== signatureBitmap) cleanSig.recycle()
    }

    fun watermarkPdf(
        inputFile: File,
        mode: WatermarkMode,
        text: String,
        watermarkBitmap: Bitmap?,
        colorArgb: Int = 0xFF787878.toInt(),
        opacity: Float,
        rotationDegrees: Float,
        scale: Float,
        outputFile: File
    ) {
        val label = text.ifBlank { "CONFIDENTIAL" }
        val rad = (-rotationDegrees.toDouble() * PI / 180.0).toFloat()
        val safeScale = scale.coerceIn(0.3f, 2.5f)
        PDDocument.load(inputFile, pdfMemorySetting()).use { doc ->
            val font = PDType1Font.HELVETICA_BOLD
            val fontSize = 46f * safeScale
            val gs = PDExtendedGraphicsState().apply {
                nonStrokingAlphaConstant = opacity.coerceIn(0.05f, 0.9f)
            }
            val pdWatermarkImg = if (mode == WatermarkMode.IMAGE && watermarkBitmap != null && !watermarkBitmap.isRecycled) {
                LosslessFactory.createFromImage(doc, watermarkBitmap)
            } else {
                null
            }

            for (i in 0 until doc.numberOfPages) {
                val page = doc.getPage(i)
                val mediaBox = page.mediaBox ?: PDRectangle.A4
                val cx = mediaBox.lowerLeftX + mediaBox.width / 2f
                val cy = mediaBox.lowerLeftY + mediaBox.height / 2f

                PDPageContentStream(
                    doc,
                    page,
                    PDPageContentStream.AppendMode.APPEND,
                    true,
                    true
                ).use { cs ->
                    cs.saveGraphicsState()
                    cs.setGraphicsStateParameters(gs)
                    if (pdWatermarkImg != null && watermarkBitmap != null) {
                        val drawW = mediaBox.width * 0.45f * safeScale
                        val aspect = watermarkBitmap.height.toFloat() / watermarkBitmap.width.coerceAtLeast(1).toFloat()
                        val drawH = drawW * aspect
                        cs.transform(Matrix.getTranslateInstance(cx, cy))
                        cs.transform(Matrix.getRotateInstance(rad.toDouble(), 0f, 0f))
                        cs.drawImage(pdWatermarkImg, -drawW / 2f, -drawH / 2f, drawW, drawH)
                    } else {
                        val textW = font.getStringWidth(label) / 1000f * fontSize
                        val textH = fontSize * 0.72f
                        val r = (colorArgb shr 16) and 0xFF
                        val g = (colorArgb shr 8) and 0xFF
                        val b = colorArgb and 0xFF
                        cs.setNonStrokingColor(r, g, b)
                        cs.beginText()
                        cs.setFont(font, fontSize)
                        val textMatrix = Matrix.getTranslateInstance(cx, cy).apply {
                            concatenate(Matrix.getRotateInstance(rad.toDouble(), 0f, 0f))
                            concatenate(Matrix.getTranslateInstance(-textW / 2f, -textH / 2f))
                        }
                        cs.setTextMatrix(textMatrix)
                        cs.showText(label)
                        cs.endText()
                    }
                    cs.restoreGraphicsState()
                }
            }
            doc.save(outputFile)
        }
    }

    fun redactPdf(
        inputFile: File,
        pageIndex: Int,
        box: NormalizedBox,
        outputFile: File
    ) {
        PDDocument.load(inputFile, pdfMemorySetting()).use { doc ->
            val idx = pageIndex.coerceIn(0, doc.numberOfPages - 1)
            val page = doc.getPage(idx)
            val mediaBox = page.mediaBox ?: PDRectangle.A4

            val rectW = mediaBox.width * box.width.coerceIn(0.05f, 0.95f)
            val rectH = mediaBox.height * box.height.coerceIn(0.02f, 0.9f)
            val rectX = mediaBox.lowerLeftX + mediaBox.width * box.left.coerceIn(0f, 1f)
            val rectY = mediaBox.lowerLeftY + mediaBox.height * (1f - box.top - box.height).coerceIn(0f, 1f)
            val redactRect = PDRectangle(rectX, rectY, rectW, rectH)

            // 1. Permanently strip text and image operators overlapping the redacted region
            stripTextInRect(doc, page, redactRect)

            // 2. Remove annotations (e.g., links/widgets) inside the redacted region
            runCatching {
                val kept = page.annotations.filter { ann ->
                    val r = ann.rectangle ?: return@filter true
                    !rectsOverlap(r, redactRect)
                }
                page.annotations = kept
            }

            doc.save(outputFile)
        }
    }

    private fun rectsOverlap(a: PDRectangle, b: PDRectangle): Boolean {
        return a.lowerLeftX <= b.upperRightX &&
            a.upperRightX >= b.lowerLeftX &&
            a.lowerLeftY <= b.upperRightY &&
            a.upperRightY >= b.lowerLeftY
    }

    private fun stripTextInRect(doc: PDDocument, page: PDPage, redactRect: PDRectangle) {
        stripTextInRects(doc, page, listOf(redactRect))
    }

    private fun stripTextInRects(doc: PDDocument, page: PDPage, redactRects: List<PDRectangle>) {
        if (redactRects.isEmpty()) return
        val parser = PDFStreamParser(page)
        parser.parse()
        val tokens = parser.tokens ?: return
        val outTokens = ArrayList<Any>(tokens.size)
        val operands = ArrayList<Any>()

        val ctmStack = ArrayDeque<Matrix>()
        var ctm = Matrix()
        var textMatrix = Matrix()
        var textLineMatrix = Matrix()
        var textLeading = 0f
        var currentFont: PDFont? = null
        var currentFontSize = 12f

        fun estimateWidth(cosStr: COSString, scaleX: Float): Float {
            val bytes = cosStr.bytes
            if (bytes.isEmpty()) return 0f
            val font = currentFont
            val w1000 = if (font != null) {
                runCatching {
                    var sum = 0f
                    for (b in bytes) {
                        sum += font.getWidth(b.toInt() and 0xFF)
                    }
                    sum
                }.getOrElse { bytes.size * 500f }
            } else {
                bytes.size * 500f
            }
            return (w1000 / 1000f) * currentFontSize * kotlin.math.abs(scaleX).coerceAtLeast(0.01f)
        }

        fun overlapsRect(x: Float, y: Float, width: Float, height: Float): Boolean {
            val xEnd = x + width.coerceAtLeast(1f)
            val yMin = y - height * 0.25f
            val yMax = y + height * 0.85f
            return redactRects.any { r ->
                val horiz = xEnd > r.lowerLeftX && x < r.upperRightX
                val vert = yMax > r.lowerLeftY && yMin < r.upperRightY
                horiz && vert
            }
        }

        fun splitCosStringForRedaction(
            cosStr: COSString,
            baseX: Float,
            baseY: Float,
            scaleX: Float,
            rawScaleX: Float,
            glyphH: Float
        ): Pair<COSArray, Boolean>? {
            val font = currentFont ?: return null
            if (font is PDType0Font) return null
            val bytes = cosStr.bytes
            if (bytes.isEmpty()) return null
            val denom = (currentFontSize * scaleX).coerceAtLeast(0.01f)
            val resultArr = COSArray()
            val keptBuf = ByteArrayOutputStream()
            var removedRunW = 0f
            var anyRemoved = false
            var anyKept = false
            var cursorX = 0f

            fun flushKept() {
                if (keptBuf.size() > 0) {
                    resultArr.add(COSString(keptBuf.toByteArray()))
                    keptBuf.reset()
                }
            }

            fun flushRemoved() {
                if (removedRunW > 0f) {
                    val kern = -(removedRunW / denom) * 1000f
                    resultArr.add(COSFloat(kern))
                    removedRunW = 0f
                }
            }

            for (b in bytes) {
                val w1000 = runCatching { font.getWidth(b.toInt() and 0xFF) }.getOrElse { 500f }
                val w = (w1000 / 1000f) * currentFontSize * kotlin.math.abs(rawScaleX).coerceAtLeast(0.01f)
                if (overlapsRect(baseX + cursorX, baseY, w, glyphH)) {
                    flushKept()
                    removedRunW += w
                    anyRemoved = true
                } else {
                    flushRemoved()
                    keptBuf.write(b.toInt() and 0xFF)
                    anyKept = true
                }
                cursorX += w
            }
            flushKept()
            flushRemoved()

            if (!anyRemoved) return null
            return resultArr to anyKept
        }

        var redactedImgCounter = 0

        for (token in tokens) {
            if (token !is Operator) {
                operands.add(token)
                continue
            }

            when (token.name) {
                "q" -> {
                    ctmStack.addLast(ctm.clone())
                    outTokens.addAll(operands)
                    outTokens.add(token)
                }
                "Q" -> {
                    if (ctmStack.isNotEmpty()) ctm = ctmStack.removeLast()
                    outTokens.addAll(operands)
                    outTokens.add(token)
                }
                "cm" -> {
                    if (operands.size >= 6) {
                        val nums = operands.takeLast(6).mapNotNull { (it as? COSNumber)?.floatValue() }
                        if (nums.size == 6) {
                            ctm = Matrix(nums[0], nums[1], nums[2], nums[3], nums[4], nums[5]).multiply(ctm)
                        }
                    }
                    outTokens.addAll(operands)
                    outTokens.add(token)
                }
                "BT" -> {
                    textMatrix = Matrix()
                    textLineMatrix = Matrix()
                    outTokens.addAll(operands)
                    outTokens.add(token)
                }
                "Tf" -> {
                    val fontName = operands.getOrNull(0) as? COSName
                    val fontSizeNum = operands.getOrNull(1) as? COSNumber
                    if (fontName != null) {
                        currentFont = runCatching { page.resources?.getFont(fontName) }.getOrNull()
                    }
                    if (fontSizeNum != null) {
                        currentFontSize = fontSizeNum.floatValue()
                    }
                    outTokens.addAll(operands)
                    outTokens.add(token)
                }
                "TL" -> {
                    (operands.lastOrNull() as? COSNumber)?.let { textLeading = it.floatValue() }
                    outTokens.addAll(operands)
                    outTokens.add(token)
                }
                "Tm" -> {
                    if (operands.size >= 6) {
                        val nums = operands.takeLast(6).mapNotNull { (it as? COSNumber)?.floatValue() }
                        if (nums.size == 6) {
                            val m = Matrix(nums[0], nums[1], nums[2], nums[3], nums[4], nums[5])
                            textMatrix = m
                            textLineMatrix = m.clone()
                        }
                    }
                    outTokens.addAll(operands)
                    outTokens.add(token)
                }
                "Td", "TD" -> {
                    val tx = (operands.getOrNull(0) as? COSNumber)?.floatValue() ?: 0f
                    val ty = (operands.getOrNull(1) as? COSNumber)?.floatValue() ?: 0f
                    if (token.name == "TD") textLeading = -ty
                    textLineMatrix = Matrix.getTranslateInstance(tx, ty).multiply(textLineMatrix)
                    textMatrix = textLineMatrix.clone()
                    outTokens.addAll(operands)
                    outTokens.add(token)
                }
                "T*" -> {
                    textLineMatrix = Matrix.getTranslateInstance(0f, -textLeading).multiply(textLineMatrix)
                    textMatrix = textLineMatrix.clone()
                    outTokens.addAll(operands)
                    outTokens.add(token)
                }
                "Tj", "'", "\"" -> {
                    if (token.name == "'" || token.name == "\"") {
                        textLineMatrix = Matrix.getTranslateInstance(0f, -textLeading).multiply(textLineMatrix)
                        textMatrix = textLineMatrix.clone()
                    }
                    val cosStr = operands.lastOrNull() as? COSString
                    val render = textMatrix.multiply(ctm)
                    val x = render.translateX
                    val y = render.translateY
                    val scaleX = kotlin.math.abs(render.scalingFactorX).coerceAtLeast(0.01f)
                    val glyphH = kotlin.math.abs(currentFontSize * render.scalingFactorY).coerceAtLeast(8f)
                    val strW = if (cosStr != null) estimateWidth(cosStr, render.scalingFactorX) else 0f
                    if (cosStr != null && overlapsRect(x, y, strW, glyphH)) {
                        if (token.name == "'" || token.name == "\"") {
                            outTokens.add(Operator.getOperator("T*"))
                        }
                        val split = splitCosStringForRedaction(cosStr, x, y, scaleX, render.scalingFactorX, glyphH)
                        if (split != null) {
                            val (newArr, anyKept) = split
                            if (anyKept) {
                                outTokens.add(newArr)
                                outTokens.add(Operator.getOperator("TJ"))
                            }
                        }
                        // else: whole string removed (e.g. CID font or all chars inside box)
                    } else {
                        outTokens.addAll(operands)
                        outTokens.add(token)
                    }
                    if (strW > 0f) {
                        textMatrix = Matrix.getTranslateInstance(strW / kotlin.math.abs(ctm.scalingFactorX).coerceAtLeast(0.01f), 0f)
                            .multiply(textMatrix)
                    }
                }
                "TJ" -> {
                    val arr = operands.lastOrNull() as? COSArray
                    if (arr == null) {
                        outTokens.addAll(operands)
                        outTokens.add(token)
                    } else {
                        val render = textMatrix.multiply(ctm)
                        val baseX = render.translateX
                        val baseY = render.translateY
                        val scaleX = kotlin.math.abs(render.scalingFactorX).coerceAtLeast(0.01f)
                        val glyphH = kotlin.math.abs(currentFontSize * render.scalingFactorY).coerceAtLeast(8f)
                        var cursorX = 0f
                        val newArr = COSArray()
                        var hasRemainingText = false

                        for (el in arr) {
                            when (el) {
                                is COSNumber -> {
                                    cursorX -= (el.floatValue() / 1000f) * currentFontSize * scaleX
                                    newArr.add(el)
                                }
                                is COSString -> {
                                    val w = estimateWidth(el, render.scalingFactorX)
                                    if (overlapsRect(baseX + cursorX, baseY, w, glyphH)) {
                                        val split = splitCosStringForRedaction(
                                            el,
                                            baseX + cursorX,
                                            baseY,
                                            scaleX,
                                            render.scalingFactorX,
                                            glyphH
                                        )
                                        if (split != null) {
                                            val (parts, anyKept) = split
                                            for (part in parts) newArr.add(part)
                                            if (anyKept) hasRemainingText = true
                                        } else {
                                            val kern = -(w / (currentFontSize * scaleX).coerceAtLeast(0.01f)) * 1000f
                                            if (kern != 0f) newArr.add(COSFloat(kern))
                                        }
                                    } else {
                                        newArr.add(el)
                                        hasRemainingText = true
                                    }
                                    cursorX += w
                                }
                                else -> newArr.add(el)
                            }
                        }

                        if (hasRemainingText) {
                            outTokens.add(newArr)
                            outTokens.add(token)
                        }
                        if (cursorX != 0f) {
                            textMatrix = Matrix.getTranslateInstance(
                                cursorX / kotlin.math.abs(ctm.scalingFactorX).coerceAtLeast(0.01f),
                                0f
                            ).multiply(textMatrix)
                        }
                    }
                }
                "Do" -> {
                    val name = operands.lastOrNull() as? COSName
                    val xObj = if (name != null) runCatching { page.resources?.getXObject(name) }.getOrNull() else null
                    if (xObj is PDImageXObject) {
                        val p0 = ctm.transformPoint(0f, 0f)
                        val p1 = ctm.transformPoint(1f, 0f)
                        val p2 = ctm.transformPoint(0f, 1f)
                        val p3 = ctm.transformPoint(1f, 1f)
                        val minX = minOf(p0.x, p1.x, p2.x, p3.x)
                        val maxX = maxOf(p0.x, p1.x, p2.x, p3.x)
                        val minY = minOf(p0.y, p1.y, p2.y, p3.y)
                        val maxY = maxOf(p0.y, p1.y, p2.y, p3.y)
                        val imgW = (maxX - minX).coerceAtLeast(0.01f)
                        val imgH = (maxY - minY).coerceAtLeast(0.01f)
                        val imgRect = PDRectangle(minX, minY, imgW, imgH)
                        val fullyContained = redactRects.any { r ->
                            imgRect.lowerLeftX >= r.lowerLeftX - 1f &&
                                imgRect.upperRightX <= r.upperRightX + 1f &&
                                imgRect.lowerLeftY >= r.lowerLeftY - 1f &&
                                imgRect.upperRightY <= r.upperRightY + 1f
                        }
                        val overlapping = if (fullyContained) emptyList() else redactRects.filter { rectsOverlap(imgRect, it) }
                        if (fullyContained) {
                            // Image is completely inside a redaction box: remove it entirely
                        } else if (overlapping.isNotEmpty()) {
                            // Image only partially overlaps (e.g. full-page scanned image):
                            // permanently overwrite only the pixels inside all overlapping redaction boxes with white
                            val replacedName = runCatching {
                                val src = xObj.image ?: return@runCatching null
                                val mutable = src.copy(Bitmap.Config.ARGB_8888, true)
                                src.recycle()
                                val newImg = try {
                                    val canvas = Canvas(mutable)
                                    val erasePaint = Paint().apply {
                                        color = Color.WHITE
                                        style = Paint.Style.FILL
                                    }
                                    for (r in overlapping) {
                                        val leftPx = (((r.lowerLeftX - minX) / imgW) * mutable.width)
                                            .toInt().coerceIn(0, mutable.width)
                                        val rightPx = (((r.upperRightX - minX) / imgW) * mutable.width)
                                            .toInt().coerceIn(0, mutable.width)
                                        val topPx = (((maxY - r.upperRightY) / imgH) * mutable.height)
                                            .toInt().coerceIn(0, mutable.height)
                                        val bottomPx = (((maxY - r.lowerLeftY) / imgH) * mutable.height)
                                            .toInt().coerceIn(0, mutable.height)
                                        if (rightPx > leftPx && bottomPx > topPx) {
                                            canvas.drawRect(
                                                leftPx.toFloat(),
                                                topPx.toFloat(),
                                                rightPx.toFloat(),
                                                bottomPx.toFloat(),
                                                erasePaint
                                            )
                                        }
                                    }
                                    LosslessFactory.createFromImage(doc, mutable)
                                } finally {
                                    if (!mutable.isRecycled) mutable.recycle()
                                }
                                val newName = COSName.getPDFName("RedactedImg${redactedImgCounter++}")
                                page.resources.put(newName, newImg)
                                newName
                            }.getOrNull()
                            if (replacedName != null) {
                                outTokens.add(replacedName)
                                outTokens.add(token)
                            } else {
                                outTokens.addAll(operands)
                                outTokens.add(token)
                            }
                        } else {
                            outTokens.addAll(operands)
                            outTokens.add(token)
                        }
                    } else {
                        outTokens.addAll(operands)
                        outTokens.add(token)
                    }
                }
                else -> {
                    outTokens.addAll(operands)
                    outTokens.add(token)
                }
            }
            operands.clear()
        }

        val newStream = PDStream(doc)
        newStream.createOutputStream(COSName.FLATE_DECODE).use { os ->
            ContentStreamWriter(os).writeTokens(outTokens)
        }
        page.setContents(newStream)
    }

    fun readFormFields(inputFile: File): Map<String, String> {
        PDDocument.load(inputFile, pdfMemorySetting()).use { doc ->
            val acroForm = doc.documentCatalog.acroForm ?: return emptyMap()
            val fields = linkedMapOf<String, String>()
            for (field in acroForm.fieldTree) {
                if (field is com.tom_roush.pdfbox.pdmodel.interactive.form.PDNonTerminalField) continue
                if (field is com.tom_roush.pdfbox.pdmodel.interactive.form.PDPushButton) continue
                if (field is com.tom_roush.pdfbox.pdmodel.interactive.form.PDSignatureField) continue
                val name = field.fullyQualifiedName ?: continue
                fields[name] = runCatching { field.valueAsString.orEmpty() }.getOrDefault("")
            }
            return fields
        }
    }

    fun fillForm(
        inputFile: File,
        fieldValues: Map<String, String>,
        outputFile: File
    ): Int {
        var updated = 0
        PDDocument.load(inputFile, pdfMemorySetting()).use { doc ->
            val acroForm = doc.documentCatalog.acroForm
            if (acroForm != null) {
                // Ensure /Helv exists and viewers regenerate appearances for filled values
                val dr = acroForm.defaultResources ?: com.tom_roush.pdfbox.pdmodel.PDResources().also {
                    acroForm.defaultResources = it
                }
                val helvName = COSName.getPDFName("Helv")
                if (runCatching { dr.getFont(helvName) }.getOrNull() == null) {
                    dr.put(helvName, PDType1Font.HELVETICA)
                }
                acroForm.needAppearances = true

                for ((name, value) in fieldValues) {
                    val field = acroForm.getField(name) ?: continue
                    if (field is com.tom_roush.pdfbox.pdmodel.interactive.form.PDNonTerminalField) continue
                    if (field is com.tom_roush.pdfbox.pdmodel.interactive.form.PDPushButton) continue
                    if (field is com.tom_roush.pdfbox.pdmodel.interactive.form.PDSignatureField) continue
                    if (field.isReadOnly) continue
                    val ok = runCatching {
                        when (field) {
                            is com.tom_roush.pdfbox.pdmodel.interactive.form.PDCheckBox -> {
                                val checked = value.trim().lowercase() in setOf("true", "yes", "1", "on", "x")
                                if (checked) field.check() else field.unCheck()
                            }
                            else -> field.setValue(value)
                        }
                        true
                    }.getOrDefault(false)
                    if (ok) updated++
                }
            }
            doc.save(outputFile)
        }
        return updated
    }

    fun createFormField(
        inputFile: File,
        fieldName: String,
        pageIndex: Int,
        box: NormalizedBox,
        defaultValue: String = "",
        fontSizePt: Int = 0,
        multiline: Boolean = false,
        required: Boolean = false,
        outputFile: File
    ) {
        val cleanName = fieldName.ifBlank { "field_${System.currentTimeMillis() % 1000}" }
        PDDocument.load(inputFile, pdfMemorySetting()).use { doc ->
            val catalog = doc.documentCatalog
            val acroForm = catalog.acroForm ?: PDAcroForm(doc).also { catalog.acroForm = it }

            // Register /Helv in AcroForm defaultResources so PDF viewers render typed text at the right scale
            val dr = acroForm.defaultResources ?: com.tom_roush.pdfbox.pdmodel.PDResources().also {
                acroForm.defaultResources = it
            }
            val helvName = COSName.getPDFName("Helv")
            if (runCatching { dr.getFont(helvName) }.getOrNull() == null) {
                dr.put(helvName, PDType1Font.HELVETICA)
            }
            acroForm.needAppearances = true

            val idx = pageIndex.coerceIn(0, doc.numberOfPages - 1)
            val page = doc.getPage(idx)
            val mediaBox = page.mediaBox ?: PDRectangle.A4

            val rectW = mediaBox.width * box.width.coerceIn(0.08f, 0.92f)
            val rectH = mediaBox.height * box.height.coerceIn(0.025f, 0.45f)
            val rectX = mediaBox.lowerLeftX + mediaBox.width * box.left.coerceIn(0f, 1f)
            val rectY = mediaBox.lowerLeftY + mediaBox.height * (1f - box.top - box.height).coerceIn(0f, 1f)

            val resolvedFontSize = if (fontSizePt > 0) {
                fontSizePt.toFloat().coerceIn(6f, 48f)
            } else if (multiline) {
                12f
            } else {
                (rectH * 0.58f).coerceIn(10f, 36f)
            }
            val da = "/Helv ${resolvedFontSize.toInt()} Tf 0 g"
            acroForm.defaultAppearance = da

            val textField = PDTextField(acroForm).apply {
                partialName = cleanName
                defaultAppearance = da
                isMultiline = multiline
                isRequired = required
            }
            acroForm.fields.add(textField)

            val widget: PDAnnotationWidget = textField.widgets.first()
            widget.rectangle = PDRectangle(rectX, rectY, rectW, rectH)
            widget.page = page
            // Subtle white background & clean primary border appearance characteristics
            widget.appearanceCharacteristics = com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAppearanceCharacteristicsDictionary(
                com.tom_roush.pdfbox.cos.COSDictionary()
            ).apply {
                background = com.tom_roush.pdfbox.pdmodel.graphics.color.PDColor(
                    floatArrayOf(1f, 1f, 1f),
                    com.tom_roush.pdfbox.pdmodel.graphics.color.PDDeviceRGB.INSTANCE
                )
                borderColour = com.tom_roush.pdfbox.pdmodel.graphics.color.PDColor(
                    floatArrayOf(0.11f, 0.61f, 0.94f),
                    com.tom_roush.pdfbox.pdmodel.graphics.color.PDDeviceRGB.INSTANCE
                )
            }
            page.annotations.add(widget)

            if (defaultValue.isNotBlank()) {
                runCatching { textField.value = defaultValue }
            }

            doc.save(outputFile)
        }
    }

    /**
     * Inspects PDF text operators on [pageIndex] and enriches each OCR line with its
     * detected PDF font name, mapped standard family (Sans/Serif/Mono), bold/italic flags,
     * and whether the font can be applied directly via built-in offline PDF Type1 fonts.
     */
    fun detectFontsForLines(
        inputFile: File,
        pageIndex: Int,
        lines: List<OcrTextLine>
    ): List<OcrTextLine> {
        if (lines.isEmpty()) return lines
        return runCatching {
            PDDocument.load(inputFile, pdfMemorySetting()).use { doc ->
                if (pageIndex !in 0 until doc.numberOfPages) return@use lines
                val page = doc.getPage(pageIndex)
                val mediaBox = page.mediaBox ?: PDRectangle.A4
                val parser = PDFStreamParser(page)
                parser.parse()
                val tokens = parser.tokens ?: return@use lines

                data class FontSpan(val rect: PDRectangle, val fontName: String)
                val spans = mutableListOf<FontSpan>()

                val ctmStack = ArrayDeque<Matrix>()
                var ctm = Matrix()
                var textMatrix = Matrix()
                var textLineMatrix = Matrix()
                var textLeading = 0f
                var currentFont: PDFont? = null
                var currentFontName: String? = null
                var currentFontSize = 12f
                val operands = ArrayList<Any>()

                fun estimateWidth(cosStr: COSString, scaleX: Float): Float {
                    val bytes = cosStr.bytes
                    if (bytes.isEmpty()) return 0f
                    val font = currentFont
                    val w1000 = if (font != null) {
                        runCatching {
                            var sum = 0f
                            for (b in bytes) sum += font.getWidth(b.toInt() and 0xFF)
                            sum
                        }.getOrElse { bytes.size * 500f }
                    } else {
                        bytes.size * 500f
                    }
                    return (w1000 / 1000f) * currentFontSize * kotlin.math.abs(scaleX).coerceAtLeast(0.01f)
                }

                for (token in tokens) {
                    if (token !is Operator) {
                        operands.add(token)
                        continue
                    }
                    when (token.name) {
                        "q" -> ctmStack.addLast(ctm.clone())
                        "Q" -> if (ctmStack.isNotEmpty()) ctm = ctmStack.removeLast()
                        "cm" -> if (operands.size >= 6) {
                            val nums = operands.takeLast(6).mapNotNull { (it as? COSNumber)?.floatValue() }
                            if (nums.size == 6) {
                                ctm = Matrix(nums[0], nums[1], nums[2], nums[3], nums[4], nums[5]).multiply(ctm)
                            }
                        }
                        "BT" -> {
                            textMatrix = Matrix()
                            textLineMatrix = Matrix()
                        }
                        "Tf" -> {
                            val fontCosName = operands.getOrNull(0) as? COSName
                            val fontSizeNum = operands.getOrNull(1) as? COSNumber
                            if (fontCosName != null) {
                                currentFont = runCatching { page.resources?.getFont(fontCosName) }.getOrNull()
                                currentFontName = currentFont?.name?.substringAfter('+')?.ifBlank { null }
                            }
                            if (fontSizeNum != null) currentFontSize = fontSizeNum.floatValue()
                        }
                        "TL" -> (operands.lastOrNull() as? COSNumber)?.let { textLeading = it.floatValue() }
                        "Tm" -> if (operands.size >= 6) {
                            val nums = operands.takeLast(6).mapNotNull { (it as? COSNumber)?.floatValue() }
                            if (nums.size == 6) {
                                val m = Matrix(nums[0], nums[1], nums[2], nums[3], nums[4], nums[5])
                                textMatrix = m
                                textLineMatrix = m.clone()
                            }
                        }
                        "Td", "TD" -> {
                            val tx = (operands.getOrNull(0) as? COSNumber)?.floatValue() ?: 0f
                            val ty = (operands.getOrNull(1) as? COSNumber)?.floatValue() ?: 0f
                            if (token.name == "TD") textLeading = -ty
                            textLineMatrix = Matrix.getTranslateInstance(tx, ty).multiply(textLineMatrix)
                            textMatrix = textLineMatrix.clone()
                        }
                        "T*" -> {
                            textLineMatrix = Matrix.getTranslateInstance(0f, -textLeading).multiply(textLineMatrix)
                            textMatrix = textLineMatrix.clone()
                        }
                        "Tj", "'", "\"" -> {
                            if (token.name == "'" || token.name == "\"") {
                                textLineMatrix = Matrix.getTranslateInstance(0f, -textLeading).multiply(textLineMatrix)
                                textMatrix = textLineMatrix.clone()
                            }
                            val cosStr = operands.lastOrNull() as? COSString
                            val fn = currentFontName
                            val render = textMatrix.multiply(ctm)
                            val w = if (cosStr != null) estimateWidth(cosStr, render.scalingFactorX) else 0f
                            val h = kotlin.math.abs(currentFontSize * render.scalingFactorY).coerceAtLeast(6f)
                            if (fn != null && w > 0f) {
                                spans.add(FontSpan(PDRectangle(render.translateX, render.translateY - h * 0.2f, w, h), fn))
                            }
                            if (w > 0f) {
                                textMatrix = Matrix.getTranslateInstance(
                                    w / kotlin.math.abs(ctm.scalingFactorX).coerceAtLeast(0.01f),
                                    0f
                                ).multiply(textMatrix)
                            }
                        }
                        "TJ" -> {
                            val arr = operands.lastOrNull() as? COSArray
                            val fn = currentFontName
                            if (arr != null) {
                                val render = textMatrix.multiply(ctm)
                                val scaleX = kotlin.math.abs(render.scalingFactorX).coerceAtLeast(0.01f)
                                val h = kotlin.math.abs(currentFontSize * render.scalingFactorY).coerceAtLeast(6f)
                                var cursorX = 0f
                                for (el in arr) {
                                    when (el) {
                                        is COSNumber -> cursorX -= (el.floatValue() / 1000f) * currentFontSize * scaleX
                                        is COSString -> cursorX += estimateWidth(el, render.scalingFactorX)
                                    }
                                }
                                if (fn != null && cursorX > 0f) {
                                    spans.add(FontSpan(PDRectangle(render.translateX, render.translateY - h * 0.2f, cursorX, h), fn))
                                }
                                if (cursorX != 0f) {
                                    textMatrix = Matrix.getTranslateInstance(
                                        cursorX / kotlin.math.abs(ctm.scalingFactorX).coerceAtLeast(0.01f),
                                        0f
                                    ).multiply(textMatrix)
                                }
                            }
                        }
                    }
                    operands.clear()
                }

                lines.map { line ->
                    val b = line.box
                    val lineRect = PDRectangle(
                        mediaBox.lowerLeftX + mediaBox.width * b.left.coerceIn(0f, 1f),
                        mediaBox.lowerLeftY + mediaBox.height * (1f - b.top - b.height).coerceIn(0f, 1f),
                        mediaBox.width * b.width.coerceIn(0.01f, 1f),
                        mediaBox.height * b.height.coerceIn(0.01f, 1f)
                    )
                    val matched = spans
                        .filter { rectsOverlap(it.rect, lineRect) }
                        .groupingBy { it.fontName }
                        .eachCount()
                        .maxByOrNull { it.value }
                        ?.key

                    if (matched == null) {
                        line.copy(
                            rawFontName = null,
                            fontFamily = PdfFontFamily.SANS,
                            isBold = false,
                            isItalic = false,
                            isFontApplicable = false
                        )
                    } else {
                        val (family, bold, italic, applicable) = classifyPdfFont(matched)
                        line.copy(
                            rawFontName = matched,
                            fontFamily = family,
                            isBold = bold,
                            isItalic = italic,
                            isFontApplicable = applicable
                        )
                    }
                }
            }
        }.getOrDefault(lines)
    }

    private data class FontClassification(
        val family: PdfFontFamily,
        val isBold: Boolean,
        val isItalic: Boolean,
        val isApplicable: Boolean
    )

    private fun classifyPdfFont(rawName: String): FontClassification {
        val lower = rawName.lowercase()
        val isBold = listOf("bold", "black", "heavy", "semibold", "demi", "extrabold").any { it in lower }
        val isItalic = listOf("italic", "oblique", "slant").any { it in lower }

        // Known non-mappable / decorative / symbol fonts → guard as not directly applicable
        val isUnsupported = listOf(
            "wingding", "webding", "symbol", "dingbat", "zapf",
            "script", "brush", "hand", "comic", "emoji", "math",
            "notosansjp", "notosanskr", "notosanssc", "notosanstc",
            "cidfont", "msmincho", "msgothic", "simsun", "malgun"
        ).any { it in lower }

        return when {
            isUnsupported -> FontClassification(PdfFontFamily.SANS, isBold, isItalic, isApplicable = false)
            listOf("courier", "mono", "consola", "menlo", "monaco", "fira", "inconsolata", "sourcecode").any { it in lower } ->
                FontClassification(PdfFontFamily.MONO, isBold, isItalic, isApplicable = true)
            listOf("times", "serif", "georgia", "garamond", "cambria", "palatino", "bookantiqua", "baskerville", "charter", "merriweather", "lora").any { it in lower } ->
                FontClassification(PdfFontFamily.SERIF, isBold, isItalic, isApplicable = true)
            listOf("helvetica", "arial", "sans", "calibri", "roboto", "inter", "verdana", "tahoma", "segoe", "lato", "nunito", "opensans", "dejavusans", "liberation", "futura", "avenir").any { it in lower } ->
                FontClassification(PdfFontFamily.SANS, isBold, isItalic, isApplicable = true)
            else -> FontClassification(PdfFontFamily.SANS, isBold, isItalic, isApplicable = false)
        }
    }

    private fun resolveStandardFont(family: PdfFontFamily, bold: Boolean, italic: Boolean): PDType1Font =
        when (family) {
            PdfFontFamily.SOURCE, PdfFontFamily.SANS -> when {
                bold && italic -> PDType1Font.HELVETICA_BOLD_OBLIQUE
                bold -> PDType1Font.HELVETICA_BOLD
                italic -> PDType1Font.HELVETICA_OBLIQUE
                else -> PDType1Font.HELVETICA
            }
            PdfFontFamily.SERIF -> when {
                bold && italic -> PDType1Font.TIMES_BOLD_ITALIC
                bold -> PDType1Font.TIMES_BOLD
                italic -> PDType1Font.TIMES_ITALIC
                else -> PDType1Font.TIMES_ROMAN
            }
            PdfFontFamily.MONO -> when {
                bold && italic -> PDType1Font.COURIER_BOLD_OBLIQUE
                bold -> PDType1Font.COURIER_BOLD
                italic -> PDType1Font.COURIER_OBLIQUE
                else -> PDType1Font.COURIER
            }
        }

    private fun findPageFontByName(page: PDPage, targetCleanName: String): PDFont? {
        val resources = page.resources ?: return null
        val names = resources.fontNames ?: return null
        for (cosName in names) {
            val font = runCatching { resources.getFont(cosName) }.getOrNull() ?: continue
            val clean = font.name?.substringAfter('+')
            if (clean == targetCleanName) return font
        }
        return null
    }

    fun applyTextEdits(
        inputFile: File,
        edits: List<TextLineEdit>,
        outputFile: File
    ): Int {
        if (edits.isEmpty()) {
            inputFile.copyTo(outputFile, overwrite = true)
            return 0
        }
        val byPage = edits.groupBy { it.pageIndex }
        PDDocument.load(inputFile, pdfMemorySetting()).use { doc ->
            var applied = 0
            for ((pageIndex, pageEdits) in byPage) {
                if (pageIndex !in 0 until doc.numberOfPages) continue
                val page = doc.getPage(pageIndex)
                val mediaBox = page.mediaBox ?: PDRectangle.A4

                // First remove the original text/image content underneath each edited line
                val rects = pageEdits.map { edit ->
                    val b = edit.box
                    val w = mediaBox.width * b.width.coerceIn(0.01f, 1f)
                    val h = mediaBox.height * b.height.coerceIn(0.01f, 1f)
                    val x = mediaBox.lowerLeftX + mediaBox.width * b.left.coerceIn(0f, 1f)
                    val y = mediaBox.lowerLeftY + mediaBox.height * (1f - b.top - b.height).coerceIn(0f, 1f)
                    edit to PDRectangle(x, y, w, h)
                }

                stripTextInRects(doc, page, rects.map { it.second })

                // Draw optional background patch + styled replacement text preserving the rest of the page
                PDPageContentStream(
                    doc,
                    page,
                    PDPageContentStream.AppendMode.APPEND,
                    true,
                    true
                ).use { cs ->
                    for ((edit, rect) in rects) {
                        val bg = edit.bgColorArgb
                        if (bg != null) {
                            val padX = 1.5f
                            val padY = 1.0f
                            val br = ((bg shr 16) and 0xFF) / 255f
                            val bgG = ((bg shr 8) and 0xFF) / 255f
                            val bb = (bg and 0xFF) / 255f
                            cs.setNonStrokingColor(br, bgG, bb)
                            cs.addRect(
                                rect.lowerLeftX - padX,
                                rect.lowerLeftY - padY,
                                rect.width + padX * 2f,
                                rect.height + padY * 2f
                            )
                            cs.fill()
                        }

                        val safeText = foldWinAnsi(edit.newText)
                        if (safeText.isNotBlank()) {
                            val sourceFont: PDFont? = if (
                                edit.fontFamily == PdfFontFamily.SOURCE && edit.sourceFontName != null
                            ) {
                                findPageFontByName(page, edit.sourceFontName)?.takeIf { f ->
                                    runCatching { f.encode(safeText) }.isSuccess
                                }
                            } else {
                                null
                            }
                            val font: PDFont = sourceFont ?: runCatching {
                                resolveStandardFont(edit.fallbackFontFamily, edit.isBold, edit.isItalic)
                            }.getOrElse { PDType1Font.HELVETICA }
                            val baseSize = (rect.height * 0.78f).coerceIn(5f, 72f)
                            var fontSize = (baseSize * edit.fontSizeScale.coerceIn(0.5f, 2.0f)).coerceIn(4f, 96f)
                            val rawW = runCatching { font.getStringWidth(safeText) / 1000f * fontSize }.getOrDefault(0f)
                            val maxAllowedW = (mediaBox.upperRightX - rect.lowerLeftX - 8f).coerceAtLeast(rect.width)
                            if (rawW > maxAllowedW && rawW > 0f) {
                                fontSize = (fontSize * (maxAllowedW / rawW)).coerceAtLeast(4f)
                            }
                            val baselineY = rect.lowerLeftY + (rect.height - fontSize * 0.72f) * 0.5f
                            val fg = edit.textColorArgb
                            val tr = ((fg shr 16) and 0xFF) / 255f
                            val tg = ((fg shr 8) and 0xFF) / 255f
                            val tb = (fg and 0xFF) / 255f
                            cs.setNonStrokingColor(tr, tg, tb)
                            cs.beginText()
                            cs.setFont(font, fontSize)
                            cs.newLineAtOffset(rect.lowerLeftX, baselineY)
                            cs.showText(safeText)
                            cs.endText()
                        }
                        applied++
                    }
                }
            }
            doc.save(outputFile)
            return applied
        }
    }

    private fun foldWinAnsi(text: String): String {
        val sb = StringBuilder(text.length)
        for (ch in text) {
            when (ch) {
                '\u2018', '\u2019', '\u201A', '\u201B', '\u2032' -> sb.append('\'')
                '\u201C', '\u201D', '\u201E', '\u2033' -> sb.append('"')
                '\u2013', '\u2014', '\u2212' -> sb.append('-')
                '\u00A0', '\u202F', '\u2007', '\u2009' -> sb.append(' ')
                '\u2026' -> sb.append("...")
                '\uFB01' -> sb.append("fi")
                '\uFB02' -> sb.append("fl")
                '\u200B', '\u2060', '\u00AD' -> Unit
                else -> if (ch.code in 0x20..0x7E || ch.code in 0xA1..0xFF) sb.append(ch) else sb.append(' ')
            }
        }
        return sb.toString()
    }

    fun editTextFindReplace(
        inputFile: File,
        findText: String,
        replaceText: String,
        outputFile: File
    ): Int {
        require(findText.isNotEmpty()) { "Search text cannot be empty" }
        var matchCount = 0
        PDDocument.load(inputFile, pdfMemorySetting()).use { doc ->
            val stripper = PDFTextStripper()
            val fullText = stripper.getText(doc)
            matchCount = Regex.escape(findText).toRegex().findAll(fullText).count()

            // Rebuild clean pages with replaced text when matches exist, preserving page count
            if (matchCount > 0) {
                PDDocument().use { outDoc ->
                    val font = PDType1Font.HELVETICA
                    for (i in 1..doc.numberOfPages) {
                        stripper.startPage = i
                        stripper.endPage = i
                        val pageText = stripper.getText(doc).replace(findText, replaceText)
                        val page = com.tom_roush.pdfbox.pdmodel.PDPage(PDRectangle.A4)
                        outDoc.addPage(page)
                        writeWrappedText(outDoc, page, pageText, font, 11f)
                    }
                    outDoc.save(outputFile)
                }
            } else {
                doc.save(outputFile)
            }
        }
        return matchCount
    }

    data class PdfMetadataInfo(
        val title: String = "",
        val author: String = "",
        val subject: String = "",
        val keywords: String = "",
        val creator: String = "",
        val producer: String = ""
    )

    fun readMetadata(inputFile: File): PdfMetadataInfo {
        PDDocument.load(inputFile, pdfMemorySetting()).use { doc ->
            val info = doc.documentInformation
            return PdfMetadataInfo(
                title = info.title.orEmpty(),
                author = info.author.orEmpty(),
                subject = info.subject.orEmpty(),
                keywords = info.keywords.orEmpty(),
                creator = info.creator.orEmpty(),
                producer = info.producer.orEmpty()
            )
        }
    }

    fun editMetadata(
        inputFile: File,
        title: String,
        author: String,
        subject: String,
        keywords: String,
        creator: String,
        producer: String,
        clearAll: Boolean,
        outputFile: File
    ) {
        PDDocument.load(inputFile, pdfMemorySetting()).use { doc ->
            if (clearAll) {
                val emptyInfo = com.tom_roush.pdfbox.pdmodel.PDDocumentInformation()
                doc.documentInformation = emptyInfo
                // Clear XMP metadata stream as well so no hidden author/title/dates remain
                runCatching { doc.documentCatalog.metadata = null }
            } else {
                val info = doc.documentInformation
                info.title = title.ifBlank { null }
                info.author = author.ifBlank { null }
                info.subject = subject.ifBlank { null }
                info.keywords = keywords.ifBlank { null }
                info.creator = creator.ifBlank { null }
                info.producer = producer.ifBlank { null }
                doc.documentInformation = info
                // Remove stale XMP stream so viewers display the updated Info dictionary fields
                runCatching { doc.documentCatalog.metadata = null }
            }
            doc.save(outputFile)
        }
    }

    private fun removeWhiteBackground(src: Bitmap): Bitmap {
        val copy = src.copy(Bitmap.Config.ARGB_8888, true)
        val w = copy.width
        val h = copy.height
        val pixels = IntArray(w * h)
        copy.getPixels(pixels, 0, w, 0, 0, w, h)
        for (i in pixels.indices) {
            val c = pixels[i]
            val r = Color.red(c)
            val g = Color.green(c)
            val b = Color.blue(c)
            if (r > 235 && g > 235 && b > 235) {
                pixels[i] = Color.TRANSPARENT
            }
        }
        copy.setPixels(pixels, 0, w, 0, 0, w, h)
        return copy
    }

    private fun writeWrappedText(
        doc: PDDocument,
        page: com.tom_roush.pdfbox.pdmodel.PDPage,
        text: String,
        font: PDType1Font,
        fontSize: Float
    ) {
        val margin = 48f
        val maxWidth = page.mediaBox.width - margin * 2
        var y = page.mediaBox.height - margin
        PDPageContentStream(doc, page).use { cs ->
            cs.beginText()
            cs.setFont(font, fontSize)
            cs.newLineAtOffset(margin, y)
            for (rawLine in text.lines()) {
                val safeLine = rawLine.replace(Regex("[^\\x20-\\x7E]"), " ")
                val words = safeLine.split(" ")
                var current = StringBuilder()
                for (word in words) {
                    val candidate = if (current.isEmpty()) word else "$current $word"
                    val width = runCatching { font.getStringWidth(candidate) / 1000f * fontSize }.getOrDefault(0f)
                    if (width > maxWidth && current.isNotEmpty()) {
                        if (y > margin) {
                            cs.showText(current.toString())
                            cs.newLineAtOffset(0f, -15f)
                            y -= 15f
                        }
                        current = StringBuilder(word)
                    } else {
                        current = StringBuilder(candidate)
                    }
                }
                if (y > margin) {
                    cs.showText(current.toString())
                    cs.newLineAtOffset(0f, -15f)
                    y -= 15f
                }
            }
            cs.endText()
        }
    }
}
