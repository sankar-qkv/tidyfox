package app.tidyfox.ui.trash

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.tidyfox.actions.ActionExecutor
import app.tidyfox.actions.BatchResult
import app.tidyfox.actions.ConsentRequest
import app.tidyfox.actions.TrashBatch
import app.tidyfox.scanner.access.MediaAccess
import app.tidyfox.scanner.access.MediaAccessChecker
import app.tidyfox.scanner.work.ScanScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class TrashUiState(
    /** Null until the journal has been read. */
    val batches: List<TrashBatch>? = null,
    /** The batch whose restore is in progress, if any. */
    val restoringBatchId: String? = null,
    val lastRestore: BatchResult? = null,
    val restoreFailed: Boolean = false,
)

/** Batches Tidyfox moved to trash, each restorable as a whole. */
@HiltViewModel
class TrashViewModel @Inject constructor(
    private val executor: ActionExecutor,
    private val accessChecker: MediaAccessChecker,
    private val scanScheduler: ScanScheduler,
) : ViewModel() {

    private val status = MutableStateFlow(TrashUiState())

    val uiState: StateFlow<TrashUiState> = combine(executor.observeTrash(), status) { batches, status ->
        status.copy(batches = batches)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TrashUiState())

    private val _consent = MutableStateFlow<ConsentRequest?>(null)
    val consent: StateFlow<ConsentRequest?> = _consent.asStateFlow()

    init {
        // Files restored or emptied in another app (such as Gallery) drop off the list.
        viewModelScope.launch {
            val access = accessChecker.currentAccess()
            if (access != MediaAccess.DENIED) {
                safely { executor.reconcile(canSeeAllMedia = access == MediaAccess.FULL) }
            }
        }
    }

    fun restore(batchId: String) {
        if (status.value.restoringBatchId != null) return
        status.value = status.value.copy(restoringBatchId = batchId, lastRestore = null, restoreFailed = false)
        viewModelScope.launch {
            val request = safely { executor.startRestore(batchId) }
            if (request == null) {
                status.value = status.value.copy(restoringBatchId = null)
            } else {
                _consent.value = request
            }
        }
    }

    fun onConsentLaunched() {
        _consent.value = null
    }

    fun onConsentResult(granted: Boolean) {
        val batchId = status.value.restoringBatchId ?: return
        viewModelScope.launch {
            val result = safely { executor.finishRestore(batchId, granted) }
            status.value = status.value.copy(
                restoringBatchId = null,
                lastRestore = result?.takeIf { it.succeeded > 0 },
                restoreFailed = granted && (result == null || result.failed > 0),
            )
            if (result != null && result.succeeded > 0) scanScheduler.scanNow(forceFull = false)
        }
    }

    fun onMessageShown() {
        status.value = status.value.copy(lastRestore = null, restoreFailed = false)
    }

    private suspend fun <T> safely(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
}
