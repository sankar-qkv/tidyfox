package app.tidyfox.core.db.index

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Fts4
import androidx.room.FtsOptions
import androidx.room.Index
import androidx.room.PrimaryKey
import app.tidyfox.core.db.file.FileEntity

/**
 * What the preview card shows for one file. Filled by the indexing job,
 * then labelled: [title] is picked from [titleCandidates] and
 * [keyPhrases] filled once the library is read; a null
 * [keyPhrases] means "not labelled yet". The summary arrives in v1.1.
 * [ocrPages] lists 1-based page numbers with no text layer, comma-separated.
 * [titleCandidates] is one "SOURCE<tab>text" per line; [keyPhrases] one phrase per line.
 */
@Entity(
    tableName = "doc",
    foreignKeys = [
        ForeignKey(entity = FileEntity::class, parentColumns = ["id"], childColumns = ["file_id"], onDelete = ForeignKey.CASCADE),
    ],
)
internal data class DocEntity(
    @PrimaryKey
    @ColumnInfo(name = "file_id") val fileId: Long,
    @ColumnInfo(name = "page_count") val pageCount: Int,
    @ColumnInfo(name = "has_text_layer") val hasTextLayer: Boolean,
    @ColumnInfo(name = "ocr_pages") val ocrPages: String,
    @ColumnInfo(name = "title") val title: String?,
    @ColumnInfo(name = "title_source") val titleSource: String?,
    @ColumnInfo(name = "title_candidates") val titleCandidates: String?,
    @ColumnInfo(name = "key_phrases") val keyPhrases: String?,
    @ColumnInfo(name = "language") val language: String?,
    @ColumnInfo(name = "summary") val summary: String?,
    @ColumnInfo(name = "char_count") val charCount: Int,
    @ColumnInfo(name = "extractor_version") val extractorVersion: Int,
    @ColumnInfo(name = "extracted_at") val extractedAt: Long,
    @ColumnInfo(name = "extract_millis") val extractMillis: Long,
)

/** About 300 tokens of text, with the 1-based page it came from. */
@Entity(
    tableName = "chunk",
    foreignKeys = [
        ForeignKey(entity = FileEntity::class, parentColumns = ["id"], childColumns = ["file_id"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("file_id", "page")],
)
internal data class ChunkEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id") val id: Long,
    @ColumnInfo(name = "file_id") val fileId: Long,
    @ColumnInfo(name = "page") val page: Int,
    @ColumnInfo(name = "ordinal") val ordinal: Int,
    @ColumnInfo(name = "text") val text: String,
    @ColumnInfo(name = "token_count") val tokenCount: Int,
)

/**
 * Keyword index over [ChunkEntity.text]; rowid is the chunk id. FTS4 because
 * Android's own SQLite does not reliably ship FTS5 on every
 * device. External content: Room keeps it in sync with triggers.
 * unicode61 so notes mixing English and Indian scripts split into words.
 */
@Fts4(contentEntity = ChunkEntity::class, tokenizer = FtsOptions.TOKENIZER_UNICODE61)
@Entity(tableName = "chunk_fts")
internal data class ChunkFtsEntity(
    @ColumnInfo(name = "text") val text: String,
)

/** One embedding per chunk, int8 with a per-vector scale, for search. */
@Entity(
    tableName = "chunk_vec",
    foreignKeys = [
        ForeignKey(entity = ChunkEntity::class, parentColumns = ["id"], childColumns = ["chunk_id"], onDelete = ForeignKey.CASCADE),
    ],
)
internal data class ChunkVecEntity(
    @PrimaryKey
    @ColumnInfo(name = "chunk_id") val chunkId: Long,
    @ColumnInfo(name = "vector", typeAffinity = ColumnInfo.BLOB) val vector: ByteArray,
    @ColumnInfo(name = "scale") val scale: Float,
)

/** One float32 vector per document for groups and "more like this", plus its MinHash. */
@Entity(
    tableName = "doc_vec",
    foreignKeys = [
        ForeignKey(entity = FileEntity::class, parentColumns = ["id"], childColumns = ["file_id"], onDelete = ForeignKey.CASCADE),
    ],
)
internal data class DocVecEntity(
    @PrimaryKey
    @ColumnInfo(name = "file_id") val fileId: Long,
    @ColumnInfo(name = "vector", typeAffinity = ColumnInfo.BLOB) val vector: ByteArray?,
    @ColumnInfo(name = "minhash", typeAffinity = ColumnInfo.BLOB) val minhash: ByteArray?,
)
