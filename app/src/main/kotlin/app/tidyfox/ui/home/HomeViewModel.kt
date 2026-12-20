package app.tidyfox.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.tidyfox.core.db.MediaIndex
import app.tidyfox.scanner.work.ScanScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/**
 * Storage overview: live totals from the index plus scan progress. The
 * screen fills in while the first scan runs, because every page the scanner
 * stores updates these queries.
 */
@HiltViewModel
class HomeViewModel @Inject constructor(
    index: MediaIndex,
    scanScheduler: ScanScheduler,
) : ViewModel() {

    val uiState: StateFlow<HomeUiState> = combine(
        index.observeBucketTotals(),
        index.observeTypeTotals(),
        index.observeLargest(LARGEST_FILES_SHOWN),
        scanScheduler.isScanning,
        ::buildHomeUiState,
    ).stateIn(
        scope = viewModelScope,
        // Keep queries alive across a rotation, stop them soon after the screen leaves.
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = HomeUiState.Loading,
    )

    companion object {
        const val LARGEST_FILES_SHOWN = 20
        private const val STOP_TIMEOUT_MILLIS = 5_000L
    }
}
