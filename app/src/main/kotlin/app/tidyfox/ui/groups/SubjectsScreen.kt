package app.tidyfox.ui.groups

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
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
import app.tidyfox.ui.common.BackTopBar
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.time.Clock
import javax.inject.Inject

/** [oldOnly]: the "Old notes" list rather than every subject. */
data class SubjectsUiState(
    val subjects: List<Subject> = emptyList(),
    val oldIds: Set<Long> = emptySet(),
    val oldOnly: Boolean = false,
    val loading: Boolean = true,
)

@HiltViewModel
class SubjectsViewModel @Inject constructor(savedState: SavedStateHandle, groups: GroupIndex, clock: Clock) : ViewModel() {

    private val oldOnly: Boolean = savedState[KEY_OLD_ONLY] ?: false

    val uiState: StateFlow<SubjectsUiState> = groups.observeSubjects().map { all ->
        val old = all.filter { it.isOld(clock) }
        SubjectsUiState(if (oldOnly) old.sortedBy { it.newest } else all, old.mapTo(HashSet()) { it.id }, oldOnly, loading = false)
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
    val title = if (state.oldOnly) R.string.old_title else R.string.subjects_title
    Scaffold(topBar = { BackTopBar(stringResource(title), onBack) }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(bottom = 24.dp)) {
            if (!state.loading) {
                item {
                    val text = when {
                        state.subjects.isEmpty() && state.oldOnly -> R.string.old_empty
                        state.subjects.isEmpty() -> R.string.subjects_empty
                        state.oldOnly -> R.string.old_intro
                        else -> R.string.subjects_intro
                    }
                    Text(stringResource(text), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(16.dp))
                }
            }
            items(state.subjects, key = { it.id }) { subject ->
                Column(
                    Modifier.fillMaxWidth().clickable { onSubjectClick(subject.id) }.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(subject.name, style = MaterialTheme.typography.titleMedium)
                    Text(
                        subjectFacts(subject, old = subject.id in state.oldIds),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                HorizontalDivider(Modifier.padding(horizontal = 16.dp))
            }
        }
    }
}
