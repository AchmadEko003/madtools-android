package id.madko.madtools.model

enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK
}

enum class AppLanguage(val tag: String, val displayName: String) {
    INDONESIAN("id", "Indonesia"),
    ENGLISH("en", "English")
}

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val language: AppLanguage = AppLanguage.INDONESIAN,
    val ramGuardEnabled: Boolean = true,
    val ramGuardThresholdMb: Int = 50
)
