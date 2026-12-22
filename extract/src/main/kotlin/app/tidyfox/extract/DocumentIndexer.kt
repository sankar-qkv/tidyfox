package app.tidyfox.extract

import app.tidyfox.analyzers.preview.TitlePicker
import app.tidyfox.core.db.TextIndex
import app.tidyfox.core.model.file.FileItem
import app.tidyfox.core.model.file.IndexStatus
import app.tidyfox.core.model.text.DocText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import java.time.Clock
import kotlin.time.TimeSource

/** What one run of the indexing job did. */
data class IndexRunResult(val read: Int, val needOcr: Int, val failed: Int, val changedMeanwhile: Int)

/**
 * The indexing job: reads every pending file, newest first, and stores its
 * cleaned text and chunks. One file at a time, so memory stays flat.
 *
 * A file is claimed (marked FAILED) before it is read and gets its real
 * status after; see [TextIndex]. If reading is cancelled the file goes back
 * to the queue.
 */
class DocumentIndexer internal constructor(
    private val textIndex: TextIndex,
    private val extractors: List<Extractor>,
    private val sourceOf: (FileItem) -> DocumentSource,
    private val clock: Clock,
    private val ioDispatcher: CoroutineDispatcher,
) {

    /**
     * Reads pending files until none are left or [shouldStop] says so. Files
     * read by an older extractor (see [versionOf]) join the queue first.
     */
    suspend fun indexPending(shouldStop: () -> Boolean = { false }): IndexRunResult {
        textIndex.requeueOutdated(EXTRACTOR_VERSION)
        textIndex.requeueOutdated(OFFICE_VERSION, OFFICE_TYPES)
        textIndex.requeueInterrupted()
        var read = 0
        var needOcr = 0
        var failed = 0
        var changed = 0
        while (!shouldStop()) {
            val batch = textIndex.nextPending(BATCH)
            if (batch.isEmpty()) break
            for (file in batch) {
                if (shouldStop()) break
                when (indexOne(file)) {
                    Outcome.TEXT -> read++
                    Outcome.NEEDS_OCR -> needOcr++
                    Outcome.FAILED -> failed++
                    Outcome.CHANGED -> changed++
                }
            }
        }
        return IndexRunResult(read, needOcr, failed, changed)
    }

    internal enum class Outcome { TEXT, NEEDS_OCR, FAILED, CHANGED }

    internal suspend fun indexOne(file: FileItem): Outcome {
        val extractor = extractors.firstOrNull { it.supports(file.ext) }
        if (!textIndex.claim(file)) return Outcome.CHANGED
        if (extractor == null) {
            // Only extractable types are ever pending; a stale row stays FAILED rather than looping.
            textIndex.giveUp(file)
            return Outcome.FAILED
        }
        val started = TimeSource.Monotonic.markNow()
        val extracted = try {
            withContext(ioDispatcher) { runInterruptible { extractor.extract(sourceOf(file)) } }
        } catch (e: CancellationException) {
            withContext(NonCancellable) { textIndex.release(file) }
            throw e
        } catch (_: Exception) {
            // Broken, encrypted, too large or unreadable: it stays FAILED, and the debug screen shows it.
            textIndex.giveUp(file)
            return Outcome.FAILED
        }
        currentCoroutineContext().ensureActive()
        val pages = TextCleaner.clean(extracted.pages)
        val chunks = Chunker.chunk(pages)
        // A first title for the card; the labelling job may replace it once it sees the whole library.
        val title = TitlePicker.pick(extracted.titleCandidates, file.name)
        val doc = DocText(
            pageCount = extracted.pageCount,
            ocrPages = extracted.needsOcrPages.distinct().sorted(),
            title = title.text,
            titleSource = title.source,
            titleCandidates = extracted.titleCandidates,
            charCount = pages.sumOf { it.length },
            extractorVersion = versionOf(file.ext),
            extractedAt = clock.instant(),
            extractMillis = started.elapsedNow().inWholeMilliseconds,
        )
        val status = if (extracted.needsOcrPages.isEmpty()) IndexStatus.TEXT else IndexStatus.NEEDS_OCR
        val saved = textIndex.save(file, doc, chunks, status)
        return when {
            !saved -> Outcome.CHANGED
            status == IndexStatus.NEEDS_OCR -> Outcome.NEEDS_OCR
            else -> Outcome.TEXT
        }
    }

    companion object {
        /**
         * Bump when extraction or cleaning changes in a way worth reading every
         * file again.
         * 1. First version.
         * 2. Title candidates (largest text on a PDF's first page), symbol-font bullets.
         * 3. OCR titles only from confidently read lines: scans are read again.
         */
        const val EXTRACTOR_VERSION = 3

        /**
         * The same for PPTX and DOCX alone, so a change to them does not
         * send every scanned PDF through OCR again.
         * 4. Pages that are only pictures wait for OCR.
         */
        const val OFFICE_VERSION = 4
        private val OFFICE_TYPES = setOf("pptx", "docx")

        fun versionOf(ext: String): Int = if (ext.lowercase() in OFFICE_TYPES) OFFICE_VERSION else EXTRACTOR_VERSION

        private const val BATCH = 20
    }
}
