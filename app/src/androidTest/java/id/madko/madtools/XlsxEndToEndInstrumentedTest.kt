package id.madko.madtools

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.text.PDFTextStripper
import id.madko.madtools.engine.OfficeConverterEngine
import id.madko.madtools.engine.PdfToExcelMode
import id.madko.madtools.engine.xlsx.XlsxParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

@RunWith(AndroidJUnit4::class)
class XlsxEndToEndInstrumentedTest {

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Before
    fun setUp() {
        PDFBoxResourceLoader.init(context)
    }

    @Test
    fun styledExcelToPdfWithBundledTtfFonts() {
        val dir = context.cacheDir
        val xlsx = File(dir, "it_styled.xlsx")
        val pdf = File(dir, "it_excel_out.pdf")
        try {
            createStyledXlsx(xlsx)
            OfficeConverterEngine(context).excelToPdf(xlsx, pdf)
            assertTrue("Expected non-empty PDF", pdf.exists() && pdf.length() > 1000)

            PDDocument.load(pdf).use { doc ->
                assertEquals(1, doc.numberOfPages)
                val text = PDFTextStripper().getText(doc)
                assertTrue("Missing title: $text", text.contains("Monthly Sales"))
                assertTrue("Missing header: $text", text.contains("Product"))
                assertTrue("Missing item: $text", text.contains("Widget A"))
                assertTrue("Missing formatted total: $text", text.contains("1,250.50"))
            }
        } finally {
            xlsx.delete()
            pdf.delete()
        }
    }

    @Test
    fun pdfToExcelDetectsColumnsNumbersAndHeaderStyle() {
        val dir = context.cacheDir
        val pdf = File(dir, "it_table_source.pdf")
        val xlsx = File(dir, "it_table_out.xlsx")
        try {
            PDDocument().use { doc ->
                val page = PDPage(PDRectangle.A4)
                doc.addPage(page)
                PDPageContentStream(doc, page).use { cs ->
                    val rows = listOf(
                        Triple("Item", "Qty", "Price"),
                        Triple("Notebook", "3", "45000"),
                        Triple("Pen", "10", "5000")
                    )
                    var y = 740f
                    rows.forEachIndexed { idx, (c1, c2, c3) ->
                        val f = if (idx == 0) PDType1Font.HELVETICA_BOLD else PDType1Font.HELVETICA
                        cs.beginText()
                        cs.setFont(f, 11f)
                        cs.newLineAtOffset(72f, y)
                        cs.showText(c1)
                        cs.newLineAtOffset(160f, 0f)
                        cs.showText(c2)
                        cs.newLineAtOffset(120f, 0f)
                        cs.showText(c3)
                        cs.endText()
                        y -= 20f
                    }
                }
                doc.save(pdf)
            }

            val rowCount = OfficeConverterEngine(context).pdfToExcel(pdf, xlsx)
            assertEquals(3, rowCount)

            ZipFile(xlsx).use { zip ->
                val sheetXml = zip.getInputStream(zip.getEntry("xl/worksheets/sheet1.xml")).bufferedReader().readText()
                assertTrue("Expected numeric cell value <v>45000</v>: $sheetXml", sheetXml.contains("<v>45000</v>"))
                assertTrue("Expected header style s=\"1\": $sheetXml", sheetXml.contains("s=\"1\""))
            }

            val parsed = XlsxParser().parse(xlsx)
            val sheet = parsed.sheets.first()
            assertEquals("Notebook", sheet.cells[1 to 0]?.text)
            assertEquals("3", sheet.cells[1 to 1]?.text)
            assertTrue(sheet.cells[1 to 1]?.isNumeric == true)
            assertEquals("45000", sheet.cells[1 to 2]?.text)
        } finally {
            pdf.delete()
            xlsx.delete()
        }
    }

    @Test
    fun pdfToExcelPreservesCellBackgroundTextColorAndBorders() {
        val dir = context.cacheDir
        val pdf = File(dir, "it_styled_table_source.pdf")
        val xlsx = File(dir, "it_styled_table_out.xlsx")
        try {
            PDDocument().use { doc ->
                val page = PDPage(PDRectangle.A4)
                doc.addPage(page)
                PDPageContentStream(doc, page).use { cs ->
                    val x0 = 60f
                    val colWs = listOf(140f, 80f, 100f)
                    val totalW = colWs.sum()
                    val rowTop = 740f
                    val rowH = 24f

                    // Header row fill #1D9BF0
                    cs.setNonStrokingColor(0x1D / 255f, 0x9B / 255f, 0xF0 / 255f)
                    cs.addRect(x0, rowTop - rowH, totalW, rowH)
                    cs.fill()

                    // Shaded row 1 fill #F1F5F9
                    cs.setNonStrokingColor(0xF1 / 255f, 0xF5 / 255f, 0xF9 / 255f)
                    cs.addRect(x0, rowTop - rowH * 2, totalW, rowH)
                    cs.fill()

                    // Dark borders #0F172A
                    cs.setStrokingColor(0x0F / 255f, 0x17 / 255f, 0x2A / 255f)
                    cs.setLineWidth(1.2f)
                    for (r in 0..2) {
                        val y = rowTop - rowH * r
                        cs.moveTo(x0, y)
                        cs.lineTo(x0 + totalW, y)
                        cs.stroke()
                    }
                    var cx = x0
                    for (w in colWs + listOf(0f)) {
                        cs.moveTo(cx, rowTop)
                        cs.lineTo(cx, rowTop - rowH * 2)
                        cs.stroke()
                        cx += w
                    }

                    // Header white bold text
                    cs.setNonStrokingColor(1f, 1f, 1f)
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA_BOLD, 11f)
                    cs.newLineAtOffset(x0 + 8f, rowTop - 16f)
                    cs.showText("Product")
                    cs.newLineAtOffset(colWs[0], 0f)
                    cs.showText("Qty")
                    cs.newLineAtOffset(colWs[1], 0f)
                    cs.showText("Price")
                    cs.endText()

                    // Row 1 dark text
                    cs.setNonStrokingColor(0x0F / 255f, 0x17 / 255f, 0x2A / 255f)
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA, 11f)
                    cs.newLineAtOffset(x0 + 8f, rowTop - rowH - 16f)
                    cs.showText("Laptop")
                    cs.newLineAtOffset(colWs[0], 0f)
                    cs.showText("2")
                    cs.newLineAtOffset(colWs[1], 0f)
                    cs.showText("15000000")
                    cs.endText()
                }
                doc.save(pdf)
            }

            OfficeConverterEngine(context).pdfToExcel(pdf, xlsx, PdfToExcelMode.TABLE_ONLY)
            val sheet = XlsxParser().parse(xlsx).sheets.first()

            val h0 = sheet.cells[0 to 0]
            assertEquals("Product", h0?.text)
            assertEquals("1D9BF0", h0?.style?.fillHex)
            assertEquals("FFFFFF", h0?.style?.font?.colorHex)
            assertTrue("Header should be bold", h0?.style?.font?.bold == true)
            assertTrue("Header should have visible top border", h0?.style?.borders?.top?.isVisible == true)
            assertEquals("0F172A", h0?.style?.borders?.top?.colorHex)

            val r1 = sheet.cells[1 to 0]
            assertEquals("Laptop", r1?.text)
            assertEquals("F1F5F9", r1?.style?.fillHex)
            assertEquals("0F172A", r1?.style?.font?.colorHex)
        } finally {
            pdf.delete()
            xlsx.delete()
        }
    }

    @Test
    fun pdfToExcelWithTextVsTableOnlyMode() {
        val dir = context.cacheDir
        val pdf = File(dir, "it_mixed_source.pdf")
        val xlsxWithText = File(dir, "it_mixed_with_text.xlsx")
        val xlsxTableOnly = File(dir, "it_mixed_table_only.xlsx")
        try {
            PDDocument().use { doc ->
                val page = PDPage(PDRectangle.A4)
                doc.addPage(page)
                PDPageContentStream(doc, page).use { cs ->
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA_BOLD, 16f)
                    cs.newLineAtOffset(72f, 770f)
                    cs.showText("Monthly Sales Summary")
                    cs.endText()

                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA, 11f)
                    cs.newLineAtOffset(72f, 740f)
                    cs.showText("This paragraph describes the table below.")
                    cs.endText()

                    val rows = listOf(
                        Triple("Item", "Qty", "Price"),
                        Triple("Notebook", "3", "45000"),
                        Triple("Pen", "10", "5000")
                    )
                    var y = 690f
                    rows.forEachIndexed { idx, (c1, c2, c3) ->
                        val f = if (idx == 0) PDType1Font.HELVETICA_BOLD else PDType1Font.HELVETICA
                        cs.beginText()
                        cs.setFont(f, 11f)
                        cs.newLineAtOffset(72f, y)
                        cs.showText(c1)
                        cs.newLineAtOffset(160f, 0f)
                        cs.showText(c2)
                        cs.newLineAtOffset(120f, 0f)
                        cs.showText(c3)
                        cs.endText()
                        y -= 20f
                    }
                }
                doc.save(pdf)
            }

            val engine = OfficeConverterEngine(context)

            val withTextRows = engine.pdfToExcel(pdf, xlsxWithText, PdfToExcelMode.WITH_TEXT)
            assertEquals(5, withTextRows)
            val parsedWithText = XlsxParser().parse(xlsxWithText).sheets.first()
            assertTrue(parsedWithText.cells.values.any { it.text.contains("Monthly Sales Summary") })
            assertTrue(parsedWithText.cells.values.any { it.text.contains("Notebook") })

            val tableOnlyRows = engine.pdfToExcel(pdf, xlsxTableOnly, PdfToExcelMode.TABLE_ONLY)
            assertEquals(3, tableOnlyRows)
            val parsedTableOnly = XlsxParser().parse(xlsxTableOnly).sheets.first()
            assertTrue(parsedTableOnly.cells.values.none { it.text.contains("Monthly Sales Summary") })
            assertTrue(parsedTableOnly.cells.values.none { it.text.contains("describes the table") })
            assertEquals("Item", parsedTableOnly.cells[0 to 0]?.text)
            assertEquals("Notebook", parsedTableOnly.cells[1 to 0]?.text)
            assertEquals("Pen", parsedTableOnly.cells[2 to 0]?.text)
        } finally {
            pdf.delete()
            xlsxWithText.delete()
            xlsxTableOnly.delete()
        }
    }

    private fun createStyledXlsx(outputFile: File) {
        val contentTypes = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
  <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
  <Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>
  <Override PartName="/xl/sharedStrings.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sharedStrings+xml"/>
</Types>"""

        val rootRels = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
</Relationships>"""

        val wbXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
  <sheets><sheet name="Sales" sheetId="1" r:id="rId1"/></sheets>
</workbook>"""

        val wbRels = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
  <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
  <Relationship Id="rId3" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/sharedStrings" Target="sharedStrings.xml"/>
</Relationships>"""

        val sharedStrings = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" count="5" uniqueCount="5">
  <si><t>Monthly Sales</t></si>
  <si><t>Product</t></si>
  <si><t>Qty</t></si>
  <si><t>Total</t></si>
  <si><t>Widget A</t></si>
</sst>"""

        val stylesXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
  <numFmts count="1"><numFmt numFmtId="164" formatCode="#,##0.00"/></numFmts>
  <fonts count="3">
    <font><sz val="11"/><name val="Calibri"/></font>
    <font><b/><sz val="14"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font>
    <font><b/><sz val="11"/><color rgb="FF0F172A"/><name val="Calibri"/></font>
  </fonts>
  <fills count="4">
    <fill><patternFill patternType="none"/></fill>
    <fill><patternFill patternType="gray125"/></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FF1D9BF0"/></patternFill></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FFE3F3FE"/></patternFill></fill>
  </fills>
  <borders count="2">
    <border><left/><right/><top/><bottom/><diagonal/></border>
    <border>
      <left style="thin"><color rgb="FFCBD5E1"/></left>
      <right style="thin"><color rgb="FFCBD5E1"/></right>
      <top style="thin"><color rgb="FFCBD5E1"/></top>
      <bottom style="medium"><color rgb="FF0F172A"/></bottom>
      <diagonal/>
    </border>
  </borders>
  <cellXfs count="4">
    <xf numFmtId="0" fontId="0" fillId="0" borderId="0"/>
    <xf numFmtId="0" fontId="1" fillId="2" borderId="0"><alignment horizontal="center" vertical="center"/></xf>
    <xf numFmtId="0" fontId="2" fillId="3" borderId="1"><alignment horizontal="center"/></xf>
    <xf numFmtId="164" fontId="0" fillId="0" borderId="1"><alignment horizontal="right"/></xf>
  </cellXfs>
</styleSheet>"""

        val sheetXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
  <cols>
    <col min="1" max="1" width="22"/>
    <col min="2" max="2" width="10"/>
    <col min="3" max="3" width="16"/>
  </cols>
  <sheetData>
    <row r="1" ht="24"><c r="A1" t="s" s="1"><v>0</v></c></row>
    <row r="2" ht="18">
      <c r="A2" t="s" s="2"><v>1</v></c>
      <c r="B2" t="s" s="2"><v>2</v></c>
      <c r="C2" t="s" s="2"><v>3</v></c>
    </row>
    <row r="3">
      <c r="A3" t="s" s="0"><v>4</v></c>
      <c r="B3" s="0"><v>5</v></c>
      <c r="C3" s="3"><v>1250.5</v></c>
    </row>
  </sheetData>
  <mergeCells count="1"><mergeCell ref="A1:C1"/></mergeCells>
  <pageSetup orientation="landscape"/>
</worksheet>"""

        ZipOutputStream(FileOutputStream(outputFile)).use { zos ->
            fun put(name: String, content: String) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(content.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
            put("[Content_Types].xml", contentTypes)
            put("_rels/.rels", rootRels)
            put("xl/workbook.xml", wbXml)
            put("xl/_rels/workbook.xml.rels", wbRels)
            put("xl/sharedStrings.xml", sharedStrings)
            put("xl/styles.xml", stylesXml)
            put("xl/worksheets/sheet1.xml", sheetXml)
        }
    }
}
