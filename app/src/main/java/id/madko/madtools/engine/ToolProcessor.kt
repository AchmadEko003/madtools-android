package id.madko.madtools.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import id.madko.madtools.data.FileRepository
import id.madko.madtools.model.ToolId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class ToolProcessor(
    context: Context,
    private val fileRepository: FileRepository
) {
    private val organizer = PdfOrganizerEngine()
    private val security = PdfSecurityEngine()
    private val imageEngine = PdfImageEngine()
    val editForm = PdfEditFormEngine()
    private val office = OfficeConverterEngine(context)
    private val webToPdf = WebToPdfEngine(context)

    private suspend inline fun withTempFile(
        prefix: String,
        suffix: String,
        block: (File) -> ProcessOutcome
    ): ProcessOutcome {
        val tmp = fileRepository.createTempFile(prefix, suffix)
        return try {
            block(tmp)
        } finally {
            runCatching { if (tmp.exists()) tmp.delete() }
        }
    }

    suspend fun process(
        toolId: ToolId,
        files: List<File>,
        options: ToolOptions,
        onProgress: (Int, String) -> Unit = { _, _ -> }
    ): ProcessOutcome = withContext(Dispatchers.Default) {
        onProgress(15, "Preparing...")
        val firstFile = files.firstOrNull()
        val baseName = firstFile?.nameWithoutExtension ?: "document"

        when (toolId) {
            // 1. Organisasi Halaman (8)
            ToolId.MERGE_PDF -> withTempFile("merged", ".pdf") { tmp ->
                withContext(Dispatchers.IO) { organizer.mergePdf(files, tmp) }
                onProgress(90, "Saving...")
                val saved = fileRepository.saveToDocumentsMadTools(tmp, "${baseName}_merged.pdf", "application/pdf")
                ProcessOutcome(saved, saved.name, "Merged ${files.size} PDF files")
            }

            ToolId.SPLIT_PDF -> {
                val input = requireNotNull(firstFile) { "No PDF file selected" }
                val ext = if (options.splitAsZip) ".zip" else ".pdf"
                val mime = if (options.splitAsZip) "application/zip" else "application/pdf"
                withTempFile("split", ext) { tmp ->
                    val summary = withContext(Dispatchers.IO) {
                        organizer.splitPdf(
                            input,
                            options.selectedPageIndices,
                            options.splitEveryNPages,
                            options.splitAsZip,
                            tmp,
                            tmp.parentFile!!
                        )
                    }
                    val saved = fileRepository.saveToDocumentsMadTools(tmp, "${baseName}_split$ext", mime)
                    ProcessOutcome(saved, saved.name, summary)
                }
            }

            ToolId.DELETE_PAGES -> {
                val input = requireNotNull(firstFile) { "No PDF file selected" }
                withTempFile("deleted", ".pdf") { tmp ->
                    val kept = withContext(Dispatchers.IO) {
                        organizer.deletePages(input, options.selectedPageIndices.toSet(), tmp)
                    }
                    val saved = fileRepository.saveToDocumentsMadTools(tmp, "${baseName}_edited.pdf", "application/pdf")
                    ProcessOutcome(saved, saved.name, "Remaining pages: $kept")
                }
            }

            ToolId.EXTRACT_PAGES -> {
                val input = requireNotNull(firstFile) { "No PDF file selected" }
                withTempFile("extracted", ".pdf") { tmp ->
                    val count = withContext(Dispatchers.IO) {
                        organizer.extractPages(input, options.selectedPageIndices, tmp)
                    }
                    val saved = fileRepository.saveToDocumentsMadTools(tmp, "${baseName}_extracted.pdf", "application/pdf")
                    ProcessOutcome(saved, saved.name, "Extracted $count pages")
                }
            }

            ToolId.REORDER_PAGES -> {
                val input = requireNotNull(firstFile) { "No PDF file selected" }
                withTempFile("reordered", ".pdf") { tmp ->
                    withContext(Dispatchers.IO) {
                        organizer.reorderPages(input, options.pageOrder, tmp)
                    }
                    val saved = fileRepository.saveToDocumentsMadTools(tmp, "${baseName}_reordered.pdf", "application/pdf")
                    ProcessOutcome(saved, saved.name, "Pages reordered")
                }
            }

            ToolId.ROTATE_PDF -> {
                val input = requireNotNull(firstFile) { "No PDF file selected" }
                withTempFile("rotated", ".pdf") { tmp ->
                    withContext(Dispatchers.IO) {
                        organizer.rotatePdf(input, options.pageRotations, tmp)
                    }
                    val saved = fileRepository.saveToDocumentsMadTools(tmp, "${baseName}_rotated.pdf", "application/pdf")
                    ProcessOutcome(saved, saved.name, "Pages rotated")
                }
            }

            ToolId.PAGE_NUMBERS -> {
                val input = requireNotNull(firstFile) { "No PDF file selected" }
                withTempFile("numbered", ".pdf") { tmp ->
                    withContext(Dispatchers.IO) {
                        organizer.addPageNumbers(input, options.pageNumberAlignment, options.pageNumberStart, tmp)
                    }
                    val saved = fileRepository.saveToDocumentsMadTools(tmp, "${baseName}_numbered.pdf", "application/pdf")
                    ProcessOutcome(saved, saved.name, "Added page numbers")
                }
            }

            ToolId.PAGE_LAYOUT -> {
                val input = requireNotNull(firstFile) { "No PDF file selected" }
                withTempFile("layout", ".pdf") { tmp ->
                    withContext(Dispatchers.IO) {
                        organizer.applyPageLayout(input, options.layoutMode, tmp)
                    }
                    val saved = fileRepository.saveToDocumentsMadTools(tmp, "${baseName}_layout.pdf", "application/pdf")
                    ProcessOutcome(saved, saved.name, "Applied ${options.layoutMode.name} layout")
                }
            }

            // 2. Edit & Formulir (7)
            ToolId.SIGN_PDF -> {
                val input = requireNotNull(firstFile) { "No PDF file selected" }
                val fallbackSig = if (options.signatureBitmap == null) createFallbackSignatureBitmap() else null
                val sigBmp = options.signatureBitmap ?: fallbackSig!!
                try {
                    withTempFile("signed", ".pdf") { tmp ->
                        withContext(Dispatchers.IO) {
                            editForm.signPdf(
                                inputFile = input,
                                signatureBitmap = sigBmp,
                                pageIndex = options.targetPageIndex,
                                signPageScope = options.signPageScope,
                                selectedPageIndices = options.selectedPageIndices,
                                box = options.overlayBox,
                                rotationDegrees = options.signatureRotation,
                                outputFile = tmp
                            )
                        }
                        val saved = fileRepository.saveToDocumentsMadTools(tmp, "${baseName}_signed.pdf", "application/pdf")
                        val scopeSummary = when (options.signPageScope) {
                            SignPageScope.CURRENT_PAGE -> "Signed on page ${options.targetPageIndex + 1}"
                            SignPageScope.SELECTED_PAGES -> "Signed on ${options.selectedPageIndices.size.coerceAtLeast(1)} selected page(s)"
                            SignPageScope.ALL_PAGES -> "Signed on all pages"
                        }
                        ProcessOutcome(saved, saved.name, scopeSummary)
                    }
                } finally {
                    if (fallbackSig != null && !fallbackSig.isRecycled) fallbackSig.recycle()
                }
            }

            ToolId.WATERMARK_PDF -> {
                val input = requireNotNull(firstFile) { "No PDF file selected" }
                withTempFile("watermarked", ".pdf") { tmp ->
                    withContext(Dispatchers.IO) {
                        editForm.watermarkPdf(
                            inputFile = input,
                            mode = options.watermarkMode,
                            text = options.watermarkText,
                            watermarkBitmap = options.watermarkBitmap,
                            colorArgb = options.watermarkColorArgb,
                            opacity = options.watermarkOpacity,
                            rotationDegrees = options.watermarkRotation,
                            scale = options.watermarkScale,
                            outputFile = tmp
                        )
                    }
                    val saved = fileRepository.saveToDocumentsMadTools(tmp, "${baseName}_watermark.pdf", "application/pdf")
                    ProcessOutcome(saved, saved.name, "Applied watermark on all pages")
                }
            }

            ToolId.REDACT_PDF -> {
                val input = requireNotNull(firstFile) { "No PDF file selected" }
                withTempFile("redacted", ".pdf") { tmp ->
                    withContext(Dispatchers.IO) {
                        editForm.redactPdf(
                            inputFile = input,
                            pageIndex = options.targetPageIndex,
                            box = options.overlayBox,
                            outputFile = tmp
                        )
                    }
                    val saved = fileRepository.saveToDocumentsMadTools(tmp, "${baseName}_redacted.pdf", "application/pdf")
                    ProcessOutcome(saved, saved.name, "Redacted area on page ${options.targetPageIndex + 1}")
                }
            }

            ToolId.FILL_FORM -> {
                val input = requireNotNull(firstFile) { "No PDF file selected" }
                withTempFile("filled", ".pdf") { tmp ->
                    val updated = withContext(Dispatchers.IO) {
                        editForm.fillForm(input, options.formFieldValues, tmp)
                    }
                    val saved = fileRepository.saveToDocumentsMadTools(tmp, "${baseName}_filled.pdf", "application/pdf")
                    ProcessOutcome(saved, saved.name, "Updated $updated form field(s)")
                }
            }

            ToolId.CREATE_FORM -> {
                val input = requireNotNull(firstFile) { "No PDF file selected" }
                withTempFile("form", ".pdf") { tmp ->
                    withContext(Dispatchers.IO) {
                        editForm.createFormField(
                            inputFile = input,
                            fieldName = options.formFieldName,
                            pageIndex = options.targetPageIndex,
                            box = options.overlayBox,
                            defaultValue = options.formFieldDefaultValue,
                            fontSizePt = options.formFieldFontSizePt,
                            multiline = options.formFieldMultiline,
                            required = options.formFieldRequired,
                            outputFile = tmp
                        )
                    }
                    val saved = fileRepository.saveToDocumentsMadTools(tmp, "${baseName}_form.pdf", "application/pdf")
                    ProcessOutcome(saved, saved.name, "Added AcroForm field '${options.formFieldName}'")
                }
            }

            ToolId.EDIT_TEXT -> {
                val input = requireNotNull(firstFile) { "No PDF file selected" }
                withTempFile("edited_text", ".pdf") { tmp ->
                    if (options.textEdits.isNotEmpty()) {
                        val count = withContext(Dispatchers.IO) {
                            editForm.applyTextEdits(input, options.textEdits.values.toList(), tmp)
                        }
                        val saved = fileRepository.saveToDocumentsMadTools(tmp, "${baseName}_edited.pdf", "application/pdf")
                        ProcessOutcome(saved, saved.name, "Edited $count text line(s)")
                    } else {
                        val matches = withContext(Dispatchers.IO) {
                            editForm.editTextFindReplace(input, options.findText, options.replaceText, tmp)
                        }
                        val saved = fileRepository.saveToDocumentsMadTools(tmp, "${baseName}_edited.pdf", "application/pdf")
                        ProcessOutcome(saved, saved.name, "Replaced $matches occurrence(s)")
                    }
                }
            }

            ToolId.EDIT_METADATA -> {
                val input = requireNotNull(firstFile) { "No PDF file selected" }
                withTempFile("metadata", ".pdf") { tmp ->
                    withContext(Dispatchers.IO) {
                        editForm.editMetadata(
                            inputFile = input,
                            title = options.metaTitle,
                            author = options.metaAuthor,
                            subject = options.metaSubject,
                            keywords = options.metaKeywords,
                            creator = options.metaCreator,
                            producer = options.metaProducer,
                            clearAll = options.clearMetadata,
                            outputFile = tmp
                        )
                    }
                    val saved = fileRepository.saveToDocumentsMadTools(tmp, "${baseName}_metadata.pdf", "application/pdf")
                    val msg = if (options.clearMetadata) "Metadata stripped" else "Metadata updated"
                    ProcessOutcome(saved, saved.name, msg)
                }
            }

            // 3. Konversi (7)
            ToolId.PDF_TO_WORD -> {
                val input = requireNotNull(firstFile) { "No PDF file selected" }
                withTempFile("word", ".docx") { tmp ->
                    val pages = withContext(Dispatchers.IO) { office.pdfToWord(input, tmp, options.pdfToWordMode) }
                    val saved = fileRepository.saveToDocumentsMadTools(
                        tmp,
                        "${baseName}.docx",
                        "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                    )
                    val modeLabel = if (options.pdfToWordMode == PdfToWordMode.EXACT_VISUAL) "visual" else "editable"
                    ProcessOutcome(saved, saved.name, "Converted $pages page(s) to Word (.docx, $modeLabel)")
                }
            }

            ToolId.WORD_TO_PDF -> {
                val input = requireNotNull(firstFile) { "No Word file selected" }
                withTempFile("word_pdf", ".pdf") { tmp ->
                    withContext(Dispatchers.IO) { office.wordToPdf(input, tmp) }
                    val saved = fileRepository.saveToDocumentsMadTools(tmp, "${baseName}.pdf", "application/pdf")
                    ProcessOutcome(saved, saved.name, "Converted .docx to PDF")
                }
            }

            ToolId.PDF_TO_EXCEL -> {
                val input = requireNotNull(firstFile) { "No PDF file selected" }
                withTempFile("excel", ".xlsx") { tmp ->
                    val rows = withContext(Dispatchers.IO) { office.pdfToExcel(input, tmp, options.pdfToExcelMode) }
                    val saved = fileRepository.saveToDocumentsMadTools(
                        tmp,
                        "${baseName}.xlsx",
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
                    )
                    val modeLabel = if (options.pdfToExcelMode == PdfToExcelMode.TABLE_ONLY) "table only" else "with text"
                    ProcessOutcome(saved, saved.name, "Exported $rows row(s) to Excel (.xlsx, $modeLabel)")
                }
            }

            ToolId.EXCEL_TO_PDF -> {
                val input = requireNotNull(firstFile) { "No Excel file selected" }
                withTempFile("excel_pdf", ".pdf") { tmp ->
                    withContext(Dispatchers.IO) { office.excelToPdf(input, tmp) }
                    val saved = fileRepository.saveToDocumentsMadTools(tmp, "${baseName}.pdf", "application/pdf")
                    ProcessOutcome(saved, saved.name, "Converted .xlsx to PDF")
                }
            }

            ToolId.PDF_TO_PPT -> {
                val input = requireNotNull(firstFile) { "No PDF file selected" }
                withTempFile("ppt", ".pptx") { tmp ->
                    val slides = withContext(Dispatchers.IO) { office.pdfToPpt(input, tmp) }
                    val saved = fileRepository.saveToDocumentsMadTools(
                        tmp,
                        "${baseName}.pptx",
                        "application/vnd.openxmlformats-officedocument.presentationml.presentation"
                    )
                    ProcessOutcome(saved, saved.name, "Exported $slides slide(s) to PowerPoint (.pptx)")
                }
            }

            ToolId.PPT_TO_PDF -> {
                val input = requireNotNull(firstFile) { "No PowerPoint file selected" }
                withTempFile("ppt_pdf", ".pdf") { tmp ->
                    withContext(Dispatchers.IO) { office.pptToPdf(input, tmp) }
                    val saved = fileRepository.saveToDocumentsMadTools(tmp, "${baseName}.pdf", "application/pdf")
                    ProcessOutcome(saved, saved.name, "Converted .pptx to PDF")
                }
            }

            ToolId.WEB_TO_PDF -> {
                val html = if (firstFile != null && options.htmlContent.isBlank()) {
                    withContext(Dispatchers.IO) { firstFile.readText(Charsets.UTF_8) }
                } else {
                    options.htmlContent
                }
                withTempFile("web", ".pdf") { tmp ->
                    webToPdf.htmlToPdf(html, options.paperSize, tmp)
                    val outName = if (firstFile != null) "${baseName}.pdf" else "webpage_${System.currentTimeMillis() % 10000}.pdf"
                    val saved = fileRepository.saveToDocumentsMadTools(tmp, outName, "application/pdf")
                    ProcessOutcome(saved, saved.name, "Rendered HTML to ${options.paperSize.name} PDF")
                }
            }

            // 4. Gambar (4)
            ToolId.IMAGES_TO_PDF -> withTempFile("img_pdf", ".pdf") { tmp ->
                withContext(Dispatchers.IO) { imageEngine.imagesToPdf(files, tmp) }
                val saved = fileRepository.saveToDocumentsMadTools(tmp, "${baseName}_images.pdf", "application/pdf")
                ProcessOutcome(saved, saved.name, "Combined ${files.size} image(s) into PDF")
            }

            ToolId.PDF_TO_IMAGES -> {
                val input = requireNotNull(firstFile) { "No PDF file selected" }
                withTempFile("pages_img", ".zip") { tmp ->
                    val count = withContext(Dispatchers.IO) {
                        imageEngine.pdfToImagesZip(input, options.imageExportFormat, tmp, tmp.parentFile!!)
                    }
                    val saved = fileRepository.saveToDocumentsMadTools(tmp, "${baseName}_pages.zip", "application/zip")
                    ProcessOutcome(saved, saved.name, "Exported $count page(s) as ${options.imageExportFormat.name} ZIP")
                }
            }

            ToolId.EXTRACT_IMAGES -> {
                val input = requireNotNull(firstFile) { "No PDF file selected" }
                withTempFile("extracted_img", ".zip") { tmp ->
                    val count = withContext(Dispatchers.IO) {
                        imageEngine.extractImagesZip(input, options.imageExportFormat, tmp, tmp.parentFile!!)
                    }
                    val saved = fileRepository.saveToDocumentsMadTools(tmp, "${baseName}_images.zip", "application/zip")
                    ProcessOutcome(saved, saved.name, "Extracted $count embedded image(s)")
                }
            }

            ToolId.REPLACE_IMAGE -> {
                val pdfFile = files.firstOrNull { it.extension.equals("pdf", true) } ?: files.first()
                withTempFile("replaced_img", ".pdf") { tmp ->
                    if (options.imageReplacements.isNotEmpty()) {
                        val resolved = options.imageReplacements.mapValues { File(it.value) }
                            .filterValues { it.exists() }
                        val count = withContext(Dispatchers.IO) {
                            imageEngine.replaceImages(pdfFile, resolved, tmp)
                        }
                        val saved = fileRepository.saveToDocumentsMadTools(tmp, "${pdfFile.nameWithoutExtension}_img.pdf", "application/pdf")
                        ProcessOutcome(saved, saved.name, "Replaced $count image(s)")
                    } else {
                        val imgFile = files.firstOrNull { !it.extension.equals("pdf", true) }
                            ?: throw IllegalArgumentException("Please pick a replacement image for at least one PDF image")
                        withContext(Dispatchers.IO) {
                            imageEngine.replaceImage(
                                pdfFile = pdfFile,
                                replacementImageFile = imgFile,
                                targetPageIndex = options.targetPageIndex,
                                targetImageIndex = options.replaceImageIndex,
                                outputFile = tmp
                            )
                        }
                        val saved = fileRepository.saveToDocumentsMadTools(tmp, "${pdfFile.nameWithoutExtension}_img.pdf", "application/pdf")
                        ProcessOutcome(
                            saved,
                            saved.name,
                            "Replaced image #${options.replaceImageIndex + 1} on page ${options.targetPageIndex + 1}"
                        )
                    }
                }
            }

            // 5. Keamanan & Kompresi (5)
            ToolId.COMPRESS_PDF -> {
                val input = requireNotNull(firstFile) { "No PDF file selected" }
                withTempFile("compressed", ".pdf") { tmp ->
                    val (orig, comp) = withContext(Dispatchers.IO) {
                        security.compressPdf(input, options.compressPreset, tmp)
                    }
                    val saved = fileRepository.saveToDocumentsMadTools(tmp, "${baseName}_compressed.pdf", "application/pdf")
                    val origStr = FileRepository.formatFileSize(orig)
                    val compStr = FileRepository.formatFileSize(comp)
                    val msg = if (comp < orig) "$origStr -> $compStr" else "Already optimal ($origStr)"
                    ProcessOutcome(saved, saved.name, msg)
                }
            }

            ToolId.PROTECT_PDF -> {
                val input = requireNotNull(firstFile) { "No PDF file selected" }
                withTempFile("protected", ".pdf") { tmp ->
                    withContext(Dispatchers.IO) { security.protectPdf(input, options.password, tmp) }
                    val saved = fileRepository.saveToDocumentsMadTools(tmp, "${baseName}_protected.pdf", "application/pdf")
                    ProcessOutcome(saved, saved.name, "Encrypted with AES-256")
                }
            }

            ToolId.UNLOCK_PDF -> {
                val input = requireNotNull(firstFile) { "No PDF file selected" }
                withTempFile("unlocked", ".pdf") { tmp ->
                    withContext(Dispatchers.IO) { security.unlockPdf(input, options.password, tmp) }
                    val saved = fileRepository.saveToDocumentsMadTools(tmp, "${baseName}_unlocked.pdf", "application/pdf")
                    ProcessOutcome(saved, saved.name, "Password protection removed")
                }
            }

            ToolId.REPAIR_PDF -> {
                val input = requireNotNull(firstFile) { "No PDF file selected" }
                withTempFile("repaired", ".pdf") { tmp ->
                    val result = withContext(Dispatchers.IO) { security.repairPdf(input, tmp) }
                    val saved = fileRepository.saveToDocumentsMadTools(tmp, "${baseName}_repaired.pdf", "application/pdf")
                    ProcessOutcome(saved, saved.name, result.summary)
                }
            }

            ToolId.COMPARE_PDF -> {
                require(files.size >= 2) { "Select 2 PDF files to compare" }
                val diff = withContext(Dispatchers.IO) { security.comparePdf(files[0], files[1]) }
                withTempFile("diff", ".txt") { tmp ->
                    tmp.writeText(diff, Charsets.UTF_8)
                    val saved = fileRepository.saveToDocumentsMadTools(tmp, "${baseName}_compare.txt", "text/plain")
                    ProcessOutcome(saved, saved.name, "Comparison complete", diffText = diff)
                }
            }
        }
    }

    private fun createFallbackSignatureBitmap(): Bitmap {
        val bmp = Bitmap.createBitmap(400, 140, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.TRANSPARENT)
        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 48f
            isFakeBoldText = true
        }
        canvas.drawText("Signed", 40f, 85f, paint)
        return bmp
    }
}
