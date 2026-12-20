package app.tidyfox.ui.home

import app.tidyfox.core.model.BucketTotal
import app.tidyfox.core.model.MediaItem
import app.tidyfox.core.model.MediaType
import app.tidyfox.core.model.TypeTotal

sealed interface HomeUiState {

    /** Before the database has answered for the first time. */
    data object Loading : HomeUiState

    /** The index is empty and a scan is running: the first scan after access was granted. */
    data object FirstScan : HomeUiState

    /** The index is empty and nothing is scanning: no photos or videos on the phone. */
    data object Empty : HomeUiState

    data class Overview(
        val totalBytes: Long,
        val totalFiles: Int,
        val photos: TypeTotal?,
        val videos: TypeTotal?,
        /** Non-empty buckets, largest first. */
        val buckets: List<BucketTotal>,
        /** Largest files first. */
        val largest: List<MediaItem>,
        /** A rescan is under way; totals may still change. */
        val isScanning: Boolean,
    ) : HomeUiState {
        /** Share of the total a bucket takes, 0..1, for its bar. */
        fun shareOf(bucket: BucketTotal): Float =
            if (totalBytes <= 0) 0f else (bucket.totalBytes.toDouble() / totalBytes).toFloat().coerceIn(0f, 1f)
    }
}

/** Combines the index's live queries into one screen state. Pure, so it is tested directly. */
internal fun buildHomeUiState(
    buckets: List<BucketTotal>,
    types: List<TypeTotal>,
    largest: List<MediaItem>,
    isScanning: Boolean,
): HomeUiState {
    val nonEmpty = buckets.filter { it.fileCount > 0 }.sortedByDescending { it.totalBytes }
    val totalFiles = nonEmpty.sumOf { it.fileCount }
    if (totalFiles == 0) {
        return if (isScanning) HomeUiState.FirstScan else HomeUiState.Empty
    }
    return HomeUiState.Overview(
        totalBytes = nonEmpty.sumOf { it.totalBytes },
        totalFiles = totalFiles,
        photos = types.firstOrNull { it.type == MediaType.IMAGE },
        videos = types.firstOrNull { it.type == MediaType.VIDEO },
        buckets = nonEmpty,
        largest = largest,
        isScanning = isScanning,
    )
}
