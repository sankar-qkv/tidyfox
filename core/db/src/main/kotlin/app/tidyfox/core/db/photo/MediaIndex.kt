package app.tidyfox.core.db.photo

import app.tidyfox.core.model.photo.BucketTotal
import app.tidyfox.core.model.photo.MediaItem
import app.tidyfox.core.model.photo.ScanState
import app.tidyfox.core.model.photo.TypeTotal
import kotlinx.coroutines.flow.Flow

/**
 * The file index: every file the scanner has seen, and where each scan
 * stopped. This is the only public entry point to the database; Room
 * entities and DAOs stay internal to :core:db.
 */
interface MediaIndex {

    /** Ids of every indexed file, trashed ones included. */
    suspend fun allIds(): Set<Long>

    suspend fun count(): Int

    suspend fun find(id: Long): MediaItem?

    suspend fun scanState(volumeName: String): ScanState?

    /**
     * Writes one batch of scan results in a single transaction: the upserts,
     * the removals and the new scan states (one per volume) are saved
     * together or not at all, so a crash mid-scan never records progress that
     * was not actually stored.
     *
     * Adding a file that is already indexed replaces its row.
     */
    suspend fun applyScan(
        upserts: List<MediaItem>,
        removedIds: Collection<Long> = emptyList(),
        newStates: Collection<ScanState> = emptyList(),
    )

    /** Per-bucket totals of non-trashed files, largest first; updates live. */
    fun observeBucketTotals(): Flow<List<BucketTotal>>

    /** Per-type totals of non-trashed files, largest first; updates live. */
    fun observeTypeTotals(): Flow<List<TypeTotal>>

    /** The [limit] largest non-trashed files, largest first; updates live. */
    fun observeLargest(limit: Int): Flow<List<MediaItem>>

    /** The indexed files among [ids], in no particular order; unknown ids are skipped. */
    suspend fun findAll(ids: Collection<Long>): List<MediaItem>

    /**
     * Marks files trashed or restored right after an action, so screens update
     * at once. The next scan then refreshes every other field from MediaStore.
     */
    suspend fun setTrashed(ids: Collection<Long>, trashed: Boolean)

    /** Every non-trashed file, newest first; updates live. */
    fun observeLibrary(): Flow<List<MediaItem>>
}
