package id.madko.madtools.data

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

class PdfPreviewRepository {

    private val renderMutex = Mutex()

    private val memoryCache: LruCache<String, Bitmap> by lazy {
        val maxKb = (Runtime.getRuntime().maxMemory() / 1024L).toInt()
        // Cap cache at ~15% of available heap to prevent OOM
        val cacheSizeKb = max(4096, (maxKb * 0.15f).roundToInt())
        object : LruCache<String, Bitmap>(cacheSizeKb) {
            override fun sizeOf(key: String, bitmap: Bitmap): Int = bitmap.byteCount / 1024
        }
    }

    suspend fun renderPage(
        pdfFile: File,
        pageIndex: Int,
        targetWidthPx: Int = 360
    ): Bitmap? = withContext(Dispatchers.IO) {
        val key = "${pdfFile.absolutePath}_${pdfFile.lastModified()}_${pageIndex}_$targetWidthPx"
        memoryCache.get(key)?.let { cached ->
            if (!cached.isRecycled) return@withContext cached
        }

        renderMutex.withLock {
            memoryCache.get(key)?.let { cached ->
                if (!cached.isRecycled) return@withLock cached
            }

            runCatching {
                ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        if (pageIndex < 0 || pageIndex >= renderer.pageCount) return@use null
                        renderer.openPage(pageIndex).use { page ->
                            val aspect = page.height.toFloat() / max(1, page.width).toFloat()
                            val width = targetWidthPx.coerceIn(120, 1440)
                            val height = max(1, (width * aspect).roundToInt())
                            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                            bitmap.eraseColor(Color.WHITE)
                            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            memoryCache.put(key, bitmap)
                            bitmap
                        }
                    }
                }
            }.getOrNull()
        }
    }

    fun clearCache() {
        memoryCache.evictAll()
    }
}
