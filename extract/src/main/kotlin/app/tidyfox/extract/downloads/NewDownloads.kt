package app.tidyfox.extract.downloads

import app.tidyfox.core.db.FileNotes
import app.tidyfox.core.model.file.DownloadFolders
import app.tidyfox.core.model.file.FileItem
import app.tidyfox.core.model.file.FileKind
import app.tidyfox.core.model.file.IndexStatus
import java.time.Clock
import java.time.Duration
import java.time.Instant

/** Told when there are new files to ask the user about. The app shows the question. */
fun interface NewDownloadsListener {
    suspend fun onNewDownloads()
}

/**
 * Picks out documents that were just downloaded or received, once they have
 * been read and so have a title. Files from before the first run are never
 * asked about.
 */
class NewDownloads internal constructor(
    private val notes: FileNotes,
    private val lastSeen: LastSeen,
    private val listener: NewDownloadsListener,
    private val clock: Clock,
) {

    /** The id of the newest file already looked at; null before the first run. */
    internal interface LastSeen {
        fun get(): Long?
        fun set(id: Long)
    }

    suspend fun notice() {
        val last = lastSeen.get() ?: return lastSeen.set(notes.newestFileId())
        // A file still waiting to be read, and everything after it, is for the next run.
        val read = notes.filesAfter(last).takeWhile { it.indexStatus != IndexStatus.PENDING }
        if (read.isEmpty()) return
        val now = clock.instant()
        val new = read.filter { isNewDownload(it, now) }.map { it.id }
        if (new.isNotEmpty()) notes.notice(new, now)
        lastSeen.set(read.last().id)
        if (new.isNotEmpty()) listener.onNewDownloads()
    }

    /** An old file is not a new download: it was copied, unpacked or moved here. */
    private fun isNewDownload(file: FileItem, now: Instant): Boolean =
        file.kind != FileKind.OTHER && DownloadFolders.receives(file.folder) && file.dateModified.isAfter(now.minus(RECENT))

    private companion object {
        val RECENT: Duration = Duration.ofDays(7)
    }
}
