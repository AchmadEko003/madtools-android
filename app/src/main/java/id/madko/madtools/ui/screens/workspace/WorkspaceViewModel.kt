package id.madko.madtools.ui.screens.workspace

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import id.madko.madtools.data.BillingRepository
import id.madko.madtools.data.FileRepository
import id.madko.madtools.data.PdfPreviewRepository
import id.madko.madtools.data.SettingsRepository
import id.madko.madtools.engine.ToolOptions
import id.madko.madtools.engine.ToolProcessor
import id.madko.madtools.model.LocalFileItem
import id.madko.madtools.model.PickedDocument
import id.madko.madtools.model.ToolCatalog
import id.madko.madtools.model.ToolId
import id.madko.madtools.model.WorkspaceState
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.File

class WorkspaceViewModel(
    private val toolId: ToolId,
    private val fileRepository: FileRepository,
    private val settingsRepository: SettingsRepository,
    private val billingRepository: BillingRepository,
    val previewRepository: PdfPreviewRepository,
    private val toolProcessor: ToolProcessor
) : ViewModel() {

    private val _state = MutableStateFlow<WorkspaceState>(WorkspaceState.Empty)
    val state: StateFlow<WorkspaceState> = _state.asStateFlow()

    private val _proRequiredEvent = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val proRequiredEvent: SharedFlow<Unit> = _proRequiredEvent.asSharedFlow()

    private val _options = MutableStateFlow(ToolOptions())
    val options: StateFlow<ToolOptions> = _options.asStateFlow()

    private val _canUndo = MutableStateFlow(false)
    val canUndo: StateFlow<Boolean> = _canUndo.asStateFlow()

    private val optionsHistory = mutableListOf<ToolOptions>()
    private var currentFiles: List<PickedDocument> = emptyList()

    fun updateOptions(
        recordHistory: Boolean = true,
        transform: (ToolOptions) -> ToolOptions
    ) {
        val prev = _options.value
        val next = transform(prev)
        if (next != prev) {
            if (recordHistory) {
                optionsHistory.add(prev)
                if (optionsHistory.size > 25) {
                    optionsHistory.removeAt(0)
                }
                _canUndo.value = true
            }
            _options.value = next
        }
    }

    fun commitHistorySnapshot(previous: ToolOptions) {
        if (_options.value != previous) {
            optionsHistory.add(previous)
            if (optionsHistory.size > 25) {
                optionsHistory.removeAt(0)
            }
            _canUndo.value = true
        }
    }

    fun undo() {
        val last = optionsHistory.removeLastOrNull() ?: return
        _options.value = last
        _canUndo.value = optionsHistory.isNotEmpty()
    }

    fun resetOptions() {
        val firstPdfPages = currentFiles.firstOrNull()?.pageCount ?: 0
        val defaultOrder = if (firstPdfPages > 0) (0 until firstPdfPages).toList() else emptyList()
        val prev = _options.value
        val reset = ToolOptions(pageOrder = defaultOrder)
        if (prev != reset) {
            optionsHistory.add(prev)
            _canUndo.value = true
            _options.value = reset
        }
    }

    fun clearFiles() {
        currentFiles = emptyList()
        optionsHistory.clear()
        _canUndo.value = false
        _options.value = ToolOptions()
        _state.value = WorkspaceState.Empty
    }

    fun removeFileAt(index: Int) {
        if (index !in currentFiles.indices) return
        val updated = currentFiles.toMutableList().apply { removeAt(index) }
        if (updated.isEmpty()) {
            clearFiles()
        } else {
            setDocuments(updated)
        }
    }

    fun setFileOrder(orderedFiles: List<PickedDocument>) {
        if (orderedFiles.size == currentFiles.size) {
            setDocuments(orderedFiles)
        }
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
            clearFiles()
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
                    val existing = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        runCatching { toolProcessor.editForm.readFormFields(firstFile) }
                            .getOrDefault(emptyMap())
                    }
                    if (existing.isNotEmpty()) {
                        _options.value = _options.value.copy(formFieldValues = existing)
                    }
                }
            }

            if (toolId == ToolId.EDIT_METADATA) {
                val firstFile = docs.firstOrNull()?.cachedFile
                if (firstFile != null) {
                    val meta = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        runCatching { toolProcessor.editForm.readMetadata(firstFile) }.getOrNull()
                    }
                    if (meta != null) {
                        _options.value = _options.value.copy(
                            metaTitle = meta.title,
                            metaAuthor = meta.author,
                            metaSubject = meta.subject,
                            metaKeywords = meta.keywords,
                            metaCreator = meta.creator,
                            metaProducer = meta.producer
                        )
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
        if (docs.isEmpty() && toolId != ToolId.WEB_TO_PDF) return

        viewModelScope.launch {
            val requiresPro = ToolCatalog.requiresPro(toolId, _options.value)
            if (!billingRepository.hasProAccess(requiresPro)) {
                _proRequiredEvent.tryEmit(Unit)
                return@launch
            }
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

    override fun onCleared() {
        optionsHistory.clear()
        currentFiles = emptyList()
        super.onCleared()
    }

    companion object {
        fun factory(
            toolId: ToolId,
            fileRepository: FileRepository,
            settingsRepository: SettingsRepository,
            billingRepository: BillingRepository,
            previewRepository: PdfPreviewRepository,
            toolProcessor: ToolProcessor
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return WorkspaceViewModel(
                    toolId = toolId,
                    fileRepository = fileRepository,
                    settingsRepository = settingsRepository,
                    billingRepository = billingRepository,
                    previewRepository = previewRepository,
                    toolProcessor = toolProcessor
                ) as T
            }
        }
    }
}
