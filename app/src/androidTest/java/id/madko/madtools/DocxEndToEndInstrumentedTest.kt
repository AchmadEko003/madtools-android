package id.madko.madtools

import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.text.PDFTextStripper
import id.madko.madtools.engine.OfficeConverterEngine
import id.madko.madtools.engine.PdfToWordMode
import id.madko.madtools.engine.docx.DocxBlock
import id.madko.madtools.engine.docx.DocxParser
import id.madko.madtools.engine.docx.DocxRun
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

@RunWith(AndroidJUnit4::class)
class DocxEndToEndInstrumentedTest {

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    private val samplePngBytes: ByteArray by lazy {
        val bmp = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.rgb(29, 155, 240))
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        bmp.recycle()
        out.toByteArray()
    }

    @Before
    fun setUp() {
        PDFBoxResourceLoader.init(context)
    }

    @Test
    fun richDocxToPdfWithBundledTtfFonts() {
        val dir = context.cacheDir
        val docx = File(dir, "it_rich_sample.docx")
        val pdf = File(dir, "it_rich_output.pdf")
        try {
            createRichDocx(docx)
            OfficeConverterEngine(context).wordToPdf(docx, pdf)

            assertTrue("Expected non-empty PDF", pdf.exists() && pdf.length() > 1000)

            PDDocument.load(pdf).use { doc ->
                assertTrue("Expected >= 2 pages, got ${doc.numberOfPages}", doc.numberOfPages >= 2)
                val fullText = PDFTextStripper().getText(doc)
                assertTrue("Missing heading: $fullText", fullText.contains("Quarterly Report"))
                assertTrue("Missing bold summary: $fullText", fullText.contains("Important Summary"))
                assertTrue("Missing italic text: $fullText", fullText.contains("highlighted italic"))
                assertTrue("Missing list item: $fullText", fullText.contains("First item"))
                assertTrue("Missing table header: $fullText", fullText.contains("Item"))
                assertTrue("Missing table cell: $fullText", fullText.contains("Alpha"))
                assertTrue("Missing page 2 text: $fullText", fullText.contains("Page Two Content"))
                assertTrue("Missing header: $fullText", fullText.contains("Company Header"))
                assertTrue("Missing footer PAGE/NUMPAGES: $fullText", fullText.contains("Page 1 of 2") && fullText.contains("Page 2 of 2"))

                val page1Res = doc.getPage(0).resources
                val hasImage = page1Res.xObjectNames.any { name ->
                    runCatching { page1Res.getXObject(name) is PDImageXObject }.getOrDefault(false)
                }
                assertTrue("Expected embedded image on page 1", hasImage)
            }
        } finally {
            docx.delete()
            pdf.delete()
        }
    }

    @Test
    fun pdfToWordEditableAndExactVisualModes() {
        val dir = context.cacheDir
        val pdf = File(dir, "it_styled_source.pdf")
        val editableDocx = File(dir, "it_editable_out.docx")
        val visualDocx = File(dir, "it_visual_out.docx")
        try {
            PDDocument().use { doc ->
                val page = PDPage(PDRectangle.A4)
                doc.addPage(page)
                val img = PDImageXObject.createFromByteArray(doc, samplePngBytes, "logo.png")
                PDPageContentStream(doc, page).use { cs ->
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA_BOLD, 18f)
                    cs.newLineAtOffset(72f, 760f)
                    cs.showText("Project Status")
                    cs.endText()

                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA, 11f)
                    cs.newLineAtOffset(72f, 725f)
                    cs.showText("Regular narrative line for the editable conversion.")
                    cs.endText()

                    val rows = listOf(
                        Triple("Name", "Role", "Score"),
                        Triple("Alice", "Engineer", "95"),
                        Triple("Bob", "Designer", "89")
                    )
                    var y = 660f
                    rows.forEachIndexed { idx, (c1, c2, c3) ->
                        val f = if (idx == 0) PDType1Font.HELVETICA_BOLD else PDType1Font.HELVETICA
                        cs.beginText()
                        cs.setFont(f, 11f)
                        cs.newLineAtOffset(72f, y)
                        cs.showText(c1)
                        cs.newLineAtOffset(150f, 0f)
                        cs.showText(c2)
                        cs.newLineAtOffset(150f, 0f)
                        cs.showText(c3)
                        cs.endText()
                        y -= 20f
                    }
                    cs.drawImage(img, 72f, 520f, 64f, 64f)
                }
                doc.save(pdf)
            }

            val engine = OfficeConverterEngine(context)

            // 1. Editable Layout mode
            val editPages = engine.pdfToWord(pdf, editableDocx, PdfToWordMode.EDITABLE_LAYOUT)
            assertEquals(1, editPages)
            ZipFile(editableDocx).use { zip ->
                assertNotNull(zip.getEntry("[Content_Types].xml"))
                assertNotNull(zip.getEntry("word/styles.xml"))
                val docXml = zip.getInputStream(zip.getEntry("word/document.xml")).bufferedReader().readText()
                assertTrue("Expected <w:rPr> in editable docx", docXml.contains("<w:rPr>"))
                assertTrue("Expected <w:b/> in editable docx", docXml.contains("<w:b/>"))
                assertTrue("Expected <w:tbl> in editable docx: $docXml", docXml.contains("<w:tbl>"))
                assertTrue("Expected cell text Alice", docXml.contains("Alice"))
            }
            val parsedEditable = DocxParser().parse(editableDocx)
            assertTrue(parsedEditable.blocks.any { it is DocxBlock.DocxTable })
            assertTrue(
                parsedEditable.blocks
                    .filterIsInstance<DocxBlock.DocxParagraph>()
                    .flatMap { it.runs }
                    .filterIsInstance<DocxRun.TextRun>()
                    .any { it.bold && it.text.contains("Project Status") }
            )

            // 2. Exact Visual mode
            val visualPages = engine.pdfToWord(pdf, visualDocx, PdfToWordMode.EXACT_VISUAL)
            assertEquals(1, visualPages)
            ZipFile(visualDocx).use { zip ->
                val docXml = zip.getInputStream(zip.getEntry("word/document.xml")).bufferedReader().readText()
                assertTrue("Expected <w:drawing> in visual docx", docXml.contains("<w:drawing>"))
                val hasMedia = zip.entries().asSequence().any { it.name.startsWith("word/media/page_1.") }
                assertTrue("Expected rendered page image in word/media/", hasMedia)
            }
        } finally {
            pdf.delete()
            editableDocx.delete()
            visualDocx.delete()
        }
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
