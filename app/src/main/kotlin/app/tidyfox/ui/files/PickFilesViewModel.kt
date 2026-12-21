package app.tidyfox.ui.files

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.tidyfox.actions.FileDraftPlans
import app.tidyfox.actions.FileOperation
import app.tidyfox.actions.FilePlan
import app.tidyfox.core.db.FileIndex
import app.tidyfox.core.model.file.FileItem
import app.tidyfox.core.model.file.FileKind
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

data class PickFilesUiState(
    val files: List<FileItem> = emptyList(),
    val selected: Set<Long> = emptySet(),
    val kind: FileKind? = null,
    val loading: Boolean = true,
) {
    /** The files the list shows: every live file, or one kind. */
    val shown: List<FileItem> get() = if (kind == null) files else files.filter { it.kind == kind }
    val selectedBytes: Long get() = files.filter { it.id in selected }.sumOf { it.sizeBytes }
}

/**
 * Picking files by hand. The selection and the kind filter live in saved
 * state, so they survive rotation and Android ending the process.
 */
@HiltViewModel
class PickFilesViewModel @Inject constructor(
    index: FileIndex,
    private val drafts: FileDraftPlans,
    private val savedState: SavedStateHandle,
) : ViewModel() {

    val uiState: StateFlow<PickFilesUiState> = combine(
        index.observeLive(),
        savedState.getStateFlow(KEY_SELECTED, LongArray(0)),
        savedState.getStateFlow<String?>(KEY_KIND, null),
    ) { files, selected, kind ->
        val live = files.mapTo(HashSet()) { it.id }
        PickFilesUiState(
            files = files.filterNot { it.isPickedFolderFile },
            selected = selected.filterTo(LinkedHashSet()) { it in live },
            kind = kind?.let(FileKind::valueOf),
            loading = false,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PickFilesUiState())

    fun toggle(id: Long) {
        val current = savedState.get<LongArray>(KEY_SELECTED)?.toSet().orEmpty()
        savedState[KEY_SELECTED] = (if (id in current) current - id else current + id).toLongArray()
    }

    fun clear() {
        savedState[KEY_SELECTED] = LongArray(0)
    }

    fun showKind(kind: FileKind?) {
        savedState[KEY_KIND] = kind?.name
    }

    /** Hands the selection to review and returns the draft's id, or null when nothing is selected. */
    fun startReview(): String? {
        val state = uiState.value
        val files = state.files.filter { it.id in state.selected }
        if (files.isEmpty()) return null
        // Archive first: review opens on it, and the user can switch to trash there.
        return drafts.put(FilePlan.pickedByHand(FileOperation.Trash, files))
    }

    private companion object {
        const val KEY_SELECTED = "selected"
        const val KEY_KIND = "kind"
    }
}
