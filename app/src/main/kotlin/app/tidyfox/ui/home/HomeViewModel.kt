package app.tidyfox.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.tidyfox.core.db.FileIndex
import app.tidyfox.core.db.GroupIndex
import app.tidyfox.core.model.file.FileItem
import app.tidyfox.core.model.file.FileKind
import app.tidyfox.core.model.file.KindTotal
import app.tidyfox.scanner.FileScanResult
import app.tidyfox.scanner.work.FileScanScheduler
import app.tidyfox.ui.groups.isOld
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import java.time.Clock
import javax.inject.Inject

/** What the home cards say about groups; a card with nothing behind it is not shown. */
data class HomeGroups(
    val subjectCount: Int = 0,
    val copyCount: Int = 0,
    val copyBytes: Long = 0,
    val oldCount: Int = 0,
    val oldBytes: Long = 0,
)

/** The storage overview: totals by kind, the largest files, and how the last scan went. */
data class HomeUiState(
    val totals: List<KindTotal> = emptyList(),
    val largest: List<FileItem> = emptyList(),
    val isScanning: Boolean = false,
    val lastScan: FileScanResult? = null,
    val groups: HomeGroups = HomeGroups(),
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
class HomeViewModel @Inject constructor(
    index: FileIndex,
    groupIndex: GroupIndex,
    scanScheduler: FileScanScheduler,
    clock: Clock,
) : ViewModel() {

    private val groups = combine(groupIndex.observeSubjects(), groupIndex.observeCopySets()) { subjects, sets ->
        val copies = sets.flatMap { it.copies }
        val old = subjects.filter { it.isOld(clock) }
        HomeGroups(subjects.size, copies.size, copies.sumOf { it.doc.file.sizeBytes }, old.size, old.sumOf { it.totalBytes })
    }

    val uiState: StateFlow<HomeUiState> = combine(
        index.observeKindTotals(),
        index.observeLargest(LARGEST_COUNT),
        scanScheduler.isScanning,
        scanScheduler.lastScan,
        groups,
    ) { totals, largest, scanning, last, groups ->
        HomeUiState(totals, largest, scanning, last, groups, loading = false)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())

    private companion object {
        const val LARGEST_COUNT = 20
    }
}
