package id.madko.madtools

import id.madko.madtools.engine.docx.DocxBlock
import id.madko.madtools.engine.docx.DocxFieldKind
import id.madko.madtools.engine.docx.DocxFontCategory
import id.madko.madtools.engine.docx.DocxFontRegistry
import id.madko.madtools.engine.docx.DocxParser
import id.madko.madtools.engine.docx.DocxRun
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileOutputStream
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class DocxConversionTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    // Minimal valid 2x2 red PNG image
    private val samplePngBytes: ByteArray = Base64.getDecoder().decode(
        "iVBORw0KGgoAAAANSUhEUgAAAAIAAAACCAIAAAD91JpzAAAAFElEQVR4nGP8z8DAwMDAxMDAwMDAAQAEAQH/X5v3LwAAAABJRU5ErkJggg=="
    )

    @Test
    fun richDocxParserExtractsStylesListsTablesImagesHeadersAndPageBreaks() {
        val docx = tempFolder.newFile("rich_sample.docx")
        createRichDocx(docx)

        val parsed = DocxParser().parse(docx)

        // Page setup (A4 with 72pt margins)
        assertEquals(595.3f, parsed.pageSetup.widthPt, 0.5f)
        assertEquals(841.9f, parsed.pageSetup.heightPt, 0.5f)
        assertEquals(72f, parsed.pageSetup.marginTopPt, 0.1f)
        assertEquals(72f, parsed.pageSetup.marginBottomPt, 0.1f)
        assertEquals(72f, parsed.pageSetup.marginLeftPt, 0.1f)
        assertEquals(72f, parsed.pageSetup.marginRightPt, 0.1f)

        val paragraphs = parsed.blocks.filterIsInstance<DocxBlock.DocxParagraph>()
        val heading = paragraphs.first()
        assertTrue("Expected keepNext on Heading1", heading.keepNext)
        val headingRun = heading.runs.filterIsInstance<DocxRun.TextRun>().first()
        assertEquals("Quarterly Report", headingRun.text)
        assertTrue(headingRun.bold)
        assertEquals(18f, headingRun.fontSizePt, 0.1f)
        assertEquals("1D9BF0", headingRun.colorHex)

        // Inline styled runs
        val summaryRuns = paragraphs[1].runs.filterIsInstance<DocxRun.TextRun>()
        val boldRun = summaryRuns.first { it.text.contains("Important Summary") }
        assertTrue(boldRun.bold)
        assertEquals("0B5CAD", boldRun.colorHex)
        val italicHighlight = summaryRuns.first { it.text.contains("highlighted italic") }
        assertTrue(italicHighlight.italic)
        assertEquals("FFFF00", italicHighlight.highlightHex)

        // Numbering list marker
        val listPara = paragraphs.first { p ->
            p.runs.filterIsInstance<DocxRun.TextRun>().any { it.text.contains("First item") }
        }
        assertEquals("1.", listPara.listMarker)

        // Embedded image run & media bytes
        val imageRun = paragraphs.flatMap { it.runs }.filterIsInstance<DocxRun.ImageRun>().firstOrNull()
        assertNotNull("Expected ImageRun in parsed document", imageRun)
        assertEquals("word/media/logo.png", imageRun!!.mediaPath)
        assertArrayEquals(samplePngBytes, parsed.mediaBytes["word/media/logo.png"])

        // Table structure
        val table = parsed.blocks.filterIsInstance<DocxBlock.DocxTable>().firstOrNull()
        assertNotNull("Expected parsed table", table)
        assertEquals(2, table!!.rows.size)
        val headerRow = table.rows[0]
        assertTrue(headerRow.isHeader)
        assertEquals(2, headerRow.cells[0].colSpan)
        assertEquals("E3F3FE", headerRow.cells[0].shadingHex)
        assertTrue(table.borders?.top?.isVisible == true)

        // Explicit page break before "Page Two Content"
        val breakIdx = parsed.blocks.indexOfFirst { it is DocxBlock.DocxPageBreak }
        assertTrue("Expected DocxPageBreak block", breakIdx >= 0)
        val afterBreak = parsed.blocks.drop(breakIdx + 1)
            .filterIsInstance<DocxBlock.DocxParagraph>()
            .flatMap { it.runs }
            .filterIsInstance<DocxRun.TextRun>()
            .joinToString("") { it.text }
        assertTrue(afterBreak.contains("Page Two Content"))

        // Header & Footer dynamic fields
        val headerText = parsed.headerBlocks
            .filterIsInstance<DocxBlock.DocxParagraph>()
            .flatMap { it.runs }
            .filterIsInstance<DocxRun.TextRun>()
            .joinToString("") { it.text }
        assertTrue(headerText.contains("Company Header"))

        val footerFields = parsed.footerBlocks
            .filterIsInstance<DocxBlock.DocxParagraph>()
            .flatMap { it.runs }
            .filterIsInstance<DocxRun.FieldRun>()
            .map { it.kind }
        assertTrue(footerFields.contains(DocxFieldKind.PAGE))
        assertTrue(footerFields.contains(DocxFieldKind.NUMPAGES))
    }

    @Test
    fun fontCategoryMappingHandlesSansSerifAndMono() {
        assertEquals(DocxFontCategory.SANS, DocxFontRegistry.mapFontCategory("Calibri"))
        assertEquals(DocxFontCategory.SANS, DocxFontRegistry.mapFontCategory("Arial"))
        assertEquals(DocxFontCategory.SERIF, DocxFontRegistry.mapFontCategory("Times New Roman"))
        assertEquals(DocxFontCategory.SERIF, DocxFontRegistry.mapFontCategory("Cambria"))
        assertEquals(DocxFontCategory.MONO, DocxFontRegistry.mapFontCategory("Consolas"))
        assertEquals(DocxFontCategory.MONO, DocxFontRegistry.mapFontCategory("Courier New"))
    }

    private fun createRichDocx(outputFile: File) {
        val contentTypes = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Default Extension="png" ContentType="image/png"/>
  <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
  <Override PartName="/word/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml"/>
  <Override PartName="/word/numbering.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.numbering+xml"/>
  <Override PartName="/word/header1.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.header+xml"/>
  <Override PartName="/word/footer1.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.footer+xml"/>
</Types>"""

        val rootRels = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
</Relationships>"""

        val docRels = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rIdStyles" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
  <Relationship Id="rIdNum" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/numbering" Target="numbering.xml"/>
  <Relationship Id="rIdHdr" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/header" Target="header1.xml"/>
  <Relationship Id="rIdFtr" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/footer" Target="footer1.xml"/>
  <Relationship Id="rIdImg1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/image" Target="media/logo.png"/>
</Relationships>"""

        val stylesXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:styles xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
  <w:docDefaults>
    <w:rPrDefault><w:rPr><w:rFonts w:ascii="Calibri" w:hAnsi="Calibri"/><w:sz w:val="22"/></w:rPr></w:rPrDefault>
    <w:pPrDefault><w:pPr><w:spacing w:after="120"/></w:pPr></w:pPrDefault>
  </w:docDefaults>
  <w:style w:type="paragraph" w:default="1" w:styleId="Normal"><w:name w:val="Normal"/></w:style>
  <w:style w:type="paragraph" w:styleId="Heading1">
    <w:basedOn w:val="Normal"/>
    <w:pPr><w:spacing w:before="120" w:after="120"/><w:keepNext/></w:pPr>
    <w:rPr><w:b/><w:sz w:val="36"/><w:color w:val="1D9BF0"/></w:rPr>
  </w:style>
</w:styles>"""

        val numberingXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:numbering xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
  <w:abstractNum w:abstractNumId="0">
    <w:lvl w:ilvl="0">
      <w:start w:val="1"/>
      <w:numFmt w:val="decimal"/>
      <w:lvlText w:val="%1."/>
      <w:pPr><w:ind w:left="720" w:hanging="360"/></w:pPr>
    </w:lvl>
  </w:abstractNum>
  <w:num w:numId="1"><w:abstractNumId w:val="0"/></w:num>
</w:numbering>"""

        val headerXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:hdr xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
  <w:p><w:pPr><w:jc w:val="right"/></w:pPr><w:r><w:rPr><w:sz w:val="18"/><w:color w:val="666666"/></w:rPr><w:t>Company Header</w:t></w:r></w:p>
</w:hdr>"""

        val footerXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:ftr xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
  <w:p>
    <w:pPr><w:jc w:val="center"/></w:pPr>
    <w:r><w:rPr><w:sz w:val="18"/></w:rPr><w:t xml:space="preserve">Page </w:t></w:r>
    <w:fldSimple w:instr=" PAGE "><w:r><w:rPr><w:sz w:val="18"/></w:rPr><w:t>1</w:t></w:r></w:fldSimple>
    <w:r><w:rPr><w:sz w:val="18"/></w:rPr><w:t xml:space="preserve"> of </w:t></w:r>
    <w:fldSimple w:instr=" NUMPAGES "><w:r><w:rPr><w:sz w:val="18"/></w:rPr><w:t>1</w:t></w:r></w:fldSimple>
  </w:p>
</w:ftr>"""

        val documentXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:wp="http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing" xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main">
  <w:body>
    <w:p><w:pPr><w:pStyle w:val="Heading1"/></w:pPr><w:r><w:t>Quarterly Report</w:t></w:r></w:p>
    <w:p>
      <w:r><w:rPr><w:b/><w:color w:val="0B5CAD"/></w:rPr><w:t>Important Summary</w:t></w:r>
      <w:r><w:t xml:space="preserve"> with </w:t></w:r>
      <w:r><w:rPr><w:i/><w:highlight w:val="yellow"/></w:rPr><w:t>highlighted italic</w:t></w:r>
    </w:p>
    <w:p>
      <w:pPr><w:numPr><w:ilvl w:val="0"/><w:numId w:val="1"/></w:numPr></w:pPr>
      <w:r><w:t>First item</w:t></w:r>
    </w:p>
    <w:p>
      <w:r><w:drawing><wp:inline><wp:extent cx="914400" cy="457200"/><a:graphic><a:graphicData><a:blip r:embed="rIdImg1"/></a:graphicData></a:graphic></wp:inline></w:drawing></w:r>
    </w:p>
    <w:tbl>
      <w:tblPr>
        <w:tblBorders>
          <w:top w:val="single" w:sz="4" w:color="333333"/>
          <w:bottom w:val="single" w:sz="4" w:color="333333"/>
          <w:left w:val="single" w:sz="4" w:color="333333"/>
          <w:right w:val="single" w:sz="4" w:color="333333"/>
          <w:insideH w:val="single" w:sz="4" w:color="CCCCCC"/>
          <w:insideV w:val="single" w:sz="4" w:color="CCCCCC"/>
        </w:tblBorders>
      </w:tblPr>
      <w:tblGrid><w:gridCol w:w="3000"/><w:gridCol w:w="3000"/><w:gridCol w:w="3000"/></w:tblGrid>
      <w:tr>
        <w:trPr><w:tblHeader/></w:trPr>
        <w:tc><w:tcPr><w:gridSpan w:val="2"/><w:shd w:fill="E3F3FE"/></w:tcPr><w:p><w:r><w:rPr><w:b/></w:rPr><w:t>Item</w:t></w:r></w:p></w:tc>
        <w:tc><w:tcPr><w:shd w:fill="E3F3FE"/></w:tcPr><w:p><w:r><w:rPr><w:b/></w:rPr><w:t>Total</w:t></w:r></w:p></w:tc>
      </w:tr>
      <w:tr>
        <w:tc><w:p><w:r><w:t>Alpha</w:t></w:r></w:p></w:tc>
        <w:tc><w:p><w:r><w:t>Beta</w:t></w:r></w:p></w:tc>
        <w:tc><w:p><w:r><w:t>100</w:t></w:r></w:p></w:tc>
      </w:tr>
    </w:tbl>
    <w:p><w:r><w:br w:type="page"/></w:r></w:p>
    <w:p><w:r><w:t>Page Two Content</w:t></w:r></w:p>
    <w:sectPr>
      <w:headerReference w:type="default" r:id="rIdHdr"/>
      <w:footerReference w:type="default" r:id="rIdFtr"/>
      <w:pgSz w:w="11906" w:h="16838"/>
      <w:pgMar w:top="1440" w:right="1440" w:bottom="1440" w:left="1440" w:header="720" w:footer="720"/>
    </w:sectPr>
  </w:body>
</w:document>"""

        ZipOutputStream(FileOutputStream(outputFile)).use { zos ->
            fun put(name: String, content: String) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(content.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
            put("[Content_Types].xml", contentTypes)
            put("_rels/.rels", rootRels)
            put("word/_rels/document.xml.rels", docRels)
            put("word/styles.xml", stylesXml)
            put("word/numbering.xml", numberingXml)
            put("word/header1.xml", headerXml)
            put("word/footer1.xml", footerXml)
            put("word/document.xml", documentXml)
            zos.putNextEntry(ZipEntry("word/media/logo.png"))
            zos.write(samplePngBytes)
            zos.closeEntry()
        }
    }
}
