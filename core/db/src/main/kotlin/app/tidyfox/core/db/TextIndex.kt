package app.tidyfox.core.db

import app.tidyfox.core.model.file.FileItem
import app.tidyfox.core.model.file.IndexStatus
import app.tidyfox.core.model.text.DocText
import app.tidyfox.core.model.text.IndexProgress
import app.tidyfox.core.model.text.IndexedDoc
import app.tidyfox.core.model.text.TextChunk
import app.tidyfox.core.model.text.TitleCandidate
import app.tidyfox.core.model.text.TitleSource
import kotlinx.coroutines.flow.Flow

/**
 * Extracted text: the `doc` and `chunk` tables (and, through Room's
 * triggers, the keyword index). Written only by the indexing job.
 *
 * The job works one file at a time:
 * 1. [claim] marks the file FAILED before reading it and counts the
 *    attempt. If the app dies mid-read, the file is already FAILED.
 *    [requeueInterrupted] retries it at the next run, because Android also
 *    kills apps that did nothing wrong (closed from recents, memory needed
 *    elsewhere). A file that kills the app [MAX_READ_ATTEMPTS] times in a
 *    row (a broken PDF that runs it out of memory) stays FAILED.
 * 2. [save] stores the result and the final status, unless the file changed
 *    while it was read; it then goes back to the queue with its new size.
 *
 * After reading, the labelling job gives every file its preview-card title
 * and key phrases ([labelInputs], [saveLabels]); both depend on the whole
 * library, so they are set apart from [save].
 */
interface TextIndex {

    /** Up to [limit] live files waiting to be read, newest first. */
    suspend fun nextPending(limit: Int): List<FileItem>

    /** Returns false if [file] is no longer pending as it was (changed, moved or gone): skip it. */
    suspend fun claim(file: FileItem): Boolean

    /** The reader rejected a claimed file (broken, encrypted, too large): it stays FAILED, with no retry. */
    suspend fun giveUp(file: FileItem)

    /** Sends files whose read was cut short back to the queue. Returns how many. */
    suspend fun requeueInterrupted(): Int

    /** Up to [limit] live files with scanned pages waiting for OCR, newest first. */
    suspend fun nextNeedingOcr(limit: Int): List<FileItem>

    /** How many files [nextNeedingOcr] would still return. */
    suspend fun needingOcrCount(): Int

    /**
     * Counts an OCR attempt, like [claim]: a file whose OCR keeps killing the
     * app is given up after [MAX_READ_ATTEMPTS]. Returns false if the file
     * changed or is no longer waiting.
     */
    suspend fun claimOcr(file: FileItem): Boolean

    /** OCR was stopped politely (Android paused the job): the attempt does not count. */
    suspend fun releaseOcr(file: FileItem)

    /** OCR failed on this file (a broken page): it is not tried again. */
    suspend fun giveUpOcr(file: FileItem)

    /**
     * Replaces the file's text with the OCR'd version and marks it DONE, in
     * one transaction, unless the file changed since [claimOcr].
     */
    suspend fun saveOcr(file: FileItem, doc: DocText, chunks: List<TextChunk>): Boolean

    /** Puts a claimed file back in the queue: reading it was cancelled, not failed, so the attempt does not count. */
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

    /** Live files with a preview card, newest first. Updates live. */
    fun observeDocuments(limit: Int): Flow<List<IndexedDoc>>

    /** One file and its card, or null once it is gone. Updates live. */
    fun observeFile(fileId: Long): Flow<IndexedDoc?>

    suspend fun doc(fileId: Long): DocText?

    suspend fun chunks(fileId: Long): List<TextChunk>

    /** Sends files read by an extractor older than [version] back to the queue; returns how many. */
    suspend fun requeueOutdated(version: Int): Int

    /** The same, for files with these (lower-case) extensions only. */
    suspend fun requeueOutdated(version: Int, exts: Set<String>): Int

    /** True when some file with text has no title or key phrases picked yet. */
    suspend fun needsLabels(): Boolean

    /** Every live file with text, with what the labelling job needs. */
    suspend fun labelInputs(): List<LabelInput>

    /** Stores picked titles and key phrases, in one transaction. */
    suspend fun saveLabels(labels: List<DocLabel>)

    companion object {
        /** Tries before a file that keeps killing the app is left FAILED. */
        const val MAX_READ_ATTEMPTS = 3
    }
}

/** One file as the labelling job sees it. Equal [pageCount] and [charCount] suggest copies. */
data class LabelInput(
    val fileId: Long,
    val name: String,
    val pageCount: Int,
    val charCount: Int,
    val candidates: List<TitleCandidate>,
)

/** [keyPhrases] null leaves the stored ones as they are. */
data class DocLabel(val fileId: Long, val title: String, val titleSource: TitleSource, val keyPhrases: List<String>?)
