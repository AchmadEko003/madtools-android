package id.madko.madtools

import android.app.Application
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import id.madko.madtools.data.BillingRepository
import id.madko.madtools.data.FileRepository
import id.madko.madtools.data.PdfPreviewRepository
import id.madko.madtools.data.SettingsRepository
import id.madko.madtools.engine.ToolProcessor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AppContainer(application: Application) {
    val settingsRepository = SettingsRepository(application)
    val billingRepository = BillingRepository(application)
    val fileRepository = FileRepository(application)
    val previewRepository = PdfPreviewRepository()
    val toolProcessor = ToolProcessor(application, fileRepository)
}

class MadToolsApplication : Application() {
    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        PDFBoxResourceLoader.init(applicationContext)
        container = AppContainer(this)
        appScope.launch {
            container.fileRepository.cleanupStaleWorkCache()
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (::container.isInitialized) {
            container.previewRepository.trimMemory(level)
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        if (::container.isInitialized) {
            container.previewRepository.clearCache()
        }
    }
}
