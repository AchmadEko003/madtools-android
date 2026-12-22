package id.madko.madtools.engine

import android.graphics.Bitmap
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSStream
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

class PdfSecurityEngine {

    data class RepairResult(
        val pagesRecovered: Int,
        val summary: String
    )

    fun compressPdf(
        inputFile: File,
        preset: CompressPreset,
        outputFile: File
    ): Pair<Long, Long> {
        val originalSize = inputFile.length()
        PDDocument.load(inputFile, MemoryUsageSetting.setupTempFileOnly()).use { doc ->
            val maxDim = when (preset) {
                CompressPreset.LIGHT -> 900
                CompressPreset.BALANCED -> 1400
                CompressPreset.PRINT_HD -> 2200
            }
            val quality = preset.jpegQuality / 100f
            val qualityInt = preset.jpegQuality.coerceIn(20, 95)

            // Deduplicate shared XObjects across pages & nested forms
            val imageCache = HashMap<COSStream, PDImageXObject?>()
            val visitedForms = HashSet<COSStream>()

            fun compressResources(resources: PDResources?) {
                if (resources == null) return
                val names = runCatching { resources.xObjectNames.toList() }.getOrDefault(emptyList())
                for (name in names) {
                    val xObj = runCatching { resources.getXObject(name) }.getOrNull() ?: continue
                    when (xObj) {
                        is PDFormXObject -> {
                            val key = xObj.cosObject
                            if (visitedForms.add(key)) {
                                compressResources(xObj.resources)
                            }
                        }
                        is PDImageXObject -> {
                            val key = xObj.cosObject
                            if (imageCache.containsKey(key)) {
                                imageCache[key]?.let { reused -> resources.put(name, reused) }
                                continue
                            }

                            // Preserve transparency/alpha masks so logos/stamps never turn black
                            val hasMask = runCatching {
                                xObj.softMask != null || xObj.cosObject.containsKey(COSName.MASK)
                            }.getOrDefault(false)
                            if (hasMask) {
                                imageCache[key] = null
                                continue
                            }

                            val origStreamLen = runCatching {
                                xObj.cosObject.length
                            }.getOrDefault(0L)

                            val bmp = runCatching { xObj.image }.getOrNull()
                            if (bmp == null || bmp.isRecycled) {
                                imageCache[key] = null
                                continue
                            }
                            if (bmp.hasAlpha()) {
                                imageCache[key] = null
                                continue
                            }

                            val scaled = downscaleIfNeeded(bmp, maxDim)
                            val jpegBytes = ByteArrayOutputStream().use { baos ->
                                scaled.compress(Bitmap.CompressFormat.JPEG, qualityInt, baos)
                                baos.toByteArray()
                            }

                            val isSmaller = origStreamLen <= 0L || jpegBytes.size.toLong() < origStreamLen
                            val replacement = if (isSmaller) {
                                runCatching {
                                    JPEGFactory.createFromImage(doc, scaled, quality)
                                }.getOrNull()
                            } else {
                                null
                            }

                            if (scaled !== bmp) scaled.recycle()
                            imageCache[key] = replacement
                            if (replacement != null) {
                                resources.put(name, replacement)
                            }
                        }
                    }
                }
            }

            for (i in 0 until doc.numberOfPages) {
                compressResources(doc.getPage(i).resources)
            }
            doc.save(outputFile)
        }

        // Never return a file larger than the original
        if (outputFile.length() >= originalSize && originalSize > 0L) {
            inputFile.copyTo(outputFile, overwrite = true)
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

    fun repairPdf(inputFile: File, outputFile: File): RepairResult {
        // 1. Standard lenient reload & xref rebuild
        val directResult = runCatching {
            PDDocument.load(inputFile, MemoryUsageSetting.setupTempFileOnly()).use { doc ->
                val pages = doc.numberOfPages
                doc.save(outputFile)
                RepairResult(pages, "Rebuilt xref table ($pages pages)")
            }
        }.getOrNull()
        if (directResult != null) return directResult

        // 2. Patch leading garbage before %PDF- and/or missing %%EOF marker, then reload
        val patchedTemp = File.createTempFile("madtools_repair_", ".pdf", outputFile.parentFile)
        try {
            val raw = inputFile.readBytes()
            val headerIdx = findPdfHeaderOffset(raw)
            val needsEof = !hasEofMarker(raw)
            val patched = if (headerIdx > 0 || needsEof) {
                val sliced = if (headerIdx > 0) raw.copyOfRange(headerIdx, raw.size) else raw
                if (needsEof) {
                    sliced + "\n%%EOF\n".toByteArray(Charsets.US_ASCII)
                } else {
                    sliced
                }
            } else {
                raw
            }
            patchedTemp.writeBytes(patched)

            // 2a. Try direct save of patched file
            val patchedDirect = runCatching {
                PDDocument.load(patchedTemp, MemoryUsageSetting.setupTempFileOnly()).use { doc ->
                    val pages = doc.numberOfPages
                    doc.save(outputFile)
                    val notes = buildList {
                        if (headerIdx > 0) add("trimmed corrupted header")
                        if (needsEof) add("restored EOF")
                        add("rebuilt xref")
                    }.joinToString(", ")
                    RepairResult(pages, "${notes.replaceFirstChar { it.uppercase() }} ($pages pages)")
                }
            }.getOrNull()
            if (patchedDirect != null) return patchedDirect

            // 2b. Page-by-page salvage into a brand-new clean PDDocument
            return PDDocument.load(patchedTemp, MemoryUsageSetting.setupTempFileOnly()).use { src ->
                PDDocument().use { outDoc ->
                    var salvaged = 0
                    for (i in 0 until src.numberOfPages) {
                        val imported = runCatching {
                            outDoc.importPage(src.getPage(i))
                            true
                        }.getOrDefault(false)
                        if (imported) salvaged++
                    }
                    require(salvaged > 0) { "No readable pages could be recovered from this PDF" }
                    outDoc.save(outputFile)
                    RepairResult(salvaged, "Salvaged $salvaged of ${src.numberOfPages} readable page(s)")
                }
            }
        } finally {
            patchedTemp.delete()
        }
    }

    private fun findPdfHeaderOffset(bytes: ByteArray): Int {
        val marker = "%PDF-".toByteArray(Charsets.US_ASCII)
        outer@ for (i in 0..bytes.size - marker.size) {
            for (j in marker.indices) {
                if (bytes[i + j] != marker[j]) continue@outer
            }
            return i
        }
        return -1
    }

    private fun hasEofMarker(bytes: ByteArray): Boolean {
        val tailLen = minOf(bytes.size, 2048)
        val tail = String(bytes, bytes.size - tailLen, tailLen, Charsets.ISO_8859_1)
        return tail.contains("%%EOF")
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
