package app.tidyfox.scanner

import app.tidyfox.core.common.StorageRoots
import app.tidyfox.core.db.FileIndex
import app.tidyfox.core.db.ScanChanges
import app.tidyfox.core.model.file.FileItem
import app.tidyfox.scanner.access.FileAccess
import app.tidyfox.scanner.access.FileAccessChecker
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Clock
import java.time.Duration
import java.time.Instant

/** What one scan did. */
data class FileScanResult(
    val access: FileAccess,
    val filesSeen: Int,
    val added: Int,
    val changed: Int,
    val removed: Int,
    val finishedAt: Instant,
    val duration: Duration,
)

/**
 * Brings the `file` table in line with storage. Incremental by path, size and
 * modified time: unchanged files are not touched, so their extracted text
 * stays. Read-only: it never changes a file.
 *
 * The index always shows what the current access can see:
 * - All-files access: every mounted volume is walked. Rows from picked
 *   folders are dropped, since they now duplicate real paths. Rows on a
 *   volume that is not mounted (an SD card taken out) are kept.
 * - Picked folders only: each folder is walked; rows outside every granted
 *   folder are dropped, including real paths left from all-files access the
 *   user has since taken away.
 * - No access: nothing changes.
 */
class FileScanner internal constructor(
    private val index: FileIndex,
    private val roots: StorageRoots,
    private val accessChecker: FileAccessChecker,
    private val walker: FileWalker,
    private val pickedWalker: PickedFolderWalker,
    private val clock: Clock,
    private val ioDispatcher: CoroutineDispatcher,
) {
    private val lock = Mutex()

    /** Runs one scan; a second caller waits for the first to finish instead of scanning alongside it. */
    suspend fun scan(): FileScanResult = lock.withLock { withContext(ioDispatcher) { scanLocked() } }

    private suspend fun scanLocked(): FileScanResult {
        val started = clock.instant()
        val context = currentCoroutineContext()
        val isCancelled = { !context.isActive }
        val access = accessChecker.current()
        var seen = 0
        var total = ScanChanges()

        suspend fun apply(changes: ScanChanges) {
            // A walk cut short returns a partial list; never let it remove rows.
            context.ensureActive()
            index.applyScan(changes)
            total = ScanChanges(total.added + changes.added, total.changed + changes.changed, total.removedIds + changes.removedIds)
        }

        when (access) {
            FileAccess.ALL_FILES -> {
                for (volume in roots.volumes()) {
                    val found = walker.walk(volume, isCancelled)
                    seen += found.size
                    apply(diff(index.liveStamps(volume.path + File.separator), found))
                }
                apply(ScanChanges(removedIds = index.liveStamps(FileItem.CONTENT_SCHEME).map { it.id }))
            }
            FileAccess.PICKED_FOLDERS -> {
                val folders = accessChecker.pickedFolders()
                for (folder in folders) {
                    val found = pickedWalker.walk(folder, isCancelled)
                    seen += found.size
                    apply(diff(index.liveStamps(folder.documentPrefix), found))
                }
                val outside = index.liveStamps("").filter { row -> folders.none { row.path.startsWith(it.documentPrefix) } }
                apply(ScanChanges(removedIds = outside.map { it.id }))
            }
            FileAccess.NONE -> Unit
        }

        val finished = clock.instant()
        return FileScanResult(
            access = access,
            filesSeen = seen,
            added = total.added.size,
            changed = total.changed.size,
            removed = total.removedIds.size,
            finishedAt = finished,
            duration = Duration.between(started, finished),
        )
    }
}
