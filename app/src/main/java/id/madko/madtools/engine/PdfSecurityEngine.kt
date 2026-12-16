package id.madko.madtools.engine

import android.graphics.Bitmap
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

class PdfSecurityEngine {

    fun compressPdf(
        inputFile: File,
        preset: CompressPreset,
        outputFile: File
    ): Pair<Long, Long> {
        val originalSize = inputFile.length()
        PDDocument.load(inputFile).use { doc ->
            val maxDim = when (preset) {
                CompressPreset.LIGHT -> 900
                CompressPreset.BALANCED -> 1400
                CompressPreset.PRINT_HD -> 2200
            }
            val quality = preset.jpegQuality / 100f

            for (i in 0 until doc.numberOfPages) {
                val page = doc.getPage(i)
                val resources = page.resources ?: continue
                for (name in resources.xObjectNames) {
                    val xObj = runCatching { resources.getXObject(name) }.getOrNull()
                    if (xObj is PDImageXObject) {
                        val bmp = runCatching { xObj.image }.getOrNull() ?: continue
                        val scaled = downscaleIfNeeded(bmp, maxDim)
                        val compressed = JPEGFactory.createFromImage(doc, scaled, quality)
                        resources.put(name, compressed)
                        if (scaled !== bmp) scaled.recycle()
                        bmp.recycle()
                    }
                }
            }
            doc.save(outputFile)
        }
        return originalSize to outputFile.length()
    }

    fun protectPdf(inputFile: File, password: String, outputFile: File) {
        require(password.isNotBlank()) { "Password cannot be empty" }
        PDDocument.load(inputFile).use { doc ->
            val ap = AccessPermission()
            val policy = StandardProtectionPolicy(password, password, ap).apply {
                encryptionKeyLength = 256
                permissions = ap
            }
            doc.protect(policy)
            doc.save(outputFile)
        }
    }

    fun unlockPdf(inputFile: File, password: String, outputFile: File) {
        PDDocument.load(inputFile, password).use { doc ->
            doc.isAllSecurityToBeRemoved = true
            doc.save(outputFile)
        }
    }

    fun repairPdf(inputFile: File, outputFile: File): Int {
        PDDocument.load(inputFile).use { doc ->
            val pages = doc.numberOfPages
            doc.save(outputFile)
            return pages
        }
    }

    fun comparePdf(fileA: File, fileB: File): String {
        val pagesA: List<String>
        val pagesB: List<String>

        PDDocument.load(fileA).use { docA ->
            pagesA = extractPagesText(docA)
        }
        PDDocument.load(fileB).use { docB ->
            pagesB = extractPagesText(docB)
        }

        val maxPages = max(pagesA.size, pagesB.size)
        val sb = StringBuilder()
        sb.appendLine("Document A: ${fileA.name} (${pagesA.size} pages)")
        sb.appendLine("Document B: ${fileB.name} (${pagesB.size} pages)")
        sb.appendLine()

        var diffCount = 0
        for (i in 0 until maxPages) {
            val textA = pagesA.getOrNull(i)?.trim().orEmpty()
            val textB = pagesB.getOrNull(i)?.trim().orEmpty()
            if (textA != textB) {
                diffCount++
                sb.appendLine("--- Page ${i + 1} differs ---")
                val linesA = textA.lines().toSet()
                val linesB = textB.lines().toSet()
                val removed = (linesA - linesB).take(4)
                val added = (linesB - linesA).take(4)
                removed.forEach { if (it.isNotBlank()) sb.appendLine("- $it") }
                added.forEach { if (it.isNotBlank()) sb.appendLine("+ $it") }
                sb.appendLine()
            }
        }
        if (diffCount == 0) {
            sb.appendLine("No text differences detected across $maxPages pages.")
        } else {
            sb.appendLine("Total pages with text differences: $diffCount / $maxPages")
        }
        return sb.toString()
    }

    private fun extractPagesText(doc: PDDocument): List<String> {
        val stripper = PDFTextStripper()
        return (1..doc.numberOfPages).map { p ->
            stripper.startPage = p
            stripper.endPage = p
            runCatching { stripper.getText(doc) }.getOrDefault("")
        }
    }

    private fun downscaleIfNeeded(bitmap: Bitmap, maxDim: Int): Bitmap {
        val maxSide = max(bitmap.width, bitmap.height)
        if (maxSide <= maxDim) return bitmap
        val ratio = maxDim.toFloat() / maxSide.toFloat()
        val w = max(1, (bitmap.width * ratio).roundToInt())
        val h = max(1, (bitmap.height * ratio).roundToInt())
        return Bitmap.createScaledBitmap(bitmap, w, h, true)
    }
}
