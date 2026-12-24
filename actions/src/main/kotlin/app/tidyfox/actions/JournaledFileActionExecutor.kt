package app.tidyfox.actions

import app.tidyfox.core.common.StorageRoots
import app.tidyfox.core.common.withSlashes
import app.tidyfox.core.db.ActionJournal
import app.tidyfox.core.db.FileIndex
import app.tidyfox.core.model.ActionType
import app.tidyfox.core.model.JournalEntry
import app.tidyfox.core.model.JournalState
import app.tidyfox.core.model.JournalTarget
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.time.Clock
import java.time.Instant
import java.util.UUID

/**
 * Carries out document plans with real file operations.
 *
 * Every batch follows the same order, so a crash at any point can be settled
 * by looking at the disk ([reconcile]):
 * 1. Work out every destination, then journal every row as PENDING.
 * 2. Change one file at a time, marking its row APPLIED (or FAILED) as soon as it is done.
 *
 * Moves use a plain rename, never "replace existing": a taken destination
 * fails instead of overwriting. Trash and move stay on one storage volume,
 * so each file is renamed, not copied. An archive is written to the trash
 * folder first, verified byte for byte, moved into place, and only then do
 * the originals go to the trash.
 */
internal class JournaledFileActionExecutor(
    private val journal: ActionJournal,
    private val index: FileIndex,
    private val roots: StorageRoots,
    private val archiver: Archiver,
    private val notifier: MediaScanNotifier,
    private val purger: TrashPurger,
    private val clock: Clock,
    private val ioDispatcher: CoroutineDispatcher,
) : FileActionExecutor {

    /** One batch, undo, reconcile or purge at a time. */
    private val lock = Mutex()

    override suspend fun execute(plan: FilePlan, secondConfirmationGiven: Boolean): ActionOutcome =
        lock.withLock {
            withContext(ioDispatcher) {
                // The plan may be minutes old: check it against the index as it is now.
                val fresh = index.findAll(plan.ids).associateBy { it.id }
                val current = plan.copy(items = plan.items.mapNotNull { p -> fresh[p.file.id]?.let { p.copy(file = it) } })
                when (val verdict = FileSafetyRules.check(current, roots, secondConfirmationGiven)) {
                    is FileSafetyVerdict.Refused -> ActionOutcome.Refused(verdict.violations)
                    is FileSafetyVerdict.NeedsSecondConfirmation ->
                        ActionOutcome.NeedsSecondConfirmation(verdict.fileCount, verdict.totalBytes)
                    FileSafetyVerdict.Allowed -> ActionOutcome.Done(run(current))
                }
            }
        }

    private suspend fun run(plan: FilePlan): FileBatchResult {
        val batchId = UUID.randomUUID().toString()
        val now = clock.instant()
        val entryNames = uniqueNames(plan.items.map { it.file.name })
        val rows = journal.insert(plan.items.mapIndexed { i, planned -> newRow(batchId, i, planned, plan.operation, entryNames[i], now) })

        val settled = when (val op = plan.operation) {
            is FileOperation.Archive -> archive(rows, File(op.zipPath), batchId)
            else -> rows.map { row -> settle(row) { moveForward(row, trashed = op is FileOperation.Trash) } }
        }
        notifier.changed(settled.filter { it.state == JournalState.APPLIED }.flatMap { listOfNotNull(it.beforePath, it.afterPath) } +
            listOfNotNull((plan.operation as? FileOperation.Archive)?.zipPath))
        return result(batchId, plan.operation.type, settled, JournalState.APPLIED)
    }

    private fun newRow(batchId: String, index: Int, planned: PlannedFile, op: FileOperation, entryName: String, now: Instant): JournalEntry {
        val file = planned.file
        val source = File(file.path)
        val after = when (op) {
            FileOperation.Trash, is FileOperation.Archive -> TrashFolder.entry(volumeOf(file.path), batchId, index, file.name)
            is FileOperation.Move -> File(op.toFolder, op.nameOf(file))
            is FileOperation.Rename -> File(source.parentFile, op.newNames.getValue(file.id))
        }
        return JournalEntry(
            batchId = batchId,
            type = op.type,
            target = JournalTarget.FILE,
            fileId = file.id,
            displayName = file.name,
            relativePath = file.folder,
            beforePath = file.path,
            afterPath = after.path,
            archivePath = (op as? FileOperation.Archive)?.zipPath,
            archiveEntry = if (op is FileOperation.Archive) entryName else null,
            // Size and time as they are on disk now, not as of the last scan.
            sizeBytes = source.length(),
            dateModified = Instant.ofEpochMilli(source.lastModified()),
            reason = planned.reason,
            state = JournalState.PENDING,
            createdAt = now,
        )
    }

    /** Runs [change]; marks the row APPLIED if it returns, FAILED if the disk said no. Saved at once. */
    private suspend fun settle(row: JournalEntry, change: suspend () -> Unit): JournalEntry {
        val settled = try {
            change()
            row.copy(state = JournalState.APPLIED, appliedAt = clock.instant())
        } catch (_: IOException) {
            row.copy(state = JournalState.FAILED)
        } catch (_: SecurityException) {
            row.copy(state = JournalState.FAILED)
        }
        journal.update(listOf(settled))
        return settled
    }

    private suspend fun moveForward(row: JournalEntry, trashed: Boolean) {
        val target = File(checkNotNull(row.afterPath))
        moveNoReplace(File(checkNotNull(row.beforePath)), target)
        index.relocate(checkNotNull(row.fileId), target.path, target.name, folderOf(target.path), trashed = trashed, archived = false)
    }

    private suspend fun archive(rows: List<JournalEntry>, zip: File, batchId: String): List<JournalEntry> {
        val pending = TrashFolder.pendingZip(volumeOf(zip.path), batchId)
        val hashes = try {
            createParents(pending)
            val entries = rows.map { ArchiveEntry(File(checkNotNull(it.beforePath)), checkNotNull(it.archiveEntry), checkNotNull(it.dateModified)) }
            val hashes = archiver.write(pending, entries)
            val expected = rows.zip(hashes) { row, hash -> ExpectedEntry(checkNotNull(row.archiveEntry), row.sizeBytes, hash) }
            if (!archiver.verify(pending, expected)) throw IOException("The archive did not verify")
            moveNoReplace(pending, zip)
            hashes
        } catch (_: IOException) {
            // Nothing moved; the partial zip stays in the trash folder and is purged with it.
            return rows.map { it.copy(state = JournalState.FAILED) }.also { journal.update(it) }
        }
        // Hashes are saved before any original moves, so even a crash right after can prove a restore.
        val hashed = rows.zip(hashes) { row, hash -> row.copy(sha256 = hash) }
        journal.update(hashed)
        return hashed.map { row ->
            settle(row) {
                moveNoReplace(File(checkNotNull(row.beforePath)), File(checkNotNull(row.afterPath)))
                index.relocate(checkNotNull(row.fileId), "${zip.path}!/${row.archiveEntry}", row.displayName, row.relativePath, trashed = false, archived = true)
            }
        }
    }

    override suspend fun undo(batchId: String): FileBatchResult = lock.withLock {
        withContext(ioDispatcher) {
            val all = journal.batch(batchId).filter { it.target == JournalTarget.FILE }
            val applied = all.filter { it.state == JournalState.APPLIED }
            val settled = applied.map { row -> undoRow(row).also { journal.update(listOf(it)) } }

            val zipPath = all.firstNotNullOfOrNull { it.archivePath }
            val archiveFullyUndone = zipPath != null && journal.batch(batchId).filter { it.type == ActionType.ARCHIVE }
                .all { it.state == JournalState.UNDONE || it.state == JournalState.FAILED || it.state == JournalState.CANCELLED }
            if (archiveFullyUndone) putZipInTrash(File(checkNotNull(zipPath)), batchId)

            notifier.changed(settled.filter { it.state == JournalState.UNDONE }.flatMap { listOfNotNull(it.restoredPath ?: it.beforePath, it.afterPath) } + listOfNotNull(zipPath))
            result(batchId, all.firstOrNull()?.type ?: ActionType.TRASH, settled, JournalState.UNDONE)
        }
    }

    private suspend fun undoRow(row: JournalEntry): JournalEntry {
        val original = File(checkNotNull(row.beforePath))
        val moved = File(checkNotNull(row.afterPath))
        val now = clock.instant()

        // Already back where it was (an undo cut short by a crash, or done by hand).
        if (!moved.exists() && original.exists() && original.length() == row.sizeBytes && row.type != ActionType.ARCHIVE) {
            index.relocate(checkNotNull(row.fileId), original.path, original.name, folderOf(original.path), trashed = false, archived = false)
            return row.copy(state = JournalState.UNDONE, undoneAt = now)
        }
        val destination = if (original.exists()) freeSibling(original) else original
        return try {
            when {
                moved.exists() && moved.length() == row.sizeBytes -> moveNoReplace(moved, destination)
                row.type == ActionType.ARCHIVE -> extract(row, destination)
                row.type == ActionType.TRASH -> return row.copy(state = JournalState.EXPIRED)
                else -> return row // Moved or renamed again since; leave it be.
            }
            index.relocate(checkNotNull(row.fileId), destination.path, destination.name, folderOf(destination.path), trashed = false, archived = false)
            row.copy(
                state = JournalState.UNDONE,
                undoneAt = now,
                restoredPath = destination.path.takeIf { destination != original },
            )
        } catch (_: IOException) {
            row
        } catch (_: SecurityException) {
            row
        }
    }

    /** Takes a file back out of its archive, proving it byte-identical before it appears under its name. */
    private fun extract(row: JournalEntry, destination: File) {
        val zip = File(checkNotNull(row.archivePath))
        if (!zip.exists()) throw IOException("The archive is gone")
        createParents(destination)
        val temporary = File(destination.parentFile, ".${destination.name}.tidyfox-restore")
        val hash = archiver.extract(zip, checkNotNull(row.archiveEntry), temporary)
        if (hash != row.sha256) {
            moveNoReplace(temporary, File(TrashFolder.batch(volumeOf(temporary.path), row.batchId), "failed-restore-${row.id}"))
            throw IOException("The archived copy does not match the original")
        }
        moveNoReplace(temporary, destination)
        row.dateModified?.let { destination.setLastModified(it.toEpochMilli()) }
    }

    private fun putZipInTrash(zip: File, batchId: String) {
        if (!zip.exists()) return
        try {
            moveNoReplace(zip, TrashFolder.undoneZip(volumeOf(zip.path), batchId, zip.name))
        } catch (_: IOException) {
            // The zip stays where it is; every file is already back.
        }
    }

    override suspend fun reconcile() = lock.withLock {
        withContext(ioDispatcher) {
            val now = clock.instant()
            val settled = journal.inState(JournalTarget.FILE, JournalState.PENDING).map { row ->
                val before = File(checkNotNull(row.beforePath))
                val after = File(checkNotNull(row.afterPath))
                when {
                    after.exists() && !before.exists() -> {
                        val trashed = row.type == ActionType.TRASH
                        val archived = row.type == ActionType.ARCHIVE
                        val path = if (archived) "${row.archivePath}!/${row.archiveEntry}" else after.path
                        val folder = if (archived) row.relativePath else folderOf(after.path)
                        index.relocate(checkNotNull(row.fileId), path, after.name, folder, trashed = trashed, archived = archived)
                        row.copy(
                            state = JournalState.APPLIED,
                            appliedAt = now,
                            sha256 = row.sha256 ?: if (archived) sha256Of(after) else null,
                        )
                    }
                    before.exists() && !after.exists() -> row.copy(state = JournalState.CANCELLED)
                    else -> row.copy(state = JournalState.FAILED)
                }
            }
            journal.update(settled)
        }
    }

    override suspend fun purgeExpired(): Int = lock.withLock { withContext(ioDispatcher) { purger.purge() } }

    override fun observeBatches(): Flow<List<FileBatch>> =
        journal.observe(JournalTarget.FILE, setOf(JournalState.APPLIED)).map { rows ->
            rows.groupBy { it.batchId }.map { (id, entries) ->
                FileBatch(id, entries.first().type, entries.mapNotNull { it.appliedAt }.max(), entries)
            }
        }

    private fun result(batchId: String, type: ActionType, rows: List<JournalEntry>, success: JournalState) = FileBatchResult(
        batchId = batchId,
        type = type,
        succeeded = rows.count { it.state == success },
        failed = rows.count { it.state != success },
        bytes = rows.filter { it.state == success }.sumOf { it.sizeBytes },
    )

    private fun volumeOf(path: String): File = checkNotNull(roots.volumeOf(path)) { "Not on a storage volume" }

    /** "Documents/Sem 1" for a file in that folder: the parent, relative to its volume. */
    private fun folderOf(path: String): String {
        val parent = File(path).parentFile?.path ?: return ""
        val volume = roots.volumeOf(path) ?: return parent
        return parent.withSlashes().removePrefix(volume.path.withSlashes()).trimStart('/')
    }
}

/** Renames [from] to [to], creating [to]'s folders; fails if [to] exists. Files.move without REPLACE_EXISTING checks that first. */
internal fun moveNoReplace(from: File, to: File) {
    createParents(to)
    Files.move(from.toPath(), to.toPath())
}

/** "notes (1).pdf", "notes (2).pdf"... beside [file], the first that does not exist. */
internal fun freeSibling(file: File): File {
    val base = file.nameWithoutExtension
    val ext = file.extension.let { if (it.isEmpty()) "" else ".$it" }
    return generateSequence(1) { it + 1 }.map { File(file.parentFile, "$base ($it)$ext") }.first { !it.exists() }
}

/** Names unique inside one zip: a repeated name becomes "name (2).ext", "name (3).ext"... */
internal fun uniqueNames(names: List<String>): List<String> {
    val used = HashSet<String>()
    return names.map { name ->
        val base = name.substringBeforeLast('.', name)
        val ext = if (name.contains('.') && !name.startsWith('.')) "." + name.substringAfterLast('.') else ""
        generateSequence(1) { it + 1 }
            .map { n -> if (n == 1) name else "$base ($n)$ext" }
            .first { used.add(it.lowercase()) }
    }
}

/** Creates [file]'s missing parent folders. */
internal fun createParents(file: File) {
    file.parentFile?.let { Files.createDirectories(it.toPath()) }
}
