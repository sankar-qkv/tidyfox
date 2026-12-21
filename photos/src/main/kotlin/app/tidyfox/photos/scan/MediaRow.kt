package app.tidyfox.photos.scan

import app.tidyfox.core.model.photo.BucketClassifier
import app.tidyfox.core.model.photo.MediaItem
import java.time.Instant

/**
 * One MediaStore row exactly as read, every column nullable because
 * MediaStore does not guarantee any of them. [toMediaItem] turns it into a
 * clean [MediaItem]; keeping that step free of Android classes lets it be
 * tested on the JVM.
 */
internal data class MediaRow(
    val volumeName: String,
    val id: Long,
    /** MediaStore.Files.FileColumns.MEDIA_TYPE. */
    val mediaStoreType: Int,
    val relativePath: String?,
    val displayName: String?,
    val mimeType: String?,
    val sizeBytes: Long?,
    /** MediaStore stores DATE_ADDED and DATE_MODIFIED in seconds. */
    val dateAddedSeconds: Long?,
    val dateModifiedSeconds: Long?,
    /** DATE_TAKEN is in milliseconds; 0 means unknown. */
    val dateTakenMillis: Long?,
    val width: Int?,
    val height: Int?,
    val isFavorite: Int?,
    val isTrashed: Int?,
) {

    /** Returns null for rows that are not images or videos. */
    fun toMediaItem(): MediaItem? {
        val collection = when (mediaStoreType) {
            MEDIA_TYPE_IMAGE -> "images"
            MEDIA_TYPE_VIDEO -> "video"
            else -> return null
        }
        val path = relativePath.orEmpty()
        return MediaItem(
            id = id,
            // Same form as MediaStore.Images.Media.getContentUri(volume) + id.
            uri = "content://media/$volumeName/$collection/media/$id",
            relativePath = path,
            displayName = displayName.orEmpty(),
            mimeType = mimeType?.takeIf { it.isNotBlank() }
                ?: if (mediaStoreType == MEDIA_TYPE_IMAGE) "image/*" else "video/*",
            sizeBytes = sizeBytes?.coerceAtLeast(0) ?: 0,
            dateAdded = Instant.ofEpochSecond(dateAddedSeconds ?: 0),
            dateModified = Instant.ofEpochSecond(dateModifiedSeconds ?: dateAddedSeconds ?: 0),
            dateTaken = dateTakenMillis?.takeIf { it > 0 }?.let(Instant::ofEpochMilli),
            width = width?.takeIf { it > 0 },
            height = height?.takeIf { it > 0 },
            bucket = BucketClassifier.classify(path),
            isFavorite = isFavorite == 1,
            isTrashed = isTrashed == 1,
        )
    }

    companion object {
        // Values of MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE and _VIDEO.
        const val MEDIA_TYPE_IMAGE = 1
        const val MEDIA_TYPE_VIDEO = 3
    }
}
