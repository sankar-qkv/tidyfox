package app.tidyfox.core.db.photo

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/**
 * Queries on the `media` table. Totals and lists skip trashed files, which
 * the user has already chosen to remove.
 *
 * Callers pass at most [MAX_BIND_PARAMS] ids to [deleteByIds]; Android 11's
 * SQLite allows 999 bound parameters per statement.
 */
@Dao
internal interface MediaDao {

    @Upsert
    suspend fun upsert(items: List<MediaEntity>)

    @Query("DELETE FROM media WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>)

    @Query("SELECT id FROM media")
    suspend fun allIds(): List<Long>

    @Query("SELECT COUNT(*) FROM media")
    suspend fun count(): Int

    @Query("SELECT * FROM media WHERE id = :id")
    suspend fun findById(id: Long): MediaEntity?

    @Query(
        """
        SELECT bucket, COUNT(*) AS file_count, COALESCE(SUM(size_bytes), 0) AS total_bytes
        FROM media
        WHERE is_trashed = 0
        GROUP BY bucket
        ORDER BY total_bytes DESC
        """,
    )
    fun observeBucketTotals(): Flow<List<BucketTotalRow>>

    @Query(
        """
        SELECT media_type, COUNT(*) AS file_count, COALESCE(SUM(size_bytes), 0) AS total_bytes
        FROM media
        WHERE is_trashed = 0
        GROUP BY media_type
        ORDER BY total_bytes DESC
        """,
    )
    fun observeTypeTotals(): Flow<List<TypeTotalRow>>

    /** Ties on size are broken by id so the order is stable between scans. */
    @Query("SELECT * FROM media WHERE is_trashed = 0 ORDER BY size_bytes DESC, id ASC LIMIT :limit")
    fun observeLargest(limit: Int): Flow<List<MediaEntity>>

    @Query("SELECT * FROM media WHERE id IN (:ids)")
    suspend fun findByIds(ids: List<Long>): List<MediaEntity>

    @Query("UPDATE media SET is_trashed = :trashed WHERE id IN (:ids)")
    suspend fun setTrashed(ids: List<Long>, trashed: Boolean)

    /**
     * Every non-trashed file, newest first. Files without a capture date sort
     * by when they were added; ties break by id so the order is stable.
     */
    @Query(
        """
        SELECT * FROM media WHERE is_trashed = 0
        ORDER BY COALESCE(date_taken, date_added) DESC, id DESC
        """,
    )
    fun observeLibrary(): Flow<List<MediaEntity>>

    companion object {
        const val MAX_BIND_PARAMS = 900
    }
}
