package id.madko.madtools.engine

import android.content.Context
import android.graphics.pdf.PdfDocument
import android.view.View
import android.webkit.WebView
import android.webkit.WebViewClient
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.jsoup.Jsoup
import java.io.File
import java.io.FileOutputStream
import kotlin.coroutines.resume
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

class WebToPdfEngine(private val context: Context) {

    suspend fun htmlToPdf(
        htmlSource: String,
        paperSize: PaperSize,
        outputPdf: File
    ) {
        val html = htmlSource.ifBlank { "<html><body><p>Empty HTML</p></body></html>" }
        val rendered = withTimeoutOrNull(12_000L) {
            renderViaWebView(html, paperSize, outputPdf)
        } ?: false

        if (!rendered) {
            // Clean offline fallback via Jsoup + PDFBox
            withContext(Dispatchers.IO) {
                fallbackTextPdf(Jsoup.parse(html).text(), paperSize, outputPdf)
            }
        }
    }

    private suspend fun renderViaWebView(
        html: String,
        paperSize: PaperSize,
        outputPdf: File
    ): Boolean {
        var webView: WebView? = null
        var pdfDoc: PdfDocument? = null
        return try {
            withContext(Dispatchers.Main) {
                val pageW = paperSize.widthPt.roundToInt()
                val pageH = paperSize.heightPt.roundToInt()

                val wv = WebView(context).apply {
                    settings.javaScriptEnabled = false
                    settings.allowFileAccess = false
                    settings.blockNetworkLoads = true
                }
                webView = wv

                val loaded = suspendCancellableCoroutine { cont ->
                    cont.invokeOnCancellation {
                        wv.stopLoading()
                    }
                    wv.webViewClient = object : WebViewClient() {
                        override fun onPageFinished(view: WebView?, url: String?) {
                            if (cont.isActive) cont.resume(true)
                        }
                    }
                    wv.loadDataWithBaseURL(null, html, "text/html", "UTF-8", null)
                }
                if (!loaded) return@withContext false

                wv.measure(
                    View.MeasureSpec.makeMeasureSpec(pageW, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
                )
                val contentH = max(pageH, wv.measuredHeight)
                wv.layout(0, 0, pageW, contentH)

                val pageCount = max(1, ceil(contentH.toFloat() / pageH.toFloat()).toInt())
                val doc = PdfDocument()
                pdfDoc = doc
                for (i in 0 until pageCount) {
                    val pageInfo = PdfDocument.PageInfo.Builder(pageW, pageH, i + 1).create()
                    val page = doc.startPage(pageInfo)
                    page.canvas.save()
                    page.canvas.translate(0f, -(i * pageH).toFloat())
                    wv.draw(page.canvas)
                    page.canvas.restore()
                    doc.finishPage(page)
                }
                withContext(Dispatchers.IO) {
                    FileOutputStream(outputPdf).use { fos ->
                        doc.writeTo(fos)
                    }
                }
                true
            }
        } catch (_: Exception) {
            false
        } finally {
            withContext(NonCancellable + Dispatchers.Main) {
                runCatching { pdfDoc?.close() }
                webView?.let { wv ->
                    runCatching {
                        wv.stopLoading()
                        wv.webViewClient = WebViewClient()
                        wv.destroy()
                    }
                }
            }
        }
    }

    private fun fallbackTextPdf(text: String, paperSize: PaperSize, outputPdf: File) {
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle(paperSize.widthPt, paperSize.heightPt))
            doc.addPage(page)
            PDPageContentStream(doc, page).use { cs ->
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA, 11f)
                cs.newLineAtOffset(48f, paperSize.heightPt - 48f)
                val safe = text.replace(Regex("[^\\x20-\\x7E]"), " ")
                safe.chunked(85).take(45).forEach { line ->
                    cs.showText(line)
                    cs.newLineAtOffset(0f, -15f)
                }
                cs.endText()
            }
            doc.save(outputPdf)
        }
    }
}
