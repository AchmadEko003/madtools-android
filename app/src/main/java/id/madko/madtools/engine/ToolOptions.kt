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

enum class WatermarkMode {
    TEXT,
    IMAGE
}

enum class RedactStyle {
    BLACK,
    BLANK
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
    val watermarkOpacity: Float = 0.28f,
    val watermarkRotation: Float = 315f,
    val watermarkScale: Float = 1.0f,
    val redactStyle: RedactStyle = RedactStyle.BLACK,
    val formFieldName: String = "field_1",
    val formFieldValues: Map<String, String> = emptyMap(),

    // Layout Settings
    val pageNumberAlignment: PageNumberAlignment = PageNumberAlignment.CENTER,
    val pageNumberStart: Int = 1,
    val layoutMode: LayoutMode = LayoutMode.NUP_2X1,

    // Form & Text
    val password: String = "",
    val findText: String = "",
    val replaceText: String = "",
    val metaTitle: String = "",
    val metaAuthor: String = "",
    val metaSubject: String = "",
    val clearMetadata: Boolean = false,

    // Images
    val imageExportFormat: ImageExportFormat = ImageExportFormat.PNG,
    val replaceImageIndex: Int = 0,

    // Web -> PDF
    val htmlContent: String = "",
    val paperSize: PaperSize = PaperSize.A4
)

data class ProcessOutcome(
    val outputFile: File?,
    val outputFileName: String,
    val summary: String,
    val markdownText: String? = null,
    val diffText: String? = null
)
