package id.madko.madtools.engine.docx

import android.content.Context
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import java.io.File
import java.util.IdentityHashMap
import kotlin.math.max

class DocxToPdfRenderer {

    private sealed interface LineItem {
        val widthPt: Float
        val ascentPt: Float
        val descentPt: Float

        data class TextItem(
            val text: String,
            val font: PDFont,
            val fontSizePt: Float,
            val rawFontSizePt: Float,
            val colorHex: String,
            val highlightHex: String?,
            val underline: Boolean,
            val strike: Boolean,
            val yOffsetPt: Float,
            override val widthPt: Float,
            override val ascentPt: Float,
            override val descentPt: Float
        ) : LineItem

        data class SpaceItem(
            val text: String,
            val font: PDFont,
            val fontSizePt: Float,
            val highlightHex: String?,
            val underline: Boolean,
            val strike: Boolean,
            val colorHex: String,
            override val widthPt: Float,
            override val ascentPt: Float,
            override val descentPt: Float
        ) : LineItem

        data class TabItem(
            override val widthPt: Float,
            override val ascentPt: Float = 8f,
            override val descentPt: Float = 2f
        ) : LineItem

        data class ImageItem(
            val image: PDImageXObject,
            override val widthPt: Float,
            val heightPt: Float,
            override val ascentPt: Float = heightPt,
            override val descentPt: Float = 0f
        ) : LineItem
    }

    private data class VisualLine(
        val items: List<LineItem>,
        val widthPt: Float,
        val lineHeightPt: Float,
        val maxAscentPt: Float,
        val maxDescentPt: Float,
        val endsWithHardBreak: Boolean
    )

    private class RenderContext(
        val doc: PDDocument,
        val fonts: DocxFontRegistry,
        val setup: DocxPageSetup,
        val mediaBytes: Map<String, ByteArray>
    ) {
        val pages = mutableListOf<PDPage>()
        val imageCache = HashMap<String, PDImageXObject?>()
        val paragraphLayoutCache = IdentityHashMap<DocxBlock.DocxParagraph, Pair<Float, List<VisualLine>>>()
        var currentPage: PDPage
        var cs: PDPageContentStream
        var cursorY: Float
        private var closed = false

        init {
            currentPage = PDPage(PDRectangle(setup.widthPt, setup.heightPt))
            doc.addPage(currentPage)
            pages.add(currentPage)
            cs = PDPageContentStream(doc, currentPage)
            cursorY = setup.heightPt - setup.marginTopPt
        }

        val bottomLimitY: Float get() = setup.marginBottomPt

        fun newPage() {
            cs.close()
            currentPage = PDPage(PDRectangle(setup.widthPt, setup.heightPt))
            doc.addPage(currentPage)
            pages.add(currentPage)
            cs = PDPageContentStream(doc, currentPage)
            cursorY = setup.heightPt - setup.marginTopPt
        }

        fun getImage(mediaPath: String): PDImageXObject? {
            return imageCache.getOrPut(mediaPath) {
                val bytes = mediaBytes[mediaPath] ?: return@getOrPut null
                val name = mediaPath.substringAfterLast('/')
                runCatching { PDImageXObject.createFromByteArray(doc, bytes, name) }.getOrNull()
            }
        }

        fun close() {
            if (!closed) {
                closed = true
                cs.close()
            }
        }
    }

    fun render(docx: DocxDocument, outputPdf: File, context: Context? = null) {
        PDDocument().use { doc ->
            val fonts = DocxFontRegistry(doc, context)
            val rc = RenderContext(doc, fonts, docx.pageSetup, docx.mediaBytes)

            try {
                val blocks = docx.blocks
                for (idx in blocks.indices) {
                    val block = blocks[idx]
                    when (block) {
                        is DocxBlock.DocxPageBreak -> {
                            rc.newPage()
                        }
                        is DocxBlock.DocxParagraph -> {
                            val nextBlock = blocks.getOrNull(idx + 1)
                            val keepLookahead = if (block.keepNext && nextBlock is DocxBlock.DocxParagraph) {
                                val nextLines = layoutParagraph(nextBlock, docx.pageSetup.contentWidthPt, rc, pageNum = 1, numPages = 1)
                                nextLines.take(2).sumOf { it.lineHeightPt.toDouble() }.toFloat()
                            } else 0f
                            renderParagraph(
                                p = block,
                                xLeft = docx.pageSetup.marginLeftPt,
                                maxWidth = docx.pageSetup.contentWidthPt,
                                rc = rc,
                                extraKeepPt = keepLookahead
                            )
                        }
                        is DocxBlock.DocxTable -> {
                            renderTable(
                                tbl = block,
                                xLeft = docx.pageSetup.marginLeftPt,
                                availableWidth = docx.pageSetup.contentWidthPt,
                                rc = rc,
                                allowPageBreak = true
                            )
                        }
                    }
                }
            } finally {
                runCatching { rc.close() }
            }

            // Second pass: headers & footers with real PAGE / NUMPAGES counts
            val totalPages = rc.pages.size
            if (docx.headerBlocks.isNotEmpty() || docx.footerBlocks.isNotEmpty()) {
                for (i in rc.pages.indices) {
                    val page = rc.pages[i]
                    val pageNum = i + 1
                    PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { hcs ->
                        if (docx.headerBlocks.isNotEmpty()) {
                            drawStaticBlocks(
                                blocks = docx.headerBlocks,
                                xLeft = docx.pageSetup.marginLeftPt,
                                topY = docx.pageSetup.heightPt - docx.pageSetup.headerPt,
                                maxWidth = docx.pageSetup.contentWidthPt,
                                cs = hcs,
                                rc = rc,
                                pageNum = pageNum,
                                numPages = totalPages
                            )
                        }
                        if (docx.footerBlocks.isNotEmpty()) {
                            val footerHeight = measureBlocksHeight(
                                blocks = docx.footerBlocks,
                                maxWidth = docx.pageSetup.contentWidthPt,
                                rc = rc,
                                pageNum = pageNum,
                                numPages = totalPages
                            )
                            val footerTopY = (docx.pageSetup.footerPt + footerHeight)
                                .coerceAtMost(docx.pageSetup.marginBottomPt - 4f)
                                .coerceAtLeast(docx.pageSetup.footerPt)
                            drawStaticBlocks(
                                blocks = docx.footerBlocks,
                                xLeft = docx.pageSetup.marginLeftPt,
                                topY = footerTopY,
                                maxWidth = docx.pageSetup.contentWidthPt,
                                cs = hcs,
                                rc = rc,
                                pageNum = pageNum,
                                numPages = totalPages
                            )
                        }
                    }
                }
            }

            doc.save(outputPdf)
        }
    }

    private fun renderParagraph(
        p: DocxBlock.DocxParagraph,
        xLeft: Float,
        maxWidth: Float,
        rc: RenderContext,
        extraKeepPt: Float = 0f
    ) {
        if (p.pageBreakBefore && rc.cursorY < rc.setup.heightPt - rc.setup.marginTopPt - 2f) {
            rc.newPage()
        }

        val leftX = xLeft + p.indentLeftPt
        val usableWidth = (maxWidth - p.indentLeftPt - p.indentRightPt).coerceAtLeast(24f)
        val lines = layoutParagraph(p, usableWidth, rc, pageNum = 1, numPages = 1)
        val contentH = lines.sumOf { it.lineHeightPt.toDouble() }.toFloat()

        val spaceBefore = if (rc.cursorY >= rc.setup.heightPt - rc.setup.marginTopPt - 1f) 0f else p.spaceBeforePt
        val firstLineH = lines.firstOrNull()?.lineHeightPt ?: 13f
        val needInitial = spaceBefore + max(firstLineH, if (p.keepNext) contentH + extraKeepPt else firstLineH)
        if (rc.cursorY - needInitial < rc.bottomLimitY && rc.cursorY < rc.setup.heightPt - rc.setup.marginTopPt - 2f) {
            rc.newPage()
        } else {
            rc.cursorY -= spaceBefore
        }

        val blockStartY = rc.cursorY
        var pageLineStartY = blockStartY

        // Draw paragraph shading if whole paragraph fits on current page
        val fitsCurrentPage = rc.cursorY - contentH >= rc.bottomLimitY
        if (p.shadingHex != null && fitsCurrentPage) {
            drawFilledRect(rc.cs, xLeft + max(0f, p.indentLeftPt - 2f), rc.cursorY - contentH, usableWidth + 4f, contentH, p.shadingHex)
        }

        lines.forEachIndexed { idx, line ->
            if (rc.cursorY - line.lineHeightPt < rc.bottomLimitY && idx > 0) {
                if (p.borders != null) {
                    drawBordersRect(rc.cs, xLeft + p.indentLeftPt, rc.cursorY, usableWidth, pageLineStartY - rc.cursorY, p.borders)
                }
                rc.newPage()
                pageLineStartY = rc.cursorY
            }

            if (p.shadingHex != null && !fitsCurrentPage) {
                drawFilledRect(rc.cs, xLeft + max(0f, p.indentLeftPt - 2f), rc.cursorY - line.lineHeightPt, usableWidth + 4f, line.lineHeightPt, p.shadingHex)
            }

            val lineIndent = if (idx == 0) p.firstLineIndentPt else 0f
            val lineStartX = leftX + lineIndent
            val lineAvailW = (usableWidth - lineIndent).coerceAtLeast(16f)

            if (idx == 0 && p.listMarker != null && p.listMarkerStyle != null) {
                val ms = p.listMarkerStyle
                val mFont = rc.fonts.getFont(ms.fontCategory, ms.bold, ms.italic)
                val safeMarker = rc.fonts.sanitizeForFont(mFont, p.listMarker)
                if (safeMarker.isNotEmpty()) {
                    val markerX = if (p.firstLineIndentPt < 0f) leftX + p.firstLineIndentPt else (leftX - 14f).coerceAtLeast(xLeft)
                    val baselineY = rc.cursorY - line.maxAscentPt
                    setNonStrokingHex(rc.cs, ms.colorHex)
                    rc.cs.beginText()
                    rc.cs.setFont(mFont, ms.fontSizePt)
                    rc.cs.newLineAtOffset(markerX, baselineY)
                    rc.cs.showText(safeMarker)
                    rc.cs.endText()
                }
            }

            val justify = p.align == DocxAlign.JUSTIFY && idx < lines.lastIndex && !line.endsWithHardBreak
            drawVisualLine(
                line = line,
                xStart = lineStartX,
                availableWidth = lineAvailW,
                topY = rc.cursorY,
                align = if (justify) DocxAlign.JUSTIFY else if (p.align == DocxAlign.JUSTIFY) DocxAlign.LEFT else p.align,
                cs = rc.cs,
                rc = rc
            )
            rc.cursorY -= line.lineHeightPt
        }

        if (p.borders != null) {
            drawBordersRect(rc.cs, leftX, rc.cursorY, usableWidth, pageLineStartY - rc.cursorY, p.borders)
        }
        rc.cursorY -= p.spaceAfterPt
    }

    private fun renderTable(
        tbl: DocxBlock.DocxTable,
        xLeft: Float,
        availableWidth: Float,
        rc: RenderContext,
        allowPageBreak: Boolean
    ) {
        if (tbl.rows.isEmpty()) return
        val colCount = tbl.rows.maxOf { row -> row.cells.sumOf { it.colSpan } }.coerceAtLeast(1)
        val colWidths = resolveColumnWidths(tbl, colCount, availableWidth)
        val totalTableW = colWidths.sum()
        val tableX = when (tbl.align) {
            DocxAlign.CENTER -> xLeft + ((availableWidth - totalTableW) / 2f).coerceAtLeast(0f)
            DocxAlign.RIGHT -> xLeft + (availableWidth - totalTableW).coerceAtLeast(0f)
            else -> xLeft + tbl.indentLeftPt
        }

        val headerRows = tbl.rows.takeWhile { it.isHeader }

        // Precompute cell grid placements and row heights
        val rowHeights = tbl.rows.map { row ->
            computeTableRowHeight(row, colWidths, rc)
        }

        // Handle vertical merge tracking (simplified: extend height across vMergeContinue rows cleanly)
        tbl.rows.forEachIndexed { rIdx, row ->
            val rowH = rowHeights[rIdx]
            if (allowPageBreak && rc.cursorY - rowH < rc.bottomLimitY && rc.cursorY < rc.setup.heightPt - rc.setup.marginTopPt - 2f) {
                rc.newPage()
                // Repeat header rows on continuation page
                if (headerRows.isNotEmpty() && !row.isHeader) {
                    headerRows.forEachIndexed { hIdx, hRow ->
                        val hh = rowHeights[hIdx]
                        drawTableRow(hRow, rIdx = hIdx, totalRows = tbl.rows.size, colWidths = colWidths, tableX = tableX, topY = rc.cursorY, rowH = hh, tblBorders = tbl.borders, rc = rc)
                        rc.cursorY -= hh
                    }
                }
            }

            drawTableRow(
                row = row,
                rIdx = rIdx,
                totalRows = tbl.rows.size,
                colWidths = colWidths,
                tableX = tableX,
                topY = rc.cursorY,
                rowH = rowH,
                tblBorders = tbl.borders,
                rc = rc
            )
            rc.cursorY -= rowH
        }
        rc.cursorY -= 6f
    }

    private fun resolveColumnWidths(
        tbl: DocxBlock.DocxTable,
        colCount: Int,
        availableWidth: Float
    ): FloatArray {
        val widths = FloatArray(colCount)
        if (tbl.colWidthsPt.size == colCount && tbl.colWidthsPt.all { it > 0f }) {
            for (i in 0 until colCount) widths[i] = tbl.colWidthsPt[i]
        } else {
            val firstRow = tbl.rows.firstOrNull()
            var colIdx = 0
            if (firstRow != null) {
                for (cell in firstRow.cells) {
                    val w = cell.widthPt
                    if (w != null && w > 0f) {
                        val perCol = w / cell.colSpan
                        for (s in 0 until cell.colSpan) {
                            if (colIdx + s < colCount) widths[colIdx + s] = perCol
                        }
                    }
                    colIdx += cell.colSpan
                }
            }
            val missing = widths.count { it <= 0f }
            if (missing > 0) {
                val used = widths.filter { it > 0f }.sum()
                val fill = ((availableWidth - used) / missing).coerceAtLeast(24f)
                for (i in 0 until colCount) {
                    if (widths[i] <= 0f) widths[i] = fill
                }
            }
        }
        val total = widths.sum()
        if (total > availableWidth && total > 0f) {
            val scale = availableWidth / total
            for (i in widths.indices) widths[i] *= scale
        }
        return widths
    }

    private fun computeTableRowHeight(
        row: DocxTableRow,
        colWidths: FloatArray,
        rc: RenderContext
    ): Float {
        var maxH = max(row.minHeightPt, 14f)
        var colIdx = 0
        for (cell in row.cells) {
            var spanW = 0f
            for (s in 0 until cell.colSpan) {
                if (colIdx + s < colWidths.size) spanW += colWidths[colIdx + s]
            }
            val innerW = (spanW - cell.paddingLeftPt - cell.paddingRightPt).coerceAtLeast(12f)
            val contentH = if (cell.vMergeContinue) 0f else measureBlocksHeight(cell.blocks, innerW, rc, pageNum = 1, numPages = 1)
            val cellH = contentH + cell.paddingTopPt + cell.paddingBottomPt
            if (cellH > maxH) maxH = cellH
            colIdx += cell.colSpan
        }
        return maxH
    }

    private fun drawTableRow(
        row: DocxTableRow,
        rIdx: Int,
        totalRows: Int,
        colWidths: FloatArray,
        tableX: Float,
        topY: Float,
        rowH: Float,
        tblBorders: DocxBorders?,
        rc: RenderContext
    ) {
        var colIdx = 0
        var cellX = tableX
        val bottomY = topY - rowH
        val totalCols = colWidths.size

        for (cell in row.cells) {
            var cellW = 0f
            for (s in 0 until cell.colSpan) {
                if (colIdx + s < colWidths.size) cellW += colWidths[colIdx + s]
            }

            if (cell.shadingHex != null) {
                drawFilledRect(rc.cs, cellX, bottomY, cellW, rowH, cell.shadingHex)
            }

            if (!cell.vMergeContinue) {
                val innerW = (cellW - cell.paddingLeftPt - cell.paddingRightPt).coerceAtLeast(12f)
                val contentH = measureBlocksHeight(cell.blocks, innerW, rc, pageNum = 1, numPages = 1)
                val availInnerH = (rowH - cell.paddingTopPt - cell.paddingBottomPt).coerceAtLeast(0f)
                val yOffset = when (cell.vAlign) {
                    DocxVAlign.TOP -> 0f
                    DocxVAlign.CENTER -> ((availInnerH - contentH) / 2f).coerceAtLeast(0f)
                    DocxVAlign.BOTTOM -> (availInnerH - contentH).coerceAtLeast(0f)
                }
                drawStaticBlocks(
                    blocks = cell.blocks,
                    xLeft = cellX + cell.paddingLeftPt,
                    topY = topY - cell.paddingTopPt - yOffset,
                    maxWidth = innerW,
                    cs = rc.cs,
                    rc = rc,
                    pageNum = 1,
                    numPages = 1
                )
            }

            // Borders: cell overrides table outer / insideH / insideV
            val topB = cell.borders?.top ?: if (rIdx == 0) tblBorders?.top else tblBorders?.insideH
            val bottomB = cell.borders?.bottom ?: if (rIdx == totalRows - 1) tblBorders?.bottom else tblBorders?.insideH
            val leftB = cell.borders?.left ?: if (colIdx == 0) tblBorders?.left else tblBorders?.insideV
            val rightB = cell.borders?.right ?: if (colIdx + cell.colSpan >= totalCols) tblBorders?.right else tblBorders?.insideV

            val resolvedBorders = DocxBorders(
                top = topB,
                bottom = if (cell.vMergeRestart) null else bottomB,
                left = leftB,
                right = rightB
            )
            drawBordersRect(rc.cs, cellX, bottomY, cellW, rowH, resolvedBorders)

            cellX += cellW
            colIdx += cell.colSpan
        }
    }

    private fun drawStaticBlocks(
        blocks: List<DocxBlock>,
        xLeft: Float,
        topY: Float,
        maxWidth: Float,
        cs: PDPageContentStream,
        rc: RenderContext,
        pageNum: Int,
        numPages: Int
    ) {
        var y = topY
        blocks.forEachIndexed { bIdx, block ->
            when (block) {
                is DocxBlock.DocxPageBreak -> Unit
                is DocxBlock.DocxParagraph -> {
                    val spaceBefore = if (bIdx == 0) 0f else block.spaceBeforePt
                    y -= spaceBefore
                    val leftX = xLeft + block.indentLeftPt
                    val usableW = (maxWidth - block.indentLeftPt - block.indentRightPt).coerceAtLeast(12f)
                    val lines = layoutParagraph(block, usableW, rc, pageNum, numPages)
                    val contentH = lines.sumOf { it.lineHeightPt.toDouble() }.toFloat()

                    if (block.shadingHex != null) {
                        drawFilledRect(cs, leftX, y - contentH, usableW, contentH, block.shadingHex)
                    }

                    val startY = y
                    lines.forEachIndexed { lIdx, line ->
                        val indent = if (lIdx == 0) block.firstLineIndentPt else 0f
                        val lineAvailW = (usableW - indent).coerceAtLeast(12f)
                        if (lIdx == 0 && block.listMarker != null && block.listMarkerStyle != null) {
                            val ms = block.listMarkerStyle
                            val mFont = rc.fonts.getFont(ms.fontCategory, ms.bold, ms.italic)
                            val safe = rc.fonts.sanitizeForFont(mFont, block.listMarker)
                            if (safe.isNotEmpty()) {
                                val mx = if (block.firstLineIndentPt < 0f) leftX + block.firstLineIndentPt else leftX - 10f
                                setNonStrokingHex(cs, ms.colorHex)
                                cs.beginText()
                                cs.setFont(mFont, ms.fontSizePt)
                                cs.newLineAtOffset(mx, y - line.maxAscentPt)
                                cs.showText(safe)
                                cs.endText()
                            }
                        }
                        val justify = block.align == DocxAlign.JUSTIFY && lIdx < lines.lastIndex && !line.endsWithHardBreak
                        drawVisualLine(
                            line = line,
                            xStart = leftX + indent,
                            availableWidth = lineAvailW,
                            topY = y,
                            align = if (justify) DocxAlign.JUSTIFY else if (block.align == DocxAlign.JUSTIFY) DocxAlign.LEFT else block.align,
                            cs = cs,
                            rc = rc
                        )
                        y -= line.lineHeightPt
                    }
                    if (block.borders != null) {
                        drawBordersRect(cs, leftX, y, usableW, startY - y, block.borders)
                    }
                    if (bIdx < blocks.lastIndex) {
                        y -= block.spaceAfterPt
                    }
                }
                is DocxBlock.DocxTable -> {
                    if (block.rows.isEmpty()) return@forEachIndexed
                    val colCount = block.rows.maxOf { r -> r.cells.sumOf { it.colSpan } }.coerceAtLeast(1)
                    val colWidths = resolveColumnWidths(block, colCount, maxWidth)
                    block.rows.forEachIndexed { rIdx, row ->
                        val rh = computeTableRowHeight(row, colWidths, rc)
                        drawTableRow(row, rIdx, block.rows.size, colWidths, xLeft, y, rh, block.borders, rc)
                        y -= rh
                    }
                }
            }
        }
    }

    private fun measureBlocksHeight(
        blocks: List<DocxBlock>,
        maxWidth: Float,
        rc: RenderContext,
        pageNum: Int,
        numPages: Int
    ): Float {
        var total = 0f
        blocks.forEachIndexed { idx, block ->
            when (block) {
                is DocxBlock.DocxPageBreak -> Unit
                is DocxBlock.DocxParagraph -> {
                    val spaceBefore = if (idx == 0) 0f else block.spaceBeforePt
                    val usableW = (maxWidth - block.indentLeftPt - block.indentRightPt).coerceAtLeast(12f)
                    val lines = layoutParagraph(block, usableW, rc, pageNum, numPages)
                    val linesH = lines.sumOf { it.lineHeightPt.toDouble() }.toFloat()
                    val spaceAfter = if (idx == blocks.lastIndex) 0f else block.spaceAfterPt
                    total += spaceBefore + linesH + spaceAfter
                }
                is DocxBlock.DocxTable -> {
                    if (block.rows.isNotEmpty()) {
                        val colCount = block.rows.maxOf { r -> r.cells.sumOf { it.colSpan } }.coerceAtLeast(1)
                        val colWidths = resolveColumnWidths(block, colCount, maxWidth)
                        total += block.rows.sumOf { computeTableRowHeight(it, colWidths, rc).toDouble() }.toFloat()
                    }
                }
            }
        }
        return total
    }

    private fun layoutParagraph(
        p: DocxBlock.DocxParagraph,
        maxWidth: Float,
        rc: RenderContext,
        pageNum: Int,
        numPages: Int
    ): List<VisualLine> {
        val canCache = pageNum == 1 && numPages == 1
        if (canCache) {
            val cached = rc.paragraphLayoutCache[p]
            if (cached != null && cached.first == maxWidth) {
                return cached.second
            }
        }
        val tokens = mutableListOf<Any>() // LineItem or HARD_BREAK marker
        val hardBreakToken = Any()

        for (run in p.runs) {
            when (run) {
                is DocxRun.FieldRun -> {
                    val value = when (run.kind) {
                        DocxFieldKind.PAGE -> pageNum.toString()
                        DocxFieldKind.NUMPAGES -> numPages.toString()
                    }
                    val font = rc.fonts.getFont(run.fontCategory, run.bold, run.italic)
                    val w = rc.fonts.measureWidth(font, value, run.fontSizePt)
                    tokens.add(
                        LineItem.TextItem(
                            text = value,
                            font = font,
                            fontSizePt = run.fontSizePt,
                            rawFontSizePt = run.fontSizePt,
                            colorHex = run.colorHex,
                            highlightHex = run.highlightHex,
                            underline = run.underline,
                            strike = run.strike,
                            yOffsetPt = 0f,
                            widthPt = w,
                            ascentPt = run.fontSizePt * 0.85f,
                            descentPt = run.fontSizePt * 0.25f
                        )
                    )
                }
                is DocxRun.TextRun -> {
                    val font = rc.fonts.getFont(run.fontCategory, run.bold, run.italic)
                    val isSubSup = run.superscript || run.subscript
                    val effSize = if (isSubSup) (run.fontSizePt * 0.65f).coerceAtLeast(5f) else run.fontSizePt
                    val yOffset = when {
                        run.superscript -> run.fontSizePt * 0.35f
                        run.subscript -> -run.fontSizePt * 0.18f
                        else -> 0f
                    }
                    val safe = rc.fonts.sanitizeForFont(font, run.text)
                    val parts = tokenizeTextWithSpaces(safe)
                    for (part in parts) {
                        if (part.isBlank()) {
                            val w = rc.fonts.measureSanitizedWidth(font, part, effSize)
                            tokens.add(
                                LineItem.SpaceItem(
                                    text = part,
                                    font = font,
                                    fontSizePt = effSize,
                                    highlightHex = run.highlightHex,
                                    underline = run.underline,
                                    strike = run.strike,
                                    colorHex = run.colorHex,
                                    widthPt = w,
                                    ascentPt = run.fontSizePt * 0.85f,
                                    descentPt = run.fontSizePt * 0.25f
                                )
                            )
                        } else {
                            val w = rc.fonts.measureSanitizedWidth(font, part, effSize)
                            if (w > maxWidth && part.length > 1) {
                                // Break long unbreakable word across lines
                                var start = 0
                                while (start < part.length) {
                                    var end = start + 1
                                    while (end < part.length && rc.fonts.measureSanitizedWidth(font, part.substring(start, end + 1), effSize) <= maxWidth) {
                                        end++
                                    }
                                    val chunk = part.substring(start, end)
                                    val cw = rc.fonts.measureSanitizedWidth(font, chunk, effSize)
                                    tokens.add(
                                        LineItem.TextItem(
                                            text = chunk, font = font, fontSizePt = effSize,
                                            rawFontSizePt = run.fontSizePt, colorHex = run.colorHex,
                                            highlightHex = run.highlightHex, underline = run.underline,
                                            strike = run.strike, yOffsetPt = yOffset, widthPt = cw,
                                            ascentPt = run.fontSizePt * 0.85f, descentPt = run.fontSizePt * 0.25f
                                        )
                                    )
                                    start = end
                                }
                            } else {
                                tokens.add(
                                    LineItem.TextItem(
                                        text = part, font = font, fontSizePt = effSize,
                                        rawFontSizePt = run.fontSizePt, colorHex = run.colorHex,
                                        highlightHex = run.highlightHex, underline = run.underline,
                                        strike = run.strike, yOffsetPt = yOffset, widthPt = w,
                                        ascentPt = run.fontSizePt * 0.85f, descentPt = run.fontSizePt * 0.25f
                                    )
                                )
                            }
                        }
                    }
                }
                is DocxRun.TabRun -> {
                    tokens.add(LineItem.TabItem(widthPt = 36f, ascentPt = run.fontSizePt * 0.85f, descentPt = run.fontSizePt * 0.25f))
                }
                is DocxRun.LineBreakRun -> {
                    tokens.add(hardBreakToken)
                }
                is DocxRun.ImageRun -> {
                    val img = rc.getImage(run.mediaPath)
                    if (img != null) {
                        var w = run.widthPt
                        var h = run.heightPt
                        if (w > maxWidth && w > 0f) {
                            val scale = maxWidth / w
                            w *= scale
                            h *= scale
                        }
                        val maxImgH = (rc.setup.heightPt - rc.setup.marginTopPt - rc.setup.marginBottomPt - 16f).coerceAtLeast(48f)
                        if (h > maxImgH && h > 0f) {
                            val scale = maxImgH / h
                            w *= scale
                            h *= scale
                        }
                        tokens.add(LineItem.ImageItem(img, w, h))
                    }
                }
            }
        }

        if (tokens.isEmpty()) {
            val defaultSize = p.listMarkerStyle?.fontSizePt ?: 11f
            val h = p.exactLineHeightPt ?: (defaultSize * p.lineSpacingMultiplier)
            return listOf(VisualLine(emptyList(), 0f, h, defaultSize * 0.85f, defaultSize * 0.25f, endsWithHardBreak = true))
        }

        val lines = mutableListOf<VisualLine>()
        var current = mutableListOf<LineItem>()
        var currentW = 0f

        fun flushLine(hardBreak: Boolean) {
            // Trim trailing spaces
            while (current.isNotEmpty() && current.last() is LineItem.SpaceItem) {
                currentW -= current.removeAt(current.lastIndex).widthPt
            }
            val maxAsc = current.maxOfOrNull { it.ascentPt } ?: (11f * 0.85f)
            val maxDesc = current.maxOfOrNull { it.descentPt } ?: (11f * 0.25f)
            val maxTextSize = current.mapNotNull {
                when (it) {
                    is LineItem.TextItem -> it.rawFontSizePt
                    is LineItem.SpaceItem -> it.fontSizePt
                    else -> null
                }
            }.maxOrNull() ?: 11f
            val baseH = p.exactLineHeightPt ?: (maxTextSize * p.lineSpacingMultiplier)
            val hasImage = current.any { it is LineItem.ImageItem }
            val lineH = if (hasImage) max(baseH, maxAsc + maxDesc + 2f) else max(baseH, maxAsc + maxDesc)
            lines.add(VisualLine(current.toList(), currentW, lineH, maxAsc, maxDesc, hardBreak))
            current = mutableListOf()
            currentW = 0f
        }

        for (tok in tokens) {
            if (tok === hardBreakToken) {
                flushLine(hardBreak = true)
                continue
            }
            val item = tok as LineItem
            val lineLimit = if (lines.isEmpty()) (maxWidth - p.firstLineIndentPt).coerceAtLeast(16f) else maxWidth

            if (item is LineItem.TabItem) {
                val tabGrid = 36f
                val nextStop = ((currentW / tabGrid).toInt() + 1) * tabGrid
                val tabW = (nextStop - currentW).coerceAtLeast(8f)
                if (currentW + tabW > lineLimit && current.isNotEmpty()) {
                    flushLine(hardBreak = false)
                } else {
                    current.add(LineItem.TabItem(tabW, item.ascentPt, item.descentPt))
                    currentW += tabW
                }
                continue
            }

            if (item is LineItem.SpaceItem) {
                if (current.isEmpty()) continue
                if (currentW + item.widthPt <= lineLimit) {
                    current.add(item)
                    currentW += item.widthPt
                } else {
                    flushLine(hardBreak = false)
                }
                continue
            }

            if (currentW + item.widthPt > lineLimit && current.isNotEmpty()) {
                flushLine(hardBreak = false)
            }
            current.add(item)
            currentW += item.widthPt
        }
        if (current.isNotEmpty()) {
            flushLine(hardBreak = true)
        }
        if (canCache) {
            rc.paragraphLayoutCache[p] = maxWidth to lines
        }
        return lines
    }

    private fun drawVisualLine(
        line: VisualLine,
        xStart: Float,
        availableWidth: Float,
        topY: Float,
        align: DocxAlign,
        cs: PDPageContentStream,
        rc: RenderContext
    ) {
        val extra = (availableWidth - line.widthPt).coerceAtLeast(0f)
        val xOffset = when (align) {
            DocxAlign.CENTER -> extra / 2f
            DocxAlign.RIGHT -> extra
            else -> 0f
        }
        val spaceCount = line.items.count { it is LineItem.SpaceItem }
        val extraPerSpace = if (align == DocxAlign.JUSTIFY && spaceCount > 0) extra / spaceCount else 0f

        var x = xStart + xOffset
        val baselineY = topY - line.maxAscentPt

        for (item in line.items) {
            when (item) {
                is LineItem.TabItem -> {
                    x += item.widthPt
                }
                is LineItem.ImageItem -> {
                    val imgY = topY - item.heightPt
                    cs.drawImage(item.image, x, imgY, item.widthPt, item.heightPt)
                    x += item.widthPt
                }
                is LineItem.SpaceItem -> {
                    val w = item.widthPt + extraPerSpace
                    if (item.highlightHex != null) {
                        drawFilledRect(cs, x, baselineY - item.descentPt, w, item.ascentPt + item.descentPt, item.highlightHex)
                    }
                    if (item.underline) {
                        setStrokingHex(cs, item.colorHex)
                        cs.setLineWidth(max(0.5f, item.fontSizePt * 0.06f))
                        val uy = baselineY - item.fontSizePt * 0.14f
                        cs.moveTo(x, uy)
                        cs.lineTo(x + w, uy)
                        cs.stroke()
                    }
                    if (item.strike) {
                        setStrokingHex(cs, item.colorHex)
                        cs.setLineWidth(max(0.5f, item.fontSizePt * 0.06f))
                        val sy = baselineY + item.fontSizePt * 0.28f
                        cs.moveTo(x, sy)
                        cs.lineTo(x + w, sy)
                        cs.stroke()
                    }
                    x += w
                }
                is LineItem.TextItem -> {
                    if (item.highlightHex != null) {
                        drawFilledRect(cs, x, baselineY - item.descentPt, item.widthPt, item.ascentPt + item.descentPt, item.highlightHex)
                    }
                    if (item.text.isNotEmpty()) {
                        setNonStrokingHex(cs, item.colorHex)
                        cs.beginText()
                        cs.setFont(item.font, item.fontSizePt)
                        cs.newLineAtOffset(x, baselineY + item.yOffsetPt)
                        cs.showText(item.text)
                        cs.endText()
                    }
                    if (item.underline) {
                        setStrokingHex(cs, item.colorHex)
                        cs.setLineWidth(max(0.5f, item.fontSizePt * 0.06f))
                        val uy = baselineY + item.yOffsetPt - item.fontSizePt * 0.14f
                        cs.moveTo(x, uy)
                        cs.lineTo(x + item.widthPt, uy)
                        cs.stroke()
                    }
                    if (item.strike) {
                        setStrokingHex(cs, item.colorHex)
                        cs.setLineWidth(max(0.5f, item.fontSizePt * 0.06f))
                        val sy = baselineY + item.yOffsetPt + item.fontSizePt * 0.28f
                        cs.moveTo(x, sy)
                        cs.lineTo(x + item.widthPt, sy)
                        cs.stroke()
                    }
                    x += item.widthPt
                }
            }
        }
    }

    private fun drawFilledRect(
        cs: PDPageContentStream,
        x: Float,
        y: Float,
        w: Float,
        h: Float,
        hex: String
    ) {
        if (w <= 0f || h <= 0f) return
        setNonStrokingHex(cs, hex)
        cs.addRect(x, y, w, h)
        cs.fill()
    }

    private fun drawBordersRect(
        cs: PDPageContentStream,
        x: Float,
        bottomY: Float,
        w: Float,
        h: Float,
        borders: DocxBorders
    ) {
        val topY = bottomY + h
        borders.top?.takeIf { it.isVisible }?.let { b ->
            setStrokingHex(cs, b.colorHex)
            cs.setLineWidth(b.widthPt)
            cs.moveTo(x, topY)
            cs.lineTo(x + w, topY)
            cs.stroke()
        }
        borders.bottom?.takeIf { it.isVisible }?.let { b ->
            setStrokingHex(cs, b.colorHex)
            cs.setLineWidth(b.widthPt)
            cs.moveTo(x, bottomY)
            cs.lineTo(x + w, bottomY)
            cs.stroke()
        }
        borders.left?.takeIf { it.isVisible }?.let { b ->
            setStrokingHex(cs, b.colorHex)
            cs.setLineWidth(b.widthPt)
            cs.moveTo(x, bottomY)
            cs.lineTo(x, topY)
            cs.stroke()
        }
        borders.right?.takeIf { it.isVisible }?.let { b ->
            setStrokingHex(cs, b.colorHex)
            cs.setLineWidth(b.widthPt)
            cs.moveTo(x + w, bottomY)
            cs.lineTo(x + w, topY)
            cs.stroke()
        }
    }

    private fun setNonStrokingHex(cs: PDPageContentStream, hex: String) {
        val (r, g, b) = parseHexRgb(hex)
        cs.setNonStrokingColor(r, g, b)
    }

    private fun setStrokingHex(cs: PDPageContentStream, hex: String) {
        val (r, g, b) = parseHexRgb(hex)
        cs.setStrokingColor(r, g, b)
    }

    private fun parseHexRgb(hex: String): Triple<Float, Float, Float> {
        val clean = hex.removePrefix("#").trim()
        val parsed = if (clean.length == 6) clean.toIntOrNull(16) ?: 0 else 0
        val r = ((parsed shr 16) and 0xFF) / 255f
        val g = ((parsed shr 8) and 0xFF) / 255f
        val b = (parsed and 0xFF) / 255f
        return Triple(r, g, b)
    }

    private fun tokenizeTextWithSpaces(text: String): List<String> {
        if (text.isEmpty()) return emptyList()
        val out = mutableListOf<String>()
        var i = 0
        while (i < text.length) {
            val isSpace = text[i] == ' '
            val start = i
            while (i < text.length && (text[i] == ' ') == isSpace) {
                i++
            }
            out.add(text.substring(start, i))
        }
        return out
    }
}
