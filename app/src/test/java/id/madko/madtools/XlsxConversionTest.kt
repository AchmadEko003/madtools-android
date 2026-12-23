package id.madko.madtools

import id.madko.madtools.engine.xlsx.XlsxParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class XlsxConversionTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun parseCellRefAndMergeRefWork() {
        assertEquals(0 to 0, XlsxParser.parseCellRef("A1"))
        assertEquals(2 to 1, XlsxParser.parseCellRef("B3"))
        assertEquals(9 to 26, XlsxParser.parseCellRef("AA10"))

        val merge = XlsxParser.parseMergeRef("A1:C1")
        assertNotNull(merge)
        assertEquals(0, merge!!.startRow)
        assertEquals(0, merge.startCol)
        assertEquals(0, merge.endRow)
        assertEquals(2, merge.endCol)
    }

    @Test
    fun styledXlsxParserExtractsStylesMergesBordersColorsAndNumberFormats() {
        val xlsx = tempFolder.newFile("styled_sample.xlsx")
        createStyledXlsx(xlsx)

        val wb = XlsxParser().parse(xlsx)
        assertEquals(1, wb.sheets.size)

        val sheet = wb.sheets.first()
        assertEquals("Sales", sheet.name)
        assertTrue(sheet.isLandscape)
        assertEquals(1, sheet.merges.size)
        assertEquals(0, sheet.merges[0].startRow)
        assertEquals(2, sheet.merges[0].endCol)

        // Merged title cell
        val title = sheet.cells[0 to 0]
        assertNotNull(title)
        assertEquals("Monthly Sales", title!!.text)
        assertEquals("1D9BF0", title.style.fillHex)
        assertEquals("FFFFFF", title.style.font.colorHex)
        assertTrue(title.style.font.bold)

        // Header cell with border
        val header = sheet.cells[1 to 0]
        assertNotNull(header)
        assertEquals("Product", header!!.text)
        assertTrue(header.style.borders?.bottom?.isVisible == true)
        assertEquals("0F172A", header.style.borders?.bottom?.colorHex)

        // Numeric cell formatted as #,##0.00
        val amount = sheet.cells[2 to 2]
        assertNotNull(amount)
        assertTrue(amount!!.isNumeric)
        assertEquals("1,250.50", amount.text)
    }

    @Test
    fun htmlTableSavedAsXlsxParsesCleanly() {
        val fakeXlsx = tempFolder.newFile("export_table.xlsx")
        fakeXlsx.writeText(
            """
            <html><body><table>
              <tr><th>Nama</th><th>Total</th></tr>
              <tr><td>Toko A</td><td>150000</td></tr>
            </table></body></html>
            """.trimIndent()
        )
        val wb = XlsxParser().parse(fakeXlsx)
        assertEquals(1, wb.sheets.size)
        val s = wb.sheets.first()
        assertEquals("Nama", s.cells[0 to 0]?.text)
        assertTrue(s.cells[0 to 0]?.style?.font?.bold == true)
        assertEquals("Toko A", s.cells[1 to 0]?.text)
        assertEquals("150000", s.cells[1 to 1]?.text)
        assertTrue(s.cells[1 to 1]?.isNumeric == true)
    }

    @Test
    fun spreadsheetMl2003XmlParsesCleanly() {
        val xmlFile = tempFolder.newFile("legacy_xml.xlsx")
        xmlFile.writeText(
            """<?xml version="1.0"?>
            <Workbook xmlns="urn:schemas-microsoft-com:office:spreadsheet"
                      xmlns:ss="urn:schemas-microsoft-com:office:spreadsheet">
              <Worksheet ss:Name="Leads">
                <Table>
                  <Row><Cell><Data ss:Type="String">Cabang</Data></Cell><Cell><Data ss:Type="String">Jumlah</Data></Cell></Row>
                  <Row><Cell><Data ss:Type="String">Jakarta</Data></Cell><Cell><Data ss:Type="Number">42</Data></Cell></Row>
                </Table>
              </Worksheet>
            </Workbook>""".trimIndent()
        )
        val wb = XlsxParser().parse(xmlFile)
        assertEquals(1, wb.sheets.size)
        val s = wb.sheets.first()
        assertEquals("Leads", s.name)
        assertEquals("Jakarta", s.cells[1 to 0]?.text)
        assertEquals("42", s.cells[1 to 1]?.text)
        assertTrue(s.cells[1 to 1]?.isNumeric == true)
    }

    @Test
    fun encryptedOle2FileThrowsFriendlyMessage() {
        val oleFile = tempFolder.newFile("encrypted.xlsx")
        val sectorSize = 512
        val data = ByteArray(sectorSize * 3) // header + FAT + directory
        // OLE2 magic
        val magic = byteArrayOf(0xD0.toByte(), 0xCF.toByte(), 0x11, 0xE0.toByte(), 0xA1.toByte(), 0xB1.toByte(), 0x1A, 0xE1.toByte())
        System.arraycopy(magic, 0, data, 0, magic.size)
        val hdr = java.nio.ByteBuffer.wrap(data, 0, 512).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        hdr.putShort(0x1E, 9)  // sectorShift = 9 (512 bytes)
        hdr.putShort(0x20, 6)  // miniSectorShift = 6
        hdr.putInt(0x2C, 1)    // 1 FAT sector
        hdr.putInt(0x30, 1)    // firstDirSector = 1
        hdr.putInt(0x44, -2)   // firstDifatSector = ENDOFCHAIN
        hdr.putInt(0x4C, 0)    // DIFAT[0] = FAT sector 0
        // FAT sector 0 at file offset 512
        val fat = java.nio.ByteBuffer.wrap(data, 512, 512).slice().order(java.nio.ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until 128) fat.putInt(i * 4, -1) // FREESECT
        fat.putInt(0, -3) // FATSECT
        fat.putInt(4, -2) // ENDOFCHAIN for dir sector 1
        // Directory sector 1 at file offset 1024
        val entryName = "EncryptedPackage\u0000".toByteArray(Charsets.UTF_16LE)
        System.arraycopy(entryName, 0, data, 1024, entryName.size)
        val dir = java.nio.ByteBuffer.wrap(data, 1024, 128).slice().order(java.nio.ByteOrder.LITTLE_ENDIAN)
        dir.putShort(0x40, entryName.size.toShort())
        dir.put(0x42, 2.toByte()) // stream
        oleFile.writeBytes(data)

        val err = runCatching { XlsxParser().parse(oleFile) }.exceptionOrNull()
        assertNotNull(err)
        assertTrue(
            "Expected friendly password message, got: ${err?.message}",
            err?.message?.contains("password", ignoreCase = true) == true
        )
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
    <row r="1" ht="24">
      <c r="A1" t="s" s="1"><v>0</v></c>
    </row>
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
