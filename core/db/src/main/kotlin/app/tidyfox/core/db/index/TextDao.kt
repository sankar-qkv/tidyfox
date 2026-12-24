package app.tidyfox.core.db.index

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import app.tidyfox.core.db.file.FileEntity
import app.tidyfox.core.model.file.IndexStatus
import kotlinx.coroutines.flow.Flow

/** Every doc column, prefixed "doc_" for a nullable [Embedded] doc next to `file.*`. */
internal const val DOC_COLUMNS = """
    doc.file_id AS doc_file_id, doc.page_count AS doc_page_count, doc.has_text_layer AS doc_has_text_layer,
    doc.ocr_pages AS doc_ocr_pages, doc.title AS doc_title, doc.title_source AS doc_title_source,
    doc.title_candidates AS doc_title_candidates, doc.key_phrases AS doc_key_phrases, doc.language AS doc_language,
    doc.summary AS doc_summary, doc.char_count AS doc_char_count, doc.extractor_version AS doc_extractor_version,
    doc.extracted_at AS doc_extracted_at, doc.extract_millis AS doc_extract_millis
"""

/** Files whose text was read: the ones with a preview card. */
private const val HAS_TEXT = "file.index_status IN ('TEXT', 'NEEDS_OCR', 'DONE')"

private const val LIVE = "file.is_trashed = 0 AND file.is_archived = 0"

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

    /**
     * Marks a pending file FAILED and counts the attempt, only if it still
     * has the size and time the caller saw. Returns 0 if it changed.
     */
    @Query(
        """
        UPDATE file SET index_status = 'FAILED', read_attempts = read_attempts + 1
        WHERE id = :id AND size_bytes = :sizeBytes AND date_modified = :dateModified AND index_status = 'PENDING'
        """,
    )
    suspend fun claim(id: Long, sizeBytes: Long, dateModified: Long): Int

    @Query("UPDATE file SET read_attempts = :attempts WHERE id = :id")
    suspend fun setAttempts(id: Long, attempts: Int)

    /** Live files with scanned pages still to read, newest first; files OCR gave up on are left out. */
    @Query(
        """
        SELECT * FROM file WHERE index_status = 'NEEDS_OCR' AND read_attempts < :maxAttempts AND $LIVE
        ORDER BY date_modified DESC, id DESC LIMIT :limit
        """,
    )
    suspend fun needingOcr(limit: Int, maxAttempts: Int): List<FileEntity>

    @Query("SELECT COUNT(*) FROM file WHERE index_status = 'NEEDS_OCR' AND read_attempts < :maxAttempts AND $LIVE")
    suspend fun needingOcrCount(maxAttempts: Int): Int

    /** Counts an OCR attempt on a file still waiting for it, unchanged since the caller saw it. */
    @Query(
        """
        UPDATE file SET read_attempts = read_attempts + 1
        WHERE id = :id AND size_bytes = :sizeBytes AND date_modified = :dateModified
            AND index_status = 'NEEDS_OCR' AND read_attempts < :maxAttempts
        """,
    )
    suspend fun claimOcr(id: Long, sizeBytes: Long, dateModified: Long, maxAttempts: Int): Int

    @Query("UPDATE file SET read_attempts = MAX(read_attempts - 1, 0) WHERE id = :id")
    suspend fun uncountAttempt(id: Long)

    /** Files whose last read was cut short (the app was killed) go back to the queue, up to [maxAttempts] tries. */
    @Query("UPDATE file SET index_status = 'PENDING' WHERE index_status = 'FAILED' AND read_attempts < :maxAttempts AND $LIVE")
    suspend fun requeueInterrupted(maxAttempts: Int): Int

    /**
     * Sends files read by an older extractor back to the queue, with a fresh
     * count of attempts. Their old text stays until replaced. Failed files
     * stay failed: one that breaks the reader would otherwise be retried on
     * every run.
     */
    @Query(
        """
        UPDATE file SET index_status = 'PENDING', read_attempts = 0
        WHERE index_status IN ('TEXT', 'NEEDS_OCR', 'DONE')
            AND id IN (SELECT file_id FROM doc WHERE extractor_version < :version)
        """,
    )
    suspend fun requeueOutdated(version: Int): Int

    /** [requeueOutdated] for some file types only. */
    @Query(
        """
        UPDATE file SET index_status = 'PENDING', read_attempts = 0
        WHERE index_status IN ('TEXT', 'NEEDS_OCR', 'DONE') AND ext IN (:exts)
            AND id IN (SELECT file_id FROM doc WHERE extractor_version < :version)
        """,
    )
    suspend fun requeueOutdatedOf(version: Int, exts: Set<String>): Int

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

    /** What the labelling job needs for every live file with text. */
    @Query(
        """
        SELECT file.id AS file_id, file.name AS name, doc.page_count AS page_count, doc.char_count AS char_count,
            doc.title_candidates AS title_candidates
        FROM doc JOIN file ON file.id = doc.file_id
        WHERE $LIVE AND $HAS_TEXT
        ORDER BY file.id
        """,
    )
    suspend fun labelRows(): List<LabelRow>

    @Query(
        """
        SELECT COUNT(*) FROM doc JOIN file ON file.id = doc.file_id
        WHERE doc.key_phrases IS NULL AND $LIVE AND $HAS_TEXT
        """,
    )
    suspend fun unlabelledCount(): Int

    @Query("UPDATE doc SET title = :title, title_source = :titleSource WHERE file_id = :fileId")
    suspend fun setTitle(fileId: Long, title: String, titleSource: String)

    @Query("UPDATE doc SET key_phrases = :keyPhrases WHERE file_id = :fileId")
    suspend fun setKeyPhrases(fileId: Long, keyPhrases: String)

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
        SELECT file.*, $DOC_COLUMNS
        FROM file LEFT JOIN doc ON doc.file_id = file.id
        WHERE $LIVE AND file.index_status IN ('TEXT', 'NEEDS_OCR', 'DONE', 'FAILED')
        ORDER BY doc.extracted_at IS NULL, doc.extracted_at DESC, file.id DESC LIMIT :limit
        """,
    )
    fun observeIndexed(limit: Int): Flow<List<FileWithDoc>>

    /** Files with a preview card, newest first. */
    @Query(
        """
        SELECT file.*, $DOC_COLUMNS
        FROM file JOIN doc ON doc.file_id = file.id
        WHERE $LIVE AND $HAS_TEXT
        ORDER BY file.date_modified DESC, file.id DESC LIMIT :limit
        """,
    )
    fun observeDocuments(limit: Int): Flow<List<FileWithDoc>>

    @Query("SELECT file.*, $DOC_COLUMNS FROM file LEFT JOIN doc ON doc.file_id = file.id WHERE file.id = :fileId")
    fun observeFile(fileId: Long): Flow<FileWithDoc?>
}

internal data class StatusCountRow(
    @ColumnInfo(name = "status") val status: IndexStatus,
    @ColumnInfo(name = "file_count") val fileCount: Int,
)

internal data class FileWithDoc(
    @Embedded val file: FileEntity,
    @Embedded(prefix = "doc_") val doc: DocEntity?,
)

internal data class LabelRow(
    @ColumnInfo(name = "file_id") val fileId: Long,
    @ColumnInfo(name = "name") val name: String,
    @ColumnInfo(name = "page_count") val pageCount: Int,
    @ColumnInfo(name = "char_count") val charCount: Int,
    @ColumnInfo(name = "title_candidates") val titleCandidates: String?,
)
