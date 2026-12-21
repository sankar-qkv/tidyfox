package app.tidyfox.photos.scan

import app.tidyfox.core.model.photo.MediaItem

/**
 * Read-only view of the phone's media. The real one is [MediaStoreSource];
 * tests use a fake so the sync logic in [MediaScanner] runs on the JVM.
 */
internal interface MediaSource {

    /** Storage volumes to scan, e.g. "external_primary" and an SD card's id. */
    suspend fun volumeNames(): Set<String>

    /** MediaStore's version for a volume; when it changes, generations restart. */
    suspend fun version(volumeName: String): String

    /** The volume's current generation: every change gets a higher number. */
    suspend fun generation(volumeName: String): Long

    /**
     * Calls [onPage] with images and videos on [volumeName], ordered by id, at
     * most [pageSize] at a time. Trashed items are included so the index knows
     * about them. With [afterGeneration] set, returns only rows changed after
     * that generation; otherwise returns every row.
     */
    suspend fun readPages(
        volumeName: String,
        afterGeneration: Long?,
        pageSize: Int,
        onPage: suspend (List<MediaItem>) -> Unit,
    )
}
