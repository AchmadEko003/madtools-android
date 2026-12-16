package id.madko.madtools

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.madko.madtools.model.AppLanguage
import id.madko.madtools.model.AppSettings
import id.madko.madtools.ui.navigation.MadToolsNavGraph
import id.madko.madtools.ui.theme.MadToolsTheme
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private var pendingSharedUris by mutableStateOf<List<Uri>>(emptyList())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingIntent(intent)

        val container = (application as MadToolsApplication).container

        setContent {
            val settings by container.settingsRepository.settingsFlow
                .collectAsStateWithLifecycle(initialValue = AppSettings())
            val scope = rememberCoroutineScope()

            MadToolsTheme(themeMode = settings.themeMode) {
                MadToolsNavGraph(
                    container = container,
                    settings = settings,
                    pendingSharedUris = pendingSharedUris,
                    onSharedUrisConsumed = { pendingSharedUris = emptyList() },
                    onLanguageChange = { lang ->
                        scope.launch {
                            container.settingsRepository.setLanguage(lang)
                            applyLocale(lang)
                        }
                    },
                    onThemeChange = { mode ->
                        scope.launch { container.settingsRepository.setThemeMode(mode) }
                    },
                    onRamGuardToggle = { enabled ->
                        scope.launch { container.settingsRepository.setRamGuardEnabled(enabled) }
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun applyLocale(language: AppLanguage) {
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(language.tag))
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        val uris = when (intent.action) {
            Intent.ACTION_VIEW -> listOfNotNull(intent.data)
            Intent.ACTION_SEND -> listOfNotNull(getParcelableUri(intent))
            Intent.ACTION_SEND_MULTIPLE -> getParcelableUriList(intent)
            else -> emptyList()
        }
        if (uris.isNotEmpty()) {
            pendingSharedUris = uris
        }
    }

    @Suppress("DEPRECATION")
    private fun getParcelableUri(intent: Intent): Uri? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            intent.getParcelableExtra(Intent.EXTRA_STREAM)
        }

    @Suppress("DEPRECATION")
    private fun getParcelableUriList(intent: Intent): List<Uri> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
        } else {
            intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM).orEmpty()
        }
}
