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
    /** Pages with (almost) no text layer, probably scans, waiting for OCR. */
    val ocrPages: List<Int>,
    /** The title the preview card shows, picked from [titleCandidates]; null until picked. */
    val title: String?,
    val titleSource: TitleSource? = null,
    /** Every title the file itself suggests, in the order the extractor found them. */
    val titleCandidates: List<TitleCandidate> = emptyList(),
    /** Up to five phrases that set this file apart from the rest of the library. */
    val keyPhrases: List<String> = emptyList(),
    val charCount: Int,
    val extractorVersion: Int,
    val extractedAt: Instant,
    val extractMillis: Long,
) {
    val hasTextLayer: Boolean get() = ocrPages.size < pageCount
}

/**
 * Where a title came from. The order is the order of trust: the first
 * source that offers a usable title wins.
 */
enum class TitleSource {
    /** The file's own title property (PDF info, Office core properties). */
    METADATA,

    /** The largest text on a PDF's first page. */
    LARGEST_TEXT,

    /** The title placeholder of a presentation's first slide. */
    FIRST_SLIDE,

    /** A Word paragraph in the "Title" style, or a Markdown "# " heading. */
    HEADING,

    /** The cleaned file name, when nothing better exists. */
    FILE_NAME,
}

data class TitleCandidate(val text: String, val source: TitleSource)

/** About 300 tokens of cleaned text from one page; [ordinal] orders chunks within the file. */
data class TextChunk(val page: Int, val ordinal: Int, val text: String, val tokenCount: Int)

/** One file with what was extracted from it: a preview card, or a row of the debug screen. */
data class IndexedDoc(val file: FileItem, val doc: DocText?)

/** How many live files are in each indexing state. */
data class IndexProgress(val counts: Map<IndexStatus, Int>) {
    fun count(status: IndexStatus): Int = counts[status] ?: 0

    /** Files the job still has to read. */
    val pending: Int get() = count(IndexStatus.PENDING)

    /** Files whose text was read (fully, or with some pages left for OCR). */
    val read: Int get() = count(IndexStatus.TEXT) + count(IndexStatus.NEEDS_OCR) + count(IndexStatus.DONE)
}
