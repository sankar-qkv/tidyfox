package app.tidyfox.actions

import android.content.Context
import android.media.MediaScannerConnection

/** Tells Android's media index that files appeared or disappeared, so other apps stop showing stale entries. */
internal fun interface MediaScanNotifier {
    fun changed(paths: List<String>)
}

internal class AndroidMediaScanNotifier(private val context: Context) : MediaScanNotifier {
    override fun changed(paths: List<String>) {
        if (paths.isEmpty()) return
        MediaScannerConnection.scanFile(context, paths.distinct().toTypedArray(), null, null)
    }
}
