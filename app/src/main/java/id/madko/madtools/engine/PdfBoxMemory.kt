package id.madko.madtools.engine

import com.tom_roush.pdfbox.io.MemoryUsageSetting

/**
 * Keeps PDFs up to 16 MB in memory for speed and spills larger documents to temp files
 * to prevent OutOfMemoryError on mobile devices.
 */
internal fun pdfMemorySetting(): MemoryUsageSetting =
    MemoryUsageSetting.setupMixed(16L * 1024L * 1024L)
