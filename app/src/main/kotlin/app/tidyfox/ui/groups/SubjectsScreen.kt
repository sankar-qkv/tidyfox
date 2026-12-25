package app.tidyfox.ui.groups

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.tidyfox.R
import app.tidyfox.core.db.GroupIndex
import app.tidyfox.core.db.Subject
import app.tidyfox.ui.common.monthYear
import app.tidyfox.ui.dusk.DuskSheetScreen
import app.tidyfox.ui.dusk.EmptyNote
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** [oldOnly]: the "Old notes" list rather than every subject. */
data class SubjectsUiState(
    val subjects: List<Subject> = emptyList(),
    val oldOnly: Boolean = false,
    val loading: Boolean = true,
)

@HiltViewModel
class SubjectsViewModel @Inject constructor(savedState: SavedStateHandle, groups: GroupIndex, clock: Clock) : ViewModel() {

    private val oldOnly: Boolean = savedState[KEY_OLD_ONLY] ?: false

    val uiState: StateFlow<SubjectsUiState> = groups.observeSubjects().map { all ->
        SubjectsUiState(if (oldOnly) all.filter { it.isOld(clock) }.sortedBy { it.newest } else all, oldOnly, loading = false)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SubjectsUiState(oldOnly = oldOnly))

    internal companion object {
        const val KEY_OLD_ONLY = "oldOnly"
    }
}

@Composable
fun SubjectsRoute(onBack: () -> Unit, onSubjectClick: (Long) -> Unit, viewModel: SubjectsViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    SubjectsScreen(state, onBack, onSubjectClick)
}

/** What the library is about, largest subject first. A view only: files stay in their folders. */
@Composable
fun SubjectsScreen(state: SubjectsUiState, onBack: () -> Unit, onSubjectClick: (Long) -> Unit) {
    DuskSheetScreen(
        title = stringResource(if (state.oldOnly) R.string.old_title else R.string.subjects_title),
        onBack = onBack,
        note = if (state.oldOnly) stringResource(R.string.old_intro) else null,
    ) {
        if (!state.loading && state.subjects.isEmpty()) {
            EmptyNote(stringResource(if (state.oldOnly) R.string.old_empty else R.string.subjects_empty))
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 16.dp, bottom = 24.dp)) {
            items(state.subjects, key = { it.id }) { subject ->
                Row(
                    Modifier.fillMaxWidth().clickable { onSubjectClick(subject.id) }.padding(horizontal = 24.dp, vertical = 15.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(subject.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    Text(
                        // For old notes the age is what matters, otherwise the size of the subject.
                        if (state.oldOnly) {
                            monthYear(subject.newest, LocalLocale.current.platformLocale)
                        } else {
                            pluralStringResource(R.plurals.file_count, subject.fileCount, subject.fileCount)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
