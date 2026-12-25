package id.madko.madtools.engine.xlsx

import android.content.Context
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import id.madko.madtools.engine.docx.DocxAlign
import id.madko.madtools.engine.docx.DocxFontCategory
import id.madko.madtools.engine.docx.DocxFontRegistry
import id.madko.madtools.engine.docx.DocxVAlign
import java.io.File
import kotlin.math.max
import kotlin.math.min

class XlsxToPdfRenderer {

    fun render(workbook: XlsxWorkbook, outputPdf: File, context: Context? = null) {
        PDDocument().use { doc ->
            val fonts = DocxFontRegistry(doc, context)
            val sheets = workbook.sheets
            if (sheets.isEmpty() || sheets.all { it.rowCount == 0 || it.colCount == 0 }) {
                val page = PDPage(PDRectangle.A4)
                doc.addPage(page)
                doc.save(outputPdf)
                return
            }

            val showSheetTitle = sheets.size > 1
            for (sheet in sheets) {
                if (sheet.rowCount == 0 || sheet.colCount == 0) continue
                renderSheet(doc, fonts, sheet, showSheetTitle)
            }
            doc.save(outputPdf)
        }
    }

    private fun renderSheet(
        doc: PDDocument,
        fonts: DocxFontRegistry,
        sheet: XlsxSheet,
        showSheetTitle: Boolean
    ) {
        val margin = 32f
        val rawTotalW = sheet.colWidthsPt.sum().coerceAtLeast(1f)
        val portraitAvailW = PDRectangle.A4.width - margin * 2
        val useLandscape = sheet.isLandscape || rawTotalW > portraitAvailW * 1.12f

        val pageRect = if (useLandscape) {
            PDRectangle(PDRectangle.A4.height, PDRectangle.A4.width)
        } else {
            PDRectangle.A4
        }
        val availW = pageRect.width - margin * 2
        val scaleX = min(1f, availW / rawTotalW)
        val fontScale = scaleX.coerceIn(0.68f, 1f)
        val colWidths = FloatArray(sheet.colCount) { c -> sheet.colWidthsPt[c] * scaleX }
        val colOffsets = FloatArray(sheet.colCount + 1)
        for (c in 0 until sheet.colCount) {
            colOffsets[c + 1] = colOffsets[c] + colWidths[c]
        }

        val mergeAnchorMap = HashMap<Pair<Int, Int>, XlsxMergeRange>()
        val coveredByMerge = HashSet<Pair<Int, Int>>()
        for (m in sheet.merges) {
            mergeAnchorMap[m.startRow to m.startCol] = m
            for (r in m.startRow..m.endRow) {
                for (c in m.startCol..m.endCol) {
                    if (r != m.startRow || c != m.startCol) {
                        coveredByMerge.add(r to c)
                    }
                }
            }
        }

        val padX = 3.5f
        val padY = 2.5f
        val wrappedCellCache = HashMap<Pair<Int, Int>, List<String>>()
        val rowHeights = FloatArray(sheet.rowCount) { r ->
            var h = sheet.rowHeightsPt[r] ?: 16f
            for (c in 0 until sheet.colCount) {
                if ((r to c) in coveredByMerge) continue
                val cell = sheet.cells[r to c] ?: continue
                val merge = mergeAnchorMap[r to c]
                if (merge != null && merge.endRow > merge.startRow) continue
                val spanEndCol = (merge?.endCol ?: c).coerceAtMost(sheet.colCount - 1)
                val cellW = (colOffsets[spanEndCol + 1] - colOffsets[c] - padX * 2).coerceAtLeast(10f)
                val fontSize = (cell.style.font.sizePt * fontScale).coerceIn(6f, 48f)
                val pdfFont = fonts.getFont(cell.style.font.category, cell.style.font.bold, cell.style.font.italic)
                val lines = wrapCellText(cell.text, pdfFont, fontSize, cellW, cell.style.wrapText || cell.text.contains('\n'), fonts)
                wrappedCellCache[r to c] = lines
                val neededH = lines.size * (fontSize * 1.25f) + padY * 2
                if (neededH > h) h = neededH
            }
            h.coerceAtLeast(14f)
        }

        val repeatHeaderRow = sheet.rowCount > 2 && (0 until sheet.colCount).any { c ->
            val st = sheet.cells[0 to c]?.style ?: return@any false
            st.font.bold || st.fillHex != null
        }

        var page = PDPage(pageRect)
        doc.addPage(page)
        var cs = PDPageContentStream(doc, page)
        var cursorY = pageRect.height - margin

        fun drawSheetHeaderTitle() {
            if (!showSheetTitle) return
            val titleFont = fonts.getFont(DocxFontCategory.SANS, bold = true, italic = false)
            val safeName = fonts.sanitizeForFont(titleFont, sheet.name)
            if (safeName.isNotEmpty()) {
                setNonStrokingHex(cs, "334155")
                cs.beginText()
                cs.setFont(titleFont, 10f)
                cs.newLineAtOffset(margin, cursorY - 9f)
                cs.showText(safeName)
                cs.endText()
                cursorY -= 16f
            }
        }

        fun drawRow(r: Int, topY: Float) {
            val rowH = rowHeights[r]

            for (c in 0 until sheet.colCount) {
                if ((r to c) in coveredByMerge) continue
                val cell = sheet.cells[r to c]
                val merge = mergeAnchorMap[r to c]
                val endCol = (merge?.endCol ?: c).coerceAtMost(sheet.colCount - 1)
                val endRow = (merge?.endRow ?: r).coerceAtMost(sheet.rowCount - 1)

                val x = margin + colOffsets[c]
                val w = colOffsets[endCol + 1] - colOffsets[c]
                var totalH = rowH
                if (endRow > r) {
                    for (mr in (r + 1)..endRow) totalH += rowHeights[mr]
                }
                val cellBottomY = topY - totalH

                val style = cell?.style ?: XlsxCellStyle()
                if (style.fillHex != null) {
                    setNonStrokingHex(cs, style.fillHex)
                    cs.addRect(x, cellBottomY, w, totalH)
                    cs.fill()
                }

                val borders = style.borders
                drawSide(cs, borders?.top, sheet.showGridLines, x, topY, x + w, topY)
                drawSide(cs, borders?.bottom, sheet.showGridLines, x, cellBottomY, x + w, cellBottomY)
                drawSide(cs, borders?.left, sheet.showGridLines, x, cellBottomY, x, topY)
                drawSide(cs, borders?.right, sheet.showGridLines, x + w, cellBottomY, x + w, topY)

                if (cell != null && cell.text.isNotEmpty()) {
                    val fontSize = (style.font.sizePt * fontScale).coerceIn(6f, 48f)
                    val pdfFont = fonts.getFont(style.font.category, style.font.bold, style.font.italic)
                    val innerW = (w - padX * 2).coerceAtLeast(4f)
                    val lines = wrappedCellCache[r to c] ?: wrapCellText(
                        cell.text,
                        pdfFont,
                        fontSize,
                        innerW,
                        style.wrapText || cell.text.contains('\n'),
                        fonts
                    )
                    val lineH = fontSize * 1.25f
                    val blockH = lines.size * lineH
                    val availInnerH = (totalH - padY * 2).coerceAtLeast(lineH)
                    val vOffset = when (style.vAlign) {
                        DocxVAlign.TOP -> 0f
                        DocxVAlign.CENTER -> ((availInnerH - blockH) / 2f).coerceAtLeast(0f)
                        DocxVAlign.BOTTOM -> (availInnerH - blockH).coerceAtLeast(0f)
                    }
                    val effAlign = style.hAlign ?: if (cell.isNumeric) DocxAlign.RIGHT else DocxAlign.LEFT

                    cs.saveGraphicsState()
                    cs.addRect(x + 1f, cellBottomY + 1f, (w - 2f).coerceAtLeast(1f), (totalH - 2f).coerceAtLeast(1f))
                    cs.clip()

                    var lineTopY = topY - padY - vOffset
                    for (line in lines) {
                        if (line.isNotEmpty()) {
                            val textW = fonts.measureSanitizedWidth(pdfFont, line, fontSize)
                            val tx = when (effAlign) {
                                DocxAlign.CENTER -> x + padX + ((innerW - textW) / 2f).coerceAtLeast(0f)
                                DocxAlign.RIGHT -> x + padX + (innerW - textW).coerceAtLeast(0f)
                                else -> x + padX
                            }
                            val baselineY = lineTopY - fontSize * 0.88f
                            setNonStrokingHex(cs, style.font.colorHex)
                            cs.beginText()
                            cs.setFont(pdfFont, fontSize)
                            cs.newLineAtOffset(tx, baselineY)
                            cs.showText(line)
                            cs.endText()

                            if (style.font.underline) {
                                setStrokingHex(cs, style.font.colorHex)
                                cs.setLineWidth(max(0.4f, fontSize * 0.06f))
                                val uy = baselineY - fontSize * 0.14f
                                cs.moveTo(tx, uy)
                                cs.lineTo(tx + textW, uy)
                                cs.stroke()
                            }
                            if (style.font.strike) {
                                setStrokingHex(cs, style.font.colorHex)
                                cs.setLineWidth(max(0.4f, fontSize * 0.06f))
                                val sy = baselineY + fontSize * 0.28f
                                cs.moveTo(tx, sy)
                                cs.lineTo(tx + textW, sy)
                                cs.stroke()
                            }
                        }
                        lineTopY -= lineH
                    }
                    cs.restoreGraphicsState()
                }
            }
        }

        try {
            drawSheetHeaderTitle()

            for (r in 0 until sheet.rowCount) {
                val rowH = rowHeights[r]
                if (cursorY - rowH < margin && cursorY < pageRect.height - margin - 20f) {
                    cs.close()
                    page = PDPage(pageRect)
                    doc.addPage(page)
                    cs = PDPageContentStream(doc, page)
                    cursorY = pageRect.height - margin
                    drawSheetHeaderTitle()
                    if (repeatHeaderRow && r > 0) {
                        drawRow(0, cursorY)
                        cursorY -= rowHeights[0]
                    }
                }
                drawRow(r, cursorY)
                cursorY -= rowH
            }
        } finally {
            runCatching { cs.close() }
        }
    }

    private fun drawSide(
        cs: PDPageContentStream,
        border: XlsxBorder?,
        showGridLines: Boolean,
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float
    ) {
        if (border != null && border.isVisible) {
            setStrokingHex(cs, border.colorHex)
            cs.setLineWidth(border.widthPt)
            if (border.isDashed) {
                cs.setLineDashPattern(floatArrayOf(2.5f, 2f), 0f)
            }
            cs.moveTo(x1, y1)
            cs.lineTo(x2, y2)
            cs.stroke()
            if (border.isDashed) {
                cs.setLineDashPattern(floatArrayOf(), 0f)
            }
        } else if (showGridLines) {
            setStrokingHex(cs, "E2E8F0")
            cs.setLineWidth(0.35f)
            cs.moveTo(x1, y1)
            cs.lineTo(x2, y2)
            cs.stroke()
        }
    }

    private fun wrapCellText(
        text: String,
        font: PDFont,
        fontSize: Float,
        maxWidth: Float,
        allowWrap: Boolean,
        fonts: DocxFontRegistry
    ): List<String> {
        val safeText = fonts.sanitizeForFont(font, text)
        val rawLines = safeText.split('\n')
        if (!allowWrap) return rawLines
        val out = mutableListOf<String>()
        for (raw in rawLines) {
            val words = raw.split(' ')
            var cur = StringBuilder()
            for (word in words) {
                val cand = if (cur.isEmpty()) word else "$cur $word"
                if (fonts.measureSanitizedWidth(font, cand, fontSize) > maxWidth && cur.isNotEmpty()) {
                    out.add(cur.toString())
                    cur = StringBuilder(word)
                } else {
                    cur = StringBuilder(cand)
                }
            }
            out.add(cur.toString())
        }
        return out.ifEmpty { listOf("") }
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
        return Triple(
            ((parsed shr 16) and 0xFF) / 255f,
            ((parsed shr 8) and 0xFF) / 255f,
            (parsed and 0xFF) / 255f
        )
    }
}
