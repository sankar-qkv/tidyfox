package app.tidyfox.ui.documents

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.tidyfox.R
import app.tidyfox.core.db.TextIndex
import app.tidyfox.core.model.text.IndexedDoc
import app.tidyfox.extract.work.IndexScheduler
import app.tidyfox.ui.dusk.DuskSheetScreen
import app.tidyfox.ui.dusk.EmptyNote
import app.tidyfox.ui.preview.DocCard
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

data class DocumentsUiState(
    val docs: List<IndexedDoc> = emptyList(),
    val isIndexing: Boolean = false,
    val loading: Boolean = true,
)

@HiltViewModel
class DocumentsViewModel @Inject constructor(textIndex: TextIndex, scheduler: IndexScheduler) : ViewModel() {

    val uiState: StateFlow<DocumentsUiState> = combine(textIndex.observeDocuments(LIMIT), scheduler.isIndexing) { docs, indexing ->
        DocumentsUiState(docs, indexing, loading = false)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DocumentsUiState())

    private companion object {
        /** Well above a student's library; search is the way into anything larger. */
        const val LIMIT = 5_000
    }
}

@Composable
fun DocumentsRoute(onBack: () -> Unit, onFileClick: (Long) -> Unit, viewModel: DocumentsViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    DocumentsScreen(state, onBack, onFileClick)
}

/** Every file Tidyfox has read, newest first. */
@Composable
fun DocumentsScreen(state: DocumentsUiState, onBack: () -> Unit, onFileClick: (Long) -> Unit) {
    DuskSheetScreen(stringResource(R.string.documents_title), onBack) {
        if (!state.loading && state.docs.isEmpty()) {
            EmptyNote(stringResource(if (state.isIndexing) R.string.documents_empty_reading else R.string.documents_empty))
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 16.dp, bottom = 24.dp)) {
            items(state.docs, key = { it.file.id }) { item -> DocCard(item, onClick = { onFileClick(item.file.id) }) }
        }
        if (state.isIndexing) LinearProgressIndicator(Modifier.fillMaxWidth())
    }
}
