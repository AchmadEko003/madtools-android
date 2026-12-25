package id.madko.madtools.engine.docx

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import id.madko.madtools.engine.PdfToWordMode
import id.madko.madtools.engine.pdfMemorySetting
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

class PdfToDocxConverter {

    private data class ExtractedSpan(
        val x: Float,
        val y: Float,
        val width: Float,
        val height: Float,
        val fontSizePt: Float,
        val fontName: String,
        val isBold: Boolean,
        val isItalic: Boolean,
        val text: String
    ) {
        val right: Float get() = x + width
    }

    private data class ExtractedLine(
        val y: Float,
        val leftX: Float,
        val rightX: Float,
        val height: Float,
        val spans: List<ExtractedSpan>
    ) {
        val text: String get() = spans.joinToString("") { it.text }.trim()
        val avgCharWidth: Float
            get() {
                val totalChars = spans.sumOf { it.text.length }.coerceAtLeast(1)
                val totalW = spans.sumOf { it.width.toDouble() }.toFloat()
                return (totalW / totalChars).coerceAtLeast(3f)
            }
    }

    private data class ExtractedImage(
        val mediaName: String,
        val extension: String,
        val contentType: String,
        val bytes: ByteArray,
        val widthPx: Int,
        val heightPx: Int
    )

    private class StructuredPageExtractor : PDFTextStripper() {
        private val rawSpans = mutableListOf<ExtractedSpan>()

        val lines: List<ExtractedLine>
            get() = buildMergedLines()

        init {
            sortByPosition = true
        }

        private fun buildMergedLines(): List<ExtractedLine> {
            if (rawSpans.isEmpty()) return emptyList()
            val sorted = rawSpans.sortedWith(compareBy<ExtractedSpan> { it.y }.thenBy { it.x })
            val groups = mutableListOf<MutableList<ExtractedSpan>>()
            val groupYs = mutableListOf<Float>()
            val groupHs = mutableListOf<Float>()

            for (span in sorted) {
                var matched = -1
                for (i in groups.indices) {
                    val tol = max(3f, max(groupHs[i], span.height) * 0.45f)
                    if (abs(span.y - groupYs[i]) <= tol) {
                        matched = i
                        break
                    }
                }
                if (matched >= 0) {
                    val g = groups[matched]
                    g.add(span)
                    groupYs[matched] = g.map { it.y }.average().toFloat()
                    groupHs[matched] = max(groupHs[matched], span.height)
                } else {
                    groups.add(mutableListOf(span))
                    groupYs.add(span.y)
                    groupHs.add(span.height)
                }
            }

            return groups.mapNotNull { group ->
                val byX = group.sortedBy { it.x }
                if (byX.none { it.text.isNotBlank() }) return@mapNotNull null
                val leftX = byX.minOf { it.x }
                val rightX = byX.maxOf { it.right }
                val lineY = byX.map { it.y }.average().toFloat()
                val lineH = byX.maxOf { it.height }
                ExtractedLine(lineY, leftX, rightX, lineH, byX)
            }.sortedBy { it.y }
        }

        override fun writeString(text: String?, textPositions: MutableList<TextPosition>?) {
            if (textPositions.isNullOrEmpty()) return
            val spans = mutableListOf<ExtractedSpan>()

            var curText = StringBuilder()
            var curX = 0f
            var curY = 0f
            var curRight = 0f
            var curH = 0f
            var curFontSize = 11f
            var curFontName = ""
            var curBold = false
            var curItalic = false
            var hasCur = false

            fun flush() {
                if (!hasCur) return
                val s = curText.toString()
                if (s.isNotEmpty()) {
                    spans.add(
                        ExtractedSpan(
                            x = curX,
                            y = curY,
                            width = (curRight - curX).coerceAtLeast(1f),
                            height = curH.coerceAtLeast(6f),
                            fontSizePt = curFontSize,
                            fontName = curFontName,
                            isBold = curBold,
                            isItalic = curItalic,
                            text = s
                        )
                    )
                }
                curText = StringBuilder()
                hasCur = false
            }

            for (pos in textPositions) {
                val unicode = pos.unicode ?: continue
                if (unicode.isEmpty() || unicode == "\u0000") continue

                val x = pos.xDirAdj
                val y = pos.yDirAdj
                val w = pos.widthDirAdj
                val h = max(pos.heightDir, pos.fontSizeInPt)
                val fontSize = pos.fontSizeInPt.takeIf { it > 0.5f && it < 200f } ?: pos.fontSize.coerceIn(4f, 144f)
                val fontName = pos.font?.name.orEmpty()
                val lowerName = fontName.lowercase()
                val isBold = "bold" in lowerName || "black" in lowerName || "semibold" in lowerName || "heavy" in lowerName || "demi" in lowerName
                val isItalic = "italic" in lowerName || "oblique" in lowerName

                if (!hasCur) {
                    hasCur = true
                    curX = x
                    curY = y
                    curRight = x + w
                    curH = h
                    curFontSize = fontSize
                    curFontName = fontName
                    curBold = isBold
                    curItalic = isItalic
                    curText.append(unicode)
                } else {
                    val styleChanged = abs(fontSize - curFontSize) > 0.8f ||
                        isBold != curBold ||
                        isItalic != curItalic ||
                        DocxFontRegistry.mapFontCategory(fontName) != DocxFontRegistry.mapFontCategory(curFontName)
                    val gap = x - curRight
                    val avgCharW = (pos.widthOfSpace.takeIf { it > 0.5f } ?: (fontSize * 0.3f))
                    val bigGap = gap > max(12f, avgCharW * 2.5f)
                    if (styleChanged || bigGap) {
                        flush()
                        hasCur = true
                        curX = x
                        curY = y
                        curRight = x + w
                        curH = h
                        curFontSize = fontSize
                        curFontName = fontName
                        curBold = isBold
                        curItalic = isItalic
                        curText.append(unicode)
                    } else {
                        if (gap > avgCharW * 0.45f && !curText.endsWith(" ") && !unicode.startsWith(" ")) {
                            curText.append(' ')
                        }
                        curText.append(unicode)
                        curRight = max(curRight, x + w)
                        curH = max(curH, h)
                    }
                }
            }
            flush()

            if (spans.isNotEmpty() && spans.any { it.text.isNotBlank() }) {
                rawSpans.addAll(spans)
            }
        }
    }

    fun convert(
        pdfFile: File,
        outputDocx: File,
        mode: PdfToWordMode = PdfToWordMode.EDITABLE_LAYOUT
    ): Int {
        return when (mode) {
            PdfToWordMode.EXACT_VISUAL -> convertExactVisual(pdfFile, outputDocx)
            PdfToWordMode.EDITABLE_LAYOUT -> convertEditableLayout(pdfFile, outputDocx)
        }
    }

    private fun convertExactVisual(pdfFile: File, outputDocx: File): Int {
        val pageMeta = mutableListOf<Triple<String, Float, Float>>()
        var pageCount = 0

        ZipOutputStream(FileOutputStream(outputDocx)).use { zos ->
            ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    pageCount = renderer.pageCount
                    val baos = ByteArrayOutputStream()
                    for (i in 0 until pageCount) {
                        renderer.openPage(i).use { page ->
                            val pageWPt = page.width.toFloat().coerceAtLeast(144f)
                            val pageHPt = page.height.toFloat().coerceAtLeast(144f)
                            val maxDim = max(page.width, page.height).toFloat()
                            val scale = min(2.0f, 2200f / maxDim).coerceAtLeast(0.5f)
                            val bmpW = max(1, (page.width * scale).roundToInt())
                            val bmpH = max(1, (page.height * scale).roundToInt())

                            val bmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
                            try {
                                bmp.eraseColor(Color.WHITE)
                                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                baos.reset()
                                bmp.compress(Bitmap.CompressFormat.JPEG, 90, baos)
                            } finally {
                                if (!bmp.isRecycled) bmp.recycle()
                            }

                            val name = "page_${i + 1}.jpg"
                            zos.putNextEntry(ZipEntry("word/media/$name"))
                            baos.writeTo(zos)
                            zos.closeEntry()
                            pageMeta.add(Triple(name, pageWPt, pageHPt))
                        }
                    }
                }
            }

            val firstSize = pageMeta.firstOrNull()?.let { it.second to it.third } ?: (595.28f to 841.89f)
            val pgWTwips = (firstSize.first * 20f).roundToInt()
            val pgHTwips = (firstSize.second * 20f).roundToInt()

            val relsXml = StringBuilder()
            relsXml.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
            relsXml.append("""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""")
            relsXml.append("""<Relationship Id="rIdStyles" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>""")

            val bodyXml = StringBuilder()
            pageMeta.forEachIndexed { idx, (name, wPt, hPt) ->
                val rId = "rIdImg${idx + 1}"
                relsXml.append("""<Relationship Id="$rId" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/image" Target="media/$name"/>""")
                if (idx > 0) {
                    bodyXml.append("""<w:p><w:pPr><w:spacing w:before="0" w:after="0"/></w:pPr><w:r><w:br w:type="page"/></w:r></w:p>""")
                }
                val cx = (wPt * 12700f).roundToInt()
                val cy = (hPt * 12700f).roundToInt()
                bodyXml.append(
                    """<w:p><w:pPr><w:spacing w:before="0" w:after="0" w:line="240" w:lineRule="auto"/></w:pPr>""" +
                        buildDrawingRunXml(rId, cx, cy, idx + 1, name) +
                        "</w:p>"
                )
            }
            relsXml.append("</Relationships>")

            val documentXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:wp="http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing" xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:pic="http://schemas.openxmlformats.org/drawingml/2006/picture">
  <w:body>
    $bodyXml
    <w:sectPr>
      <w:pgSz w:w="$pgWTwips" w:h="$pgHTwips"/>
      <w:pgMar w:top="0" w:right="0" w:bottom="0" w:left="0" w:header="0" w:footer="0" w:gutter="0"/>
    </w:sectPr>
  </w:body>
</w:document>"""

            zos.putTextEntry("[Content_Types].xml", buildContentTypesXml(hasJpeg = true, hasPng = false))
            zos.putTextEntry("_rels/.rels", ROOT_RELS_XML)
            zos.putTextEntry("word/_rels/document.xml.rels", relsXml.toString())
            zos.putTextEntry("word/styles.xml", DEFAULT_STYLES_XML)
            zos.putTextEntry("word/document.xml", documentXml)
        }
        return pageCount
    }

    private fun convertEditableLayout(pdfFile: File, outputDocx: File): Int {
        PDDocument.load(pdfFile, pdfMemorySetting()).use { doc ->
            val pageCount = doc.numberOfPages
            val firstBox = if (pageCount > 0) doc.getPage(0).mediaBox else null
            val pageWPt = firstBox?.width ?: 595.28f
            val pageHPt = firstBox?.height ?: 841.89f

            val allPageLines = mutableListOf<List<ExtractedLine>>()
            val allPageImages = mutableListOf<List<ExtractedImage>>()
            val mediaFiles = mutableListOf<ExtractedImage>()
            var imgCounter = 0

            for (p in 1..pageCount) {
                val stripper = StructuredPageExtractor().apply {
                    startPage = p
                    endPage = p
                }
                runCatching { stripper.getText(doc) }
                val sortedLines = stripper.lines.sortedBy { it.y }
                allPageLines.add(sortedLines)

                val page = doc.getPage(p - 1)
                val images = mutableListOf<ExtractedImage>()
                extractImagesFromResources(page.resources, images) { ext, ct, bytes, w, h ->
                    imgCounter++
                    ExtractedImage("img_$imgCounter.$ext", ext, ct, bytes, w, h)
                }
                allPageImages.add(images)
                mediaFiles.addAll(images)
            }

            val flatLines = allPageLines.flatten()
            val detectedLeft = flatLines.minOfOrNull { it.leftX }?.coerceIn(24f, 108f) ?: 54f
            val detectedRight = flatLines.maxOfOrNull { pageWPt - it.rightX }?.coerceIn(24f, 108f) ?: 54f
            val contentWPt = (pageWPt - detectedLeft - detectedRight).coerceAtLeast(180f)
            val marginTopPt = 54f
            val marginBottomPt = 54f

            val relsXml = StringBuilder()
            relsXml.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
            relsXml.append("""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""")
            relsXml.append("""<Relationship Id="rIdStyles" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>""")

            val imgRelMap = HashMap<String, String>()
            mediaFiles.forEachIndexed { idx, img ->
                val rId = "rIdImg${idx + 1}"
                imgRelMap[img.mediaName] = rId
                relsXml.append("""<Relationship Id="$rId" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/image" Target="media/${img.mediaName}"/>""")
            }
            relsXml.append("</Relationships>")

            val bodyXml = StringBuilder()
            var drawingId = 1

            for (pIdx in 0 until pageCount) {
                if (pIdx > 0) {
                    bodyXml.append("""<w:p><w:r><w:br w:type="page"/></w:r></w:p>""")
                }
                val lines = allPageLines[pIdx]
                val images = allPageImages[pIdx]

                // Walk lines, detecting contiguous multi-column table regions
                var i = 0
                while (i < lines.size) {
                    val tableResult = tryCollectTableRegion(lines, i, contentWPt, detectedLeft)
                    if (tableResult != null) {
                        val (tableXml, nextIdx) = tableResult
                        bodyXml.append(tableXml)
                        i = nextIdx
                    } else {
                        val (paraXml, nextIdx) = collectParagraph(lines, i, detectedLeft, pageWPt, detectedRight)
                        bodyXml.append(paraXml)
                        i = nextIdx
                    }
                }

                // Append extracted page images scaled to fit content width
                for (img in images) {
                    val rId = imgRelMap[img.mediaName] ?: continue
                    val aspect = if (img.widthPx > 0) img.heightPx.toFloat() / img.widthPx else 0.6f
                    val drawWPt = min(contentWPt, img.widthPx.toFloat().coerceAtLeast(72f) * 0.75f).coerceAtLeast(48f)
                    val drawHPt = (drawWPt * aspect).coerceIn(24f, pageHPt - marginTopPt - marginBottomPt - 36f)
                    val cx = (drawWPt * 12700f).roundToInt()
                    val cy = (drawHPt * 12700f).roundToInt()
                    bodyXml.append("""<w:p><w:pPr><w:jc w:val="center"/><w:spacing w:before="80" w:after="120"/></w:pPr>""")
                    bodyXml.append(buildDrawingRunXml(rId, cx, cy, drawingId++, img.mediaName))
                    bodyXml.append("</w:p>")
                }
            }

            if (bodyXml.isEmpty()) {
                bodyXml.append("""<w:p><w:r><w:t></w:t></w:r></w:p>""")
            }

            val pgWTwips = (pageWPt * 20f).roundToInt()
            val pgHTwips = (pageHPt * 20f).roundToInt()
            val mTopTwips = (marginTopPt * 20f).roundToInt()
            val mBotTwips = (marginBottomPt * 20f).roundToInt()
            val mLeftTwips = (detectedLeft * 20f).roundToInt()
            val mRightTwips = (detectedRight * 20f).roundToInt()

            val documentXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:wp="http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing" xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:pic="http://schemas.openxmlformats.org/drawingml/2006/picture">
  <w:body>
    $bodyXml
    <w:sectPr>
      <w:pgSz w:w="$pgWTwips" w:h="$pgHTwips"/>
      <w:pgMar w:top="$mTopTwips" w:right="$mRightTwips" w:bottom="$mBotTwips" w:left="$mLeftTwips" w:header="720" w:footer="720" w:gutter="0"/>
    </w:sectPr>
  </w:body>
</w:document>"""

            val hasJpeg = mediaFiles.any { it.extension == "jpg" }
            val hasPng = mediaFiles.any { it.extension == "png" }

            ZipOutputStream(FileOutputStream(outputDocx)).use { zos ->
                zos.putTextEntry("[Content_Types].xml", buildContentTypesXml(hasJpeg, hasPng))
                zos.putTextEntry("_rels/.rels", ROOT_RELS_XML)
                zos.putTextEntry("word/_rels/document.xml.rels", relsXml.toString())
                zos.putTextEntry("word/styles.xml", DEFAULT_STYLES_XML)
                zos.putTextEntry("word/document.xml", documentXml)
                for (img in mediaFiles) {
                    zos.putNextEntry(ZipEntry("word/media/${img.mediaName}"))
                    zos.write(img.bytes)
                    zos.closeEntry()
                }
            }
            return pageCount
        }
    }

    private fun splitLineIntoColumns(line: ExtractedLine): List<Pair<Float, List<ExtractedSpan>>> {
        if (line.spans.isEmpty()) return emptyList()
        val sorted = line.spans.sortedBy { it.x }
        val gapThreshold = max(14f, line.avgCharWidth * 1.8f)
        val columns = mutableListOf<MutableList<ExtractedSpan>>(mutableListOf(sorted.first()))
        var lastRight = sorted.first().right
        for (idx in 1 until sorted.size) {
            val sp = sorted[idx]
            if (sp.x - lastRight > gapThreshold) {
                columns.add(mutableListOf(sp))
            } else {
                columns.last().add(sp)
            }
            lastRight = max(lastRight, sp.right)
        }
        return columns.map { col -> col.first().x to col }
    }

    private fun tryCollectTableRegion(
        lines: List<ExtractedLine>,
        startIdx: Int,
        contentWPt: Float,
        marginLeft: Float
    ): Pair<String, Int>? {
        val firstCols = splitLineIntoColumns(lines[startIdx])
        if (firstCols.size < 2) return null

        val rows = mutableListOf<List<Pair<Float, List<ExtractedSpan>>>>(firstCols)
        var idx = startIdx + 1
        while (idx < lines.size) {
            val prev = lines[idx - 1]
            val cur = lines[idx]
            if (cur.y - prev.y > max(prev.height * 2.6f, 34f)) break
            val cols = splitLineIntoColumns(cur)
            if (cols.size < 2) break
            // Verify column count matches or closely aligns with anchor X positions
            val sameCount = cols.size == firstCols.size
            val xAligned = cols.zip(firstCols).all { (a, b) -> abs(a.first - b.first) < 42f }
            if (!sameCount && !xAligned) break
            rows.add(cols)
            idx++
        }

        if (rows.size < 2) return null

        val colCount = rows.maxOf { it.size }
        // Estimate column widths from X starts
        val colStarts = FloatArray(colCount) { c ->
            rows.mapNotNull { it.getOrNull(c)?.first }.minOrNull() ?: (marginLeft + c * (contentWPt / colCount))
        }
        val colWidths = FloatArray(colCount) { c ->
            val next = if (c < colCount - 1) colStarts[c + 1] else marginLeft + contentWPt
            (next - colStarts[c]).coerceAtLeast(36f)
        }
        val totalW = colWidths.sum()
        if (totalW > 0f) {
            val scale = contentWPt / totalW
            for (c in colWidths.indices) colWidths[c] *= scale
        }

        val sb = StringBuilder()
        sb.append("<w:tbl>")
        sb.append(
            """<w:tblPr>
                <w:tblW w:w="${(contentWPt * 20f).roundToInt()}" w:type="dxa"/>
                <w:tblBorders>
                  <w:top w:val="single" w:sz="4" w:space="0" w:color="D0D7DE"/>
                  <w:left w:val="single" w:sz="4" w:space="0" w:color="D0D7DE"/>
                  <w:bottom w:val="single" w:sz="4" w:space="0" w:color="D0D7DE"/>
                  <w:right w:val="single" w:sz="4" w:space="0" w:color="D0D7DE"/>
                  <w:insideH w:val="single" w:sz="4" w:space="0" w:color="D0D7DE"/>
                  <w:insideV w:val="single" w:sz="4" w:space="0" w:color="D0D7DE"/>
                </w:tblBorders>
                <w:tblCellMar>
                  <w:top w:w="60" w:type="dxa"/><w:left w:w="100" w:type="dxa"/>
                  <w:bottom w:w="60" w:type="dxa"/><w:right w:w="100" w:type="dxa"/>
                </w:tblCellMar>
              </w:tblPr>"""
        )
        sb.append("<w:tblGrid>")
        colWidths.forEach { w -> sb.append("""<w:gridCol w:w="${(w * 20f).roundToInt()}"/>""") }
        sb.append("</w:tblGrid>")

        rows.forEachIndexed { rIdx, cols ->
            sb.append("<w:tr>")
            if (rIdx == 0) {
                sb.append("<w:trPr><w:tblHeader/></w:trPr>")
            }
            for (c in 0 until colCount) {
                val cw = (colWidths[c] * 20f).roundToInt()
                sb.append("""<w:tc><w:tcPr><w:tcW w:w="$cw" w:type="dxa"/></w:tcPr>""")
                val spans = cols.getOrNull(c)?.second.orEmpty()
                sb.append("""<w:p><w:pPr><w:spacing w:before="0" w:after="0"/></w:pPr>""")
                if (spans.isNotEmpty()) {
                    sb.append(spansToRunsXml(spans))
                }
                sb.append("</w:p></w:tc>")
            }
            sb.append("</w:tr>")
        }
        sb.append("</w:tbl>")
        return sb.toString() to idx
    }

    private fun collectParagraph(
        lines: List<ExtractedLine>,
        startIdx: Int,
        marginLeft: Float,
        pageWidth: Float,
        marginRight: Float
    ): Pair<String, Int> {
        val group = mutableListOf(lines[startIdx])
        var idx = startIdx + 1

        while (idx < lines.size) {
            // Stop if a table starts at idx
            if (splitLineIntoColumns(lines[idx]).size >= 2) break
            val prev = lines[idx - 1]
            val cur = lines[idx]
            val vGap = cur.y - prev.y
            val styleJump = abs(cur.height - prev.height) > max(2.2f, prev.height * 0.2f)
            val indentJump = abs(cur.leftX - prev.leftX) > 20f
            val bigGap = vGap > prev.height * 1.45f || vGap < -4f
            if (bigGap || styleJump || indentJump) break
            group.add(cur)
            idx++
        }

        val minLeft = group.minOf { it.leftX }
        val maxRight = group.maxOf { it.rightX }
        val contentWidth = (pageWidth - marginLeft - marginRight).coerceAtLeast(100f)
        val lineW = maxRight - minLeft
        val leftGap = (minLeft - marginLeft).coerceAtLeast(0f)
        val rightGap = ((pageWidth - marginRight) - maxRight).coerceAtLeast(0f)

        val align = when {
            lineW < contentWidth * 0.80f && leftGap > 24f && abs(leftGap - rightGap) < 20f -> "center"
            lineW < contentWidth * 0.70f && leftGap > contentWidth * 0.30f && rightGap < 24f -> "right"
            else -> "left"
        }

        val spaceAfterPt = if (idx < lines.size) {
            val gap = (lines[idx].y - group.last().y - group.last().height).coerceIn(2f, 24f)
            gap
        } else 6f

        val indentLeftTwips = if (align == "left" && leftGap > 14f) (leftGap * 20f).roundToInt() else 0

        val sb = StringBuilder()
        sb.append("<w:p><w:pPr>")
        if (align != "left") sb.append("""<w:jc w:val="$align"/>""")
        sb.append("""<w:spacing w:before="0" w:after="${(spaceAfterPt * 20f).roundToInt()}"/>""")
        if (indentLeftTwips > 0) sb.append("""<w:ind w:left="$indentLeftTwips"/>""")
        sb.append("</w:pPr>")

        group.forEachIndexed { gIdx, line ->
            if (gIdx > 0) {
                sb.append("""<w:r><w:t xml:space="preserve"> </w:t></w:r>""")
            }
            sb.append(spansToRunsXml(line.spans))
        }
        sb.append("</w:p>")
        return sb.toString() to idx
    }

    private fun spansToRunsXml(spans: List<ExtractedSpan>): String {
        val sb = StringBuilder()
        for (sp in spans) {
            val fontName = when (DocxFontRegistry.mapFontCategory(sp.fontName)) {
                DocxFontCategory.SERIF -> "Times New Roman"
                DocxFontCategory.MONO -> "Courier New"
                DocxFontCategory.SANS -> "Calibri"
            }
            val szHalfPt = (sp.fontSizePt * 2f).roundToInt().coerceIn(8, 144)
            sb.append("<w:r><w:rPr>")
            sb.append("""<w:rFonts w:ascii="$fontName" w:hAnsi="$fontName" w:cs="$fontName"/>""")
            sb.append("""<w:sz w:val="$szHalfPt"/><w:szCs w:val="$szHalfPt"/>""")
            if (sp.isBold) sb.append("<w:b/>")
            if (sp.isItalic) sb.append("<w:i/>")
            sb.append("</w:rPr>")
            sb.append("""<w:t xml:space="preserve">${escapeXml(sp.text)}</w:t>""")
            sb.append("</w:r>")
        }
        return sb.toString()
    }

    private fun extractImagesFromResources(
        resources: PDResources?,
        out: MutableList<ExtractedImage>,
        create: (ext: String, contentType: String, bytes: ByteArray, w: Int, h: Int) -> ExtractedImage
    ) {
        if (resources == null) return
        for (name in resources.xObjectNames) {
            val xObj = runCatching { resources.getXObject(name) }.getOrNull() ?: continue
            when (xObj) {
                is PDFormXObject -> extractImagesFromResources(xObj.resources, out, create)
                is PDImageXObject -> {
                    val w = xObj.width
                    val h = xObj.height
                    if (w < 16 || h < 16) continue

                    // Fast path: extract raw JPEG stream directly without decoding/re-encoding to PNG
                    val isPlainJpeg = runCatching {
                        val filters = xObj.cosObject.getItem(COSName.FILTER)
                        val isJpeg = filters == COSName.DCT_DECODE || filters?.toString()?.contains("DCTDecode") == true
                        val hasMask = xObj.softMask != null || xObj.cosObject.containsKey(COSName.MASK)
                        isJpeg && !hasMask
                    }.getOrDefault(false)

                    if (isPlainJpeg) {
                        val rawJpeg = runCatching {
                            xObj.cosObject.createRawInputStream().use { it.readBytes() }
                        }.getOrNull()
                        if (rawJpeg != null && rawJpeg.isNotEmpty()) {
                            out.add(create("jpg", "image/jpeg", rawJpeg, w, h))
                            continue
                        }
                    }

                    // Fallback: lossless extraction via Android Bitmap
                    val bmpExtracted = runCatching {
                        val bmp = xObj.image ?: return@runCatching null
                        try {
                            val baos = ByteArrayOutputStream()
                            bmp.compress(Bitmap.CompressFormat.PNG, 100, baos)
                            create("png", "image/png", baos.toByteArray(), w, h)
                        } finally {
                            if (!bmp.isRecycled) bmp.recycle()
                        }
                    }.getOrNull()

                    if (bmpExtracted != null) {
                        out.add(bmpExtracted)
                    }
                }
            }
        }
    }

    private fun buildDrawingRunXml(rId: String, cx: Int, cy: Int, docPrId: Int, name: String): String {
        val safeName = escapeXml(name)
        return """<w:r><w:drawing>
  <wp:inline distT="0" distB="0" distL="0" distR="0">
    <wp:extent cx="$cx" cy="$cy"/>
    <wp:docPr id="$docPrId" name="$safeName"/>
    <a:graphic xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main">
      <a:graphicData uri="http://schemas.openxmlformats.org/drawingml/2006/picture">
        <pic:pic xmlns:pic="http://schemas.openxmlformats.org/drawingml/2006/picture">
          <pic:nvPicPr><pic:cNvPr id="$docPrId" name="$safeName"/><pic:cNvPicPr/></pic:nvPicPr>
          <pic:blipFill><a:blip r:embed="$rId"/><a:stretch><a:fillRect/></a:stretch></pic:blipFill>
          <pic:spPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="$cx" cy="$cy"/></a:xfrm><a:prstGeom prst="rect"><a:avLst/></a:prstGeom></pic:spPr>
        </pic:pic>
      </a:graphicData>
    </a:graphic>
  </wp:inline>
</w:drawing></w:r>"""
    }

    private fun buildContentTypesXml(hasJpeg: Boolean, hasPng: Boolean): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""")
        append("""<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""")
        append("""<Default Extension="xml" ContentType="application/xml"/>""")
        if (hasJpeg) append("""<Default Extension="jpg" ContentType="image/jpeg"/>""")
        if (hasPng) append("""<Default Extension="png" ContentType="image/png"/>""")
        append("""<Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>""")
        append("""<Override PartName="/word/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml"/>""")
        append("</Types>")
    }

    private fun ZipOutputStream.putTextEntry(name: String, content: String) {
        putNextEntry(ZipEntry(name))
        write(content.toByteArray(Charsets.UTF_8))
        closeEntry()
    }

    private fun escapeXml(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")

    companion object {
        private const val ROOT_RELS_XML = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
</Relationships>"""

        private const val DEFAULT_STYLES_XML = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:styles xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
  <w:docDefaults>
    <w:rPrDefault><w:rPr><w:rFonts w:ascii="Calibri" w:hAnsi="Calibri" w:cs="Calibri"/><w:sz w:val="22"/><w:szCs w:val="22"/></w:rPr></w:rPrDefault>
    <w:pPrDefault><w:pPr><w:spacing w:after="120" w:line="276" w:lineRule="auto"/></w:pPr></w:pPrDefault>
  </w:docDefaults>
  <w:style w:type="paragraph" w:default="1" w:styleId="Normal"><w:name w:val="Normal"/></w:style>
</w:styles>"""
    }
}
