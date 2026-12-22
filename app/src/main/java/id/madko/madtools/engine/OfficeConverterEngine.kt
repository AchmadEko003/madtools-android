package id.madko.madtools.engine

import android.content.Context
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.text.PDFTextStripper
import id.madko.madtools.engine.docx.DocxParser
import id.madko.madtools.engine.docx.DocxToPdfRenderer
import id.madko.madtools.engine.docx.PdfToDocxConverter
import org.jsoup.Jsoup
import org.jsoup.parser.Parser
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/**
 * Pure Kotlin 100%-offline OOXML (.docx, .xlsx, .pptx) converter & Markdown extractor.
 * Avoids heavy Apache POI / java.awt dependencies while producing valid Office Open XML archives.
 */
class OfficeConverterEngine(
    private val context: Context? = null
) {

    fun pdfToWord(
        pdfFile: File,
        outputDocx: File,
        mode: PdfToWordMode = PdfToWordMode.EDITABLE_LAYOUT
    ): Int {
        return PdfToDocxConverter().convert(pdfFile, outputDocx, mode)
    }

    fun wordToPdf(docxFile: File, outputPdf: File) {
        val parsed = DocxParser().parse(docxFile)
        DocxToPdfRenderer().render(parsed, outputPdf, context)
    }

    fun wordToMarkdown(docxFile: File): String {
        val paragraphs = readDocxParagraphs(docxFile)
        return paragraphs.joinToString("\n\n")
    }

    fun pdfToExcel(pdfFile: File, outputXlsx: File): Int {
        val pages = extractPdfPageTexts(pdfFile)
        val rows = pages.flatMap { it.lines() }
            .filter { it.isNotBlank() }
            .map { line -> line.split(Regex("\\s{2,}|\\t")).map { it.trim() } }
        writeXlsxFromRows(rows.ifEmpty { listOf(listOf("(Empty PDF)")) }, outputXlsx)
        return rows.size
    }

    fun excelToPdf(xlsxFile: File, outputPdf: File) {
        val rows = readXlsxRows(xlsxFile)
        val lines = rows.map { it.joinToString("  |  ") }
        writeLinesToPdf(lines, outputPdf)
    }

    fun excelToMarkdown(xlsxFile: File): String {
        val rows = readXlsxRows(xlsxFile)
        if (rows.isEmpty()) return "_Empty spreadsheet_"
        val colCount = rows.maxOf { it.size }.coerceAtLeast(1)
        val sb = StringBuilder()
        val header = rows.first()
        sb.appendLine("| " + (0 until colCount).joinToString(" | ") { header.getOrElse(it) { "" } } + " |")
        sb.appendLine("| " + (0 until colCount).joinToString(" | ") { "---" } + " |")
        rows.drop(1).forEach { row ->
            sb.appendLine("| " + (0 until colCount).joinToString(" | ") { row.getOrElse(it) { "" } } + " |")
        }
        return sb.toString().trim()
    }

    fun pdfToPpt(pdfFile: File, outputPptx: File): Int {
        val pages = extractPdfPageTexts(pdfFile)
        writePptxFromSlides(pages, outputPptx)
        return pages.size
    }

    fun pptToPdf(pptxFile: File, outputPdf: File) {
        val slides = readPptxSlides(pptxFile)
        val lines = slides.flatMapIndexed { index, text ->
            listOf("=== Slide ${index + 1} ===") + text.lines() + listOf("")
        }
        writeLinesToPdf(lines, outputPdf)
    }

    fun pptToMarkdown(pptxFile: File): String {
        val slides = readPptxSlides(pptxFile)
        return slides.mapIndexed { idx, text ->
            "## Slide ${idx + 1}\n\n${text.trim()}"
        }.joinToString("\n\n---\n\n")
    }

    // --- Readers ---

    fun readDocxParagraphs(docxFile: File): List<String> {
        ZipFile(docxFile).use { zip ->
            val entry = zip.getEntry("word/document.xml") ?: return emptyList()
            val xml = zip.getInputStream(entry).bufferedReader().readText()
            val doc = Jsoup.parse(xml, "", Parser.xmlParser())
            return doc.select("w|p").mapNotNull { p ->
                val text = p.select("w|t").joinToString("") { it.text() }.trim()
                text.ifBlank { null }
            }
        }
    }

    fun readXlsxRows(xlsxFile: File): List<List<String>> {
        ZipFile(xlsxFile).use { zip ->
            val sharedStrings = mutableListOf<String>()
            zip.getEntry("xl/sharedStrings.xml")?.let { ssEntry ->
                val ssXml = zip.getInputStream(ssEntry).bufferedReader().readText()
                val ssDoc = Jsoup.parse(ssXml, "", Parser.xmlParser())
                ssDoc.select("si").forEach { si ->
                    sharedStrings.add(si.select("t").joinToString("") { it.text() })
                }
            }

            val sheetEntries = zip.entries().asSequence()
                .filter { it.name.startsWith("xl/worksheets/sheet") && it.name.endsWith(".xml") }
                .sortedBy { it.name }
                .toList()

            val allRows = mutableListOf<List<String>>()
            for (sheet in sheetEntries) {
                val xml = zip.getInputStream(sheet).bufferedReader().readText()
                val doc = Jsoup.parse(xml, "", Parser.xmlParser())
                doc.select("row").forEach { rowEl ->
                    val cells = rowEl.select("c").map { c ->
                        val type = c.attr("t")
                        val v = c.selectFirst("v")?.text().orEmpty()
                        val inline = c.selectFirst("is t")?.text().orEmpty()
                        when {
                            inline.isNotEmpty() -> inline
                            type == "s" -> v.toIntOrNull()?.let { sharedStrings.getOrNull(it) }.orEmpty()
                            else -> v
                        }
                    }
                    if (cells.any { it.isNotBlank() }) allRows.add(cells)
                }
            }
            return allRows
        }
    }

    fun readPptxSlides(pptxFile: File): List<String> {
        ZipFile(pptxFile).use { zip ->
            val slideEntries = zip.entries().asSequence()
                .filter { it.name.startsWith("ppt/slides/slide") && it.name.endsWith(".xml") }
                .sortedBy { entry ->
                    entry.name.removePrefix("ppt/slides/slide").removeSuffix(".xml").toIntOrNull() ?: 0
                }
                .toList()

            return slideEntries.map { entry ->
                val xml = zip.getInputStream(entry).bufferedReader().readText()
                val doc = Jsoup.parse(xml, "", Parser.xmlParser())
                doc.select("a|p").mapNotNull { p ->
                    val t = p.select("a|t").joinToString("") { it.text() }.trim()
                    t.ifBlank { null }
                }.joinToString("\n")
            }
        }
    }

    // --- Writers (Minimal valid OOXML archives) ---

    fun writeDocxFromPages(pages: List<String>, outputDocx: File) {
        val bodyParagraphs = pages.flatMap { page ->
            page.lines().filter { it.isNotBlank() }
        }.ifEmpty { listOf("Empty document") }

        val paragraphsXml = bodyParagraphs.joinToString("\n") { line ->
            """<w:p><w:r><w:t xml:space="preserve">${escapeXml(line)}</w:t></w:r></w:p>"""
        }

        val documentXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
  <w:body>
    $paragraphsXml
    <w:sectPr/>
  </w:body>
</w:document>"""

        val contentTypes = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
</Types>"""

        val rels = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
</Relationships>"""

        ZipOutputStream(FileOutputStream(outputDocx)).use { zos ->
            zos.putTextEntry("[Content_Types].xml", contentTypes)
            zos.putTextEntry("_rels/.rels", rels)
            zos.putTextEntry("word/document.xml", documentXml)
        }
    }

    fun writeXlsxFromRows(rows: List<List<String>>, outputXlsx: File) {
        val rowsXml = rows.mapIndexed { rIdx, cols ->
            val cellsXml = cols.mapIndexed { cIdx, value ->
                val colRef = columnName(cIdx) + (rIdx + 1)
                """<c r="$colRef" t="inlineStr"><is><t>${escapeXml(value)}</t></is></c>"""
            }.joinToString("")
            """<row r="${rIdx + 1}">$cellsXml</row>"""
        }.joinToString("\n")

        val sheetXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
  <sheetData>
    $rowsXml
  </sheetData>
</worksheet>"""

        val workbookXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
  <sheets>
    <sheet name="Sheet1" sheetId="1" r:id="rId1"/>
  </sheets>
</workbook>"""

        val wbRels = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
</Relationships>"""

        val rootRels = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
</Relationships>"""

        val contentTypes = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
  <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
</Types>"""

        ZipOutputStream(FileOutputStream(outputXlsx)).use { zos ->
            zos.putTextEntry("[Content_Types].xml", contentTypes)
            zos.putTextEntry("_rels/.rels", rootRels)
            zos.putTextEntry("xl/workbook.xml", workbookXml)
            zos.putTextEntry("xl/_rels/workbook.xml.rels", wbRels)
            zos.putTextEntry("xl/worksheets/sheet1.xml", sheetXml)
        }
    }

    fun writePptxFromSlides(slides: List<String>, outputPptx: File) {
        val safeSlides = slides.ifEmpty { listOf("Empty presentation") }
        val slideIdEntries = safeSlides.indices.joinToString("\n") { i ->
            """<p:sldId id="${256 + i}" r:id="rId${i + 1}"/>"""
        }
        val presRels = safeSlides.indices.joinToString("\n") { i ->
            """<Relationship Id="rId${i + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slide" Target="slides/slide${i + 1}.xml"/>"""
        }
        val contentOverrides = safeSlides.indices.joinToString("\n") { i ->
            """<Override PartName="/ppt/slides/slide${i + 1}.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.slide+xml"/>"""
        }

        val presentationXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<p:presentation xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main">
  <p:sldIdLst>$slideIdEntries</p:sldIdLst>
  <p:sldSz cx="9144000" cy="6858000" type="screen4x3"/>
  <p:notesSz cx="6858000" cy="9144000"/>
</p:presentation>"""

        val presRelsXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  $presRels
</Relationships>"""

        val rootRels = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="ppt/presentation.xml"/>
</Relationships>"""

        val contentTypes = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/ppt/presentation.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.presentation.main+xml"/>
  $contentOverrides
</Types>"""

        ZipOutputStream(FileOutputStream(outputPptx)).use { zos ->
            zos.putTextEntry("[Content_Types].xml", contentTypes)
            zos.putTextEntry("_rels/.rels", rootRels)
            zos.putTextEntry("ppt/presentation.xml", presentationXml)
            zos.putTextEntry("ppt/_rels/presentation.xml.rels", presRelsXml)

            safeSlides.forEachIndexed { idx, slideText ->
                val paras = slideText.lines().filter { it.isNotBlank() }.ifEmpty { listOf("Slide ${idx + 1}") }
                val parasXml = paras.joinToString("\n") { line ->
                    "<a:p><a:r><a:t>${escapeXml(line)}</a:t></a:r></a:p>"
                }
                val slideXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<p:sld xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main">
  <p:cSld>
    <p:spTree>
      <p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr>
      <p:grpSpPr/>
      <p:sp>
        <p:nvSpPr><p:cNvPr id="2" name="TextBox 1"/><p:cNvSpPr txBox="1"/><p:nvPr/></p:nvSpPr>
        <p:spPr><a:xfrm><a:off x="457200" y="457200"/><a:ext cx="8229600" cy="5943600"/></a:xfrm><a:prstGeom prst="rect"><a:avLst/></a:prstGeom></p:spPr>
        <p:txBody><a:bodyPr/><a:lstStyle/>$parasXml</p:txBody>
      </p:sp>
    </p:spTree>
  </p:cSld>
</p:sld>"""
                zos.putTextEntry("ppt/slides/slide${idx + 1}.xml", slideXml)
            }
        }
    }

    // --- Helpers ---

    private fun extractPdfPageTexts(pdfFile: File): List<String> {
        PDDocument.load(pdfFile).use { doc ->
            val stripper = PDFTextStripper()
            return (1..doc.numberOfPages).map { p ->
                stripper.startPage = p
                stripper.endPage = p
                runCatching { stripper.getText(doc) }.getOrDefault("")
            }
        }
    }

    private fun writeLinesToPdf(lines: List<String>, outputPdf: File) {
        PDDocument().use { doc ->
            val font = PDType1Font.HELVETICA
            val fontSize = 11f
            val margin = 48f
            val lineHeight = 15f
            var page = PDPage(PDRectangle.A4)
            doc.addPage(page)
            var cs = PDPageContentStream(doc, page)
            var y = page.mediaBox.height - margin
            cs.beginText()
            cs.setFont(font, fontSize)
            cs.newLineAtOffset(margin, y)

            val maxWidth = page.mediaBox.width - margin * 2
            val allLines = lines.ifEmpty { listOf("") }

            for (raw in allLines) {
                val safe = raw.replace(Regex("[^\\x20-\\x7E]"), " ")
                val wrapped = wrapLine(safe, font, fontSize, maxWidth)
                for (wLine in wrapped) {
                    if (y <= margin + lineHeight) {
                        cs.endText()
                        cs.close()
                        page = PDPage(PDRectangle.A4)
                        doc.addPage(page)
                        cs = PDPageContentStream(doc, page)
                        y = page.mediaBox.height - margin
                        cs.beginText()
                        cs.setFont(font, fontSize)
                        cs.newLineAtOffset(margin, y)
                    }
                    cs.showText(wLine)
                    cs.newLineAtOffset(0f, -lineHeight)
                    y -= lineHeight
                }
            }
            cs.endText()
            cs.close()
            doc.save(outputPdf)
        }
    }

    private fun wrapLine(text: String, font: PDType1Font, fontSize: Float, maxWidth: Float): List<String> {
        if (text.isEmpty()) return listOf("")
        val words = text.split(" ")
        val out = mutableListOf<String>()
        var current = StringBuilder()
        for (word in words) {
            val candidate = if (current.isEmpty()) word else "$current $word"
            val w = runCatching { font.getStringWidth(candidate) / 1000f * fontSize }.getOrDefault(0f)
            if (w > maxWidth && current.isNotEmpty()) {
                out.add(current.toString())
                current = StringBuilder(word)
            } else {
                current = StringBuilder(candidate)
            }
        }
        if (current.isNotEmpty()) out.add(current.toString())
        return out
    }

    private fun ZipOutputStream.putTextEntry(name: String, content: String) {
        putNextEntry(ZipEntry(name))
        write(content.toByteArray(Charsets.UTF_8))
        closeEntry()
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

    private fun escapeXml(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")
}
