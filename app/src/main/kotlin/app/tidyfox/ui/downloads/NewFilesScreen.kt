package app.tidyfox.ui.downloads

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.tidyfox.R
import app.tidyfox.core.db.FileNotes
import app.tidyfox.core.model.text.IndexedDoc
import app.tidyfox.notify.Notifier
import app.tidyfox.ui.common.BackTopBar
import app.tidyfox.ui.common.folderLabel
import app.tidyfox.ui.preview.DocCard
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Clock
import javax.inject.Inject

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
    Scaffold(
        topBar = { BackTopBar(stringResource(R.string.new_title), onBack) },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(bottom = 24.dp)) {
            if (!state.loading) {
                item {
                    Text(
                        stringResource(if (state.files.isEmpty()) R.string.new_empty else R.string.new_intro),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
            items(state.files, key = { it.item.file.id }) { file ->
                val id = file.item.file.id
                DocCard(file.item, onClick = { onFileClick(id) })
                Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (file.newName != null) {
                        NameChange(file.item, file.newName)
                        FilledTonalButton(onClick = { onRename(file) }) { Text(stringResource(R.string.names_rename)) }
                    } else {
                        Text(
                            stringResource(R.string.names_now, file.item.file.name, folderLabel(file.item.file.folder)),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(stringResource(R.string.keep_question), style = MaterialTheme.typography.titleSmall)
                    KeepChoices { onKeepFor(id, it) }
                    TextButton(onClick = { onNoDate(id) }) { Text(stringResource(R.string.keep_no_date)) }
                }
                HorizontalDivider(Modifier.padding(horizontal = 16.dp))
            }
        }
    }
}
