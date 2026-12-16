package id.madko.madtools.ui.screens.workspace

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import id.madko.madtools.data.FileRepository
import id.madko.madtools.data.PdfPreviewRepository
import id.madko.madtools.data.SettingsRepository
import id.madko.madtools.engine.ToolOptions
import id.madko.madtools.engine.ToolProcessor
import id.madko.madtools.model.LocalFileItem
import id.madko.madtools.model.PickedDocument
import id.madko.madtools.model.ToolId
import id.madko.madtools.model.WorkspaceState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.File

class WorkspaceViewModel(
    private val toolId: ToolId,
    private val fileRepository: FileRepository,
    private val settingsRepository: SettingsRepository,
    val previewRepository: PdfPreviewRepository,
    private val toolProcessor: ToolProcessor
) : ViewModel() {

    private val _state = MutableStateFlow<WorkspaceState>(WorkspaceState.Empty)
    val state: StateFlow<WorkspaceState> = _state.asStateFlow()

    private val _options = MutableStateFlow(ToolOptions())
    val options: StateFlow<ToolOptions> = _options.asStateFlow()

    private var currentFiles: List<PickedDocument> = emptyList()

    fun updateOptions(transform: (ToolOptions) -> ToolOptions) {
        _options.value = transform(_options.value)
    }

    fun onUrisPicked(uris: List<Uri>, append: Boolean = false) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val imported = uris.mapNotNull { fileRepository.importUriToCache(it) }
            if (imported.isNotEmpty()) {
                setDocuments(if (append) currentFiles + imported else imported)
            }
        }
    }

    fun onCameraImageCaptured(file: File) {
        viewModelScope.launch {
            val doc = PickedDocument(
                name = file.name,
                mimeType = "image/jpeg",
                sizeBytes = file.length(),
                cachedFile = file,
                pageCount = 0
            )
            setDocuments(currentFiles + doc)
        }
    }

    fun onLocalFilePreloaded(item: LocalFileItem) {
        viewModelScope.launch {
            val doc = fileRepository.importLocalFile(item)
            if (doc != null) {
                setDocuments(listOf(doc))
            }
        }
    }

    fun setDocuments(docs: List<PickedDocument>) {
        currentFiles = docs
        if (docs.isEmpty()) {
            _state.value = WorkspaceState.Empty
            return
        }
        viewModelScope.launch {
            val settings = settingsRepository.settingsFlow.first()
            val totalMb = docs.sumOf { it.sizeBytes } / (1024L * 1024L)
            val warnRam = settings.ramGuardEnabled && totalMb >= settings.ramGuardThresholdMb

            val firstPdfPages = docs.firstOrNull()?.pageCount ?: 0
            if (firstPdfPages > 0 && _options.value.pageOrder.isEmpty()) {
                _options.value = _options.value.copy(
                    pageOrder = (0 until firstPdfPages).toList()
                )
            }

            if (toolId == ToolId.FILL_FORM) {
                val firstFile = docs.firstOrNull()?.cachedFile
                if (firstFile != null) {
                    val existing = runCatching { toolProcessor.editForm.readFormFields(firstFile) }
                        .getOrDefault(emptyMap())
                    if (existing.isNotEmpty()) {
                        _options.value = _options.value.copy(formFieldValues = existing)
                    }
                }
            }

            _state.value = WorkspaceState.Ready(
                files = docs,
                showRamGuardWarning = warnRam
            )
        }
    }

    fun processNow() {
        val docs = currentFiles
        if (docs.isEmpty() && toolId != ToolId.WEB_TO_PDF && toolId != ToolId.HTML_TO_MD) return

        viewModelScope.launch {
            _state.value = WorkspaceState.Processing(0.15f, "Processing locally...")
            runCatching {
                toolProcessor.process(
                    toolId = toolId,
                    files = docs.map { it.cachedFile },
                    options = _options.value,
                    onProgress = { pct, msg ->
                        _state.value = WorkspaceState.Processing(pct / 100f, msg)
                    }
                )
            }.onSuccess { outcome ->
                _state.value = WorkspaceState.Success(
                    outputFile = outcome.outputFile,
                    outputFileName = outcome.outputFileName,
                    outputSizeBytes = outcome.outputFile?.length() ?: 0L,
                    summary = outcome.summary,
                    markdownText = outcome.markdownText,
                    diffText = outcome.diffText
                )
            }.onFailure { err ->
                _state.value = WorkspaceState.Error(
                    message = err.localizedMessage ?: "Failed to process file"
                )
            }
        }
    }

    fun resetToReady() {
        if (currentFiles.isNotEmpty()) {
            _state.value = WorkspaceState.Ready(currentFiles)
        } else {
            _state.value = WorkspaceState.Empty
        }
    }
}
