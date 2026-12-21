package app.tidyfox.core.db.photo

import app.tidyfox.core.model.photo.Bucket
import app.tidyfox.core.model.photo.MediaItem
import java.time.Instant

/** Builds a [MediaItem] with sensible defaults so each test sets only what it checks. */
internal fun testMedia(
    id: Long,
    sizeBytes: Long = 1_000,
    bucket: Bucket = Bucket.CAMERA,
    mimeType: String = "image/jpeg",
    isTrashed: Boolean = false,
    isFavorite: Boolean = false,
    displayName: String = "IMG_$id.jpg",
    dateTaken: Instant? = Instant.parse("2026-06-01T10:00:00Z"),
) = MediaItem(
    id = id,
    uri = "content://media/external/images/media/$id",
    relativePath = "DCIM/Camera/",
    displayName = displayName,
    mimeType = mimeType,
    sizeBytes = sizeBytes,
    dateAdded = Instant.parse("2026-06-01T10:00:05Z"),
    dateModified = Instant.parse("2026-06-01T10:00:05Z"),
    dateTaken = dateTaken,
    width = 4000,
    height = 3000,
    bucket = bucket,
    isFavorite = isFavorite,
    isTrashed = isTrashed,
)
