package app.tidyfox.extract

import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper

/**
 * Text per page from PDFs with PdfBox. A page with fewer than
 * [OCR_THRESHOLD] letters and digits is probably a scan, so it is marked for
 * OCR (Phase 5) rather than treated as empty.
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
            Extracted(
                pages = pages,
                needsOcrPages = pages.withIndex().filter { (_, text) -> looksScanned(text) }.map { it.index + 1 },
                titleCandidate = TitleFilter.accept(doc.documentInformation?.title),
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
