package id.madko.madtools.engine

import android.content.Context
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.tasks.await
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.TextNode
import org.jsoup.parser.Parser
import java.io.File
import java.util.zip.ZipFile

class MarkdownOcrEngine(private val context: Context) {

    fun pdfToMarkdown(pdfFile: File): String {
        PDDocument.load(pdfFile, pdfMemorySetting()).use { doc ->
            val stripper = PDFTextStripper()
            val sb = StringBuilder()
            for (p in 1..doc.numberOfPages) {
                stripper.startPage = p
                stripper.endPage = p
                val text = runCatching { stripper.getText(doc) }.getOrDefault("").trim()
                if (doc.numberOfPages > 1) {
                    sb.appendLine("## Page $p").appendLine()
                }
                text.lines().forEach { line ->
                    val trimmed = line.trim()
                    if (trimmed.isEmpty()) {
                        sb.appendLine()
                    } else if (trimmed.length in 3..60 && trimmed.all { !it.isLowerCase() } && trimmed.any { it.isLetter() }) {
                        sb.appendLine("### $trimmed")
                    } else {
                        sb.appendLine(trimmed)
                    }
                }
                sb.appendLine()
            }
            return sb.toString().trim()
        }
    }

    suspend fun imageToMarkdown(imageFile: File): String {
        val image = InputImage.fromFilePath(context, Uri.fromFile(imageFile))
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val result = try {
            recognizer.process(image).await()
        } finally {
            recognizer.close()
        }
        if (result.textBlocks.isEmpty()) return "_No text detected in image._"
        return result.textBlocks.joinToString("\n\n") { block ->
            block.lines.joinToString("\n") { it.text }
        }
    }

    fun htmlFileToMarkdown(htmlFile: File): String {
        val html = htmlFile.readText(Charsets.UTF_8)
        return htmlToMarkdown(html)
    }

    fun htmlToMarkdown(html: String): String {
        val doc = Jsoup.parse(html)
        val body = doc.body() ?: return ""
        val sb = StringBuilder()
        renderElement(body, sb)
        return sb.toString().replace(Regex("\n{3,}"), "\n\n").trim()
    }

    fun epubToMarkdown(epubFile: File): String {
        ZipFile(epubFile).use { zip ->
            val opfEntry = zip.entries().asSequence().firstOrNull { it.name.endsWith(".opf", ignoreCase = true) }
            val chapters = mutableListOf<String>()

            if (opfEntry != null) {
                val opfXml = zip.getInputStream(opfEntry).bufferedReader().readText()
                val opfDoc = Jsoup.parse(opfXml, "", Parser.xmlParser())
                val baseDir = opfEntry.name.substringBeforeLast('/', "")
                val manifest = opfDoc.select("manifest > item").associate {
                    it.attr("id") to it.attr("href")
                }
                val spineHrefs = opfDoc.select("spine > itemref").mapNotNull { ref ->
                    manifest[ref.attr("idref")]
                }
                for (href in spineHrefs) {
                    val fullPath = if (baseDir.isEmpty()) href else "$baseDir/$href"
                    val entry = zip.getEntry(fullPath) ?: zip.getEntry(href) ?: continue
                    val html = zip.getInputStream(entry).bufferedReader().readText()
                    val md = htmlToMarkdown(html)
                    if (md.isNotBlank()) chapters.add(md)
                }
            }

            if (chapters.isEmpty()) {
                // Fallback: scan all xhtml/html entries alphabetically
                val htmlEntries = zip.entries().asSequence()
                    .filter {
                        it.name.endsWith(".xhtml", true) ||
                            it.name.endsWith(".html", true) ||
                            it.name.endsWith(".htm", true)
                    }
                    .sortedBy { it.name }
                    .toList()
                for (entry in htmlEntries) {
                    val md = htmlToMarkdown(zip.getInputStream(entry).bufferedReader().readText())
                    if (md.isNotBlank()) chapters.add(md)
                }
            }

            return if (chapters.isEmpty()) "_Empty EPUB archive_" else chapters.joinToString("\n\n---\n\n")
        }
    }

    private fun renderElement(el: Element, sb: StringBuilder) {
        for (node in el.childNodes()) {
            when (node) {
                is TextNode -> {
                    val t = node.text().replace(Regex("\\s+"), " ")
                    if (t.isNotBlank()) sb.append(t)
                }
                is Element -> when (node.tagName().lowercase()) {
                    "h1" -> sb.append("\n\n# ").append(node.text().trim()).append("\n\n")
                    "h2" -> sb.append("\n\n## ").append(node.text().trim()).append("\n\n")
                    "h3" -> sb.append("\n\n### ").append(node.text().trim()).append("\n\n")
                    "h4", "h5", "h6" -> sb.append("\n\n#### ").append(node.text().trim()).append("\n\n")
                    "p", "div" -> {
                        sb.append("\n\n")
                        renderElement(node, sb)
                        sb.append("\n\n")
                    }
                    "br" -> sb.append("\n")
                    "hr" -> sb.append("\n\n---\n\n")
                    "strong", "b" -> sb.append("**").append(node.text().trim()).append("**")
                    "em", "i" -> sb.append("*").append(node.text().trim()).append("*")
                    "code" -> sb.append("`").append(node.text().trim()).append("`")
                    "pre" -> sb.append("\n\n```\n").append(node.text()).append("\n```\n\n")
                    "blockquote" -> sb.append("\n\n> ").append(node.text().trim()).append("\n\n")
                    "li" -> sb.append("\n- ").append(node.text().trim())
                    "a" -> {
                        val href = node.attr("href")
                        val txt = node.text().trim()
                        if (href.isNotBlank()) sb.append("[$txt]($href)") else sb.append(txt)
                    }
                    "script", "style", "noscript" -> Unit
                    else -> renderElement(node, sb)
                }
            }
        }
    }
}
