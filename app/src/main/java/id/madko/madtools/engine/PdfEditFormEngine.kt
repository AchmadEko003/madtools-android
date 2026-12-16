package id.madko.madtools.engine

import android.graphics.Bitmap
import android.graphics.Color
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationWidget
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDAcroForm
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDTextField
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.util.Matrix
import java.io.File
import kotlin.math.PI

class PdfEditFormEngine {

    fun signPdf(
        inputFile: File,
        signatureBitmap: Bitmap,
        pageIndex: Int,
        box: NormalizedBox,
        outputFile: File
    ) {
        val cleanSig = removeWhiteBackground(signatureBitmap)
        PDDocument.load(inputFile).use { doc ->
            val idx = pageIndex.coerceIn(0, doc.numberOfPages - 1)
            val page = doc.getPage(idx)
            val mediaBox = page.mediaBox ?: PDRectangle.A4
            val pdSig = LosslessFactory.createFromImage(doc, cleanSig)

            val drawW = mediaBox.width * box.width.coerceIn(0.05f, 0.9f)
            val drawH = mediaBox.height * box.height.coerceIn(0.03f, 0.5f)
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
                cs.drawImage(pdSig, drawX, drawY, drawW, drawH)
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
        opacity: Float,
        rotationDegrees: Float,
        box: NormalizedBox,
        outputFile: File
    ) {
        val label = text.ifBlank { "CONFIDENTIAL" }
        val rad = (-rotationDegrees.toDouble() * PI / 180.0).toFloat()
        PDDocument.load(inputFile).use { doc ->
            val font = PDType1Font.HELVETICA_BOLD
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
                val drawW = mediaBox.width * box.width.coerceIn(0.08f, 0.95f)
                val drawH = mediaBox.height * box.height.coerceIn(0.05f, 0.95f)
                val drawX = mediaBox.lowerLeftX + mediaBox.width * box.left.coerceIn(0f, 1f - box.width)
                val drawY = mediaBox.lowerLeftY + mediaBox.height * (1f - box.top - box.height).coerceIn(0f, 1f)
                val cx = drawX + drawW / 2f
                val cy = drawY + drawH / 2f

                PDPageContentStream(
                    doc,
                    page,
                    PDPageContentStream.AppendMode.APPEND,
                    true,
                    true
                ).use { cs ->
                    cs.saveGraphicsState()
                    cs.setGraphicsStateParameters(gs)
                    if (pdWatermarkImg != null) {
                        cs.transform(Matrix.getTranslateInstance(cx, cy))
                        cs.transform(Matrix.getRotateInstance(rad.toDouble(), 0f, 0f))
                        cs.drawImage(pdWatermarkImg, -drawW / 2f, -drawH / 2f, drawW, drawH)
                    } else {
                        val baseWidth = font.getStringWidth(label) / 1000f * 36f
                        val fontSize = if (baseWidth > drawW && baseWidth > 0f) {
                            (36f * (drawW / baseWidth)).coerceIn(10f, 72f)
                        } else {
                            36f
                        }
                        val textW = font.getStringWidth(label) / 1000f * fontSize
                        val textH = fontSize * 0.72f
                        cs.setNonStrokingColor(120, 120, 120)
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

            PDPageContentStream(
                doc,
                page,
                PDPageContentStream.AppendMode.APPEND,
                true,
                true
            ).use { cs ->
                cs.setNonStrokingColor(0, 0, 0)
                cs.addRect(rectX, rectY, rectW, rectH)
                cs.fill()
            }
            doc.save(outputFile)
        }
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
