package id.madko.madtools.model

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddBox
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.Book
import androidx.compose.material.icons.outlined.BrandingWatermark
import androidx.compose.material.icons.outlined.CallSplit
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Compare
import androidx.compose.material.icons.outlined.Compress
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.Crop
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.FindReplace
import androidx.compose.material.icons.outlined.FormatListNumbered
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Html
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.MergeType
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.RemoveRedEye
import androidx.compose.material.icons.outlined.Reorder
import androidx.compose.material.icons.outlined.RotateRight
import androidx.compose.material.icons.outlined.Slideshow
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.Web
import androidx.compose.ui.graphics.vector.ImageVector
import id.madko.madtools.R

enum class ToolCategory(@StringRes val titleRes: Int) {
    ORGANIZE(R.string.cat_organize),
    EDIT_FORM(R.string.cat_edit_form),
    CONVERT(R.string.cat_convert),
    IMAGES(R.string.cat_images),
    SECURITY(R.string.cat_security),
    MARKDOWN(R.string.cat_markdown)
}

enum class WorkspaceTemplate {
    PAGE_GRID,
    COMPRESS,
    INTERACTIVE_CANVAS,
    LAYOUT_SETTINGS,
    FORM_TEXT,
    COMPARE_IMAGES,
    CONVERSION_MARKDOWN
}

enum class ToolId(val routeKey: String) {
    // 1. Organisasi Halaman (8)
    MERGE_PDF("merge_pdf"),
    SPLIT_PDF("split_pdf"),
    DELETE_PAGES("delete_pages"),
    EXTRACT_PAGES("extract_pages"),
    REORDER_PAGES("reorder_pages"),
    ROTATE_PDF("rotate_pdf"),
    PAGE_NUMBERS("page_numbers"),
    PAGE_LAYOUT("page_layout"),

    // 2. Edit & Formulir (7)
    SIGN_PDF("sign_pdf"),
    WATERMARK_PDF("watermark_pdf"),
    REDACT_PDF("redact_pdf"),
    FILL_FORM("fill_form"),
    CREATE_FORM("create_form"),
    EDIT_TEXT("edit_text"),
    EDIT_METADATA("edit_metadata"),

    // 3. Konversi (7)
    PDF_TO_WORD("pdf_to_word"),
    WORD_TO_PDF("word_to_pdf"),
    PDF_TO_EXCEL("pdf_to_excel"),
    EXCEL_TO_PDF("excel_to_pdf"),
    PDF_TO_PPT("pdf_to_ppt"),
    PPT_TO_PDF("ppt_to_pdf"),
    WEB_TO_PDF("web_to_pdf"),

    // 4. Gambar (4)
    IMAGES_TO_PDF("images_to_pdf"),
    PDF_TO_IMAGES("pdf_to_images"),
    EXTRACT_IMAGES("extract_images"),
    REPLACE_IMAGE("replace_image"),

    // 5. Keamanan & Kompresi (5)
    COMPRESS_PDF("compress_pdf"),
    PROTECT_PDF("protect_pdf"),
    UNLOCK_PDF("unlock_pdf"),
    REPAIR_PDF("repair_pdf"),
    COMPARE_PDF("compare_pdf"),

    // 6. Markdown (7)
    PDF_TO_MD("pdf_to_md"),
    WORD_TO_MD("word_to_md"),
    EXCEL_TO_MD("excel_to_md"),
    PPT_TO_MD("ppt_to_md"),
    IMAGE_TO_MD("image_to_md"),
    HTML_TO_MD("html_to_md"),
    EPUB_TO_MD("epub_to_md");

    companion object {
        fun fromRouteKey(key: String?): ToolId? = entries.firstOrNull { it.routeKey == key }
    }
}

data class ToolDefinition(
    val id: ToolId,
    val category: ToolCategory,
    val template: WorkspaceTemplate,
    @StringRes val titleRes: Int,
    @StringRes val descRes: Int,
    val icon: ImageVector,
    val acceptedMimeTypes: List<String>,
    val allowMultipleFiles: Boolean = false
)

object ToolCatalog {
    private val pdfOnly = listOf("application/pdf")
    private val imagesOnly = listOf("image/*")
    private val wordMime = listOf(
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
    )
    private val excelMime = listOf(
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
    )
    private val pptMime = listOf(
        "application/vnd.openxmlformats-officedocument.presentationml.presentation"
    )
    private val htmlMime = listOf("text/html", "application/xhtml+xml")
    private val epubMime = listOf("application/epub+zip", "application/octet-stream")

    val allTools: List<ToolDefinition> = listOf(
        // 1. Organisasi Halaman (8)
        ToolDefinition(
            id = ToolId.MERGE_PDF,
            category = ToolCategory.ORGANIZE,
            template = WorkspaceTemplate.PAGE_GRID,
            titleRes = R.string.tool_merge_pdf,
            descRes = R.string.tool_merge_pdf_desc,
            icon = Icons.Outlined.MergeType,
            acceptedMimeTypes = pdfOnly,
            allowMultipleFiles = true
        ),
        ToolDefinition(
            id = ToolId.SPLIT_PDF,
            category = ToolCategory.ORGANIZE,
            template = WorkspaceTemplate.PAGE_GRID,
            titleRes = R.string.tool_split_pdf,
            descRes = R.string.tool_split_pdf_desc,
            icon = Icons.Outlined.CallSplit,
            acceptedMimeTypes = pdfOnly
        ),
        ToolDefinition(
            id = ToolId.DELETE_PAGES,
            category = ToolCategory.ORGANIZE,
            template = WorkspaceTemplate.PAGE_GRID,
            titleRes = R.string.tool_delete_pages,
            descRes = R.string.tool_delete_pages_desc,
            icon = Icons.Outlined.DeleteSweep,
            acceptedMimeTypes = pdfOnly
        ),
        ToolDefinition(
            id = ToolId.EXTRACT_PAGES,
            category = ToolCategory.ORGANIZE,
            template = WorkspaceTemplate.PAGE_GRID,
            titleRes = R.string.tool_extract_pages,
            descRes = R.string.tool_extract_pages_desc,
            icon = Icons.Outlined.ContentCut,
            acceptedMimeTypes = pdfOnly
        ),
        ToolDefinition(
            id = ToolId.REORDER_PAGES,
            category = ToolCategory.ORGANIZE,
            template = WorkspaceTemplate.PAGE_GRID,
            titleRes = R.string.tool_reorder_pages,
            descRes = R.string.tool_reorder_pages_desc,
            icon = Icons.Outlined.Reorder,
            acceptedMimeTypes = pdfOnly
        ),
        ToolDefinition(
            id = ToolId.ROTATE_PDF,
            category = ToolCategory.ORGANIZE,
            template = WorkspaceTemplate.PAGE_GRID,
            titleRes = R.string.tool_rotate_pdf,
            descRes = R.string.tool_rotate_pdf_desc,
            icon = Icons.Outlined.RotateRight,
            acceptedMimeTypes = pdfOnly
        ),
        ToolDefinition(
            id = ToolId.PAGE_NUMBERS,
            category = ToolCategory.ORGANIZE,
            template = WorkspaceTemplate.LAYOUT_SETTINGS,
            titleRes = R.string.tool_page_numbers,
            descRes = R.string.tool_page_numbers_desc,
            icon = Icons.Outlined.FormatListNumbered,
            acceptedMimeTypes = pdfOnly
        ),
        ToolDefinition(
            id = ToolId.PAGE_LAYOUT,
            category = ToolCategory.ORGANIZE,
            template = WorkspaceTemplate.LAYOUT_SETTINGS,
            titleRes = R.string.tool_page_layout,
            descRes = R.string.tool_page_layout_desc,
            icon = Icons.Outlined.GridView,
            acceptedMimeTypes = pdfOnly
        ),

        // 2. Edit & Formulir (7)
        ToolDefinition(
            id = ToolId.SIGN_PDF,
            category = ToolCategory.EDIT_FORM,
            template = WorkspaceTemplate.INTERACTIVE_CANVAS,
            titleRes = R.string.tool_sign_pdf,
            descRes = R.string.tool_sign_pdf_desc,
            icon = Icons.Outlined.Draw,
            acceptedMimeTypes = pdfOnly
        ),
        ToolDefinition(
            id = ToolId.WATERMARK_PDF,
            category = ToolCategory.EDIT_FORM,
            template = WorkspaceTemplate.INTERACTIVE_CANVAS,
            titleRes = R.string.tool_watermark_pdf,
            descRes = R.string.tool_watermark_pdf_desc,
            icon = Icons.Outlined.BrandingWatermark,
            acceptedMimeTypes = pdfOnly
        ),
        ToolDefinition(
            id = ToolId.REDACT_PDF,
            category = ToolCategory.EDIT_FORM,
            template = WorkspaceTemplate.INTERACTIVE_CANVAS,
            titleRes = R.string.tool_redact_pdf,
            descRes = R.string.tool_redact_pdf_desc,
            icon = Icons.Outlined.RemoveRedEye,
            acceptedMimeTypes = pdfOnly
        ),
        ToolDefinition(
            id = ToolId.FILL_FORM,
            category = ToolCategory.EDIT_FORM,
            template = WorkspaceTemplate.INTERACTIVE_CANVAS,
            titleRes = R.string.tool_fill_form,
            descRes = R.string.tool_fill_form_desc,
            icon = Icons.Outlined.EditNote,
            acceptedMimeTypes = pdfOnly
        ),
        ToolDefinition(
            id = ToolId.CREATE_FORM,
            category = ToolCategory.EDIT_FORM,
            template = WorkspaceTemplate.INTERACTIVE_CANVAS,
            titleRes = R.string.tool_create_form,
            descRes = R.string.tool_create_form_desc,
            icon = Icons.Outlined.AddBox,
            acceptedMimeTypes = pdfOnly
        ),
        ToolDefinition(
            id = ToolId.EDIT_TEXT,
            category = ToolCategory.EDIT_FORM,
            template = WorkspaceTemplate.FORM_TEXT,
            titleRes = R.string.tool_edit_text,
            descRes = R.string.tool_edit_text_desc,
            icon = Icons.Outlined.FindReplace,
            acceptedMimeTypes = pdfOnly
        ),
        ToolDefinition(
            id = ToolId.EDIT_METADATA,
            category = ToolCategory.EDIT_FORM,
            template = WorkspaceTemplate.FORM_TEXT,
            titleRes = R.string.tool_edit_metadata,
            descRes = R.string.tool_edit_metadata_desc,
            icon = Icons.Outlined.Info,
            acceptedMimeTypes = pdfOnly
        ),

        // 3. Konversi (7)
        ToolDefinition(
            id = ToolId.PDF_TO_WORD,
            category = ToolCategory.CONVERT,
            template = WorkspaceTemplate.CONVERSION_MARKDOWN,
            titleRes = R.string.tool_pdf_to_word,
            descRes = R.string.tool_pdf_to_word_desc,
            icon = Icons.Outlined.Description,
            acceptedMimeTypes = pdfOnly
        ),
        ToolDefinition(
            id = ToolId.WORD_TO_PDF,
            category = ToolCategory.CONVERT,
            template = WorkspaceTemplate.CONVERSION_MARKDOWN,
            titleRes = R.string.tool_word_to_pdf,
            descRes = R.string.tool_word_to_pdf_desc,
            icon = Icons.Outlined.PictureAsPdf,
            acceptedMimeTypes = wordMime
        ),
        ToolDefinition(
            id = ToolId.PDF_TO_EXCEL,
            category = ToolCategory.CONVERT,
            template = WorkspaceTemplate.CONVERSION_MARKDOWN,
            titleRes = R.string.tool_pdf_to_excel,
            descRes = R.string.tool_pdf_to_excel_desc,
            icon = Icons.Outlined.TableChart,
            acceptedMimeTypes = pdfOnly
        ),
        ToolDefinition(
            id = ToolId.EXCEL_TO_PDF,
            category = ToolCategory.CONVERT,
            template = WorkspaceTemplate.CONVERSION_MARKDOWN,
            titleRes = R.string.tool_excel_to_pdf,
            descRes = R.string.tool_excel_to_pdf_desc,
            icon = Icons.Outlined.TableChart,
            acceptedMimeTypes = excelMime
        ),
        ToolDefinition(
            id = ToolId.PDF_TO_PPT,
            category = ToolCategory.CONVERT,
            template = WorkspaceTemplate.CONVERSION_MARKDOWN,
            titleRes = R.string.tool_pdf_to_ppt,
            descRes = R.string.tool_pdf_to_ppt_desc,
            icon = Icons.Outlined.Slideshow,
            acceptedMimeTypes = pdfOnly
        ),
        ToolDefinition(
            id = ToolId.PPT_TO_PDF,
            category = ToolCategory.CONVERT,
            template = WorkspaceTemplate.CONVERSION_MARKDOWN,
            titleRes = R.string.tool_ppt_to_pdf,
            descRes = R.string.tool_ppt_to_pdf_desc,
            icon = Icons.Outlined.Slideshow,
            acceptedMimeTypes = pptMime
        ),
        ToolDefinition(
            id = ToolId.WEB_TO_PDF,
            category = ToolCategory.CONVERT,
            template = WorkspaceTemplate.CONVERSION_MARKDOWN,
            titleRes = R.string.tool_web_to_pdf,
            descRes = R.string.tool_web_to_pdf_desc,
            icon = Icons.Outlined.Web,
            acceptedMimeTypes = htmlMime
        ),

        // 4. Gambar (4)
        ToolDefinition(
            id = ToolId.IMAGES_TO_PDF,
            category = ToolCategory.IMAGES,
            template = WorkspaceTemplate.COMPARE_IMAGES,
            titleRes = R.string.tool_images_to_pdf,
            descRes = R.string.tool_images_to_pdf_desc,
            icon = Icons.Outlined.PhotoLibrary,
            acceptedMimeTypes = imagesOnly,
            allowMultipleFiles = true
        ),
        ToolDefinition(
            id = ToolId.PDF_TO_IMAGES,
            category = ToolCategory.IMAGES,
            template = WorkspaceTemplate.COMPARE_IMAGES,
            titleRes = R.string.tool_pdf_to_images,
            descRes = R.string.tool_pdf_to_images_desc,
            icon = Icons.Outlined.Image,
            acceptedMimeTypes = pdfOnly
        ),
        ToolDefinition(
            id = ToolId.EXTRACT_IMAGES,
            category = ToolCategory.IMAGES,
            template = WorkspaceTemplate.COMPARE_IMAGES,
            titleRes = R.string.tool_extract_images,
            descRes = R.string.tool_extract_images_desc,
            icon = Icons.Outlined.Crop,
            acceptedMimeTypes = pdfOnly
        ),
        ToolDefinition(
            id = ToolId.REPLACE_IMAGE,
            category = ToolCategory.IMAGES,
            template = WorkspaceTemplate.COMPARE_IMAGES,
            titleRes = R.string.tool_replace_image,
            descRes = R.string.tool_replace_image_desc,
            icon = Icons.Outlined.SwapHoriz,
            acceptedMimeTypes = listOf("application/pdf", "image/*"),
            allowMultipleFiles = true
        ),

        // 5. Keamanan & Kompresi (5)
        ToolDefinition(
            id = ToolId.COMPRESS_PDF,
            category = ToolCategory.SECURITY,
            template = WorkspaceTemplate.COMPRESS,
            titleRes = R.string.tool_compress_pdf,
            descRes = R.string.tool_compress_pdf_desc,
            icon = Icons.Outlined.Compress,
            acceptedMimeTypes = pdfOnly
        ),
        ToolDefinition(
            id = ToolId.PROTECT_PDF,
            category = ToolCategory.SECURITY,
            template = WorkspaceTemplate.FORM_TEXT,
            titleRes = R.string.tool_protect_pdf,
            descRes = R.string.tool_protect_pdf_desc,
            icon = Icons.Outlined.Lock,
            acceptedMimeTypes = pdfOnly
        ),
        ToolDefinition(
            id = ToolId.UNLOCK_PDF,
            category = ToolCategory.SECURITY,
            template = WorkspaceTemplate.FORM_TEXT,
            titleRes = R.string.tool_unlock_pdf,
            descRes = R.string.tool_unlock_pdf_desc,
            icon = Icons.Outlined.LockOpen,
            acceptedMimeTypes = pdfOnly
        ),
        ToolDefinition(
            id = ToolId.REPAIR_PDF,
            category = ToolCategory.SECURITY,
            template = WorkspaceTemplate.FORM_TEXT,
            titleRes = R.string.tool_repair_pdf,
            descRes = R.string.tool_repair_pdf_desc,
            icon = Icons.Outlined.AutoFixHigh,
            acceptedMimeTypes = pdfOnly
        ),
        ToolDefinition(
            id = ToolId.COMPARE_PDF,
            category = ToolCategory.SECURITY,
            template = WorkspaceTemplate.COMPARE_IMAGES,
            titleRes = R.string.tool_compare_pdf,
            descRes = R.string.tool_compare_pdf_desc,
            icon = Icons.Outlined.Compare,
            acceptedMimeTypes = pdfOnly,
            allowMultipleFiles = true
        ),

        // 6. Markdown (7)
        ToolDefinition(
            id = ToolId.PDF_TO_MD,
            category = ToolCategory.MARKDOWN,
            template = WorkspaceTemplate.CONVERSION_MARKDOWN,
            titleRes = R.string.tool_pdf_to_md,
            descRes = R.string.tool_pdf_to_md_desc,
            icon = Icons.Outlined.Code,
            acceptedMimeTypes = pdfOnly
        ),
        ToolDefinition(
            id = ToolId.WORD_TO_MD,
            category = ToolCategory.MARKDOWN,
            template = WorkspaceTemplate.CONVERSION_MARKDOWN,
            titleRes = R.string.tool_word_to_md,
            descRes = R.string.tool_word_to_md_desc,
            icon = Icons.Outlined.TextFields,
            acceptedMimeTypes = wordMime
        ),
        ToolDefinition(
            id = ToolId.EXCEL_TO_MD,
            category = ToolCategory.MARKDOWN,
            template = WorkspaceTemplate.CONVERSION_MARKDOWN,
            titleRes = R.string.tool_excel_to_md,
            descRes = R.string.tool_excel_to_md_desc,
            icon = Icons.Outlined.TableChart,
            acceptedMimeTypes = excelMime
        ),
        ToolDefinition(
            id = ToolId.PPT_TO_MD,
            category = ToolCategory.MARKDOWN,
            template = WorkspaceTemplate.CONVERSION_MARKDOWN,
            titleRes = R.string.tool_ppt_to_md,
            descRes = R.string.tool_ppt_to_md_desc,
            icon = Icons.Outlined.Slideshow,
            acceptedMimeTypes = pptMime
        ),
        ToolDefinition(
            id = ToolId.IMAGE_TO_MD,
            category = ToolCategory.MARKDOWN,
            template = WorkspaceTemplate.CONVERSION_MARKDOWN,
            titleRes = R.string.tool_image_to_md,
            descRes = R.string.tool_image_to_md_desc,
            icon = Icons.Outlined.DocumentScanner,
            acceptedMimeTypes = imagesOnly
        ),
        ToolDefinition(
            id = ToolId.HTML_TO_MD,
            category = ToolCategory.MARKDOWN,
            template = WorkspaceTemplate.CONVERSION_MARKDOWN,
            titleRes = R.string.tool_html_to_md,
            descRes = R.string.tool_html_to_md_desc,
            icon = Icons.Outlined.Html,
            acceptedMimeTypes = htmlMime
        ),
        ToolDefinition(
            id = ToolId.EPUB_TO_MD,
            category = ToolCategory.MARKDOWN,
            template = WorkspaceTemplate.CONVERSION_MARKDOWN,
            titleRes = R.string.tool_epub_to_md,
            descRes = R.string.tool_epub_to_md_desc,
            icon = Icons.Outlined.Book,
            acceptedMimeTypes = epubMime
        )
    )

    val byId: Map<ToolId, ToolDefinition> = allTools.associateBy { it.id }

    val quickShortcuts: List<ToolDefinition> = listOf(
        byId.getValue(ToolId.COMPRESS_PDF),
        byId.getValue(ToolId.MERGE_PDF),
        byId.getValue(ToolId.SIGN_PDF),
        byId.getValue(ToolId.PDF_TO_WORD)
    )

    fun byCategory(category: ToolCategory): List<ToolDefinition> =
        allTools.filter { it.category == category }

    fun get(id: ToolId): ToolDefinition = byId.getValue(id)
}
