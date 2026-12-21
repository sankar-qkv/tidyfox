package app.tidyfox.actions

import app.tidyfox.core.common.StorageRoots
import app.tidyfox.core.db.ActionJournal
import app.tidyfox.core.model.ActionType
import app.tidyfox.core.model.JournalState
import app.tidyfox.core.model.JournalTarget
import java.io.File
import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes
import java.time.Clock
import java.time.Instant

/**
 * The one place in the app that removes files for good, and only inside
 * `Tidyfox/.trash/`: a batch folder goes once its last change is older than
 * [TRASH_RETENTION]. A source test allows file deletion in this file only.
 *
 * A batch folder with no journal rows (left by an earlier install, whose
 * journal was removed with it) is aged by the folder's own modified time,
 * which is when the batch was trashed.
 */
internal class TrashPurger(
    private val journal: ActionJournal,
    private val roots: StorageRoots,
    private val clock: Clock,
) {

    suspend fun purge(): Int {
        val cutoff = clock.instant().minus(TRASH_RETENTION)
        var removed = 0
        for (volume in roots.volumes()) {
            val trash = TrashFolder.root(volume)
            val batches = trash.listFiles { file -> file.isDirectory }.orEmpty()
            for (batchDir in batches) {
                val rows = journal.batch(batchDir.name).filter { it.target == JournalTarget.FILE }
                val lastChange = rows.maxOfOrNull { maxOf(it.createdAt, it.appliedAt ?: it.createdAt, it.undoneAt ?: it.createdAt) }
                    ?: Instant.ofEpochMilli(batchDir.lastModified())
                if (!lastChange.isBefore(cutoff)) continue

                removed += deleteTree(batchDir, inside = trash)
                journal.update(
                    rows.filter { it.type == ActionType.TRASH && it.state == JournalState.APPLIED }
                        .map { it.copy(state = JournalState.EXPIRED) },
                )
            }
        }
        return removed
    }

    /** Deletes [dir] and everything under it, refusing anything outside [inside]. Links are removed, never followed. */
    private fun deleteTree(dir: File, inside: File): Int {
        val root = inside.canonicalFile.toPath()
        val target = dir.canonicalFile.toPath()
        check(target.startsWith(root) && target != root) { "Refusing to purge outside the trash folder" }
        var files = 0
        Files.walkFileTree(
            dir.toPath(),
            object : SimpleFileVisitor<Path>() {
                override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                    Files.delete(file)
                    files++
                    return FileVisitResult.CONTINUE
                }

                override fun postVisitDirectory(directory: Path, exc: IOException?): FileVisitResult {
                    Files.delete(directory)
                    return FileVisitResult.CONTINUE
                }
            },
        )
        return files
    }
}
