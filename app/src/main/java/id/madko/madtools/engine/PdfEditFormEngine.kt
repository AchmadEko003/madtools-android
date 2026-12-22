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
        PDDocument.load(inputFile).use { doc ->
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
        PDDocument.load(inputFile).use { doc ->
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
        PDDocument.load(inputFile).use { doc ->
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
            val horiz = xEnd > redactRect.lowerLeftX && x < redactRect.upperRightX
            val vert = yMax > redactRect.lowerLeftY && yMin < redactRect.upperRightY
            return horiz && vert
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
                        val fullyContained = imgRect.lowerLeftX >= redactRect.lowerLeftX - 1f &&
                            imgRect.upperRightX <= redactRect.upperRightX + 1f &&
                            imgRect.lowerLeftY >= redactRect.lowerLeftY - 1f &&
                            imgRect.upperRightY <= redactRect.upperRightY + 1f
                        if (fullyContained) {
                            // Image is completely inside the redaction box: remove it entirely
                        } else if (rectsOverlap(imgRect, redactRect)) {
                            // Image only partially overlaps (e.g. full-page scanned image):
                            // permanently overwrite only the pixels inside the redaction box with white
                            val replacedName = runCatching {
                                val src = xObj.image ?: return@runCatching null
                                val mutable = src.copy(Bitmap.Config.ARGB_8888, true)
                                val leftPx = (((redactRect.lowerLeftX - minX) / imgW) * mutable.width)
                                    .toInt().coerceIn(0, mutable.width)
                                val rightPx = (((redactRect.upperRightX - minX) / imgW) * mutable.width)
                                    .toInt().coerceIn(0, mutable.width)
                                val topPx = (((maxY - redactRect.upperRightY) / imgH) * mutable.height)
                                    .toInt().coerceIn(0, mutable.height)
                                val bottomPx = (((maxY - redactRect.lowerLeftY) / imgH) * mutable.height)
                                    .toInt().coerceIn(0, mutable.height)
                                if (rightPx > leftPx && bottomPx > topPx) {
                                    val canvas = Canvas(mutable)
                                    val erasePaint = Paint().apply {
                                        color = Color.WHITE
                                        style = Paint.Style.FILL
                                    }
                                    canvas.drawRect(
                                        leftPx.toFloat(),
                                        topPx.toFloat(),
                                        rightPx.toFloat(),
                                        bottomPx.toFloat(),
                                        erasePaint
                                    )
                                }
                                val newImg = LosslessFactory.createFromImage(doc, mutable)
                                mutable.recycle()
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
        PDDocument.load(inputFile).use { doc ->
            val acroForm = doc.documentCatalog.acroForm ?: return emptyMap()
            return acroForm.fields.associate { field ->
                field.fullyQualifiedName to (field.valueAsString ?: "")
            }
        }
    }

    fun fillForm(
        inputFile: File,
        fieldValues: Map<String, String>,
        outputFile: File
    ): Int {
        var updated = 0
        PDDocument.load(inputFile).use { doc ->
            val acroForm = doc.documentCatalog.acroForm
            if (acroForm != null) {
                for ((name, value) in fieldValues) {
                    val field = acroForm.getField(name)
                    if (field != null) {
                        field.setValue(value)
                        updated++
                    }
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
        outputFile: File
    ) {
        val cleanName = fieldName.ifBlank { "field_${System.currentTimeMillis() % 1000}" }
        PDDocument.load(inputFile).use { doc ->
            val catalog = doc.documentCatalog
            val acroForm = catalog.acroForm ?: PDAcroForm(doc).also { catalog.acroForm = it }
            val idx = pageIndex.coerceIn(0, doc.numberOfPages - 1)
            val page = doc.getPage(idx)
            val mediaBox = page.mediaBox ?: PDRectangle.A4

            val rectW = mediaBox.width * box.width.coerceIn(0.1f, 0.9f)
            val rectH = mediaBox.height * box.height.coerceIn(0.04f, 0.25f)
            val rectX = mediaBox.lowerLeftX + mediaBox.width * box.left.coerceIn(0f, 1f)
            val rectY = mediaBox.lowerLeftY + mediaBox.height * (1f - box.top - box.height).coerceIn(0f, 1f)

            val textField = PDTextField(acroForm).apply {
                partialName = cleanName
                defaultAppearance = "/Helv 12 Tf 0 g"
            }
            acroForm.fields.add(textField)

            val widget: PDAnnotationWidget = textField.widgets.first()
            widget.rectangle = PDRectangle(rectX, rectY, rectW, rectH)
            widget.page = page
            page.annotations.add(widget)

            doc.save(outputFile)
        }
    }

    fun editTextFindReplace(
        inputFile: File,
        findText: String,
        replaceText: String,
        outputFile: File
    ): Int {
        require(findText.isNotEmpty()) { "Search text cannot be empty" }
        var matchCount = 0
        PDDocument.load(inputFile).use { doc ->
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

    fun editMetadata(
        inputFile: File,
        title: String,
        author: String,
        subject: String,
        clearAll: Boolean,
        outputFile: File
    ) {
        PDDocument.load(inputFile).use { doc ->
            val info = doc.documentInformation
            if (clearAll) {
                info.title = ""
                info.author = ""
                info.subject = ""
                info.keywords = ""
                info.creator = ""
                info.producer = ""
            } else {
                if (title.isNotBlank()) info.title = title
                if (author.isNotBlank()) info.author = author
                if (subject.isNotBlank()) info.subject = subject
            }
            doc.documentInformation = info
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
