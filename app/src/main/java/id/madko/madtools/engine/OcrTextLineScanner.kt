package id.madko.madtools.engine

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlin.math.abs

object OcrTextLineScanner {

    suspend fun scanBitmap(bitmap: Bitmap, pageIndex: Int): List<OcrTextLine> = withContext(Dispatchers.Default) {
        if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return@withContext emptyList()
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            val image = InputImage.fromBitmap(bitmap, 0)
            val result = recognizer.process(image).await()
            val imgW = bitmap.width.toFloat()
            val imgH = bitmap.height.toFloat()
            val lines = mutableListOf<OcrTextLine>()
            var idx = 0
            for (block in result.textBlocks) {
                for (line in block.lines) {
                    val rect = line.boundingBox ?: continue
                    val text = line.text.trim()
                    if (text.isEmpty()) continue
                    val left = (rect.left / imgW).coerceIn(0f, 0.99f)
                    val top = (rect.top / imgH).coerceIn(0f, 0.99f)
                    val width = ((rect.right - rect.left) / imgW).coerceIn(0.01f, 1f - left)
                    val height = ((rect.bottom - rect.top) / imgH).coerceIn(0.01f, 1f - top)
                    val bgColor = sampleBackgroundColor(bitmap, rect)
                    val fgColor = sampleForegroundColor(bitmap, rect, bgColor)
                    lines.add(
                        OcrTextLine(
                            id = "p${pageIndex}_l${idx++}",
                            pageIndex = pageIndex,
                            text = text,
                            box = NormalizedBox(
                                left = left,
                                top = top,
                                width = width,
                                height = height
                            ),
                            bgColorArgb = bgColor,
                            textColorArgb = fgColor
                        )
                    )
                }
            }
            lines
        } finally {
            recognizer.close()
        }
    }

    /**
     * Samples pixels along a thin ring just outside the text bounding box and returns
     * the median RGB color, so colored banners/table cells are matched automatically.
     */
    private fun sampleBackgroundColor(bitmap: Bitmap, rect: Rect): Int {
        val w = bitmap.width
        val h = bitmap.height
        val pad = 3
        val rs = mutableListOf<Int>()
        val gs = mutableListOf<Int>()
        val bs = mutableListOf<Int>()

        fun sample(x: Int, y: Int) {
            val sx = x.coerceIn(0, w - 1)
            val sy = y.coerceIn(0, h - 1)
            val c = bitmap.getPixel(sx, sy)
            rs.add(Color.red(c))
            gs.add(Color.green(c))
            bs.add(Color.blue(c))
        }

        val stepX = ((rect.right - rect.left) / 12).coerceAtLeast(1)
        val yTop = rect.top - pad
        val yBot = rect.bottom + pad
        var x = rect.left
        while (x <= rect.right) {
            sample(x, yTop)
            sample(x, yBot)
            x += stepX
        }
        val stepY = ((rect.bottom - rect.top) / 4).coerceAtLeast(1)
        val xLeft = rect.left - pad
        val xRight = rect.right + pad
        var y = rect.top
        while (y <= rect.bottom) {
            sample(xLeft, y)
            sample(xRight, y)
            y += stepY
        }

        if (rs.isEmpty()) return Color.WHITE
        rs.sort()
        gs.sort()
        bs.sort()
        val mid = rs.size / 2
        return Color.rgb(rs[mid], gs[mid], bs[mid])
    }

    /**
     * Picks the average RGB of pixels inside the bounding box that contrast most
     * strongly with the detected background color.
     */
    private fun sampleForegroundColor(bitmap: Bitmap, rect: Rect, bgColor: Int): Int {
        val w = bitmap.width
        val h = bitmap.height
        val bgR = Color.red(bgColor)
        val bgG = Color.green(bgColor)
        val bgB = Color.blue(bgColor)
        val bgLum = 0.299 * bgR + 0.587 * bgG + 0.114 * bgB

        val stepX = ((rect.right - rect.left) / 24).coerceAtLeast(1)
        val stepY = ((rect.bottom - rect.top) / 10).coerceAtLeast(1)
        var bestDist = 0
        var sumR = 0L
        var sumG = 0L
        var sumB = 0L
        var count = 0

        val candidates = mutableListOf<Int>()
        var y = rect.top.coerceIn(0, h - 1)
        val yEnd = rect.bottom.coerceIn(0, h - 1)
        while (y <= yEnd) {
            var x = rect.left.coerceIn(0, w - 1)
            val xEnd = rect.right.coerceIn(0, w - 1)
            while (x <= xEnd) {
                val c = bitmap.getPixel(x, y)
                val dist = abs(Color.red(c) - bgR) + abs(Color.green(c) - bgG) + abs(Color.blue(c) - bgB)
                if (dist > 70) {
                    candidates.add(c)
                    if (dist > bestDist) bestDist = dist
                }
                x += stepX
            }
            y += stepY
        }

        if (candidates.isEmpty()) {
            return if (bgLum < 128) Color.WHITE else Color.BLACK
        }

        val threshold = (bestDist * 0.65f).toInt()
        for (c in candidates) {
            val dist = abs(Color.red(c) - bgR) + abs(Color.green(c) - bgG) + abs(Color.blue(c) - bgB)
            if (dist >= threshold) {
                sumR += Color.red(c)
                sumG += Color.green(c)
                sumB += Color.blue(c)
                count++
            }
        }
        return if (count > 0) {
            Color.rgb((sumR / count).toInt(), (sumG / count).toInt(), (sumB / count).toInt())
        } else {
            if (bgLum < 128) Color.WHITE else Color.BLACK
        }
    }
}
