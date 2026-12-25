package app.tidyfox.ui.downloads

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.tidyfox.R
import app.tidyfox.core.db.FileNotes
import app.tidyfox.core.model.text.IndexedDoc
import app.tidyfox.notify.Notifier
import app.tidyfox.ui.dusk.DuskSheetScreen
import app.tidyfox.ui.dusk.EmptyNote
import app.tidyfox.ui.dusk.SheetEdge
import app.tidyfox.ui.preview.DocCard
import app.tidyfox.ui.preview.DocTextStart
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class NewFile(val item: IndexedDoc, val newName: String?)

data class NewFilesUiState(val files: List<NewFile> = emptyList(), val loading: Boolean = true)

@HiltViewModel
class NewFilesViewModel @Inject constructor(
    private val notes: FileNotes,
    private val notifier: Notifier,
    private val clock: Clock,
    val renaming: Renaming,
) : ViewModel() {

    val uiState: StateFlow<NewFilesUiState> = notes.observe().map { all ->
        NewFilesUiState(all.filter { it.noticedAt != null }.map { NewFile(it.item, if (it.keepsName) null else it.item.suggestedName()) }, loading = false)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), NewFilesUiState())

    /** The questions are on screen now, so the notification has done its job. */
    fun onShown() = notifier.clearNew()

    fun keepFor(id: Long, choice: KeepFor) {
        viewModelScope.launch { notes.keepUntil(id, choice.from(clock.today())) }
    }

    fun noDate(id: Long) {
        viewModelScope.launch { notes.dismissNew(id) }
    }

    fun rename(file: NewFile) = renaming.start(viewModelScope, file.item.file, file.newName)
}

@Composable
fun NewFilesRoute(onBack: () -> Unit, onFileClick: (Long) -> Unit, viewModel: NewFilesViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { viewModel.onShown() }
    NewFilesScreen(state, snackbar, onBack, onFileClick, viewModel::rename, viewModel::keepFor, viewModel::noDate)
    RenameHost(viewModel.renaming, viewModel.viewModelScope, snackbar)
}

/** Each new download with its two questions: a better name, and how long it is needed. */
@Composable
fun NewFilesScreen(
    state: NewFilesUiState,
    snackbar: SnackbarHostState,
    onBack: () -> Unit,
    onFileClick: (Long) -> Unit,
    onRename: (NewFile) -> Unit,
    onKeepFor: (Long, KeepFor) -> Unit,
    onNoDate: (Long) -> Unit,
) {
    DuskSheetScreen(stringResource(R.string.new_title), onBack, snackbar = { SnackbarHost(snackbar) }) {
        if (!state.loading && state.files.isEmpty()) EmptyNote(stringResource(R.string.new_empty))
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 16.dp, bottom = 24.dp)) {
            items(state.files, key = { it.item.file.id }) { file ->
                val id = file.item.file.id
                DocCard(file.item, onClick = { onFileClick(id) }, note = file.item.file.name)
                Column(Modifier.padding(start = DocTextStart, end = SheetEdge, bottom = 20.dp)) {
                    if (file.newName != null) {
                        TextButton(onClick = { onRename(file) }, contentPadding = PaddingValues(0.dp)) {
                            Text(stringResource(R.string.new_rename_to, file.newName), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Text(stringResource(R.string.keep_question), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 6.dp))
                    KeepChoices(onNoDate = { onNoDate(id) }) { onKeepFor(id, it) }
                }
            }
        }
    }
}
