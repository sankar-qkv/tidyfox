package app.tidyfox.actions.photos.mediastore

import android.content.ContentResolver
import android.content.Context
import android.content.IntentSender
import android.os.Bundle
import android.provider.MediaStore
import androidx.core.net.toUri
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

internal class AndroidMediaStoreGateway(
    context: Context,
    private val ioDispatcher: CoroutineDispatcher,
) : MediaStoreGateway {

    private val resolver: ContentResolver = context.contentResolver

    override fun trashRequest(uris: List<String>, trash: Boolean): IntentSender {
        require(uris.isNotEmpty()) { "A trash request needs at least one file" }
        return MediaStore.createTrashRequest(resolver, uris.map(String::toUri), trash).intentSender
    }

    override suspend fun trashState(uris: Collection<String>): Map<String, Boolean> = withContext(ioDispatcher) {
        val wanted = uris.mapNotNull { uri -> MediaUri.parse(uri)?.let { it to uri } }.toMap()
        val result = HashMap<String, Boolean>(wanted.size)
        wanted.keys.groupBy { it.volume }.forEach { (volume, files) ->
            files.chunked(MAX_IDS_PER_QUERY).forEach { chunk ->
                queryTrashed(volume, chunk.map { it.id }).forEach { (id, trashed) ->
                    wanted[MediaUri(volume, id)]?.let { result[it] = trashed }
                }
            }
        }
        result
    }

    /** Reads `is_trashed` for [ids], including trashed rows, which MediaStore hides by default. */
    private fun queryTrashed(volume: String, ids: List<Long>): Map<Long, Boolean> {
        val args = Bundle().apply {
            putString(
                ContentResolver.QUERY_ARG_SQL_SELECTION,
                "${MediaStore.MediaColumns._ID} IN (${ids.joinToString(",") { "?" }})",
            )
            putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, ids.map(Long::toString).toTypedArray())
            putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_INCLUDE)
        }
        val projection = arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.IS_TRASHED)
        val found = HashMap<Long, Boolean>(ids.size)
        resolver.query(MediaStore.Files.getContentUri(volume), projection, args, null)?.use { cursor ->
            while (cursor.moveToNext()) {
                found[cursor.getLong(0)] = cursor.getInt(1) == 1
            }
        }
        return found
    }

    private companion object {
        const val MAX_IDS_PER_QUERY = 900
    }
}

/** A MediaStore item uri, `content://media/<volume>/<images|video|file>/media/<id>`, taken apart. */
internal data class MediaUri(val volume: String, val id: Long) {
    companion object {
        fun parse(uri: String): MediaUri? {
            val parsed = uri.toUri()
            if (parsed.scheme != ContentResolver.SCHEME_CONTENT || parsed.authority != MediaStore.AUTHORITY) return null
            val segments = parsed.pathSegments
            val volume = segments.firstOrNull() ?: return null
            val id = segments.lastOrNull()?.toLongOrNull() ?: return null
            return MediaUri(volume, id)
        }
    }
}
