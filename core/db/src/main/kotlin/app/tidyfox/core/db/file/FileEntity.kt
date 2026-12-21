package app.tidyfox.core.db.file

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import app.tidyfox.core.model.file.IndexStatus

/**
 * One row per file in shared storage; the scanner keeps it in sync.
 *
 * [path] is unique. For a trashed file it is the file's place in the trash
 * folder; for a file archived into a zip it is `<zip path>!/<entry>`, a place
 * no scan can reach. Both keep the extracted text, so an undo needs no
 * re-indexing, and leave the original path free for a new file.
 */
@Entity(
    tableName = "file",
    indices = [
        Index("path", unique = true),
        Index("ext"),
        Index("size_bytes"),
        Index("date_modified"),
        Index("index_status"),
    ],
)
internal data class FileEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id") val id: Long,
    @ColumnInfo(name = "path") val path: String,
    @ColumnInfo(name = "name") val name: String,
    @ColumnInfo(name = "ext") val ext: String,
    @ColumnInfo(name = "folder") val folder: String,
    @ColumnInfo(name = "size_bytes") val sizeBytes: Long,
    @ColumnInfo(name = "date_modified") val dateModified: Long,
    @ColumnInfo(name = "content_hash") val contentHash: String?,
    @ColumnInfo(name = "index_status") val indexStatus: IndexStatus,
    @ColumnInfo(name = "is_favorite") val isFavorite: Boolean,
    @ColumnInfo(name = "is_archived") val isArchived: Boolean,
    @ColumnInfo(name = "is_trashed") val isTrashed: Boolean,
    /** Reads started and not finished; see [app.tidyfox.core.db.TextIndex]. */
    @ColumnInfo(name = "read_attempts", defaultValue = "0") val readAttempts: Int = 0,
)

/** The columns a scan compares: enough to tell new, changed and gone files apart. */
internal data class FileStampRow(
    @ColumnInfo(name = "id") val id: Long,
    @ColumnInfo(name = "path") val path: String,
    @ColumnInfo(name = "size_bytes") val sizeBytes: Long,
    @ColumnInfo(name = "date_modified") val dateModified: Long,
)

internal data class ExtTotalRow(
    @ColumnInfo(name = "ext") val ext: String,
    @ColumnInfo(name = "file_count") val fileCount: Int,
    @ColumnInfo(name = "total_bytes") val totalBytes: Long,
)
