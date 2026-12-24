package app.tidyfox.ui.search

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.tidyfox.core.common.ApplicationScope
import app.tidyfox.core.db.VectorProgress
import app.tidyfox.index.DocumentSearch
import app.tidyfox.index.SearchResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SearchUiState(
    /** What [results] answer; trails the text field while a search runs. */
    val searched: String = "",
    val results: List<SearchResult> = emptyList(),
    val isSearching: Boolean = false,
    val failed: Boolean = false,
    /** Percent of the library ready for search by meaning, or null once it is all ready. */
    val meaningPercent: Int? = null,
)

@HiltViewModel
class SearchViewModel @Inject constructor(
    private val savedState: SavedStateHandle,
    private val search: DocumentSearch,
    @ApplicationScope private val appScope: CoroutineScope,
) : ViewModel() {

    val query: StateFlow<String> = savedState.getStateFlow(KEY_QUERY, "")

    @OptIn(ExperimentalCoroutinesApi::class)
    private val answers: Flow<SearchUiState> = flow {
        var last = SearchUiState()
        query.transformLatest { text ->
            if (text.isBlank()) {
                emit(SearchUiState())
                return@transformLatest
            }
            emit(last.copy(isSearching = true))
            // Wait for a pause in typing.
            delay(TYPING_PAUSE_MS)
            emit(
                try {
                    SearchUiState(searched = text.trim(), results = search.search(text))
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    SearchUiState(searched = text.trim(), failed = true)
                },
            )
        }.collect {
            last = it
            emit(it)
        }
    }

    val uiState: StateFlow<SearchUiState> = combine(answers, search.meaningProgress) { state, progress ->
        state.copy(meaningPercent = percent(progress))
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SearchUiState())

    fun onQueryChange(text: String) {
        savedState[KEY_QUERY] = text
    }

    override fun onCleared() {
        appScope.launch { search.close() }
    }

    private fun percent(progress: VectorProgress): Int? =
        if (progress.isComplete) null else (progress.done * 100L / progress.total).toInt()

    private companion object {
        const val KEY_QUERY = "query"
        const val TYPING_PAUSE_MS = 250L
    }
}
