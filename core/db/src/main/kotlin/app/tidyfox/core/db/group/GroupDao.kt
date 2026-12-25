package app.tidyfox.core.db.group

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import app.tidyfox.core.db.file.FileEntity
import app.tidyfox.core.db.index.DocEntity
import app.tidyfox.core.db.index.DocVecEntity
import app.tidyfox.core.db.index.LIVE_WITH_TEXT
import kotlinx.coroutines.flow.Flow

private const val LIVE = "file.is_trashed = 0 AND file.is_archived = 0"

private const val SUBJECT_ROWS =
    """
    SELECT file_group.id, file_group.auto_label, file_group.user_label, COUNT(*) AS file_count,
        SUM(file.size_bytes) AS total_bytes, MIN(file.date_modified) AS oldest, MAX(file.date_modified) AS newest
    FROM file_group JOIN group_member ON group_member.group_id = file_group.id JOIN file ON file.id = group_member.file_id
    WHERE file_group.kind = 'SUBJECT' AND $LIVE
    """

@Dao
internal interface GroupDao {

    @Query(
        """
        SELECT (SELECT COALESCE(MAX(extracted_at), 0) FROM doc) || ':' || (SELECT COUNT(*) || ':' || COALESCE(MAX(id), 0) FROM chunk) || ':' ||
            (SELECT COUNT(*) FROM chunk_vec)
        """,
    )
    suspend fun textStamp(): String

    @Query(
        """
        SELECT file.id, file.name, doc.title, file.ext, file.folder, file.date_modified, file.is_favorite, file.content_hash,
            COALESCE(doc.page_count, 0) AS page_count, (doc.file_id IS NOT NULL AND $LIVE_WITH_TEXT) AS has_text
        FROM file LEFT JOIN doc ON doc.file_id = file.id WHERE $LIVE ORDER BY file.id
        """,
    )
    suspend fun inputs(): List<InputRow>

    @Query(
        """
        SELECT * FROM file WHERE $LIVE AND content_hash IS NULL AND size_bytes > 0
            AND size_bytes IN (SELECT size_bytes FROM file WHERE $LIVE GROUP BY size_bytes HAVING COUNT(*) > 1)
        """,
    )
    suspend fun unhashedSizeTwins(): List<FileEntity>

    @Query("UPDATE file SET content_hash = :sha256 WHERE id = :id AND size_bytes = :sizeBytes AND date_modified = :modified")
    suspend fun setContentHash(id: Long, sizeBytes: Long, modified: Long, sha256: String)

    @Query(
        """
        SELECT file_group.id AS group_id, file_group.auto_label, file_group.user_label IS NOT NULL AS named, group_member.file_id
        FROM file_group JOIN group_member ON group_member.group_id = file_group.id JOIN file ON file.id = group_member.file_id
        WHERE file_group.kind = 'SUBJECT' AND $LIVE
        """,
    )
    suspend fun savedSubjects(): List<SavedMemberRow>

    @Insert
    suspend fun insertGroup(group: FileGroupEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMembers(members: List<GroupMemberEntity>)

    @Query("UPDATE file_group SET auto_label = :name WHERE id = :id")
    suspend fun setAutoLabel(id: Long, name: String): Int

    @Query("UPDATE file_group SET user_label = :name WHERE id = :id")
    suspend fun setUserLabel(id: Long, name: String?)

    /** Files in the trash stay in their subject, so putting one back also puts it back there. */
    @Query("DELETE FROM group_member WHERE file_id IN (SELECT id FROM file WHERE $LIVE)")
    suspend fun clearLiveMembers()

    @Query("DELETE FROM file_group WHERE kind <> 'SUBJECT'")
    suspend fun deleteCopyGroups()

    @Query(
        """
        DELETE FROM file_group WHERE user_label IS NULL
            AND NOT EXISTS (SELECT 1 FROM group_member WHERE group_member.group_id = file_group.id)
        """,
    )
    suspend fun deleteEmptyGroups()

    /** A changed file may no longer be a copy of anything; its set is worked out again. */
    @Query("DELETE FROM file_group WHERE kind <> 'SUBJECT' AND id IN (SELECT group_id FROM group_member WHERE file_id IN (:fileIds))")
    suspend fun deleteCopyGroupsOf(fileIds: List<Long>)

    @Query("DELETE FROM doc_vec")
    suspend fun clearVectors()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertVectors(vectors: List<DocVecEntity>)

    @Query("SELECT id FROM file")
    suspend fun fileIds(): List<Long>

    @Query("SELECT doc_vec.* FROM doc_vec JOIN file ON file.id = doc_vec.file_id WHERE $LIVE")
    suspend fun vectors(): List<DocVecEntity>

    @Query("$SUBJECT_ROWS GROUP BY file_group.id ORDER BY file_count DESC, file_group.id")
    fun observeSubjects(): Flow<List<SubjectRow>>

    @Query("$SUBJECT_ROWS AND file_group.id = :id GROUP BY file_group.id")
    fun observeSubject(id: Long): Flow<SubjectRow?>

    @Query(
        """
        SELECT group_member.group_id, group_member.score, group_member.reason, file.*, doc.file_id AS doc_file_id,
            doc.page_count AS doc_page_count, doc.has_text_layer AS doc_has_text_layer, doc.ocr_pages AS doc_ocr_pages,
            doc.title AS doc_title, doc.title_source AS doc_title_source, doc.title_candidates AS doc_title_candidates,
            doc.key_phrases AS doc_key_phrases, doc.language AS doc_language, doc.summary AS doc_summary,
            doc.char_count AS doc_char_count, doc.extractor_version AS doc_extractor_version,
            doc.extracted_at AS doc_extracted_at, doc.extract_millis AS doc_extract_millis
        FROM group_member JOIN file_group ON file_group.id = group_member.group_id
            JOIN file ON file.id = group_member.file_id LEFT JOIN doc ON doc.file_id = file.id
        WHERE file_group.kind = :kind AND $LIVE AND (:groupId IS NULL OR file_group.id = :groupId)
        ORDER BY file.date_modified DESC, file.id DESC
        """,
    )
    fun observeMembers(kind: String, groupId: Long? = null): Flow<List<MemberRow>>
}

internal data class InputRow(
    @ColumnInfo(name = "id") val id: Long,
    @ColumnInfo(name = "name") val name: String,
    @ColumnInfo(name = "title") val title: String?,
    @ColumnInfo(name = "ext") val ext: String,
    @ColumnInfo(name = "folder") val folder: String,
    @ColumnInfo(name = "date_modified") val dateModified: Long,
    @ColumnInfo(name = "is_favorite") val isFavorite: Boolean,
    @ColumnInfo(name = "content_hash") val contentHash: String?,
    @ColumnInfo(name = "page_count") val pageCount: Int,
    @ColumnInfo(name = "has_text") val hasText: Boolean,
)

internal data class SavedMemberRow(
    @ColumnInfo(name = "group_id") val groupId: Long,
    @ColumnInfo(name = "auto_label") val autoLabel: String,
    @ColumnInfo(name = "named") val named: Boolean,
    @ColumnInfo(name = "file_id") val fileId: Long,
)

internal data class SubjectRow(
    @ColumnInfo(name = "id") val id: Long,
    @ColumnInfo(name = "auto_label") val autoLabel: String,
    @ColumnInfo(name = "user_label") val userLabel: String?,
    @ColumnInfo(name = "file_count") val fileCount: Int,
    @ColumnInfo(name = "total_bytes") val totalBytes: Long,
    @ColumnInfo(name = "oldest") val oldest: Long,
    @ColumnInfo(name = "newest") val newest: Long,
)

internal data class MemberRow(
    @ColumnInfo(name = "group_id") val groupId: Long,
    @ColumnInfo(name = "score") val score: Float,
    @ColumnInfo(name = "reason") val reason: String,
    @Embedded val file: FileEntity,
    @Embedded(prefix = "doc_") val doc: DocEntity?,
)
