package id.madko.madtools.engine.xlsx

import android.graphics.Path
import android.graphics.PointF
import com.tom_roush.pdfbox.contentstream.PDFGraphicsStreamEngine
import com.tom_roush.pdfbox.contentstream.operator.color.SetNonStrokingColor
import com.tom_roush.pdfbox.contentstream.operator.color.SetNonStrokingColorN
import com.tom_roush.pdfbox.contentstream.operator.color.SetNonStrokingColorSpace
import com.tom_roush.pdfbox.contentstream.operator.color.SetNonStrokingDeviceCMYKColor
import com.tom_roush.pdfbox.contentstream.operator.color.SetNonStrokingDeviceGrayColor
import com.tom_roush.pdfbox.contentstream.operator.color.SetNonStrokingDeviceRGBColor
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImage
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import id.madko.madtools.engine.PdfToExcelMode
import id.madko.madtools.engine.pdfMemorySetting
import id.madko.madtools.engine.docx.DocxFontCategory
import id.madko.madtools.engine.docx.DocxFontRegistry
import java.io.File
import java.io.FileOutputStream
import java.util.IdentityHashMap
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

class PdfToXlsxConverter {

    private data class FilledRect(
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float,
        val fillHex: String
    )

    private data class StrokedLine(
        val x1: Float,
        val y1: Float,
        val x2: Float,
        val y2: Float,
        val colorHex: String,
        val widthPt: Float
    ) {
        val isHorizontal: Boolean get() = abs(y1 - y2) <= 1.8f
        val isVertical: Boolean get() = abs(x1 - x2) <= 1.8f
    }

    private data class Span(
        val x: Float,
        val y: Float,
        val right: Float,
        val height: Float,
        val fontSize: Float,
        val fontName: String,
        val isBold: Boolean,
        val isItalic: Boolean,
        val textColorHex: String,
        val text: String
    )

    private data class CellInfo(
        val x: Float,
        val right: Float,
        val y: Float,
        val height: Float,
        val text: String,
        val fontName: String,
        val fontSize: Float,
        val isBold: Boolean,
        val isItalic: Boolean,
        val textColorHex: String
    )

    private data class RowLine(
        val y: Float,
        val height: Float,
        val cells: List<CellInfo>,
        val isHeaderLike: Boolean
    )

    private data class BorderSpec(
        val style: String,
        val colorHex: String
    )

    private data class FontKey(
        val name: String,
        val sizePt: Int,
        val bold: Boolean,
        val italic: Boolean,
        val colorHex: String
    )

    private data class BorderKey(
        val top: BorderSpec?,
        val bottom: BorderSpec?,
        val left: BorderSpec?,
        val right: BorderSpec?
    )

    private data class XfKey(
        val fontId: Int,
        val fillId: Int,
        val borderId: Int,
        val hAlign: String?
    )

    private data class StyledCellOutput(
        val text: String,
        val isNumeric: Boolean,
        val styleId: Int
    )

    private class DynamicStyleRegistry {
        private val fontList = mutableListOf(FontKey("Calibri", 11, false, false, "000000"))
        private val fontMap = hashMapOf(fontList[0] to 0)

        // Excel requires fill[0]=none and fill[1]=gray125
        private val fillList = mutableListOf<String?>()
        private val fillMap = HashMap<String, Int>()

        private val emptyBorder = BorderKey(null, null, null, null)
        private val borderList = mutableListOf(emptyBorder)
        private val borderMap = hashMapOf(emptyBorder to 0)

        private val xfList = mutableListOf(XfKey(0, 0, 0, null))
        private val xfMap = hashMapOf(xfList[0] to 0)

        fun registerStyle(
            font: FontKey,
            fillHex: String?,
            borders: BorderKey,
            hAlign: String?
        ): Int {
            val fontId = fontMap.getOrPut(font) {
                fontList.add(font)
                fontList.lastIndex
            }
            val cleanFill = fillHex?.uppercase()?.takeIf { it.length == 6 && it != "FFFFFF" }
            val fillId = if (cleanFill == null) {
                0
            } else {
                fillMap.getOrPut(cleanFill) {
                    fillList.add(cleanFill)
                    fillList.lastIndex + 2 // offset by none + gray125
                }
            }
            val borderId = borderMap.getOrPut(borders) {
                borderList.add(borders)
                borderList.lastIndex
            }
            val key = XfKey(fontId, fillId, borderId, hAlign)
            return xfMap.getOrPut(key) {
                xfList.add(key)
                xfList.lastIndex
            }
        }

        fun toXml(): String = buildString {
            append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
            append("""<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")

            append("""<fonts count="${fontList.size}">""")
            fontList.forEach { f ->
                append("<font>")
                if (f.bold) append("<b/>")
                if (f.italic) append("<i/>")
                append("""<sz val="${f.sizePt}"/>""")
                append("""<color rgb="FF${f.colorHex}"/>""")
                append("""<name val="${escapeXml(f.name)}"/>""")
                append("</font>")
            }
            append("</fonts>")

            append("""<fills count="${fillList.size + 2}">""")
            append("""<fill><patternFill patternType="none"/></fill>""")
            append("""<fill><patternFill patternType="gray125"/></fill>""")
            fillList.forEach { hex ->
                append("""<fill><patternFill patternType="solid"><fgColor rgb="FF$hex"/></patternFill></fill>""")
            }
            append("</fills>")

            append("""<borders count="${borderList.size}">""")
            borderList.forEach { b ->
                append("<border>")
                appendBorderSide("left", b.left)
                appendBorderSide("right", b.right)
                appendBorderSide("top", b.top)
                appendBorderSide("bottom", b.bottom)
                append("<diagonal/>")
                append("</border>")
            }
            append("</borders>")

            append("""<cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>""")
            append("""<cellXfs count="${xfList.size}">""")
            xfList.forEach { xf ->
                append("""<xf numFmtId="0" fontId="${xf.fontId}" fillId="${xf.fillId}" borderId="${xf.borderId}" xfId="0"""")
                append(""" applyFont="1"""")
                if (xf.fillId > 0) append(""" applyFill="1"""")
                if (xf.borderId > 0) append(""" applyBorder="1"""")
                if (xf.hAlign != null) {
                    append(""" applyAlignment="1"><alignment horizontal="${xf.hAlign}" vertical="center"/></xf>""")
                } else {
                    append("""><alignment vertical="center"/></xf>""")
                }
            }
            append("</cellXfs></styleSheet>")
        }

        private fun StringBuilder.appendBorderSide(tag: String, spec: BorderSpec?) {
            if (spec == null) {
                append("<$tag/>")
            } else {
                append("""<$tag style="${spec.style}"><color rgb="FF${spec.colorHex}"/></$tag>""")
            }
        }
    }

    private class PageVectorExtractor(page: PDPage) : PDFGraphicsStreamEngine(page) {
        private val mediaBox = page.mediaBox
        private val pageW = mediaBox?.width ?: 595.28f
        private val pageH = mediaBox?.height ?: 841.89f
        private val originX = mediaBox?.lowerLeftX ?: 0f
        private val topY = mediaBox?.upperRightY ?: pageH

        val filledRects = mutableListOf<FilledRect>()
        val strokedLines = mutableListOf<StrokedLine>()

        private val pendingRects = mutableListOf<Triple<Float, Float, FloatArray>>() // [left, top, right, bottom]
        private val pendingSegments = mutableListOf<FloatArray>() // [x1, y1, x2, y2]
        private var currentPoint = PointF(0f, 0f)
        private var subpathStart = PointF(0f, 0f)

        private fun toTopDown(x: Float, y: Float): Pair<Float, Float> =
            (x - originX) to (topY - y)

        override fun appendRectangle(p0: PointF, p1: PointF, p2: PointF, p3: PointF) {
            val pts = listOf(p0, p1, p2, p3).map { toTopDown(it.x, it.y) }
            val left = pts.minOf { it.first }
            val right = pts.maxOf { it.first }
            val top = pts.minOf { it.second }
            val bottom = pts.maxOf { it.second }
            pendingRects.add(Triple(left, top, floatArrayOf(right, bottom)))
        }

        override fun moveTo(x: Float, y: Float) {
            val (tx, ty) = toTopDown(x, y)
            currentPoint = PointF(tx, ty)
            subpathStart = PointF(tx, ty)
        }

        override fun lineTo(x: Float, y: Float) {
            val (tx, ty) = toTopDown(x, y)
            pendingSegments.add(floatArrayOf(currentPoint.x, currentPoint.y, tx, ty))
            currentPoint = PointF(tx, ty)
        }

        override fun closePath() {
            if (abs(currentPoint.x - subpathStart.x) > 0.5f || abs(currentPoint.y - subpathStart.y) > 0.5f) {
                pendingSegments.add(floatArrayOf(currentPoint.x, currentPoint.y, subpathStart.x, subpathStart.y))
            }
            currentPoint = PointF(subpathStart.x, subpathStart.y)
        }

        override fun strokePath() {
            commitStrokes()
            clearPath()
        }

        override fun fillPath(windingRule: Path.FillType?) {
            commitFills()
            clearPath()
        }

        override fun fillAndStrokePath(windingRule: Path.FillType?) {
            commitFills()
            commitStrokes()
            clearPath()
        }

        override fun endPath() {
            clearPath()
        }

        private fun commitFills() {
            val hex = runCatching {
                val rgb = graphicsState.nonStrokingColor.toRGB() and 0xFFFFFF
                "%06X".format(rgb)
            }.getOrNull() ?: return

            for ((left, top, rb) in pendingRects) {
                val right = rb[0]
                val bottom = rb[1]
                val w = right - left
                val h = bottom - top
                val isPageBackground = w > pageW * 0.92f && h > pageH * 0.92f
                if (isPageBackground) continue

                if (h in 0.1f..3.5f && w >= 10f) {
                    val midY = (top + bottom) * 0.5f
                    strokedLines.add(StrokedLine(left, midY, right, midY, hex, h.coerceAtLeast(0.5f)))
                } else if (w in 0.1f..3.5f && h >= 8f) {
                    val midX = (left + right) * 0.5f
                    strokedLines.add(StrokedLine(midX, top, midX, bottom, hex, w.coerceAtLeast(0.5f)))
                } else if (w >= 10f && h >= 8f) {
                    filledRects.add(FilledRect(left, top, right, bottom, hex))
                }
            }
        }

        private fun commitStrokes() {
            val hex = runCatching {
                val rgb = graphicsState.strokingColor.toRGB() and 0xFFFFFF
                "%06X".format(rgb)
            }.getOrNull() ?: return
            val lw = graphicsState.lineWidth.coerceAtLeast(0.4f)

            for (seg in pendingSegments) {
                val x1 = min(seg[0], seg[2])
                val x2 = max(seg[0], seg[2])
                val y1 = min(seg[1], seg[3])
                val y2 = max(seg[1], seg[3])
                if ((x2 - x1) >= 8f && (y2 - y1) <= 1.8f) {
                    strokedLines.add(StrokedLine(x1, (y1 + y2) * 0.5f, x2, (y1 + y2) * 0.5f, hex, lw))
                } else if ((y2 - y1) >= 8f && (x2 - x1) <= 1.8f) {
                    strokedLines.add(StrokedLine((x1 + x2) * 0.5f, y1, (x1 + x2) * 0.5f, y2, hex, lw))
                }
            }
            for ((left, top, rb) in pendingRects) {
                val right = rb[0]
                val bottom = rb[1]
                if ((right - left) >= 8f && (bottom - top) >= 8f) {
                    strokedLines.add(StrokedLine(left, top, right, top, hex, lw))
                    strokedLines.add(StrokedLine(left, bottom, right, bottom, hex, lw))
                    strokedLines.add(StrokedLine(left, top, left, bottom, hex, lw))
                    strokedLines.add(StrokedLine(right, top, right, bottom, hex, lw))
                }
            }
        }

        private fun clearPath() {
            pendingRects.clear()
            pendingSegments.clear()
        }

        override fun drawImage(pdImage: PDImage?) = Unit
        override fun clip(windingRule: Path.FillType?) = Unit
        override fun curveTo(x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float) {
            val (tx, ty) = toTopDown(x3, y3)
            currentPoint = PointF(tx, ty)
        }
        override fun getCurrentPoint(): PointF = currentPoint
        override fun shadingFill(shadingName: COSName?) = Unit
    }

    private class PageTableExtractor : PDFTextStripper() {
        private val rawSpans = mutableListOf<Span>()
        private val textColors = IdentityHashMap<TextPosition, String>()

        init {
            sortByPosition = true
            addOperator(SetNonStrokingColorSpace())
            addOperator(SetNonStrokingDeviceGrayColor())
            addOperator(SetNonStrokingDeviceRGBColor())
            addOperator(SetNonStrokingDeviceCMYKColor())
            addOperator(SetNonStrokingColor())
            addOperator(SetNonStrokingColorN())
        }

        override fun processTextPosition(text: TextPosition) {
            val colorHex = runCatching {
                val rgb = graphicsState.nonStrokingColor.toRGB() and 0xFFFFFF
                "%06X".format(rgb)
            }.getOrDefault("000000")
            textColors[text] = colorHex
            super.processTextPosition(text)
        }

        override fun writeString(text: String?, textPositions: MutableList<TextPosition>?) {
            if (textPositions.isNullOrEmpty()) return
            var curText = StringBuilder()
            var curX = 0f
            var curY = 0f
            var curRight = 0f
            var curH = 0f
            var curSize = 10f
            var curFontName = ""
            var curBold = false
            var curItalic = false
            var curColor = "000000"
            var active = false

            fun flush() {
                if (!active) return
                val t = curText.toString().trim()
                if (t.isNotEmpty()) {
                    rawSpans.add(
                        Span(
                            x = curX,
                            y = curY,
                            right = curRight,
                            height = curH.coerceAtLeast(6f),
                            fontSize = curSize,
                            fontName = curFontName,
                            isBold = curBold,
                            isItalic = curItalic,
                            textColorHex = curColor,
                            text = t
                        )
                    )
                }
                curText = StringBuilder()
                active = false
            }

            for (pos in textPositions) {
                val u = pos.unicode ?: continue
                if (u.isEmpty() || u == "\u0000") continue
                val x = pos.xDirAdj
                val y = pos.yDirAdj
                val w = pos.widthDirAdj
                val h = max(pos.heightDir, pos.fontSizeInPt)
                val sz = pos.fontSizeInPt.takeIf { it > 0.5f && it < 200f } ?: 10f
                val rawFont = pos.font?.name.orEmpty()
                val name = rawFont.lowercase()
                val bold = "bold" in name || "black" in name || "semibold" in name || "heavy" in name
                val italic = "italic" in name || "oblique" in name
                val colorHex = textColors[pos] ?: "000000"

                if (!active) {
                    active = true
                    curX = x; curY = y; curRight = x + w; curH = h
                    curSize = sz; curFontName = rawFont; curBold = bold; curItalic = italic; curColor = colorHex
                    curText.append(u)
                } else {
                    val spaceW = pos.widthOfSpace.takeIf { it > 0.5f } ?: (sz * 0.3f)
                    val gap = x - curRight
                    if (gap > max(11f, spaceW * 2.2f)) {
                        flush()
                        active = true
                        curX = x; curY = y; curRight = x + w; curH = h
                        curSize = sz; curFontName = rawFont; curBold = bold; curItalic = italic; curColor = colorHex
                        curText.append(u)
                    } else {
                        if (gap > spaceW * 0.45f && !curText.endsWith(" ") && !u.startsWith(" ")) {
                            curText.append(' ')
                        }
                        curText.append(u)
                        curRight = max(curRight, x + w)
                        curH = max(curH, h)
                        curBold = curBold || bold
                    }
                }
            }
            flush()
        }

        fun extractRows(): List<RowLine> {
            if (rawSpans.isEmpty()) return emptyList()
            val sorted = rawSpans.sortedWith(compareBy<Span> { it.y }.thenBy { it.x })
            val groups = mutableListOf<MutableList<Span>>()
            val ys = mutableListOf<Float>()
            val hs = mutableListOf<Float>()

            for (sp in sorted) {
                var idx = -1
                for (i in groups.indices) {
                    val tol = max(3f, max(hs[i], sp.height) * 0.45f)
                    if (abs(sp.y - ys[i]) <= tol) {
                        idx = i
                        break
                    }
                }
                if (idx >= 0) {
                    groups[idx].add(sp)
                    ys[idx] = groups[idx].map { it.y }.average().toFloat()
                    hs[idx] = max(hs[idx], sp.height)
                } else {
                    groups.add(mutableListOf(sp))
                    ys.add(sp.y)
                    hs.add(sp.height)
                }
            }

            return groups.map { group ->
                val byX = group.sortedBy { it.x }
                val cells = mutableListOf<CellInfo>()
                var first = byX.first()
                var curRight = first.right
                var curBuf = StringBuilder(first.text)
                var curBold = first.isBold
                var curItalic = first.isItalic
                for (i in 1 until byX.size) {
                    val sp = byX[i]
                    val gap = sp.x - curRight
                    val threshold = max(12f, sp.fontSize * 1.1f)
                    if (gap > threshold) {
                        cells.add(
                            CellInfo(
                                x = first.x,
                                right = curRight,
                                y = first.y,
                                height = first.height,
                                text = curBuf.toString().trim(),
                                fontName = first.fontName,
                                fontSize = first.fontSize,
                                isBold = curBold,
                                isItalic = curItalic,
                                textColorHex = first.textColorHex
                            )
                        )
                        first = sp
                        curRight = sp.right
                        curBuf = StringBuilder(sp.text)
                        curBold = sp.isBold
                        curItalic = sp.isItalic
                    } else {
                        curBuf.append(' ').append(sp.text)
                        curRight = max(curRight, sp.right)
                        curBold = curBold || sp.isBold
                    }
                }
                cells.add(
                    CellInfo(
                        x = first.x,
                        right = curRight,
                        y = first.y,
                        height = first.height,
                        text = curBuf.toString().trim(),
                        fontName = first.fontName,
                        fontSize = first.fontSize,
                        isBold = curBold,
                        isItalic = curItalic,
                        textColorHex = first.textColorHex
                    )
                )
                val boldCount = byX.count { it.isBold }
                RowLine(
                    y = byX.map { it.y }.average().toFloat(),
                    height = byX.maxOf { it.height },
                    cells = cells,
                    isHeaderLike = boldCount * 2 >= byX.size
                )
            }.sortedBy { it.y }
        }
    }

    fun convert(
        pdfFile: File,
        outputXlsx: File,
        mode: PdfToExcelMode = PdfToExcelMode.WITH_TEXT
    ): Int {
        PDDocument.load(pdfFile, pdfMemorySetting()).use { doc ->
            val styleRegistry = DynamicStyleRegistry()
            val pageSheets = mutableListOf<Pair<String, List<List<StyledCellOutput>>>>()
            var totalRows = 0

            for (p in 1..doc.numberOfPages) {
                val page = doc.getPage(p - 1)
                val vectorExtractor = PageVectorExtractor(page)
                runCatching { vectorExtractor.processPage(page) }

                val extractor = PageTableExtractor().apply {
                    startPage = p
                    endPage = p
                }
                runCatching { extractor.getText(doc) }
                val rawRows = extractor.extractRows()
                val filteredRows = when (mode) {
                    PdfToExcelMode.WITH_TEXT -> rawRows
                    PdfToExcelMode.TABLE_ONLY -> filterTableRowsOnly(rawRows)
                }
                if (mode == PdfToExcelMode.TABLE_ONLY && filteredRows.isEmpty()) {
                    continue
                }
                val styledRows = alignAndStyleRows(
                    rows = filteredRows,
                    rects = vectorExtractor.filledRects,
                    lines = vectorExtractor.strokedLines,
                    styles = styleRegistry
                )
                totalRows += styledRows.size
                val sheetName = if (doc.numberOfPages == 1) "Sheet1" else "Page $p"
                pageSheets.add(sheetName to styledRows.ifEmpty { listOf(listOf(StyledCellOutput("", false, 0))) })
            }

            if (pageSheets.isEmpty()) {
                val fallback = if (mode == PdfToExcelMode.TABLE_ONLY) {
                    "(No tables detected)"
                } else {
                    "(Empty PDF)"
                }
                pageSheets.add("Sheet1" to listOf(listOf(StyledCellOutput(fallback, false, 0))))
            }

            writeStyledWorkbook(pageSheets, styleRegistry.toXml(), outputXlsx)
            return totalRows
        }
    }

    private fun findTableRowIndices(rows: List<RowLine>): Set<Int> {
        val indices = HashSet<Int>()
        var i = 0
        while (i < rows.size) {
            if (rows[i].cells.size < 2) {
                i++
                continue
            }
            var j = i + 1
            while (j < rows.size) {
                val prev = rows[j - 1]
                val cur = rows[j]
                val vGap = cur.y - prev.y
                val maxGap = max(prev.height * 3.2f, 44f)
                if (cur.cells.size < 2 || vGap > maxGap || vGap < -4f) break
                j++
            }
            if (j - i >= 2) {
                for (k in i until j) indices.add(k)
            }
            i = j
        }
        return indices
    }

    private fun filterTableRowsOnly(rows: List<RowLine>): List<RowLine> {
        val tableIndices = findTableRowIndices(rows)
        return rows.filterIndexed { idx, _ -> idx in tableIndices }
    }

    private fun alignAndStyleRows(
        rows: List<RowLine>,
        rects: List<FilledRect>,
        lines: List<StrokedLine>,
        styles: DynamicStyleRegistry
    ): List<List<StyledCellOutput>> {
        if (rows.isEmpty()) return emptyList()

        val tableRowIndices = findTableRowIndices(rows)
        val allXs = rows.flatMap { r -> r.cells.map { it.x } }.sorted()
        val anchors = mutableListOf<Float>()
        for (x in allXs) {
            val matchIdx = anchors.indexOfFirst { abs(it - x) <= 22f }
            if (matchIdx >= 0) {
                anchors[matchIdx] = (anchors[matchIdx] + x) / 2f
            } else {
                anchors.add(x)
            }
        }
        anchors.sort()
        val colCount = anchors.size.coerceAtLeast(1)

        val maxRightEdge = rows.flatMap { r -> r.cells.map { it.right } }.maxOrNull() ?: (anchors.last() + 80f)
        val hasVectorBorders = lines.isNotEmpty()
        val defaultThinBorder = BorderSpec("thin", "CBD5E1")

        return rows.mapIndexed { rIdx, row ->
            val buckets = Array<MutableList<CellInfo>>(colCount) { mutableListOf() }
            for (cell in row.cells) {
                var bestIdx = 0
                var bestDist = Float.MAX_VALUE
                for (i in anchors.indices) {
                    val d = abs(anchors[i] - cell.x)
                    if (d < bestDist) {
                        bestDist = d
                        bestIdx = i
                    }
                }
                buckets[bestIdx].add(cell)
            }

            val rowTop = if (rIdx > 0 && row.y - rows[rIdx - 1].y < row.height * 3.5f) {
                (rows[rIdx - 1].y + row.y - row.height * 0.65f) * 0.5f + 0f
            } else {
                row.y - row.height - 3f
            }
            val rowBottom = if (rIdx < rows.lastIndex && rows[rIdx + 1].y - row.y < row.height * 3.5f) {
                (row.y + rows[rIdx + 1].y - rows[rIdx + 1].height) * 0.5f
            } else {
                row.y + 4f
            }
            val rowMidY = row.y - row.height * 0.35f

            var lastNonEmpty = buckets.lastIndex
            while (lastNonEmpty > 0 && buckets[lastNonEmpty].isEmpty()) lastNonEmpty--

            (0..lastNonEmpty).map { cIdx ->
                val colLeft = anchors[cIdx] - 4f
                val colRight = if (cIdx < colCount - 1) anchors[cIdx + 1] - 4f else maxRightEdge + 8f
                val colMidX = (colLeft + colRight) * 0.5f
                val cellList = buckets[cIdx]
                val combinedText = cellList.joinToString(" ") { it.text }.trim()
                val sample = cellList.firstOrNull()
                val isNumeric = sample != null && parseCleanNumber(combinedText) != null

                // Only apply extracted font, fill, border, color & alignment to detected table rows
                if (rIdx !in tableRowIndices) {
                    return@map StyledCellOutput(
                        text = combinedText,
                        isNumeric = isNumeric,
                        styleId = 0
                    )
                }

                // Background fill color (last/topmost filled rect containing cell center)
                val probeX = sample?.let { (it.x + it.right) * 0.5f } ?: colMidX
                val matchedFill = rects.lastOrNull { rect ->
                    probeX in (rect.left - 2f)..(rect.right + 2f) &&
                        rowMidY in (rect.top - 2f)..(rect.bottom + 2f)
                }?.fillHex

                // Borders (match vector lines near cell edges; fallback cleanly when page has no vectors)
                val borders = if (hasVectorBorders) {
                    val topLine = findHorizontalBorder(lines, rowTop - 8f, row.y - row.height * 0.5f, colLeft, colRight)
                    val bottomLine = findHorizontalBorder(lines, row.y - 2f, rowBottom + 8f, colLeft, colRight)
                    val leftLine = findVerticalBorder(lines, colLeft - 12f, (sample?.x ?: colLeft) + 2f, rowTop, rowBottom)
                    val rightLine = findVerticalBorder(lines, (sample?.right ?: colRight) - 2f, colRight + 12f, rowTop, rowBottom)
                    BorderKey(
                        top = topLine ?: if (row.cells.size >= 2) defaultThinBorder else null,
                        bottom = bottomLine ?: if (row.cells.size >= 2) defaultThinBorder else null,
                        left = leftLine ?: if (row.cells.size >= 2) defaultThinBorder else null,
                        right = rightLine ?: if (row.cells.size >= 2) defaultThinBorder else null
                    )
                } else {
                    if (row.cells.size >= 2) {
                        BorderKey(defaultThinBorder, defaultThinBorder, defaultThinBorder, defaultThinBorder)
                    } else {
                        BorderKey(null, null, null, null)
                    }
                }

                // Font styling
                val excelFontName = when (DocxFontRegistry.mapFontCategory(sample?.fontName)) {
                    DocxFontCategory.SERIF -> "Times New Roman"
                    DocxFontCategory.MONO -> "Courier New"
                    DocxFontCategory.SANS -> "Calibri"
                }
                val fontKey = FontKey(
                    name = excelFontName,
                    sizePt = (sample?.fontSize?.roundToInt() ?: 11).coerceIn(8, 36),
                    bold = sample?.isBold ?: false,
                    italic = sample?.isItalic ?: false,
                    colorHex = sample?.textColorHex ?: "000000"
                )

                // Horizontal alignment
                val hAlign = when {
                    isNumeric -> "right"
                    sample != null -> {
                        val cellW = (colRight - colLeft).coerceAtLeast(10f)
                        val textW = (sample.right - sample.x).coerceAtLeast(1f)
                        val leftGap = (sample.x - colLeft).coerceAtLeast(0f)
                        val rightGap = (colRight - sample.right).coerceAtLeast(0f)
                        when {
                            textW < cellW * 0.78f && leftGap > 10f && abs(leftGap - rightGap) < 12f -> "center"
                            textW < cellW * 0.78f && leftGap > rightGap + 18f -> "right"
                            else -> null
                        }
                    }
                    else -> null
                }

                val styleId = styles.registerStyle(
                    font = fontKey,
                    fillHex = matchedFill,
                    borders = borders,
                    hAlign = hAlign
                )
                StyledCellOutput(
                    text = combinedText,
                    isNumeric = isNumeric && !(sample?.isBold == true && row.isHeaderLike),
                    styleId = styleId
                )
            }
        }
    }

    private fun findHorizontalBorder(
        lines: List<StrokedLine>,
        minY: Float,
        maxY: Float,
        colLeft: Float,
        colRight: Float
    ): BorderSpec? {
        val hit = lines.lastOrNull { l ->
            l.isHorizontal &&
                l.y1 in minY..maxY &&
                l.x2 >= colLeft + 4f &&
                l.x1 <= colRight - 4f
        } ?: return null
        return BorderSpec(lineWidthToStyle(hit.widthPt), hit.colorHex)
    }

    private fun findVerticalBorder(
        lines: List<StrokedLine>,
        minX: Float,
        maxX: Float,
        rowTop: Float,
        rowBottom: Float
    ): BorderSpec? {
        val hit = lines.lastOrNull { l ->
            l.isVertical &&
                l.x1 in minX..maxX &&
                l.y2 >= rowTop + 2f &&
                l.y1 <= rowBottom - 2f
        } ?: return null
        return BorderSpec(lineWidthToStyle(hit.widthPt), hit.colorHex)
    }

    private fun lineWidthToStyle(widthPt: Float): String = when {
        widthPt >= 1.6f -> "thick"
        widthPt >= 0.9f -> "medium"
        else -> "thin"
    }

    private fun writeStyledWorkbook(
        sheets: List<Pair<String, List<List<StyledCellOutput>>>>,
        stylesXml: String,
        outputXlsx: File
    ) {
        val sheetEntriesXml = sheets.mapIndexed { idx, (name, _) ->
            """<sheet name="${escapeXml(name.take(31))}" sheetId="${idx + 1}" r:id="rId${idx + 1}"/>"""
        }.joinToString("\n    ")

        val relsXml = buildString {
            append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
            append("""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""")
            sheets.indices.forEach { idx ->
                append("""<Relationship Id="rId${idx + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet${idx + 1}.xml"/>""")
            }
            append("""<Relationship Id="rIdStyles" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>""")
            append("</Relationships>")
        }

        val overridesXml = sheets.indices.joinToString("\n  ") { idx ->
            """<Override PartName="/xl/worksheets/sheet${idx + 1}.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>"""
        }

        val contentTypes = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
  <Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>
  $overridesXml
</Types>"""

        val workbookXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
  <sheets>
    $sheetEntriesXml
  </sheets>
</workbook>"""

        ZipOutputStream(FileOutputStream(outputXlsx)).use { zos ->
            zos.putTextEntry("[Content_Types].xml", contentTypes)
            zos.putTextEntry("_rels/.rels", ROOT_RELS_XML)
            zos.putTextEntry("xl/workbook.xml", workbookXml)
            zos.putTextEntry("xl/_rels/workbook.xml.rels", relsXml)
            zos.putTextEntry("xl/styles.xml", stylesXml)

            sheets.forEachIndexed { idx, (_, rows) ->
                val maxCols = rows.maxOfOrNull { it.size }?.coerceAtLeast(1) ?: 1
                val colMaxChars = IntArray(maxCols) { 8 }
                rows.forEach { cells ->
                    cells.forEachIndexed { cIdx, cell ->
                        if (cIdx < maxCols) {
                            colMaxChars[cIdx] = max(colMaxChars[cIdx], cell.text.length.coerceAtMost(45))
                        }
                    }
                }
                val colsXml = (0 until maxCols).joinToString("") { c ->
                    val w = (colMaxChars[c] + 3).coerceIn(10, 48)
                    """<col min="${c + 1}" max="${c + 1}" width="$w" customWidth="1"/>"""
                }

                val rowsXml = rows.mapIndexed { rIdx, cells ->
                    val cellsXml = cells.mapIndexed { cIdx, cell ->
                        val ref = columnName(cIdx) + (rIdx + 1)
                        val numeric = if (cell.isNumeric) parseCleanNumber(cell.text) else null
                        if (numeric != null) {
                            """<c r="$ref" s="${cell.styleId}"><v>$numeric</v></c>"""
                        } else {
                            """<c r="$ref" s="${cell.styleId}" t="inlineStr"><is><t>${escapeXml(cell.text)}</t></is></c>"""
                        }
                    }.joinToString("")
                    """<row r="${rIdx + 1}">$cellsXml</row>"""
                }.joinToString("\n    ")

                val sheetXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
  <cols>$colsXml</cols>
  <sheetData>
    $rowsXml
  </sheetData>
</worksheet>"""
                zos.putTextEntry("xl/worksheets/sheet${idx + 1}.xml", sheetXml)
            }
        }
    }

    private fun parseCleanNumber(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed.length > 20) return null
        val normalized = trimmed.replace(",", "")
        val parsed = normalized.toDoubleOrNull() ?: return null
        if (!parsed.isFinite()) return null
        return if (parsed % 1.0 == 0.0 && !normalized.contains('.')) {
            parsed.toLong().toString()
        } else {
            normalized
        }
    }

    private fun columnName(index: Int): String {
        var n = index
        val sb = StringBuilder()
        while (n >= 0) {
            sb.append(('A' + (n % 26)))
            n = n / 26 - 1
        }
        return sb.reverse().toString()
    }

    private fun ZipOutputStream.putTextEntry(name: String, content: String) {
        putNextEntry(ZipEntry(name))
        write(content.toByteArray(Charsets.UTF_8))
        closeEntry()
    }

    companion object {
        private const val ROOT_RELS_XML = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
</Relationships>"""

        private fun escapeXml(s: String): String = s
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;")
    }
}
