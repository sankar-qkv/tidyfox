package app.tidyfox.ui.trash

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.tidyfox.actions.FileActionExecutor
import app.tidyfox.actions.FileBatch
import app.tidyfox.actions.FileBatchResult
import app.tidyfox.scanner.work.FileScanScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.Instant
import javax.inject.Inject

data class TrashUiState(
    val batches: List<FileBatch> = emptyList(),
    val undoing: Set<String> = emptySet(),
    val lastUndo: FileBatchResult? = null,
    val now: Instant = Instant.EPOCH,
    val loading: Boolean = true,
)

/** Every applied trash and archive batch, each with its undo. */
@HiltViewModel
class TrashViewModel @Inject constructor(
    private val executor: FileActionExecutor,
    private val scanScheduler: FileScanScheduler,
    private val clock: Clock,
) : ViewModel() {

    private val undoing = MutableStateFlow<Set<String>>(emptySet())
    private val lastUndo = MutableStateFlow<FileBatchResult?>(null)

    val uiState: StateFlow<TrashUiState> = combine(executor.observeBatches(), undoing, lastUndo) { batches, busy, last ->
        TrashUiState(batches, busy, last, clock.instant(), loading = false)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TrashUiState())

    init {
        // Settles anything left by a crash or changed by hand before the list is trusted.
        viewModelScope.launch { executor.reconcile() }
    }

    fun undo(batchId: String) {
        if (batchId in undoing.value) return
        undoing.value += batchId
        viewModelScope.launch {
            try {
                lastUndo.value = executor.undo(batchId)
                scanScheduler.scanNow()
            } finally {
                undoing.value -= batchId
            }
        }
    }

    fun messageShown() {
        lastUndo.value = null
    }
}
