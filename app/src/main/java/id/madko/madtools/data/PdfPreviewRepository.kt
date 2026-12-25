package id.madko.madtools.data

import android.content.ComponentCallbacks2
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.LruCache
import id.madko.madtools.model.LocalFileItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

class PdfPreviewRepository {

    private val rendererLock = Any()
    private var openPdfPath: String? = null
    private var openPdfLastMod: Long = 0L
    private var openPfd: ParcelFileDescriptor? = null
    private var openRenderer: PdfRenderer? = null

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
        targetWidthPx: Int = 360,
        cropWhitespace: Boolean = true,
        rotationDegrees: Float = 0f
    ): Bitmap? {
        val normalizedRotation = (((rotationDegrees % 360f) + 360f) % 360f).roundToInt()
        val lastMod = pdfFile.lastModified()
        val baseKey = "${pdfFile.absolutePath}_${lastMod}_${pageIndex}_${targetWidthPx}_$cropWhitespace"
        val rotatedKey = if (normalizedRotation == 0) baseKey else "${baseKey}_rot$normalizedRotation"

        memoryCache.get(rotatedKey)?.let { cached ->
            if (!cached.isRecycled) return cached
        }

        val baseBitmap = memoryCache.get(baseKey)?.takeIf { !it.isRecycled }
            ?: withContext(Dispatchers.IO) {
                synchronized(rendererLock) {
                    memoryCache.get(baseKey)?.let { cached ->
                        if (!cached.isRecycled) return@synchronized cached
                    }

                    runCatching {
                        val renderer = getOrOpenRendererLocked(pdfFile, lastMod) ?: return@runCatching null
                        if (pageIndex < 0 || pageIndex >= renderer.pageCount) return@runCatching null
                        renderer.openPage(pageIndex).use { page ->
                            val aspect = page.height.toFloat() / max(1, page.width).toFloat()
                            val width = targetWidthPx.coerceIn(120, 1440)
                            val height = max(1, (width * aspect).roundToInt())
                            val rawBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                            rawBitmap.eraseColor(Color.WHITE)
                            page.render(rawBitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            val finalBitmap = if (cropWhitespace) {
                                trimWhiteMargins(rawBitmap)
                            } else {
                                rawBitmap
                            }
                            memoryCache.put(baseKey, finalBitmap)
                            finalBitmap
                        }
                    }.getOrElse {
                        closeOpenRendererLocked()
                        null
                    }
                }
            } ?: return null

        if (normalizedRotation == 0) return baseBitmap

        return withContext(Dispatchers.Default) {
            memoryCache.get(rotatedKey)?.let { cached ->
                if (!cached.isRecycled) return@withContext cached
            }
            if (baseBitmap.isRecycled) return@withContext null
            val matrix = Matrix().apply { postRotate(normalizedRotation.toFloat()) }
            val rotated = runCatching {
                Bitmap.createBitmap(baseBitmap, 0, 0, baseBitmap.width, baseBitmap.height, matrix, true)
            }.getOrNull() ?: return@withContext baseBitmap
            memoryCache.put(rotatedKey, rotated)
            rotated
        }
    }

    private fun getOrOpenRendererLocked(pdfFile: File, lastMod: Long): PdfRenderer? {
        val path = pdfFile.absolutePath
        if (openRenderer != null && openPdfPath == path && openPdfLastMod == lastMod) {
            return openRenderer
        }
        closeOpenRendererLocked()
        val pfd = ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY)
        return try {
            val renderer = PdfRenderer(pfd)
            openPdfPath = path
            openPdfLastMod = lastMod
            openPfd = pfd
            openRenderer = renderer
            renderer
        } catch (e: Exception) {
            runCatching { pfd.close() }
            throw e
        }
    }

    private fun closeOpenRendererLocked() {
        runCatching { openRenderer?.close() }
        runCatching { openPfd?.close() }
        openRenderer = null
        openPfd = null
        openPdfPath = null
        openPdfLastMod = 0L
    }

    private fun trimWhiteMargins(src: Bitmap): Bitmap {
        val w = src.width
        val h = src.height
        val rowBuf = IntArray(w)

        var minX = w
        var minY = h
        var maxX = -1
        var maxY = -1

        for (y in 0 until h step 2) {
            src.getPixels(rowBuf, 0, w, 0, y, w, 1)
            for (x in 0 until w step 2) {
                val c = rowBuf[x]
                val r = Color.red(c)
                val g = Color.green(c)
                val b = Color.blue(c)
                if (r < 245 || g < 245 || b < 245) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }

        if (maxX <= minX || maxY <= minY) return src

        val padX = max(4, (w * 0.02f).roundToInt())
        val padY = max(4, (h * 0.02f).roundToInt())
        val left = max(0, minX - padX)
        val top = max(0, minY - padY)
        val right = min(w, maxX + padX)
        val bottom = min(h, maxY + padY)
        val cropW = right - left
        val cropH = bottom - top

        if (cropW < 20 || cropH < 20 || (cropW == w && cropH == h)) return src

        val cropped = Bitmap.createBitmap(src, left, top, cropW, cropH)
        if (cropped !== src) src.recycle()
        return cropped
    }

    suspend fun renderLocalItemThumbnail(
        context: Context,
        item: LocalFileItem,
        targetWidthPx: Int = 360
    ): Bitmap? = withContext(Dispatchers.IO) {
        val isPdf = item.mimeType.equals("application/pdf", ignoreCase = true) ||
            item.name.endsWith(".pdf", ignoreCase = true)
        val isImage = item.mimeType.startsWith("image/", ignoreCase = true) ||
            item.name.endsWith(".png", ignoreCase = true) ||
            item.name.endsWith(".jpg", ignoreCase = true) ||
            item.name.endsWith(".jpeg", ignoreCase = true) ||
            item.name.endsWith(".webp", ignoreCase = true)

        if (!isPdf && !isImage) return@withContext null

        val key = "item_${item.id}_${item.lastModifiedMillis}_$targetWidthPx"
        memoryCache.get(key)?.let { cached ->
            if (!cached.isRecycled) return@withContext cached
        }

        synchronized(rendererLock) {
            memoryCache.get(key)?.let { cached ->
                if (!cached.isRecycled) return@synchronized cached
            }

            val bmp = if (isPdf) {
                runCatching {
                    val pfd = item.file?.let {
                        ParcelFileDescriptor.open(it, ParcelFileDescriptor.MODE_READ_ONLY)
                    } ?: item.contentUri?.let { uri ->
                        context.contentResolver.openFileDescriptor(uri, "r")
                    } ?: return@runCatching null

                    pfd.use { fd ->
                        PdfRenderer(fd).use { renderer ->
                            if (renderer.pageCount <= 0) return@use null
                            renderer.openPage(0).use { page ->
                                val aspect = page.height.toFloat() / max(1, page.width).toFloat()
                                val width = targetWidthPx.coerceIn(120, 720)
                                val height = max(1, (width * aspect).roundToInt())
                                val raw = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                                raw.eraseColor(Color.WHITE)
                                page.render(raw, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                trimWhiteMargins(raw)
                            }
                        }
                    }
                }.getOrNull()
            } else {
                decodeSampledItemImage(context, item, targetWidthPx.coerceIn(120, 720))
            }

            if (bmp != null && !bmp.isRecycled) {
                memoryCache.put(key, bmp)
            }
            bmp
        }
    }

    private fun decodeSampledItemImage(
        context: Context,
        item: LocalFileItem,
        targetWidthPx: Int
    ): Bitmap? = runCatching {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val openedBounds = item.file?.let { f ->
            BitmapFactory.decodeFile(f.absolutePath, boundsOpts)
            true
        } ?: item.contentUri?.let { uri ->
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, boundsOpts)
            }
            true
        } ?: false
        if (!openedBounds || boundsOpts.outWidth <= 0) return@runCatching null

        var sample = 1
        while (boundsOpts.outWidth / sample > targetWidthPx * 2) {
            sample *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
        item.file?.let { f ->
            BitmapFactory.decodeFile(f.absolutePath, decodeOpts)
        } ?: item.contentUri?.let { uri ->
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            }
        }
    }.getOrNull()

    fun trimMemory(level: Int) {
        @Suppress("DEPRECATION")
        when {
            level >= ComponentCallbacks2.TRIM_MEMORY_MODERATE ||
                level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN -> clearCache()
            level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ->
                memoryCache.trimToSize(memoryCache.maxSize() / 2)
        }
    }

    fun clearCache() {
        memoryCache.evictAll()
        synchronized(rendererLock) {
            closeOpenRendererLocked()
        }
    }
}
