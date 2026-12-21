package app.tidyfox.core.model.text

import app.tidyfox.core.model.file.FileItem
import app.tidyfox.core.model.file.IndexStatus
import java.time.Instant

/**
 * What the indexing job learned about one file's text. Page numbers are
 * 1-based everywhere, as a reader would count them.
 */
data class DocText(
    val pageCount: Int,
    /** Pages with (almost) no text layer, probably scans; Phase 5 runs OCR on them. */
    val ocrPages: List<Int>,
    /** A title the file itself states (PDF metadata, first slide title, Word title); null when none. */
    val title: String?,
    val charCount: Int,
    val extractorVersion: Int,
    val extractedAt: Instant,
    val extractMillis: Long,
) {
    val hasTextLayer: Boolean get() = ocrPages.size < pageCount
}

/** About 300 tokens of cleaned text from one page; [ordinal] orders chunks within the file. */
data class TextChunk(val page: Int, val ordinal: Int, val text: String, val tokenCount: Int)

/** One file with what was extracted from it, for the debug screen. */
data class IndexedDoc(val file: FileItem, val doc: DocText?)

/** How many live files are in each indexing state. */
data class IndexProgress(val counts: Map<IndexStatus, Int>) {
    fun count(status: IndexStatus): Int = counts[status] ?: 0

    /** Files the job still has to read. */
    val pending: Int get() = count(IndexStatus.PENDING)

    /** Files whose text was read (fully, or with some pages left for OCR). */
    val read: Int get() = count(IndexStatus.TEXT) + count(IndexStatus.NEEDS_OCR) + count(IndexStatus.DONE)
}
