package id.madko.madtools.engine

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

class PdfImageEngine {

    fun imagesToPdf(imageFiles: List<File>, outputFile: File) {
        require(imageFiles.isNotEmpty()) { "No images selected" }
        PDDocument().use { doc ->
            for (imgFile in imageFiles) {
                val bmp = decodeSampledBitmap(imgFile, 2400) ?: continue
                val pageSize = PDRectangle(bmp.width.toFloat(), bmp.height.toFloat())
                val page = PDPage(pageSize)
                doc.addPage(page)
                val pdImage = JPEGFactory.createFromImage(doc, bmp, 0.9f)
                PDPageContentStream(doc, page).use { cs ->
                    cs.drawImage(pdImage, 0f, 0f, pageSize.width, pageSize.height)
                }
                bmp.recycle()
            }
            doc.save(outputFile)
        }
    }

    fun pdfToImagesZip(
        pdfFile: File,
        format: ImageExportFormat,
        outputZip: File,
        tempDir: File
    ): Int {
        var count = 0
        ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                count = renderer.pageCount
                ZipOutputStream(FileOutputStream(outputZip)).use { zos ->
                    for (i in 0 until count) {
                        renderer.openPage(i).use { page ->
                            val scale = 2
                            val width = max(1, page.width * scale)
                            val height = max(1, page.height * scale)
                            val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                            bmp.eraseColor(Color.WHITE)
                            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

                            val imgName = "page_${i + 1}.${format.ext}"
                            val tmpImg = File(tempDir, imgName)
                            FileOutputStream(tmpImg).use { fos ->
                                bmp.compress(format.compressFormat, 92, fos)
                            }
                            bmp.recycle()

                            zos.putNextEntry(ZipEntry(imgName))
                            tmpImg.inputStream().use { it.copyTo(zos) }
                            zos.closeEntry()
                            tmpImg.delete()
                        }
                    }
                }
            }
        }
        return count
    }

    fun extractImagesZip(
        pdfFile: File,
        format: ImageExportFormat,
        outputZip: File,
        tempDir: File
    ): Int {
        var extracted = 0
        PDDocument.load(pdfFile).use { doc ->
            ZipOutputStream(FileOutputStream(outputZip)).use { zos ->
                for (pageIdx in 0 until doc.numberOfPages) {
                    val resources = doc.getPage(pageIdx).resources ?: continue
                    for (name in resources.xObjectNames) {
                        val xObj = runCatching { resources.getXObject(name) }.getOrNull()
                        if (xObj is PDImageXObject) {
                            val bmp = runCatching { xObj.image }.getOrNull() ?: continue
                            extracted++
                            val imgName = "p${pageIdx + 1}_img$extracted.${format.ext}"
                            val tmpImg = File(tempDir, imgName)
                            FileOutputStream(tmpImg).use { fos ->
                                bmp.compress(format.compressFormat, 92, fos)
                            }
                            bmp.recycle()

                            zos.putNextEntry(ZipEntry(imgName))
                            tmpImg.inputStream().use { it.copyTo(zos) }
                            zos.closeEntry()
                            tmpImg.delete()
                        }
                    }
                }
            }
        }
        return extracted
    }

    fun replaceImage(
        pdfFile: File,
        replacementImageFile: File,
        targetPageIndex: Int,
        outputFile: File
    ): Boolean {
        val replacementBmp = decodeSampledBitmap(replacementImageFile, 2000)
            ?: throw IllegalArgumentException("Could not decode replacement image")

        var replaced = false
        PDDocument.load(pdfFile).use { doc ->
            val pageIdx = targetPageIndex.coerceIn(0, doc.numberOfPages - 1)
            val page = doc.getPage(pageIdx)
            val resources = page.resources
            val newPdImage = LosslessFactory.createFromImage(doc, replacementBmp)

            if (resources != null) {
                for (name in resources.xObjectNames) {
                    val xObj = runCatching { resources.getXObject(name) }.getOrNull()
                    if (xObj is PDImageXObject) {
                        resources.put(name, newPdImage)
                        replaced = true
                        break
                    }
                }
            }

            if (!replaced) {
                // If page had no embedded image XObject, draw it nicely at center
                val box = page.mediaBox ?: PDRectangle.A4
                val maxW = box.width * 0.6f
                val aspect = replacementBmp.height.toFloat() / max(1, replacementBmp.width).toFloat()
                val drawW = maxW
                val drawH = drawW * aspect
                PDPageContentStream(
                    doc,
                    page,
                    PDPageContentStream.AppendMode.APPEND,
                    true,
                    true
                ).use { cs ->
                    cs.drawImage(
                        newPdImage,
                        (box.width - drawW) / 2f,
                        (box.height - drawH) / 2f,
                        drawW,
                        drawH
                    )
                }
                replaced = true
            }
            doc.save(outputFile)
        }
        replacementBmp.recycle()
        return replaced
    }

    private fun decodeSampledBitmap(file: File, maxDim: Int): Bitmap? {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, opts)
        var sample = 1
        while (opts.outWidth / sample > maxDim || opts.outHeight / sample > maxDim) {
            sample *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeFile(file.absolutePath, decodeOpts)
    }
}
