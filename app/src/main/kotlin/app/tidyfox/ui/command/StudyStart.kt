package app.tidyfox.ui.command

import android.content.Context
import androidx.core.content.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.YearMonth
import javax.inject.Inject
import javax.inject.Singleton

/** When the user's studies began, which turns "semester 1" into dates. Asked once, and kept on the phone. */
@Singleton
class StudyStart @Inject constructor(@ApplicationContext context: Context) {
    private val prefs = context.getSharedPreferences("studies", Context.MODE_PRIVATE)

    var month: YearMonth?
        get() = prefs.getString(KEY_START, null)?.let(YearMonth::parse)
        set(value) = prefs.edit { putString(KEY_START, value?.toString()) }

    private companion object {
        const val KEY_START = "start"
    }
}
