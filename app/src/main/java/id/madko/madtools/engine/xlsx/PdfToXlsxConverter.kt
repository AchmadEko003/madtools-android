package id.madko.madtools.engine.xlsx

import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.abs
import kotlin.math.max

class PdfToXlsxConverter {

    private data class Span(
        val x: Float,
        val y: Float,
        val right: Float,
        val height: Float,
        val fontSize: Float,
        val isBold: Boolean,
        val text: String
    )

    private data class RowLine(
        val y: Float,
        val height: Float,
        val cells: List<Pair<Float, String>>,
        val isHeaderLike: Boolean
    )

    private class PageTableExtractor : PDFTextStripper() {
        private val rawSpans = mutableListOf<Span>()

        init {
            sortByPosition = true
        }

        override fun writeString(text: String?, textPositions: MutableList<TextPosition>?) {
            if (textPositions.isNullOrEmpty()) return
            var curText = StringBuilder()
            var curX = 0f
            var curY = 0f
            var curRight = 0f
            var curH = 0f
            var curSize = 10f
            var curBold = false
            var active = false

            fun flush() {
                if (!active) return
                val t = curText.toString().trim()
                if (t.isNotEmpty()) {
                    rawSpans.add(Span(curX, curY, curRight, curH.coerceAtLeast(6f), curSize, curBold, t))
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
                val name = pos.font?.name.orEmpty().lowercase()
                val bold = "bold" in name || "black" in name || "semibold" in name || "heavy" in name

                if (!active) {
                    active = true
                    curX = x; curY = y; curRight = x + w; curH = h; curSize = sz; curBold = bold
                    curText.append(u)
                } else {
                    val spaceW = pos.widthOfSpace.takeIf { it > 0.5f } ?: (sz * 0.3f)
                    val gap = x - curRight
                    if (gap > max(11f, spaceW * 2.2f)) {
                        flush()
                        active = true
                        curX = x; curY = y; curRight = x + w; curH = h; curSize = sz; curBold = bold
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
                val cells = mutableListOf<Pair<Float, String>>()
                var curStartX = byX.first().x
                var curRight = byX.first().right
                var curBuf = StringBuilder(byX.first().text)
                for (i in 1 until byX.size) {
                    val sp = byX[i]
                    val gap = sp.x - curRight
                    val threshold = max(12f, sp.fontSize * 1.1f)
                    if (gap > threshold) {
                        cells.add(curStartX to curBuf.toString().trim())
                        curStartX = sp.x
                        curRight = sp.right
                        curBuf = StringBuilder(sp.text)
                    } else {
                        curBuf.append(' ').append(sp.text)
                        curRight = max(curRight, sp.right)
                    }
                }
                cells.add(curStartX to curBuf.toString().trim())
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

    fun convert(pdfFile: File, outputXlsx: File): Int {
        PDDocument.load(pdfFile).use { doc ->
            val pageSheets = mutableListOf<Pair<String, List<Pair<Boolean, List<String>>>>>()
            var totalRows = 0

            for (p in 1..doc.numberOfPages) {
                val extractor = PageTableExtractor().apply {
                    startPage = p
                    endPage = p
                }
                runCatching { extractor.getText(doc) }
                val rawRows = extractor.extractRows()
                val alignedRows = alignRowsToColumns(rawRows)
                totalRows += alignedRows.size
                val sheetName = if (doc.numberOfPages == 1) "Sheet1" else "Page $p"
                pageSheets.add(sheetName to alignedRows.ifEmpty { listOf(false to listOf("")) })
            }

            if (pageSheets.isEmpty()) {
                pageSheets.add("Sheet1" to listOf(false to listOf("(Empty PDF)")))
            }

            writeStyledWorkbook(pageSheets, outputXlsx)
            return totalRows
        }
    }

    private fun alignRowsToColumns(rows: List<RowLine>): List<Pair<Boolean, List<String>>> {
        if (rows.isEmpty()) return emptyList()
        val allXs = rows.flatMap { r -> r.cells.map { it.first } }.sorted()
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

        return rows.map { row ->
            val cols = Array(colCount) { "" }
            for ((x, text) in row.cells) {
                var bestIdx = 0
                var bestDist = Float.MAX_VALUE
                for (i in anchors.indices) {
                    val d = abs(anchors[i] - x)
                    if (d < bestDist) {
                        bestDist = d
                        bestIdx = i
                    }
                }
                cols[bestIdx] = if (cols[bestIdx].isEmpty()) text else "${cols[bestIdx]} $text"
            }
            var lastNonEmpty = cols.lastIndex
            while (lastNonEmpty > 0 && cols[lastNonEmpty].isEmpty()) lastNonEmpty--
            row.isHeaderLike to cols.slice(0..lastNonEmpty)
        }
    }

    private fun writeStyledWorkbook(
        sheets: List<Pair<String, List<Pair<Boolean, List<String>>>>>,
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
            zos.putTextEntry("xl/styles.xml", STYLES_XML)

            sheets.forEachIndexed { idx, (_, rows) ->
                val maxCols = rows.maxOfOrNull { it.second.size }?.coerceAtLeast(1) ?: 1
                val colMaxChars = IntArray(maxCols) { 8 }
                rows.forEach { (_, cells) ->
                    cells.forEachIndexed { cIdx, value ->
                        if (cIdx < maxCols) {
                            colMaxChars[cIdx] = max(colMaxChars[cIdx], value.length.coerceAtMost(45))
                        }
                    }
                }
                val colsXml = (0 until maxCols).joinToString("") { c ->
                    val w = (colMaxChars[c] + 3).coerceIn(10, 48)
                    """<col min="${c + 1}" max="${c + 1}" width="$w" customWidth="1"/>"""
                }

                val rowsXml = rows.mapIndexed { rIdx, (isHeader, cells) ->
                    val cellsXml = cells.mapIndexed { cIdx, rawVal ->
                        val ref = columnName(cIdx) + (rIdx + 1)
                        val numeric = parseCleanNumber(rawVal)
                        if (numeric != null && !isHeader) {
                            """<c r="$ref" s="2"><v>$numeric</v></c>"""
                        } else {
                            val styleId = if (isHeader) 1 else 0
                            """<c r="$ref" s="$styleId" t="inlineStr"><is><t>${escapeXml(rawVal)}</t></is></c>"""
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

    private fun escapeXml(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")

    companion object {
        private const val ROOT_RELS_XML = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
</Relationships>"""

        private const val STYLES_XML = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
  <fonts count="2">
    <font><sz val="11"/><name val="Calibri"/></font>
    <font><b/><sz val="11"/><color rgb="FF0F172A"/><name val="Calibri"/></font>
  </fonts>
  <fills count="3">
    <fill><patternFill patternType="none"/></fill>
    <fill><patternFill patternType="gray125"/></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FFE3F3FE"/></patternFill></fill>
  </fills>
  <borders count="2">
    <border><left/><right/><top/><bottom/><diagonal/></border>
    <border>
      <left style="thin"><color rgb="FFCBD5E1"/></left>
      <right style="thin"><color rgb="FFCBD5E1"/></right>
      <top style="thin"><color rgb="FFCBD5E1"/></top>
      <bottom style="thin"><color rgb="FFCBD5E1"/></bottom>
      <diagonal/>
    </border>
  </borders>
  <cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>
  <cellXfs count="3">
    <xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyBorder="1"/>
    <xf numFmtId="0" fontId="1" fillId="2" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1"/>
    <xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyBorder="1" applyAlignment="1"><alignment horizontal="right"/></xf>
  </cellXfs>
</styleSheet>"""
    }
}
