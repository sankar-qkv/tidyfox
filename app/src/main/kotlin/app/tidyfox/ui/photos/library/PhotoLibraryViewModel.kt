package app.tidyfox.ui.photos.library

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.tidyfox.actions.photos.PhotoPlan
import app.tidyfox.actions.photos.PhotoDraftPlans
import app.tidyfox.core.db.photo.MediaIndex
import app.tidyfox.core.model.photo.MediaItem
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

sealed interface PhotoLibraryUiState {
    data object Loading : PhotoLibraryUiState

    data class Ready(
        val files: List<MediaItem>,
        val selected: Set<Long>,
        val selectedBytes: Long,
    ) : PhotoLibraryUiState
}

/**
 * Lets the user pick files by hand. The selection is kept in saved state, so
 * it survives rotation and Android ending the app in the background.
 */
@HiltViewModel
class PhotoLibraryViewModel @Inject constructor(
    index: MediaIndex,
    private val draftPlans: PhotoDraftPlans,
    private val savedState: SavedStateHandle,
) : ViewModel() {

    private val selection = savedState.getStateFlow(KEY_SELECTED, LongArray(0)).map { it.toSet() }

    val uiState: StateFlow<PhotoLibraryUiState> = combine(index.observeLibrary(), selection) { files, selected ->
        // Files trashed or removed since they were ticked drop out of the selection.
        val present = files.mapTo(HashSet(files.size)) { it.id }
        val visible = selected.filterTo(LinkedHashSet()) { it in present }
        PhotoLibraryUiState.Ready(
            files = files,
            selected = visible,
            selectedBytes = files.filter { it.id in visible }.sumOf { it.sizeBytes },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PhotoLibraryUiState.Loading)

    fun toggle(id: Long) {
        val current = savedState.get<LongArray>(KEY_SELECTED)?.toMutableSet() ?: mutableSetOf()
        if (!current.add(id)) current.remove(id)
        savedState[KEY_SELECTED] = current.toLongArray()
    }

    fun clearSelection() {
        savedState[KEY_SELECTED] = LongArray(0)
    }

    /** Builds a plan from the ticked files and returns its id for review, or null if none are ticked. */
    fun startReview(): String? {
        val state = uiState.value as? PhotoLibraryUiState.Ready ?: return null
        val picked = state.files.filter { it.id in state.selected }
        if (picked.isEmpty()) return null
        return draftPlans.put(PhotoPlan.pickedByHand(picked))
    }

    private companion object {
        const val KEY_SELECTED = "selected"
    }
}
