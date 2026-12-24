package app.tidyfox.core.db.index

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

internal const val LIVE_WITH_TEXT =
    "file.is_trashed = 0 AND file.is_archived = 0 AND file.index_status IN ('TEXT', 'NEEDS_OCR', 'DONE')"

@Dao
internal interface SearchDao {

    @Query(
        """
        SELECT file.id FROM file
        WHERE $LIVE_WITH_TEXT AND EXISTS (
            SELECT 1 FROM chunk LEFT JOIN chunk_vec ON chunk_vec.chunk_id = chunk.id
            WHERE chunk.file_id = file.id AND chunk_vec.chunk_id IS NULL
        )
        ORDER BY file.date_modified DESC, file.id DESC LIMIT 1
        """,
    )
    suspend fun nextFileWithoutVectors(): Long?

    /** Copies of a document have the same page and character counts; the text itself is compared before reuse. */
    @Query(
        """
        INSERT OR IGNORE INTO chunk_vec (chunk_id, vector, scale)
        SELECT chunk.id, chunk_vec.vector, chunk_vec.scale
        FROM doc
        JOIN doc AS twin ON twin.page_count = doc.page_count AND twin.char_count = doc.char_count AND twin.file_id <> doc.file_id
        JOIN chunk ON chunk.file_id = doc.file_id
        JOIN chunk AS same ON same.file_id = twin.file_id AND same.page = chunk.page
            AND same.ordinal = chunk.ordinal AND same.text = chunk.text
        JOIN chunk_vec ON chunk_vec.chunk_id = same.id
        WHERE doc.file_id = :fileId
        """,
    )
    suspend fun copyVectorsFromCopies(fileId: Long)

    @Query("SELECT COUNT(*) FROM chunk JOIN chunk_vec ON chunk_vec.chunk_id = chunk.id WHERE chunk.file_id = :fileId")
    suspend fun vectorCount(fileId: Long): Int

    @Query(
        """
        SELECT chunk.* FROM chunk LEFT JOIN chunk_vec ON chunk_vec.chunk_id = chunk.id
        WHERE chunk.file_id = :fileId AND chunk_vec.chunk_id IS NULL
        ORDER BY chunk.ordinal LIMIT :limit
        """,
    )
    suspend fun chunksWithoutVectors(fileId: Long, limit: Int): List<ChunkEntity>

    @Query("SELECT id FROM chunk WHERE id IN (:ids)")
    suspend fun existing(ids: List<Long>): List<Long>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertVectors(vectors: List<ChunkVecEntity>)

    @Query(
        """
        SELECT COUNT(chunk_vec.chunk_id) AS done, COUNT(*) AS total
        FROM chunk JOIN file ON file.id = chunk.file_id LEFT JOIN chunk_vec ON chunk_vec.chunk_id = chunk.id
        WHERE $LIVE_WITH_TEXT
        """,
    )
    fun observeProgress(): Flow<ProgressRow>

    @Query("SELECT COUNT(*) AS vector_count, COALESCE(MAX(chunk_id), 0) AS last_chunk_id FROM chunk_vec")
    suspend fun stamp(): StampRow

    @Query(
        """
        SELECT chunk_vec.chunk_id AS chunk_id, chunk.file_id AS file_id, chunk_vec.vector AS vector, chunk_vec.scale AS scale
        FROM chunk_vec JOIN chunk ON chunk.id = chunk_vec.chunk_id
        WHERE chunk_vec.chunk_id > :afterChunkId ORDER BY chunk_vec.chunk_id LIMIT :limit
        """,
    )
    suspend fun vectors(afterChunkId: Long, limit: Int): List<VectorRow>

    @Query(
        """
        SELECT chunk.id AS chunk_id, chunk.file_id AS file_id, matchinfo(chunk_fts, 'pcnalx') AS match_info
        FROM chunk_fts JOIN chunk ON chunk.id = chunk_fts.rowid JOIN file ON file.id = chunk.file_id
        WHERE chunk_fts MATCH :query AND $LIVE_WITH_TEXT
        """,
    )
    suspend fun matches(query: String): List<MatchRow>

    @Query("SELECT * FROM chunk WHERE id IN (:ids)")
    suspend fun chunks(ids: List<Long>): List<ChunkEntity>
}

internal data class ProgressRow(@ColumnInfo(name = "done") val done: Int, @ColumnInfo(name = "total") val total: Int)

internal data class StampRow(
    @ColumnInfo(name = "vector_count") val count: Int,
    @ColumnInfo(name = "last_chunk_id") val lastChunkId: Long,
)

internal class VectorRow(
    @ColumnInfo(name = "chunk_id") val chunkId: Long,
    @ColumnInfo(name = "file_id") val fileId: Long,
    @ColumnInfo(name = "vector", typeAffinity = ColumnInfo.BLOB) val vector: ByteArray,
    @ColumnInfo(name = "scale") val scale: Float,
)

internal class MatchRow(
    @ColumnInfo(name = "chunk_id") val chunkId: Long,
    @ColumnInfo(name = "file_id") val fileId: Long,
    @ColumnInfo(name = "match_info", typeAffinity = ColumnInfo.BLOB) val matchInfo: ByteArray,
)
