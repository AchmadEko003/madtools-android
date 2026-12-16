package id.madko.madtools.model

import java.io.File

sealed interface WorkspaceState {
    data object Empty : WorkspaceState
    data class Ready(
        val files: List<PickedDocument>,
        val showRamGuardWarning: Boolean = false
    ) : WorkspaceState

    data class Processing(
        val progress: Float = 0f,
        val statusMessage: String = ""
    ) : WorkspaceState

    data class Success(
        val outputFile: File?,
        val outputFileName: String,
        val outputSizeBytes: Long,
        val summary: String,
        val markdownText: String? = null,
        val diffText: String? = null
    ) : WorkspaceState

    data class Error(
        val message: String,
        val recoverable: Boolean = true
    ) : WorkspaceState
}
