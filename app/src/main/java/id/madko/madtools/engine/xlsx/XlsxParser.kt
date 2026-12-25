package id.madko.madtools.engine.xlsx

import id.madko.madtools.engine.docx.DocxAlign
import id.madko.madtools.engine.docx.DocxFontRegistry
import id.madko.madtools.engine.docx.DocxParser
import id.madko.madtools.engine.docx.DocxVAlign
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser
import java.io.ByteArrayInputStream
import java.io.File
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale
import java.util.zip.ZipException
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import kotlin.math.max
import kotlin.math.roundToInt

class XlsxParser {

    private interface ZipSource : AutoCloseable {
        fun getText(path: String): String?
        fun entryNames(): List<String>
    }

    private class ZipFileSource(private val zip: ZipFile) : ZipSource {
        override fun getText(path: String): String? {
            val entry = zip.getEntry(path) ?: return null
            return zip.getInputStream(entry).bufferedReader(Charsets.UTF_8).readText()
        }

        override fun entryNames(): List<String> = zip.entries().asSequence().map { it.name }.toList()
        override fun close() = zip.close()
    }

    private class MapZipSource(private val entries: Map<String, ByteArray>) : ZipSource {
        override fun getText(path: String): String? =
            entries[path]?.toString(Charsets.UTF_8)

        override fun entryNames(): List<String> = entries.keys.toList()
        override fun close() = Unit
    }

    fun parse(xlsxFile: File): XlsxWorkbook {
        if (!xlsxFile.exists() || xlsxFile.length() < 4L) {
            throw IllegalArgumentException("File Excel kosong atau rusak.")
        }

        val head = xlsxFile.inputStream().use { ins ->
            val buf = ByteArray(16)
            val n = ins.read(buf)
            if (n > 0) buf.copyOf(n) else ByteArray(0)
        }

        // OLE2 Compound File (.xls legacy or password-protected .xlsx)
        if (head.size >= 8 &&
            (head[0].toInt() and 0xFF) == 0xD0 &&
            (head[1].toInt() and 0xFF) == 0xCF &&
            (head[2].toInt() and 0xFF) == 0x11 &&
            (head[3].toInt() and 0xFF) == 0xE0
        ) {
            return XlsLegacyParser().parseOle2Xls(xlsxFile)
        }

        // HTML table / Excel 2003 XML saved with .xlsx extension
        val headText = head.toString(Charsets.UTF_8).trimStart('\uFEFF', ' ', '\t', '\r', '\n')
        if (headText.startsWith("<")) {
            return XlsLegacyParser().parseMarkupSpreadsheet(xlsxFile)
        }

        // Standard OOXML ZIP archive (with ZipInputStream fallback for missing END header)
        val isZipMagic = head.size >= 4 &&
            head[0] == 0x50.toByte() && head[1] == 0x4B.toByte() &&
            ((head[2] == 0x03.toByte() && head[3] == 0x04.toByte()) ||
                (head[2] == 0x05.toByte() && head[3] == 0x06.toByte()))
        if (!isZipMagic) {
            throw IllegalArgumentException(
                "Format file Excel tidak didukung atau rusak. Simpan ulang sebagai .xlsx."
            )
        }

        val source: ZipSource = try {
            ZipFileSource(ZipFile(xlsxFile))
        } catch (_: ZipException) {
            val map = HashMap<String, ByteArray>()
            ZipInputStream(xlsxFile.inputStream().buffered()).use { zis ->
                while (true) {
                    val entry = runCatching { zis.nextEntry }.getOrNull() ?: break
                    if (!entry.isDirectory) {
                        map[entry.name] = zis.readBytes()
                    }
                    runCatching { zis.closeEntry() }
                }
            }
            if (map.isEmpty()) {
                throw IllegalArgumentException("File Excel (.xlsx) rusak atau terpotong.")
            }
            MapZipSource(map)
        }

        source.use { zip ->
            val themeColors = parseThemeColors(zip)
            val sharedStrings = parseSharedStrings(zip)
            val cellStyles = parseStyles(zip, themeColors)
            val sheetDefs = resolveSheetList(zip)

            val sheets = sheetDefs.mapNotNull { (name, path) ->
                val xml = zip.getText(path) ?: return@mapNotNull null
                parseWorksheet(name, xml, sharedStrings, cellStyles)
            }
            return XlsxWorkbook(sheets)
        }
    }

    private fun resolveSheetList(zip: ZipSource): List<Pair<String, String>> {
        val wbXml = zip.getText("xl/workbook.xml")
        val entrySet = zip.entryNames().toSet()
        if (wbXml != null) {
            val rels = parseRels(zip, "xl/_rels/workbook.xml.rels", "xl/")
            val wbDoc = Jsoup.parse(wbXml, "", Parser.xmlParser())
            val out = mutableListOf<Pair<String, String>>()
            for (sheetEl in wbDoc.select("sheet")) {
                val name = sheetEl.attr("name").ifBlank { "Sheet${out.size + 1}" }
                val rId = sheetEl.attr("r:id").ifBlank { sheetEl.attr("id") }
                val target = rels[rId] ?: "xl/worksheets/sheet${out.size + 1}.xml"
                if (target in entrySet) {
                    out.add(name to target)
                }
            }
            if (out.isNotEmpty()) return out
        }

        return entrySet
            .filter { it.startsWith("xl/worksheets/sheet") && it.endsWith(".xml") }
            .sortedBy { name ->
                name.removePrefix("xl/worksheets/sheet").removeSuffix(".xml").toIntOrNull() ?: 0
            }
            .mapIndexed { idx, name -> "Sheet${idx + 1}" to name }
    }

    private fun parseRels(zip: ZipSource, relsPath: String, baseDir: String): Map<String, String> {
        val xml = zip.getText(relsPath) ?: return emptyMap()
        val doc = Jsoup.parse(xml, "", Parser.xmlParser())
        val map = HashMap<String, String>()
        for (rel in doc.select("Relationship")) {
            val id = rel.attr("Id")
            val target = rel.attr("Target")
            if (id.isNotBlank() && target.isNotBlank()) {
                val resolved = if (target.startsWith("/")) {
                    target.removePrefix("/")
                } else {
                    DocxParser.normalizeZipPath(baseDir + target)
                }
                map[id] = resolved
            }
        }
        return map
    }

    private fun parseThemeColors(zip: ZipSource): List<String> {
        val defaults = mutableListOf(
            "FFFFFF", // 0: lt1
            "000000", // 1: dk1
            "E7E6E6", // 2: lt2
            "44546A", // 3: dk2
            "4472C4", // 4: accent1
            "ED7D31", // 5: accent2
            "A5A5A5", // 6: accent3
            "FFC000", // 7: accent4
            "5B9BD5", // 8: accent5
            "70AD47"  // 9: accent6
        )
        val xml = zip.getText("xl/theme/theme1.xml") ?: return defaults
        val doc = Jsoup.parse(xml, "", Parser.xmlParser())
        val scheme = doc.selectFirst("a|clrScheme") ?: return defaults
        val tagOrder = listOf("lt1", "dk1", "lt2", "dk2", "accent1", "accent2", "accent3", "accent4", "accent5", "accent6")
        tagOrder.forEachIndexed { idx, name ->
            val node = scheme.children().firstOrNull { it.tagName().substringAfter(':') == name }
            val srgb = node?.selectFirst("a|srgbClr")?.attr("val")
            val sysClr = node?.selectFirst("a|sysClr")?.attr("lastClr")
            val hex = cleanHex(srgb ?: sysClr)
            if (hex != null) defaults[idx] = hex
        }
        return defaults
    }

    private fun parseSharedStrings(zip: ZipSource): List<String> {
        val xml = zip.getText("xl/sharedStrings.xml") ?: return emptyList()
        val doc = Jsoup.parse(xml, "", Parser.xmlParser())
        return doc.select("si").map { si ->
            si.select("t").joinToString("") { it.wholeText() }
        }
    }

    private fun parseStyles(zip: ZipSource, themeColors: List<String>): List<XlsxCellStyle> {
        val xml = zip.getText("xl/styles.xml") ?: return listOf(XlsxCellStyle())
        val doc = Jsoup.parse(xml, "", Parser.xmlParser())

        val numFmts = HashMap<Int, String>()
        doc.select("numFmts > numFmt").forEach { el ->
            val id = el.attr("numFmtId").toIntOrNull()
            val code = el.attr("formatCode")
            if (id != null && code.isNotBlank()) numFmts[id] = code
        }

        val fonts = doc.select("fonts > font").map { fEl ->
            val name = fEl.selectFirst("name")?.attr("val")
            val sz = fEl.selectFirst("sz")?.attr("val")?.toFloatOrNull()?.coerceIn(6f, 72f) ?: 10f
            val bEl = fEl.selectFirst("b")
            val bold = bEl != null && !bEl.attr("val").equals("false", true) && bEl.attr("val") != "0"
            val iEl = fEl.selectFirst("i")
            val italic = iEl != null && !iEl.attr("val").equals("false", true) && iEl.attr("val") != "0"
            val uEl = fEl.selectFirst("u")
            val underline = uEl != null && !uEl.attr("val").equals("none", true) && !uEl.attr("val").equals("false", true)
            val sEl = fEl.selectFirst("strike")
            val strike = sEl != null && !sEl.attr("val").equals("false", true) && sEl.attr("val") != "0"
            val colorHex = resolveColor(fEl.selectFirst("color"), themeColors) ?: "000000"
            XlsxFont(
                category = DocxFontRegistry.mapFontCategory(name),
                sizePt = sz,
                bold = bold,
                italic = italic,
                underline = underline,
                strike = strike,
                colorHex = colorHex
            )
        }.ifEmpty { listOf(XlsxFont()) }

        val fills = doc.select("fills > fill").map { fillEl ->
            val pf = fillEl.selectFirst("patternFill")
            val type = pf?.attr("patternType").orEmpty()
            if (type.equals("solid", ignoreCase = true)) {
                resolveColor(pf?.selectFirst("fgColor"), themeColors)
            } else {
                null
            }
        }

        val borders = doc.select("borders > border").map { bEl ->
            XlsxBorders(
                top = parseBorderSide(bEl.selectFirst("top"), themeColors),
                bottom = parseBorderSide(bEl.selectFirst("bottom"), themeColors),
                left = parseBorderSide(bEl.selectFirst("left"), themeColors),
                right = parseBorderSide(bEl.selectFirst("right"), themeColors)
            )
        }

        return doc.select("cellXfs > xf").map { xf ->
            val fontId = xf.attr("fontId").toIntOrNull() ?: 0
            val fillId = xf.attr("fillId").toIntOrNull() ?: 0
            val borderId = xf.attr("borderId").toIntOrNull() ?: 0
            val numFmtId = xf.attr("numFmtId").toIntOrNull() ?: 0
            val alignEl = xf.selectFirst("alignment")
            val hAlign = when (alignEl?.attr("horizontal")?.lowercase()) {
                "center", "centercontinuous" -> DocxAlign.CENTER
                "right" -> DocxAlign.RIGHT
                "justify" -> DocxAlign.JUSTIFY
                "left" -> DocxAlign.LEFT
                else -> null
            }
            val vAlign = when (alignEl?.attr("vertical")?.lowercase()) {
                "top" -> DocxVAlign.TOP
                "center" -> DocxVAlign.CENTER
                else -> DocxVAlign.BOTTOM
            }
            val wrapText = alignEl?.attr("wrapText") == "1" || alignEl?.attr("wrapText").equals("true", true)

            XlsxCellStyle(
                font = fonts.getOrElse(fontId) { XlsxFont() },
                fillHex = fills.getOrNull(fillId),
                borders = borders.getOrNull(borderId),
                hAlign = hAlign,
                vAlign = vAlign,
                wrapText = wrapText,
                numFmtId = numFmtId,
                numFmtCode = numFmts[numFmtId]
            )
        }.ifEmpty { listOf(XlsxCellStyle()) }
    }

    private fun parseBorderSide(el: Element?, themeColors: List<String>): XlsxBorder? {
        if (el == null) return null
        val style = el.attr("style")
        if (style.isBlank() || style.equals("none", true)) return null
        val widthPt = when (style.lowercase()) {
            "hair" -> 0.35f
            "thin", "dashed", "dotted", "dashdot", "dashdotdot" -> 0.55f
            "medium", "mediumdashed", "mediumdashdot", "mediumdashdotdot" -> 1.1f
            "thick" -> 1.8f
            "double" -> 1.2f
            else -> 0.55f
        }
        val color = resolveColor(el.selectFirst("color"), themeColors) ?: "000000"
        return XlsxBorder(style = style, widthPt = widthPt, colorHex = color)
    }

    private fun parseWorksheet(
        name: String,
        xml: String,
        sharedStrings: List<String>,
        styles: List<XlsxCellStyle>
    ): XlsxSheet {
        val doc = Jsoup.parse(xml, "", Parser.xmlParser())

        val isLandscape = doc.selectFirst("pageSetup")
            ?.attr("orientation")
            ?.equals("landscape", ignoreCase = true) == true
        val showGridLines = doc.selectFirst("sheetViews > sheetView")
            ?.attr("showGridLines")
            ?.let { it != "0" && !it.equals("false", true) } ?: true

        val colWidthMap = HashMap<Int, Float>()
        for (colEl in doc.select("cols > col")) {
            val minC = (colEl.attr("min").toIntOrNull() ?: continue) - 1
            val maxC = (colEl.attr("max").toIntOrNull() ?: minC + 1) - 1
            val wChars = colEl.attr("width").toFloatOrNull() ?: continue
            val wPt = (wChars * 5.6f).coerceIn(18f, 360f)
            for (c in minC..maxC.coerceAtMost(minC + 64)) {
                colWidthMap[c] = wPt
            }
        }

        val merges = mutableListOf<XlsxMergeRange>()
        for (mEl in doc.select("mergeCells > mergeCell")) {
            parseMergeRef(mEl.attr("ref"))?.let { merges.add(it) }
        }

        val cells = LinkedHashMap<Pair<Int, Int>, XlsxCell>()
        val rowHeights = HashMap<Int, Float>()
        val numberFormatter = NumberFormatter()
        var maxRow = -1
        var maxCol = -1

        var implicitRow = 0
        for (rowEl in doc.select("sheetData > row")) {
            val rowIdx = (rowEl.attr("r").toIntOrNull()?.minus(1)) ?: implicitRow
            implicitRow = rowIdx + 1
            rowEl.attr("ht").toFloatOrNull()?.takeIf { it > 0f }?.let { ht ->
                rowHeights[rowIdx] = ht.coerceIn(10f, 300f)
            }

            var implicitCol = 0
            for (cEl in rowEl.children()) {
                if (cEl.tagName() != "c") continue
                val ref = cEl.attr("r")
                val (r, c) = parseCellRef(ref) ?: (rowIdx to implicitCol)
                implicitCol = c + 1

                val type = cEl.attr("t")
                val styleIdx = cEl.attr("s").toIntOrNull() ?: 0
                val style = styles.getOrElse(styleIdx) { XlsxCellStyle() }
                val rawV = cEl.selectFirst("v")?.wholeText().orEmpty()
                val inlineText = cEl.select("is t").joinToString("") { it.wholeText() }

                var isNumeric = false
                val text = when {
                    inlineText.isNotEmpty() -> inlineText
                    type == "s" -> rawV.toIntOrNull()?.let { sharedStrings.getOrNull(it) }.orEmpty()
                    type == "b" -> if (rawV == "1") "TRUE" else "FALSE"
                    type == "str" || type == "e" -> rawV
                    rawV.isNotEmpty() -> {
                        val num = rawV.toDoubleOrNull()
                        if (num != null) {
                            isNumeric = true
                            numberFormatter.format(num, style.numFmtId, style.numFmtCode)
                        } else rawV
                    }
                    else -> ""
                }

                val hasVisualStyle = style.fillHex != null ||
                    style.borders?.let {
                        it.top?.isVisible == true || it.bottom?.isVisible == true ||
                            it.left?.isVisible == true || it.right?.isVisible == true
                    } == true

                if (text.isNotEmpty() || hasVisualStyle) {
                    cells[r to c] = XlsxCell(r, c, text, isNumeric, style)
                    if (r > maxRow) maxRow = r
                    if (c > maxCol) maxCol = c
                }
            }
        }

        for (m in merges) {
            if (m.endRow > maxRow) maxRow = m.endRow
            if (m.endCol > maxCol) maxCol = m.endCol
        }

        val rowCount = (maxRow + 1).coerceAtLeast(0)
        val colCount = (maxCol + 1).coerceAtLeast(0)

        val colWidths = FloatArray(colCount) { col ->
            colWidthMap[col] ?: run {
                var maxChars = 6
                for (r in 0 until rowCount) {
                    val cell = cells[r to col] ?: continue
                    val len = cell.text.lines().maxOfOrNull { it.length } ?: 0
                    if (len > maxChars) maxChars = len
                }
                (maxChars.coerceAtMost(38) * 5.6f + 12f).coerceIn(36f, 220f)
            }
        }

        return XlsxSheet(
            name = name,
            cells = cells,
            rowCount = rowCount,
            colCount = colCount,
            colWidthsPt = colWidths,
            rowHeightsPt = rowHeights,
            merges = merges,
            isLandscape = isLandscape,
            showGridLines = showGridLines
        )
    }

    private fun resolveColor(el: Element?, themeColors: List<String>): String? {
        if (el == null) return null
        val rgb = el.attr("rgb")
        if (rgb.isNotBlank()) {
            val cleaned = cleanHex(if (rgb.length == 8) rgb.substring(2) else rgb)
            if (cleaned != null) return cleaned
        }
        val themeIdx = el.attr("theme").toIntOrNull()
        if (themeIdx != null && themeIdx in themeColors.indices) {
            val base = themeColors[themeIdx]
            val tint = el.attr("tint").toFloatOrNull() ?: 0f
            return applyTint(base, tint)
        }
        val indexed = el.attr("indexed").toIntOrNull()
        if (indexed != null) {
            return INDEXED_COLORS[indexed]
        }
        return null
    }

    private fun applyTint(hex: String, tint: Float): String {
        if (tint == 0f) return hex
        val v = hex.toIntOrNull(16) ?: return hex
        val r = (v shr 16) and 0xFF
        val g = (v shr 8) and 0xFF
        val b = v and 0xFF
        fun adj(c: Int): Int {
            val out = if (tint < 0f) {
                (c * (1f + tint)).roundToInt()
            } else {
                (c + (255 - c) * tint).roundToInt()
            }
            return out.coerceIn(0, 255)
        }
        return "%02X%02X%02X".format(adj(r), adj(g), adj(b))
    }

    private fun cleanHex(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val s = raw.removePrefix("#").trim()
        return if (s.length == 6 && s.all { it.isDigit() || it in 'a'..'f' || it in 'A'..'F' }) {
            s.uppercase()
        } else null
    }

    private class NumberFormatter {
        private val syms = DecimalFormatSymbols(Locale.US)
        private val pctFormat = DecimalFormat("0.00%", syms)
        private val intCommaFormat = DecimalFormat("#,##0", syms)
        private val decCommaFormat = DecimalFormat("#,##0.00", syms)
        private val twoDecFormat = DecimalFormat("0.00", syms)
        private val generalDecFormat = DecimalFormat("0.####", syms)

        fun format(num: Double, numFmtId: Int, fmtCode: String?): String {
            val code = fmtCode.orEmpty()
            if (numFmtId == 9 || (code.contains("%") && !code.contains("."))) {
                return "${(num * 100.0).roundToInt()}%"
            }
            if (numFmtId == 10 || code.contains("%")) {
                return pctFormat.format(num)
            }
            if (numFmtId == 3 || numFmtId == 37 || numFmtId == 38 || (code.contains("#,##0") && !code.contains(".0"))) {
                return intCommaFormat.format(num)
            }
            if (numFmtId == 4 || numFmtId == 39 || numFmtId == 40 || code.contains("#,##0.00")) {
                return decCommaFormat.format(num)
            }
            if (numFmtId == 2) {
                return twoDecFormat.format(num)
            }
            return if (num % 1.0 == 0.0 && num in -1e12..1e12) {
                num.toLong().toString()
            } else {
                generalDecFormat.format(num)
            }
        }
    }

    companion object {
        internal fun parseCellRef(ref: String): Pair<Int, Int>? {
            if (ref.isBlank()) return null
            var col = 0
            var i = 0
            while (i < ref.length && ref[i].isLetter()) {
                col = col * 26 + (ref[i].uppercaseChar() - 'A' + 1)
                i++
            }
            if (i == 0 || i >= ref.length) return null
            val row = ref.substring(i).toIntOrNull() ?: return null
            return (row - 1) to (col - 1)
        }

        internal fun parseMergeRef(ref: String): XlsxMergeRange? {
            val parts = ref.split(":")
            if (parts.size != 2) return null
            val start = parseCellRef(parts[0].trim()) ?: return null
            val end = parseCellRef(parts[1].trim()) ?: return null
            return XlsxMergeRange(
                startRow = minOf(start.first, end.first),
                startCol = minOf(start.second, end.second),
                endRow = max(start.first, end.first),
                endCol = max(start.second, end.second)
            )
        }

        private val INDEXED_COLORS = mapOf(
            0 to "000000", 1 to "FFFFFF", 2 to "FF0000", 3 to "00FF00",
            4 to "0000FF", 5 to "FFFF00", 6 to "FF00FF", 7 to "00FFFF",
            8 to "000000", 9 to "FFFFFF", 10 to "FF0000", 11 to "00FF00",
            12 to "0000FF", 13 to "FFFF00", 14 to "FF00FF", 15 to "00FFFF",
            16 to "800000", 17 to "008000", 18 to "000080", 19 to "808000",
            20 to "800080", 21 to "008080", 22 to "C0C0C0", 23 to "808080",
            64 to "000000"
        )
    }
}
