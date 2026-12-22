package id.madko.madtools.engine.docx

enum class DocxFontCategory {
    SANS,
    SERIF,
    MONO
}

enum class DocxAlign {
    LEFT,
    CENTER,
    RIGHT,
    JUSTIFY
}

enum class DocxVAlign {
    TOP,
    CENTER,
    BOTTOM
}

enum class DocxFieldKind {
    PAGE,
    NUMPAGES
}

data class DocxBorder(
    val style: String = "none",
    val widthPt: Float = 0.5f,
    val colorHex: String = "000000"
) {
    val isVisible: Boolean
        get() = style.isNotBlank() &&
            !style.equals("none", ignoreCase = true) &&
            !style.equals("nil", ignoreCase = true) &&
            widthPt > 0f
}

data class DocxBorders(
    val top: DocxBorder? = null,
    val bottom: DocxBorder? = null,
    val left: DocxBorder? = null,
    val right: DocxBorder? = null,
    val insideH: DocxBorder? = null,
    val insideV: DocxBorder? = null
)

data class DocxPageSetup(
    val widthPt: Float = 595.28f,
    val heightPt: Float = 841.89f,
    val marginTopPt: Float = 72f,
    val marginBottomPt: Float = 72f,
    val marginLeftPt: Float = 72f,
    val marginRightPt: Float = 72f,
    val headerPt: Float = 36f,
    val footerPt: Float = 36f
) {
    val contentWidthPt: Float
        get() = (widthPt - marginLeftPt - marginRightPt).coerceAtLeast(36f)
}

sealed interface DocxRun {
    data class TextRun(
        val text: String,
        val fontCategory: DocxFontCategory = DocxFontCategory.SANS,
        val fontSizePt: Float = 11f,
        val bold: Boolean = false,
        val italic: Boolean = false,
        val underline: Boolean = false,
        val strike: Boolean = false,
        val colorHex: String = "000000",
        val highlightHex: String? = null,
        val superscript: Boolean = false,
        val subscript: Boolean = false
    ) : DocxRun

    data class TabRun(
        val fontCategory: DocxFontCategory = DocxFontCategory.SANS,
        val fontSizePt: Float = 11f
    ) : DocxRun

    data class LineBreakRun(
        val isPageBreak: Boolean = false
    ) : DocxRun

    data class FieldRun(
        val kind: DocxFieldKind,
        val fontCategory: DocxFontCategory = DocxFontCategory.SANS,
        val fontSizePt: Float = 10f,
        val bold: Boolean = false,
        val italic: Boolean = false,
        val underline: Boolean = false,
        val strike: Boolean = false,
        val colorHex: String = "000000",
        val highlightHex: String? = null
    ) : DocxRun

    data class ImageRun(
        val mediaPath: String,
        val widthPt: Float,
        val heightPt: Float
    ) : DocxRun
}

sealed interface DocxBlock {
    data class DocxParagraph(
        val runs: List<DocxRun> = emptyList(),
        val align: DocxAlign = DocxAlign.LEFT,
        val spaceBeforePt: Float = 0f,
        val spaceAfterPt: Float = 6f,
        val lineSpacingMultiplier: Float = 1.15f,
        val exactLineHeightPt: Float? = null,
        val indentLeftPt: Float = 0f,
        val indentRightPt: Float = 0f,
        val firstLineIndentPt: Float = 0f,
        val listMarker: String? = null,
        val listMarkerStyle: DocxRun.TextRun? = null,
        val shadingHex: String? = null,
        val borders: DocxBorders? = null,
        val keepNext: Boolean = false,
        val pageBreakBefore: Boolean = false
    ) : DocxBlock

    data class DocxTable(
        val rows: List<DocxTableRow>,
        val colWidthsPt: List<Float> = emptyList(),
        val borders: DocxBorders? = null,
        val align: DocxAlign = DocxAlign.LEFT,
        val indentLeftPt: Float = 0f
    ) : DocxBlock

    data object DocxPageBreak : DocxBlock
}

data class DocxTableRow(
    val cells: List<DocxTableCell>,
    val isHeader: Boolean = false,
    val minHeightPt: Float = 0f,
    val cantSplit: Boolean = false
)

data class DocxTableCell(
    val blocks: List<DocxBlock> = emptyList(),
    val colSpan: Int = 1,
    val vMergeRestart: Boolean = false,
    val vMergeContinue: Boolean = false,
    val widthPt: Float? = null,
    val shadingHex: String? = null,
    val borders: DocxBorders? = null,
    val paddingTopPt: Float = 3f,
    val paddingBottomPt: Float = 3f,
    val paddingLeftPt: Float = 5.4f,
    val paddingRightPt: Float = 5.4f,
    val vAlign: DocxVAlign = DocxVAlign.TOP
)

data class DocxDocument(
    val pageSetup: DocxPageSetup = DocxPageSetup(),
    val blocks: List<DocxBlock> = emptyList(),
    val headerBlocks: List<DocxBlock> = emptyList(),
    val footerBlocks: List<DocxBlock> = emptyList(),
    val mediaBytes: Map<String, ByteArray> = emptyMap()
)
