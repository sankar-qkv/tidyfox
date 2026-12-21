package app.tidyfox.core.db

import app.tidyfox.core.model.file.FileItem
import app.tidyfox.core.model.file.FileStamp
import app.tidyfox.core.model.file.KindTotal
import kotlinx.coroutines.flow.Flow
import java.time.Instant

/**
 * The document file index: the `file` table behind a public interface.
 *
 * The scanner writes it through [applyScan]; the actions module through
 * [relocate] after it moves, trashes or archives a file. Everyone else reads.
 */
interface FileIndex {

    /** Live files (neither trashed nor archived) whose path starts with [prefix]. */
    suspend fun liveStamps(prefix: String): List<IndexedStamp>

    /** Adds, updates and removes rows in one transaction. A changed file goes back to the indexing queue. */
    suspend fun applyScan(changes: ScanChanges)

    suspend fun findAll(ids: Collection<Long>): List<FileItem>

    suspend fun findByPath(path: String): FileItem?

    /**
     * Records that the actions module moved a file: its new [path], name and
     * folder, and whether it now sits in the trash or inside an archive.
     */
    suspend fun relocate(id: Long, path: String, name: String, folder: String, trashed: Boolean, archived: Boolean)

    /** Count and size of live files by kind; updates live. */
    fun observeKindTotals(): Flow<List<KindTotal>>

    /** The [limit] largest live files; updates live. */
    fun observeLargest(limit: Int): Flow<List<FileItem>>

    /** Every live file, newest modified first; updates live. */
    fun observeLive(): Flow<List<FileItem>>
}

/** A row's identity and the fields a scan compares. */
data class IndexedStamp(val id: Long, val path: String, val sizeBytes: Long, val dateModified: Instant)

/** What one scan found different from the index. */
data class ScanChanges(
    val added: List<FileStamp> = emptyList(),
    val changed: List<Changed> = emptyList(),
    val removedIds: List<Long> = emptyList(),
) {
    data class Changed(val id: Long, val stamp: FileStamp)

    val isEmpty: Boolean get() = added.isEmpty() && changed.isEmpty() && removedIds.isEmpty()
}
