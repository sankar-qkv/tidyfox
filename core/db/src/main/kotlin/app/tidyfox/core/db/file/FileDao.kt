package app.tidyfox.core.db.file

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import app.tidyfox.core.model.file.IndexStatus
import kotlinx.coroutines.flow.Flow

/** "Live" below means neither trashed nor archived: a file the user still sees in place. */
@Dao
internal interface FileDao {

    /**
     * Live files under [prefix]: what a scan of that folder or volume compares
     * against. `substr` rather than LIKE, because `_` and `%` are common in
     * file names and are LIKE wildcards.
     */
    @Query(
        """
        SELECT id, path, size_bytes, date_modified FROM file
        WHERE is_trashed = 0 AND is_archived = 0 AND substr(path, 1, length(:prefix)) = :prefix
        """,
    )
    suspend fun liveStamps(prefix: String): List<FileStampRow>

    /** Never REPLACE: that would delete the old row and, with it, the file's extracted text. */
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(rows: List<FileEntity>): List<Long>

    @Query(
        """
        UPDATE file SET size_bytes = :sizeBytes, date_modified = :dateModified,
            content_hash = NULL, index_status = :indexStatus, read_attempts = 0
        WHERE id = :id
        """,
    )
    suspend fun markChanged(id: Long, sizeBytes: Long, dateModified: Long, indexStatus: IndexStatus)

    @Query("DELETE FROM file WHERE id IN (:ids)")
    suspend fun delete(ids: List<Long>)

    @Query("SELECT * FROM file WHERE id IN (:ids) ORDER BY id")
    suspend fun findByIds(ids: List<Long>): List<FileEntity>

    @Query("SELECT * FROM file WHERE path = :path")
    suspend fun findByPath(path: String): FileEntity?

    /** A row left at a path a file is about to take: its file is gone (the move would have failed otherwise). */
    @Query("DELETE FROM file WHERE path = :path AND id != :id")
    suspend fun deleteOtherAt(path: String, id: Long)

    @Query(
        """
        UPDATE file SET path = :path, name = :name, ext = :ext, folder = :folder,
            is_trashed = :trashed, is_archived = :archived
        WHERE id = :id
        """,
    )
    suspend fun relocate(id: Long, path: String, name: String, ext: String, folder: String, trashed: Boolean, archived: Boolean)

    @Query(
        """
        SELECT ext, COUNT(*) AS file_count, COALESCE(SUM(size_bytes), 0) AS total_bytes FROM file
        WHERE is_trashed = 0 AND is_archived = 0 GROUP BY ext
        """,
    )
    fun observeExtTotals(): Flow<List<ExtTotalRow>>

    @Query(
        """
        SELECT * FROM file WHERE is_trashed = 0 AND is_archived = 0
        ORDER BY size_bytes DESC, id LIMIT :limit
        """,
    )
    fun observeLargest(limit: Int): Flow<List<FileEntity>>

    /** Live files, newest first: the hand-picking list. */
    @Query(
        """
        SELECT * FROM file WHERE is_trashed = 0 AND is_archived = 0
        ORDER BY date_modified DESC, id DESC
        """,
    )
    fun observeLive(): Flow<List<FileEntity>>
}
