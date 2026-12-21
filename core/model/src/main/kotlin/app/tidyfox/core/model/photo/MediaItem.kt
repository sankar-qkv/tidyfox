package app.tidyfox.core.model.photo

import java.time.Instant

/**
 * One file on the phone, as the scanner last saw it.
 *
 * Mirrors a row of the `media` table. Dates follow what Android records:
 * there is a modified date but no "last opened" date, so the app must never
 * claim a file was not opened.
 */
data class MediaItem(
    /** MediaStore row id; stable for the life of the file. */
    val id: Long,
    /** Content URI as a string, e.g. "content://media/external/images/media/42". */
    val uri: String,
    /** Folder relative to the storage root, as MediaStore reports it, e.g. "DCIM/Camera/". */
    val relativePath: String,
    val displayName: String,
    val mimeType: String,
    val sizeBytes: Long,
    /** When the file first appeared in MediaStore. */
    val dateAdded: Instant,
    /** When the file's contents last changed. */
    val dateModified: Instant,
    /** When the photo or video was captured (EXIF or container metadata), if known. */
    val dateTaken: Instant?,
    /** Pixel width, for images and videos; null when unknown. */
    val width: Int?,
    /** Pixel height, for images and videos; null when unknown. */
    val height: Int?,
    val bucket: Bucket,
    /** Starred in the phone's gallery. Favorites are never suggested for removal. */
    val isFavorite: Boolean,
    /** In the system trash (MediaStore IS_TRASHED). */
    val isTrashed: Boolean,
) {
    val type: MediaType get() = MediaType.fromMimeType(mimeType)
}
