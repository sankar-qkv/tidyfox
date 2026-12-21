package app.tidyfox.core.db.photo

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import app.tidyfox.core.model.photo.Bucket
import app.tidyfox.core.model.photo.MediaType

/**
 * One row per file the scanner has seen. Dates are epoch milliseconds.
 *
 * `media_type` duplicates what the MIME type says, so per-type totals are a
 * plain GROUP BY instead of string matching.
 */
@Entity(
    tableName = "media",
    indices = [
        Index("bucket"),
        Index("size_bytes"),
        Index("date_taken"),
    ],
)
internal data class MediaEntity(
    @PrimaryKey
    @ColumnInfo(name = "id") val id: Long,
    @ColumnInfo(name = "uri") val uri: String,
    @ColumnInfo(name = "relative_path") val relativePath: String,
    @ColumnInfo(name = "display_name") val displayName: String,
    @ColumnInfo(name = "mime_type") val mimeType: String,
    @ColumnInfo(name = "media_type") val mediaType: MediaType,
    @ColumnInfo(name = "size_bytes") val sizeBytes: Long,
    @ColumnInfo(name = "date_added") val dateAdded: Long,
    @ColumnInfo(name = "date_modified") val dateModified: Long,
    @ColumnInfo(name = "date_taken") val dateTaken: Long?,
    @ColumnInfo(name = "width") val width: Int?,
    @ColumnInfo(name = "height") val height: Int?,
    @ColumnInfo(name = "bucket") val bucket: Bucket,
    @ColumnInfo(name = "is_favorite") val isFavorite: Boolean,
    @ColumnInfo(name = "is_trashed") val isTrashed: Boolean,
)

/** Result row of a per-bucket total query. */
internal data class BucketTotalRow(
    @ColumnInfo(name = "bucket") val bucket: Bucket,
    @ColumnInfo(name = "file_count") val fileCount: Int,
    @ColumnInfo(name = "total_bytes") val totalBytes: Long,
)

/** Result row of a per-type total query. */
internal data class TypeTotalRow(
    @ColumnInfo(name = "media_type") val mediaType: MediaType,
    @ColumnInfo(name = "file_count") val fileCount: Int,
    @ColumnInfo(name = "total_bytes") val totalBytes: Long,
)
