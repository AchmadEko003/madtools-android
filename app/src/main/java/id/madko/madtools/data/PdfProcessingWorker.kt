package id.madko.madtools.data

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import id.madko.madtools.MadToolsApplication
import id.madko.madtools.R
import id.madko.madtools.engine.ToolOptions
import id.madko.madtools.model.ToolId
import java.io.File

class PdfProcessingWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val toolKey = inputData.getString(KEY_TOOL_ID) ?: return Result.failure()
        val toolId = ToolId.fromRouteKey(toolKey) ?: return Result.failure()
        val filePaths = inputData.getStringArray(KEY_FILE_PATHS)?.map { File(it) }.orEmpty()

        val app = applicationContext as? MadToolsApplication ?: return Result.failure()
        ensureChannel()
        setForeground(createForegroundInfo(0))

        return runCatching {
            val outcome = app.container.toolProcessor.process(
                toolId = toolId,
                files = filePaths,
                options = ToolOptions(),
                onProgress = { progress, _ ->
                    setProgressAsync(workDataOf(KEY_PROGRESS to progress))
                }
            )
            Result.success(
                workDataOf(
                    KEY_OUTPUT_PATH to (outcome.outputFile?.absolutePath ?: ""),
                    KEY_SUMMARY to outcome.summary
                )
            )
        }.getOrElse { error ->
            Result.failure(workDataOf(KEY_ERROR to (error.message ?: "Processing failed")))
        }
    }

    private fun createForegroundInfo(progress: Int): ForegroundInfo {
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(applicationContext.getString(R.string.app_name))
            .setContentText(applicationContext.getString(R.string.ws_processing))
            .setProgress(100, progress, progress == 0)
            .setOngoing(true)
            .build()

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(NOTIFICATION_ID, notification)
        }
    }

    private fun ensureChannel() {
        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "MadTools Local Processing",
                NotificationManager.IMPORTANCE_LOW
            )
            manager.createNotificationChannel(channel)
        }
    }

    companion object {
        const val CHANNEL_ID = "madtools_processing"
        const val NOTIFICATION_ID = 4012
        const val KEY_TOOL_ID = "tool_id"
        const val KEY_FILE_PATHS = "file_paths"
        const val KEY_PROGRESS = "progress"
        const val KEY_OUTPUT_PATH = "output_path"
        const val KEY_SUMMARY = "summary"
        const val KEY_ERROR = "error"
    }
}
