package app.tidyfox.settings

import android.content.Context
import androidx.core.content.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

data class Settings(
    /** Ask in a notification how long a new download is needed. */
    val askAboutNew: Boolean = true,
    /** Say in a notification when a file reaches the day the user set. */
    val remindDue: Boolean = true,
    val wallpaperColors: Boolean = false,
)

/** What the user chose on the settings screen, kept on the phone. */
@Singleton
class AppSettings @Inject constructor(@ApplicationContext context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val _current = MutableStateFlow(read())
    val current: StateFlow<Settings> = _current.asStateFlow()

    fun update(settings: Settings) {
        prefs.edit {
            putBoolean(KEY_NEW, settings.askAboutNew)
            putBoolean(KEY_DUE, settings.remindDue)
            putBoolean(KEY_WALLPAPER, settings.wallpaperColors)
        }
        _current.value = settings
    }

    private fun read(): Settings {
        val default = Settings()
        return Settings(
            askAboutNew = prefs.getBoolean(KEY_NEW, default.askAboutNew),
            remindDue = prefs.getBoolean(KEY_DUE, default.remindDue),
            wallpaperColors = prefs.getBoolean(KEY_WALLPAPER, default.wallpaperColors),
        )
    }

    private companion object {
        const val KEY_NEW = "ask_about_new"
        const val KEY_DUE = "remind_due"
        const val KEY_WALLPAPER = "wallpaper_colors"
    }
}
