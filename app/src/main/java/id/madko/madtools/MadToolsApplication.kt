package id.madko.madtools

import android.app.Application
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import id.madko.madtools.data.BillingRepository
import id.madko.madtools.data.FileRepository
import id.madko.madtools.data.PdfPreviewRepository
import id.madko.madtools.data.SettingsRepository
import id.madko.madtools.engine.ToolProcessor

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

    override fun onCreate() {
        super.onCreate()
        PDFBoxResourceLoader.init(applicationContext)
        container = AppContainer(this)
    }
}
