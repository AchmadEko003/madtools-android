package id.madko.madtools.model

import android.net.Uri
import java.io.File

data class LocalFileItem(
    val id: String,
    val name: String,
    val sizeBytes: Long,
    val lastModifiedMillis: Long,
    val mimeType: String,
    val file: File? = null,
    val contentUri: Uri? = null,
    val toolUsed: String? = null
)

data class PickedDocument(
    val name: String,
    val mimeType: String,
    val sizeBytes: Long,
    val cachedFile: File,
    val pageCount: Int = 0
)
