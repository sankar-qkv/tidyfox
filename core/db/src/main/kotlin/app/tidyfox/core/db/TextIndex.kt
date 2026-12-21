package app.tidyfox.core.db

import app.tidyfox.core.model.file.FileItem
import app.tidyfox.core.model.file.IndexStatus
import app.tidyfox.core.model.text.DocText
import app.tidyfox.core.model.text.IndexProgress
import app.tidyfox.core.model.text.IndexedDoc
import app.tidyfox.core.model.text.TextChunk
import kotlinx.coroutines.flow.Flow

/**
 * Extracted text: the `doc` and `chunk` tables (and, through Room's
 * triggers, the keyword index). Written only by the indexing job.
 *
 * The job works one file at a time:
 * 1. [claim] marks the file FAILED before reading it. A file that crashes
 *    the app (a broken PDF that runs it out of memory) then stays FAILED
 *    instead of being retried on every start.
 * 2. [save] stores the result and the final status, unless the file changed
 *    while it was read; it then goes back to the queue with its new size.
 */
interface TextIndex {

    /** Up to [limit] live files waiting to be read, newest first. */
    suspend fun nextPending(limit: Int): List<FileItem>

    /** Returns false if [file] is no longer pending as it was (changed, moved or gone): skip it. */
    suspend fun claim(file: FileItem): Boolean

    /** Puts a claimed file back in the queue: reading it was cancelled, not failed. */
    suspend fun release(file: FileItem)

    /**
     * Replaces the file's text with [doc] and [chunks] and sets [status]
     * (TEXT, NEEDS_OCR or SKIPPED), in one transaction. Returns false and
     * changes nothing if the file was changed or removed since [claim].
     */
    suspend fun save(file: FileItem, doc: DocText, chunks: List<TextChunk>, status: IndexStatus): Boolean

    /** Live files per indexing state; updates live. */
    fun observeProgress(): Flow<IndexProgress>

    /** The [limit] files read most recently, with what was found; failures last. Updates live. */
    fun observeIndexed(limit: Int): Flow<List<IndexedDoc>>

    suspend fun doc(fileId: Long): DocText?

    suspend fun chunks(fileId: Long): List<TextChunk>
}
