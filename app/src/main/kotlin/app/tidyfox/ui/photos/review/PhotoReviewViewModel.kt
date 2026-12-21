package app.tidyfox.ui.photos.review

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.tidyfox.actions.photos.PhotoTrashExecutor
import app.tidyfox.actions.photos.PhotoPlan
import app.tidyfox.actions.photos.PhotoBatchResult
import app.tidyfox.actions.photos.ConsentRequest
import app.tidyfox.actions.photos.PhotoDraftPlans
import app.tidyfox.actions.photos.PlannedPhotoTrash
import app.tidyfox.actions.photos.PhotoSafetyViolation
import app.tidyfox.actions.photos.PhotoTrashStart
import app.tidyfox.photos.scan.work.PhotoScanScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface PhotoReviewUiState {
    /** The draft is gone (Android ended the app before review). Nothing was changed. */
    data object Expired : PhotoReviewUiState

    data class Reviewing(
        val items: List<PlannedPhotoTrash>,
        val ticked: Set<Long>,
        val busy: Boolean = false,
        val askSecondConfirmation: Boolean = false,
        val refusal: List<PhotoSafetyViolation> = emptyList(),
        val failed: Boolean = false,
    ) : PhotoReviewUiState {
        val tickedCount: Int get() = ticked.size
        val tickedBytes: Long get() = items.filter { it.item.id in ticked }.sumOf { it.item.sizeBytes }
    }

    data class Trashed(val result: PhotoBatchResult, val undoing: Boolean = false) : PhotoReviewUiState

    data class Undone(val result: PhotoBatchResult) : PhotoReviewUiState
}

/**
 * The preview-and-confirm step every action goes through: the user sees each
 * file and why it was picked, can untick any of them, and confirms once.
 * Android then shows its own dialog for the whole batch.
 */
@HiltViewModel
class PhotoReviewViewModel @Inject constructor(
    private val savedState: SavedStateHandle,
    private val draftPlans: PhotoDraftPlans,
    private val executor: PhotoTrashExecutor,
    private val scanScheduler: PhotoScanScheduler,
) : ViewModel() {

    private val planId: String = checkNotNull(savedState[KEY_PLAN_ID]) { "Review needs a plan id" }
    private val plan: PhotoPlan? = draftPlans.get(planId)

    private val _uiState = MutableStateFlow(initialState())
    val uiState: StateFlow<PhotoReviewUiState> = _uiState.asStateFlow()

    private val _consent = MutableStateFlow<ConsentRequest?>(null)

    /** Android's dialog to open next; the screen opens it and calls [onConsentLaunched]. */
    val consent: StateFlow<ConsentRequest?> = _consent.asStateFlow()

    private var awaiting: Awaiting? = null

    private fun initialState(): PhotoReviewUiState {
        val plan = plan ?: return PhotoReviewUiState.Expired
        val ticked = savedState.get<LongArray>(KEY_TICKED)?.toSet() ?: plan.ids
        return PhotoReviewUiState.Reviewing(items = plan.items, ticked = ticked)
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
        val state = _uiState.value as? PhotoReviewUiState.Trashed ?: return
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
        val state = _uiState.value as? PhotoReviewUiState.Reviewing ?: return
        val plan = plan ?: return
        if (state.busy || state.ticked.isEmpty()) return
        _uiState.value = state.copy(busy = true, askSecondConfirmation = false, refusal = emptyList(), failed = false)
        viewModelScope.launch {
            when (val start = runCatchingNonCancel { executor.startTrash(plan.only(state.ticked), secondConfirmationGiven) }) {
                null -> updateReviewing { it.copy(busy = false, failed = true) }
                is PhotoTrashStart.NeedsConsent -> {
                    awaiting = Awaiting.Trash(start.request.batchId)
                    _consent.value = start.request
                }
                is PhotoTrashStart.NeedsSecondConfirmation -> updateReviewing { it.copy(busy = false, askSecondConfirmation = true) }
                is PhotoTrashStart.Refused -> updateReviewing { it.copy(busy = false, refusal = start.violations) }
            }
        }
    }

    private suspend fun finishTrash(batchId: String, granted: Boolean) {
        val result = runCatchingNonCancel { executor.finishTrash(batchId, granted) }
        if (result != null && result.succeeded > 0) {
            draftPlans.remove(planId)
            _uiState.value = PhotoReviewUiState.Trashed(result)
            scanScheduler.scanNow(forceFull = false)
        } else {
            // Declined in Android's dialog, or nothing could be moved: back to review, unchanged.
            updateReviewing { it.copy(busy = false, failed = granted) }
        }
    }

    private suspend fun finishRestore(batchId: String, granted: Boolean) {
        val trashed = _uiState.value as? PhotoReviewUiState.Trashed ?: return
        val result = runCatchingNonCancel { executor.finishRestore(batchId, granted) }
        if (result != null && result.succeeded > 0) {
            _uiState.value = PhotoReviewUiState.Undone(result)
            scanScheduler.scanNow(forceFull = false)
        } else {
            _uiState.value = trashed.copy(undoing = false)
        }
    }

    private inline fun updateReviewing(transform: (PhotoReviewUiState.Reviewing) -> PhotoReviewUiState.Reviewing) {
        _uiState.update { if (it is PhotoReviewUiState.Reviewing) transform(it) else it }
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
