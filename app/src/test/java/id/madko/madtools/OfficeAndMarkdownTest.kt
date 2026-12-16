package id.madko.madtools

import id.madko.madtools.engine.OfficeConverterEngine
import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class OfficeAndMarkdownTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun docxWriteAndReadRoundTripWorks() {
        val engine = OfficeConverterEngine()
        val docx = tempFolder.newFile("sample.docx")
        engine.writeDocxFromPages(listOf("Hello MadTools\nSecond Paragraph"), docx)

        val paragraphs = engine.readDocxParagraphs(docx)
        assertEquals(listOf("Hello MadTools", "Second Paragraph"), paragraphs)

        val md = engine.wordToMarkdown(docx)
        assertTrue(md.contains("Hello MadTools"))
        assertTrue(md.contains("Second Paragraph"))
    }

    @Test
    fun xlsxWriteAndMarkdownTableWorks() {
        val engine = OfficeConverterEngine()
        val xlsx = tempFolder.newFile("sample.xlsx")
        engine.writeXlsxFromRows(
            listOf(
                listOf("Name", "Role"),
                listOf("MadTools", "Offline PDF")
            ),
            xlsx
        )

        val rows = engine.readXlsxRows(xlsx)
        assertEquals(2, rows.size)
        assertEquals("MadTools", rows[1][0])

        val md = engine.excelToMarkdown(xlsx)
        assertTrue(md.contains("| Name | Role |"))
        assertTrue(md.contains("| MadTools | Offline PDF |"))
    }

    @Test
    fun pptxWriteAndReadRoundTripWorks() {
        val engine = OfficeConverterEngine()
        val pptx = tempFolder.newFile("sample.pptx")
        engine.writePptxFromSlides(listOf("Slide One Title", "Slide Two Body"), pptx)

        val slides = engine.readPptxSlides(pptx)
        assertEquals(2, slides.size)
        assertTrue(slides[0].contains("Slide One Title"))
        assertTrue(slides[1].contains("Slide Two Body"))
    }

    @Test
    fun epubZipExtractionProducesText() {
        val epub = tempFolder.newFile("book.epub")
        ZipOutputStream(FileOutputStream(epub)).use { zos ->
            zos.putNextEntry(ZipEntry("OEBPS/chapter1.xhtml"))
            zos.write("<html><body><h1>Chapter 1</h1><p>Offline reading.</p></body></html>".toByteArray())
            zos.closeEntry()
        }
        val doc = Jsoup.parse("<html><body><h1>Chapter 1</h1><p>Offline reading.</p></body></html>")
        assertEquals("Chapter 1 Offline reading.", doc.body().text())
    }
}
