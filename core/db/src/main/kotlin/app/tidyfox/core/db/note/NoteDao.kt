package app.tidyfox.core.db.note

import androidx.room.Dao
import androidx.room.Query
import app.tidyfox.core.db.file.FileEntity
import app.tidyfox.core.db.index.DOC_COLUMNS
import kotlinx.coroutines.flow.Flow

@Dao
internal interface NoteDao {

    /** Gives files an empty note if they have none; ids of files that are gone are skipped. */
    @Query(
        """
        INSERT OR IGNORE INTO file_note (file_id, noticed_at, keep_until, modified_when_set, is_reminded, keeps_name)
        SELECT id, NULL, NULL, NULL, 0, 0 FROM file WHERE id IN (:ids)
        """,
    )
    suspend fun ensure(ids: List<Long>)

    @Query("UPDATE file_note SET noticed_at = :at WHERE file_id IN (:ids)")
    suspend fun setNoticed(ids: List<Long>, at: Long?)

    @Query(
        """
        UPDATE file_note SET keep_until = :day, is_reminded = 0, noticed_at = NULL,
            modified_when_set = CASE WHEN :day IS NULL THEN NULL ELSE (SELECT date_modified FROM file WHERE id = file_id) END
        WHERE file_id = :id
        """,
    )
    suspend fun setKeepUntil(id: Long, day: Long?)

    @Query("UPDATE file_note SET is_reminded = 1 WHERE file_id IN (:ids)")
    suspend fun setReminded(ids: List<Long>)

    @Query("UPDATE file_note SET keeps_name = 1 WHERE file_id = :id")
    suspend fun setKeepsName(id: Long)

    @Query(
        """
        SELECT file.*, $DOC_COLUMNS, file_note.file_id AS note_file_id, file_note.noticed_at AS note_noticed_at,
            file_note.keep_until AS note_keep_until, file_note.modified_when_set AS note_modified_when_set,
            file_note.is_reminded AS note_is_reminded, file_note.keeps_name AS note_keeps_name
        FROM file_note JOIN file ON file.id = file_note.file_id LEFT JOIN doc ON doc.file_id = file.id
        WHERE file.is_trashed = 0 AND file.is_archived = 0 ORDER BY file.id DESC
        """,
    )
    fun observeLive(): Flow<List<NotedRow>>

    @Query("SELECT COALESCE(MAX(id), 0) FROM file")
    suspend fun newestFileId(): Long

    @Query("SELECT * FROM file WHERE id > :id AND is_trashed = 0 AND is_archived = 0 ORDER BY id")
    suspend fun filesAfter(id: Long): List<FileEntity>
}
