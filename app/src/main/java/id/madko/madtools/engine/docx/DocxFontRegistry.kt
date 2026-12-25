package id.madko.madtools.engine.docx

import android.content.Context
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import java.util.IdentityHashMap

class DocxFontRegistry(
    private val doc: PDDocument,
    private val context: Context? = null
) {
    private data class FontKey(
        val category: DocxFontCategory,
        val bold: Boolean,
        val italic: Boolean
    )

    private val cache = HashMap<FontKey, PDFont>()
    private val encodableCache = IdentityHashMap<PDFont, HashMap<Char, Boolean>>()

    fun getFont(category: DocxFontCategory, bold: Boolean, italic: Boolean): PDFont {
        val key = FontKey(category, bold, italic)
        return cache.getOrPut(key) {
            loadAssetFont(category, bold, italic) ?: fallbackType1Font(category, bold, italic)
        }
    }

    private fun loadAssetFont(category: DocxFontCategory, bold: Boolean, italic: Boolean): PDFont? {
        val ctx = context ?: return null
        val assetName = when (category) {
            DocxFontCategory.SANS -> when {
                bold && italic -> "fonts/NotoSans-BoldItalic.ttf"
                bold -> "fonts/NotoSans-Bold.ttf"
                italic -> "fonts/NotoSans-Italic.ttf"
                else -> "fonts/NotoSans-Regular.ttf"
            }
            DocxFontCategory.SERIF -> when {
                bold && italic -> "fonts/DejaVuSerif-BoldItalic.ttf"
                bold -> "fonts/DejaVuSerif-Bold.ttf"
                italic -> "fonts/DejaVuSerif-Italic.ttf"
                else -> "fonts/DejaVuSerif.ttf"
            }
            DocxFontCategory.MONO -> when {
                bold -> "fonts/DejaVuSansMono-Bold.ttf"
                else -> "fonts/DejaVuSansMono.ttf"
            }
        }
        return runCatching {
            ctx.assets.open(assetName).use { stream ->
                PDType0Font.load(doc, stream, true)
            }
        }.getOrNull()
    }

    private fun fallbackType1Font(category: DocxFontCategory, bold: Boolean, italic: Boolean): PDType1Font =
        when (category) {
            DocxFontCategory.SANS -> when {
                bold && italic -> PDType1Font.HELVETICA_BOLD_OBLIQUE
                bold -> PDType1Font.HELVETICA_BOLD
                italic -> PDType1Font.HELVETICA_OBLIQUE
                else -> PDType1Font.HELVETICA
            }
            DocxFontCategory.SERIF -> when {
                bold && italic -> PDType1Font.TIMES_BOLD_ITALIC
                bold -> PDType1Font.TIMES_BOLD
                italic -> PDType1Font.TIMES_ITALIC
                else -> PDType1Font.TIMES_ROMAN
            }
            DocxFontCategory.MONO -> when {
                bold && italic -> PDType1Font.COURIER_BOLD_OBLIQUE
                bold -> PDType1Font.COURIER_BOLD
                italic -> PDType1Font.COURIER_OBLIQUE
                else -> PDType1Font.COURIER
            }
        }

    fun sanitizeForFont(font: PDFont, text: String): String {
        if (text.isEmpty()) return ""
        val sb = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            val ch = text[i]
            if (ch == '\r' || ch == '\u0000' || ch == '\uFEFF') {
                i++
                continue
            }
            if (ch == '\u00A0') {
                sb.append(' ')
                i++
                continue
            }
            if (ch.isHighSurrogate() && i + 1 < text.length && text[i + 1].isLowSurrogate()) {
                val cp = Character.toCodePoint(ch, text[i + 1])
                val s = String(Character.toChars(cp))
                if (canEncode(font, s)) {
                    sb.append(s)
                }
                i += 2
                continue
            }
            if (ch.isSurrogate()) {
                i++
                continue
            }
            if (canEncodeChar(font, ch)) {
                sb.append(ch)
            } else {
                val fallback = mapUnsupportedChar(ch)
                if (fallback != null && canEncode(font, fallback)) {
                    sb.append(fallback)
                }
            }
            i++
        }
        return sb.toString()
    }

    fun measureWidth(font: PDFont, text: String, fontSizePt: Float): Float {
        if (text.isEmpty()) return 0f
        return measureSanitizedWidth(font, sanitizeForFont(font, text), fontSizePt)
    }

    fun measureSanitizedWidth(font: PDFont, safeText: String, fontSizePt: Float): Float {
        if (safeText.isEmpty()) return 0f
        return runCatching {
            font.getStringWidth(safeText) / 1000f * fontSizePt
        }.getOrElse {
            safeText.length * fontSizePt * 0.5f
        }
    }

    private fun canEncodeChar(font: PDFont, ch: Char): Boolean {
        val perFont = encodableCache.getOrPut(font) { HashMap(128) }
        return perFont.getOrPut(ch) {
            canEncode(font, ch.toString())
        }
    }

    fun canEncode(font: PDFont, text: String): Boolean {
        return runCatching {
            font.encode(text)
            true
        }.getOrDefault(false)
    }

    private fun mapUnsupportedChar(ch: Char): String? = when (ch) {
        '\u2013', '\u2014', '\u2212' -> "-"
        '\u2018', '\u2019', '\u201A', '\u2032' -> "'"
        '\u201C', '\u201D', '\u201E', '\u2033' -> "\""
        '\u2022', '\u25E6', '\u25AA', '\u25CF', '\u25CB', '\uF0B7', '\uF0A7', '\uF0D8' -> "-"
        '\u2026' -> "..."
        '\t' -> " "
        else -> if (ch.code in 0x20..0x7E) ch.toString() else null
    }

    companion object {
        fun mapFontCategory(rawName: String?): DocxFontCategory {
            if (rawName.isNullOrBlank()) return DocxFontCategory.SANS
            val lower = rawName.lowercase()
            return when {
                "courier" in lower || "consolas" in lower || "mono" in lower ||
                    "menlo" in lower || "monaco" in lower || "code" in lower ||
                    "fira code" in lower || "lucida console" in lower -> DocxFontCategory.MONO
                "times" in lower || "cambria" in lower || "georgia" in lower ||
                    "garamond" in lower || "palatino" in lower || "serif" in lower ||
                    "caladea" in lower || "bookman" in lower || "baskerville" in lower ||
                    "century" in lower || "minion" in lower || "merriweather" in lower -> DocxFontCategory.SERIF
                else -> DocxFontCategory.SANS
            }
        }
    }
}
