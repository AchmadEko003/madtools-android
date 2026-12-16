package id.madko.madtools.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import id.madko.madtools.data.PdfPreviewRepository
import java.io.File

@Composable
fun PdfPageThumbnail(
    pdfFile: File,
    pageIndex: Int,
    previewRepository: PdfPreviewRepository,
    modifier: Modifier = Modifier,
    rotationDegrees: Float = 0f,
    targetWidthPx: Int = 360,
    cropWhitespace: Boolean = true
) {
    var bitmap by remember(pdfFile.absolutePath, pageIndex, targetWidthPx, cropWhitespace) {
        mutableStateOf<Bitmap?>(null)
    }
    var loaded by remember(pdfFile.absolutePath, pageIndex, targetWidthPx, cropWhitespace) {
        mutableStateOf(false)
    }

    LaunchedEffect(pdfFile.absolutePath, pageIndex, targetWidthPx, cropWhitespace) {
        loaded = false
        bitmap = previewRepository.renderPage(pdfFile, pageIndex, targetWidthPx, cropWhitespace)
        loaded = true
    }

    val current = bitmap
    val aspect = if (current != null && !current.isRecycled && current.height > 0) {
        current.width.toFloat() / current.height.toFloat()
    } else {
        0.72f
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(aspect)
            .background(Color.White),
        contentAlignment = Alignment.Center
    ) {
        if (current != null && !current.isRecycled) {
            Image(
                bitmap = current.asImageBitmap(),
                contentDescription = "Page ${pageIndex + 1}",
                contentScale = ContentScale.FillWidth,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { rotationZ = rotationDegrees }
            )
        } else if (!loaded) {
            CircularProgressIndicator(
                modifier = Modifier.size(22.dp),
                strokeWidth = 2.dp
            )
        } else {
            Text(
                text = "P.${pageIndex + 1}",
                style = MaterialTheme.typography.labelMedium,
                color = Color.Gray
            )
        }
    }
}
