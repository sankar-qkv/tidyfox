package app.tidyfox.ui.preview

import app.tidyfox.core.model.file.FileItem
import app.tidyfox.extract.DocumentThumbnails
import coil3.ImageLoader
import coil3.asImage
import coil3.decode.DataSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.key.Keyer
import coil3.request.Options
import coil3.size.pxOrElse
import kotlinx.coroutines.runInterruptible
import java.util.concurrent.ConcurrentHashMap

/** What to load: a document's first-page picture, or one [page] of a PDF at full width. */
data class DocThumbnail(val file: FileItem, val page: Int? = null)

/**
 * Loads [DocThumbnail]s through [DocumentThumbnails]. Pictures live only in
 * Coil's memory cache: Tidyfox writes no files outside the actions module,
 * and drawing a first page takes tens of milliseconds. Files with no picture
 * are remembered for the life of the process, so they are not opened again
 * on every scroll.
 */
internal class DocThumbnailFetcher(
    private val thumbnails: DocumentThumbnails,
    private val missing: MutableSet<String>,
    private val data: DocThumbnail,
    private val widthPx: Int,
) : Fetcher {

    override suspend fun fetch(): FetchResult = runInterruptible {
        val key = keyOf(data)
        if (key in missing) throw NoThumbnailException()
        val page = data.page
        val bitmap = if (page == null) thumbnails.render(data.file, widthPx) else thumbnails.renderPage(data.file, page, widthPx)
        if (bitmap == null) {
            missing += key
            throw NoThumbnailException()
        }
        ImageFetchResult(image = bitmap.asImage(), isSampled = true, dataSource = DataSource.DISK)
    }

    /** The card shows the file's type instead. */
    class NoThumbnailException : Exception("No thumbnail")

    class Factory(private val thumbnails: DocumentThumbnails) : Fetcher.Factory<DocThumbnail> {
        private val missing: MutableSet<String> = ConcurrentHashMap.newKeySet()

        override fun create(data: DocThumbnail, options: Options, imageLoader: ImageLoader): Fetcher {
            val width = options.size.width.pxOrElse { DEFAULT_PX }
            return DocThumbnailFetcher(thumbnails, missing, data, bucket(width))
        }
    }

    /** Memory-cache key: the same file at the same size and version is the same picture. */
    class Key : Keyer<DocThumbnail> {
        override fun key(data: DocThumbnail, options: Options): String = "doc-thumb:" + keyOf(data)
    }

    private companion object {
        const val DEFAULT_PX = 320

        fun keyOf(data: DocThumbnail) = with(data.file) { "$id:$sizeBytes:${dateModified.epochSecond}:${data.page ?: "card"}" }

        /** A few fixed widths, so list and detail views do not each draw their own size. */
        fun bucket(px: Int): Int = when {
            px <= 240 -> 240
            px <= 480 -> 480
            px <= 960 -> 960
            else -> 1440
        }
    }
}
