package app.tidyfox.extract.ocr

import app.tidyfox.analyzers.preview.TitlePicker
import app.tidyfox.core.db.TextIndex
import app.tidyfox.core.model.file.FileItem
import app.tidyfox.core.model.text.DocText
import app.tidyfox.core.model.text.TextChunk
import app.tidyfox.core.model.text.TitleCandidate
import app.tidyfox.core.model.text.TitleSource
import app.tidyfox.extract.Chunker
import app.tidyfox.extract.LargestText
import app.tidyfox.extract.TextCleaner
import app.tidyfox.extract.TitleFilter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import java.time.Clock
import kotlin.time.TimeSource

/**
 * Reads the scanned pages the indexer marked, newest files first, and merges
 * that text with the text the file already had. Only the first
 * [MAX_PAGES_PER_FILE] scanned pages of a file are read: enough for a title,
 * key phrases and search, without spending an hour on one 300-page scan.
 *
 * A file is DONE afterwards and its labels are picked again. Like the
 * indexer, it only reads files.
 */
class OcrIndexer internal constructor(
    private val textIndex: TextIndex,
    private val reader: ScanReader,
    private val clock: Clock,
    private val ioDispatcher: CoroutineDispatcher,
) {

    /** Reads scans until none are left or [shouldStop] says so. Returns how many files were finished. */
    suspend fun readScans(shouldStop: () -> Boolean = { false }): Int {
        var done = 0
        while (!shouldStop()) {
            val batch = textIndex.nextNeedingOcr(BATCH)
            if (batch.isEmpty()) break
            for (file in batch) {
                if (shouldStop()) break
                if (readOne(file, shouldStop)) done++
            }
        }
        return done
    }

    internal suspend fun readOne(file: FileItem, shouldStop: () -> Boolean = { false }): Boolean {
        if (!textIndex.claimOcr(file)) return false
        val doc = textIndex.doc(file.id)
        val pages = doc?.ocrPages.orEmpty().take(MAX_PAGES_PER_FILE)
        if (doc == null || pages.isEmpty()) {
            textIndex.giveUpOcr(file)
            return false
        }
        val started = TimeSource.Monotonic.markNow()
        val ocr = try {
            withContext(ioDispatcher) { runInterruptible { reader.read(file, pages, shouldStop) } }
        } catch (e: CancellationException) {
            withContext(NonCancellable) { textIndex.releaseOcr(file) }
            throw e
        } catch (_: Exception) {
            textIndex.giveUpOcr(file)
            return false
        } catch (_: OutOfMemoryError) {
            textIndex.giveUpOcr(file)
            return false
        }
        if (ocr.size < pages.size && shouldStop()) {
            // Android paused the job mid-file; read it whole next time.
            textIndex.releaseOcr(file)
            return false
        }
        val existing = textIndex.chunks(file.id)
        // A PDF page is read whole; on a slide or Word page only its pictures are, so the typed text stays.
        val picturesOnly = file.ext.lowercase() != "pdf"
        val merged = merge(doc.pageCount, existing, ocr, keepText = picturesOnly)
        // A typed heading on page 1 beats large text inside a picture under it.
        val typedFirstPage = picturesOnly && existing.any { it.page == 1 }
        val candidates = (doc.titleCandidates + if (typedFirstPage) emptyList() else ocrTitle(ocr[1])).distinctBy { TitlePicker.key(it.text) }
        val title = TitlePicker.pick(candidates, file.name)
        val updated = doc.copy(
            title = title.text,
            titleSource = title.source,
            titleCandidates = candidates,
            charCount = merged.sumOf { it.length },
            extractedAt = clock.instant(),
            extractMillis = doc.extractMillis + started.elapsedNow().inWholeMilliseconds,
        )
        return textIndex.saveOcr(file, updated, Chunker.chunk(merged))
    }

    companion object {
        const val MAX_PAGES_PER_FILE = 20
        private const val BATCH = 10

        /** Below this, ML Kit's reading of a line is too often wrong to show as a title. */
        internal const val MIN_TITLE_CONFIDENCE = 0.8f

        /**
         * Every page's text: OCR for the pages it read (cleaned together, so
         * a scanned header repeated on every page is dropped), the old text
         * for the rest. With [keepText] the OCR goes below a page's old text
         * instead of replacing it.
         */
        internal fun merge(
            pageCount: Int,
            existing: List<TextChunk>,
            ocr: Map<Int, OcrPage>,
            keepText: Boolean = false,
        ): List<String> {
            val old = existing.groupBy { it.page }.mapValues { (_, chunks) -> chunks.sortedBy { it.ordinal }.joinToString("\n") { it.text } }
            val numbers = ocr.keys.sorted()
            val cleaned = numbers.zip(TextCleaner.clean(numbers.map { ocr.getValue(it).text })).toMap()
            val last = maxOf(pageCount, old.keys.maxOrNull() ?: 0, numbers.maxOrNull() ?: 0)
            return (1..last).map { page ->
                val read = cleaned[page]?.takeIf { it.isNotBlank() }
                if (keepText) listOfNotNull(old[page], read).joinToString("\n\n") else read ?: old[page].orEmpty()
            }
        }

        /**
         * The tallest lines of an OCR'd first page, the way the PDF reader
         * finds the largest text. Only lines read with confidence count:
         * on handwriting and blurred photos the biggest line is often
         * misread ("Back Trockin"), and a garbled title is worse than the
         * file name.
         */
        internal fun ocrTitle(page: OcrPage?): List<TitleCandidate> {
            // A doubtful line keeps its place but has no size, so it can neither be the title nor join one.
            val lines = page?.lines.orEmpty().map { line ->
                LargestText.Line(line.text, if (line.confidence >= MIN_TITLE_CONFIDENCE) line.height.toFloat() else 0f)
            }
            val text = TitleFilter.accept(LargestText.pick(lines)) ?: return emptyList()
            return listOf(TitleCandidate(text, TitleSource.LARGEST_TEXT))
        }
    }
}
