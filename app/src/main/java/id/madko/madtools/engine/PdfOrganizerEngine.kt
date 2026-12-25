package id.madko.madtools.engine

import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility
import com.tom_roush.pdfbox.multipdf.Splitter
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject
import com.tom_roush.pdfbox.multipdf.LayerUtility
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class PdfOrganizerEngine {

    fun mergePdf(inputFiles: List<File>, outputFile: File) {
        require(inputFiles.isNotEmpty()) { "No PDF files provided" }
        val merger = PDFMergerUtility()
        merger.destinationFileName = outputFile.absolutePath
        inputFiles.forEach { merger.addSource(it) }
        merger.mergeDocuments(MemoryUsageSetting.setupTempFileOnly())
    }

    fun splitPdf(
        inputFile: File,
        selectedPages: List<Int>,
        everyNPages: Int,
        asZip: Boolean,
        outputFile: File,
        tempDir: File
    ): String {
        PDDocument.load(inputFile, pdfMemorySetting()).use { doc ->
            val total = doc.numberOfPages
            if (!asZip) {
                val pagesToKeep = if (selectedPages.isNotEmpty()) selectedPages else (0 until total).toList()
                PDDocument().use { outDoc ->
                    pagesToKeep.filter { it in 0 until total }.forEach { idx ->
                        outDoc.addPage(doc.getPage(idx))
                    }
                    outDoc.save(outputFile)
                }
                return "Split ${pagesToKeep.size} pages into 1 PDF"
            }

            val splitter = Splitter()
            splitter.setSplitAtPage(everyNPages.coerceAtLeast(1))
            val parts = splitter.split(doc)
            try {
                ZipOutputStream(FileOutputStream(outputFile)).use { zos ->
                    parts.forEachIndexed { index, partDoc ->
                        val tempPart = File(tempDir, "part_${index + 1}.pdf")
                        try {
                            partDoc.save(tempPart)
                            zos.putNextEntry(ZipEntry("part_${index + 1}.pdf"))
                            tempPart.inputStream().use { it.copyTo(zos) }
                            zos.closeEntry()
                        } finally {
                            tempPart.delete()
                            runCatching { partDoc.close() }
                        }
                    }
                }
            } finally {
                parts.forEach { runCatching { it.close() } }
            }
            return "Split into ${parts.size} PDFs inside ZIP"
        }
    }

    fun deletePages(inputFile: File, pagesToDelete: Set<Int>, outputFile: File): Int {
        PDDocument.load(inputFile, pdfMemorySetting()).use { doc ->
            val total = doc.numberOfPages
            val keep = (0 until total).filter { it !in pagesToDelete }
            require(keep.isNotEmpty()) { "Cannot delete all pages from PDF" }
            PDDocument().use { outDoc ->
                keep.forEach { outDoc.addPage(doc.getPage(it)) }
                outDoc.save(outputFile)
            }
            return keep.size
        }
    }

    fun extractPages(inputFile: File, pagesToExtract: List<Int>, outputFile: File): Int {
        PDDocument.load(inputFile, pdfMemorySetting()).use { doc ->
            val total = doc.numberOfPages
            val targets = pagesToExtract.filter { it in 0 until total }.distinct()
            require(targets.isNotEmpty()) { "Select at least one page to extract" }
            PDDocument().use { outDoc ->
                targets.forEach { outDoc.addPage(doc.getPage(it)) }
                outDoc.save(outputFile)
            }
            return targets.size
        }
    }

    fun reorderPages(inputFile: File, newOrder: List<Int>, outputFile: File) {
        PDDocument.load(inputFile, pdfMemorySetting()).use { doc ->
            val total = doc.numberOfPages
            val order = if (newOrder.isNotEmpty()) {
                newOrder.filter { it in 0 until total }
            } else {
                (0 until total).toList()
            }
            PDDocument().use { outDoc ->
                order.forEach { outDoc.addPage(doc.getPage(it)) }
                outDoc.save(outputFile)
            }
        }
    }

    fun rotatePdf(inputFile: File, rotations: Map<Int, Int>, outputFile: File) {
        PDDocument.load(inputFile, pdfMemorySetting()).use { doc ->
            for (i in 0 until doc.numberOfPages) {
                val delta = rotations[i] ?: 0
                if (delta != 0) {
                    val page = doc.getPage(i)
                    page.rotation = (page.rotation + delta) % 360
                }
            }
            doc.save(outputFile)
        }
    }

    fun addPageNumbers(
        inputFile: File,
        alignment: PageNumberAlignment,
        startNumber: Int,
        outputFile: File
    ) {
        PDDocument.load(inputFile, pdfMemorySetting()).use { doc ->
            val font = PDType1Font.HELVETICA
            val fontSize = 11f
            for (i in 0 until doc.numberOfPages) {
                val page = doc.getPage(i)
                val box = page.mediaBox ?: PDRectangle.A4
                val text = "${startNumber + i}"
                val textWidth = font.getStringWidth(text) / 1000f * fontSize
                val x = when (alignment) {
                    PageNumberAlignment.LEFT -> box.lowerLeftX + 36f
                    PageNumberAlignment.CENTER -> box.lowerLeftX + (box.width - textWidth) / 2f
                    PageNumberAlignment.RIGHT -> box.upperRightX - 36f - textWidth
                }
                val y = box.lowerLeftY + 24f

                PDPageContentStream(
                    doc,
                    page,
                    PDPageContentStream.AppendMode.APPEND,
                    true,
                    true
                ).use { cs ->
                    cs.beginText()
                    cs.setFont(font, fontSize)
                    cs.newLineAtOffset(x, y)
                    cs.showText(text)
                    cs.endText()
                }
            }
            doc.save(outputFile)
        }
    }

    fun applyPageLayout(inputFile: File, mode: LayoutMode, outputFile: File) {
        PDDocument.load(inputFile, pdfMemorySetting()).use { srcDoc ->
            when (mode) {
                LayoutMode.CROP_MARGINS -> {
                    for (i in 0 until srcDoc.numberOfPages) {
                        val page = srcDoc.getPage(i)
                        val box = page.cropBox ?: page.mediaBox
                        val dx = box.width * 0.06f
                        val dy = box.height * 0.06f
                        page.cropBox = PDRectangle(
                            box.lowerLeftX + dx,
                            box.lowerLeftY + dy,
                            box.width - 2 * dx,
                            box.height - 2 * dy
                        )
                    }
                    srcDoc.save(outputFile)
                }

                LayoutMode.NORMALIZE_A4 -> {
                    PDDocument().use { outDoc ->
                        val layerUtil = LayerUtility(outDoc)
                        for (i in 0 until srcDoc.numberOfPages) {
                            val srcPage = srcDoc.getPage(i)
                            val a4Page = PDPage(PDRectangle.A4)
                            outDoc.addPage(a4Page)
                            val form: PDFormXObject = layerUtil.importPageAsForm(srcDoc, srcPage)
                            val srcBox = srcPage.mediaBox ?: PDRectangle.A4
                            val scale = minOf(
                                PDRectangle.A4.width / srcBox.width,
                                PDRectangle.A4.height / srcBox.height
                            )
                            val tx = (PDRectangle.A4.width - srcBox.width * scale) / 2f
                            val ty = (PDRectangle.A4.height - srcBox.height * scale) / 2f
                            PDPageContentStream(outDoc, a4Page).use { cs ->
                                cs.saveGraphicsState()
                                cs.transform(com.tom_roush.pdfbox.util.Matrix(scale, 0f, 0f, scale, tx, ty))
                                cs.drawForm(form)
                                cs.restoreGraphicsState()
                            }
                        }
                        outDoc.save(outputFile)
                    }
                }

                LayoutMode.NUP_2X1 -> {
                    PDDocument().use { outDoc ->
                        val layerUtil = LayerUtility(outDoc)
                        val sheetSize = PDRectangle(PDRectangle.A4.height, PDRectangle.A4.width) // Landscape A4
                        var i = 0
                        while (i < srcDoc.numberOfPages) {
                            val outPage = PDPage(sheetSize)
                            outDoc.addPage(outPage)
                            PDPageContentStream(outDoc, outPage).use { cs ->
                                for (slot in 0..1) {
                                    if (i + slot < srcDoc.numberOfPages) {
                                        val srcPage = srcDoc.getPage(i + slot)
                                        val form = layerUtil.importPageAsForm(srcDoc, srcPage)
                                        val srcBox = srcPage.mediaBox ?: PDRectangle.A4
                                        val halfWidth = sheetSize.width / 2f
                                        val scale = minOf(
                                            (halfWidth - 16f) / srcBox.width,
                                            (sheetSize.height - 16f) / srcBox.height
                                        )
                                        val tx = slot * halfWidth + (halfWidth - srcBox.width * scale) / 2f
                                        val ty = (sheetSize.height - srcBox.height * scale) / 2f
                                        cs.saveGraphicsState()
                                        cs.transform(com.tom_roush.pdfbox.util.Matrix(scale, 0f, 0f, scale, tx, ty))
                                        cs.drawForm(form)
                                        cs.restoreGraphicsState()
                                    }
                                }
                            }
                            i += 2
                        }
                        outDoc.save(outputFile)
                    }
                }

                LayoutMode.SPLIT_HALF -> {
                    PDDocument().use { outDoc ->
                        val layerUtil = LayerUtility(outDoc)
                        for (i in 0 until srcDoc.numberOfPages) {
                            val srcPage = srcDoc.getPage(i)
                            val box = srcPage.mediaBox ?: PDRectangle.A4
                            val halfWidth = box.width / 2f
                            for (half in 0..1) {
                                val outPage = PDPage(PDRectangle(halfWidth, box.height))
                                outDoc.addPage(outPage)
                                val form = layerUtil.importPageAsForm(srcDoc, srcPage)
                                PDPageContentStream(outDoc, outPage).use { cs ->
                                    cs.saveGraphicsState()
                                    val offsetX = if (half == 0) 0f else -halfWidth
                                    cs.transform(com.tom_roush.pdfbox.util.Matrix(1f, 0f, 0f, 1f, offsetX, 0f))
                                    cs.drawForm(form)
                                    cs.restoreGraphicsState()
                                }
                            }
                        }
                        outDoc.save(outputFile)
                    }
                }
            }
        }
    }
}
