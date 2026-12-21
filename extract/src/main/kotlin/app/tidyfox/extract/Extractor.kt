package app.tidyfox.extract

import app.tidyfox.core.model.text.TitleCandidate
import java.io.File
import java.io.InputStream

/**
 * Reads the text out of one kind of document. Extractors only read: they
 * never change, move or delete a file. They block (PdfBox and the zip reader
 * are blocking), so call them on an IO thread.
 */
interface Extractor {
    fun supports(ext: String): Boolean

    /** Throws on a broken, encrypted or oversized file; the caller records the failure. */
    fun extract(source: DocumentSource): Extracted
}

/**
 * Raw text per page, before cleaning. Page numbers in [needsOcrPages] are
 * 1-based. A slide is a page; a Word file is split at its page breaks.
 */
data class Extracted(
    val pages: List<String>,
    val needsOcrPages: List<Int> = emptyList(),
    /** Titles the file suggests, already filtered of junk such as "Microsoft Word - Document1". */
    val titleCandidates: List<TitleCandidate> = emptyList(),
    /** The real page count; can exceed [pages] when a huge file was cut short. */
    val pageCount: Int = pages.size,
)

/**
 * Where a document's bytes come from: a real [file] with all-files access,
 * or only a stream for a file in a picked folder.
 */
class DocumentSource(val file: File?, private val opener: () -> InputStream) {
    fun open(): InputStream = opener()

    companion object {
        fun of(file: File) = DocumentSource(file) { file.inputStream() }
    }
}

/** Thrown when a file is larger than an extractor is willing to read. */
class TooLargeException(message: String) : Exception(message)

/** Up to [max] bytes from [input]. (InputStream.readNBytes needs Android 13.) */
internal fun readAtMost(input: InputStream, max: Int): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(BUFFER_SIZE)
    while (out.size() < max) {
        val n = input.read(buffer, 0, minOf(buffer.size, max - out.size()))
        if (n < 0) break
        out.write(buffer, 0, n)
    }
    return out.toByteArray()
}

private const val BUFFER_SIZE = 64 * 1024
