package app.tidyfox.extract

import app.tidyfox.core.model.text.TitleSource
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition

/**
 * Text per page from PDFs with PdfBox. A page with fewer than
 * [OCR_THRESHOLD] letters and digits is probably a scan, so it is marked for
 * OCR rather than treated as empty.
 *
 * Title candidates: the PDF's own title property, then the largest text on
 * the first page (see [LargestText]).
 *
 * [initialize] loads PdfBox's font resources once (it needs a Context).
 */
internal class PdfTextExtractor(private val initialize: () -> Unit) : Extractor {

    override fun supports(ext: String) = ext.equals("pdf", ignoreCase = true)

    override fun extract(source: DocumentSource): Extracted {
        initialize()
        val file = source.file
        if (file != null && file.length() > MAX_BYTES) throw TooLargeException("PDF over $MAX_BYTES bytes")
        val document = if (file != null) {
            PDDocument.load(file, MemoryUsageSetting.setupMainMemoryOnly())
        } else {
            // A picked-folder file has no path; PdfBox buffers the stream in a temporary file.
            source.open().use { PDDocument.load(it, MemoryUsageSetting.setupTempFileOnly()) }
        }
        return document.use { doc ->
            val pageCount = doc.numberOfPages
            val stripper = PDFTextStripper().apply { sortByPosition = true }
            val pages = (1..minOf(pageCount, MAX_PAGES)).map { n ->
                stripper.startPage = n
                stripper.endPage = n
                stripper.getText(doc)
            }
            val largest = if (pageCount > 0) LargestText.firstPage(doc) else null
            Extracted(
                pages = pages,
                needsOcrPages = pages.withIndex().filter { (_, text) -> looksScanned(text) }.map { it.index + 1 },
                titleCandidates = candidates(
                    doc.documentInformation?.title to TitleSource.METADATA,
                    largest to TitleSource.LARGEST_TEXT,
                ),
                pageCount = pageCount,
            )
        }
    }

    companion object {
        /** A page that yields under 30 letters or digits is probably a scan. */
        const val OCR_THRESHOLD = 30

        /** Pages read per file; later pages of a huge scan dump are not worth the time. */
        const val MAX_PAGES = 2_000

        const val MAX_BYTES = 300L * 1024 * 1024

        fun looksScanned(text: String): Boolean = text.count { it.isLetterOrDigit() } < OCR_THRESHOLD
    }
}

/**
 * The title a reader sees first: the run of lines on page 1 set in the
 * largest type. Only counts when that type is clearly bigger than the body
 * text (by [MIN_RATIO]); a page all in one size has no such title.
 */
internal object LargestText {

    /** A line of page 1 and the median font size of its characters, in points. */
    data class Line(val text: String, val size: Float)

    fun firstPage(doc: PDDocument): String? {
        val collector = LineCollector().apply {
            sortByPosition = true
            startPage = 1
            endPage = 1
        }
        collector.getText(doc)
        collector.flush()
        return pick(collector.lines)
    }

    fun pick(lines: List<Line>): String? {
        val usable = lines.filter { line -> line.size > 0f && line.text.count { it.isLetter() } >= MIN_LETTERS }
        if (usable.isEmpty()) return null
        val body = bodySize(usable)
        val largest = usable.maxOf { it.size }
        if (largest < body * MIN_RATIO) return null
        // The first run of consecutive lines set at (nearly) the largest size: a title may wrap.
        val start = lines.indexOfFirst { it in usable && it.size >= largest * SAME_SIZE }
        val run = lines.drop(start).takeWhile { it.size >= largest * SAME_SIZE }.take(MAX_LINES)
        return run.joinToString(" ") { it.text.trim() }.takeIf { it.length <= MAX_CHARS }
    }

    /** The size most of the text is set in: the median size, weighted by line length. */
    private fun bodySize(lines: List<Line>): Float {
        val sorted = lines.sortedBy { it.size }
        val half = lines.sumOf { it.text.length } / 2
        var seen = 0
        for (line in sorted) {
            seen += line.text.length
            if (seen >= half) return line.size
        }
        return sorted.last().size
    }

    /** Collects page 1 line by line instead of writing it out as text. */
    private class LineCollector : PDFTextStripper() {
        val lines = ArrayList<Line>()
        private val text = StringBuilder()
        private val sizes = ArrayList<Float>()

        override fun writeString(string: String, textPositions: MutableList<TextPosition>) {
            text.append(string)
            textPositions.forEach { sizes += it.fontSizeInPt }
        }

        override fun writeWordSeparator() {
            text.append(' ')
        }

        override fun writeLineSeparator() = flush()

        fun flush() {
            val line = text.toString().trim()
            if (line.isNotEmpty() && sizes.isNotEmpty()) lines += Line(line, sizes.sorted()[sizes.size / 2])
            text.setLength(0)
            sizes.clear()
        }
    }

    private const val MIN_LETTERS = 3
    const val MIN_RATIO = 1.15f
    private const val SAME_SIZE = 0.95f
    private const val MAX_LINES = 3
    private const val MAX_CHARS = 150
}
