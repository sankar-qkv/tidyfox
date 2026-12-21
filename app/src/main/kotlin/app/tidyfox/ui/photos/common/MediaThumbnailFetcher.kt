package app.tidyfox.ui.photos.common

import android.content.ContentResolver
import android.provider.MediaStore
import android.util.Size
import coil3.ImageLoader
import coil3.Uri
import coil3.asImage
import coil3.decode.DataSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.request.Options
import coil3.size.pxOrElse
import coil3.toAndroidUri

/**
 * Loads MediaStore items through Android's own thumbnail cache. It is faster
 * than decoding full photos, and works for videos too, which Coil cannot
 * decode by itself. Other uris fall through to Coil's default loaders.
 */
internal class MediaThumbnailFetcher(
    private val resolver: ContentResolver,
    private val uri: android.net.Uri,
    private val size: Size,
) : Fetcher {

    override suspend fun fetch(): FetchResult = ImageFetchResult(
        image = resolver.loadThumbnail(uri, size, null).asImage(),
        isSampled = true,
        dataSource = DataSource.DISK,
    )

    class Factory : Fetcher.Factory<Uri> {
        override fun create(data: Uri, options: Options, imageLoader: ImageLoader): Fetcher? {
            if (data.scheme != ContentResolver.SCHEME_CONTENT || data.authority != MediaStore.AUTHORITY) return null
            val width = options.size.width.pxOrElse { DEFAULT_PX }
            val height = options.size.height.pxOrElse { DEFAULT_PX }
            return MediaThumbnailFetcher(
                resolver = options.context.contentResolver,
                uri = data.toAndroidUri(),
                size = Size(width.coerceIn(1, MAX_PX), height.coerceIn(1, MAX_PX)),
            )
        }
    }

    private companion object {
        const val DEFAULT_PX = 256
        const val MAX_PX = 1024
    }
}
