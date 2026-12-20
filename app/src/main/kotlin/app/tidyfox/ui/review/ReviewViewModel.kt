package app.tidyfox.ui.review

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.tidyfox.actions.ActionExecutor
import app.tidyfox.actions.ActionPlan
import app.tidyfox.actions.BatchResult
import app.tidyfox.actions.ConsentRequest
import app.tidyfox.actions.DraftPlans
import app.tidyfox.actions.PlannedTrash
import app.tidyfox.actions.SafetyViolation
import app.tidyfox.actions.TrashStart
import app.tidyfox.scanner.work.ScanScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface ReviewUiState {
    /** The draft is gone (Android ended the app before review). Nothing was changed. */
    data object Expired : ReviewUiState

    data class Reviewing(
        val items: List<PlannedTrash>,
        val ticked: Set<Long>,
        val busy: Boolean = false,
        val askSecondConfirmation: Boolean = false,
        val refusal: List<SafetyViolation> = emptyList(),
        val failed: Boolean = false,
    ) : ReviewUiState {
        val tickedCount: Int get() = ticked.size
        val tickedBytes: Long get() = items.filter { it.item.id in ticked }.sumOf { it.item.sizeBytes }
    }

    data class Trashed(val result: BatchResult, val undoing: Boolean = false) : ReviewUiState

    data class Undone(val result: BatchResult) : ReviewUiState
}

/**
 * The preview-and-confirm step every action goes through: the user sees each
 * file and why it was picked, can untick any of them, and confirms once.
 * Android then shows its own dialog for the whole batch.
 */
@HiltViewModel
class ReviewViewModel @Inject constructor(
    private val savedState: SavedStateHandle,
    private val draftPlans: DraftPlans,
    private val executor: ActionExecutor,
    private val scanScheduler: ScanScheduler,
) : ViewModel() {

    private val planId: String = checkNotNull(savedState[KEY_PLAN_ID]) { "Review needs a plan id" }
    private val plan: ActionPlan? = draftPlans.get(planId)

    private val _uiState = MutableStateFlow(initialState())
    val uiState: StateFlow<ReviewUiState> = _uiState.asStateFlow()

    private val _consent = MutableStateFlow<ConsentRequest?>(null)

    /** Android's dialog to open next; the screen opens it and calls [onConsentLaunched]. */
    val consent: StateFlow<ConsentRequest?> = _consent.asStateFlow()

    private var awaiting: Awaiting? = null

    private fun initialState(): ReviewUiState {
        val plan = plan ?: return ReviewUiState.Expired
        val ticked = savedState.get<LongArray>(KEY_TICKED)?.toSet() ?: plan.ids
        return ReviewUiState.Reviewing(items = plan.items, ticked = ticked)
    }

    fun toggle(id: Long) = updateReviewing { state ->
        if (state.busy) return@updateReviewing state
        val ticked = if (id in state.ticked) state.ticked - id else state.ticked + id
        savedState[KEY_TICKED] = ticked.toLongArray()
        state.copy(ticked = ticked, refusal = emptyList(), failed = false)
    }

    fun confirm() = start(secondConfirmationGiven = false)

    fun confirmLargeBatch() = start(secondConfirmationGiven = true)

    fun dismissLargeBatch() = updateReviewing { it.copy(askSecondConfirmation = false) }

    fun onConsentLaunched() {
        _consent.value = null
    }

    fun onConsentResult(granted: Boolean) {
        val pending = awaiting ?: return
        awaiting = null
        viewModelScope.launch {
            when (pending) {
                is Awaiting.Trash -> finishTrash(pending.batchId, granted)
                is Awaiting.Restore -> finishRestore(pending.batchId, granted)
            }
        }
    }

    fun undo() {
        val state = _uiState.value as? ReviewUiState.Trashed ?: return
        if (state.undoing) return
        _uiState.value = state.copy(undoing = true)
        viewModelScope.launch {
            val request = runCatchingNonCancel { executor.startRestore(state.result.batchId) }
            if (request == null) {
                _uiState.value = state.copy(undoing = false)
            } else {
                awaiting = Awaiting.Restore(request.batchId)
                _consent.value = request
            }
        }
    }

    private fun start(secondConfirmationGiven: Boolean) {
        val state = _uiState.value as? ReviewUiState.Reviewing ?: return
        val plan = plan ?: return
        if (state.busy || state.ticked.isEmpty()) return
        _uiState.value = state.copy(busy = true, askSecondConfirmation = false, refusal = emptyList(), failed = false)
        viewModelScope.launch {
            when (val start = runCatchingNonCancel { executor.startTrash(plan.only(state.ticked), secondConfirmationGiven) }) {
                null -> updateReviewing { it.copy(busy = false, failed = true) }
                is TrashStart.NeedsConsent -> {
                    awaiting = Awaiting.Trash(start.request.batchId)
                    _consent.value = start.request
                }
                is TrashStart.NeedsSecondConfirmation -> updateReviewing { it.copy(busy = false, askSecondConfirmation = true) }
                is TrashStart.Refused -> updateReviewing { it.copy(busy = false, refusal = start.violations) }
            }
        }
    }

    private suspend fun finishTrash(batchId: String, granted: Boolean) {
        val result = runCatchingNonCancel { executor.finishTrash(batchId, granted) }
        if (result != null && result.succeeded > 0) {
            draftPlans.remove(planId)
            _uiState.value = ReviewUiState.Trashed(result)
            scanScheduler.scanNow(forceFull = false)
        } else {
            // Declined in Android's dialog, or nothing could be moved: back to review, unchanged.
            updateReviewing { it.copy(busy = false, failed = granted) }
        }
    }

    private suspend fun finishRestore(batchId: String, granted: Boolean) {
        val trashed = _uiState.value as? ReviewUiState.Trashed ?: return
        val result = runCatchingNonCancel { executor.finishRestore(batchId, granted) }
        if (result != null && result.succeeded > 0) {
            _uiState.value = ReviewUiState.Undone(result)
            scanScheduler.scanNow(forceFull = false)
        } else {
            _uiState.value = trashed.copy(undoing = false)
        }
    }

    private inline fun updateReviewing(transform: (ReviewUiState.Reviewing) -> ReviewUiState.Reviewing) {
        _uiState.update { if (it is ReviewUiState.Reviewing) transform(it) else it }
    }

    private sealed interface Awaiting {
        val batchId: String

        data class Trash(override val batchId: String) : Awaiting

        data class Restore(override val batchId: String) : Awaiting
    }

    internal companion object {
        /** Matches the property name in the Review destination. */
        const val KEY_PLAN_ID = "planId"
        private const val KEY_TICKED = "ticked"
    }
}

/** Runs [block], turning any failure except cancellation into null. */
private suspend fun <T> runCatchingNonCancel(block: suspend () -> T): T? = try {
    block()
} catch (e: CancellationException) {
    throw e
} catch (_: Exception) {
    null
}
