package id.madko.madtools.data

import android.content.ComponentName
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import id.madko.madtools.model.LocalFileItem
import id.madko.madtools.model.PickedDocument
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

class FileRepository(private val context: Context) {

    private val workCacheDir: File by lazy {
        File(context.cacheDir, "madtools_work").apply { mkdirs() }
    }

    private val appFallbackOutputDir: File by lazy {
        File(context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS) ?: context.filesDir, "MadTools")
            .apply { mkdirs() }
    }

    private val _savedFiles = MutableStateFlow<List<LocalFileItem>>(emptyList())
    val savedFiles: StateFlow<List<LocalFileItem>> = _savedFiles.asStateFlow()

    suspend fun refreshSavedFiles() = withContext(Dispatchers.IO) {
        val items = mutableListOf<LocalFileItem>()
        val publicDir = getPublicMadToolsDir()
        val seenNames = HashSet<String>()

        if (publicDir.exists() && publicDir.canRead()) {
            publicDir.listFiles()?.forEach { file ->
                if (file.isFile && !file.name.startsWith(".")) {
                    seenNames.add(file.name)
                    items.add(file.toLocalFileItem())
                }
            }
        }

        if (appFallbackOutputDir.exists()) {
            appFallbackOutputDir.listFiles()?.forEach { file ->
                if (file.isFile && !file.name.startsWith(".") && seenNames.add(file.name)) {
                    items.add(file.toLocalFileItem())
                }
            }
        }

        // Also query MediaStore on Android 10+ so files written via MediaStore are always visible
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                val projection = arrayOf(
                    MediaStore.Files.FileColumns._ID,
                    MediaStore.Files.FileColumns.DISPLAY_NAME,
                    MediaStore.Files.FileColumns.SIZE,
                    MediaStore.Files.FileColumns.DATE_MODIFIED,
                    MediaStore.Files.FileColumns.MIME_TYPE,
                    MediaStore.Files.FileColumns.RELATIVE_PATH
                )
                val selection = "${MediaStore.Files.FileColumns.RELATIVE_PATH} LIKE ?"
                val selectionArgs = arrayOf("%Documents/MadTools%")
                context.contentResolver.query(
                    MediaStore.Files.getContentUri("external"),
                    projection,
                    selection,
                    selectionArgs,
                    "${MediaStore.Files.FileColumns.DATE_MODIFIED} DESC"
                )?.use { cursor ->
                    val idIdx = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID)
                    val nameIdx = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.SIZE)
                    val modIdx = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DATE_MODIFIED)
                    val mimeIdx = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.MIME_TYPE)

                    while (cursor.moveToNext()) {
                        val name = cursor.getString(nameIdx) ?: continue
                        if (seenNames.add(name)) {
                            val id = cursor.getLong(idIdx)
                            val uri = Uri.withAppendedPath(MediaStore.Files.getContentUri("external"), id.toString())
                            items.add(
                                LocalFileItem(
                                    id = "ms_$id",
                                    name = name,
                                    sizeBytes = cursor.getLong(sizeIdx),
                                    lastModifiedMillis = cursor.getLong(modIdx) * 1000L,
                                    mimeType = cursor.getString(mimeIdx) ?: guessMimeType(name),
                                    file = null,
                                    contentUri = uri
                                )
                            )
                        }
                    }
                }
            }
        }

        _savedFiles.value = items.sortedByDescending { it.lastModifiedMillis }
    }

    suspend fun deleteSavedFile(item: LocalFileItem): Boolean = withContext(Dispatchers.IO) {
        val deleted = deleteSingleSavedFile(item)
        refreshSavedFiles()
        deleted
    }

    suspend fun deleteSavedFiles(items: List<LocalFileItem>): Int = withContext(Dispatchers.IO) {
        var count = 0
        for (item in items) {
            if (deleteSingleSavedFile(item)) count++
        }
        refreshSavedFiles()
        count
    }

    private fun deleteSingleSavedFile(item: LocalFileItem): Boolean {
        var deleted = false
        item.contentUri?.let { uri ->
            val rows = runCatching { context.contentResolver.delete(uri, null, null) }.getOrDefault(0)
            if (rows > 0) deleted = true
        }
        item.file?.let { f ->
            if (f.exists() && f.delete()) deleted = true
        }
        if (!deleted) {
            val publicCandidate = File(getPublicMadToolsDir(), item.name)
            if (publicCandidate.exists() && publicCandidate.delete()) deleted = true
            val fallbackCandidate = File(appFallbackOutputDir, item.name)
            if (fallbackCandidate.exists() && fallbackCandidate.delete()) deleted = true
        }
        return deleted
    }

    suspend fun importUriToCache(uri: Uri): PickedDocument? = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            val displayName = sanitizeFileName(queryDisplayName(uri) ?: "document_${System.currentTimeMillis()}")
            val mimeType = resolver.getType(uri) ?: guessMimeType(displayName)
            val cacheName = sanitizeFileName(displayName, maxLength = 100)
            val destFile = File(workCacheDir, "${System.currentTimeMillis()}_$cacheName")

            resolver.openInputStream(uri)?.use { input ->
                FileOutputStream(destFile).use { output ->
                    input.copyTo(output)
                }
            } ?: return@withContext null

            val pageCount = if (mimeType == "application/pdf" || displayName.endsWith(".pdf", true)) {
                countPdfPages(destFile)
            } else {
                0
            }

            PickedDocument(
                name = displayName,
                mimeType = mimeType,
                sizeBytes = destFile.length(),
                cachedFile = destFile,
                pageCount = pageCount
            )
        }.getOrNull()
    }

    suspend fun importLocalFile(item: LocalFileItem): PickedDocument? = withContext(Dispatchers.IO) {
        val file = item.file
        if (file != null && file.exists()) {
            val cacheName = sanitizeFileName(file.name, maxLength = 100)
            val destFile = File(workCacheDir, "${System.currentTimeMillis()}_$cacheName")
            file.copyTo(destFile, overwrite = true)
            val pageCount = if (item.mimeType == "application/pdf" || file.name.endsWith(".pdf", true)) {
                countPdfPages(destFile)
            } else {
                0
            }
            return@withContext PickedDocument(
                name = item.name,
                mimeType = item.mimeType,
                sizeBytes = destFile.length(),
                cachedFile = destFile,
                pageCount = pageCount
            )
        }
        item.contentUri?.let { importUriToCache(it) }
    }

    fun createTempFile(prefix: String, suffix: String): File =
        File(workCacheDir, "${prefix}_${System.currentTimeMillis()}$suffix")

    suspend fun cleanupStaleWorkCache(maxAgeMs: Long = 60L * 60L * 1000L) = withContext(Dispatchers.IO) {
        val cutoff = System.currentTimeMillis() - maxAgeMs
        workCacheDir.listFiles()?.forEach { file ->
            if (file.isFile && file.lastModified() < cutoff) {
                runCatching { file.delete() }
            }
        }
    }

    suspend fun saveToDocumentsMadTools(
        sourceFile: File,
        desiredFileName: String,
        mimeType: String
    ): File = withContext(Dispatchers.IO) {
        val cleanName = ensureUniqueName(sanitizeFileName(desiredFileName))

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, cleanName)
                put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_DOCUMENTS}/MadTools")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val collection = MediaStore.Files.getContentUri("external")
            val insertedUri = runCatching { context.contentResolver.insert(collection, values) }.getOrNull()
            if (insertedUri != null) {
                val copied = runCatching {
                    context.contentResolver.openOutputStream(insertedUri)?.use { out ->
                        FileInputStream(sourceFile).use { input -> input.copyTo(out) }
                    }
                    values.clear()
                    values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                    context.contentResolver.update(insertedUri, values, null, null)
                    true
                }.getOrDefault(false)

                if (copied) {
                    // Also keep an accessible copy in appFallbackOutputDir so FileProvider & PdfRenderer always work
                    val localCopy = File(appFallbackOutputDir, cleanName)
                    sourceFile.copyTo(localCopy, overwrite = true)
                    refreshSavedFiles()
                    return@withContext localCopy
                }
            }
        }

        val targetDir = getPublicMadToolsDir().let { dir ->
            if ((dir.exists() || dir.mkdirs()) && dir.canWrite()) dir else appFallbackOutputDir
        }
        val destFile = File(targetDir, cleanName)
        sourceFile.copyTo(destFile, overwrite = true)
        refreshSavedFiles()
        destFile
    }

    fun getShareUri(file: File): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)

    fun buildOpenIntent(item: LocalFileItem): Intent? {
        val uri = item.file?.let { getShareUri(it) } ?: item.contentUri ?: return null
        return buildExternalOpenIntent(uri, item.mimeType)
    }

    fun buildOpenFileIntent(file: File, mimeType: String = guessMimeType(file.name)): Intent {
        val uri = getShareUri(file)
        return buildExternalOpenIntent(uri, mimeType)
    }

    private fun buildExternalOpenIntent(uri: Uri, mimeType: String): Intent {
        val baseIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val externalHandlers = context.packageManager
            .queryIntentActivities(baseIntent, PackageManager.MATCH_DEFAULT_ONLY)
            .filter { it.activityInfo.packageName != context.packageName }

        if (externalHandlers.size == 1) {
            return baseIntent.setPackage(externalHandlers.first().activityInfo.packageName)
        }
        return Intent.createChooser(baseIntent, null).apply {
            putExtra(
                Intent.EXTRA_EXCLUDE_COMPONENTS,
                arrayOf(ComponentName(context.packageName, "${context.packageName}.MainActivity"))
            )
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun buildShareIntent(file: File, mimeType: String = guessMimeType(file.name)): Intent {
        val uri = getShareUri(file)
        return Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun buildShareIntent(item: LocalFileItem): Intent? {
        val uri = item.file?.let { getShareUri(it) } ?: item.contentUri ?: return null
        return Intent(Intent.ACTION_SEND).apply {
            type = item.mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun countPdfPages(file: File): Int = runCatching {
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                renderer.pageCount
            }
        }
    }.getOrDefault(0)

    private fun getPublicMadToolsDir(): File =
        File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS), "MadTools")

    private fun ensureUniqueName(name: String): String {
        val capped = sanitizeFileName(name, maxLength = 140)
        val publicFile = File(getPublicMadToolsDir(), capped)
        val fallbackFile = File(appFallbackOutputDir, capped)
        if (!publicFile.exists() && !fallbackFile.exists()) return capped
        val dot = capped.lastIndexOf('.')
        val base = if (dot > 0) capped.substring(0, dot) else capped
        val ext = if (dot > 0) capped.substring(dot) else ""
        val suffix = "_${System.currentTimeMillis() % 10000}"
        val maxBase = (140 - suffix.length - ext.length).coerceAtLeast(1)
        return "${base.take(maxBase)}$suffix$ext"
    }

    private fun queryDisplayName(uri: Uri): String? {
        if (uri.scheme == "file") return uri.lastPathSegment
        return context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }

    private fun File.toLocalFileItem(): LocalFileItem = LocalFileItem(
        id = absolutePath,
        name = name,
        sizeBytes = length(),
        lastModifiedMillis = lastModified(),
        mimeType = guessMimeType(name),
        file = this,
        contentUri = null
    )

    companion object {
        fun sanitizeFileName(raw: String, maxLength: Int = 140): String {
            val cleaned = raw.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "document.pdf" }
            if (cleaned.length <= maxLength) return cleaned
            val dot = cleaned.lastIndexOf('.')
            return if (dot > 0 && dot < cleaned.length - 1) {
                val ext = cleaned.substring(dot).take(16)
                val maxBase = (maxLength - ext.length).coerceAtLeast(1)
                cleaned.substring(0, dot).take(maxBase) + ext
            } else {
                cleaned.take(maxLength)
            }
        }

        fun guessMimeType(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
            "pdf" -> "application/pdf"
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            "webp" -> "image/webp"
            "zip" -> "application/zip"
            "md", "markdown" -> "text/markdown"
            "txt" -> "text/plain"
            "html", "htm" -> "text/html"
            "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
            "epub" -> "application/epub+zip"
            else -> "application/octet-stream"
        }

        fun formatFileSize(bytes: Long): String {
            if (bytes < 1024) return "$bytes B"
            val kb = bytes / 1024.0
            if (kb < 1024) return String.format("%.1f KB", kb)
            val mb = kb / 1024.0
            return String.format("%.2f MB", mb)
        }
    }
}
