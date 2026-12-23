package id.madko.madtools.engine

import android.graphics.Bitmap
import java.io.File

enum class CompressPreset(val targetDpi: Int, val jpegQuality: Int, val estimatedRatio: Float) {
    LIGHT(targetDpi = 72, jpegQuality = 45, estimatedRatio = 0.35f),
    BALANCED(targetDpi = 120, jpegQuality = 70, estimatedRatio = 0.60f),
    PRINT_HD(targetDpi = 200, jpegQuality = 88, estimatedRatio = 0.82f)
}

enum class PageNumberAlignment {
    LEFT, CENTER, RIGHT
}

enum class LayoutMode {
    NUP_2X1,
    NORMALIZE_A4,
    CROP_MARGINS,
    SPLIT_HALF
}

enum class ImageExportFormat(val ext: String, val mime: String, val compressFormat: Bitmap.CompressFormat) {
    PNG("png", "image/png", Bitmap.CompressFormat.PNG),
    JPEG("jpg", "image/jpeg", Bitmap.CompressFormat.JPEG),
    WEBP("webp", "image/webp", Bitmap.CompressFormat.WEBP_LOSSY)
}

enum class PaperSize(val widthPt: Float, val heightPt: Float) {
    A4(595f, 842f),
    LETTER(612f, 792f)
}

enum class PdfToWordMode {
    EDITABLE_LAYOUT,
    EXACT_VISUAL
}

enum class PdfToExcelMode {
    WITH_TEXT,
    TABLE_ONLY
}

enum class WatermarkMode {
    TEXT,
    IMAGE
}

enum class SignPageScope {
    CURRENT_PAGE,
    SELECTED_PAGES,
    ALL_PAGES
}

data class NormalizedBox(
    val left: Float = 0.25f,
    val top: Float = 0.65f,
    val width: Float = 0.35f,
    val height: Float = 0.12f
)

enum class PdfFontFamily(val label: String) {
    SOURCE("Asli"),
    SANS("Sans"),
    SERIF("Serif"),
    MONO("Mono")
}

data class OcrTextLine(
    val id: String,
    val pageIndex: Int,
    val text: String,
    val box: NormalizedBox,
    val bgColorArgb: Int = 0xFFFFFFFF.toInt(),
    val textColorArgb: Int = 0xFF000000.toInt(),
    val fontFamily: PdfFontFamily = PdfFontFamily.SANS,
    val rawFontName: String? = null,
    val isBold: Boolean = false,
    val isItalic: Boolean = false,
    val isFontApplicable: Boolean = false
)

data class TextLineEdit(
    val id: String,
    val pageIndex: Int,
    val originalText: String,
    val newText: String,
    val box: NormalizedBox,
    val bgColorArgb: Int? = 0xFFFFFFFF.toInt(),
    val textColorArgb: Int = 0xFF000000.toInt(),
    val fontSizeScale: Float = 1.0f,
    val fontFamily: PdfFontFamily = PdfFontFamily.SANS,
    val sourceFontName: String? = null,
    val fallbackFontFamily: PdfFontFamily = PdfFontFamily.SANS,
    val isBold: Boolean = false,
    val isItalic: Boolean = false
)

data class ImageReplacementKey(
    val pageIndex: Int,
    val imageIndex: Int
)

data class ToolOptions(
    // Page Grid (Organize)
    val selectedPageIndices: List<Int> = emptyList(),
    val pageOrder: List<Int> = emptyList(),
    val pageRotations: Map<Int, Int> = emptyMap(),
    val splitAsZip: Boolean = false,
    val splitEveryNPages: Int = 1,

    // Compress
    val compressPreset: CompressPreset = CompressPreset.BALANCED,

    // Interactive Canvas (Sign, Watermark, Redact, Fill/Create Form)
    val targetPageIndex: Int = 0,
    val overlayBox: NormalizedBox = NormalizedBox(),
    val signatureBitmap: Bitmap? = null,
    val signatureRotation: Float = 0f,
    val signPageScope: SignPageScope = SignPageScope.CURRENT_PAGE,
    val watermarkMode: WatermarkMode = WatermarkMode.TEXT,
    val watermarkText: String = "CONFIDENTIAL",
    val watermarkBitmap: Bitmap? = null,
    val watermarkColorArgb: Int = 0xFF787878.toInt(),
    val watermarkOpacity: Float = 0.28f,
    val watermarkRotation: Float = 315f,
    val watermarkScale: Float = 1.0f,
    val formFieldName: String = "field_1",
    val formFieldDefaultValue: String = "",
    val formFieldFontSizePt: Int = 0, // 0 = auto-scale to box height
    val formFieldMultiline: Boolean = false,
    val formFieldRequired: Boolean = false,
    val formFieldValues: Map<String, String> = emptyMap(),

    // Layout Settings
    val pageNumberAlignment: PageNumberAlignment = PageNumberAlignment.CENTER,
    val pageNumberStart: Int = 1,
    val layoutMode: LayoutMode = LayoutMode.NUP_2X1,

    // Form & Text
    val password: String = "",
    val findText: String = "",
    val replaceText: String = "",
    val ocrLinesByPage: Map<Int, List<OcrTextLine>> = emptyMap(),
    val ocrScanningPage: Int? = null,
    val selectedTextLineId: String? = null,
    val textEdits: Map<String, TextLineEdit> = emptyMap(),
    val metaTitle: String = "",
    val metaAuthor: String = "",
    val metaSubject: String = "",
    val metaKeywords: String = "",
    val metaCreator: String = "",
    val metaProducer: String = "",
    val clearMetadata: Boolean = false,

    // Images
    val imageExportFormat: ImageExportFormat = ImageExportFormat.PNG,
    val replaceImageIndex: Int = 0,
    val imageReplacements: Map<ImageReplacementKey, String> = emptyMap(),

    // Web -> PDF
    val htmlContent: String = "",
    val paperSize: PaperSize = PaperSize.A4,

    // PDF -> Word
    val pdfToWordMode: PdfToWordMode = PdfToWordMode.EDITABLE_LAYOUT,

    // PDF -> Excel
    val pdfToExcelMode: PdfToExcelMode = PdfToExcelMode.WITH_TEXT
)

data class ProcessOutcome(
    val outputFile: File?,
    val outputFileName: String,
    val summary: String,
    val markdownText: String? = null,
    val diffText: String? = null
)
