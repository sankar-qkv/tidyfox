package app.tidyfox.core.db.index

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import app.tidyfox.core.db.file.FileEntity
import app.tidyfox.core.model.file.IndexStatus
import kotlinx.coroutines.flow.Flow

@Dao
internal interface TextDao {

    /** Live files waiting to be read, newest first: recent notes matter most. */
    @Query(
        """
        SELECT * FROM file WHERE index_status = 'PENDING' AND is_trashed = 0 AND is_archived = 0
        ORDER BY date_modified DESC, id DESC LIMIT :limit
        """,
    )
    suspend fun pending(limit: Int): List<FileEntity>

    /**
     * Moves a pending file to [status] only if it still has the size and time
     * the caller saw. Returns the number of rows changed: 0 means the file
     * changed or went away in the meantime.
     */
    @Query(
        """
        UPDATE file SET index_status = :status
        WHERE id = :id AND size_bytes = :sizeBytes AND date_modified = :dateModified AND index_status = :expected
        """,
    )
    suspend fun setStatusIf(id: Long, sizeBytes: Long, dateModified: Long, expected: IndexStatus, status: IndexStatus): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDoc(doc: DocEntity)

    @Insert
    suspend fun insertChunks(chunks: List<ChunkEntity>)

    @Query("DELETE FROM chunk WHERE file_id IN (:fileIds)")
    suspend fun deleteChunks(fileIds: List<Long>)

    @Query("DELETE FROM doc WHERE file_id IN (:fileIds)")
    suspend fun deleteDocs(fileIds: List<Long>)

    @Query("SELECT * FROM doc WHERE file_id = :fileId")
    suspend fun doc(fileId: Long): DocEntity?

    @Query("SELECT * FROM chunk WHERE file_id = :fileId ORDER BY ordinal")
    suspend fun chunks(fileId: Long): List<ChunkEntity>

    @Query(
        """
        SELECT index_status AS status, COUNT(*) AS file_count FROM file
        WHERE is_trashed = 0 AND is_archived = 0 GROUP BY index_status
        """,
    )
    fun observeStatusCounts(): Flow<List<StatusCountRow>>

    /** Files that went through the job (or failed in it), most recently read first. */
    @Query(
        """
        SELECT file.*, doc.page_count AS doc_page_count, doc.ocr_pages AS doc_ocr_pages, doc.title AS doc_title,
            doc.char_count AS doc_char_count, doc.extractor_version AS doc_extractor_version,
            doc.extracted_at AS doc_extracted_at, doc.extract_millis AS doc_extract_millis
        FROM file LEFT JOIN doc ON doc.file_id = file.id
        WHERE file.is_trashed = 0 AND file.is_archived = 0 AND file.index_status IN ('TEXT', 'NEEDS_OCR', 'DONE', 'FAILED')
        ORDER BY doc.extracted_at IS NULL, doc.extracted_at DESC, file.id DESC LIMIT :limit
        """,
    )
    fun observeIndexed(limit: Int): Flow<List<IndexedRow>>
}

internal data class StatusCountRow(
    @androidx.room.ColumnInfo(name = "status") val status: IndexStatus,
    @androidx.room.ColumnInfo(name = "file_count") val fileCount: Int,
)

internal data class IndexedRow(
    @androidx.room.Embedded val file: FileEntity,
    @androidx.room.ColumnInfo(name = "doc_page_count") val pageCount: Int?,
    @androidx.room.ColumnInfo(name = "doc_ocr_pages") val ocrPages: String?,
    @androidx.room.ColumnInfo(name = "doc_title") val title: String?,
    @androidx.room.ColumnInfo(name = "doc_char_count") val charCount: Int?,
    @androidx.room.ColumnInfo(name = "doc_extractor_version") val extractorVersion: Int?,
    @androidx.room.ColumnInfo(name = "doc_extracted_at") val extractedAt: Long?,
    @androidx.room.ColumnInfo(name = "doc_extract_millis") val extractMillis: Long?,
)
