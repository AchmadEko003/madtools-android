package id.madko.madtools.engine.xlsx

import id.madko.madtools.engine.docx.DocxAlign
import id.madko.madtools.engine.docx.DocxFontCategory
import id.madko.madtools.engine.docx.DocxVAlign

data class XlsxBorder(
    val style: String = "none",
    val widthPt: Float = 0.5f,
    val colorHex: String = "000000"
) {
    val isVisible: Boolean
        get() = style.isNotBlank() &&
            !style.equals("none", ignoreCase = true) &&
            widthPt > 0f

    val isDashed: Boolean
        get() = style.contains("dash", ignoreCase = true) ||
            style.contains("dot", ignoreCase = true)
}

data class XlsxBorders(
    val top: XlsxBorder? = null,
    val bottom: XlsxBorder? = null,
    val left: XlsxBorder? = null,
    val right: XlsxBorder? = null
)

data class XlsxFont(
    val category: DocxFontCategory = DocxFontCategory.SANS,
    val sizePt: Float = 10f,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val strike: Boolean = false,
    val colorHex: String = "000000"
)

data class XlsxCellStyle(
    val font: XlsxFont = XlsxFont(),
    val fillHex: String? = null,
    val borders: XlsxBorders? = null,
    val hAlign: DocxAlign? = null,
    val vAlign: DocxVAlign = DocxVAlign.BOTTOM,
    val wrapText: Boolean = false,
    val numFmtId: Int = 0,
    val numFmtCode: String? = null
)

data class XlsxMergeRange(
    val startRow: Int,
    val startCol: Int,
    val endRow: Int,
    val endCol: Int
)

data class XlsxCell(
    val row: Int,
    val col: Int,
    val text: String,
    val isNumeric: Boolean = false,
    val style: XlsxCellStyle = XlsxCellStyle()
)

data class XlsxSheet(
    val name: String,
    val cells: Map<Pair<Int, Int>, XlsxCell>,
    val rowCount: Int,
    val colCount: Int,
    val colWidthsPt: FloatArray,
    val rowHeightsPt: Map<Int, Float> = emptyMap(),
    val merges: List<XlsxMergeRange> = emptyList(),
    val isLandscape: Boolean = false,
    val showGridLines: Boolean = true
)

data class XlsxWorkbook(
    val sheets: List<XlsxSheet> = emptyList()
)
