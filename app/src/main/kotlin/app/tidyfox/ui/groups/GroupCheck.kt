package app.tidyfox.ui.groups

import android.content.Context
import androidx.core.content.edit
import app.tidyfox.BuildConfig
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Debug: measures how well files are grouped. You mark the files that do not
 * belong in a subject, and the subject as checked. Kept in app preferences,
 * so the check can be done in several sittings and read off with adb.
 */
@Singleton
class GroupCheck @Inject constructor(@ApplicationContext context: Context) {

    data class Marks(val wrongFiles: Set<Long> = emptySet(), val checkedSubjects: Set<Long> = emptySet())

    val isEnabled: Boolean = BuildConfig.DEBUG

    private val prefs = context.getSharedPreferences("group_check", Context.MODE_PRIVATE)
    private val _marks = MutableStateFlow(Marks(read(WRONG), read(CHECKED)))
    val marks: StateFlow<Marks> = _marks.asStateFlow()

    fun toggleWrong(fileId: Long) = update { it.copy(wrongFiles = it.wrongFiles.toggled(fileId)) }

    fun toggleChecked(subjectId: Long) = update { it.copy(checkedSubjects = it.checkedSubjects.toggled(subjectId)) }

    private fun update(change: (Marks) -> Marks) {
        val marks = change(_marks.value)
        _marks.value = marks
        prefs.edit {
            putString(WRONG, marks.wrongFiles.joinToString(","))
            putString(CHECKED, marks.checkedSubjects.joinToString(","))
        }
    }

    private fun read(key: String): Set<Long> = prefs.getString(key, "").orEmpty().split(',').mapNotNullTo(LinkedHashSet()) { it.toLongOrNull() }

    private fun Set<Long>.toggled(id: Long) = if (id in this) this - id else this + id

    private companion object {
        const val WRONG = "wrong_files"
        const val CHECKED = "checked_subjects"
    }
}
