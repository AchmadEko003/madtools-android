package id.madko.madtools.engine.docx

import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser
import java.io.File
import java.util.zip.ZipFile
import kotlin.math.max

class DocxParser {

    private data class StyleProps(
        val basedOn: String? = null,
        val pPr: ParagraphProps = ParagraphProps(),
        val rPr: RunProps = RunProps(),
        val tblBorders: DocxBorders? = null,
        val tblCellMar: CellMargins? = null
    )

    private data class CellMargins(
        val top: Float? = null,
        val bottom: Float? = null,
        val left: Float? = null,
        val right: Float? = null
    )

    private data class ParagraphProps(
        val pStyleId: String? = null,
        val align: DocxAlign? = null,
        val spaceBeforePt: Float? = null,
        val spaceAfterPt: Float? = null,
        val lineSpacingMultiplier: Float? = null,
        val exactLineHeightPt: Float? = null,
        val indentLeftPt: Float? = null,
        val indentRightPt: Float? = null,
        val firstLineIndentPt: Float? = null,
        val hangingIndentPt: Float? = null,
        val numId: Int? = null,
        val ilvl: Int? = null,
        val shadingHex: String? = null,
        val borders: DocxBorders? = null,
        val keepNext: Boolean? = null,
        val pageBreakBefore: Boolean? = null,
        val rPr: RunProps? = null
    ) {
        fun mergeOver(base: ParagraphProps): ParagraphProps = ParagraphProps(
            pStyleId = pStyleId ?: base.pStyleId,
            align = align ?: base.align,
            spaceBeforePt = spaceBeforePt ?: base.spaceBeforePt,
            spaceAfterPt = spaceAfterPt ?: base.spaceAfterPt,
            lineSpacingMultiplier = lineSpacingMultiplier ?: base.lineSpacingMultiplier,
            exactLineHeightPt = exactLineHeightPt ?: base.exactLineHeightPt,
            indentLeftPt = indentLeftPt ?: base.indentLeftPt,
            indentRightPt = indentRightPt ?: base.indentRightPt,
            firstLineIndentPt = firstLineIndentPt ?: base.firstLineIndentPt,
            hangingIndentPt = hangingIndentPt ?: base.hangingIndentPt,
            numId = numId ?: base.numId,
            ilvl = ilvl ?: base.ilvl,
            shadingHex = shadingHex ?: base.shadingHex,
            borders = borders ?: base.borders,
            keepNext = keepNext ?: base.keepNext,
            pageBreakBefore = pageBreakBefore ?: base.pageBreakBefore,
            rPr = rPr?.mergeOver(base.rPr ?: RunProps()) ?: base.rPr
        )
    }

    private data class RunProps(
        val rStyleId: String? = null,
        val fontName: String? = null,
        val fontCategory: DocxFontCategory? = null,
        val fontSizePt: Float? = null,
        val bold: Boolean? = null,
        val italic: Boolean? = null,
        val underline: Boolean? = null,
        val strike: Boolean? = null,
        val colorHex: String? = null,
        val highlightHex: String? = null,
        val superscript: Boolean? = null,
        val subscript: Boolean? = null
    ) {
        fun mergeOver(base: RunProps): RunProps = RunProps(
            rStyleId = rStyleId ?: base.rStyleId,
            fontName = fontName ?: base.fontName,
            fontCategory = fontCategory ?: base.fontCategory,
            fontSizePt = fontSizePt ?: base.fontSizePt,
            bold = bold ?: base.bold,
            italic = italic ?: base.italic,
            underline = underline ?: base.underline,
            strike = strike ?: base.strike,
            colorHex = colorHex ?: base.colorHex,
            highlightHex = highlightHex ?: base.highlightHex,
            superscript = superscript ?: base.superscript,
            subscript = subscript ?: base.subscript
        )
    }

    private data class NumberingLevel(
        val numFmt: String,
        val lvlText: String,
        val start: Int,
        val indentLeftPt: Float?,
        val hangingPt: Float?
    )

    private class ParseContext(
        val zip: ZipFile,
        val themeColors: Map<String, String>,
        val majorFont: String?,
        val minorFont: String?,
        val defaultPPr: ParagraphProps,
        val defaultRPr: RunProps,
        val styles: Map<String, StyleProps>,
        val numToAbstract: Map<Int, Int>,
        val abstractLevels: Map<Int, Map<Int, NumberingLevel>>,
        val mediaBytes: MutableMap<String, ByteArray> = LinkedHashMap(),
        val listCounters: MutableMap<Pair<Int, Int>, Int> = HashMap()
    ) {
        private val resolvedStyleCache = HashMap<String, StyleProps>()

        fun resolveStyle(styleId: String?, visited: MutableSet<String> = HashSet()): StyleProps {
            if (styleId.isNullOrBlank()) return StyleProps()
            resolvedStyleCache[styleId]?.let { return it }
            val raw = styles[styleId] ?: return StyleProps()
            if (!visited.add(styleId)) return raw
            val parent = resolveStyle(raw.basedOn, visited)
            val merged = StyleProps(
                basedOn = null,
                pPr = raw.pPr.mergeOver(parent.pPr),
                rPr = raw.rPr.mergeOver(parent.rPr),
                tblBorders = raw.tblBorders ?: parent.tblBorders,
                tblCellMar = raw.tblCellMar ?: parent.tblCellMar
            )
            resolvedStyleCache[styleId] = merged
            return merged
        }

        fun loadMedia(path: String): String? {
            val normalized = normalizeZipPath(path)
            if (mediaBytes.containsKey(normalized)) return normalized
            val entry = zip.getEntry(normalized) ?: return null
            val bytes = zip.getInputStream(entry).use { it.readBytes() }
            if (bytes.isEmpty()) return null
            mediaBytes[normalized] = bytes
            return normalized
        }

        fun nextListMarker(numId: Int, ilvl: Int): Pair<String, NumberingLevel>? {
            if (numId <= 0) return null
            val absId = numToAbstract[numId] ?: return null
            val level = abstractLevels[absId]?.get(ilvl) ?: return null

            // Reset deeper levels
            val toReset = listCounters.keys.filter { it.first == numId && it.second > ilvl }
            toReset.forEach { listCounters.remove(it) }

            val key = numId to ilvl
            val current = listCounters[key]?.plus(1) ?: level.start
            listCounters[key] = current

            val marker = formatListMarker(level, numId, current)
            return marker to level
        }

        private fun formatListMarker(level: NumberingLevel, numId: Int, current: Int): String {
            return when (level.numFmt.lowercase()) {
                "bullet" -> {
                    val raw = level.lvlText
                    if (raw.isBlank() || raw.any { it.code in 0xF000..0xF8FF }) "\u2022" else raw
                }
                "none" -> ""
                else -> {
                    var text = level.lvlText.ifBlank { "%1." }
                    val regex = Regex("%([1-9])")
                    text = regex.replace(text) { m ->
                        val lvlIdx = m.groupValues[1].toInt() - 1
                        val absId = numToAbstract[numId]
                        val targetLvl = abstractLevels[absId]?.get(lvlIdx)
                        val numVal = listCounters[numId to lvlIdx] ?: targetLvl?.start ?: if (lvlIdx == 0) current else 1
                        formatNumber(numVal, targetLvl?.numFmt ?: level.numFmt)
                    }
                    text
                }
            }
        }
    }

    fun parse(docxFile: File): DocxDocument {
        if (!docxFile.exists() || docxFile.length() < 4L) {
            throw IllegalArgumentException("File Word kosong atau rusak.")
        }
        val head = docxFile.inputStream().use { ins ->
            val buf = ByteArray(8)
            val n = ins.read(buf)
            if (n > 0) buf.copyOf(n) else ByteArray(0)
        }
        if (head.size >= 4 &&
            (head[0].toInt() and 0xFF) == 0xD0 &&
            (head[1].toInt() and 0xFF) == 0xCF &&
            (head[2].toInt() and 0xFF) == 0x11 &&
            (head[3].toInt() and 0xFF) == 0xE0
        ) {
            val isEncrypted = id.madko.madtools.engine.xlsx.XlsLegacyParser().isEncryptedOle2(docxFile)
            throw IllegalArgumentException(
                if (isEncrypted) {
                    "File Word ini diproteksi password/enkripsi. Hapus password di Word terlebih dahulu sebelum konversi."
                } else {
                    "File Word lama (.doc) belum didukung. Simpan ulang sebagai .docx terlebih dahulu."
                }
            )
        }
        ZipFile(docxFile).use { zip ->
            val docEntry = zip.getEntry("word/document.xml")
                ?: return DocxDocument()

            val theme = parseTheme(zip)
            val docRels = parseRels(zip, "word/_rels/document.xml.rels", "word/")
            val (defaultPPr, defaultRPr, styles) = parseStyles(zip, theme.colors, theme.majorFont, theme.minorFont)
            val (numToAbstract, abstractLevels) = parseNumbering(zip)

            val ctx = ParseContext(
                zip = zip,
                themeColors = theme.colors,
                majorFont = theme.majorFont,
                minorFont = theme.minorFont,
                defaultPPr = defaultPPr,
                defaultRPr = defaultRPr,
                styles = styles,
                numToAbstract = numToAbstract,
                abstractLevels = abstractLevels
            )

            val docXml = zip.getInputStream(docEntry).bufferedReader(Charsets.UTF_8).readText()
            val doc = Jsoup.parse(docXml, "", Parser.xmlParser())
            val body = doc.selectFirst("w|body") ?: return DocxDocument()

            val sectPr = body.children().lastOrNull { it.tagName() == "w:sectPr" }
                ?: body.select("w|sectPr").lastOrNull()
            val (pageSetup, headerTarget, footerTarget) = parseSectPr(sectPr, docRels)

            val blocks = parseContainerBlocks(body, docRels, ctx)

            val headerBlocks = headerTarget?.let { target ->
                parseHeaderFooter(target, ctx)
            } ?: emptyList()

            val footerBlocks = footerTarget?.let { target ->
                parseHeaderFooter(target, ctx)
            } ?: emptyList()

            return DocxDocument(
                pageSetup = pageSetup,
                blocks = blocks,
                headerBlocks = headerBlocks,
                footerBlocks = footerBlocks,
                mediaBytes = ctx.mediaBytes
            )
        }
    }

    private fun parseHeaderFooter(partPath: String, ctx: ParseContext): List<DocxBlock> {
        val normalized = normalizeZipPath(partPath)
        val entry = ctx.zip.getEntry(normalized) ?: return emptyList()
        val relsPath = buildRelsPath(normalized)
        val baseDir = normalized.substringBeforeLast('/', "") .let { if (it.isEmpty()) "" else "$it/" }
        val rels = parseRels(ctx.zip, relsPath, baseDir)
        val xml = ctx.zip.getInputStream(entry).bufferedReader(Charsets.UTF_8).readText()
        val doc = Jsoup.parse(xml, "", Parser.xmlParser())
        val root = doc.children().firstOrNull() ?: return emptyList()
        return parseContainerBlocks(root, rels, ctx)
    }

    private fun parseContainerBlocks(
        container: Element,
        rels: Map<String, String>,
        ctx: ParseContext
    ): List<DocxBlock> {
        val out = mutableListOf<DocxBlock>()
        for (child in container.children()) {
            when (child.tagName()) {
                "w:p" -> {
                    val parsed = parseParagraph(child, rels, ctx)
                    out.addAll(parsed)
                }
                "w:tbl" -> {
                    out.add(parseTable(child, rels, ctx))
                }
                "w:sdt" -> {
                    val sdtContent = child.children().firstOrNull { it.tagName() == "w:sdtContent" }
                    if (sdtContent != null) {
                        out.addAll(parseContainerBlocks(sdtContent, rels, ctx))
                    }
                }
            }
        }
        return out
    }

    private fun parseParagraph(
        pEl: Element,
        rels: Map<String, String>,
        ctx: ParseContext
    ): List<DocxBlock> {
        val directPPrEl = pEl.children().firstOrNull { it.tagName() == "w:pPr" }
        val directPPr = directPPrEl?.let { parsePPr(it, ctx.themeColors, ctx.majorFont, ctx.minorFont) } ?: ParagraphProps()
        val pStyle = ctx.resolveStyle(directPPr.pStyleId ?: "Normal")

        val effPPr = directPPr
            .mergeOver(pStyle.pPr)
            .mergeOver(ctx.defaultPPr)

        val baseRPr = (directPPr.rPr ?: RunProps())
            .mergeOver(pStyle.rPr)
            .mergeOver(ctx.defaultRPr)

        // Check numbering/list marker
        val numId = effPPr.numId ?: 0
        val ilvl = effPPr.ilvl ?: 0
        var listMarker: String? = null
        var listIndentLeft = effPPr.indentLeftPt ?: 0f
        var listFirstLine = effPPr.firstLineIndentPt ?: (effPPr.hangingIndentPt?.let { -it } ?: 0f)
        if (numId > 0) {
            ctx.nextListMarker(numId, ilvl)?.let { (marker, lvl) ->
                if (marker.isNotEmpty()) {
                    listMarker = marker
                }
                if (directPPr.indentLeftPt == null && lvl.indentLeftPt != null) {
                    listIndentLeft = lvl.indentLeftPt
                }
                if (directPPr.firstLineIndentPt == null && directPPr.hangingIndentPt == null && lvl.hangingPt != null) {
                    listFirstLine = -lvl.hangingPt
                }
            }
        }

        val runs = mutableListOf<DocxRun>()
        var inField = false
        var inFieldResult = false
        val fieldInstr = StringBuilder()

        fun processRunElement(rEl: Element) {
            val directRPrEl = rEl.children().firstOrNull { it.tagName() == "w:rPr" }
            val directRPr = directRPrEl?.let { parseRPr(it, ctx.themeColors, ctx.majorFont, ctx.minorFont) } ?: RunProps()
            val charStyle = directRPr.rStyleId?.let { ctx.resolveStyle(it).rPr } ?: RunProps()
            val effRPr = directRPr.mergeOver(charStyle).mergeOver(baseRPr)

            val fontCategory = effRPr.fontCategory ?: DocxFontRegistry.mapFontCategory(effRPr.fontName)
            val fontSize = (effRPr.fontSizePt ?: 11f).coerceIn(4f, 144f)
            val bold = effRPr.bold ?: false
            val italic = effRPr.italic ?: false
            val underline = effRPr.underline ?: false
            val strike = effRPr.strike ?: false
            val colorHex = effRPr.colorHex ?: "000000"
            val highlightHex = effRPr.highlightHex
            val sup = effRPr.superscript ?: false
            val sub = effRPr.subscript ?: false

            for (rc in rEl.children()) {
                when (rc.tagName()) {
                    "w:fldChar" -> {
                        when (rc.attr("w:fldCharType").lowercase()) {
                            "begin" -> {
                                inField = true
                                inFieldResult = false
                                fieldInstr.clear()
                            }
                            "separate" -> {
                                inFieldResult = true
                                val instr = fieldInstr.toString().uppercase()
                                when {
                                    "NUMPAGES" in instr -> runs.add(
                                        DocxRun.FieldRun(DocxFieldKind.NUMPAGES, fontCategory, fontSize, bold, italic, underline, strike, colorHex, highlightHex)
                                    )
                                    Regex("\\bPAGE\\b").containsMatchIn(instr) -> runs.add(
                                        DocxRun.FieldRun(DocxFieldKind.PAGE, fontCategory, fontSize, bold, italic, underline, strike, colorHex, highlightHex)
                                    )
                                }
                            }
                            "end" -> {
                                inField = false
                                inFieldResult = false
                                fieldInstr.clear()
                            }
                        }
                    }
                    "w:instrText" -> {
                        if (inField && !inFieldResult) {
                            fieldInstr.append(rc.wholeText())
                        }
                    }
                    "w:t" -> {
                        // Skip cached result text of PAGE/NUMPAGES fields since we render them dynamically
                        if (inField && inFieldResult) {
                            val instr = fieldInstr.toString().uppercase()
                            if ("NUMPAGES" in instr || Regex("\\bPAGE\\b").containsMatchIn(instr)) {
                                continue
                            }
                        }
                        val t = rc.wholeText()
                        if (t.isNotEmpty()) {
                            runs.add(
                                DocxRun.TextRun(
                                    text = t,
                                    fontCategory = fontCategory,
                                    fontSizePt = fontSize,
                                    bold = bold,
                                    italic = italic,
                                    underline = underline,
                                    strike = strike,
                                    colorHex = colorHex,
                                    highlightHex = highlightHex,
                                    superscript = sup,
                                    subscript = sub
                                )
                            )
                        }
                    }
                    "w:tab" -> {
                        runs.add(DocxRun.TabRun(fontCategory, fontSize))
                    }
                    "w:br", "w:cr" -> {
                        val isPage = rc.attr("w:type").equals("page", ignoreCase = true)
                        runs.add(DocxRun.LineBreakRun(isPageBreak = isPage))
                    }
                    "w:drawing" -> {
                        parseDrawingRun(rc, rels, ctx)?.let { runs.add(it) }
                    }
                    "w:pict" -> {
                        parsePictRun(rc, rels, ctx)?.let { runs.add(it) }
                    }
                }
            }
        }

        for (child in pEl.children()) {
            when (child.tagName()) {
                "w:r" -> processRunElement(child)
                "w:hyperlink" -> {
                    for (hc in child.children()) {
                        if (hc.tagName() == "w:r") processRunElement(hc)
                    }
                }
                "w:fldSimple" -> {
                    val instr = child.attr("w:instr").uppercase()
                    val firstRPrEl = child.selectFirst("w|r > w|rPr")
                    val effRPr = (firstRPrEl?.let { parseRPr(it, ctx.themeColors, ctx.majorFont, ctx.minorFont) } ?: RunProps())
                        .mergeOver(baseRPr)
                    val fc = effRPr.fontCategory ?: DocxFontRegistry.mapFontCategory(effRPr.fontName)
                    val fs = (effRPr.fontSizePt ?: 10f).coerceIn(4f, 144f)
                    when {
                        "NUMPAGES" in instr -> runs.add(
                            DocxRun.FieldRun(
                                DocxFieldKind.NUMPAGES, fc, fs,
                                effRPr.bold ?: false, effRPr.italic ?: false,
                                effRPr.underline ?: false, effRPr.strike ?: false,
                                effRPr.colorHex ?: "000000", effRPr.highlightHex
                            )
                        )
                        Regex("\\bPAGE\\b").containsMatchIn(instr) -> runs.add(
                            DocxRun.FieldRun(
                                DocxFieldKind.PAGE, fc, fs,
                                effRPr.bold ?: false, effRPr.italic ?: false,
                                effRPr.underline ?: false, effRPr.strike ?: false,
                                effRPr.colorHex ?: "000000", effRPr.highlightHex
                            )
                        )
                        else -> {
                            for (hc in child.children()) {
                                if (hc.tagName() == "w:r") processRunElement(hc)
                            }
                        }
                    }
                }
                "w:ins" -> {
                    for (hc in child.children()) {
                        if (hc.tagName() == "w:r") processRunElement(hc)
                    }
                }
            }
        }

        // Check for standalone page break run inside paragraph
        val blocks = mutableListOf<DocxBlock>()
        if (effPPr.pageBreakBefore == true) {
            blocks.add(DocxBlock.DocxPageBreak)
        }

        val hasOnlyPageBreak = runs.isNotEmpty() && runs.all { it is DocxRun.LineBreakRun && it.isPageBreak }
        if (hasOnlyPageBreak) {
            blocks.add(DocxBlock.DocxPageBreak)
            return blocks
        }

        // Split inline page breaks if mixed with text
        val segments = mutableListOf<MutableList<DocxRun>>(mutableListOf())
        for (run in runs) {
            if (run is DocxRun.LineBreakRun && run.isPageBreak) {
                segments.add(mutableListOf())
            } else {
                segments.last().add(run)
            }
        }

        val markerStyle = DocxRun.TextRun(
            text = listMarker.orEmpty(),
            fontCategory = baseRPr.fontCategory ?: DocxFontRegistry.mapFontCategory(baseRPr.fontName),
            fontSizePt = (baseRPr.fontSizePt ?: 11f).coerceIn(4f, 144f),
            bold = baseRPr.bold ?: false,
            italic = baseRPr.italic ?: false,
            colorHex = baseRPr.colorHex ?: "000000"
        )

        segments.forEachIndexed { idx, segRuns ->
            if (idx > 0) blocks.add(DocxBlock.DocxPageBreak)
            blocks.add(
                DocxBlock.DocxParagraph(
                    runs = segRuns,
                    align = effPPr.align ?: DocxAlign.LEFT,
                    spaceBeforePt = if (idx == 0) (effPPr.spaceBeforePt ?: 0f) else 0f,
                    spaceAfterPt = if (idx == segments.lastIndex) (effPPr.spaceAfterPt ?: 6f) else 0f,
                    lineSpacingMultiplier = effPPr.lineSpacingMultiplier ?: 1.15f,
                    exactLineHeightPt = effPPr.exactLineHeightPt,
                    indentLeftPt = listIndentLeft,
                    indentRightPt = effPPr.indentRightPt ?: 0f,
                    firstLineIndentPt = if (idx == 0) listFirstLine else 0f,
                    listMarker = if (idx == 0) listMarker else null,
                    listMarkerStyle = if (idx == 0 && listMarker != null) markerStyle else null,
                    shadingHex = effPPr.shadingHex,
                    borders = effPPr.borders,
                    keepNext = effPPr.keepNext ?: false,
                    pageBreakBefore = false
                )
            )
        }
        return blocks
    }

    private fun parseDrawingRun(
        drawingEl: Element,
        rels: Map<String, String>,
        ctx: ParseContext
    ): DocxRun.ImageRun? {
        val container = drawingEl.selectFirst("wp|inline") ?: drawingEl.selectFirst("wp|anchor") ?: return null
        val extent = container.selectFirst("wp|extent")
        val cx = extent?.attr("cx")?.toLongOrNull() ?: 0L
        val cy = extent?.attr("cy")?.toLongOrNull() ?: 0L
        val widthPt = (cx / 12700f).coerceAtLeast(12f)
        val heightPt = (cy / 12700f).coerceAtLeast(12f)

        val blip = container.selectFirst("a|blip") ?: return null
        val embedId = blip.attr("r:embed").ifBlank { blip.attr("r:link") }
        if (embedId.isBlank()) return null
        val target = rels[embedId] ?: return null
        val mediaPath = ctx.loadMedia(target) ?: return null
        return DocxRun.ImageRun(mediaPath = mediaPath, widthPt = widthPt, heightPt = heightPt)
    }

    private fun parsePictRun(
        pictEl: Element,
        rels: Map<String, String>,
        ctx: ParseContext
    ): DocxRun.ImageRun? {
        val imageData = pictEl.selectFirst("v|imagedata") ?: return null
        val rId = imageData.attr("r:id")
        if (rId.isBlank()) return null
        val target = rels[rId] ?: return null
        val mediaPath = ctx.loadMedia(target) ?: return null

        val shape = pictEl.selectFirst("v|shape")
        val styleAttr = shape?.attr("style").orEmpty()
        val widthPt = extractCssSizePt(styleAttr, "width") ?: 120f
        val heightPt = extractCssSizePt(styleAttr, "height") ?: 80f
        return DocxRun.ImageRun(mediaPath = mediaPath, widthPt = widthPt, heightPt = heightPt)
    }

    private fun parseTable(
        tblEl: Element,
        rels: Map<String, String>,
        ctx: ParseContext
    ): DocxBlock.DocxTable {
        val tblPr = tblEl.children().firstOrNull { it.tagName() == "w:tblPr" }
        val tblStyleId = tblPr?.children()?.firstOrNull { it.tagName() == "w:tblStyle" }?.attr("w:val")
        val tblStyle = ctx.resolveStyle(tblStyleId)

        val directBorders = tblPr?.children()?.firstOrNull { it.tagName() == "w:tblBorders" }?.let { parseBorders(it, ctx.themeColors) }
        val tblBorders = mergeBorders(directBorders, tblStyle.tblBorders)

        val tblMarEl = tblPr?.children()?.firstOrNull { it.tagName() == "w:tblCellMar" }
        val tblMar = tblMarEl?.let { parseCellMargins(it) } ?: tblStyle.tblCellMar ?: CellMargins(3f, 3f, 5.4f, 5.4f)

        val tblAlign = when (tblPr?.children()?.firstOrNull { it.tagName() == "w:jc" }?.attr("w:val")?.lowercase()) {
            "center" -> DocxAlign.CENTER
            "right", "end" -> DocxAlign.RIGHT
            else -> DocxAlign.LEFT
        }
        val tblIndent = tblPr?.children()?.firstOrNull { it.tagName() == "w:tblInd" }
            ?.attr("w:w")?.toFloatOrNull()?.div(20f) ?: 0f

        val tblGrid = tblEl.children().firstOrNull { it.tagName() == "w:tblGrid" }
        val colWidthsPt = tblGrid?.children()
            ?.filter { it.tagName() == "w:gridCol" }
            ?.mapNotNull { it.attr("w:w").toFloatOrNull()?.div(20f) }
            ?: emptyList()

        val rows = mutableListOf<DocxTableRow>()
        for (trEl in tblEl.children()) {
            if (trEl.tagName() != "w:tr") continue
            val trPr = trEl.children().firstOrNull { it.tagName() == "w:trPr" }
            val isHeader = trPr?.children()?.any { it.tagName() == "w:tblHeader" && !it.attr("w:val").equals("false", true) && it.attr("w:val") != "0" } ?: false
            val cantSplit = trPr?.children()?.any { it.tagName() == "w:cantSplit" } ?: false
            val minHeightPt = trPr?.children()?.firstOrNull { it.tagName() == "w:trHeight" }
                ?.attr("w:val")?.toFloatOrNull()?.div(20f) ?: 0f

            val cells = mutableListOf<DocxTableCell>()
            for (tcEl in trEl.children()) {
                if (tcEl.tagName() != "w:tc") continue
                val tcPr = tcEl.children().firstOrNull { it.tagName() == "w:tcPr" }
                val colSpan = tcPr?.children()?.firstOrNull { it.tagName() == "w:gridSpan" }
                    ?.attr("w:val")?.toIntOrNull()?.coerceAtLeast(1) ?: 1

                val vMergeEl = tcPr?.children()?.firstOrNull { it.tagName() == "w:vMerge" }
                val vMergeVal = vMergeEl?.attr("w:val")?.lowercase()
                val vMergeRestart = vMergeEl != null && vMergeVal == "restart"
                val vMergeContinue = vMergeEl != null && vMergeVal != "restart"

                val tcWEl = tcPr?.children()?.firstOrNull { it.tagName() == "w:tcW" }
                val widthPt = if (tcWEl != null && !tcWEl.attr("w:type").equals("auto", true) && !tcWEl.attr("w:type").equals("pct", true)) {
                    tcWEl.attr("w:w").toFloatOrNull()?.div(20f)
                } else null

                val shadingHex = parseShadingFill(tcPr?.children()?.firstOrNull { it.tagName() == "w:shd" }, ctx.themeColors)
                val tcBorders = tcPr?.children()?.firstOrNull { it.tagName() == "w:tcBorders" }?.let { parseBorders(it, ctx.themeColors) }
                val tcMar = tcPr?.children()?.firstOrNull { it.tagName() == "w:tcMar" }?.let { parseCellMargins(it) }
                val vAlign = when (tcPr?.children()?.firstOrNull { it.tagName() == "w:vAlign" }?.attr("w:val")?.lowercase()) {
                    "center" -> DocxVAlign.CENTER
                    "bottom" -> DocxVAlign.BOTTOM
                    else -> DocxVAlign.TOP
                }

                val cellBlocks = parseContainerBlocks(tcEl, rels, ctx)
                cells.add(
                    DocxTableCell(
                        blocks = cellBlocks,
                        colSpan = colSpan,
                        vMergeRestart = vMergeRestart,
                        vMergeContinue = vMergeContinue,
                        widthPt = widthPt,
                        shadingHex = shadingHex,
                        borders = tcBorders,
                        paddingTopPt = tcMar?.top ?: tblMar.top ?: 3f,
                        paddingBottomPt = tcMar?.bottom ?: tblMar.bottom ?: 3f,
                        paddingLeftPt = tcMar?.left ?: tblMar.left ?: 5.4f,
                        paddingRightPt = tcMar?.right ?: tblMar.right ?: 5.4f,
                        vAlign = vAlign
                    )
                )
            }
            if (cells.isNotEmpty()) {
                rows.add(DocxTableRow(cells = cells, isHeader = isHeader, minHeightPt = minHeightPt, cantSplit = cantSplit))
            }
        }

        return DocxBlock.DocxTable(
            rows = rows,
            colWidthsPt = colWidthsPt,
            borders = tblBorders,
            align = tblAlign,
            indentLeftPt = tblIndent
        )
    }

    private fun parseSectPr(
        sectPr: Element?,
        docRels: Map<String, String>
    ): Triple<DocxPageSetup, String?, String?> {
        if (sectPr == null) return Triple(DocxPageSetup(), null, null)

        val pgSz = sectPr.children().firstOrNull { it.tagName() == "w:pgSz" }
        var wPt = pgSz?.attr("w:w")?.toFloatOrNull()?.div(20f) ?: 595.28f
        var hPt = pgSz?.attr("w:h")?.toFloatOrNull()?.div(20f) ?: 841.89f
        val isLandscape = pgSz?.attr("w:orient").equals("landscape", ignoreCase = true)
        if (isLandscape && wPt < hPt) {
            val tmp = wPt
            wPt = hPt
            hPt = tmp
        }

        val pgMar = sectPr.children().firstOrNull { it.tagName() == "w:pgMar" }
        val topPt = pgMar?.attr("w:top")?.toFloatOrNull()?.div(20f)?.coerceAtLeast(18f) ?: 72f
        val bottomPt = pgMar?.attr("w:bottom")?.toFloatOrNull()?.div(20f)?.coerceAtLeast(18f) ?: 72f
        val leftPt = pgMar?.attr("w:left")?.toFloatOrNull()?.div(20f)?.coerceAtLeast(18f) ?: 72f
        val rightPt = pgMar?.attr("w:right")?.toFloatOrNull()?.div(20f)?.coerceAtLeast(18f) ?: 72f
        val headerPt = pgMar?.attr("w:header")?.toFloatOrNull()?.div(20f)?.coerceAtLeast(12f) ?: 36f
        val footerPt = pgMar?.attr("w:footer")?.toFloatOrNull()?.div(20f)?.coerceAtLeast(12f) ?: 36f

        val headerRef = selectRef(sectPr, "w:headerReference")
        val footerRef = selectRef(sectPr, "w:footerReference")

        val setup = DocxPageSetup(
            widthPt = wPt.coerceAtLeast(144f),
            heightPt = hPt.coerceAtLeast(144f),
            marginTopPt = topPt,
            marginBottomPt = bottomPt,
            marginLeftPt = leftPt,
            marginRightPt = rightPt,
            headerPt = headerPt,
            footerPt = footerPt
        )
        return Triple(setup, headerRef?.let { docRels[it] }, footerRef?.let { docRels[it] })
    }

    private fun selectRef(sectPr: Element, tagName: String): String? {
        val refs = sectPr.children().filter { it.tagName() == tagName }
        val defaultRef = refs.firstOrNull { it.attr("w:type").equals("default", ignoreCase = true) }
        val chosen = defaultRef ?: refs.firstOrNull()
        return chosen?.attr("r:id")?.ifBlank { null }
    }

    private data class ThemeInfo(
        val colors: Map<String, String>,
        val majorFont: String?,
        val minorFont: String?
    )

    private fun parseTheme(zip: ZipFile): ThemeInfo {
        val entry = zip.getEntry("word/theme/theme1.xml")
            ?: return ThemeInfo(emptyMap(), null, null)
        val xml = zip.getInputStream(entry).bufferedReader(Charsets.UTF_8).readText()
        val doc = Jsoup.parse(xml, "", Parser.xmlParser())

        val colors = HashMap<String, String>()
        doc.selectFirst("a|clrScheme")?.children()?.forEach { c ->
            val key = c.tagName().substringAfter(':')
            val srgb = c.selectFirst("a|srgbClr")?.attr("val")
            val sysClr = c.selectFirst("a|sysClr")?.attr("lastClr")
            val hex = cleanHexColor(srgb ?: sysClr)
            if (hex != null) {
                colors[key] = hex
                when (key) {
                    "dk1" -> colors["text1"] = hex
                    "lt1" -> colors["background1"] = hex
                    "dk2" -> colors["text2"] = hex
                    "lt2" -> colors["background2"] = hex
                }
            }
        }

        val majorFont = doc.selectFirst("a|majorFont a|latin")?.attr("typeface")?.ifBlank { null }
        val minorFont = doc.selectFirst("a|minorFont a|latin")?.attr("typeface")?.ifBlank { null }
        return ThemeInfo(colors, majorFont, minorFont)
    }

    private fun parseRels(zip: ZipFile, relsPath: String, baseDir: String): Map<String, String> {
        val entry = zip.getEntry(relsPath) ?: return emptyMap()
        val xml = zip.getInputStream(entry).bufferedReader(Charsets.UTF_8).readText()
        val doc = Jsoup.parse(xml, "", Parser.xmlParser())
        val map = HashMap<String, String>()
        for (rel in doc.select("Relationship")) {
            val id = rel.attr("Id")
            val target = rel.attr("Target")
            val mode = rel.attr("TargetMode")
            if (id.isNotBlank() && target.isNotBlank() && !mode.equals("External", ignoreCase = true)) {
                val resolved = if (target.startsWith("/")) {
                    target.removePrefix("/")
                } else {
                    normalizeZipPath(baseDir + target)
                }
                map[id] = resolved
            }
        }
        return map
    }

    private fun parseStyles(
        zip: ZipFile,
        themeColors: Map<String, String>,
        majorFont: String?,
        minorFont: String?
    ): Triple<ParagraphProps, RunProps, Map<String, StyleProps>> {
        val entry = zip.getEntry("word/styles.xml")
            ?: return Triple(ParagraphProps(spaceAfterPt = 6f), RunProps(fontSizePt = 11f), emptyMap())
        val xml = zip.getInputStream(entry).bufferedReader(Charsets.UTF_8).readText()
        val doc = Jsoup.parse(xml, "", Parser.xmlParser())

        val docDefaults = doc.selectFirst("w|docDefaults")
        val defaultRPr = docDefaults?.selectFirst("w|rPrDefault > w|rPr")
            ?.let { parseRPr(it, themeColors, majorFont, minorFont) }
            ?: RunProps(fontSizePt = 11f)
        val defaultPPr = docDefaults?.selectFirst("w|pPrDefault > w|pPr")
            ?.let { parsePPr(it, themeColors, majorFont, minorFont) }
            ?: ParagraphProps(spaceAfterPt = 6f)

        val styles = HashMap<String, StyleProps>()
        for (sEl in doc.select("w|style")) {
            val id = sEl.attr("w:styleId")
            if (id.isBlank()) continue
            val basedOn = sEl.children().firstOrNull { it.tagName() == "w:basedOn" }?.attr("w:val")?.ifBlank { null }
            val pPr = sEl.children().firstOrNull { it.tagName() == "w:pPr" }
                ?.let { parsePPr(it, themeColors, majorFont, minorFont) } ?: ParagraphProps()
            val rPr = sEl.children().firstOrNull { it.tagName() == "w:rPr" }
                ?.let { parseRPr(it, themeColors, majorFont, minorFont) } ?: RunProps()
            val tblPr = sEl.children().firstOrNull { it.tagName() == "w:tblPr" }
            val tblBorders = tblPr?.children()?.firstOrNull { it.tagName() == "w:tblBorders" }?.let { parseBorders(it, themeColors) }
            val tblCellMar = tblPr?.children()?.firstOrNull { it.tagName() == "w:tblCellMar" }?.let { parseCellMargins(it) }
            styles[id] = StyleProps(basedOn, pPr, rPr, tblBorders, tblCellMar)
        }
        return Triple(defaultPPr, defaultRPr, styles)
    }

    private fun parseNumbering(zip: ZipFile): Pair<Map<Int, Int>, Map<Int, Map<Int, NumberingLevel>>> {
        val entry = zip.getEntry("word/numbering.xml") ?: return emptyMap<Int, Int>() to emptyMap()
        val xml = zip.getInputStream(entry).bufferedReader(Charsets.UTF_8).readText()
        val doc = Jsoup.parse(xml, "", Parser.xmlParser())

        val numToAbstract = HashMap<Int, Int>()
        for (numEl in doc.select("w|num")) {
            val numId = numEl.attr("w:numId").toIntOrNull() ?: continue
            val absId = numEl.selectFirst("w|abstractNumId")?.attr("w:val")?.toIntOrNull() ?: continue
            numToAbstract[numId] = absId
        }

        val abstractLevels = HashMap<Int, Map<Int, NumberingLevel>>()
        for (absEl in doc.select("w|abstractNum")) {
            val absId = absEl.attr("w:abstractNumId").toIntOrNull() ?: continue
            val levels = HashMap<Int, NumberingLevel>()
            for (lvlEl in absEl.select("w|lvl")) {
                val ilvl = lvlEl.attr("w:ilvl").toIntOrNull() ?: continue
                val numFmt = lvlEl.selectFirst("w|numFmt")?.attr("w:val") ?: "bullet"
                val lvlText = lvlEl.selectFirst("w|lvlText")?.attr("w:val") ?: "\u2022"
                val start = lvlEl.selectFirst("w|start")?.attr("w:val")?.toIntOrNull() ?: 1
                val ind = lvlEl.selectFirst("w|pPr > w|ind")
                val leftPt = ind?.attr("w:left")?.toFloatOrNull()?.div(20f)
                val hangingPt = ind?.attr("w:hanging")?.toFloatOrNull()?.div(20f)
                levels[ilvl] = NumberingLevel(numFmt, lvlText, start, leftPt, hangingPt)
            }
            abstractLevels[absId] = levels
        }
        return numToAbstract to abstractLevels
    }

    private fun parsePPr(
        el: Element,
        themeColors: Map<String, String>,
        majorFont: String?,
        minorFont: String?
    ): ParagraphProps {
        var pStyleId: String? = null
        var align: DocxAlign? = null
        var spaceBefore: Float? = null
        var spaceAfter: Float? = null
        var lineMult: Float? = null
        var exactLine: Float? = null
        var indentLeft: Float? = null
        var indentRight: Float? = null
        var firstLine: Float? = null
        var hanging: Float? = null
        var numId: Int? = null
        var ilvl: Int? = null
        var shadingHex: String? = null
        var borders: DocxBorders? = null
        var keepNext: Boolean? = null
        var pageBreakBefore: Boolean? = null
        var rPr: RunProps? = null

        for (c in el.children()) {
            when (c.tagName()) {
                "w:pStyle" -> pStyleId = c.attr("w:val").ifBlank { null }
                "w:jc" -> align = when (c.attr("w:val").lowercase()) {
                    "center" -> DocxAlign.CENTER
                    "right", "end" -> DocxAlign.RIGHT
                    "both", "distribute" -> DocxAlign.JUSTIFY
                    "left", "start" -> DocxAlign.LEFT
                    else -> null
                }
                "w:spacing" -> {
                    c.attr("w:before").toFloatOrNull()?.let { spaceBefore = it / 20f }
                    c.attr("w:after").toFloatOrNull()?.let { spaceAfter = it / 20f }
                    val lineVal = c.attr("w:line").toFloatOrNull()
                    val rule = c.attr("w:lineRule").lowercase()
                    if (lineVal != null && lineVal > 0f) {
                        when (rule) {
                            "exact" -> exactLine = lineVal / 20f
                            "atleast" -> lineMult = max(1.0f, (lineVal / 20f) / 12f)
                            else -> lineMult = (lineVal / 240f).coerceIn(0.8f, 3.0f)
                        }
                    }
                }
                "w:ind" -> {
                    c.attr("w:left").ifBlank { c.attr("w:start") }.toFloatOrNull()?.let { indentLeft = it / 20f }
                    c.attr("w:right").ifBlank { c.attr("w:end") }.toFloatOrNull()?.let { indentRight = it / 20f }
                    c.attr("w:firstLine").toFloatOrNull()?.let { firstLine = it / 20f }
                    c.attr("w:hanging").toFloatOrNull()?.let { hanging = it / 20f }
                }
                "w:numPr" -> {
                    numId = c.children().firstOrNull { it.tagName() == "w:numId" }?.attr("w:val")?.toIntOrNull()
                    ilvl = c.children().firstOrNull { it.tagName() == "w:ilvl" }?.attr("w:val")?.toIntOrNull() ?: 0
                }
                "w:shd" -> shadingHex = parseShadingFill(c, themeColors)
                "w:pBdr" -> borders = parseBorders(c, themeColors)
                "w:keepNext" -> keepNext = parseBoolElement(c)
                "w:pageBreakBefore" -> pageBreakBefore = parseBoolElement(c)
                "w:rPr" -> rPr = parseRPr(c, themeColors, majorFont, minorFont)
            }
        }

        return ParagraphProps(
            pStyleId = pStyleId,
            align = align,
            spaceBeforePt = spaceBefore,
            spaceAfterPt = spaceAfter,
            lineSpacingMultiplier = lineMult,
            exactLineHeightPt = exactLine,
            indentLeftPt = indentLeft,
            indentRightPt = indentRight,
            firstLineIndentPt = firstLine,
            hangingIndentPt = hanging,
            numId = numId,
            ilvl = ilvl,
            shadingHex = shadingHex,
            borders = borders,
            keepNext = keepNext,
            pageBreakBefore = pageBreakBefore,
            rPr = rPr
        )
    }

    private fun parseRPr(
        el: Element,
        themeColors: Map<String, String>,
        majorFont: String?,
        minorFont: String?
    ): RunProps {
        var rStyleId: String? = null
        var fontName: String? = null
        var fontCategory: DocxFontCategory? = null
        var fontSizePt: Float? = null
        var bold: Boolean? = null
        var italic: Boolean? = null
        var underline: Boolean? = null
        var strike: Boolean? = null
        var colorHex: String? = null
        var highlightHex: String? = null
        var sup: Boolean? = null
        var sub: Boolean? = null

        for (c in el.children()) {
            when (c.tagName()) {
                "w:rStyle" -> rStyleId = c.attr("w:val").ifBlank { null }
                "w:rFonts" -> {
                    val direct = c.attr("w:ascii").ifBlank { c.attr("w:hAnsi") }.ifBlank { c.attr("w:cs") }
                    val themeFont = when {
                        c.attr("w:asciiTheme").startsWith("major", true) -> majorFont
                        c.attr("w:asciiTheme").startsWith("minor", true) -> minorFont
                        else -> null
                    }
                    val chosen = direct.ifBlank { themeFont.orEmpty() }.ifBlank { null }
                    if (chosen != null) {
                        fontName = chosen
                        fontCategory = DocxFontRegistry.mapFontCategory(chosen)
                    }
                }
                "w:sz", "w:szCs" -> {
                    if (c.tagName() == "w:sz" || fontSizePt == null) {
                        c.attr("w:val").toFloatOrNull()?.let { fontSizePt = it / 2f }
                    }
                }
                "w:b" -> bold = parseBoolElement(c)
                "w:i" -> italic = parseBoolElement(c)
                "w:u" -> {
                    val v = c.attr("w:val").lowercase()
                    underline = v != "none" && v != "false" && v != "0"
                }
                "w:strike", "w:dstrike" -> strike = parseBoolElement(c)
                "w:color" -> {
                    val direct = cleanHexColor(c.attr("w:val"))
                    val themeKey = c.attr("w:themeColor").ifBlank { null }
                    colorHex = direct ?: themeKey?.let { themeColors[it] }
                }
                "w:highlight" -> highlightHex = mapHighlightColor(c.attr("w:val"))
                "w:shd" -> {
                    if (highlightHex == null) {
                        highlightHex = parseShadingFill(c, themeColors)
                    }
                }
                "w:vertAlign" -> when (c.attr("w:val").lowercase()) {
                    "superscript" -> { sup = true; sub = false }
                    "subscript" -> { sub = true; sup = false }
                    "baseline" -> { sup = false; sub = false }
                }
            }
        }

        return RunProps(
            rStyleId = rStyleId,
            fontName = fontName,
            fontCategory = fontCategory,
            fontSizePt = fontSizePt,
            bold = bold,
            italic = italic,
            underline = underline,
            strike = strike,
            colorHex = colorHex,
            highlightHex = highlightHex,
            superscript = sup,
            subscript = sub
        )
    }

    private fun parseBorders(el: Element, themeColors: Map<String, String>): DocxBorders {
        fun one(tag: String): DocxBorder? {
            val b = el.children().firstOrNull { it.tagName() == tag } ?: return null
            val style = b.attr("w:val").ifBlank { "single" }
            if (style.equals("none", true) || style.equals("nil", true)) {
                return DocxBorder("none", 0f, "000000")
            }
            val szEighths = b.attr("w:sz").toFloatOrNull() ?: 4f
            val widthPt = (szEighths / 8f).coerceIn(0.25f, 12f)
            val color = cleanHexColor(b.attr("w:color"))
                ?: b.attr("w:themeColor").ifBlank { null }?.let { themeColors[it] }
                ?: "000000"
            return DocxBorder(style, widthPt, color)
        }
        return DocxBorders(
            top = one("w:top"),
            bottom = one("w:bottom"),
            left = one("w:left") ?: one("w:start"),
            right = one("w:right") ?: one("w:end"),
            insideH = one("w:insideH"),
            insideV = one("w:insideV")
        )
    }

    private fun mergeBorders(direct: DocxBorders?, base: DocxBorders?): DocxBorders? {
        if (direct == null) return base
        if (base == null) return direct
        return DocxBorders(
            top = direct.top ?: base.top,
            bottom = direct.bottom ?: base.bottom,
            left = direct.left ?: base.left,
            right = direct.right ?: base.right,
            insideH = direct.insideH ?: base.insideH,
            insideV = direct.insideV ?: base.insideV
        )
    }

    private fun parseCellMargins(el: Element): CellMargins {
        fun valPt(tag: String): Float? =
            el.children().firstOrNull { it.tagName() == tag }?.attr("w:w")?.toFloatOrNull()?.div(20f)
        return CellMargins(
            top = valPt("w:top"),
            bottom = valPt("w:bottom"),
            left = valPt("w:left") ?: valPt("w:start"),
            right = valPt("w:right") ?: valPt("w:end")
        )
    }

    private fun parseShadingFill(el: Element?, themeColors: Map<String, String>): String? {
        if (el == null) return null
        val fill = el.attr("w:fill")
        if (fill.isNotBlank() && !fill.equals("auto", true)) {
            return cleanHexColor(fill)
        }
        val themeFill = el.attr("w:themeFill").ifBlank { null }
        return themeFill?.let { themeColors[it] }
    }

    private fun parseBoolElement(el: Element): Boolean {
        val v = el.attr("w:val").lowercase()
        return v != "false" && v != "0" && v != "off"
    }

    private fun cleanHexColor(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val s = raw.removePrefix("#").trim()
        if (s.equals("auto", true)) return null
        return if (s.length == 6 && s.all { it.isDigit() || it in 'a'..'f' || it in 'A'..'F' }) {
            s.uppercase()
        } else null
    }

    private fun mapHighlightColor(raw: String?): String? = when (raw?.lowercase()) {
        "yellow" -> "FFFF00"
        "green" -> "00FF00"
        "cyan" -> "00FFFF"
        "magenta" -> "FF00FF"
        "blue" -> "0000FF"
        "red" -> "FF0000"
        "darkblue" -> "000080"
        "darkcyan" -> "008080"
        "darkgreen" -> "008000"
        "darkmagenta" -> "800080"
        "darkred" -> "800000"
        "darkyellow" -> "808000"
        "darkgray" -> "A9A9A9"
        "lightgray" -> "D3D3D3"
        "black" -> "000000"
        "white" -> "FFFFFF"
        else -> null
    }

    private fun extractCssSizePt(style: String, prop: String): Float? {
        val regex = Regex("""\b$prop\s*:\s*([0-9.]+)\s*(pt|in|cm|mm|px)""", RegexOption.IGNORE_CASE)
        val match = regex.find(style) ?: return null
        val num = match.groupValues[1].toFloatOrNull() ?: return null
        return when (match.groupValues[2].lowercase()) {
            "pt" -> num
            "in" -> num * 72f
            "cm" -> num * 28.3465f
            "mm" -> num * 2.83465f
            "px" -> num * 0.75f
            else -> num
        }
    }

    companion object {
        private fun formatNumber(value: Int, fmt: String): String = when (fmt.lowercase()) {
            "lowerletter" -> toAlpha(value).lowercase()
            "upperletter" -> toAlpha(value)
            "lowerroman" -> toRoman(value).lowercase()
            "upperroman" -> toRoman(value)
            else -> value.toString()
        }

        private fun toAlpha(num: Int): String {
            var n = num.coerceAtLeast(1)
            val sb = StringBuilder()
            while (n > 0) {
                n--
                sb.append(('A' + (n % 26)))
                n /= 26
            }
            return sb.reverse().toString()
        }

        private fun toRoman(num: Int): String {
            var n = num.coerceIn(1, 3999)
            val pairs = listOf(
                1000 to "M", 900 to "CM", 500 to "D", 400 to "CD",
                100 to "C", 90 to "XC", 50 to "L", 40 to "XL",
                10 to "X", 9 to "IX", 5 to "V", 4 to "IV", 1 to "I"
            )
            val sb = StringBuilder()
            for ((v, sym) in pairs) {
                while (n >= v) {
                    sb.append(sym)
                    n -= v
                }
            }
            return sb.toString()
        }

        internal fun normalizeZipPath(path: String): String {
            val parts = path.replace('\\', '/').split('/')
            val stack = ArrayDeque<String>()
            for (p in parts) {
                when (p) {
                    "", "." -> Unit
                    ".." -> if (stack.isNotEmpty()) stack.removeLast()
                    else -> stack.addLast(p)
                }
            }
            return stack.joinToString("/")
        }

        internal fun buildRelsPath(partPath: String): String {
            val slash = partPath.lastIndexOf('/')
            return if (slash < 0) {
                "_rels/$partPath.rels"
            } else {
                val dir = partPath.substring(0, slash)
                val name = partPath.substring(slash + 1)
                "$dir/_rels/$name.rels"
            }
        }
    }
}
