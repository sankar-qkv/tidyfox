package app.tidyfox.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.tidyfox.core.db.FileIndex
import app.tidyfox.core.model.file.FileItem
import app.tidyfox.core.model.file.FileKind
import app.tidyfox.core.model.file.KindTotal
import app.tidyfox.scanner.FileScanResult
import app.tidyfox.scanner.work.FileScanScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/** The storage overview: totals by kind, the largest files, and how the last scan went. */
data class HomeUiState(
    val totals: List<KindTotal> = emptyList(),
    val largest: List<FileItem> = emptyList(),
    val isScanning: Boolean = false,
    val lastScan: FileScanResult? = null,
    val loading: Boolean = true,
) {
    val fileCount: Int get() = totals.sumOf { it.fileCount }
    val totalBytes: Long get() = totals.sumOf { it.totalBytes }

    /** Every kind, in a fixed order, with zero for kinds the phone has none of. */
    val rows: List<KindTotal>
        get() = FileKind.entries.map { kind -> totals.firstOrNull { it.kind == kind } ?: KindTotal(kind, 0, 0) }

    /** Nothing indexed yet and the first scan still running. */
    val firstScan: Boolean get() = fileCount == 0 && lastScan == null
}

@HiltViewModel
class HomeViewModel @Inject constructor(index: FileIndex, scanScheduler: FileScanScheduler) : ViewModel() {

    val uiState: StateFlow<HomeUiState> = combine(
        index.observeKindTotals(),
        index.observeLargest(LARGEST_COUNT),
        scanScheduler.isScanning,
        scanScheduler.lastScan,
    ) { totals, largest, scanning, last ->
        HomeUiState(totals, largest, scanning, last, loading = false)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())

    private companion object {
        const val LARGEST_COUNT = 20
    }
}
