package app.tidyfox.ui.downloads

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import app.tidyfox.analyzers.names.NameAdvisor
import app.tidyfox.core.db.FileNotes
import app.tidyfox.core.db.TextIndex
import app.tidyfox.core.model.text.IndexedDoc
import app.tidyfox.ui.common.BackTopBar
import app.tidyfox.ui.common.folderLabel
import app.tidyfox.ui.preview.DocCard
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** A file whose name says nothing, and what its own title suggests instead. */
data class NameSuggestion(val item: IndexedDoc, val newName: String)

/** The better name for this file, or null when it needs none or must not be renamed. */
fun IndexedDoc.suggestedName(): String? =
    if (file.isFavorite || file.isPickedFolderFile) null else NameAdvisor.suggest(file.name, doc?.title, doc?.titleSource)

/** Every open suggestion in the library, leaving out files whose name the user chose to keep. */
class NameSuggestions @Inject constructor(private val textIndex: TextIndex, private val notes: FileNotes) {
    fun observe(): Flow<List<NameSuggestion>> = combine(
        textIndex.observeDocuments(Int.MAX_VALUE),
        notes.observe().map { all -> all.filter { it.keepsName }.mapTo(HashSet()) { it.item.file.id } }.distinctUntilChanged(),
    ) { docs, kept ->
        docs.filter { it.file.id !in kept }.mapNotNull { doc -> doc.suggestedName()?.let { NameSuggestion(doc, it) } }
    }.flowOn(Dispatchers.Default)
}

data class BetterNamesUiState(val suggestions: List<NameSuggestion> = emptyList(), val loading: Boolean = true)

@HiltViewModel
class BetterNamesViewModel @Inject constructor(
    suggestions: NameSuggestions,
    private val notes: FileNotes,
    val renaming: Renaming,
) : ViewModel() {

    val uiState: StateFlow<BetterNamesUiState> = suggestions.observe().map { BetterNamesUiState(it, loading = false) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BetterNamesUiState())

    fun rename(suggestion: NameSuggestion) = renaming.start(viewModelScope, suggestion.item.file, suggestion.newName)

    fun keepName(id: Long) {
        viewModelScope.launch { notes.keepName(id) }
    }
}

@Composable
fun BetterNamesRoute(onBack: () -> Unit, onFileClick: (Long) -> Unit, viewModel: BetterNamesViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    BetterNamesScreen(state, snackbar, onBack, onFileClick, viewModel::rename, viewModel::keepName)
    RenameHost(viewModel.renaming, viewModel.viewModelScope, snackbar)
}

@Composable
fun BetterNamesScreen(
    state: BetterNamesUiState,
    snackbar: SnackbarHostState,
    onBack: () -> Unit,
    onFileClick: (Long) -> Unit,
    onRename: (NameSuggestion) -> Unit,
    onKeepName: (Long) -> Unit,
) {
    Scaffold(
        topBar = { BackTopBar(stringResource(R.string.names_title), onBack) },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(bottom = 24.dp)) {
            if (!state.loading) {
                item {
                    Text(
                        stringResource(if (state.suggestions.isEmpty()) R.string.names_empty else R.string.names_intro),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
            items(state.suggestions, key = { it.item.file.id }) { suggestion ->
                DocCard(suggestion.item, onClick = { onFileClick(suggestion.item.file.id) })
                Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    NameChange(suggestion.item, suggestion.newName)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(onClick = { onRename(suggestion) }) { Text(stringResource(R.string.names_rename)) }
                        TextButton(onClick = { onKeepName(suggestion.item.file.id) }) { Text(stringResource(R.string.names_keep)) }
                    }
                }
                HorizontalDivider(Modifier.padding(horizontal = 16.dp))
            }
        }
    }
}

/** The name now with its folder, and the name suggested. */
@Composable
internal fun NameChange(item: IndexedDoc, newName: String) {
    Text(
        stringResource(R.string.names_now, item.file.name, folderLabel(item.file.folder)),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Text(stringResource(R.string.names_suggested, newName), style = MaterialTheme.typography.bodyMedium)
}
