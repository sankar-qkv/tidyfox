package app.tidyfox.photos.scan

import android.content.ContentResolver
import android.content.Context
import android.database.Cursor
import android.os.Bundle
import android.provider.MediaStore
import android.provider.MediaStore.Files.FileColumns
import app.tidyfox.core.model.photo.MediaItem

/**
 * Reads images and videos from MediaStore. Pages use keyset paging
 * (`_id > last id`), which stays correct if rows change between pages,
 * unlike OFFSET paging.
 */
internal class MediaStoreSource(private val context: Context) : MediaSource {

    private val resolver: ContentResolver = context.contentResolver

    override suspend fun volumeNames(): Set<String> = MediaStore.getExternalVolumeNames(context)

    override suspend fun version(volumeName: String): String = MediaStore.getVersion(context, volumeName)

    override suspend fun generation(volumeName: String): Long = MediaStore.getGeneration(context, volumeName)

    override suspend fun readPages(
        volumeName: String,
        afterGeneration: Long?,
        pageSize: Int,
        onPage: suspend (List<MediaItem>) -> Unit,
    ) {
        val collection = MediaStore.Files.getContentUri(volumeName)
        var lastId = -1L
        while (true) {
            val rows = resolver.query(collection, PROJECTION, queryArgs(lastId, afterGeneration, pageSize), null)
                ?.use { cursor -> readRows(cursor, volumeName) }
                .orEmpty()
            if (rows.isEmpty()) return

            onPage(rows.mapNotNull(MediaRow::toMediaItem))
            lastId = rows.last().id
            if (rows.size < pageSize) return
        }
    }

    private fun queryArgs(afterId: Long, afterGeneration: Long?, pageSize: Int): Bundle {
        val selection = buildString {
            append("${FileColumns.MEDIA_TYPE} IN (${FileColumns.MEDIA_TYPE_IMAGE}, ${FileColumns.MEDIA_TYPE_VIDEO})")
            append(" AND ${FileColumns._ID} > ?")
            if (afterGeneration != null) append(" AND ${FileColumns.GENERATION_MODIFIED} > ?")
        }
        val selectionArgs = listOfNotNull(afterId.toString(), afterGeneration?.toString()).toTypedArray()
        return Bundle().apply {
            putString(ContentResolver.QUERY_ARG_SQL_SELECTION, selection)
            putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, selectionArgs)
            putString(ContentResolver.QUERY_ARG_SQL_SORT_ORDER, "${FileColumns._ID} ASC")
            putInt(ContentResolver.QUERY_ARG_LIMIT, pageSize)
            putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_INCLUDE)
        }
    }

    private fun readRows(cursor: Cursor, volumeName: String): List<MediaRow> {
        val id = cursor.getColumnIndexOrThrow(FileColumns._ID)
        val mediaType = cursor.getColumnIndexOrThrow(FileColumns.MEDIA_TYPE)
        val relativePath = cursor.getColumnIndexOrThrow(FileColumns.RELATIVE_PATH)
        val displayName = cursor.getColumnIndexOrThrow(FileColumns.DISPLAY_NAME)
        val mimeType = cursor.getColumnIndexOrThrow(FileColumns.MIME_TYPE)
        val size = cursor.getColumnIndexOrThrow(FileColumns.SIZE)
        val dateAdded = cursor.getColumnIndexOrThrow(FileColumns.DATE_ADDED)
        val dateModified = cursor.getColumnIndexOrThrow(FileColumns.DATE_MODIFIED)
        val dateTaken = cursor.getColumnIndexOrThrow(FileColumns.DATE_TAKEN)
        val width = cursor.getColumnIndexOrThrow(FileColumns.WIDTH)
        val height = cursor.getColumnIndexOrThrow(FileColumns.HEIGHT)
        val isFavorite = cursor.getColumnIndexOrThrow(FileColumns.IS_FAVORITE)
        val isTrashed = cursor.getColumnIndexOrThrow(FileColumns.IS_TRASHED)

        return buildList(cursor.count) {
            while (cursor.moveToNext()) {
                add(
                    MediaRow(
                        volumeName = volumeName,
                        id = cursor.getLong(id),
                        mediaStoreType = cursor.getInt(mediaType),
                        relativePath = cursor.stringOrNull(relativePath),
                        displayName = cursor.stringOrNull(displayName),
                        mimeType = cursor.stringOrNull(mimeType),
                        sizeBytes = cursor.longOrNull(size),
                        dateAddedSeconds = cursor.longOrNull(dateAdded),
                        dateModifiedSeconds = cursor.longOrNull(dateModified),
                        dateTakenMillis = cursor.longOrNull(dateTaken),
                        width = cursor.intOrNull(width),
                        height = cursor.intOrNull(height),
                        isFavorite = cursor.intOrNull(isFavorite),
                        isTrashed = cursor.intOrNull(isTrashed),
                    ),
                )
            }
        }
    }

    private fun Cursor.stringOrNull(index: Int): String? = if (isNull(index)) null else getString(index)
    private fun Cursor.longOrNull(index: Int): Long? = if (isNull(index)) null else getLong(index)
    private fun Cursor.intOrNull(index: Int): Int? = if (isNull(index)) null else getInt(index)

    private companion object {
        val PROJECTION = arrayOf(
            FileColumns._ID,
            FileColumns.MEDIA_TYPE,
            FileColumns.RELATIVE_PATH,
            FileColumns.DISPLAY_NAME,
            FileColumns.MIME_TYPE,
            FileColumns.SIZE,
            FileColumns.DATE_ADDED,
            FileColumns.DATE_MODIFIED,
            FileColumns.DATE_TAKEN,
            FileColumns.WIDTH,
            FileColumns.HEIGHT,
            FileColumns.IS_FAVORITE,
            FileColumns.IS_TRASHED,
        )
    }
}
