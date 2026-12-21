package app.tidyfox.ui.textindex

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.tidyfox.core.db.FileIndex
import app.tidyfox.core.db.TextIndex
import app.tidyfox.core.model.file.FileItem
import app.tidyfox.core.model.text.DocText
import app.tidyfox.core.model.text.IndexProgress
import app.tidyfox.core.model.text.IndexedDoc
import app.tidyfox.core.model.text.TextChunk
import app.tidyfox.extract.work.IndexScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class TextIndexUiState(
    val progress: IndexProgress = IndexProgress(emptyMap()),
    val docs: List<IndexedDoc> = emptyList(),
    val isIndexing: Boolean = false,
    val loading: Boolean = true,
) {
    /** Mean reading time over the files listed, or null before any. */
    val averageMillis: Long?
        get() = docs.mapNotNull { it.doc?.extractMillis }.takeIf { it.isNotEmpty() }?.average()?.toLong()
}

/** Debug: how far the indexing job got, and what it read from each file. */
@HiltViewModel
class TextIndexViewModel @Inject constructor(
    textIndex: TextIndex,
    private val scheduler: IndexScheduler,
) : ViewModel() {

    val uiState: StateFlow<TextIndexUiState> = combine(
        textIndex.observeProgress(),
        textIndex.observeIndexed(LIST_LIMIT),
        scheduler.isIndexing,
    ) { progress, docs, indexing -> TextIndexUiState(progress, docs, indexing, loading = false) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TextIndexUiState())

    fun indexNow() = scheduler.indexNow()

    private companion object {
        const val LIST_LIMIT = 300
    }
}

data class TextDetailUiState(
    val file: FileItem? = null,
    val doc: DocText? = null,
    val chunks: List<TextChunk> = emptyList(),
    val loading: Boolean = true,
)

/** Debug: every chunk read from one file, by page. */
@HiltViewModel
class TextDetailViewModel @Inject constructor(
    savedState: SavedStateHandle,
    fileIndex: FileIndex,
    textIndex: TextIndex,
) : ViewModel() {

    private val _uiState = MutableStateFlow(TextDetailUiState())
    val uiState: StateFlow<TextDetailUiState> = _uiState.asStateFlow()

    init {
        val fileId = checkNotNull(savedState.get<Long>(KEY_FILE_ID)) { "fileId missing" }
        viewModelScope.launch {
            _uiState.value = TextDetailUiState(
                file = fileIndex.findAll(listOf(fileId)).firstOrNull(),
                doc = textIndex.doc(fileId),
                chunks = textIndex.chunks(fileId),
                loading = false,
            )
        }
    }

    internal companion object {
        const val KEY_FILE_ID = "fileId"
    }
}
