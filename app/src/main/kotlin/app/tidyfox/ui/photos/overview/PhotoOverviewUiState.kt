package app.tidyfox.ui.photos.overview

import app.tidyfox.core.model.photo.BucketTotal
import app.tidyfox.core.model.photo.MediaItem
import app.tidyfox.core.model.photo.MediaType
import app.tidyfox.core.model.photo.TypeTotal

sealed interface PhotoOverviewUiState {

    /** Before the database has answered for the first time. */
    data object Loading : PhotoOverviewUiState

    /** The index is empty and a scan is running: the first scan after access was granted. */
    data object FirstScan : PhotoOverviewUiState

    /** The index is empty and nothing is scanning: no photos or videos on the phone. */
    data object Empty : PhotoOverviewUiState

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
    ) : PhotoOverviewUiState {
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
): PhotoOverviewUiState {
    val nonEmpty = buckets.filter { it.fileCount > 0 }.sortedByDescending { it.totalBytes }
    val totalFiles = nonEmpty.sumOf { it.fileCount }
    if (totalFiles == 0) {
        return if (isScanning) PhotoOverviewUiState.FirstScan else PhotoOverviewUiState.Empty
    }
    return PhotoOverviewUiState.Overview(
        totalBytes = nonEmpty.sumOf { it.totalBytes },
        totalFiles = totalFiles,
        photos = types.firstOrNull { it.type == MediaType.IMAGE },
        videos = types.firstOrNull { it.type == MediaType.VIDEO },
        buckets = nonEmpty,
        largest = largest,
        isScanning = isScanning,
    )
}
