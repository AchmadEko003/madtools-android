package id.madko.madtools

import id.madko.madtools.model.ToolCatalog
import id.madko.madtools.model.ToolCategory
import id.madko.madtools.model.ToolId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolCatalogTest {

    @Test
    fun catalogHasAll38ToolsWithExactCategoryCounts() {
        assertEquals(38, ToolCatalog.allTools.size)
        assertEquals(38, ToolId.entries.size)
        assertEquals(38, ToolCatalog.byId.size)

        assertEquals(8, ToolCatalog.byCategory(ToolCategory.ORGANIZE).size)
        assertEquals(7, ToolCatalog.byCategory(ToolCategory.EDIT_FORM).size)
        assertEquals(7, ToolCatalog.byCategory(ToolCategory.CONVERT).size)
        assertEquals(4, ToolCatalog.byCategory(ToolCategory.IMAGES).size)
        assertEquals(5, ToolCatalog.byCategory(ToolCategory.SECURITY).size)
        assertEquals(7, ToolCatalog.byCategory(ToolCategory.MARKDOWN).size)
    }

    @Test
    fun quickShortcutsAreValidAndUnique() {
        assertEquals(4, ToolCatalog.quickShortcuts.size)
        assertTrue(ToolCatalog.quickShortcuts.map { it.id }.distinct().size == 4)
    }
}
