package id.madko.madtools

import id.madko.madtools.engine.CompressPreset
import id.madko.madtools.engine.ToolOptions
import id.madko.madtools.model.ToolCatalog
import id.madko.madtools.model.ToolCategory
import id.madko.madtools.model.ToolId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolCatalogTest {

    @Test
    fun catalogHasAll31ToolsWithExactCategoryCounts() {
        assertEquals(31, ToolCatalog.allTools.size)
        assertEquals(31, ToolId.entries.size)
        assertEquals(31, ToolCatalog.byId.size)

        assertEquals(8, ToolCatalog.byCategory(ToolCategory.ORGANIZE).size)
        assertEquals(7, ToolCatalog.byCategory(ToolCategory.EDIT_FORM).size)
        assertEquals(7, ToolCatalog.byCategory(ToolCategory.CONVERT).size)
        assertEquals(4, ToolCatalog.byCategory(ToolCategory.IMAGES).size)
        assertEquals(5, ToolCatalog.byCategory(ToolCategory.SECURITY).size)
    }

    @Test
    fun quickShortcutsAreValidAndUnique() {
        assertEquals(8, ToolCatalog.quickShortcuts.size)
        assertTrue(ToolCatalog.quickShortcuts.map { it.id }.distinct().size == 8)
    }

    @Test
    fun proGatingMatchesFreeAndProToolTiers() {
        assertFalse(ToolCatalog.requiresPro(ToolId.MERGE_PDF, ToolOptions()))
        assertFalse(ToolCatalog.requiresPro(ToolId.SIGN_PDF, ToolOptions()))
        assertFalse(ToolCatalog.requiresPro(ToolId.COMPRESS_PDF, ToolOptions(compressPreset = CompressPreset.BALANCED)))
        assertFalse(ToolCatalog.requiresPro(ToolId.COMPRESS_PDF, ToolOptions(compressPreset = CompressPreset.PRINT_HD)))
        assertFalse(ToolCatalog.requiresPro(ToolId.PROTECT_PDF, ToolOptions()))
        assertFalse(ToolCatalog.requiresPro(ToolId.UNLOCK_PDF, ToolOptions()))
        assertFalse(ToolCatalog.requiresPro(ToolId.REPAIR_PDF, ToolOptions()))
        assertTrue(ToolCatalog.requiresPro(ToolId.PDF_TO_WORD, ToolOptions()))
        assertTrue(ToolCatalog.requiresPro(ToolId.PDF_TO_EXCEL, ToolOptions()))
        assertTrue(ToolCatalog.requiresPro(ToolId.EXCEL_TO_PDF, ToolOptions()))
        assertTrue(ToolCatalog.requiresPro(ToolId.REDACT_PDF, ToolOptions()))
        assertTrue(ToolCatalog.requiresPro(ToolId.EDIT_TEXT, ToolOptions()))
        assertTrue(ToolCatalog.requiresPro(ToolId.REPLACE_IMAGE, ToolOptions()))
    }
}
